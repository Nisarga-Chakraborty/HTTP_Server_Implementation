import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

public class Main {
  private static String directory = null;

  public static void main(String[] args) {
    if (args.length >= 2 && args[0].equals("--directory")) {
      directory = args[1];
    }

    ExecutorService executorService = Executors.newFixedThreadPool(100);

    try (ServerSocket serverSocket = new ServerSocket()) {
      serverSocket.setReuseAddress(true);
      serverSocket.bind(new InetSocketAddress(4221));

      while (true) {
        Socket clientSocket = serverSocket.accept();
        executorService.submit(() -> handleClient(clientSocket));
      }
    } catch (IOException e) {
      System.err.println("Server error: " + e.getMessage());
    } finally {
      executorService.shutdown();
    }
  }

  private static void handleClient(Socket clientSocket) {
    try (
        clientSocket;
        BufferedReader reader = new BufferedReader(
            new InputStreamReader(clientSocket.getInputStream(), StandardCharsets.UTF_8));
        OutputStream out = clientSocket.getOutputStream()) {

      while (!clientSocket.isClosed()) {
        String requestLine = reader.readLine();
        if (requestLine == null || requestLine.isBlank()) {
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

        // Read and parse incoming headers
        String userAgent = "";
        int contentLength = 0;
        String content = "";
        String acceptEncoding = "";
        String line;

        while ((line = reader.readLine()) != null && !line.isEmpty()) {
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
          } else if (lowerLine.startsWith("connection:")) {
            if (line.substring(line.indexOf(":") + 1).trim().equalsIgnoreCase("close")) {
              connectionClose = true;
            }
          }
        }

        if (contentLength > 0) {
          char[] buffer = new char[contentLength];
          int totalRead = 0;
          while (totalRead < contentLength) {
            int read = reader.read(buffer, totalRead, contentLength - totalRead);
            if (read == -1)
              break;
            totalRead += read;
          }
          content = new String(buffer, 0, totalRead);
        }

        // Routing
        if (method.equals("GET") && path.equals("/")) {
          sendEmptyResponse(out, "200 OK", connectionClose);
        } else if (method.equals("GET") && path.startsWith("/echo/")) {
          String body = path.substring("/echo/".length());
          sendResponse(out, "200 OK", "text/plain", body.getBytes(StandardCharsets.UTF_8), acceptEncoding, true,
              connectionClose);
        } else if (method.equals("GET") && path.equals("/user-agent")) {
          sendResponse(out, "200 OK", "text/plain", userAgent.getBytes(StandardCharsets.UTF_8), acceptEncoding, true,
              connectionClose);
        } else if (method.equals("GET") && path.startsWith("/files/") && directory != null) {
          String fileName = path.substring("/files/".length());
          Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
          Path targetFilePath = baseDirPath.resolve(fileName).normalize();

          if (targetFilePath.startsWith(baseDirPath) && Files.isRegularFile(targetFilePath)) {
            byte[] fileBytes = Files.readAllBytes(targetFilePath);
            sendResponse(out, "200 OK", "application/octet-stream", fileBytes, acceptEncoding, false, connectionClose);
          } else {
            sendEmptyResponse(out, "404 Not Found", connectionClose);
          }
        } else if (method.equals("POST") && path.startsWith("/files/") && directory != null) {
          String fileName = path.substring("/files/".length());
          Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
          Path targetFilePath = baseDirPath.resolve(fileName).normalize();

          if (targetFilePath.startsWith(baseDirPath)) {
            Files.write(targetFilePath, content.getBytes(StandardCharsets.UTF_8));
            sendEmptyResponse(out, "201 Created", connectionClose);
          } else {
            sendEmptyResponse(out, "404 Not Found", connectionClose);
          }
        } else {
          sendEmptyResponse(out, "404 Not Found", connectionClose);
        }

        if (connectionClose == true) {
          closeSocket(clientSocket, out);
          break;
        }
      }
    } catch (IOException e) {
      System.err.println("Client handling error: " + e.getMessage());
    }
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

  private static void closeSocket(Socket clientSocket, OutputStream out) throws IOException {
    try {
      out.write("Connection: closed\r\n".getBytes(StandardCharsets.UTF_8));
      out.flush();
      clientSocket.close();
      System.out
          .println("closed the socket connection of a client with IP: " + clientSocket.getRemoteSocketAddress());
    } catch (Exception e) {
      System.out.println(
          "Error in closing the socket connection of a client with IP: " + clientSocket.getRemoteSocketAddress());
      out.write("Failed to close connection".getBytes(StandardCharsets.UTF_8));
      out.flush();
    }
  }
}
