import java.security.SecureRandom;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory URL shortener and text pastebin.
 * Stores snippets/URLs in a thread-safe map keyed by short random codes.
 */
public class PasteStore {
  private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";
  private static final int CODE_LENGTH = 5;
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final ConcurrentHashMap<String, String> STORE = new ConcurrentHashMap<>();

  /**
   * Saves a text snippet or URL and returns its generated short code.
   */
  public static String save(String content) {
    String code = generateCode();
    STORE.put(code, content);
    return code;
  }

  /**
   * Retrieves the stored text or URL for a code, or null if not found.
   */
  public static String get(String code) {
    return STORE.get(code);
  }

  /**
   * Returns true if the stored content looks like an HTTP/HTTPS URL (for 302 redirects).
   */
  public static boolean isUrl(String content) {
    String trimmed = content.trim();
    return trimmed.startsWith("http://") || trimmed.startsWith("https://");
  }

  private static String generateCode() {
    String code;
    do {
      StringBuilder sb = new StringBuilder(CODE_LENGTH);
      for (int i = 0; i < CODE_LENGTH; i++) {
        sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
      }
      code = sb.toString();
    } while (STORE.containsKey(code));
    return code;
  }
}
