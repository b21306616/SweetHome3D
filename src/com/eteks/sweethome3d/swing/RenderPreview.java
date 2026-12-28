package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.beans.PropertyChangeListener;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.media.j3d.View;
import javax.swing.Timer;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.j3d.CyclesProgress;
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
  private static final long COMPLETION_NOTICE = 2_500_000_000L;
  private static final boolean TRACE = Boolean.getBoolean("arwana.tracePreview");

  enum State {
    NONE, PREPARING, RENDERING, REFINING, COMPLETE, SELECTION, FLAT, EXPORT, QUIET, FAILED;

    boolean canRetry() { return this == QUIET || this == FAILED; }
  }

  record Status(State state, int percent, long remainingSeconds) {
    Status(State state) { this(state, state == State.COMPLETE ? 100 : -1, -1); }
  }

  /** A fresh clock for each pass. Cycles may reuse a worker across passes and cameras. */
  static final class PassProgress {
    private final CyclesProgress.Status previous;
    private final long started;
    private final boolean refining;
    private double fraction = -1;
    private long sampledAt, estimate;

    PassProgress(CyclesProgress.Status previous, long started, boolean refining) {
      this.previous = previous;
      this.started = started;
      this.refining = refining;
    }

    Status read(CyclesProgress.Status report, long now) {
      // The previous pass is still visible until the executor starts renderPass.
      if (report == previous) report = null;
      if (report == null ? now - started >= CyclesRenderer.PREVIEW_QUIET_NANOS
                         : report.idle() || report.quiet()) return new Status(State.QUIET);
      if (report == null || "preparing".equals(report.phase())) {
        fraction = -1;
        return new Status(refining ? State.REFINING : State.PREPARING);
      }
      State state = refining ? State.REFINING : State.RENDERING;
      double done = report.fraction();
      // Reserve 100% for the final buffer swap, including denoising and display.
      int percent = Math.min(99, (int)Math.round(done * 100));
      if (!refining || !"sampling".equals(report.phase()) || done >= 1)
        return new Status(state, percent, -1);

      // Only a new sample advances the percentage or resets the countdown.
      if (done != fraction) {
        estimate = report.remainingMillis();
        if (estimate <= 0 && fraction >= 0 && done > fraction) {
          // With no renderer ETA, use the rate between two observed samples.
          estimate = Math.round((now - sampledAt) / 1e6 * (1 - done) / (done - fraction));
        }
        sampledAt = now;
        fraction = done;
      }
      long left = estimate - (now - sampledAt) / 1_000_000L;
      return new Status(state, percent, left > 0 ? (left + 999) / 1000 : -1);
    }
  }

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
  private final Consumer<Status> status;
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
  private volatile Frame drawn, displayed;
  private record Mismatch(Frame frame, int width, int height) {}
  private volatile Mismatch mismatch;
  private Status currentStatus = new Status(State.NONE);
  private PassProgress progress;
  private CyclesRenderer cycles;
  private Home snapshot;
  private DisplayQuality mode;
  private long revision, lastMotion, changed, submitted, awaitingDisplay, completedAt;
  private int width, height, layoutWidth, layoutHeight, stage;
  private boolean busy, failed, suspended, closed, correctedSize;

  RenderPreview(Home home, UserPreferences preferences, Component canvas, View view,
                BooleanSupplier interacting, Consumer<Status> status) {
    this.home = home;
    this.preferences = preferences;
    this.canvas = canvas;
    this.view = view;
    this.interacting = interacting;
    this.status = status;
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

  private void show(State next) {
    if (currentStatus.state() != next) show(new Status(next));
  }

  private void show(Status next) {
    if (currentStatus.equals(next)) return;
    currentStatus = next;
    if (TRACE) System.out.printf("Preview %s request=%d at +%.3fs%n", next, revision,
        (System.nanoTime() - Math.max(changed, lastMotion)) / 1e9);
    status.accept(next);
  }

  // Rendering threads may publish only the exact frame they received. The EDT
  // advances the pass after a swap, not just because Cycles produced a PNG.
  boolean fits(Frame frame, int w, int h) {
    if (Math.abs(frame.image().getWidth() - w) <= 1 && Math.abs(frame.image().getHeight() - h) <= 1)
      return true;
    if (w > 1 && h > 1 && frame == overlay) mismatch = new Mismatch(frame, w, h);
    return false;
  }

  void drawn(Frame frame) {
    if (frame.start() == 0 && frame == overlay && displayed != frame) drawn = frame;
  }

  void swapped() {
    Frame current = drawn;
    drawn = null;
    if (current != null && current == overlay) displayed = current;
  }

  private void changeMode() {
    if (closed) return;
    mode = preferences.getDisplayQuality();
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
    failed = false;
    show(State.NONE);
    awaitingDisplay = 0;
    mismatch = null;
    drawn = displayed = null;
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
      if (busy) {
        if (TRACE) System.out.printf("Preview cancelled, revision=%d%n", revision);
        old.stop();
      }
      executor.execute(old::dispose);
    }
  }

  // Invalidate during layout so an old frame cannot be stretched over a resized canvas.
  void updateSize() {
    if (closed || canvas.getGraphicsConfiguration() == null) return;
    var transform = canvas.getGraphicsConfiguration().getDefaultTransform();
    int w = (int)Math.round(canvas.getWidth() * transform.getScaleX());
    int h = (int)Math.round(canvas.getHeight() * transform.getScaleY());
    if (w != layoutWidth || h != layoutHeight) {
      layoutWidth = width = w;
      layoutHeight = height = h;
      correctedSize = false;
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
      case 0 -> Pass.DRAFT;
      case 1 -> Pass.FINAL;
      default -> null;
    };
  }

  private void tick() {
    if (closed || mode != DisplayQuality.PHOTOREALISTIC) return;
    long now = System.nanoTime();
    boolean pause = paused();
    if (pause != suspended) {
      suspended = pause;
      sceneChanged();
    }
    if (pause) {
      show(RenderJob.exporting() ? State.EXPORT : State.NONE);
      return;
    }
    updateSize();
    if (interacting.getAsBoolean()) {
      lastMotion = now;
      if (overlay != null || busy && cycles != null) cameraChanged();
      show(State.NONE);
      return;
    }
    boolean flat = AerialView.isParallel(home.getCamera()) || view.getProjectionPolicy() == View.PARALLEL_PROJECTION;
    if (flat || editing()) {
      if (overlay != null || cycles != null || failed) sceneChanged();
      show(flat ? State.FLAT : State.SELECTION);
      return;
    }
    if (failed) {
      show(State.FAILED);
      return;
    }
    if (width <= 1 || height <= 1 || now - changed < SCENE_DELAY) return;
    if (!checkDisplay(now)) return;
    if (busy) {
      if (cycles != null) show(progress.read(cycles.status(), now));
      return;
    }
    if (stage == 2 && now - completedAt < COMPLETION_NOTICE) return;
    Pass pass = nextPass(mode, now - lastMotion < CAMERA_DELAY, flat, stage);
    if (pass == null) {
      show(State.NONE);
      return;
    }
    show(stage == 0 ? State.PREPARING : State.REFINING);
    if (cycles == null) {
      if (snapshot == null) {
        long start = System.nanoTime();
        snapshot = home.clone();
        if (TRACE)
          System.out.printf("Preview snapshot %.1f ms%n", (System.nanoTime() - start) / 1e6);
      }
      cycles = new CyclesRenderer(snapshot, null, AbstractPhotoRenderer.Quality.LOW);
      cycles.monitorPreview();
    }
    Camera camera = home.getCamera().clone();
    camera.setLens(Camera.Lens.PINHOLE);
    submit(pass, cycles, camera, revision, width, height);
  }

  private boolean checkDisplay(long now) {
    Mismatch rejected = mismatch;
    if (rejected != null && overlay != null && rejected.frame.image() == overlay.image()) {
      if (TRACE) System.out.printf("Preview size %dx%d, viewport %dx%d%n",
          width, height, rejected.width, rejected.height);
      cameraChanged();
      if (correctedSize) {
        fail("Unstable display size");
      } else {
        correctedSize = true;
        width = rejected.width;
        height = rejected.height;
      }
      return false;
    }
    if (awaitingDisplay != 0) {
      if (displayed != overlay) {
        if (now - awaitingDisplay > 5_000_000_000L) {
          invalidate();
          fail("No display confirmation");
        }
        return false;
      }
      awaitingDisplay = 0;
      stage++;
      if (TRACE) System.out.printf("Preview displayed stage=%d request=%d after %.3fs%n",
          stage, revision, (now - submitted) / 1e9);
      if (stage == 2) completedAt = now;
      show(stage == 1 ? State.REFINING : State.COMPLETE);
    }
    return true;
  }

  private void submit(Pass pass, CyclesRenderer session, Camera camera, long request, int w, int h) {
    busy = true;
    submitted = System.nanoTime();
    progress = new PassProgress(session.status(), submitted, pass == Pass.FINAL);
    if (TRACE) System.out.printf("Preview submit %s request=%d pane=%dx%d%n", pass, request, w, h);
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
      fail(error.toString());
    } else {
      awaitingDisplay = System.nanoTime();
      overlay = new Frame(overlay == null ? null : overlay.image(), image, awaitingDisplay);
      show(new Status(stage == 0 ? State.RENDERING : State.REFINING, 99, -1));
      fade.start();
      if (TRACE)
        System.out.printf("Preview %s request=%d pane=%dx%d%n", pass, request, width, height);
    }
    repaint();
  }

  private void fail(String cause) {
    failed = true;
    release();
    System.err.println("Preview: " + cause);
    show(State.FAILED);
  }

  void retry() {
    if (closed || !currentStatus.state().canRetry() || mode != DisplayQuality.PHOTOREALISTIC) return;
    revision++;
    release();
    failed = false;
    correctedSize = false;
    show(stage == 0 ? State.PREPARING : State.REFINING);
  }

  void close() {
    closed = true;
    timer.stop();
    fade.stop();
    home.getEnvironment().removePropertyChangeListener(settings);
    home.getCompass().removePropertyChangeListener(settings);
    preferences.removePropertyChangeListener(UserPreferences.Property.DISPLAY_QUALITY, quality);
    canvas.removeMouseListener(picking);
    invalidate();
    snapshot = null;
    release();
    executor.shutdown();
  }
}
