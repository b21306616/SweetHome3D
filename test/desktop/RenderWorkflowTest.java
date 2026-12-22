package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.j3d.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.*;

/** Opt-in, real ten-second Cycles camera move. Pass 1280 or 1920 to repeat it at delivery size. */
public final class RenderWorkflowTest {
  public static void main(String[] args) {
    try {
      if (args.length == 2 && args[0].equals("--verify")) {
        int width = Integer.parseInt(args[1]);
        verify(Path.of("out", "cycles-test", "Living-room-" + width + ".mov").toFile(), width, width * 9 / 16);
      } else {
        walkthrough(args.length == 0 ? 96 : Integer.parseInt(args[0]));
      }
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static void walkthrough(int width) throws Exception {
    var prefs = new DefaultUserPreferences();
    var recorder = new HomeFileRecorder(0, false, prefs, false, true, true);
    var url = prefs.getHomeExamples().stream().map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(s -> s.endsWith("/4BedroomHouse.xml")).findFirst().orElseThrow();
    var home = recorder.readHome(url);
    var camera = home.getStoredCameras().stream().filter(c -> "Living room".equals(c.getName()))
        .findFirst().orElseThrow().clone();
    home.setCamera(camera);
    home.getEnvironment().setVideoQuality(0);
    int height = width * 9 / 16;
    Path folder = Files.createDirectories(Path.of("out", "cycles-test"));
    File file = folder.resolve("Living-room-" + width + ".mov").toFile();
    float initial = camera.getYaw();
    long started = System.nanoTime();
    int[] first = null;
    try (var job = new RenderJob(null, prefs, home, null);
         var movie = new MovieWriter(file, width, height, 25, 250)) {
      var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < 250; i++) {
        camera.setYaw(initial - .35f + .7f * i / 249);
        if (!job.frame(null, camera, image)) throw new AssertionError("Unexpected renderer change");
        movie.append(image);
        if (i == 0) first = image.getRGB(0, 0, width, height, null, 0, width);
        if (i == 249 && Arrays.equals(first, image.getRGB(0, 0, width, height, null, 0, width)))
          throw new AssertionError("Camera did not move");
        if (i == 0 || i == 124 || i == 249)
          ImageIO.write(image, "png", folder.resolve("Living-room-" + width + "-" + i + ".png").toFile());
        if (i == 0 || (i + 1) % 25 == 0) System.out.printf("%d frames in %.1f s%n", i + 1,
            (System.nanoTime() - started) / 1e9);
      }
      movie.finish();
    }
    verify(file, width, height);
    if (RenderJob.exporting()) throw new AssertionError("Preview still suspended");
    System.out.println("Completed " + file);
  }

  private static void verify(File file, int width, int height) throws IOException {
    try (var input = new RandomAccessFile(file, "r")) {
      input.seek(28);
      long movieHeader = 20 + input.readLong();
      input.seek(input.length() - 250 * 8 - 4);
      if (input.readInt() != 250) throw new AssertionError("Incorrect sample count");
      for (int i = 0; i < 250; i++) {
        long offset = input.readLong(), cursor = input.getFilePointer();
        long end = i == 249 ? movieHeader : input.readLong();
        input.seek(offset);
        byte[] sample = new byte[Math.toIntExact(end - offset)];
        input.readFully(sample);
        var decoded = ImageIO.read(new ByteArrayInputStream(sample));
        if (decoded == null || decoded.getWidth() != width || decoded.getHeight() != height)
          throw new AssertionError("Invalid sample " + i);
        input.seek(cursor);
      }
    }
    System.out.println("Decoded 250 samples from " + file);
  }
}
