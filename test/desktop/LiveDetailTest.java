import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;
import com.eteks.sweethome3d.viewcontroller.AerialView.Preset;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Opt-in, real viewport. Run with an unlocked desktop and a disposable user profile. */
public final class LiveDetailTest {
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
    Path folder = Files.createDirectories(Path.of(args[0]));
    boolean baseline = args.length > 1 && args[1].equals("baseline");
    var prefs = new DefaultUserPreferences();
    var sample = prefs.getHomeExamples().stream()
        .map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/2BedroomApartmentWithBowWindow.xml")).findFirst().orElseThrow();
    Home home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(sample);
    home.setCamera(home.getTopCamera());
    home.setSelectedItems(java.util.List.of());
    prefs.setDisplayQuality(UserPreferences.DisplayQuality.PHOTOREALISTIC);
    var controller = new HomeController3D(home, prefs, new SwingViewFactory(), null, null);
    var task = new java.util.concurrent.FutureTask<JFrame>(() -> {
      JFrame frame = new JFrame("Arwana preview test");
      var pane = (HomeComponent3D)controller.getView();
      pane.setPreferredSize(new Dimension(800, 500));
      frame.setContentPane(pane);
      frame.pack();
      frame.setAlwaysOnTop(true);
      frame.setLocationRelativeTo(null);
      frame.setVisible(true);
      return frame;
    });
    SwingUtilities.invokeAndWait(task);
    JFrame frame = task.get();
    try {
      var pane = frame.getContentPane();
      var field = HomeComponent3D.class.getDeclaredField("preview");
      field.setAccessible(true);
      for (int i = 0; field.get(pane) == null && i < 300; i++) Thread.sleep(100);
      Object preview = field.get(pane);
      if (preview == null) throw new AssertionError("Preview never attached");
      var overlay = preview.getClass().getDeclaredField("overlay");
      var component = preview.getClass().getDeclaredField("canvas");
      overlay.setAccessible(true);
      component.setAccessible(true);
      Component canvas = (Component)component.get(preview);
      var tx = canvas.getGraphicsConfiguration().getDefaultTransform();
      int w = (int)Math.round(canvas.getWidth() * tx.getScaleX());
      int h = (int)Math.round(canvas.getHeight() * tx.getScaleY());
      System.out.printf("Canvas %dx%d at %.2f%n", w, h, tx.getScaleX());
      BufferedImage last = null;
      long start = System.nanoTime();
      var robot = new Robot(canvas.getGraphicsConfiguration().getDevice());
      var area = new Rectangle(canvas.getLocationOnScreen(), canvas.getSize());
      area.grow(-area.width / 3, -area.height / 4);
      int samples = 0;
      int count = 0;
      while (count < (baseline ? 1 : 2) && System.nanoTime() - start < 900_000_000_000L) {
        Thread.sleep(65);
        if (System.nanoTime() - start > 2_000_000_000L) {
          // Include the wait and both blends. This room has high contrast at the center.
          BufferedImage patch = robot.createScreenCapture(area);
          int min = 255, max = 0;
          for (int y = 0; y < patch.getHeight(); y += 4) {
            for (int x = 0; x < patch.getWidth(); x += 4) {
              int green = (patch.getRGB(x, y) >>> 8) & 255;
              min = Math.min(min, green);
              max = Math.max(max, green);
            }
          }
          if (max - min < 32) {
            ImageIO.write(patch, "png", folder.resolve("blank.png").toFile());
            throw new AssertionError("Blank frame during refinement");
          }
          samples++;
        }
        BufferedImage next = completedImage(overlay.get(preview));
        if (next == null || last == next) continue;
        last = next;
        System.out.printf("Frame %d %dx%d after %.2f s%n", ++count, next.getWidth(), next.getHeight(),
            (System.nanoTime() - start) / 1e9);
        ImageIO.write(next, "png", folder.resolve("source-" + count + ".png").toFile());
        if (!baseline && (next.getWidth() != w || next.getHeight() != h))
          throw new AssertionError("Stretched preview");
        Thread.sleep(150);
        ScreenReview.dir = folder.toFile();
        ScreenReview.nativeShot(canvas, "pane-" + count);
      }
      if (count < (baseline ? 1 : 2)) throw new AssertionError("Refinement timed out");
      if (baseline) return;
      System.out.println("Nonblank samples during refinement: " + samples);
      var screenshot = ImageIO.read(folder.resolve("pane-2-native.png").toFile());
      // Compare scene pixels even inside the transparent margins of both controls.
      compare(last, screenshot, overlayImage(pane, "navigationPanelImage"), overlayImage(pane, "axesImage"), 3);
      Home frozen = home.clone();
      if (completedImage(overlay.get(preview)) != last) throw new AssertionError("Missing final preview");
      SwingUtilities.invokeAndWait(() -> {
        if (!canvas.isShowing()) throw new AssertionError("Hidden viewport");
        float yaw = home.getCamera().getYaw();
        int x = canvas.getWidth() - 90, y = canvas.getHeight() - 40;
        long time = System.currentTimeMillis();
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, time,
            MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_DRAGGED, time + 10,
            MouseEvent.BUTTON1_DOWN_MASK, x + 30, y, 0, false, MouseEvent.NOBUTTON));
        canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, time + 20,
            0, x + 30, y, 1, false, MouseEvent.BUTTON1));
        if (home.getCamera().getYaw() == yaw) throw new AssertionError("Overlay blocked orbit");
        yaw = home.getCamera().getYaw();
        for (int i = 0; i < 20; i++) {
          canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_PRESSED, time,
              MouseEvent.BUTTON1_DOWN_MASK, 166, 100, 1, false, MouseEvent.BUTTON1));
          canvas.dispatchEvent(new MouseEvent(canvas, MouseEvent.MOUSE_RELEASED, time,
              0, 166, 100, 1, false, MouseEvent.BUTTON1));
        }
        if (Math.abs(home.getCamera().getYaw() - yaw - Math.toRadians(100)) > .001)
          throw new AssertionError("Preview lost taps");
      });
      if (overlay.get(preview) != null) throw new AssertionError("Stale camera");
      // Restart, then interrupt a real render. A late completion must not cover the new pose.
      var busy = preview.getClass().getDeclaredField("busy");
      busy.setAccessible(true);
      boolean started = false;
      for (int i = 0; i < 100 && !started; i++) {
        var reading = new java.util.concurrent.FutureTask<Boolean>(() -> busy.getBoolean(preview));
        SwingUtilities.invokeAndWait(reading);
        started = reading.get();
        if (!started) Thread.sleep(35);
      }
      if (!started) throw new AssertionError("Preview did not restart");
      SwingUtilities.invokeAndWait(() -> {
        controller.rotateCameraYaw(.08f);
        home.setSelectedItems(java.util.List.of(home.getFurniture().getFirst()));
      });
      Thread.sleep(700);
      if (overlay.get(preview) != null) throw new AssertionError("Cancelled image reappeared");
      SwingUtilities.invokeAndWait(() -> home.setSelectedItems(java.util.List.of()));
      var viewField = preview.getClass().getDeclaredField("view");
      var cycles = preview.getClass().getDeclaredField("cycles");
      viewField.setAccessible(true);
      cycles.setAccessible(true);
      var view = (javax.media.j3d.View)viewField.get(preview);
      for (var mode : UserPreferences.DisplayQuality.values()) {
        SwingUtilities.invokeAndWait(() -> {
          prefs.setDisplayQuality(mode);
          for (Preset preset : Preset.values()) {
            controller.viewPreset(preset);
            if (!com.eteks.sweethome3d.viewcontroller.AerialView.isParallel(home.getCamera()))
              throw new AssertionError("Not flat: " + preset);
          }
          controller.viewPreset(Preset.FRONT);
          controller.fitHome(canvas.getWidth(), canvas.getHeight(), 200, 278);
        });
        Thread.sleep(800);
        SwingUtilities.invokeAndWait(() -> {
          if (view.getProjectionPolicy() != javax.media.j3d.View.PARALLEL_PROJECTION
              || prefs.getDisplayQuality() != mode) throw new AssertionError("Preset in " + mode);
        });
        if (cycles.get(preview) != null) throw new AssertionError("Cycles active during elevation");
        if (mode == UserPreferences.DisplayQuality.PHOTOREALISTIC) ScreenReview.nativeShot(canvas, "elevation");
        SwingUtilities.invokeAndWait(() -> controller.rotateCameraYaw(.005f));
        SwingUtilities.invokeAndWait(() -> {
          if (view.getProjectionPolicy() != javax.media.j3d.View.PERSPECTIVE_PROJECTION
              || prefs.getDisplayQuality() != mode) throw new AssertionError("Perspective in " + mode);
        });
      }
      System.out.println("Projection and display quality checks passed");
      SwingUtilities.invokeAndWait(frame::dispose);
      var renderer = new com.eteks.sweethome3d.j3d.CyclesRenderer(frozen, null,
          com.eteks.sweethome3d.j3d.AbstractPhotoRenderer.Quality.PHOTOREALISTIC);
      try {
        var photo = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        frozen.getCamera().setLens(Camera.Lens.PINHOLE);
        renderer.render(photo, frozen.getCamera(), null);
        ImageIO.write(photo, "png", folder.resolve("photo.png").toFile());
        compare(last, photo, null, null, 2);
      } finally {
        renderer.dispose();
      }
    } finally {
      SwingUtilities.invokeAndWait(frame::dispose);
    }
  }

  static BufferedImage completedImage(Object frame) throws ReflectiveOperationException {
    if (frame == null) return null;
    if (frame instanceof BufferedImage original) return original; // Baseline JAR
    var start = frame.getClass().getDeclaredMethod("start");
    var image = frame.getClass().getDeclaredMethod("image");
    start.setAccessible(true);
    image.setAccessible(true);
    return (long)start.invoke(frame) == 0 ? (BufferedImage)image.invoke(frame) : null;
  }

  private static BufferedImage overlayImage(Container pane, String name) throws ReflectiveOperationException {
    var field = HomeComponent3D.class.getDeclaredField(name);
    field.setAccessible(true);
    return (BufferedImage)field.get(pane);
  }

  private static boolean painted(BufferedImage image, int x, int y) {
    return image != null && x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()
        && (image.getRGB(x, y) >>> 24) != 0;
  }

  private static void compare(BufferedImage reference, BufferedImage actual, BufferedImage panel,
                              BufferedImage axes, double maximum) {
    int w = reference.getWidth(), h = reference.getHeight();
    if (Math.abs(actual.getWidth() - w) > 1 || Math.abs(actual.getHeight() - h) > 1)
      throw new AssertionError("Image dimensions");
    long delta = 0, pixels = 0;
    for (int y = 0; y < h - 1; y++) {
      for (int x = 0; x < w - 1; x++) {
        if (painted(panel, x, y) || axes != null && painted(axes, x - w + axes.getWidth(), y - h + axes.getHeight()))
          continue;
        pixels++;
        int a = reference.getRGB(x, y), b = actual.getRGB(x, y);
        for (int shift = 0; shift <= 16; shift += 8)
          delta += Math.abs(((a >> shift) & 255) - ((b >> shift) & 255));
      }
    }
    double error = delta / (3.0 * pixels);
    System.out.println("Mean channel difference: " + error);
    if (error > maximum) throw new AssertionError("Image mismatch");
  }
}
