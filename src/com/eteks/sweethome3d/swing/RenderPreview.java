package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.beans.PropertyChangeListener;
import java.util.concurrent.*;
import javax.media.j3d.View;
import javax.media.j3d.Canvas3D;
import javax.media.j3d.ImageComponent2D;
import javax.swing.*;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.j3d.CyclesRenderer.Pass;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.viewcontroller.AerialView;

/** EDT-owned scheduler, with one pending render at most and a read-only canvas overlay. */
final class RenderPreview {
  private final Home home;
  private final UserPreferences preferences;
  private final Component canvas;
  private final View view;
  private final Timer timer = new Timer(65, e -> tick());
  private final ExecutorService executor = Executors.newSingleThreadExecutor(
      Thread.ofPlatform().daemon().name("Arwana 3D preview").factory());
  private final PropertyChangeListener settings = e -> {
    String key = e.getPropertyName();
    if (!key.startsWith("PHOTO_") && !key.startsWith("VIDEO_")) sceneChanged();
  };
  private final MouseAdapter picking = new MouseAdapter() {
    public void mousePressed(MouseEvent e) { cameraChanged(); clear(); }
  };
  private volatile BufferedImage overlay;
  private CyclesRenderer cycles;
  private DisplayQuality mode;
  private long scene, pose, lastMotion, changed, sampledFrame;
  private static final int COMPLETE = 3;
  private int width, height, slow, fast, level = 1, stage;
  private boolean busy, failed, suspended, closed;
  private Pass running;
  private Canvas3D surface;

  RenderPreview(Home home, UserPreferences preferences, Component canvas, View view) {
    this.home = home;
    this.preferences = preferences;
    this.canvas = canvas;
    this.view = view;
    home.getEnvironment().addPropertyChangeListener(settings);
    home.getCompass().addPropertyChangeListener(settings);
    canvas.addMouseListener(picking);
    timer.start();
  }

  BufferedImage image() { return overlay; }

  private boolean live() {
    return mode == DisplayQuality.LIVE_DETAIL || mode == DisplayQuality.LIVE_SMOOTH;
  }

  private void clear() {
    if (overlay != null) {
      overlay = null;
      view.repaint();
      canvas.repaint();
    }
  }

  void cameraChanged() {
    if (closed) return;
    pose++;
    stage = 0;
    // Never let an older camera cover the current Java 3D view during a gesture.
    clear();
    lastMotion = System.nanoTime();
    if (AerialView.isParallel(home.getCamera())
        || busy && (running == Pass.STILL || running == Pass.MEDIUM || running == Pass.FINAL)) release();
  }

  void sceneChanged() {
    if (!EventQueue.isDispatchThread()) {
      EventQueue.invokeLater(this::sceneChanged);
      return;
    }
    if (closed) return;
    changed = System.nanoTime();
    scene++;
    stage = 0;
    clear();
    release();
  }

  private void release() {
    CyclesRenderer previous = cycles;
    cycles = null;
    if (previous != null) {
      previous.stop();
      executor.execute(previous::dispose);
    }
  }

  private void adapt() {
    long frame = view.getFrameNumber();
    if (frame == sampledFrame) return;
    sampledFrame = frame;
    long millis = view.getLastFrameDuration();
    slow = millis > 55 ? slow + 1 : 0;
    fast = millis < 23 ? fast + 1 : 0;
    if (slow >= 6 || fast >= 24) {
      level = Math.clamp(level + (fast >= 24 ? 1 : -1), 0, 2);
      fast = slow = 0;
      view.setSceneAntialiasingEnable(level > 0 || mode == DisplayQuality.ENHANCED || mode == DisplayQuality.LIVE_DETAIL);
    }
  }

  // Invalidate the previous size during layout. Waiting for the next timer
  // tick lets an old preview cover (and stretch over) the resized canvas.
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

