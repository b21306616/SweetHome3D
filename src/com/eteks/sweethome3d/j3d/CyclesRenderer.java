/*
 * Arwana 3D Home Design. GPL v2 or later.
 */
package com.eteks.sweethome3d.j3d;

import java.awt.image.BufferedImage;
import java.awt.image.ImageObserver;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.viewcontroller.Object3DFactory;

/** One private, persistent Cycles session. The renderer itself runs outside the editor VM. */
public final class CyclesRenderer extends AbstractPhotoRenderer {
  public enum Pass { MOTION, DETAIL, DRAFT, STILL, LOW, MEDIUM, HIGH, FINAL }
  private static final Set<Process> PROCESSES = ConcurrentHashMap.newKeySet();
  static {
    Runtime.getRuntime().addShutdownHook(new Thread(() -> PROCESSES.forEach(Process::destroyForcibly),
        "Close Cycles"));
  }

  private final Object3DFactory factory;
  private volatile boolean stopped;
  private volatile Process worker;
  private volatile Thread rendering;
  private Path work;
  private BufferedWriter requests;
  private BlockingQueue<String> responses;
  private Runnable onCpuRetry = () -> { };
  public void onCpuRetry(Runnable action) { this.onCpuRetry = action; }
  private boolean gpu;
  private boolean monitor;
  private boolean preview;
  private static final boolean TRACE = Boolean.getBoolean("arwana.tracePreview");
  public static final long PREVIEW_QUIET_NANOS = TimeUnit.MINUTES.toNanos(2);
  private long frameStart;
  private volatile boolean pauseRequested;
  private volatile CyclesProgress progress;
  private WorkerPause pauseControl;
  private WorkerMetrics metrics;
  private long metricsTime;

  public void monitorVideo() { monitor = true; }
  /** Report the rendering phases without attaching the video pause controls. */
  public void monitorPreview() { monitor = preview = true; }

  private void trace(String event) {
    if (preview && TRACE) {
      System.out.printf("Cycles +%.3fs %s%n", (System.nanoTime() - frameStart) / 1e9, event);
    }
  }
  public void setPaused(boolean paused) { pauseRequested = paused; }
  public CyclesProgress.Status status() {
    var current = progress;
    return current == null ? null : current.status();
  }
  public void retryFrame() {
    var current = progress;
    if (current != null && (current.status().idle() || current.status().quiet())) current.retry = true;
  }
  private boolean cpuOnly;
  private long revision;
  private volatile String diagnostic = "";

  public CyclesRenderer(Home home, Object3DFactory factory, Quality quality) {
    super(home, quality);
    this.factory = factory;
    var os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
    this.cpuOnly = Boolean.getBoolean("arwana.cycles.cpu")
        || (os instanceof com.sun.management.OperatingSystemMXBean memory
            && memory.getFreeMemorySize() < 1536L * 1024 * 1024);
  }

  private static Path executable() {
    String override = System.getProperty("arwana.cycles.executable");
    if (override != null) return Path.of(override).toAbsolutePath();
    try {
      Path jar = Path.of(CyclesRenderer.class.getProtectionDomain().getCodeSource().getLocation().toURI());
      Path bundled = jar.resolveSibling("cycles").resolve("blender.exe");
      if (Files.isRegularFile(bundled)) return bundled;
    } catch (java.net.URISyntaxException | IllegalArgumentException | NullPointerException ex) {
      // Development class path. The packaged app always ships the private runtime.
    }
    return Path.of(System.getenv().getOrDefault("ProgramFiles", "C:\\Program Files"),
                   "Blender Foundation", "Blender 5.3", "blender.exe");
  }

  public String getName() { return "Cycles"; }
  public boolean isAvailable() { return Files.isRegularFile(executable()); }
  public boolean usesGPU() { return gpu; }

  @Override
  public void render(BufferedImage image, Camera camera, List<? extends Selectable> changes,
                     ImageObserver observer) throws IOException {
    if (changes != null && !changes.isEmpty()) disposeScene();
    renderPass(image, camera, switch (getQuality()) {
      case LOW -> Pass.LOW;
      case MEDIUM -> Pass.MEDIUM;
      case HIGH -> Pass.HIGH;
      case PHOTOREALISTIC -> Pass.FINAL;
    });
    if (observer != null) observer.imageUpdate(image, ImageObserver.ALLBITS, 0, 0, image.getWidth(), image.getHeight());
  }

