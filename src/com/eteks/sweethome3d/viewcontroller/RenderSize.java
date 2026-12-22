package com.eteks.sweethome3d.viewcontroller;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.util.concurrent.ConcurrentHashMap;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences;

/** Resolution suggestions only. These never change sampling quality or limit manual presets. */
public final class RenderSize {
  private static final long MB = 1024L * 1024L;
  private record Profile(String engine, String quality) { }
  private static final ConcurrentHashMap<Profile, Double> timings = new ConcurrentHashMap<>();

  private RenderSize() { }

  public static void record(String engine, String quality, long nanos, long pixels) {
    if (pixels >= 50000) {
      timings.merge(new Profile(engine, quality), nanos / (1000.0 * pixels),
          (previous, next) -> previous * .25 + next * .75);
    }
  }

  public static int width(Home home, boolean movie, UserPreferences preferences) {
    var path = home.getEnvironment().getVideoCameraPath();
    String engine = movie && !path.isEmpty() ? path.get(0).getRenderer() : null;
    if (engine == null) engine = home.getCamera().getRenderer();
    if (engine == null) engine = preferences.getPhotoRenderer();
    if (engine == null) engine = "com.eteks.sweethome3d.j3d.CyclesRenderer";
    var quality = movie ? preferences.getVideoExportQuality() : preferences.getPhotoExportQuality();
    Double secondsPerMegapixel = timings.get(new Profile(engine, quality.name()));
    var runtime = Runtime.getRuntime();
    long heap = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
    if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
      long spare = os.getFreeMemorySize() / MB;
      long disk = new File(System.getProperty("java.io.tmpdir")).getUsableSpace() / MB;
      int objects = home.getSelectableViewableItems().size();
      // Reserve headroom for the OS, shared graphics, Java 3D and the external scene.
      if (os.getTotalMemorySize() >= 14000 * MB && spare > 4096 + objects * 3L
          && heap > 512 * MB && disk > (movie ? 4096 : 512)
          && runtime.availableProcessors() >= 8 && secondsPerMegapixel != null && secondsPerMegapixel < 45) {
        return movie ? 1920 : 3840;
      }
    }
    return movie ? 1280 : 1920;
  }
}
