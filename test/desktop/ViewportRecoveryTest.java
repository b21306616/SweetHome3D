package com.eteks.sweethome3d.swing;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;
import com.eteks.sweethome3d.model.Wall;
import com.eteks.sweethome3d.swing.RenderPreview.State;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.concurrent.FutureTask;
import javax.media.j3d.View;

/** Exercise the real scheduler without starting the user's renderer or touching a profile. */
public final class ViewportRecoveryTest {
  private static RenderPreview preview;
  private static Frame frame;
  private static boolean held;
  private static volatile State status = State.NONE;

  private static Object read(String field) throws Exception {
    var value = new FutureTask<Object>(() -> {
      var f = RenderPreview.class.getDeclaredField(field);
      f.setAccessible(true);
      return f.get(preview);
    });
    EventQueue.invokeAndWait(value);
    return value.get();
  }

  private static void checkHD(State expected) throws Exception {
    for (int i = 0; i < 100 && status != expected; i++) Thread.sleep(50);
    if (preview.frame() != null || read("cycles") != null || status != expected)
      throw new AssertionError("Expected HD with " + expected + " but got " + status);
  }

  private static void checkDisplaySize() throws Exception {
    int width = (Integer)read("width");
    int height = (Integer)read("height");
    var field = RenderPreview.class.getDeclaredField("overlay");
    field.setAccessible(true);
    var result = new RenderPreview.Frame(null,
        new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), 0);
    var simulate = new FutureTask<Void>(() -> {
      preview.retry();
      field.set(preview, result);
      if (!preview.fits(result, width - 1, height + 1)) throw new AssertionError("Fractional DPI");
      if (preview.fits(result, width - 4, height)) throw new AssertionError("Stretched frame");
      return null;
    });
    EventQueue.invokeAndWait(simulate);
    simulate.get();
    checkHD(State.FAILED); // Corrected request reaches the deliberately absent runtime.
    if ((Integer)read("width") != width - 4) throw new AssertionError("Lost native viewport size");
    preview.drawn(result);
    preview.swapped();
    if (read("displayed") != null) throw new AssertionError("Stale frame acknowledged");
  }

  public static void main(String[] args) {
    try {
      System.setProperty("arwana.cycles.executable", "missing-preview-runtime.exe");
      var prefs = new DefaultUserPreferences();
      var home = new Home();
      var wall = new Wall(0, 0, 160, 0, 12, 240);
      home.addWall(wall);
      home.setCamera(home.getObserverCamera());
      EventQueue.invokeAndWait(() -> {
        frame = new Frame("Preview recovery");
        frame.setSize(640, 360);
        frame.setVisible(true);
        preview = new RenderPreview(home, prefs, frame, new View(), () -> held, update -> status = update.state());
        held = true;
        prefs.setDisplayQuality(DisplayQuality.PHOTOREALISTIC);
        frame.dispatchEvent(new MouseEvent(frame, MouseEvent.MOUSE_PRESSED, 1, 0, 30, 30, 1, false));
      });
      Thread.sleep(700);
      checkHD(State.NONE);
      EventQueue.invokeAndWait(() -> {
        held = false;
        home.setSelectedItems(List.of(wall));
      });
      Thread.sleep(550);
      checkHD(State.SELECTION);
      try (var job = new RenderJob(frame, prefs, home.clone(), null, ExportQuality.HIGH)) {
        EventQueue.invokeAndWait(() -> home.setSelectedItems(List.of(home.getObserverCamera())));
        Thread.sleep(600);
        checkHD(State.EXPORT);
      }
      checkHD(State.FAILED);
      long request = (Long)read("revision");
      EventQueue.invokeAndWait(() -> {
        preview.retry();
        preview.retry();
      });
      checkHD(State.FAILED);
      if ((Long)read("revision") != request + 1) throw new AssertionError("Expected exactly one retry");
      checkDisplaySize();
      EventQueue.invokeAndWait(() -> {
        preview.cameraChanged();
        prefs.setDisplayQuality(DisplayQuality.HD);
      });
      checkHD(State.NONE);
      EventQueue.invokeAndWait(() -> prefs.setDisplayQuality(DisplayQuality.PHOTOREALISTIC));
      checkHD(State.FAILED);
      EventQueue.invokeAndWait(() -> {
        preview.close();
        frame.dispose();
      });
      System.out.println("Held input, selection, export, missing renderer, HD fallback and retry passed");
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }
}
