package com.eteks.sweethome3d.j3d;

import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Blender's render log is advisory. Only the worker protocol completes a frame. */
public final class CyclesProgress {
  public record Status(String phase, int tile, int tiles, int sample, int samples,
                       double fraction, long remainingMillis, String device,
                       double cpu, double gpu, boolean paused, boolean idle, boolean quiet) { }
  private static final Pattern SAMPLES = Pattern.compile(
      "(?:Rendered (\\d+)/(\\d+) Tiles, )?Sample (\\d+)/(\\d+)\\s*$");
  private static final Pattern TIME = Pattern.compile("Remaining: (?:(\\d+):)?(\\d+):(\\d+(?:\\.\\d+)?)");
  private String phase = "preparing", device;
  private int completedTiles, tiles = 1, sample, samples;
  private double fraction;
  private final long quietLimit;
  private long eta = -1, lastProgress, lastActivity;
  private volatile Status status;
  volatile boolean retry;

  CyclesProgress(long now, String device) {
    this(now, device, TimeUnit.MINUTES.toNanos(10));
  }

  CyclesProgress(long now, String device, long quietLimit) {
    this.device = device;
    this.quietLimit = quietLimit;
    lastProgress = lastActivity = now;
    tick(now, -1, -1, false, false);
  }

  Status status() { return status; }

  void message(String line, long now) {
    if (line.startsWith("DEVICE ")) device = line.substring(7);
    else if (line.equals("SAVING") || line.endsWith("| Finished")) {
      phase = "saving";
      fraction = 1;
      eta = -1;
    } else if (line.endsWith("| Denoising")) {
      phase = "denoising";
      eta = -1;
    } else {
      var m = SAMPLES.matcher(line);
      if (m.find()) {
        try {
          int done = m.group(1) == null ? 0 : Integer.parseInt(m.group(1));
          int total = m.group(2) == null ? 1 : Integer.parseInt(m.group(2));
          int current = Integer.parseInt(m.group(3)), limit = Integer.parseInt(m.group(4));
          if (done >= total || limit < 1 || current > limit) return;
          // The first line after finishing a tile still carries the previous tile's sample.
          if (done > completedTiles && current == sample && current == limit) current = 0;
          double next = (done + (double)current / limit) / total;
          if (next < fraction || (next == fraction && samples > 0 && done == completedTiles)) return;
          phase = "sampling";
          completedTiles = done;
          tiles = total;
          sample = current;
          samples = limit;
          fraction = next;
          eta = -1;
          var time = TIME.matcher(line);
          if (time.find() && current > 0 && next < 1) {
            double seconds = (time.group(1) == null ? 0 : Double.parseDouble(time.group(1)) * 3600)
                + Double.parseDouble(time.group(2)) * 60 + Double.parseDouble(time.group(3));
            if (seconds > 0 && seconds < 1e9) eta = Math.round(seconds * 1000);
          }
        } catch (NumberFormatException ignored) { return; }
      } else if (samples != 0) return;
    }
    lastProgress = lastActivity = now;
  }

  void tick(long now, double cpu, double gpu, boolean active, boolean paused) {
    if (paused) lastProgress = now;
    if (paused || active) lastActivity = now;
    // Missing telemetry is not evidence of idleness. A warning never kills the worker.
    boolean measured = cpu >= 0 && ("CPU".equals(device) || gpu >= 0);
    boolean idle = measured && now - lastActivity >= TimeUnit.MINUTES.toNanos(2);
    boolean quiet = now - lastProgress >= quietLimit;
    status = new Status(phase, completedTiles + 1, tiles, sample, samples, fraction, eta,
        device, cpu, gpu, paused, idle, quiet);
  }
}
