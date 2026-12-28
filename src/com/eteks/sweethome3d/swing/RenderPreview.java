package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.beans.PropertyChangeListener;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import javax.media.j3d.View;
import javax.swing.Timer;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.j3d.CyclesRenderer;
import com.eteks.sweethome3d.j3d.CyclesRenderer.Pass;
import com.eteks.sweethome3d.model.Camera;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.viewcontroller.AerialView;

/** The EDT owns scheduling. Java 3D always draws the current HD view under the immutable overlay. */
final class RenderPreview {
  private static final long CAMERA_DELAY = 240_000_000L;
  private static final long SCENE_DELAY = 350_000_000L;
  private static final long FADE = 180_000_000L;

  record Frame(BufferedImage previous, BufferedImage image, long start) {
    float opacity(long now) {
      if (start == 0) return 1;
      float t = Math.clamp((now - start) / (float)FADE, 0f, 1f);
      return t * t * (3 - 2 * t);
    }
  }

  private final Home home;
  private final UserPreferences preferences;
  private final Component canvas;
  private final View view;
  private final BooleanSupplier interacting;
  private final Timer timer = new Timer(65, e -> tick());
  private final Timer fade = new Timer(16, e -> animate());
  private final ExecutorService executor = Executors.newSingleThreadExecutor(
      Thread.ofPlatform().daemon().name("Arwana 3D preview").factory());
  private final PropertyChangeListener settings = e -> {
    String key = e.getPropertyName();
    if (!key.startsWith("PHOTO_") && !key.startsWith("VIDEO_")) sceneChanged();
  };
  private final PropertyChangeListener quality = e -> {
    if (EventQueue.isDispatchThread()) changeMode();
    else EventQueue.invokeLater(this::changeMode);
  };
  private final MouseAdapter picking = new MouseAdapter() {
    public void mousePressed(MouseEvent e) { cameraChanged(); }
    public void mouseReleased(MouseEvent e) { lastMotion = System.nanoTime(); }
  };
  private volatile Frame overlay;
  private volatile BufferedImage notice;
  private CyclesRenderer cycles;
  private Home snapshot;
  private DisplayQuality mode;
  private long revision, lastMotion, changed, noticeUntil;
  private int width, height, stage;
  private boolean busy, failed, suspended, closed;

  RenderPreview(Home home, UserPreferences preferences, Component canvas, View view,
                BooleanSupplier interacting) {
    this.home = home;
    this.preferences = preferences;
    this.canvas = canvas;
    this.view = view;
    this.interacting = interacting;
    // A single native pixel grid and the same smoothing while moving, resting and editing.
    view.setSceneAntialiasingEnable(true);
    home.getEnvironment().addPropertyChangeListener(settings);
    home.getCompass().addPropertyChangeListener(settings);
    preferences.addPropertyChangeListener(UserPreferences.Property.DISPLAY_QUALITY, quality);
    canvas.addMouseListener(picking);
    changeMode();
  }

  float focalLength(int pixels) {
    return view.getProjectionPolicy() == View.PARALLEL_PROJECTION
        ? 0 : (float)(pixels / (2 * Math.tan(view.getFieldOfView() / 2)));
  }

  Frame frame() { return overlay; }
  BufferedImage notice() { return notice; }

  private void changeMode() {
    if (closed) return;
    mode = preferences.getDisplayQuality();
    failed = false;
    notice = null;
    sceneChanged();
    if (mode == DisplayQuality.PHOTOREALISTIC) timer.start();
    else timer.stop();
    repaint();
  }

  private void repaint() {
    view.repaint();
    canvas.repaint();
  }

  private void animate() {
    Frame current = overlay;
    if (current == null || System.nanoTime() - current.start() >= FADE) {
      fade.stop();
      if (current != null) overlay = new Frame(null, current.image(), 0);
    }
    repaint();
  }

  private void invalidate() {
    revision++;
    stage = 0;
    if (overlay != null) {
      fade.stop();
      overlay = null;
      repaint();
    }
  }

  void cameraChanged() {
    if (closed || mode == DisplayQuality.HD) return;
    invalidate();
    lastMotion = System.nanoTime();
    // Keep an idle session across camera changes. A stopped worker cannot be reused.
    if (busy || AerialView.isParallel(home.getCamera())) release();
  }

  void sceneChanged() {
    if (!EventQueue.isDispatchThread()) {
      EventQueue.invokeLater(this::sceneChanged);
      return;
    }
    if (closed) return;
    changed = System.nanoTime();
    invalidate();
    snapshot = null;
    release();
  }

  private void release() {
    CyclesRenderer old = cycles;
    cycles = null;
    if (old != null) {
      // stop signals interruption. Cleanup, including waiting for the process, runs off the EDT.
      if (busy) old.stop();
      executor.execute(old::dispose);
    }
  }

