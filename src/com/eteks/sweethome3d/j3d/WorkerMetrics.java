package com.eteks.sweethome3d.j3d;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import static java.lang.foreign.ValueLayout.*;

/** One process only. CPU is a share of the machine, GPU is its busiest Windows GPU engine. */
public final class WorkerMetrics implements AutoCloseable {
  private final ProcessHandle process;
  private long previousCpu = -1, previousTime;
  private double cpu = -1, gpu = -1;
  private boolean active;
  private WindowsCounters counters;

  public WorkerMetrics(ProcessHandle process, boolean gpuCounters) {
    this.process = process;
    if (gpuCounters && windows()) {
      try { counters = new WindowsCounters(process.pid()); }
      catch (RuntimeException | LinkageError unavailable) { /* Driver or PDH unavailable. */ }
    }
  }

  static boolean windows() {
    return System.getProperty("os.name", "").startsWith("Windows") && ADDRESS.byteSize() == 8;
  }

  public void sample(long now) {
    long time = process.info().totalCpuDuration().map(java.time.Duration::toNanos).orElse(-1L);
    active = time > previousCpu && previousCpu >= 0;
    cpu = time >= previousCpu && previousCpu >= 0 && now > previousTime
        ? Math.min(100, 100.0 * (time - previousCpu) / (now - previousTime)
            / Runtime.getRuntime().availableProcessors()) : -1;
    previousTime = now;
    previousCpu = time;
    if (counters != null) {
      try { gpu = counters.read(); }
      catch (RuntimeException | LinkageError unavailable) { gpu = -1; close(); }
    }
    active |= gpu > 0;
  }

  public double cpu() { return cpu; }
  public double gpu() { return gpu; }
  boolean active() { return active; }

  @Override public void close() {
    if (counters != null) {
      counters.close();
      counters = null;
    }
  }

  // Loaded lazily. All calls are from a single renderer thread, never the Swing thread.
  private static final class WindowsCounters {
    private static final SymbolLookup LIB = SymbolLookup.libraryLookup(
        Path.of(System.getenv("SystemRoot"), "System32", "pdh.dll"), Arena.global());
    private static MethodHandle function(String name, MemoryLayout... types) {
      return Linker.nativeLinker().downcallHandle(LIB.find(name).orElseThrow(),
          FunctionDescriptor.of(JAVA_INT, types));
    }
    private static final MethodHandle OPEN = function("PdhOpenQueryW", ADDRESS, JAVA_LONG, ADDRESS);
    private static final MethodHandle ADD = function("PdhAddEnglishCounterW", ADDRESS, ADDRESS, JAVA_LONG, ADDRESS);
    private static final MethodHandle COLLECT = function("PdhCollectQueryData", ADDRESS);
    private static final MethodHandle READ = function("PdhGetFormattedCounterArrayW", ADDRESS, JAVA_INT,
        ADDRESS, ADDRESS, ADDRESS);
    private static final MethodHandle CLOSE = function("PdhCloseQuery", ADDRESS);
    private static int call(MethodHandle handle, Object... args) {
      try { return (int)handle.invokeWithArguments(args); }
      catch (Throwable ex) { throw new IllegalStateException(ex); }
    }

    private final String prefix;
    private final MemorySegment query, counter;

    WindowsCounters(long pid) {
      prefix = "pid_" + pid + "_";
      try (Arena arena = Arena.ofConfined()) {
        var pointer = arena.allocate(ADDRESS);
        if (call(OPEN, MemorySegment.NULL, 0L, pointer) != 0) throw new IllegalStateException();
        query = pointer.get(ADDRESS, 0);
        try {
          var path = arena.allocateFrom("\\GPU Engine(*)\\Utilization Percentage", StandardCharsets.UTF_16LE);
          if (call(ADD, query, path, 0L, pointer) != 0) throw new IllegalStateException();
          counter = pointer.get(ADDRESS, 0);
        } catch (RuntimeException ex) {
          close();
          throw ex;
        }
      }
    }

    double read() {
      if (call(COLLECT, query) != 0) return -1;
      try (Arena arena = Arena.ofConfined()) {
        var size = arena.allocate(JAVA_INT);
        var count = arena.allocate(JAVA_INT);
        // PDH_FMT_DOUBLE, PDH_MORE_DATA. PDH returns an array followed by its UTF-16 names.
        if (call(READ, counter, 0x200, size, count, MemorySegment.NULL) != 0x800007d2) return -1;
        int bytes = size.get(JAVA_INT, 0);
        if (bytes <= 0 || bytes > 16 * 1024 * 1024) return -1;
        var data = arena.allocate(bytes, 8);
        if (call(READ, counter, 0x200, size, count, data) != 0) return -1;
        double busiest = -1;
        // x64 PDH_FMT_COUNTERVALUE_ITEM_W: instance pointer, status (+padding), double.
        for (int i = 0; i < count.get(JAVA_INT, 0); i++) {
          long offset = i * 24L;
          int status = data.get(JAVA_INT, offset + 8);
          if (status != 0 && status != 1) continue;
          long name = data.get(ADDRESS, offset).address() - data.address();
          if (name < 0 || name >= bytes || !data.getString(name, StandardCharsets.UTF_16LE).startsWith(prefix))
            continue;
          double usage = data.get(JAVA_DOUBLE, offset + 16);
          if (Double.isFinite(usage) && usage >= 0) busiest = Math.max(busiest, Math.min(usage, 100));
        }
        return busiest;
      }
    }

    void close() { call(CLOSE, query); }
  }
}
