/*
 * Arwana 3D Home Design. Distributed under the GNU General Public License v2 or later.
 */
package com.eteks.sweethome3d.j3d;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.media.j3d.*;
import javax.vecmath.*;
import com.sun.j3d.utils.geometry.GeometryInfo;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.viewcontroller.Object3DFactory;

/** Writes a detached home once per render session. Coordinates on disk are Z up, in metres. */
final class CyclesScene {
  private final Path directory;
  private final Object3DFactory factory;
  private final Map<Texture, Integer> textures = new IdentityHashMap<>();
  private final Map<Surface, Integer> materials = new HashMap<>();
  private final DataOutputStream data;
  private final Home home;
  private final int tint;

  private record Surface(int rgb, int image, float shininess, float opacity,
                         boolean mirror, float emission, boolean window) { }

  static void write(Path directory, Home home, Object3DFactory factory) throws IOException {
    try (var out = new DataOutputStream(new BufferedOutputStream(
        Files.newOutputStream(directory.resolve("room.bin")), 262144))) {
      new CyclesScene(directory, home, factory, out).write();
    }
  }

  private CyclesScene(Path directory, Home home, Object3DFactory factory, DataOutputStream out) {
    this.directory = directory;
    this.factory = factory == null ? new AbstractPhotoRenderer.PhotoObject3DFactory() : factory;
    this.home = home;
    this.tint = home.getEnvironment().getLightColor();
    this.data = out;
  }

  private void write() throws IOException {
    HomeEnvironment env = home.getEnvironment();
    float previous = env.getSubpartSizeUnderLight();
    try {
      env.setSubpartSizeUnderLight(0);
      data.writeInt(0x41525701);
      data.writeInt(env.getSkyColor());
      data.writeInt(tint);
      HomeTexture sky = env.getSkyTexture();
      data.writeFloat(sky == null ? 0 : sky.getXOffset());
      if (sky != null) {
        try (InputStream input = sky.getImage().openStream()) {
          Files.copy(input, directory.resolve("sky.img"));
        }
      }
      for (Selectable item : home.getSelectableViewableItems()) {
        writeItem(item);
      }
      Transform3D offset = new Transform3D();
      offset.setTranslation(new Vector3f(0, -.1f, 0));
      node(new Ground3D(home, -500000, -500000, 1000000, 1000000, true), offset, null, true);
      data.writeByte(0);
    } finally {
      env.setSubpartSizeUnderLight(previous);
    }
  }

  private void writeItem(Selectable item) throws IOException {
    interrupted();
    if (item instanceof Elevatable elevated && elevated.getLevel() != null
        && !elevated.getLevel().isViewableAndVisible()) return;
    if (item instanceof HomePieceOfFurniture piece && !piece.isVisible()) return;
    if (item instanceof HomeFurnitureGroup group) {
      for (HomePieceOfFurniture piece : group.getFurniture()) writeItem(piece);
      return;
    }
    Object object = factory.createObject3D(home, item, true);
    if (object instanceof Node root) {
      node(root, new Transform3D(), item instanceof HomeLight l ? l : null, item instanceof Room || item instanceof Wall);
    }
    if (item instanceof Room room && room.isCeilingVisible() && home.getEnvironment().getCeillingLightColor() > 0) {
      Level level = room.getLevel();
      float height = level != null ? level.getElevation() + level.getHeight() : home.getWallHeight();
      var center = AbstractPhotoRenderer.ceilingLightCenter(room);
      light(new Point3f(center.x, height - 25, center.y),
          home.getEnvironment().getCeillingLightColor(), 24, (float)Math.sqrt(room.getArea()) * .16f);
    }
    if (item instanceof HomeLight lamp && lamp.getPower() > 0 && lamp.getLightSourceMaterialNames().length == 0) {
      var manager = ModelManager.getInstance();
      Node model = null;
      if (lamp.isHorizontallyRotated()) {
        BranchGroup source = manager.loadModel(lamp.getModel());
        TransformGroup normalized = manager.getNormalizedTransformGroup(
            source, lamp.getModelRotation(), 1, lamp.isModelCenteredAtOrigin());
        normalized.addChild(source);
        model = normalized;
      }
      Transform3D t = manager.getPieceOfFurnitureNormalizedModelTransformation(lamp, model);
      for (LightSource source : lamp.getLightSources()) {
        Point3f pos = new Point3f(source.getX() - .5f, source.getZ() - .5f, .5f - source.getY());
        t.transform(pos);
        float radius = source.getDiameter() == null ? 3.25f : source.getDiameter() * lamp.getWidth() / 2;
        light(pos, source.getColor(), radius, 100 * lamp.getPower() * lamp.getPower());
      }
    }
  }

