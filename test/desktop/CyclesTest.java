import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.Arrays;
import javax.imageio.ImageIO;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.tools.URLContent;

/** Opt-in real Cycles checks. Run from the repository root, with a packaged JAR on the class path. */
public final class CyclesTest {
  public static void main(String[] args) {
    try {
      run(args);
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static void run(String[] args) throws Exception {
    if (args.length == 2 && "--failure".equals(args[0])) {
      checkFailure(args[1]);
      return;
    }
    var prefs = new DefaultUserPreferences();
    var recorder = new HomeFileRecorder(0, false, prefs, false, true, true);
    boolean allViews = args.length == 1 && args[0].equals("--views");
    if (allViews || args.length == 1 && args[0].equals("--examples")) {
      Path folder = Files.createDirectories(Path.of("out", "cycles-test", allViews ? "views" : "examples"));
      int count = 0;
      var blank = new java.util.ArrayList<String>();
      for (var sample : prefs.getHomeExamples()) {
        String path = ((URLContent)sample.getContent()).getURL().toString();
        var design = recorder.readHome(path);
        if (allViews) {
          String stem = path.substring(path.lastIndexOf('/') + 1).replace(".xml", "");
          count += com.eteks.sweethome3d.swing.ExportMatrixTest.checkViews(design, prefs, folder, stem, blank);
          continue;
        }
        var sceneCamera = design.getStoredCameras().isEmpty()
            ? design.getCamera() : design.getStoredCameras().getFirst();
        design.setCamera(sceneCamera);
        var engine = AbstractPhotoRenderer.createInstance(null, design, null, AbstractPhotoRenderer.Quality.PHOTOREALISTIC);
        try {
          BufferedImage frame = new BufferedImage(160, 90, BufferedImage.TYPE_INT_RGB);
          engine.render(frame, sceneCamera, null);
          String fileName = path.substring(path.lastIndexOf('/') + 1).replace(".xml", ".png");
          if (Arrays.stream(frame.getRGB(0, 0, 160, 90, null, 0, 160)).distinct().limit(100).count() < 100)
            throw new AssertionError("Blank example " + fileName);
          ImageIO.write(frame, "png", folder.resolve(fileName).toFile());
          System.out.println(engine.getName() + " final " + fileName);
          count++;
        } finally {
          engine.dispose();
        }
      }
      if (!blank.isEmpty()) throw new AssertionError("Inspect near-blank views " + blank);
      if (count != (allViews ? 51 : 9)) throw new AssertionError("Missing examples");
      return;
    }
    String example = args.length > 0 ? args[0] : "Studio";
    String view = args.length > 1 ? args[1] : "Kitchen";
    int width = args.length > 2 ? Integer.parseInt(args[2]) : 320;
    var url = prefs.getHomeExamples().stream().map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(s -> s.endsWith("/" + example + ".xml")).findFirst().orElseThrow();
    var home = recorder.readHome(url);
    var camera = home.getStoredCameras().stream().filter(c -> view.equals(c.getName())).findFirst().orElseThrow().clone();
    home.setCamera(home.getObserverCamera());
    var renderer = new CyclesRenderer(home, null, AbstractPhotoRenderer.Quality.PHOTOREALISTIC);
    var retries = new java.util.concurrent.atomic.AtomicInteger();
    renderer.onCpuRetry(retries::incrementAndGet);
    Path folder = Files.createDirectories(Path.of("out", "cycles-test"));
    try {
      var image = new BufferedImage(width, width * 9 / 16, BufferedImage.TYPE_INT_RGB);
      int[] previous = null;
      for (var pass : new CyclesRenderer.Pass[] {CyclesRenderer.Pass.DRAFT, CyclesRenderer.Pass.MOTION,
          CyclesRenderer.Pass.FINAL}) {
        long start = System.nanoTime();
        float yaw = camera.getYaw();
        if (pass == CyclesRenderer.Pass.MOTION) camera.setYaw(yaw + .4f);
        renderer.renderPass(image, camera, pass);
        camera.setYaw(yaw);
        int[] rgb = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, width);
        if (Arrays.stream(rgb).distinct().limit(100).count() != 100 || Arrays.equals(previous, rgb))
          throw new AssertionError("Blank or repeated view");
        previous = rgb;
        Path result = folder.resolve(example + "-" + view + "-" + pass + ".png");
        ImageIO.write(image, "png", result.toFile());
        System.out.printf("%s %s %.2f s%n", result, renderer.usesGPU() ? "GPU" : "CPU",
            (System.nanoTime() - start) / 1e9);
      }
      if (Boolean.getBoolean("arwana.testRetry") && (retries.get() != 1 || renderer.usesGPU()))
        throw new AssertionError("Expected exactly one CPU retry");
      if (args.length > 3 && "extended".equals(args[3])) {
        testLightingAndLenses(renderer, camera, folder);
        var large = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        Thread render = Thread.ofPlatform().start(() -> {
          try {
            renderer.renderPass(large, camera, CyclesRenderer.Pass.FINAL);
          } catch (java.io.IOException expected) { }
        });
        Thread.sleep(150);
        renderer.stop();
        render.join(10000);
        if (render.isAlive()) throw new AssertionError("Renderer still running after cancellation");
        System.out.println("Lighting, four lens modes and active cancellation passed");
      }
    } finally {
      renderer.dispose();
    }
  }

  // CheckCyclesRetry.ps1 supplies a test-only worker through the class path.
  private static void checkFailure(String scenario) throws Exception {
    var home = new com.eteks.sweethome3d.model.Home();
    var worker = new CyclesRenderer(home, null, AbstractPhotoRenderer.Quality.HIGH);
    worker.monitorVideo();
    var retries = new java.util.concurrent.atomic.AtomicInteger();
    var retrying = new java.util.concurrent.CountDownLatch(1);
    worker.onCpuRetry(() -> {
      retries.incrementAndGet();
      retrying.countDown();
    });
    var task = new java.util.concurrent.FutureTask<java.io.IOException>(() -> {
      try {
        worker.render(new BufferedImage(32, 20, BufferedImage.TYPE_INT_RGB), home.getCamera(), null);
        throw new AssertionError("Failed render reported success");
      } catch (java.io.IOException expected) {
        return expected;
      }
    });
    try {
      Thread.ofPlatform().start(task);
      var seconds = java.util.concurrent.TimeUnit.SECONDS;
      if ("cancel".equals(scenario)) {
        if (!retrying.await(45, seconds)) throw new AssertionError("No retry");
        Thread.sleep(1500);
        worker.stop();
      }
      var ex = task.get("cancel".equals(scenario) ? 10 : 60, seconds);
      boolean ok = switch (scenario) {
        case "storage" -> retries.get() == 0 && ex instanceof FileSystemException;
        case "cpu" -> retries.get() == 1 && ex.getSuppressed().length == 1;
        case "cancel" -> retries.get() == 1 && ex instanceof java.io.InterruptedIOException;
        default -> false;
      };
      if (!ok) throw new AssertionError("Failed " + scenario + " with " + retries.get() + " retries", ex);
      System.out.println("Verified " + scenario + " failure, CPU retries " + retries.get());
    } finally {
      worker.stop();
      worker.dispose();
    }
  }

  private static void testLightingAndLenses(CyclesRenderer renderer,
      com.eteks.sweethome3d.model.Camera original, Path folder) throws Exception {
    var camera = original.clone();
    var time = java.time.Instant.ofEpochMilli(camera.getTime()).atZone(java.time.ZoneOffset.UTC);
    int[] day = null;
    for (int hour : new int[] {12, 0}) {
      camera.setTime(time.withHour(hour).toInstant().toEpochMilli());
      var frame = new BufferedImage(256, 144, BufferedImage.TYPE_INT_RGB);
      renderer.renderPass(frame, camera, CyclesRenderer.Pass.DRAFT);
      int[] pixels = frame.getRGB(0, 0, 256, 144, null, 0, 256);
      if (Arrays.equals(day, pixels)) throw new AssertionError("No change in daylight");
      day = pixels;
      ImageIO.write(frame, "png", folder.resolve("time-" + hour + ".png").toFile());
    }
    camera.setTime(original.getTime());
    for (var lens : com.eteks.sweethome3d.model.Camera.Lens.values()) {
      camera.setLens(lens);
      int height = switch (lens) {
        case SPHERICAL -> 96;
        case FISHEYE -> 192;
        default -> 108;
      };
      var frame = new BufferedImage(192, height, BufferedImage.TYPE_INT_RGB);
      renderer.renderPass(frame, camera, CyclesRenderer.Pass.DRAFT);
      if (Arrays.stream(frame.getRGB(0, 0, 192, height, null, 0, 192)).distinct().limit(100).count() != 100)
        throw new AssertionError("Blank " + lens);
      ImageIO.write(frame, "png", folder.resolve("lens-" + lens + ".png").toFile());
    }
  }
}
