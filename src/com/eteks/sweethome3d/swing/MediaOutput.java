package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.function.BooleanSupplier;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.FileImageOutputStream;

/** Write beside the destination so a failed render or copy leaves the original intact. */
final class MediaOutput {
  private MediaOutput() {}

  static File photoFile(String directory, String name, String extension, Collection<File> planned) {
    String base = name.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*;]", "-").strip().replaceFirst("[. ]+$", "");
    if (base.isEmpty()) base = "Photo";
    if (base.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?")) base = "_" + base;
    File file = new File(directory, base + extension);
    for (int number = 2; planned.contains(file); number++) {
      file = new File(directory, base + " (" + number + ")" + extension);
    }
    return file;
  }

  static void savePhoto(BufferedImage image, Path target, String format, Float quality) throws IOException {
    savePhoto(image, target, format, quality, () -> false);
  }

  static void savePhoto(BufferedImage image, Path target, String format, Float quality,
                        BooleanSupplier cancelled) throws IOException {
    write(target, cancelled, temp -> {
      var writers = ImageIO.getImageWritersByFormatName(format);
      if (!writers.hasNext()) throw new IOException("No image writer for " + format);
      var writer = writers.next();
      try (var output = new FileImageOutputStream(temp.toFile())) {
        ImageWriteParam params = writer.getDefaultWriteParam();
        if ("JPEG".equals(format) && quality != null) {
          params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
          params.setCompressionQuality(quality);
        }
        writer.setOutput(output);
        writer.write(null, new IIOImage(image, null, null), params);
      } finally {
        writer.dispose();
      }
    });
  }

  static void saveMovie(Path source, Path target) throws IOException {
    long size = Files.size(source);
    if (size == 0) throw new IOException("The video encoder produced an empty file.");
    long space = target.toAbsolutePath().getParent().toFile().getUsableSpace();
    if (space > 0 && size > space) throw new IOException("Insufficient space for the movie");
    write(target, () -> false, temp -> {
      Files.copy(source, temp, StandardCopyOption.REPLACE_EXISTING);
      if (Files.size(temp) != size) throw new IOException("Incomplete movie copy");
    });
  }

  private interface Encoder {
    void encode(Path temp) throws IOException;
  }

  private static void write(Path target, BooleanSupplier cancelled, Encoder encoder) throws IOException {
    Path temp = Files.createTempFile(target.toAbsolutePath().getParent(), "export-", ".tmp");
    try {
      encoder.encode(temp);
      if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
        throw new InterruptedIOException("Export cancelled");
      }
      if (Files.size(temp) == 0) throw new IOException("Empty output");
      try {
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }
}