  public synchronized void renderPass(BufferedImage image, Camera camera, Pass pass) throws IOException {
    checkRunning();
    frameStart = System.nanoTime();
    rendering = Thread.currentThread();
    try {
      progress = null;
      if (work == null) {
        if (!isAvailable()) throw new FileNotFoundException("Cycles runtime is missing. Repair the Arwana installation.");
        work = Files.createTempDirectory("arwana-render-");
        try (InputStream script = CyclesRenderer.class.getResourceAsStream("cycles_worker.py")) {
          if (script == null) throw new IOException("Missing Cycles worker");
          Files.copy(script, work.resolve("worker.py"));
        }
        CyclesScene.write(work, getHome(), factory);
        trace("scene ready");
      }
      try {
        frame(image, camera, pass);
      } catch (IOException failure) {
        checkRunning();
        if (cpuOnly || !gpu || failure instanceof FileSystemException) throw failure;
        closeProcess();
        cpuOnly = true;
        onCpuRetry.run();
        try {
          frame(image, camera, pass);
        } catch (IOException retry) {
          retry.addSuppressed(failure);
          throw retry;
        }
      }
    } finally {
      rendering = null;
    }
  }

  private static final class RetryFrame extends IOException { }

  private void frame(BufferedImage image, Camera camera, Pass pass) throws IOException {
    for (;;) {
      if (monitor) {
        String device = worker == null ? null : gpu ? "GPU" : "CPU";
        progress = preview ? new CyclesProgress(System.nanoTime(), device, PREVIEW_QUIET_NANOS)
                           : new CyclesProgress(System.nanoTime(), device);
      }
      try {
        renderFrame(image, camera, pass);
        return;
      } catch (RetryFrame retry) {
        closeProcess();
      }
    }
  }

  private void renderFrame(BufferedImage image, Camera camera, Pass pass) throws IOException {
    checkRunning();
    if (worker == null) start();
    int width = image.getWidth(), height = image.getHeight();
    Compass compass = getHome().getCompass();
    float[] sun = getSunDirection(compass, Camera.convertTimeToTimeZone(camera.getTime(), compass.getTimeZone()));
    Path frame = work.resolve("frame.png");
    Files.deleteIfExists(frame);
    long id = ++revision;
    float fov = camera.getFieldOfView() > 0 ? camera.getFieldOfView() : (float)Math.toRadians(63);
    requests.write(id + " " + width + " " + height + " " + pass.name().toLowerCase(Locale.ROOT)
        + " " + camera.getLens() + " " + camera.getX() + " " + camera.getY() + " " + camera.getZ()
        + " " + camera.getYaw() + " " + camera.getPitch() + " " + fov
        + " " + sun[0] + " " + sun[1] + " " + sun[2] + " " + Component3DManager.FRONT_CLIP_DISTANCE + "\n");
    requests.flush();
    trace("render requested");
    await("FRAME " + id);
    trace("render saved");
    checkRunning();
    BufferedImage rendered = ImageIO.read(frame.toFile());
    if (rendered == null || rendered.getWidth() != width || rendered.getHeight() != height)
      throw new IOException("Cycles returned an incomplete frame");
    var g = image.createGraphics();
    try { g.drawImage(rendered, 0, 0, null); }
    finally { g.dispose(); rendered.flush(); }
    trace("image decoded");
  }

  private void start() throws IOException {
    checkRunning();
    int cores = Runtime.getRuntime().availableProcessors();
    int threads = getQuality() == Quality.LOW ? Math.max(1, cores / 2) : Math.max(1, cores - 2);
    trace("starting worker, threads=" + threads);
    gpu = !cpuOnly;
    var args = new ArrayList<>(List.of(executable().toString(), "--background", "--factory-startup",
        "--disable-autoexec", "--offline-mode", "--threads", Integer.toString(threads)));
    if (monitor) Collections.addAll(args, "--log", "render", "--log-level", "info");
    Collections.addAll(args, "--python-exit-code", "9", "--python", work.resolve("worker.py").toString(),
        "--", cpuOnly ? "cpu" : "auto");
    var builder = new ProcessBuilder(args).directory(work.toFile()).redirectErrorStream(true);
    builder.environment().put("BLENDER_USER_RESOURCES", work.resolve("profile").toString());
    builder.environment().put("PYTHONUTF8", "1");
    builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
    Process process = builder.start();
    PROCESSES.add(process);
    process.onExit().thenRun(() -> PROCESSES.remove(process));
    worker = process;
    if (stopped) { process.destroyForcibly(); checkRunning(); }
    if (monitor) {
      if (!preview) pauseControl = WorkerPause.attach(process);
      metrics = new WorkerMetrics(process.toHandle(), gpu);
      metricsTime = System.nanoTime();
      metrics.sample(metricsTime);
    }
    requests = process.outputWriter(StandardCharsets.UTF_8);
    var queue = new LinkedBlockingQueue<String>();
    responses = queue;
    diagnostic = "";
    Thread.ofPlatform().daemon().name("Cycles output").start(() -> {
      try (BufferedReader output = process.inputReader(StandardCharsets.UTF_8)) {
        String line;
        while ((line = output.readLine()) != null) {
          if (line.startsWith("ARWANA1 ")) queue.add(line.substring(8));
          else if (monitor && line.contains("| Fra:") && line.contains(" render ")) queue.add("LOG " + line);
          else if (!line.isBlank() && !line.startsWith("Blender ") && !line.startsWith("Error: Python:")) {
            String message = diagnostic + "\n" + line;
            diagnostic = message.substring(Math.max(0, message.length() - 900));
          }
        }
      } catch (IOException ex) {
        if (!stopped) diagnostic = ex.getMessage();
      } finally { queue.add("EXIT"); }
    });
    await("READY");
    trace("worker ready");
  }