  private void light(Point3f pos, int rgb, float radius, float watts) throws IOException {
    data.writeByte(1);
    point(pos);
    data.writeInt(rgb);
    data.writeFloat(radius / 100);
    data.writeFloat(watts);
  }

  private void point(Point3f point) throws IOException {
    data.writeFloat(point.x / 100);
    data.writeFloat(-point.z / 100);
    data.writeFloat(point.y / 100);
  }

  private void node(Node node, Transform3D transform, HomeLight lamp, boolean opaque) throws IOException {
    if (node instanceof Link link) {
      node(link.getSharedGroup(), transform, lamp, opaque);
    } else if (node instanceof Group group) {
      if (group instanceof TransformGroup tg) {
        var local = new Transform3D();
        tg.getTransform(local);
        local.mul(transform, local);
        transform = local;
      }
      for (int i = 0; i < group.numChildren(); i++) {
        if (group instanceof Switch sw && sw.getWhichChild() != Switch.CHILD_ALL
            && (sw.getWhichChild() == Switch.CHILD_MASK ? !sw.getChildMask().get(i) : sw.getWhichChild() != i)) continue;
        node(group.getChild(i), transform, lamp, opaque);
      }
    } else if (node instanceof Shape3D shape) {
      interrupted();
      Appearance app = shape.getAppearance();
      if (app == null) app = new Appearance();
      if (app.getRenderingAttributes() != null && !app.getRenderingAttributes().getVisible()) return;
      float opacity = opaque || app.getTransparencyAttributes() == null ? 1 : 1 - app.getTransparencyAttributes().getTransparency();
      float emission = lamp != null && Arrays.asList(lamp.getLightSourceMaterialNames()).contains(app.getName()) ? lamp.getPower() : 0;
      if (opacity <= 0 && emission <= 0) return;
      String name = shape.getUserData() instanceof String str ? str : "";
      Color3f color = new Color3f(.75f, .75f, .75f);
      Material m = app.getMaterial();
      if (m != null) m.getDiffuseColor(color);
      else if (app.getColoringAttributes() != null) app.getColoringAttributes().getColor(color);
      Texture texture = app.getTexture();
      int image = 0;
      if (texture != null && texture.getImage(0) instanceof ImageComponent2D component) {
        Integer number = textures.get(texture);
        if (number == null) {
          BufferedImage pixels = component.getImage();
          number = textures.size() + 1;
          ImageIO.write(pixels, "png", directory.resolve(number + ".png").toFile());
          textures.put(texture, number);
        }
        image = number;
      }
      Surface surface = new Surface(color.get().getRGB(), image, m == null ? 1 : m.getShininess(),
          opacity, name.startsWith(ModelManager.MIRROR_SHAPE_PREFIX), emission,
          name.startsWith(ModelManager.WINDOW_PANE_SHAPE_PREFIX));
      Integer id = materials.get(surface);
      if (id == null) {
        id = materials.size();
        materials.put(surface, id);
        data.writeByte(2);
        data.writeInt(surface.rgb());
        data.writeInt(image);
        data.writeFloat(surface.shininess());
        data.writeFloat(opacity);
        data.writeBoolean(surface.mirror());
        data.writeFloat(emission);
        data.writeBoolean(surface.window());
      }
      for (int i = 0; i < shape.numGeometries(); i++) {
        if (shape.getGeometry(i) instanceof GeometryArray geometry && !(geometry instanceof LineArray
            || geometry instanceof LineStripArray || geometry instanceof IndexedLineArray
            || geometry instanceof IndexedLineStripArray || geometry instanceof PointArray
            || geometry instanceof IndexedPointArray)) {
          mesh(geometry, transform, app, id);
        }
      }
    }
  }

