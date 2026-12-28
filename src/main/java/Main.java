import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Enumeration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

public class Main {
  // =========================================================================
  // Default upload/download directory configuration:
  // If "--directory <path>" is passed on startup, that folder is used.
  // Otherwise, we default to an "uploads" folder inside the project so that
  // GET /files/... and POST /files/...
  // =========================================================================
  private static String directory = resolveDefaultUploadDir();
  private static Path staticDir = resolveStaticDir();

  public static void main(String[] args) {
    if (args.length >= 2 && args[0].equals("--directory")) {
      directory = args[1];
    }
    ensureDirectoryExists(directory);

    // Use Java 25 Virtual Threads so each connection gets a lightweight thread
    ExecutorService executorService = Executors.newVirtualThreadPerTaskExecutor();

    try (ServerSocket serverSocket = new ServerSocket()) {
      serverSocket.setReuseAddress(true);
      serverSocket.bind(new InetSocketAddress(4221));
      System.out.println("Server started on http://localhost:4221");
      printLanUrls();
      System.out.println("Serving static site from: " + staticDir);
      if (directory != null) {
        System.out.println("Serving /files/ from: " + Paths.get(directory).toAbsolutePath().normalize());
      }

      while (true) {
        Socket clientSocket = serverSocket.accept();
        System.out.println("Client connected: " + clientSocket.getRemoteSocketAddress());
        executorService.submit(() -> handleClient(clientSocket));
      }
    } catch (IOException e) {
      System.err.println("Server error: " + e.getMessage());
    } finally {
      executorService.shutdown();
    }
  }

