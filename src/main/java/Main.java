import java.io.*;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public class Main {
  public static void main(String[] args) {
    System.out.println("Logs from your program will appear here!");

    try {
      ServerSocket serverSocket = new ServerSocket();
      serverSocket.setReuseAddress(true);
      serverSocket.bind(new InetSocketAddress(4221));

      while (true) {
        Socket clientSocket = serverSocket.accept();// accepting all the requests sent from the client side
        System.out.println("Accepted new connection");

        // Handle connection using try-with-resources for automatic closing
        try (
            BufferedReader reader = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
            OutputStream out = clientSocket.getOutputStream()) {
          String requestLine = reader.readLine();
          if (requestLine != null) {
            String parts[] = requestLine.split(" ");
            String path = parts.length > 1 ? parts[1] : "/";
            if (path.equals("/")) {
              String response = "HTTP/1.1 200 OK\r\n\r\n";
              out.write(response.getBytes());
              out.flush();
            } else if (path.equals("/echo")) {
              String[] segments = path.split("/");
              if (segments.length > 1) {
                String string = segments[segments.length - 1];
                String body = string.length() > 0 ? string : "";
                String response = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n\r\n" + body;
                out.write(response.getBytes());
                out.flush();
              } else if (path.contains("/echo/")) {
                String body = path.split("/")[2];
                String response = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " + body.length()
                    + "\r\n\r\n" + body;
                out.write(response.getBytes());
                out.flush();
              }
            } else {
              out.write("HTTP/1.1 404 Not Found\r\n\r\n".getBytes());
              out.flush();
            }

          }
        } catch (IOException e) {
          System.out.println("Error handling client connection: " + e.getMessage());
        }
      }
    } catch (IOException e) {
      System.out.println("IOException: " + e.getMessage());
    }
  }
}
