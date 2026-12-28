package com.eteks.sweethome3d.j3d;

import java.awt.image.BufferedImage;
import java.util.concurrent.*;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.tools.URLContent;

public class CyclesProgressTest {
  public static void main(String[] args) {
    try {
      check();
      if (args.length != 0) {
        if ("--stall".equals(args[0])) stall();
        else live("--8k".equals(args[0]));
      }
      System.out.println("Cycles progress OK");
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
  static void check() {
    var p = new CyclesProgress(0, "CPU");
    p.message("| Rendered 0/2 Tiles, Sample 24/24", 0);
    p.message("| Rendered 1/2 Tiles, Sample 24/24", 1);
    p.tick(2, 80, -1, true, false);
    if (p.status().fraction() != .5) throw new AssertionError(p.status());
    p.message("| Remaining: 01:02:03.50 | Rendered 1/2 Tiles, Sample 12/24", 3);
    long later = TimeUnit.MINUTES.toNanos(45);
    p.tick(later, 88, -1, true, false);
    var s = p.status();
    if (s.fraction() != .75 || s.remainingMillis() != 3723500 || s.idle() || !s.quiet())
      throw new AssertionError(s);
    p.tick(later * 2, 0, -1, false, false);
    if (!p.status().idle()) throw new AssertionError();
    p.tick(later * 3, 0, -1, false, true);
    if (p.status().idle() || p.status().quiet()) throw new AssertionError();
    var unknown = new CyclesProgress(0, "GPU");
    unknown.tick(later, 0, -1, false, false);
    if (unknown.status().idle()) throw new AssertionError();
    long quiet = CyclesRenderer.PREVIEW_QUIET_NANOS;
    var preview = new CyclesProgress(0, "GPU", quiet);
    preview.tick(quiet, 0, -1, false, false);
    if (preview.status().idle() || !preview.status().quiet() || preview.retry)
      throw new AssertionError("Missing metrics must only offer a retry");
    preview.message("| Sample 1/3", quiet + 1);
    preview.tick(quiet + 2, 0, 60, true, false);
    if (preview.status().quiet() || preview.retry) throw new AssertionError("Did not recover from silence");
  }

  // CheckCyclesRetry supplies a silent first process followed by an unmodified worker.
  static void stall() throws Exception {
    var home = new com.eteks.sweethome3d.model.Home();
    var worker = new CyclesRenderer(home, null, AbstractPhotoRenderer.Quality.LOW);
    worker.monitorVideo();
    var task = new FutureTask<Void>(() -> {
      worker.render(new BufferedImage(160, 90, BufferedImage.TYPE_INT_RGB), home.getCamera(), null);
      return null;
    });
    Thread.ofPlatform().start(task);
    try {
      long start = System.nanoTime();
      while (!task.isDone()) {
        var s = worker.status();
        long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - start);
        if (s != null && s.idle()) {
          if (seconds < 119) throw new AssertionError("Premature idle warning");
          System.out.println("Silent worker detected at " + seconds + " s. Retrying this frame.");
          worker.retryFrame();
          task.get(60, TimeUnit.SECONDS);
          if (worker.status().idle()) throw new AssertionError("Stale warning");
          return;
        }
        if (seconds > 170) throw new AssertionError("Missed idle warning: " + s);
        Thread.sleep(200);
      }
      task.get();
      throw new AssertionError("Expected stalled first worker");
    } finally { worker.dispose(); }
  }

  static void live(boolean large) throws Exception {
    var prefs = new DefaultUserPreferences();
    var url = prefs.getHomeExamples().stream().map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(s -> s.endsWith("/Studio.xml")).findFirst().orElseThrow();
    var home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(url);
    home.setCamera(home.getObserverCamera());
    var renderer = new CyclesRenderer(home, null, AbstractPhotoRenderer.Quality.PHOTOREALISTIC);
    renderer.monitorVideo();
    if (large && ((com.sun.management.OperatingSystemMXBean)java.lang.management.ManagementFactory
        .getOperatingSystemMXBean()).getFreeMemorySize() < 4096L * 1024 * 1024)
      throw new IllegalStateException("Insufficient free memory for the optional 8K stress check");
    var frame = new BufferedImage(large ? 7680 : 720, large ? 4320 : 405, BufferedImage.TYPE_INT_RGB);
    boolean requested = false, paused = false, measured = false;
    var task = new FutureTask<Void>(() -> { renderer.render(frame, home.getCamera(), null); return null; });
    Thread.ofPlatform().start(task);
    try {
      long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(4);
      CyclesProgress.Status previous = null;
      while (!task.isDone()) {
        if (System.nanoTime() > deadline) throw new AssertionError("Test watchdog");
        Thread.sleep(100);
        var s = renderer.status();
        if (s == null || s.equals(previous)) continue;
        System.out.println(s);
        previous = s;
        measured |= s.cpu() > 0;
        if (!requested && s.sample() > 0 && s.fraction() < 1) {
          renderer.setPaused(true);
          requested = true;
        } else if (s.paused()) {
          Thread.sleep(1500);
          if (!s.equals(renderer.status())) throw new AssertionError("Pause did not hold");
          paused = true;
          if (large) {
            if (s.samples() != 128) throw new AssertionError("Unexpected photorealistic preset");
            renderer.stop();
            try {
              task.get(10, TimeUnit.SECONDS);
              throw new AssertionError("Unexpected completion while stopped");
            } catch (ExecutionException cancelled) {
              if (!(cancelled.getCause() instanceof java.io.InterruptedIOException)) throw cancelled;
            }
            System.out.println("7680 x 4320 Cycles Photorealistic paused and stopped in frame one");
            return;
          }
          renderer.setPaused(false);
        }
      }
      task.get();
      if (!requested || !measured || WorkerMetrics.windows() && !paused) throw new AssertionError("Missing telemetry or pause");
    } finally { renderer.dispose(); }
  }
}
