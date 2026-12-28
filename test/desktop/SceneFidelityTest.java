package com.eteks.sweethome3d.j3d;

import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.media.j3d.*;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.tools.URLContent;

/** Reference views from disposable copies. The original Studio "Mirror" is a plain box. */
public final class SceneFidelityTest {
  /** Shared coordinates must split at UV seams and hard edges but weld on matching corners. */
  public static void checkMeshIndices() throws Exception {
    var mesh = new IndexedTriangleArray(4, GeometryArray.COORDINATES | GeometryArray.NORMALS
        | GeometryArray.TEXTURE_COORDINATE_2, 1, new int[] {0}, 6);
    mesh.setCoordinates(0, new float[] {0,0,0, 100,0,0, 0,100,0, 100,100,0});
    mesh.setNormals(0, new float[] {0,0,1, 0,0,-1, 0,0,1, 0,0,1});
    mesh.setTextureCoordinates(0, 0, new float[] {0,0, 1,0, 0,1, 1,1});
    mesh.setCoordinateIndices(0, new int[] {0,1,2, 2,1,3});
    mesh.setNormalIndices(0, new int[] {0,0,0, 0,1,0});
    mesh.setTextureCoordinateIndices(0, 0, new int[] {0,1,2, 3,1,3});
    var factory = new AbstractPhotoRenderer.PhotoObject3DFactory() {
      public Object createObject3D(Home h, Selectable item, boolean wait) {
        return new Shape3D(mesh);
      }
    };
    var home = new Home();
    home.addWall(new Wall(0, 0, 100, 0, 10, 250));
    Path dir = Files.createTempDirectory("mesh-test");
    try {
      for (int count : new int[] {6, 5, 4}) {
        if (count == 5) mesh.setTextureCoordinateIndex(0, 3, 2);
        if (count == 4) mesh.setNormalIndex(4, 0);
        CyclesScene.write(dir, home, factory);
        try (var in = new DataInputStream(Files.newInputStream(dir.resolve("room.bin")))) {
          in.skipNBytes(16); // Scene header
          if (in.readByte() != 2) throw new AssertionError("Expected material");
          in.skipNBytes(22); // Material payload
          if (in.readByte() != 3 || in.readInt() != 0 || in.readInt() != count || in.readInt() != 6
              || !in.readBoolean() || !in.readBoolean()) throw new AssertionError("Mesh split " + count);
          in.skipNBytes(count * 12L);
          int[] expected = {0, 1, 2, count == 6 ? 3 : 2, count == 4 ? 1 : count - 2, count - 1};
          for (int index : expected) if (in.readInt() != index) throw new AssertionError("Triangle order");
        }
      }
    } finally {
      Files.deleteIfExists(dir.resolve("room.bin"));
      Files.delete(dir);
    }
  }

  public static void checkLightPosition() {
    var room = new Room(new float[][] {{0,0}, {400,0}, {400,100}, {100,100}, {100,400}, {0,400}});
    var light = AbstractPhotoRenderer.ceilingLightCenter(room);
    if (!room.containsPoint(light.x, light.y, 0)) throw new AssertionError("Ceiling light outside room");
    var simple = new Room(new float[][] {{0,0}, {300,0}, {300,500}, {0,500}});
    var centered = AbstractPhotoRenderer.ceilingLightCenter(simple);
    if (centered.x != 150 || centered.y != 250) throw new AssertionError("Moved rectangular room light");
  }

  private static Home load(String file) throws Exception {
    var prefs = new DefaultUserPreferences();
    var path = prefs.getHomeExamples().stream().map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(s -> s.endsWith("/" + file + ".xml")).findFirst().orElseThrow();
    return new HomeFileRecorder(0, false, prefs, false, true, true).readHome(path);
  }

  private static class MirrorFactory extends AbstractPhotoRenderer.PhotoObject3DFactory {
    int faces;
    @Override
    public Object createObject3D(Home home, Selectable item, boolean waitForLoading) {
      var branch = super.createObject3D(home, item, waitForLoading);
      if (item instanceof HomePieceOfFurniture piece && "Mirror".equals(piece.getName()))
        mark((Node)branch);
      return branch;
    }
    private void mark(Node node) {
      if (node instanceof Shape3D shape) {
        shape.setUserData(ModelManager.MIRROR_SHAPE_PREFIX);
        faces++;
      } else if (node instanceof Group group) {
        for (int i = 0; i < group.numChildren(); i++) mark(group.getChild(i));
      } else if (node instanceof Link link) {
        mark(link.getSharedGroup());
      }
    }
  }

  public static void main(String[] args) {
    try {
      Path dir = Files.createDirectories(Path.of(args[0]));
      Home studio = load("Studio");
      var camera = studio.getObserverCamera();
      camera.setX(109);
      camera.setY(296);
      camera.setZ(170);
      camera.setYaw((float)Math.PI / 2);
      camera.setPitch(0);
      camera.setFieldOfView(.96f);
      studio.setCamera(camera);
      int[] control = render(studio, camera, null, dir, "Studio-box");
      var factory = new MirrorFactory();
      int[] reflected = render(studio, camera, factory, dir, "Studio-mirror");
      int changed = 0;
      for (int i = 0; i < reflected.length; i++) {
        if (Math.abs((control[i] & 255) - (reflected[i] & 255)) > 20) changed++;
      }
      if (factory.faces == 0 || changed < control.length / 10)
        throw new AssertionError("Missing reflection on mirror surface");
      System.out.println("Marked mirror shapes: " + factory.faces + ", changed pixels: " + changed);
      Home flat = load("2BedroomApartmentWithBowWindow");
      for (String name : List.of("Living room", "Hall")) {
        Camera view = flat.getStoredCameras().stream().filter(c -> name.equals(c.getName()))
            .findFirst().orElseThrow().clone();
        flat.setCamera(view);
        int[] day = render(flat, view, null, dir, name + "-day");
        view.setTime(view.getTime() + 12 * 3600_000L);
        int[] night = render(flat, view, null, dir, name + "-night");
        if (Arrays.equals(day, night)) throw new AssertionError("No time change for " + name);
      }
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static int[] render(Home home, Camera view, MirrorFactory factory, Path dir, String name)
      throws Exception {
    var renderer = new CyclesRenderer(home, factory, AbstractPhotoRenderer.Quality.PHOTOREALISTIC);
    try {
      int width = 320, height = 200;
      var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
      renderer.render(image, view, null);
      ImageIO.write(image, "png", dir.resolve(name + ".png").toFile());
      int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
      if (Arrays.stream(pixels).distinct().limit(100).count() < 100)
        throw new AssertionError("Blank " + name);
      System.out.println(name + " mean green " + Arrays.stream(pixels)
          .map(c -> (c >>> 8) & 255).average().orElseThrow());
      return pixels;
    } finally {
      renderer.dispose();
    }
  }
}
