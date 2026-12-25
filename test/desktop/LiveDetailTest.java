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
    prefs.setDisplayQuality(UserPreferences.DisplayQuality.LIVE_DETAIL);
    var controller = new HomeController3D(home, prefs, new SwingViewFactory(), null, null);
    var task = new java.util.concurrent.FutureTask<JFrame>(() -> {
      JFrame frame = new JFrame("Arwana preview test");
      var pane = (HomeComponent3D)controller.getView();
      pane.setPreferredSize(new Dimension(800, 500));
      frame.setContentPane(pane);
      frame.pack();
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
      int count = 0;
      while (count < (baseline ? 1 : 3) && System.nanoTime() - start < 900_000_000_000L) {
        Thread.sleep(65);
        BufferedImage next = (BufferedImage)overlay.get(preview);
        if (next == null || last == next) continue;
        last = next;
        System.out.printf("Frame %d %dx%d after %.2f s%n", ++count, next.getWidth(), next.getHeight(),
            (System.nanoTime() - start) / 1e9);
        ImageIO.write(next, "png", folder.resolve("source-" + count + ".png").toFile());
        if (!baseline && (next.getWidth() != w || next.getHeight() != h))
          throw new AssertionError("Stretched preview");
        if (count == 1 || count == 3) {
          ScreenReview.dir = folder.toFile();
          ScreenReview.nativeShot(canvas, "pane-" + count);
        }
      }
      if (count < (baseline ? 1 : 3)) throw new AssertionError("Refinement timed out");
      if (baseline) return;
      var screenshot = ImageIO.read(folder.resolve("pane-3-native.png").toFile());
      // Compare scene pixels even inside the transparent margins of both controls.
      compare(last, screenshot, overlayImage(pane, "navigationPanelImage"), overlayImage(pane, "axesImage"), 3);
      Home frozen = home.clone();
      var layerField = HomeComponent3D.class.getDeclaredField("previewLayer");
      layerField.setAccessible(true);
      Component layer = (Component)layerField.get(pane);
      SwingUtilities.invokeAndWait(() -> {
        if (!layer.isShowing()) throw new AssertionError("Hidden overlay");
        float yaw = home.getCamera().getYaw();
        int x = layer.getWidth() - 90, y = layer.getHeight() - 40;
        long time = System.currentTimeMillis();
        layer.dispatchEvent(new MouseEvent(layer, MouseEvent.MOUSE_PRESSED, time,
            MouseEvent.BUTTON1_DOWN_MASK, x, y, 1, false, MouseEvent.BUTTON1));
        layer.dispatchEvent(new MouseEvent(layer, MouseEvent.MOUSE_DRAGGED, time + 10,
            MouseEvent.BUTTON1_DOWN_MASK, x + 30, y, 0, false, MouseEvent.NOBUTTON));
        layer.dispatchEvent(new MouseEvent(layer, MouseEvent.MOUSE_RELEASED, time + 20,
            0, x + 30, y, 1, false, MouseEvent.BUTTON1));
        if (home.getCamera().getYaw() == yaw) throw new AssertionError("Overlay blocked orbit");
        yaw = home.getCamera().getYaw();
        for (int i = 0; i < 20; i++) {
          layer.dispatchEvent(new MouseEvent(layer, MouseEvent.MOUSE_PRESSED, time,
              MouseEvent.BUTTON1_DOWN_MASK, 166, 100, 1, false, MouseEvent.BUTTON1));
          layer.dispatchEvent(new MouseEvent(layer, MouseEvent.MOUSE_RELEASED, time,
              0, 166, 100, 1, false, MouseEvent.BUTTON1));
        }
        if (Math.abs(home.getCamera().getYaw() - yaw - Math.toRadians(100)) > .001)
          throw new AssertionError("Preview lost taps");
      });
      if (overlay.get(preview) != null) throw new AssertionError("Stale camera");
      var viewField = preview.getClass().getDeclaredField("view");
      var cycles = preview.getClass().getDeclaredField("cycles");
      viewField.setAccessible(true);
      cycles.setAccessible(true);
      var view = (javax.media.j3d.View)viewField.get(preview);
      for (var mode : UserPreferences.DisplayQuality.values()) {
        SwingUtilities.invokeAndWait(() -> {
          prefs.setDisplayQuality(mode);
          controller.viewPreset(Preset.FRONT);
          controller.fitHome(canvas.getWidth(), canvas.getHeight(), 200, 278);
        });
        Thread.sleep(800);
        SwingUtilities.invokeAndWait(() -> {
          if (view.getProjectionPolicy() != javax.media.j3d.View.PARALLEL_PROJECTION
              || prefs.getDisplayQuality() != mode) throw new AssertionError("Preset in " + mode);
        });
        if (cycles.get(preview) != null) throw new AssertionError("Cycles active during elevation");
        if (mode == UserPreferences.DisplayQuality.LIVE_DETAIL) ScreenReview.nativeShot(canvas, "elevation");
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
