import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Main {
  public static void main(String[] args) {
    // You can use print statements as follows for debugging, they'll be visible
    // when running tests.
    System.out.println("Logs from your program will appear here!");

    try {
      // Create a server socket to listen on port 4221
      ServerSocket serverSocket = new ServerSocket(4221);

      // Since the tester restarts your program quite often, setting SO_REUSEADDR
      // ensures that we don't run into 'Address already in use' errors
      serverSocket.setReuseAddress(true);

      // Wait for connection from client.
      Socket clientSocket = serverSocket.accept();
      System.out.println("accepted new connection");
      // getting an HTTP request and responding with 200
      BufferedReader reader = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));
      if (reader != null) {
        String str = reader.readLine();
        // in the below line i have already written true so i dont need to write
        // pw.flush() here
        PrintWriter pw = new PrintWriter(clientSocket.getOutputStream(), true);// here i am creating an print writer
                                                                               // object to send a response to the
                                                                               // client
        pw.println("HTTP/1.1 200 OK\n\n"); // here i am sending the response to the client
      }

      clientSocket.close();
      serverSocket.close();
    } catch (IOException e) {
      System.out.println("IOException: " + e.getMessage());
    }
  }
}
