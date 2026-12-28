import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Serves files with MIME type detection and HTTP Range (206 Partial Content)
 * support so browsers can stream and seek audio/video files.
 */
public class MediaStreamer {
  private static final int CHUNK_SIZE = 64 * 1024; // 64 KB streaming buffer stored in RAM for each concurrent request

  /**
   * Serves a full file (200 OK) or a byte slice (206 Partial Content) if a
   * Range header is present. Returns the HTTP status string for logging.
   */
  public static String serveFile(
      OutputStream out,
      Path filePath,
      String rangeHeader,
      String clientAddress,
      boolean connectionClose) throws IOException {

    long fileSize = Files.size(filePath);
    String contentType = getContentType(filePath);
    String fileName = filePath.getFileName().toString();

    // If no Range header is sent, stream the entire file with Accept-Ranges
    // advertised
    if (rangeHeader == null || !rangeHeader.toLowerCase().startsWith("bytes=")) {
      NowPlayingTracker.recordStream(fileName, contentType, clientAddress, 0, fileSize);
      StringBuilder headers = new StringBuilder();
      headers.append("HTTP/1.1 200 OK\r\n");
      headers.append("Content-Type: ").append(contentType).append("\r\n");
      headers.append("Accept-Ranges: bytes\r\n");
      if (connectionClose) {
        headers.append("Connection: close\r\n");
      }
      headers.append("Content-Length: ").append(fileSize).append("\r\n\r\n");
      out.write(headers.toString().getBytes(StandardCharsets.UTF_8));

      streamSlice(out, filePath, 0, fileSize);
      out.flush();
      return "200 OK";
    }

    // Parse "bytes=<start>-<end>" (end is optional, e.g. "bytes=0-")
    String rangeSpec = rangeHeader.substring("bytes=".length()).split(",")[0].trim();
    String[] bounds = rangeSpec.split("-", 2);
    long start;
    long end;

    try {
      if (bounds[0].isEmpty()) {
        // Suffix range: "bytes=-500" means last 500 bytes
        long suffixLen = Long.parseLong(bounds[1]);
        start = Math.max(0, fileSize - suffixLen);
        end = fileSize - 1;
      } else {
        start = Long.parseLong(bounds[0]);
        end = (bounds.length > 1 && !bounds[1].isEmpty())
            ? Math.min(Long.parseLong(bounds[1]), fileSize - 1)
            : fileSize - 1;
      }
    } catch (NumberFormatException e) {
      return sendRangeNotSatisfiable(out, fileSize, connectionClose);
    }

    if (start < 0 || start >= fileSize || end < start) {
      return sendRangeNotSatisfiable(out, fileSize, connectionClose);
    }

    long contentLength = end - start + 1;
    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 206 Partial Content\r\n");
    headers.append("Content-Type: ").append(contentType).append("\r\n");
    headers.append("Accept-Ranges: bytes\r\n");
    headers.append("Content-Range: bytes ").append(start).append("-").append(end).append("/").append(fileSize)
        .append("\r\n");
    if (connectionClose) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: ").append(contentLength).append("\r\n\r\n");
    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));

    streamSlice(out, filePath, start, contentLength);
    out.flush();
    NowPlayingTracker.recordStream(fileName, contentType, clientAddress, start, fileSize);
    System.out.println("  Streamed byte range: " + start + "-" + end + "/" + fileSize + " (" + contentType + ")");
    return "206 Partial Content";
  }

  /**
   * Streams `length` bytes starting at `offset` without loading the whole file
   * into RAM.
   */
  private static void streamSlice(OutputStream out, Path filePath, long offset, long length) throws IOException {
    try (RandomAccessFile raf = new RandomAccessFile(filePath.toFile(), "r")) {
      raf.seek(offset);
      byte[] buffer = new byte[CHUNK_SIZE];
      long remaining = length;
      while (remaining > 0) {
        int toRead = (int) Math.min(buffer.length, remaining);
        int read = raf.read(buffer, 0, toRead);
        if (read == -1) {
          break;
        }
        out.write(buffer, 0, read);
        remaining = remaining - read;
      }
    }
  }

  private static String sendRangeNotSatisfiable(OutputStream out, long fileSize, boolean connectionClose)
      throws IOException {
    StringBuilder headers = new StringBuilder();
    headers.append("HTTP/1.1 416 Range Not Satisfiable\r\n");
    headers.append("Content-Range: bytes */").append(fileSize).append("\r\n");
    if (connectionClose) {
      headers.append("Connection: close\r\n");
    }
    headers.append("Content-Length: 0\r\n\r\n");
    out.write(headers.toString().getBytes(StandardCharsets.UTF_8));
    out.flush();
    return "416 Range Not Satisfiable";
  }

  /**
   * Maps common file extensions to MIME types for browser rendering and
   * streaming.
   */
  public static String getContentType(Path filePath) {
    String name = filePath.getFileName().toString().toLowerCase();
    if (name.endsWith(".html") || name.endsWith(".htm")) {
      return "text/html; charset=utf-8";
    } else if (name.endsWith(".css")) {
      return "text/css; charset=utf-8";
    } else if (name.endsWith(".js")) {
      return "application/javascript; charset=utf-8";
    } else if (name.endsWith(".json")) {
      return "application/json; charset=utf-8";
    } else if (name.endsWith(".txt") || name.endsWith(".md")) {
      return "text/plain; charset=utf-8";
    } else if (name.endsWith(".pdf")) {
      return "application/pdf";
    } else if (name.endsWith(".png")) {
      return "image/png";
    } else if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
      return "image/jpeg";
    } else if (name.endsWith(".gif")) {
      return "image/gif";
    } else if (name.endsWith(".svg")) {
      return "image/svg+xml";
    } else if (name.endsWith(".ico")) {
      return "image/x-icon";
    } else if (name.endsWith(".mp4")) {
      return "video/mp4";
    } else if (name.endsWith(".webm")) {
      return "video/webm";
    } else if (name.endsWith(".mp3")) {
      return "audio/mpeg";
    } else if (name.endsWith(".wav")) {
      return "audio/wav";
    } else if (name.endsWith(".ogg")) {
      return "audio/ogg";
    }
    return "application/octet-stream";
  }
}