  private static void handleClient(Socket clientSocket) {
    SystemMonitor.clientConnected();
    try (
        clientSocket;
        InputStream in = new BufferedInputStream(clientSocket.getInputStream());
        OutputStream out = clientSocket.getOutputStream()) {

      while (!clientSocket.isClosed()) {
        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isBlank()) {
          System.out.println("Client disconnected: " + clientSocket.getRemoteSocketAddress());
          break;// if the reader reads null vale then break the loop of persistent connections
                // and close the socket
        }

        String[] parts = requestLine.split(" ");
        if (parts.length < 2) {
          sendEmptyResponse(out, "404 Not Found", false);
          return;
        }

        String method = parts[0];
        String path = parts[1];
        boolean connectionClose = false;
        SystemMonitor.recordRequest();

        // Read and parse incoming headers
        String userAgent = "";
        int contentLength = 0;
        String acceptEncoding = "";
        String rangeHeader = null;
        String authHeader = null;
        String line;

        while ((line = readLine(in)) != null && !line.isEmpty()) {
          String lowerLine = line.toLowerCase();
          if (lowerLine.startsWith("user-agent:")) {
            userAgent = line.substring(line.indexOf(":") + 1).trim();
          } else if (lowerLine.startsWith("content-length:")) {
            try {
              contentLength = Integer.parseInt(line.substring(line.indexOf(":") + 1).trim());
            } catch (NumberFormatException ignored) {
            }
          } else if (lowerLine.startsWith("accept-encoding:")) {
            acceptEncoding = line.substring(line.indexOf(":") + 1).trim();
          } else if (lowerLine.startsWith("range:")) {
            rangeHeader = line.substring(line.indexOf(":") + 1).trim();
          } else if (lowerLine.startsWith("authorization:")) {
            authHeader = line.substring(line.indexOf(":") + 1).trim();
          } else if (lowerLine.startsWith("connection:")) {
            if (line.substring(line.indexOf(":") + 1).trim().equalsIgnoreCase("close")) {
              connectionClose = true;
            }
          }
        }

        byte[] requestBody = new byte[0];
        if (contentLength > 0) {
          requestBody = in.readNBytes(contentLength);
        }

        if (!userAgent.isEmpty()) {
          System.out.println("  User-Agent: " + userAgent);
        }
        if (!acceptEncoding.isEmpty()) {
          System.out.println("  Accept-Encoding: " + acceptEncoding);
        }
        if (contentLength > 0) {
          System.out.println("  Body received: " + requestBody.length + " bytes");
        }
        if (connectionClose) {
          System.out.println("  Connection: close requested");
        }

        // Check PIN / Basic Auth for protected routes (configured in AuthGuard.java)
        if (AuthGuard.isProtectedPath(path) && !AuthGuard.isAuthorized(authHeader)) {
          AuthGuard.sendUnauthorized(out, connectionClose);
          System.out.println(
              "[" + clientSocket.getRemoteSocketAddress() + "] " + method + " " + path + " -> 401 Unauthorized");
          if (connectionClose) {
            closeSocket(clientSocket, out);
            break;
          }
          continue;
        }

        // Routing
        String status;
        if (method.equals("GET") && path.equals("/")) {
          status = serveStaticFile(out, "/index.html", acceptEncoding, connectionClose);
        } else if (method.equals("GET") && path.equals("/stats")) {
          // Live PC & server stats from SystemMonitor.java
          status = "200 OK";
          sendResponse(out, status, "application/json; charset=utf-8",
              SystemMonitor.buildStatsJson().getBytes(StandardCharsets.UTF_8), acceptEncoding, true, connectionClose);
        } else if (method.equals("GET") && path.equals("/now-playing")) {
          // Currently playing audio/video streams from NowPlayingTracker.java
          status = "200 OK";
          sendResponse(out, status, "application/json; charset=utf-8",
              NowPlayingTracker.buildNowPlayingJson().getBytes(StandardCharsets.UTF_8), acceptEncoding, true,
              connectionClose);
        } else if (method.equals("POST") && path.equals("/paste")) {
          // Save snippet or URL in PasteStore.java and return its short path
          String code = PasteStore.save(new String(requestBody, StandardCharsets.UTF_8));
          status = "201 Created";
          sendResponse(out, status, "text/plain; charset=utf-8",
              ("/p/" + code).getBytes(StandardCharsets.UTF_8), acceptEncoding, false, connectionClose);
          System.out.println("  Saved paste/URL as /p/" + code);
        } else if (method.equals("GET") && path.startsWith("/p/")) {
          String code = path.substring("/p/".length());
          String saved = PasteStore.get(code);
          if (saved == null) {
            status = "404 Not Found";
            sendEmptyResponse(out, status, connectionClose);
          } else if (PasteStore.isUrl(saved)) {
            status = "302 Found";
            sendRedirect(out, saved.trim(), connectionClose);
          } else {
            status = "200 OK";
            sendResponse(out, status, "text/plain; charset=utf-8",
                saved.getBytes(StandardCharsets.UTF_8), acceptEncoding, true, connectionClose);
          }
        } else if (method.equals("GET") && path.startsWith("/echo/")) {
          String body = path.substring("/echo/".length());
          status = "200 OK";
          sendResponse(out, status, "text/plain", body.getBytes(StandardCharsets.UTF_8), acceptEncoding, true,
              connectionClose);
        } else if (method.equals("GET") && path.equals("/user-agent")) {
          status = "200 OK";
          sendResponse(out, status, "text/plain", userAgent.getBytes(StandardCharsets.UTF_8), acceptEncoding, true,
              connectionClose);
        } else if (method.equals("GET") && path.equals("/files") && directory != null) {
          Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
          String jsonList;
          try (Stream<Path> files = Files.list(baseDirPath)) {
            jsonList = files
                .filter(Files::isRegularFile)
                .map(p -> "\"" + p.getFileName().toString().replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
                .sorted()
                .collect(Collectors.joining(",", "[", "]"));
          }
          status = "200 OK";
          sendResponse(out, status, "application/json; charset=utf-8", jsonList.getBytes(StandardCharsets.UTF_8),
              acceptEncoding, true, connectionClose);
        } else if (method.equals("GET") && path.startsWith("/files/") && directory != null) {
          String fileName = URLDecoder.decode(path.substring("/files/".length()), StandardCharsets.UTF_8);
          Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
          Path targetFilePath = baseDirPath.resolve(fileName).normalize();

          if (targetFilePath.startsWith(baseDirPath) && Files.isRegularFile(targetFilePath)) {
            // Stream full file or 206 Partial Content slice via MediaStreamer.java
            status = MediaStreamer.serveFile(
                out, targetFilePath, rangeHeader, clientSocket.getRemoteSocketAddress().toString(), connectionClose);
          } else {
            status = "404 Not Found";
            sendEmptyResponse(out, status, connectionClose);
          }
        } else if (method.equals("POST") && path.startsWith("/files/") && directory != null) {
          String fileName = URLDecoder.decode(path.substring("/files/".length()), StandardCharsets.UTF_8);
          Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
          Path targetFilePath = baseDirPath.resolve(fileName).normalize();

          if (targetFilePath.startsWith(baseDirPath)) {
            Files.createDirectories(targetFilePath.getParent());
            Files.write(targetFilePath, requestBody);
            status = "201 Created";
            sendEmptyResponse(out, status, connectionClose);
            System.out.println("Saved uploaded file: " + targetFilePath + " (" + requestBody.length + " bytes)");
          } else {
            status = "404 Not Found";
            sendEmptyResponse(out, status, connectionClose);
          }
        } else if (method.equals("GET")) {
          status = serveStaticFile(out, path, acceptEncoding, connectionClose);
        } else {
          status = "404 Not Found";
          sendEmptyResponse(out, status, connectionClose);
        }

        System.out.println("[" + clientSocket.getRemoteSocketAddress() + "] " + method + " " + path + " -> " + status);

        if (connectionClose == true) {
          closeSocket(clientSocket, out);
          break;
        }
      }
    } catch (IOException e) {
      System.err.println("Client handling error: " + e.getMessage());
    } finally {
      SystemMonitor.clientDisconnected();
    }
  }

