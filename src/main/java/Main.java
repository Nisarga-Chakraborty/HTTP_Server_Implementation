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
      String requestLine = reader.readLine();
      if (requestLine == null || requestLine.isBlank()) {
        return;
      }

      String[] parts = requestLine.split(" ");
      if (parts.length < 2) {
        sendNotFound(out);
        return;
      }

      String method = parts[0];
      String path = parts[1];

      // Read headers
      String userAgent = "";
      String line;
      while ((line = reader.readLine()) != null && !line.isEmpty()) {
        if (line.toLowerCase().startsWith("user-agent:")) {
          userAgent = line.substring(line.indexOf(":") + 1).trim();
        }
      }

      if (path.equals("/")) {
        sendResponse(out, "200 OK", "text/plain", new byte[0]);
      } else if (path.startsWith("/echo/")) {
        String body = path.substring("/echo/".length());
        sendResponse(out, "200 OK", "text/plain", body.getBytes(StandardCharsets.UTF_8));
      } else if (path.equals("/user-agent")) {
        sendResponse(out, "200 OK", "text/plain", userAgent.getBytes(StandardCharsets.UTF_8));
      } else if (path.startsWith("/files/") && directory != null) {
        String fileName = path.substring("/files/".length());
        Path baseDirPath = Paths.get(directory).toAbsolutePath().normalize();
        Path targetFilePath = baseDirPath.resolve(fileName).normalize();

        // Prevent path traversal outside base directory
        if (targetFilePath.startsWith(baseDirPath) && Files.isRegularFile(targetFilePath)) {
          byte[] fileBytes = Files.readAllBytes(targetFilePath);
          sendResponse(out, "200 OK", "application/octet-stream", fileBytes);
        } else {
          sendNotFound(out);
        }
      } else {
        sendNotFound(out);
      }
    } catch (IOException e) {
      System.err.println("Client handling error: " + e.getMessage());
    }
  }

  private static void sendResponse(OutputStream out, String status, String contentType, byte[] body)
      throws IOException {
    String headers = "HTTP/1.1 " + status + "\r\n" +
        "Content-Type: " + contentType + "\r\n" +
        "Content-Length: " + body.length + "\r\n\r\n";
    out.write(headers.getBytes(StandardCharsets.UTF_8));
    if (body.length > 0) {
      out.write(body);
    }
    out.flush();
  }

  private static void sendNotFound(OutputStream out) throws IOException {
    out.write("HTTP/1.1 404 Not Found\r\n\r\n".getBytes(StandardCharsets.UTF_8));
    out.flush();
  }
}