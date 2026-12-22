package com.eteks.sweethome3d;

import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;
import com.eteks.sweethome3d.tools.OperatingSystem;

/** Local, exclusive video recovery store. Publish a job only after the scene is complete. */
public final class VideoCheckpoint implements AutoCloseable {
  public record Settings(String name, int width, int height, int fps, int frames,
                         ExportQuality quality, String engine) {
    public Settings {
      if (width < 10 || height < 10 || width > 10000 || height > 10000
          || frames < 1 || fps < 1 || fps > 120 || engine == null || quality == null)
        throw new IllegalArgumentException("Invalid video settings");
    }
  }
  public record Entry(String id, Settings settings, long created, int completed) { }

  private final Path directory;
  private final FileChannel lock;
  private Settings settings;
  private long created;
  private boolean discard;

  private static Path root() throws IOException {
    String profile = System.getProperty("com.eteks.sweethome3d.preferencesFolder");
    String local = System.getenv("LOCALAPPDATA");
    Path folder = profile != null ? Path.of(profile)
        : OperatingSystem.isWindows() && local != null && !local.isBlank()
            ? Path.of(local, "Arwana 3D Home Design") : OperatingSystem.getDefaultApplicationFolder().toPath();
    return folder.resolve("video-recovery");
  }

  public static long usableSpace() throws IOException {
    Path parent = root().toAbsolutePath();
    while (parent != null && !Files.exists(parent)) parent = parent.getParent();
    return parent == null ? 0 : parent.toFile().getUsableSpace();
  }

  private VideoCheckpoint(Path folder) throws IOException {
    directory = folder;
    if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing video");
    lock = FileChannel.open(folder.resolve("lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
        LinkOption.NOFOLLOW_LINKS);
    try {
      if (lock.tryLock() == null) throw new IOException("Video in use");
    } catch (IOException | RuntimeException ex) {
      lock.close();
      throw new IOException("Cannot lock video", ex);
    }
  }

  public static VideoCheckpoint create(Home snapshot, Camera[] path, Settings settings) throws IOException {
    if (path.length != settings.frames) throw new IOException("Incomplete camera path");
    Path folder = Files.createDirectories(root()).resolve(UUID.randomUUID().toString());
    var checkpoint = new VideoCheckpoint(Files.createDirectory(folder));
    checkpoint.discard = true;
    try {
      snapshot.setCamera(path[0]);
      snapshot.getEnvironment().setVideoCameraPath(Arrays.asList(path));
      new HomeFileRecorder(1).writeHome(snapshot, folder.resolve("scene.sh3d").toString());
      checkpoint.created = System.currentTimeMillis();
      checkpoint.publish(settings);
      checkpoint.discard = false;
      return checkpoint;
    } catch (RecorderException ex) {
      throw new IOException(ex.getMessage(), ex);
    } finally {
      if (checkpoint.discard) checkpoint.close();
    }
  }

  public Home load() throws IOException {
    try {
      Home home = new HomeFileRecorder().readHome(directory.resolve("scene.sh3d").toString());
      List<Camera> path = home.getEnvironment().getVideoCameraPath();
      if (path.size() != settings.frames) throw new IOException("Incomplete camera path");
      home.setCamera(path.get(0));
      return home;
    } catch (RecorderException ex) {
      throw new IOException(ex.getMessage(), ex);
    }
  }

  public File movie() { return directory.resolve("movie.mov").toFile(); }
  public File journal() { return directory.resolve("frames").toFile(); }
  public Settings settings() { return settings; }

  private void publish(Settings s) throws IOException {
    Properties p = new Properties();
    p.setProperty("name", s.name);
    p.setProperty("created", Long.toString(created));
    p.setProperty("width", Integer.toString(s.width));
    p.setProperty("height", Integer.toString(s.height));
    p.setProperty("fps", Integer.toString(s.fps));
    p.setProperty("frames", Integer.toString(s.frames));
    p.setProperty("quality", s.quality.name());
    p.setProperty("engine", s.engine);
    Path temporary = directory.resolve("pending");
    try (var out = new FileOutputStream(temporary.toFile())) {
      p.store(out, "Arwana video 1");
      out.getFD().sync();
    }
    Path target = directory.resolve("job.properties");
    try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
    catch (AtomicMoveNotSupportedException ex) {
      Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
    }
    settings = s;
  }

  /** Invalidate the old engine's frames before publishing an explicitly accepted switch. */
  public void restart(String engine) throws IOException {
    Files.deleteIfExists(journal().toPath());
    Settings s = settings;
    publish(new Settings(s.name, s.width, s.height, s.fps, s.frames, s.quality, engine));
  }

  public static VideoCheckpoint open(String id) throws IOException {
    Path folder = root().resolve(UUID.fromString(id).toString());
    var job = new VideoCheckpoint(folder);
    try {
      for (String file : List.of("job.properties", "scene.sh3d", "movie.mov", "frames", "pending"))
        if (Files.isSymbolicLink(folder.resolve(file))) throw new IOException("Invalid recovery file");
      Properties p = new Properties();
      try (var in = Files.newInputStream(folder.resolve("job.properties"))) { p.load(in); }
      job.created = Long.parseLong(p.getProperty("created"));
      job.settings = new Settings(p.getProperty("name", ""), Integer.parseInt(p.getProperty("width")),
          Integer.parseInt(p.getProperty("height")), Integer.parseInt(p.getProperty("fps")),
          Integer.parseInt(p.getProperty("frames")), ExportQuality.valueOf(p.getProperty("quality")),
          p.getProperty("engine"));
      return job;
    } catch (RuntimeException | IOException ex) {
      job.close();
      throw new IOException("Unavailable video", ex);
    }
  }

  public static List<Entry> available() throws IOException {
    List<Entry> entries = new ArrayList<>();
    if (Files.isDirectory(root())) {
      try (DirectoryStream<Path> dirs = Files.newDirectoryStream(root())) {
        for (Path dir : dirs) {
          if (!Files.isRegularFile(dir.resolve("job.properties"))) continue;
          String id = dir.getFileName().toString();
          try (var job = open(id)) {
            entries.add(new Entry(id, job.settings, job.created,
                (int)Math.min(job.settings.frames, job.journal().length() / 8)));
          } catch (IOException | IllegalArgumentException unavailable) {
            // Skip other windows' active exports and damaged metadata independently.
          }
        }
      }
    }
    entries.sort(Comparator.comparingLong(Entry::created).reversed());
    return entries;
  }

  /** Keep the MOV until the dialog closes for Save As, release the private scene now. */
  public void saved() {
    discard = true;
    try {
      Files.deleteIfExists(directory.resolve("job.properties"));
      Files.deleteIfExists(directory.resolve("scene.sh3d"));
      Files.deleteIfExists(journal().toPath());
    } catch (IOException ex) { System.err.println("Cannot remove saved video data: " + ex); }
  }

  public void discard() { discard = true; }

  public void close() {
    if (!lock.isOpen()) return;
    try {
      if (discard) {
        Files.deleteIfExists(directory.resolve("job.properties"));
        for (String file : List.of("pending", "scene.sh3d", "frames", "movie.mov"))
          Files.deleteIfExists(directory.resolve(file));
      }
    } catch (IOException ex) {
      System.err.println("Cannot remove video data: " + ex);
    } finally {
      try {
        lock.close();
        if (discard) {
          Files.deleteIfExists(directory.resolve("lock"));
          Files.deleteIfExists(directory);
        }
      } catch (IOException ex) { System.err.println("Cannot release video: " + ex); }
    }
  }
}
