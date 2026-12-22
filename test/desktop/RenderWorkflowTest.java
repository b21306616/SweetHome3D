package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.*;

/** Opt-in ten-second camera move. Arguments: [--verify] [width [engine [quality]]]. */
public final class RenderWorkflowTest {
  public static void main(String[] args) {
    try {
      boolean verifyOnly = args.length > 0 && args[0].equals("--verify");
      int offset = verifyOnly ? 1 : 0;
      int width = args.length > offset ? Integer.parseInt(args[offset]) : 96;
      String name = args.length > offset + 1 ? args[offset + 1] : "Cycles";
      String engine = AbstractPhotoRenderer.getAvailableRenderers().stream()
          .filter(id -> name.equals(AbstractPhotoRenderer.displayName(id))).findFirst().orElseThrow();
      var quality = args.length > offset + 2 ? UserPreferences.ExportQuality.valueOf(args[offset + 2])
          : UserPreferences.ExportQuality.PHOTOREALISTIC;
      String suffix = args.length > offset + 1 ? "-" + name + "-" + quality : "";
      Path folder = Files.createDirectories(Path.of("out", "cycles-test"));
      File file = folder.resolve("Living-room-" + width + suffix + ".mov").toFile();
      if (!verifyOnly) walkthrough(width, engine, quality, file);
      verify(file, width, width * 9 / 16);
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static void walkthrough(int width, String engine, UserPreferences.ExportQuality quality, File file)
      throws Exception {
    var prefs = new DefaultUserPreferences();
    var recorder = new HomeFileRecorder(0, false, prefs, false, true, true);
    var url = prefs.getHomeExamples().stream().map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(s -> s.endsWith("/4BedroomHouse.xml")).findFirst().orElseThrow();
    var home = recorder.readHome(url);
    var camera = home.getStoredCameras().stream().filter(c -> "Living room".equals(c.getName()))
        .findFirst().orElseThrow().clone();
    home.setCamera(camera);
    home.getEnvironment().setVideoQuality(0);
    prefs.setVideoExportQuality(quality);
    int height = width * 9 / 16;
    Path folder = file.toPath().getParent();
    float initial = camera.getYaw();
    long started = System.nanoTime();
    int[] first = null;
    try (var job = new RenderJob(null, prefs, home, null, prefs.getVideoExportQuality());
         var movie = new MovieWriter(file, width, height, 25, 250)) {
      var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < 250; i++) {
        camera.setYaw(initial - .35f + .7f * i / 249);
        if (!job.frame(engine, camera, image)) throw new AssertionError("Unexpected renderer change");
        movie.append(image);
        if (i == 0) first = image.getRGB(0, 0, width, height, null, 0, width);
        if (i == 249 && Arrays.equals(first, image.getRGB(0, 0, width, height, null, 0, width)))
          throw new AssertionError("Camera did not move");
        if (i == 0 || i == 124 || i == 249)
          ImageIO.write(image, "png", folder.resolve(file.getName() + "-" + i + ".png").toFile());
        if (i == 0 || (i + 1) % 25 == 0) System.out.printf("%d frames in %.1f s%n", i + 1,
            (System.nanoTime() - started) / 1e9);
      }
      movie.finish();
    }
    if (RenderJob.exporting()) throw new AssertionError("Preview still suspended");
    System.out.println("Completed " + file);
  }

  private static void verify(File file, int width, int height) throws IOException {
    try (var input = new RandomAccessFile(file, "r")) {
      input.seek(28);
      long movieHeader = 20 + input.readLong();
      input.seek(movieHeader + 28);
      if (input.readInt() != 25 || input.readInt() != 250) throw new AssertionError("Movie timing");
      input.seek(input.length() - 250 * 8 - 4);
      if (input.readInt() != 250) throw new AssertionError("Incorrect sample count");
      double previous = 0, maxStep = 0;
      int previousHash = 0;
      for (int i = 0; i < 250; i++) {
        long offset = input.readLong(), cursor = input.getFilePointer();
        long end = i == 249 ? movieHeader : input.readLong();
        input.seek(offset);
        byte[] sample = new byte[Math.toIntExact(end - offset)];
        input.readFully(sample);
        var decoded = ImageIO.read(new ByteArrayInputStream(sample));
        if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height)
          throw new AssertionError("Invalid sample " + i);
        int[] pixels = decoded.getRGB(0, 0, width, height, null, 0, width);
        int hash = Arrays.hashCode(pixels);
        if (i > 0 && hash == previousHash) throw new AssertionError("Repeated frame " + i);
        previousHash = hash;
        long sum = 0;
        for (int c : pixels) sum += 54 * (c >> 16 & 255) + 183 * (c >> 8 & 255) + 19 * (c & 255);
        double mean = sum / (256.0 * pixels.length);
        if (i > 0) maxStep = Math.max(maxStep, Math.abs(mean - previous));
        previous = mean;
        if (i == 0 || i == 124 || i == 249) {
          File reference = new File(file + "-" + i + ".png");
          if (reference.exists()) {
            BufferedImage source = ImageIO.read(reference);
            int[] expected = source.getRGB(0, 0, width, height, null, 0, width);
            long squared = 0;
            for (int p = 0; p < pixels.length; p++) {
              for (int shift = 0; shift < 24; shift += 8) {
                int delta = (pixels[p] >> shift & 255) - (expected[p] >> shift & 255);
                squared += delta * delta;
              }
            }
            double psnr = 10 * Math.log10(255.0 * 255 * 3 * pixels.length / squared);
            System.out.printf(Locale.ROOT, "Source vs decoded frame %d: %.2f dB%n", i, psnr);
            if (psnr < 28) throw new AssertionError("Excessive compression loss");
            ImageIO.write(decoded, "png", new File(file + "-decoded-" + i + ".png"));
          }
        }
        input.seek(cursor);
      }
      System.out.printf(Locale.ROOT, "Largest change in mean luma between frames: %.3f / 255%n", maxStep);
      if (maxStep > 8) throw new AssertionError("Brightness jump during pan");
    }
    System.out.println("Decoded 250 samples from " + file);
  }
}
