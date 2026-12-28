import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tracks live server metrics (uptime, active connections, request count,
 * memory, CPU, and disk space) and formats them as JSON for GET /stats.
 */
public class SystemMonitor {
  private static final long START_TIME_MS = System.currentTimeMillis();
  private static final AtomicInteger ACTIVE_CLIENTS = new AtomicInteger(0);
  private static final AtomicLong TOTAL_REQUESTS = new AtomicLong(0);

  public static void clientConnected() {
    ACTIVE_CLIENTS.incrementAndGet();
  }

  public static void clientDisconnected() {
    ACTIVE_CLIENTS.decrementAndGet();
  }

  public static void recordRequest() {
    TOTAL_REQUESTS.incrementAndGet();
  }

  /**
   * Builds a JSON snapshot of server and host PC metrics.
   */
  public static String buildStatsJson() {
    long uptimeSeconds = (System.currentTimeMillis() - START_TIME_MS) / 1000;

    Runtime runtime = Runtime.getRuntime();
    long usedMemMB = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024);
    long maxMemMB = runtime.maxMemory() / (1024 * 1024);

    File root = new File(".");
    long freeDiskGB = root.getUsableSpace() / (1024L * 1024L * 1024L);
    long totalDiskGB = root.getTotalSpace() / (1024L * 1024L * 1024L);

    double cpuPercent = readCpuLoadPercent();

    return String.format(
        Locale.US,
        "{\"uptimeSeconds\":%d,\"activeClients\":%d,\"totalRequests\":%d,"
            + "\"usedMemoryMB\":%d,\"maxMemoryMB\":%d,"
            + "\"freeDiskGB\":%d,\"totalDiskGB\":%d,\"cpuLoadPercent\":%.1f}",
        uptimeSeconds,
        ACTIVE_CLIENTS.get(),
        TOTAL_REQUESTS.get(),
        usedMemMB,
        maxMemMB,
        freeDiskGB,
        totalDiskGB,
        cpuPercent);
  }

  private static double readCpuLoadPercent() {
    OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
    if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOsBean) {
      double load = sunOsBean.getCpuLoad();
      if (load >= 0) {
        return load * 100.0;
      }
    }
    return -1.0;
  }
}
