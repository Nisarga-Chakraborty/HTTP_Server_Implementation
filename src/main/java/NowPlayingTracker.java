import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks video and audio files currently being streamed by clients on the server.
 * Used by GET /now-playing so any user can see what is playing right now.
 */
public class NowPlayingTracker {
  // Consider a stream "currently playing" if it received a request/chunk within the last 30 seconds
  private static final long ACTIVE_WINDOW_MS = 30_000;

  private static final ConcurrentHashMap<String, StreamSession> SESSIONS = new ConcurrentHashMap<>();

  private static class StreamSession {
    final String fileName;
    final String mediaType;
    final String client;
    volatile long positionByte;
    volatile long totalBytes;
    volatile long lastUpdatedMs;

    StreamSession(String fileName, String mediaType, String client, long positionByte, long totalBytes) {
      this.fileName = fileName;
      this.mediaType = mediaType;
      this.client = client;
      this.positionByte = positionByte;
      this.totalBytes = totalBytes;
      this.lastUpdatedMs = System.currentTimeMillis();
    }
  }

  /**
   * Records or updates an active audio/video stream for a client.
   */
  public static void recordStream(
      String fileName,
      String contentType,
      String client,
      long startByte,
      long totalBytes) {
    if (contentType == null || (!contentType.startsWith("video/") && !contentType.startsWith("audio/"))) {
      return;
    }
    String mediaType = contentType.startsWith("video/") ? "video" : "audio";
    String key = client + "|" + fileName;
    SESSIONS.compute(key, (k, existing) -> {
      if (existing == null) {
        return new StreamSession(fileName, mediaType, client, startByte, totalBytes);
      }
      existing.positionByte = startByte;
      existing.totalBytes = totalBytes;
      existing.lastUpdatedMs = System.currentTimeMillis();
      return existing;
    });
  }

  /**
   * Builds a JSON list of all currently active media streams on the server.
   */
  public static String buildNowPlayingJson() {
    long now = System.currentTimeMillis();
    List<String> items = new ArrayList<>();

    for (Map.Entry<String, StreamSession> entry : SESSIONS.entrySet()) {
      StreamSession s = entry.getValue();
      long ageMs = now - s.lastUpdatedMs;
      if (ageMs > ACTIVE_WINDOW_MS) {
        SESSIONS.remove(entry.getKey(), s);
        continue;
      }
      double percent = s.totalBytes > 0 ? (s.positionByte * 100.0) / s.totalBytes : 0.0;
      long secondsAgo = ageMs / 1000;
      items.add(String.format(
          Locale.US,
          "{\"fileName\":\"%s\",\"mediaType\":\"%s\",\"client\":\"%s\",\"percent\":%.1f,\"secondsAgo\":%d}",
          escapeJson(s.fileName),
          escapeJson(s.mediaType),
          escapeJson(s.client),
          percent,
          secondsAgo));
    }

    return "{\"activeCount\":" + items.size() + ",\"streams\":[" + String.join(",", items) + "]}";
  }

  private static String escapeJson(String value) {
    return value.replace("\\", "\\\\").replace("\"", "\\\"");
  }
}
