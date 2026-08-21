import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Main {
  public static void main(String[] args) {
    System.out.println("Logs from your program will appear here!");

    // Thread pool to handle multiple client connections concurrently
    // If using Java 21+: Executors.newVirtualThreadPerTaskExecutor() is ideal
    ExecutorService executorService = Executors.newFixedThreadPool(100);

    try (ServerSocket serverSocket = new ServerSocket()) {
      serverSocket.setReuseAddress(true);
      serverSocket.bind(new InetSocketAddress(4221));

      while (true) {
        Socket clientSocket = serverSocket.accept();
        System.out.println("Accepted new connection");

        // Submit each connection to the thread pool so accept() can immediately loop
        // back
        executorService.submit(() -> handleClient(clientSocket));
      }
    } catch (IOException e) {
      System.out.println("IOException: " + e.getMessage());
    } finally {
      executorService.shutdown();
    }
  }

  private static void handleClient(Socket clientSocket) {
    try (
        clientSocket; // Automatically closes clientSocket when try block finishes
        BufferedReader reader = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
        OutputStream out = clientSocket.getOutputStream()) {

      String requestLine = reader.readLine();
      if (requestLine == null || requestLine.isEmpty()) {
        return;
      }

      String[] parts = requestLine.split(" ");
      String path = parts.length > 1 ? parts[1] : "/";

      if (path.equals("/")) {
        String response = "HTTP/1.1 200 OK\r\n\r\n";
        out.write(response.getBytes());
        out.flush();
      } else if (path.equals("/echo") || path.startsWith("/echo/")) {
        String body = path.startsWith("/echo/") ? path.substring(6) : "";
        String response = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/plain\r\n" +
            "Content-Length: " + body.length() + "\r\n\r\n" + body;
        out.write(response.getBytes());
        out.flush();
      } else if (path.equals("/user-agent")) {
        String line;
        String userAgent = "";
        while ((line = reader.readLine()) != null && !line.isEmpty()) {
          if (line.startsWith("User-Agent: ")) {
            userAgent = line.substring(12);
            // Don't break here without consuming the rest of the HTTP headers!
          }
        }
        String response = "HTTP/1.1 200 OK\r\n" +
            "Content-Type: text/plain\r\n" +
            "Content-Length: " + userAgent.length() + "\r\n\r\n" +
            userAgent;

        out.write(response.getBytes());
        out.flush();
      } else if (path.equals("/files") || path.startsWith("/files/")) {
        // Will implement files later
        out.write("HTTP/1.1 404 Not Found\r\n\r\n".getBytes());
        out.flush();
      } else {
        out.write("HTTP/1.1 404 Not Found\r\n\r\n".getBytes());
        out.flush();
      }
    } catch (IOException e) {
      System.out.println("Error handling client connection: " + e.getMessage());
    }
  }
}