  private void await(String expected) throws IOException {
    for (;;) {
      checkRunning();
      try {
        if (monitor) updateProgress();
        String response = responses.poll(400, TimeUnit.MILLISECONDS);
        if (response == null && worker.isAlive()) continue;
        if (response == null) throw new IOException("Cycles exited. " + diagnostic);
        if (expected.equals(response)) return;
        if (monitor) progress.message(response, System.nanoTime());
        if (response.startsWith("LOG ") || response.equals("SAVING")) continue;
        if (response.startsWith("STORAGE "))
          throw new FileSystemException("frame.png", null, response.substring(8));
        if (response.startsWith("DEVICE ")) {
          gpu = response.endsWith("GPU");
          trace(response);
        }
        else throw new IOException("Cycles did not complete the render. " + diagnostic);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        throw new InterruptedIOException("Render stopped");
      }
    }
  }

  private void updateProgress() throws IOException, InterruptedException {
    long now = System.nanoTime();
    if (now - metricsTime >= TimeUnit.SECONDS.toNanos(1)) {
      metrics.sample(now);
      metricsTime = now;
    }
    if (progress.retry) throw new RetryFrame();
    if (pauseRequested && pauseControl != null && pauseControl.suspend()) {
      try {
        while (pauseRequested && worker.isAlive()) {
          checkRunning();
          progress.tick(System.nanoTime(), -1, -1, false, true);
          Thread.sleep(150);
        }
      } finally {
        if (!pauseControl.resume() && worker.isAlive()) throw new RetryFrame();
      }
      metricsTime = now = System.nanoTime();
      metrics.sample(now);
    }
    progress.tick(now, metrics.cpu(), gpu ? metrics.gpu() : -1, metrics.active(), false);
  }

  private void checkRunning() throws InterruptedIOException {
    if (stopped || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Render stopped");
  }

  @Override
  public void stop() {
    stopped = true;
    Process current = worker;
    if (current != null) current.destroyForcibly();
    Thread thread = rendering;
    if (thread != null && thread != Thread.currentThread()) thread.interrupt();
  }

  private void closeProcess() {
    Process current = worker;
    worker = null;
    if (current == null) return;
    boolean interrupted = Thread.interrupted();
    try {
      current.destroyForcibly();
      current.waitFor(5, TimeUnit.SECONDS);
      current.getOutputStream().close();
    } catch (InterruptedException ex) {
      interrupted = true;
    } catch (IOException ignored) {
      // The worker may have closed its input first.
    } finally {
      if (pauseControl != null) { pauseControl.close(); pauseControl = null; }
      if (metrics != null) { metrics.close(); metrics = null; }
      if (interrupted) Thread.currentThread().interrupt();
    }
  }

  private synchronized void disposeScene() {
    closeProcess();
    if (work == null) return;
    // Windows can keep the worker's current directory locked briefly after exit.
    // Close the directory stream before removing the directory itself.
    boolean interrupted = Thread.interrupted();
    try {
      for (int attempt = 0; ; attempt++) {
        try {
          List<Path> paths;
          try (var files = Files.walk(work)) {
            paths = files.sorted(Comparator.reverseOrder()).toList();
          }
          for (Path path : paths) Files.deleteIfExists(path);
          break;
        } catch (FileSystemException ex) {
          if (attempt == 3) throw ex;
          try {
            Thread.sleep(75L << attempt);
          } catch (InterruptedException stopped) {
            interrupted = true;
          }
        }
      }
    } catch (IOException | UncheckedIOException ex) {
      System.err.println("Cannot remove Cycles temporary files: " + ex);
    } finally {
      work = null;
      if (interrupted) Thread.currentThread().interrupt();
    }
  }

  @Override
  public void dispose() {
    stop();
    disposeScene();
  }
}
