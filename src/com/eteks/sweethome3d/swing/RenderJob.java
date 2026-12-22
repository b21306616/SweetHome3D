package com.eteks.sweethome3d.swing;

import java.awt.Component;
import java.awt.EventQueue;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.*;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.viewcontroller.*;

/** One export with a fixed quality profile. Serializing heavy jobs keeps the editor usable on shared-memory PCs. */
final class RenderJob implements AutoCloseable {
  private static final Semaphore SLOT = new Semaphore(1, true);
  private static final AtomicInteger EXPORTS = new AtomicInteger();
  private final Component parent;
  private final UserPreferences preferences;
  private final Home snapshot;
  private final Object3DFactory factory;
  private final AbstractPhotoRenderer.Quality quality;
  private final Map<String, String> replacements = new HashMap<>();
  private volatile AbstractPhotoRenderer renderer;
  private volatile boolean stopped;
  private boolean video;
  private volatile boolean pauseRequested;
  private volatile boolean betweenFrames;
  private boolean acquired;

  void monitorVideo() { video = true; }

  void pause(boolean pause) {
    pauseRequested = pause;
    if (renderer instanceof CyclesRenderer cycles) cycles.setPaused(pause);
  }

  boolean paused() {
    var sample = status();
    return betweenFrames || sample != null && sample.paused();
  }

  CyclesProgress.Status status() {
    return !betweenFrames && renderer instanceof CyclesRenderer cycles ? cycles.status() : null;
  }

  double frameProgress() {
    var current = renderer;
    return current == null || betweenFrames ? 0 : current.frameProgress();
  }

  void retryFrame() {
    if (renderer instanceof CyclesRenderer cycles) cycles.retryFrame();
  }

  String selectedEngine(String name) {
    String engine = AbstractPhotoRenderer.engine(name);
    return replacements.getOrDefault(engine, engine);
  }

  private void waitForResume() throws InterruptedException, InterruptedIOException {
    try {
      while (pauseRequested) {
        check();
        betweenFrames = true;
        Thread.sleep(100);
      }
    } finally { betweenFrames = false; }
  }
  private String engine;
  private boolean observerScene;
  private final String initialLevel;
  private String renderedLevel;

  RenderJob(Component parent, UserPreferences preferences, Home snapshot, Object3DFactory factory,
            UserPreferences.ExportQuality preset) {
    this.quality = AbstractPhotoRenderer.Quality.valueOf(preset.name());
    this.parent = parent;
    this.preferences = preferences;
    this.snapshot = snapshot;
    this.initialLevel = this.renderedLevel = HomeController3D.viewLevel(snapshot);
    this.factory = factory;
    EXPORTS.incrementAndGet();
  }

  static boolean exporting() { return EXPORTS.get() != 0; }

  static int height(Camera camera, int width, int height) {
    return switch (camera.getLens()) {
      case FISHEYE -> width;
      case SPHERICAL -> width / 2;
      default -> height;
    };
  }

  static boolean panoramaWidth(Component parent, UserPreferences prefs, int width) {
    if ((width & 1) == 0 && width >= 20) return true;
    JOptionPane.showMessageDialog(parent, prefs.getLocalizedString(RenderJob.class, "panorama"),
        prefs.getLocalizedString(RenderJob.class, "title"), JOptionPane.WARNING_MESSAGE);
    return false;
  }

