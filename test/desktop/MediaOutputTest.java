package com.eteks.sweethome3d.swing;

import java.io.IOException;
import java.nio.file.Files;

public final class MediaOutputTest {
  public static void check() throws IOException {
    var dir = Files.createTempDirectory("Movie # ");
    var source = Files.createFile(dir.resolve("render.mov"));
    var target = Files.writeString(dir.resolve("saved.mov"), "previous");
    var png = Files.writeString(dir.resolve("photo.png"), "keep");
    var jpeg = dir.resolve("photo.jpg");
    try {
      MovieWriterTest.verify(source.toFile());
      Files.write(source, new byte[0]);
      var first = MediaOutput.photoFile(dir.toString(), "Room A/B", ".png", java.util.List.of());
      var second = MediaOutput.photoFile(dir.toString(), "room a?b", ".png", java.util.List.of(first));
      if (!first.getName().equals("Room A-B.png") || !second.getName().equals("room a-b (2).png")
          || !MediaOutput.photoFile(dir.toString(), "NUL", ".jpg", java.util.List.of()).getName().equals("_NUL.jpg")) {
        throw new AssertionError("Invalid or duplicate Windows batch output name");
      }
      var image = new java.awt.image.BufferedImage(16, 12, java.awt.image.BufferedImage.TYPE_INT_RGB);
      try {
        MediaOutput.savePhoto(image, png, "invalid", null);
        throw new AssertionError("Accepted unsupported format");
      } catch (IOException expected) {
        if (!Files.readString(png).equals("keep")) throw new AssertionError("Original photo lost");
      }
      try {
        MediaOutput.savePhoto(image, png, "PNG", null, () -> true);
        throw new AssertionError("Saved a cancelled photo");
      } catch (java.io.InterruptedIOException expected) {
        if (!Files.readString(png).equals("keep")) throw new AssertionError("Cancelled export replaced original");
      }
      MediaOutput.savePhoto(image, png, "PNG", null);
      MediaOutput.savePhoto(image, jpeg, "JPEG", .9f);
      if (javax.imageio.ImageIO.read(png.toFile()).getWidth() != 16
          || javax.imageio.ImageIO.read(jpeg.toFile()).getHeight() != 12) throw new AssertionError("Photo data");
      try {
        MediaOutput.saveMovie(source, target);
        throw new AssertionError("Empty movie was accepted");
      } catch (IOException expected) {
        if (!Files.readString(target).equals("previous")) throw new AssertionError("Lost existing movie");
      }
      Files.writeString(source, "new content");
      MediaOutput.saveMovie(source, target);
      if (Files.mismatch(source, target) != -1) throw new AssertionError("Movie copy mismatch");
    } finally {
      Files.deleteIfExists(png);
      Files.deleteIfExists(jpeg);
      Files.deleteIfExists(source);
      Files.deleteIfExists(target);
      Files.deleteIfExists(dir);
    }
    System.out.println("Photos, movie replacement, batch filenames and cancellation passed.");
  }
}
