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

/** One private, persistent Cycles session. Never loads native code in the editor VM. */
public final class CyclesRenderer extends AbstractPhotoRenderer {
  public enum Pass { MOTION, DETAIL, DRAFT, STILL, FINAL }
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
    renderPass(image, camera, getQuality() == Quality.HIGH ? Pass.FINAL : Pass.DRAFT);
    if (observer != null) observer.imageUpdate(image, ImageObserver.ALLBITS, 0, 0, image.getWidth(), image.getHeight());
  }

  public synchronized void renderPass(BufferedImage image, Camera camera, Pass pass) throws IOException {
    checkRunning();
    rendering = Thread.currentThread();
    try {
      if (work == null) {
        if (!isAvailable()) throw new FileNotFoundException("Cycles runtime is missing. Repair the Arwana installation.");
        work = Files.createTempDirectory("arwana-render-");
        try (InputStream script = CyclesRenderer.class.getResourceAsStream("cycles_worker.py")) {
          if (script == null) throw new IOException("Missing Cycles worker");
          Files.copy(script, work.resolve("worker.py"));
        }
        CyclesScene.write(work, getHome(), factory);
      }
      try {
        frame(image, camera, pass);
      } catch (IOException failure) {
        checkRunning();
        if (cpuOnly || !gpu) throw failure;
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

  private void frame(BufferedImage image, Camera camera, Pass pass) throws IOException {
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
    await("FRAME " + id);
    checkRunning();
    BufferedImage rendered = ImageIO.read(frame.toFile());
    if (rendered == null || rendered.getWidth() != width || rendered.getHeight() != height)
      throw new IOException("Cycles returned an incomplete frame");
    var g = image.createGraphics();
    try { g.drawImage(rendered, 0, 0, null); }
    finally { g.dispose(); rendered.flush(); }
  }

  private void start() throws IOException {
    checkRunning();
    int cores = Runtime.getRuntime().availableProcessors();
    int threads = getQuality() == Quality.LOW ? Math.max(1, cores / 2) : Math.max(1, cores - 2);
    gpu = !cpuOnly;
    var builder = new ProcessBuilder(executable().toString(), "--background", "--factory-startup",
        "--disable-autoexec", "--offline-mode", "--threads", Integer.toString(threads),
        "--python-exit-code", "9", "--python", work.resolve("worker.py").toString(),
        "--", cpuOnly ? "cpu" : "auto").directory(work.toFile()).redirectErrorStream(true);
    builder.environment().put("BLENDER_USER_RESOURCES", work.resolve("profile").toString());
    builder.environment().put("PYTHONUTF8", "1");
    builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
    Process process = builder.start();
    PROCESSES.add(process);
    process.onExit().thenRun(() -> PROCESSES.remove(process));
    worker = process;
    if (stopped) { process.destroyForcibly(); checkRunning(); }
    requests = process.outputWriter(StandardCharsets.UTF_8);
    var queue = new LinkedBlockingQueue<String>();
    responses = queue;
    diagnostic = "";
    Thread.ofPlatform().daemon().name("Cycles output").start(() -> {
      try (BufferedReader output = process.inputReader(StandardCharsets.UTF_8)) {
        String line;
        while ((line = output.readLine()) != null) {
          if (line.startsWith("ARWANA1 ")) queue.add(line.substring(8));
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
  }

  private void await(String expected) throws IOException {
    for (;;) {
      checkRunning();
      try {
        String response = responses.poll(30, TimeUnit.MINUTES);
        if (expected.equals(response)) return;
        if (response == null) throw new IOException("Cycles timed out");
        if (response.startsWith("DEVICE ")) gpu = response.endsWith("GPU");
        else throw new IOException("Cycles did not complete the render. " + diagnostic);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
        throw new InterruptedIOException("Render stopped");
      }
    }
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
      if (interrupted) Thread.currentThread().interrupt();
    }
  }

  private synchronized void disposeScene() {
    closeProcess();
    if (work == null) return;
    try (var files = Files.walk(work)) {
      for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
    } catch (IOException ex) {
      System.err.println("Cannot remove Cycles temporary files: " + ex);
    }
    work = null;
  }

  @Override
  public void dispose() {
    stop();
    disposeScene();
  }
}