  // GeometryInfo.indexify(true) in the bundled Java 3D version hashes every
  // IndexRow to zero. On detailed models a single mesh can take minutes.
  // Weld only identical corners, in their original order. In particular, a
  // shared position on a hard edge or UV seam can require several vertices.
  private record Corner(int[] indices) {
    @Override public int hashCode() { return Arrays.hashCode(indices); }
    @Override public boolean equals(Object other) {
      return other instanceof Corner c && Arrays.equals(indices, c.indices);
    }
  }

  private void mesh(GeometryArray g, Transform3D t, Appearance app, int material) throws IOException {
    GeometryInfo geo = new GeometryInfo(g);
    geo.convertToIndexedTriangles();
    Point3f[] points = geo.getCoordinates();
    int[] positions = geo.getCoordinateIndices();
    if (positions.length == 0) return;
    int[] normalIndices = geo.getNormalIndices();
    int[] colors = geo.getColorIndices();
    int[][] textures = new int[geo.getTexCoordSetCount()][];
    for (int i = 0; i < textures.length; i++) textures[i] = geo.getTextureCoordinateIndices(i);
    Map<Corner, Integer> vertices = new LinkedHashMap<>();
    int[] indices = new int[positions.length];
    for (int i = 0; i < indices.length; i++) {
      if ((i & 16383) == 0) interrupted();
      int[] key = new int[3 + textures.length];
      key[0] = positions[i];
      key[1] = normalIndices == null ? 0 : normalIndices[i];
      key[2] = colors == null ? 0 : colors[i];
      for (int j = 0; j < textures.length; j++) key[3 + j] = textures[j][i];
      indices[i] = vertices.computeIfAbsent(new Corner(key), ignored -> vertices.size());
    }
    boolean reverse = app.getPolygonAttributes() != null
        && app.getPolygonAttributes().getCullFace() == PolygonAttributes.CULL_FRONT;
    Vector3f[] normals = geo.getNormals();
    Transform3D normal = new Transform3D();
    if (normals != null) {
      try { normal.invert(t); normal.transpose(); }
      catch (SingularMatrixException ex) { normals = null; }
    }
    Object[] uv = geo.getTexCoordSetCount() == 0 ? null : geo.getTextureCoordinates(0);
    TexCoordGeneration gen = app.getTexCoordGeneration();
    Vector4f s = new Vector4f(), v = new Vector4f();
    boolean generate = gen != null && gen.getEnable() && gen.getGenMode() == TexCoordGeneration.OBJECT_LINEAR;
    if (generate) { gen.getPlaneS(s); gen.getPlaneT(v); }
    Transform3D tex = new Transform3D();
    if (app.getTextureAttributes() != null) app.getTextureAttributes().getTextureTransform(tex);
    data.writeByte(3);
    data.writeInt(material);
    data.writeInt(vertices.size());
    data.writeInt(indices.length);
    data.writeBoolean(normals != null);
    boolean mapped = generate || uv != null;
    data.writeBoolean(mapped);
    Point3f p = new Point3f();
    for (Corner vertex : vertices.keySet()) {
      t.transform(points[vertex.indices[0]], p);
      point(p);
    }
    boolean flip = reverse ^ t.determinant() < 0;
    for (int i = 0; i < indices.length; i += 3) {
      data.writeInt(indices[i]);
      data.writeInt(indices[i + (flip ? 2 : 1)]);
      data.writeInt(indices[i + (flip ? 1 : 2)]);
    }
    if (normals != null) {
      Vector3f n = new Vector3f();
      for (Corner vertex : vertices.keySet()) {
        normal.transform(normals[vertex.indices[1]], n);
        if (n.lengthSquared() > 0) n.normalize();
        if (reverse) n.negate();
        data.writeFloat(n.x); data.writeFloat(-n.z); data.writeFloat(n.y);
      }
    }
    if (mapped) {
      for (Corner vertex : vertices.keySet()) {
        Point3f q = points[vertex.indices[0]];
        if (generate) p.set(s.x*q.x + s.y*q.y + s.z*q.z + s.w, v.x*q.x + v.y*q.y + v.z*q.z + v.w, 0);
        else if (uv[vertex.indices[3]] instanceof TexCoord2f tc) p.set(tc.x, tc.y, 0);
        else p.set(0, 0, 0);
        tex.transform(p);
        data.writeFloat(p.x); data.writeFloat(p.y);
      }
    }
  }

  private static void interrupted() throws InterruptedIOException {
    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Scene export cancelled");
  }
}