  private static void sendRedirect(OutputStream out, String location, boolean connectionClose) throws IOException {
    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 302 Found\r\n");
    headers.append("Location: ").append(location).append("\r\n");
    if (connectionClose) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: 0\r\n\r\n");
    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));
    out.flush();
  }

  private static String readLine(InputStream in) throws IOException {
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    int b;
    while ((b = in.read()) != -1) {
      if (b == '\n') {
        break;
      }
      if (b != '\r') {
        buffer.write(b);
      }
    }
    if (b == -1 && buffer.size() == 0) {
      return null;
    }
    return buffer.toString(StandardCharsets.UTF_8);
  }

  private static void sendResponse(
      OutputStream out,
      String status,
      String contentType,
      byte[] body,
      String acceptEncoding,
      boolean useCompression,
      boolean connectionClose) throws IOException {

    byte[] responseBody = body;
    String matchedEncoding = null;

    if (useCompression && acceptEncoding != null && body.length > 0) {
      for (String token : acceptEncoding.split(",")) {
        String enc = token.trim().toLowerCase();
        if (enc.equals("gzip")) {
          responseBody = compressDataByGzip(body);
          matchedEncoding = "gzip";
          break;
        } else if (enc.equals("deflate")) {
          responseBody = compressDataByDeflate(body);
          matchedEncoding = "deflate";
          break;
        }
      }
      if (matchedEncoding != null) {
        System.out.println(
            "  Compressed response (" + matchedEncoding + "): " + body.length + " -> " + responseBody.length
                + " bytes");
      }
    }

    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 ").append(status).append("\r\n");
    headers.append("Content-Type: ").append(contentType).append("\r\n");
    if (matchedEncoding != null) {
      headers.append("Content-Encoding: ").append(matchedEncoding).append("\r\n");
    }
    if (connectionClose == true) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: ").append(responseBody.length).append("\r\n\r\n");

    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));
    out.write(responseBody);
    out.flush();
  }

  private static void sendEmptyResponse(
      OutputStream out,
      String status,
      boolean connectionClose) throws IOException {
    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 ").append(status).append("\r\n");
    if (connectionClose == true) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: 0\r\n\r\n");
    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));
    out.flush();
  }

  private static byte[] compressDataByGzip(byte[] data) throws IOException {
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(bos)) {
      gzip.write(data);
    }
    return bos.toByteArray();
  }

  private static byte[] compressDataByDeflate(byte[] data) throws IOException {
    ByteArrayOutputStream bos = new ByteArrayOutputStream();
    try (DeflaterOutputStream deflate = new DeflaterOutputStream(bos, true)) {
      deflate.write(data);
    }
    return bos.toByteArray();
  }

  private static void printLanUrls() {
    try {
      Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
      while (interfaces.hasMoreElements()) {
        NetworkInterface nif = interfaces.nextElement();
        if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) {
          continue;
        }
        Enumeration<InetAddress> addresses = nif.getInetAddresses();
        while (addresses.hasMoreElements()) {
          InetAddress addr = addresses.nextElement();
          if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
            System.out.println("LAN URL (" + nif.getDisplayName() + "): http://" + addr.getHostAddress() + ":4221");
          }
        }
      }
    } catch (Exception e) {
      System.out.println("Could not detect LAN IP: " + e.getMessage());
    }
  }

  // Resolves the default "uploads" folder relative to either the project root
  // (codecrafters-http-server-java/) or the parent workspace folder.
  private static String resolveDefaultUploadDir() {
    Path projectDir = Paths.get("codecrafters-http-server-java");
    if (Files.isDirectory(projectDir)) {
      return projectDir.resolve("uploads").toAbsolutePath().normalize().toString();
    }
    return Paths.get("uploads").toAbsolutePath().normalize().toString();
  }

  private static void ensureDirectoryExists(String dir) {
    if (dir == null) {
      return;
    }
    try {
      Files.createDirectories(Paths.get(dir).toAbsolutePath().normalize());
    } catch (IOException e) {
      System.err.println("Could not create upload directory " + dir + ": " + e.getMessage());
    }
  }

  private static Path resolveStaticDir() {
    Path direct = Paths.get("public").toAbsolutePath().normalize();
    if (Files.isDirectory(direct)) {
      return direct;
    }
    Path nested = Paths.get("codecrafters-http-server-java", "public").toAbsolutePath().normalize();
    if (Files.isDirectory(nested)) {
      return nested;
    }
    return direct;
  }

  private static String serveStaticFile(
      OutputStream out,
      String requestPath,
      String acceptEncoding,
      boolean connectionClose) throws IOException {
    String cleanPath = requestPath.split("\\?", 2)[0];
    String relative = cleanPath.startsWith("/") ? cleanPath.substring(1) : cleanPath;
    Path target = staticDir.resolve(relative).normalize();

    if (target.startsWith(staticDir) && Files.isRegularFile(target)) {
      String contentType = MediaStreamer.getContentType(target);
      boolean compressible = contentType.startsWith("text/")
          || contentType.contains("javascript")
          || contentType.contains("json")
          || contentType.contains("svg+xml");
      byte[] fileBytes = Files.readAllBytes(target);
      System.out.println(
          "  Serving static file: " + target.getFileName() + " (" + fileBytes.length + " bytes, " + contentType + ")");
      sendResponse(out, "200 OK", contentType, fileBytes, acceptEncoding, compressible, connectionClose);
      return "200 OK";
    }

    sendEmptyResponse(out, "404 Not Found", connectionClose);
    return "404 Not Found";
  }

  private static void closeSocket(Socket clientSocket, OutputStream out) throws IOException {
    try {
      clientSocket.close();// main line to close the socket
      System.out
          .println("Closed connection: " + clientSocket.getRemoteSocketAddress());
    } catch (Exception e) {
      System.out.println(
          "Error closing connection for " + clientSocket.getRemoteSocketAddress() + ": " + e.getMessage());
    }
  }
}