  private void tick() {
    if (closed) return;
    boolean pause = !canvas.isShowing() || canvas.getWidth() <= 1 || canvas.getHeight() <= 1
        || RenderJob.exporting();
    if (pause != suspended || mode != preferences.getDisplayQuality()) {
      suspended = pause;
      mode = preferences.getDisplayQuality();
      view.setSceneAntialiasingEnable(level > 0 || mode == DisplayQuality.ENHANCED || mode == DisplayQuality.LIVE_DETAIL);
      failed = false;
      sceneChanged();
    }
    if (pause || failed) return;
    // The camera property is synchronous, the Java 3D view update is coalesced on the EDT.
    boolean flat = AerialView.isParallel(home.getCamera());
    if (flat != (view.getProjectionPolicy() == View.PARALLEL_PROJECTION)) return;
    updateSize();
    long now = System.nanoTime();
    boolean moving = now - lastMotion < 240_000_000L;
    if (moving) adapt();
    if (busy || stage == COMPLETE || now - changed < 350_000_000L) return;
    if (flat || mode == DisplayQuality.ADAPTIVE || mode == DisplayQuality.ENHANCED) {
      if (!moving) raster();
      return;
    }
    if (moving && !live()) return;
    // Preserve interactive selection outlines. They belong to the native view only.
    var selection = home.getSelectedItems();
    // Virtual visit may select its own plan symbol after every navigation command.
    if (!selection.isEmpty() && !(selection.size() == 1 && selection.get(0) == home.getObserverCamera())) return;
    if (cycles == null) {
      Home snapshot = home.clone();
      cycles = new CyclesRenderer(snapshot, null, AbstractPhotoRenderer.Quality.LOW);
    }
    if (moving && stage != 0) return;
    Pass pass = nextPass(mode, moving, stage);
    Dimension size = renderSize(mode, pass, width, height);
    int rw = size.width, rh = size.height;
    CyclesRenderer session = cycles;
    Camera camera = home.getCamera().clone();
    // Perspective previews use a pinhole lens even for a saved panorama.
    camera.setLens(Camera.Lens.PINHOLE);
    submit(pass, () -> {
      BufferedImage image = new BufferedImage(rw, rh, BufferedImage.TYPE_INT_RGB);
      session.renderPass(image, camera, pass);
      return image;
    });
  }

  // In Maximum detail the sampling budget changes, never the pixel grid. A detail
  // frame that arrives after motion stops is also the first refinement for that pose.
  static Pass nextPass(DisplayQuality mode, boolean moving, int stage) {
    if (mode == DisplayQuality.LIVE_DETAIL) {
      return stage == 0 ? Pass.DETAIL : stage == 1 ? Pass.MEDIUM : Pass.FINAL;
    }
    if (moving) return Pass.MOTION;
    return stage == 0 ? Pass.DRAFT : Pass.STILL;
  }

  static Dimension renderSize(DisplayQuality mode, Pass pass, int width, int height) {
    if (mode == DisplayQuality.LIVE_DETAIL) return new Dimension(width, height);
    long budget = switch (pass) {
      case MOTION -> 320L * 180;
      case DRAFT -> 640L * 360;
      default -> 1920L * 1080;
    };
    double scale = Math.min(1, Math.sqrt((double)budget / width / height));
    return new Dimension(Math.max(4, (int)Math.round(width * scale)),
        Math.max(4, (int)Math.round(height * scale)));
  }

  private void raster() {
    int quality = mode == DisplayQuality.ENHANCED ? 2 : level;
    stage = COMPLETE;
    if (quality == 0) return;
    double budget = quality == 1 ? 1280.0 * 720 : 1920.0 * 1080;
    double scale = Math.min(3, Math.sqrt(budget / width / height));
    if (scale < 1.10 || width * scale > 4096 || height * scale > 4096) return;
    int rw = (int)Math.round(width * scale), rh = (int)Math.round(height * scale);
    submit(null, () -> drawSurface(rw, rh));
  }

