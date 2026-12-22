package com.eteks.sweethome3d.swing;

import java.io.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import com.eteks.sweethome3d.VideoCheckpoint;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.j3d.*;

/** Run 'interrupt' and 'recover' in separate VMs using the same disposable test directory. */
public final class VideoRecoveryTest {
  public static void main(String[] args) throws Exception {
    Path folder = Path.of(args[0]).toAbsolutePath();
    String profile = "com.eteks.sweethome3d.preferencesFolder";
    System.setProperty(profile, folder.toString());
    Locale.setDefault(Locale.US);
    if (!"0.64".equals(VideoProgressPanel.duration(16, 25))) throw new AssertionError("Wrong movie duration");
    var settings = new VideoCheckpoint.Settings("Studio", 128, 72, 25, 3,
        UserPreferences.ExportQuality.PHOTOREALISTIC, CyclesRenderer.class.getName());
    var frame = new BufferedImage(128, 72, BufferedImage.TYPE_INT_RGB);
    if ("interrupt".equals(args[1])) {
      if (Files.exists(folder)) throw new AssertionError("Use a fresh test directory");
      Home home = new Home();
      var a = home.getObserverCamera().clone();
      var b = a.clone();
      var c = a.clone();
      b.setX(345);
      c.setX(456);
      var job = VideoCheckpoint.create(home, new Camera[] {a, b, c}, settings);
      var movie = new MovieWriter(job.movie(), 128, 72, 25, 3, job.journal());
      if (!VideoCheckpoint.available().isEmpty()) throw new AssertionError("Unlocked active job");
      movie.append(frame);
      movie.append(frame);
      try (var out = new RandomAccessFile(job.movie(), "rw")) {
        out.seek(out.length() - 10);
        int old = out.read();
        out.seek(out.getFilePointer() - 1);
        out.write(old ^ 127);
        out.seek(out.length());
        out.writeInt(123);
      }
      try (var out = new FileOutputStream(job.journal(), true)) { out.write(7); }
      System.out.println("Interrupted after two frames with a damaged second frame and partial third");
      System.exit(0);
    }
    if (!"recover".equals(args[1])) throw new IllegalArgumentException();
    var entries = VideoCheckpoint.available();
    if (entries.size() != 1 || entries.getFirst().completed() != 2) throw new AssertionError(entries);
    try (var job = VideoCheckpoint.open(entries.getFirst().id())) {
      var saved = job.load().getEnvironment().getVideoCameraPath();
      if (saved.size() != 3 || saved.get(1).getX() != 345 || saved.get(2).getX() != 456
          || !settings.equals(job.settings())) throw new AssertionError("Lost scene or settings");
      try (var movie = new MovieWriter(job.movie(), 128, 72, 25, 3, job.journal())) {
        if (movie.completed() != 1) throw new AssertionError("Bad frame accepted");
        movie.append(frame);
        movie.append(frame);
        movie.finish();
      }
      Path expected = folder.resolve("expected.mov");
      try (var movie = new MovieWriter(expected.toFile(), 128, 72, 25, 3)) {
        for (int i = 0; i < 3; i++) movie.append(frame);
        movie.finish();
      }
      try (var movie = new MovieWriter(job.movie(), 128, 72, 25, 3, job.journal())) {
        if (movie.completed() != 3) throw new AssertionError("Lost unsaved movie");
        movie.finish();
      }
      if (Files.mismatch(expected, job.movie().toPath()) >= 0) throw new AssertionError("Recovered movie differs");
      job.restart(PhotoRenderer.class.getName());
      try (var movie = new MovieWriter(job.movie(), 128, 72, 25, 3, job.journal())) {
        if (movie.completed() != 0) throw new AssertionError("Mixed engines");
      }
      job.discard();
    }
    if (!VideoCheckpoint.available().isEmpty()) throw new AssertionError("Finished job leaked");
    System.out.println("Recovered verified frames, camera path, preset and byte-identical MOV across JVMs");
  }
}