  static boolean confirm(Component parent, UserPreferences prefs, Home home,
                         int width, int height, int count, boolean movie) {
    String title = prefs.getLocalizedString(RenderJob.class, "title");
    if (width < 10 || height < 10 || width > 10000 || height > 10000) {
      JOptionPane.showMessageDialog(parent, prefs.getLocalizedString(RenderJob.class, "invalid.text"),
          title, JOptionPane.WARNING_MESSAGE);
      return false;
    }
    long pixels = (long)width * height;
    int suggestion = RenderSize.width(home, movie, prefs);
    long disk = new File(System.getProperty("java.io.tmpdir")).getUsableSpace();
    if (movie) {
      try { disk = Math.min(disk, com.eteks.sweethome3d.VideoCheckpoint.usableSpace()); }
      catch (IOException unavailable) { disk = 0; }
    }
    boolean demanding = Math.max(width, height) > suggestion || pixels * 24 > Runtime.getRuntime().maxMemory() / 2
        || movie && (pixels * count / 2 + 128_000_000L > disk || count >= 250);
    return !demanding || JOptionPane.showConfirmDialog(parent,
        prefs.getLocalizedString(RenderJob.class, "large.text", width, height, count), title,
        JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
  }

  private void check() throws InterruptedIOException {
    if (stopped || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Render cancelled");
  }

  /** Return false after an explicit engine change so the caller can restart the current output. */
  boolean frame(String requested, Camera camera, BufferedImage image) throws IOException {
    check();
    try {
      waitForResume();
      while (!acquired) {
        acquired = SLOT.tryAcquire(100, TimeUnit.MILLISECONDS);
        waitForResume();
        check();
      }
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new InterruptedIOException();
    }
    String original = AbstractPhotoRenderer.engine(requested);
    String selected = replacements.getOrDefault(original, original);
    long start = System.nanoTime();
    try {
      // Aerial snapshots omit ceilings. A mixed batch must rebuild when switching
      // to or from a visitor, even when the engine itself stays the same.
      boolean observer = camera instanceof ObserverCamera;
      String level = HomeController3D.viewLevel(snapshot, camera, initialLevel);
      boolean levelChanged = !Objects.equals(level, renderedLevel);
      if (!selected.equals(engine) || observerScene != observer || levelChanged) {
        releaseRenderer();
        if (levelChanged) {
          HomeController3D.displayViewLevel(snapshot, level);
          renderedLevel = level;
        }
        snapshot.setCamera(camera);
        observerScene = observer;
        engine = selected;
        renderer = AbstractPhotoRenderer.createInstance(selected, snapshot, factory, quality);
        if (renderer instanceof CyclesRenderer cycles) {
          cycles.onCpuRetry(this::notifyRetry);
          if (video) cycles.monitorVideo();
          cycles.setPaused(pauseRequested);
        }
      }
      check();
      if (video && !(renderer instanceof CyclesRenderer)) renderer.beginFrameProgress(image.getWidth(), image.getHeight());
      renderer.render(image, camera, null);
      check();
      RenderSize.record(selected, quality.name(), System.nanoTime() - start,
          (long)image.getWidth() * image.getHeight());
      return true;
    } catch (InterruptedIOException ex) {
      throw ex;
    } catch (IOException | RuntimeException | LinkageError ex) {
      check();
      releaseRenderer();
      if (parent == null || ex instanceof java.nio.file.FileSystemException || replacements.containsKey(original))
        throw new IOException("Render failed in " + AbstractPhotoRenderer.displayName(selected), ex);
      String alternative = ask(selected, ex);
      check();
      replacements.put(original, alternative);
      return false;
    }
  }

  private void notifyRetry() {
    EventQueue.invokeLater(() -> {
      if (stopped || parent == null || !parent.isShowing()) return;
      JDialog notice = new JOptionPane(preferences.getLocalizedString(RenderJob.class, "retry"),
          JOptionPane.INFORMATION_MESSAGE).createDialog(parent, "Cycles");
      notice.setModal(false);
      javax.swing.Timer timer = new javax.swing.Timer(4000, e -> notice.dispose());
      timer.setRepeats(false);
      timer.start();
      notice.setVisible(true);
    });
  }

  private String ask(String selected, Throwable failure) throws IOException {
    List<String> alternatives = new ArrayList<>();
    for (String name : AbstractPhotoRenderer.getAvailableRenderers()) {
      if (name.equals(selected)) continue;
      try {
        var candidate = AbstractPhotoRenderer.createInstance(name, snapshot, factory, quality);
        candidate.dispose();
        alternatives.add(name);
      } catch (IOException | RuntimeException ignored) { }
    }
    List<String> choices = new ArrayList<>();
    for (String name : alternatives) choices.add(AbstractPhotoRenderer.displayName(name));
    String cancel = preferences.getLocalizedString(RenderJob.class, "cancel");
    choices.add(cancel);
    FutureTask<Integer> decision = new FutureTask<>(() -> {
      if (stopped || parent == null || !parent.isShowing()) return -1;
      JTextArea message = new JTextArea(preferences.getLocalizedString(RenderJob.class, "failed.text",
          AbstractPhotoRenderer.displayName(selected), String.valueOf(failure.getMessage())), 8, 46);
      message.setEditable(false);
      message.setLineWrap(true);
      message.setWrapStyleWord(true);
      message.setCaretPosition(0);
      return JOptionPane.showOptionDialog(parent, new JScrollPane(message),
          preferences.getLocalizedString(RenderJob.class, "title"), JOptionPane.DEFAULT_OPTION,
          JOptionPane.WARNING_MESSAGE, null, choices.toArray(), cancel);
    });
    EventQueue.invokeLater(decision);
    try {
      int i = decision.get();
      if (i >= 0 && i < alternatives.size()) return alternatives.get(i);
      throw new InterruptedIOException("Rendering cancelled");
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      throw new InterruptedIOException();
    } catch (ExecutionException ex) {
      throw new IOException(ex);
    }
  }

  void stop() {
    stopped = true;
    AbstractPhotoRenderer current = renderer;
    if (current != null) current.stop();
  }

  private void releaseRenderer() {
    AbstractPhotoRenderer current = renderer;
    renderer = null;
    engine = null;
    if (current != null) current.dispose();
  }

  public void close() {
    try { releaseRenderer(); }
    finally {
      if (acquired) SLOT.release();
      EXPORTS.decrementAndGet();
    }
  }
}
