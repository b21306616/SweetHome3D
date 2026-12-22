package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;

/** Decode each sample using the QuickTime index. */
public final class MovieWriterTest {
  public static void main(String[] args) throws IOException {
    File file = new File(args[0]);
    if (args.length == 2 && args[1].equals("--presets")) {
      verifyPresets(file);
      return;
    }
    verify(file);
    if (args.length == 2 && args[1].equals("--sparse")) {
      verifyLargeOffsets(file.getAbsoluteFile().getParentFile().toPath());
      System.out.println("Verified 64-bit media size and sample offsets at 2 and 4 GiB");
    }
    System.out.println("Verified all 250 JPEG samples, dimensions, frame timing and cancellation");
  }

  private static void verifyPresets(File file) throws IOException {
    javax.media.format.VideoFormat[] formats;
    try {
      var field = VideoPanel.class.getDeclaredField("VIDEO_FORMATS");
      field.setAccessible(true);
      formats = (javax.media.format.VideoFormat[])field.get(null);
    } catch (ReflectiveOperationException ex) {
      throw new AssertionError(ex);
    }
    for (var format : formats) {
      int w = format.getSize().width, h = format.getSize().height, fps = (int)format.getFrameRate();
      try (var movie = new MovieWriter(file, w, h, fps, 1)) {
        var frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        var g = frame.createGraphics();
        g.setPaint(new java.awt.GradientPaint(0, 0, java.awt.Color.WHITE, w, h, java.awt.Color.BLACK));
        g.fillRect(0, 0, w, h);
        g.dispose();
        movie.append(frame);
        movie.finish();
      }
      try (var input = new RandomAccessFile(file, "r")) {
        input.seek(28);
        long end = 20 + input.readLong();
        input.seek(end + 28);
        if (input.readInt() != fps || input.readInt() != 1) throw new AssertionError("Wrong timing");
        input.seek(input.length() - 8);
        long offset = input.readLong();
        input.seek(offset);
        byte[] bytes = new byte[Math.toIntExact(end - offset)];
        input.readFully(bytes);
        var image = ImageIO.read(new ByteArrayInputStream(bytes));
        if (image.getWidth() != w || image.getHeight() != h
            || (image.getRGB(0, 0) & 255) < 240 || (image.getRGB(w-1, h-1) & 255) > 15)
          throw new AssertionError("Invalid frame " + format);
        System.out.printf("Decoded %d x %d at %d fps%n", w, h, fps);
      }
    }
    System.out.println("Passed " + formats.length + " movie formats");
  }

  /** Opt in on NTFS. Sparse holes exercise the writer without producing 4 GiB of image data. */
  private static void verifyLargeOffsets(java.nio.file.Path directory) throws IOException {
    var test = directory.resolve("large-movie-" + java.util.UUID.randomUUID() + ".mov");
    try (var channel = java.nio.channels.FileChannel.open(test, java.nio.file.StandardOpenOption.CREATE_NEW,
        java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.SPARSE)) {
      if (channel.size() != 0) throw new AssertionError("Expected a new movie");
    }
    try {
      long[] positions = {(1L << 31) - 50, (1L << 31) + 1000, (1L << 32) - 50, (1L << 32) + 1000};
      var image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB);
      try (MovieWriter movie = new MovieWriter(test.toFile(), 16, 16, 25, positions.length)) {
        var fileField = MovieWriter.class.getDeclaredField("out");
        fileField.setAccessible(true);
        RandomAccessFile file = (RandomAccessFile)fileField.get(movie);
        for (long offset : positions) {
          file.seek(offset);
          movie.append(image);
        }
        movie.finish();
      } catch (ReflectiveOperationException ex) {
        throw new AssertionError(ex);
      }
      try (RandomAccessFile input = new RandomAccessFile(test.toFile(), "r")) {
        input.seek(28);
        long end = 20 + input.readLong();
        input.seek(end);
        if (end + input.readInt() != input.length()) throw new AssertionError("Truncated extended size");
        input.seek(input.length() - positions.length * 8);
        for (long offset : positions) {
          if (input.readLong() != offset) throw new AssertionError("Truncated offset " + offset);
          long next = input.getFilePointer();
          input.seek(offset);
          if (input.readUnsignedShort() != 0xffd8) throw new AssertionError("Missing sample");
          input.seek(next);
        }
      }
    } finally {
      java.nio.file.Files.deleteIfExists(test);
    }
  }

  static void verify(File file) throws IOException {
    int n = 250;
    BufferedImage frame = new BufferedImage(720, 405, BufferedImage.TYPE_INT_RGB);
    try (MovieWriter movie = new MovieWriter(file, 720, 405, 25, 2)) {
      movie.append(frame);
      try {
        movie.finish();
        throw new AssertionError("Incomplete movie accepted");
      } catch (IOException expected) { }
    }
    try (MovieWriter movie = new MovieWriter(file, 720, 405, 25, n)) {
      for (int i = 0; i < n; i++) {
        var g = frame.createGraphics();
        g.setColor(new java.awt.Color(i, i, i));
        g.fillRect(0, 0, 720, 405);
        g.dispose();
        movie.append(frame);
      }
      movie.finish();
    }
    try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
      input.seek(28);
      long moov = 20 + input.readLong();
      input.seek(moov);
      if (moov + input.readInt() != input.length() || input.readInt() != 0x6d6f6f76)
        throw new AssertionError("Invalid movie header");
      input.seek(moov + 28);
      if (input.readInt() != 25 || input.readInt() != n) throw new AssertionError("Incorrect duration");
      input.seek(input.length() - n * 8 - 12);
      if (input.readInt() != 0x636f3634 || input.readInt() != 0 || input.readInt() != n)
        throw new AssertionError("Missing 64-bit chunk table");
      for (int i = 0; i < n; i++) {
        long start = input.readLong();
        long saved = input.getFilePointer();
        long end = i + 1 == n ? moov : input.readLong();
        input.seek(start);
        byte[] jpeg = new byte[Math.toIntExact(end - start)];
        input.readFully(jpeg);
        var decoded = ImageIO.read(new ByteArrayInputStream(jpeg));
        if (decoded == null || decoded.getWidth() != 720 || decoded.getHeight() != 405
            || Math.abs((decoded.getRGB(360, 202) & 255) - i) > 2)
          throw new AssertionError("Bad sample " + i);
        input.seek(saved);
      }
    }
  }
}