  private static BufferedImage resize(BufferedImage source, int w, int h, Object interpolation) {
    if (source.getWidth() == w && source.getHeight() == h) return source;
    BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = result.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
      g.drawImage(source, 0, 0, w, h, null);
    } finally {
      g.dispose();
      source.flush();
    }
    return result;
  }

  // Keep the offscreen context with the universe. Destroying a newly detached WGL
  // surface on each camera move can race the next frame on Java 3D's renderer thread.
  private synchronized BufferedImage drawSurface(int w, int h) {
    if (closed) throw new CancellationException();
    if (surface == null) {
      surface = Component3DManager.getInstance().getOffScreenCanvas3D(w, h);
      view.addCanvas3D(surface);
    } else if (surface.getOffScreenBuffer().getWidth() != w || surface.getOffScreenBuffer().getHeight() != h) {
      var screen = surface.getScreen3D();
      screen.setSize(w, h);
      screen.setPhysicalScreenHeight(2.0 * h / w);
      var buffer = new ImageComponent2D(ImageComponent2D.FORMAT_RGB,
          new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB));
      buffer.setCapability(ImageComponent2D.ALLOW_IMAGE_READ);
      surface.setOffScreenBuffer(buffer);
    }
    surface.renderOffScreenBuffer();
    surface.waitForOffScreenRendering();
    return surface.getOffScreenBuffer().getImage();
  }

  private void submit(Pass pass, Callable<BufferedImage> work) {
    busy = true;
    running = pass;
    long revision = scene, camera = pose;
    int requestedWidth = width, requestedHeight = height;
    CyclesRenderer session = cycles;
    executor.execute(() -> {
      try {
        BufferedImage rendered = work.call();
        // Scale once on the worker. Downsample HD and smooth low-resolution Cycles passes.
        BufferedImage display = resize(rendered, requestedWidth, requestedHeight,
            pass == null ? RenderingHints.VALUE_INTERPOLATION_BICUBIC : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        EventQueue.invokeLater(() -> {
          busy = false;
          if (closed || revision != scene || session != cycles || RenderJob.exporting()) return;
          if (pass != null && view.getProjectionPolicy() == View.PARALLEL_PROJECTION) return;
          if (requestedWidth != width || requestedHeight != height || camera != pose
              || mode != preferences.getDisplayQuality() || !canvas.isShowing()) return;
          overlay = display;
          stage = switch (pass) {
            case MOTION -> 0;
            case DETAIL, DRAFT -> 1;
            case MEDIUM -> 2;
            case null, default -> COMPLETE;
          };
          if (Boolean.getBoolean("arwana.tracePreview")) {
            System.out.printf("Preview %s %s scene=%d pose=%d input=%dx%d pane=%dx%d%n",
                mode, pass, revision, camera, rendered.getWidth(), rendered.getHeight(), width, height);
          }
          view.repaint();
          canvas.repaint();
        });
      } catch (Exception | LinkageError | OutOfMemoryError ex) {
        EventQueue.invokeLater(() -> {
          busy = false;
          if (closed || revision != scene || session != cycles) return;
          failed = true;
          clear();
          release();
          System.err.println("Preview: " + ex);
          if (pass != null && canvas.isShowing()) {
            JOptionPane.showMessageDialog(canvas,
                preferences.getLocalizedString(HomePane.class, "displayQuality.error") + "\n" + ex.getMessage(),
                "Cycles", JOptionPane.WARNING_MESSAGE);
          }
        });
      }
    });
  }

  void close() {
    synchronized (this) {
      closed = true;
      surface = null;  // SimpleUniverse.cleanup owns the attached canvas and buffer.
    }
    timer.stop();
    home.getEnvironment().removePropertyChangeListener(settings);
    home.getCompass().removePropertyChangeListener(settings);
    canvas.removeMouseListener(picking);
    overlay = null;
    release();
    executor.shutdown();
  }
}
