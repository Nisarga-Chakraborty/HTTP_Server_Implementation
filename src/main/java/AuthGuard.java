import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Handles HTTP Basic Authentication (PIN / password lock) for protected routes.
 */
public class AuthGuard {
  // =========================================================================
  // PIN / Password configuration:
  // Set AUTH_PIN to "" (empty string) to disable the password prompt.
  // When enabled, browsers prompt for Username (anything) and Password
  // (AUTH_PIN).
  // =========================================================================
  public static final String AUTH_PIN = "";// set ur password here if needed

  /**
   * Returns true if the given request path requires authentication.
   */
  public static boolean isProtectedPath(String path) {
    return path.equals("/files")
        || path.startsWith("/files/")
        || path.equals("/stats")
        || path.equals("/now-playing")
        || path.equals("/paste");
  }

  /**
   * Validates the incoming "Authorization: Basic <base64>" header against
   * AUTH_PIN.
   */
  public static boolean isAuthorized(String authHeader) {
    if (AUTH_PIN == null || AUTH_PIN.isEmpty()) {
      return true;
    }
    if (authHeader == null || !authHeader.startsWith("Basic ")) {
      return false;
    }
    try {
      String encoded = authHeader.substring("Basic ".length()).trim();
      String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
      int colonIndex = decoded.indexOf(':');
      if (colonIndex < 0) {
        return false;
      }
      String password = decoded.substring(colonIndex + 1);
      return AUTH_PIN.equals(password);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  /**
   * Sends a 401 Unauthorized response so browsers show a login/PIN prompt.
   */
  public static void sendUnauthorized(OutputStream out, boolean connectionClose) throws IOException {
    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 401 Unauthorized\r\n");
    headers.append("WWW-Authenticate: Basic realm=\"Java HTTP Server\"\r\n");
    if (connectionClose) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: 0\r\n\r\n");
    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));
    out.flush();
  }
}
