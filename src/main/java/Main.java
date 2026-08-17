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
            String response = "HTTP/1.1 200 OK\r\n\r\n";
            out.write(response.getBytes());
            out.flush();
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