  // Invalidate during layout so an old frame cannot be stretched over a resized canvas.
  void updateSize() {
    if (closed || canvas.getGraphicsConfiguration() == null) return;
    var transform = canvas.getGraphicsConfiguration().getDefaultTransform();
    int w = (int)Math.round(canvas.getWidth() * transform.getScaleX());
    int h = (int)Math.round(canvas.getHeight() * transform.getScaleY());
    if (w != width || h != height) {
      width = w;
      height = h;
      cameraChanged();
    }
  }

  private boolean paused() {
    return !canvas.isShowing() || canvas.getWidth() <= 1 || canvas.getHeight() <= 1
        || RenderJob.exporting();
  }

  private boolean editing() {
    var selected = home.getSelectedItems();
    return !selected.isEmpty() && !(selected.size() == 1 && selected.get(0) == home.getObserverCamera());
  }

  static Pass nextPass(DisplayQuality mode, boolean moving, boolean parallel, int stage) {
    if (mode != DisplayQuality.PHOTOREALISTIC || moving || parallel) return null;
    return switch (stage) {
      case 0 -> Pass.MEDIUM;
      case 1 -> Pass.FINAL;
      default -> null;
    };
  }

  private void tick() {
    if (closed || mode != DisplayQuality.PHOTOREALISTIC) return;
    long now = System.nanoTime();
    if (notice != null && now >= noticeUntil) {
      notice = null;
      repaint();
    }
    boolean pause = paused();
    if (pause != suspended) {
      suspended = pause;
      sceneChanged();
    }
    if (failed && notice == null) timer.stop();
    if (pause || failed) return;
    updateSize();
    if (interacting.getAsBoolean()) {
      lastMotion = now;
      return;
    }
    if (busy || fade.isRunning() || width <= 1 || height <= 1 || now - changed < SCENE_DELAY) return;
    boolean flat = AerialView.isParallel(home.getCamera()) || view.getProjectionPolicy() == View.PARALLEL_PROJECTION;
    Pass pass = nextPass(mode, now - lastMotion < CAMERA_DELAY, flat, stage);
    if (pass == null || editing()) return;
    if (cycles == null) {
      if (snapshot == null) {
        long start = System.nanoTime();
        snapshot = home.clone();
        if (Boolean.getBoolean("arwana.tracePreview"))
          System.out.printf("Preview snapshot %.1f ms%n", (System.nanoTime() - start) / 1e6);
      }
      cycles = new CyclesRenderer(snapshot, null, AbstractPhotoRenderer.Quality.LOW);
    }
    Camera camera = home.getCamera().clone();
    camera.setLens(Camera.Lens.PINHOLE);
    submit(pass, cycles, camera, revision, width, height);
  }

  private void submit(Pass pass, CyclesRenderer session, Camera camera, long request, int w, int h) {
    busy = true;
    executor.execute(() -> {
      try {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        session.renderPass(image, camera, pass);
        EventQueue.invokeLater(() -> complete(request, session, pass, image, null));
      } catch (Exception | LinkageError | OutOfMemoryError ex) {
        EventQueue.invokeLater(() -> complete(request, session, pass, null, ex));
      }
    });
  }

  private void complete(long request, CyclesRenderer session, Pass pass, BufferedImage image, Throwable error) {
    busy = false;
    if (closed || cycles != session) return;
    updateSize();
    if (request != revision || mode != preferences.getDisplayQuality() || paused() || editing()
        || interacting.getAsBoolean() || AerialView.isParallel(home.getCamera())
        || view.getProjectionPolicy() == View.PARALLEL_PROJECTION) return;
    if (error != null) {
      failed = true;
      sceneChanged();
      System.err.println("Preview: " + error);
      notice = ViewportOverlay.message(canvas, preferences.getLocalizedString(HomePane.class, "displayQuality.error"));
      noticeUntil = System.nanoTime() + 6_000_000_000L;
    } else {
      overlay = new Frame(overlay == null ? null : overlay.image(), image, System.nanoTime());
      stage++;
      fade.start();
      if (Boolean.getBoolean("arwana.tracePreview"))
        System.out.printf("Preview %s request=%d pane=%dx%d%n", pass, request, width, height);
    }
    repaint();
  }

  void close() {
    closed = true;
    timer.stop();
    fade.stop();
    home.getEnvironment().removePropertyChangeListener(settings);
    home.getCompass().removePropertyChangeListener(settings);
    preferences.removePropertyChangeListener(UserPreferences.Property.DISPLAY_QUALITY, quality);
    canvas.removeMouseListener(picking);
    overlay = null;
    snapshot = null;
    release();
    executor.shutdown();
  }
}
