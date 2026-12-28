package com.eteks.sweethome3d.swing;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;
import com.eteks.sweethome3d.model.Wall;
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

  private static Object read(String field) throws Exception {
    var value = new FutureTask<Object>(() -> {
      var f = RenderPreview.class.getDeclaredField(field);
      f.setAccessible(true);
      return f.get(preview);
    });
    EventQueue.invokeAndWait(value);
    return value.get();
  }

  private static void checkHD() throws Exception {
    if (preview.frame() != null || read("cycles") != null || preview.notice() != null)
      throw new AssertionError("Unexpected render or error notice");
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
        preview = new RenderPreview(home, prefs, frame, new View(), () -> held);
        held = true;
        prefs.setDisplayQuality(DisplayQuality.PHOTOREALISTIC);
        frame.dispatchEvent(new MouseEvent(frame, MouseEvent.MOUSE_PRESSED, 1, 0, 30, 30, 1, false));
      });
      Thread.sleep(700);
      checkHD();
      EventQueue.invokeAndWait(() -> {
        held = false;
        home.setSelectedItems(List.of(wall));
      });
      Thread.sleep(550);
      checkHD();
      try (var job = new RenderJob(frame, prefs, home.clone(), null, ExportQuality.HIGH)) {
        EventQueue.invokeAndWait(() -> home.setSelectedItems(List.of(home.getObserverCamera())));
        Thread.sleep(600);
        checkHD();
      }
      for (int i = 0; i < 100 && preview.notice() == null; i++) Thread.sleep(50);
      BufferedImage error = preview.notice();
      if (error == null || preview.frame() != null || read("cycles") != null)
        throw new AssertionError("Missing nonmodal HD fallback");
      EventQueue.invokeAndWait(() -> {
        preview.cameraChanged();
        prefs.setDisplayQuality(DisplayQuality.HD);
      });
      checkHD();
      EventQueue.invokeAndWait(() -> prefs.setDisplayQuality(DisplayQuality.PHOTOREALISTIC));
      for (int i = 0; i < 100 && preview.notice() == null; i++) Thread.sleep(50);
      if (preview.notice() == null || preview.notice() == error) throw new AssertionError("Retry unavailable");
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
