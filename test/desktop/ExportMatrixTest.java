package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.model.UserPreferences.ExportQuality;
import com.eteks.sweethome3d.tools.URLContent;

/** Small real renders through the shared job and the production image and movie writers. */
public final class ExportMatrixTest {
  public static void main(String[] args) {
    try {
      run(Path.of(args[0]), args.length > 1 ? Integer.parseInt(args[1]) : 48,
          args.length > 2 && "--stills".equals(args[2]));
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  public static int checkViews(Home design, DefaultUserPreferences prefs, Path folder, String stem,
                               List<String> blank) throws IOException {
    int number = 0;
    Home snapshot = design.clone();
    try (var job = new RenderJob(null, prefs, snapshot, null, ExportQuality.LOW)) {
      for (Camera view : snapshot.getStoredCameras()) {
        String file = stem + "-" + ++number + ".png";
        BufferedImage frame = new BufferedImage(96, 60, BufferedImage.TYPE_INT_RGB);
        render(job, null, view, frame);
        ImageIO.write(frame, "png", folder.resolve(file).toFile());
        var colors = Arrays.stream(frame.getRGB(0, 0, 96, 60, null, 0, 96))
            .map(rgb -> rgb & 0xf8f8f8).distinct().count();
        System.out.println(file + " " + view.getName() + " colors " + colors);
        if (colors < 24) blank.add(file);
      }
    }
    return number;
  }

  private static void run(Path folder, int width, boolean stillsOnly) throws Exception {
    Files.createDirectories(folder);
    var prefs = new DefaultUserPreferences();
    var sample = prefs.getHomeExamples().stream()
        .map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/Studio.xml")).findFirst().orElseThrow();
    var home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(sample);
    var camera = home.getStoredCameras().stream().filter(c -> "Kitchen".equals(c.getName()))
        .findFirst().orElseThrow().clone();
    camera.setLens(Camera.Lens.PINHOLE);
    home.setCamera(camera);
    var other = camera.clone();
    other.setYaw(camera.getYaw() + .2f);
    int height = width * 9 / 16;
    var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    for (String engine : AbstractPhotoRenderer.getAvailableRenderers()) {
      var hashes = new HashSet<Integer>();
      for (ExportQuality quality : ExportQuality.values()) {
        String name = AbstractPhotoRenderer.displayName(engine) + "-" + quality;
        long start = System.nanoTime();
        prefs.setPhotoExportQuality(quality);
        prefs.setVideoExportQuality(quality);
        try (var job = new RenderJob(null, prefs, home, null, prefs.getPhotoExportQuality())) {
          render(job, engine, camera, image);
          Path file = folder.resolve(name + ".png");
          MediaOutput.savePhoto(image, file, "PNG", null);
          hashes.add(check(ImageIO.read(file.toFile()), width, height));
        }
        double photoTime = (System.nanoTime() - start) / 1e9;
        if (stillsOnly) {
          System.out.printf(Locale.ROOT, "%s photo %.2fs%n", name, photoTime);
          continue;
        }
        try (var batch = new RenderJob(null, prefs, home, null, prefs.getPhotoExportQuality())) {
          prefs.setPhotoExportQuality(quality == ExportQuality.LOW ? ExportQuality.HIGH : ExportQuality.LOW);
          int i = 0;
          for (Camera view : List.of(camera, other)) {
            render(batch, engine, view, image);
            Path file = folder.resolve(name + "-" + i++ + ".jpg");
            MediaOutput.savePhoto(image, file, "JPEG", .95f);
            check(ImageIO.read(file.toFile()), width, height);
          }
        }
        File mov = folder.resolve(name + ".mov").toFile();
        try (var job = new RenderJob(null, prefs, home, null, prefs.getVideoExportQuality());
             var movie = new MovieWriter(mov, width, height, 25, 2)) {
          job.monitorVideo();
          for (Camera view : List.of(camera, other)) {
            render(job, engine, view, image);
            if (AbstractPhotoRenderer.displayName(engine).equals("Cycles")) {
              if (job.status() == null || job.status().device() == null) throw new AssertionError("No Cycles data");
            } else if (job.frameProgress() <= 0) throw new AssertionError("No tile updates for " + name);
            movie.append(image);
          }
          movie.finish();
        }
        try (var file = new RandomAccessFile(mov, "r")) {
          file.seek(28);
          long end = 20 + file.readLong();
          file.seek(file.length() - 20);
          if (file.readInt() != 2) throw new AssertionError("Frame count");
          long a = file.readLong(), b = file.readLong();
          if (sample(file, a, b, width, height) == sample(file, b, end, width, height))
            throw new AssertionError("Repeated video frame");
        }
        if (RenderJob.exporting()) throw new AssertionError("Leaked export");
        System.out.printf(Locale.ROOT, "%s photo %.2fs, photo/batch/movie passed in %.2fs%n",
            name, photoTime, (System.nanoTime() - start) / 1e9);
      }
      if (hashes.size() != 4) throw new AssertionError("Duplicate photo profiles for " + engine);
    }
  }

  private static void render(RenderJob job, String engine, Camera camera, BufferedImage image) throws IOException {
    if (!job.frame(engine, camera, image)) throw new AssertionError("Renderer changed");
  }

  private static int sample(RandomAccessFile input, long start, long end, int w, int h) throws IOException {
    input.seek(start);
    byte[] jpeg = new byte[Math.toIntExact(end - start)];
    input.readFully(jpeg);
    return check(ImageIO.read(new ByteArrayInputStream(jpeg)), w, h);
  }

  private static int check(BufferedImage image, int w, int h) {
    if (image == null || image.getWidth() != w || image.getHeight() != h)
      throw new AssertionError("Invalid image");
    int[] rgb = image.getRGB(0, 0, w, h, null, 0, w);
    if (Arrays.stream(rgb).distinct().limit(24).count() < 24) throw new AssertionError("Blank image");
    long clipped = Arrays.stream(rgb).filter(color -> (color & 0xffffff) == 0xffffff).count();
    if (clipped > rgb.length / 5) throw new AssertionError("Washed-out Studio kitchen: " + clipped);
    return Arrays.hashCode(rgb);
  }
}
