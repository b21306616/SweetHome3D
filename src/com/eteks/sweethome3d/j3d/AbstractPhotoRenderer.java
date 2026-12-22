/*
 * AbstractPhotoRenderer.java 14 Feb 2022
 *
 * Sweet Home 3D, Copyright (c) 2026 Space Mushrooms <info@sweethome3d.com>
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */
package com.eteks.sweethome3d.j3d;

import java.awt.image.BufferedImage;
import java.awt.image.ImageObserver;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import javax.media.j3d.Bounds;
import javax.media.j3d.GeometryArray;
import javax.media.j3d.Group;
import javax.media.j3d.IndexedGeometryArray;
import javax.media.j3d.Node;
import javax.media.j3d.PolygonAttributes;
import javax.media.j3d.Texture;
import javax.media.j3d.Transform3D;
import javax.media.j3d.TransformGroup;
import javax.vecmath.Matrix4f;
import javax.vecmath.Point3f;
import javax.vecmath.TexCoord2f;
import javax.vecmath.Vector3f;
import javax.vecmath.Vector4f;

import com.eteks.sweethome3d.model.Camera;
import com.eteks.sweethome3d.model.Compass;
import com.eteks.sweethome3d.model.DimensionLine;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.ObserverCamera;
import com.eteks.sweethome3d.model.Room;
import com.eteks.sweethome3d.model.Selectable;
import com.eteks.sweethome3d.model.Transformation;
import com.eteks.sweethome3d.viewcontroller.Object3DFactory;

/**
 * A renderer able to create a photo realistic image of a home.
 * @author Emmanuel Puybaret
 * @author Frédéric Mantegazza (Sun location algorithm)
 */
public abstract class AbstractPhotoRenderer {
  public enum Quality {
    LOW, MEDIUM, HIGH, PHOTOREALISTIC;

    boolean detailedMaterials() {
      return this == HIGH || this == PHOTOREALISTIC;
    }
  }

  private final Quality quality;
  private volatile java.util.concurrent.atomic.LongAdder completedPixels;
  private volatile long framePixels;

  /** Tile completion for the in-process video renderers. No pixel data crosses threads. */
  public final void beginFrameProgress(int width, int height) {
    framePixels = (long)width * height;
    completedPixels = new java.util.concurrent.atomic.LongAdder();
  }

  protected final void tileCompleted(int width, int height) {
    var pixels = completedPixels;
    if (pixels != null && width > 0 && height > 0) pixels.add((long)width * height);
  }

  public final double frameProgress() {
    var pixels = completedPixels;
    return pixels == null ? 0 : Math.min(1, (double)pixels.sum() / framePixels);
  }
  private final Home    home;

  public AbstractPhotoRenderer(Home home, Quality quality) {
    this.home = home;
    this.quality = quality;
  }

  public static String engine(String name) {
    return name == null || name.isBlank() ? CyclesRenderer.class.getName() : name;
  }

  public static String displayName(String name) {
    if (engine(name).equals(CyclesRenderer.class.getName())) return "Cycles";
    if (PhotoRenderer.class.getName().equals(name)) return "Sunflow";
    if (YafarayRenderer.class.getName().equals(name)) return "YafaRay";
    return name.substring(name.lastIndexOf('.') + 1);
  }

  /** A camera may name an engine, but cannot load an arbitrary class from a project file. */
  public static AbstractPhotoRenderer createInstance(String name, Home home,
      Object3DFactory factory, Quality quality) throws IOException {
    name = engine(name);
    if (!getAvailableRenderers().contains(name)) throw new IOException("Unavailable renderer: " + name);
    try {
      var constructor = Class.forName(name).asSubclass(AbstractPhotoRenderer.class)
          .getConstructor(Home.class, Object3DFactory.class, Quality.class);
      AbstractPhotoRenderer renderer = constructor.newInstance(home, factory, quality);
      if (renderer.isAvailable()) return renderer;
      renderer.dispose();
      throw new IOException(displayName(name) + " is unavailable. Check the Arwana installation.");
    } catch (ReflectiveOperationException | LinkageError | ClassCastException ex) {
      throw new IOException("Cannot start " + displayName(name), ex);
    }
  }

  public static List<String> getAvailableRenderers() {
    List<String> names = new ArrayList<>();
    names.add(CyclesRenderer.class.getName());
    String configured = System.getProperty("com.eteks.sweethome3d.j3d.rendererClassNames",
        YafarayRenderer.class.getName() + "," + PhotoRenderer.class.getName());
    for (String name : configured.split(",")) {
      name = name.trim();
      if (!name.isEmpty() && !names.contains(name)) names.add(name);
    }
    return names;
  }

  /**
   * Returns <code>true</code> if this render is able to run in the current environment.
   */
  public boolean isAvailable() {
    return true;
  }

  public abstract String getName();

  /**
   * Returns the rendered home.
   */
  public Home getHome() {
    return this.home;
  }

  /**
   * Returns the quality used to render a home.
   */
  public Quality getQuality() {
    return this.quality;
  }

  /**
   * Renders home in <code>image</code> at the given <code>camera</code> location and image size.
   * The rendered objects of the home are the same ones since last call to render or construction.
   */
  public void render(final BufferedImage image,
                     Camera camera,
                     final ImageObserver observer) throws IOException {
    render(image, camera, null, observer);
  }

  /**
   * Renders home in <code>image</code> at the given <code>camera</code> location and image size.
   * The home objects listed in <code>updatedItems</code> will be updated in the renderer,
   * allowing animations or modifications of their appearance.
   */
  public abstract void render(final BufferedImage image,
                              Camera camera,
                              List<? extends Selectable> updatedItems,
                              final ImageObserver observer) throws IOException;
  /**
   * Stops the rendering process.
   */
  public abstract void stop();

  /**
   * Disposes temporary data that may be required to run this renderer.
   * Trying to use this renderer after a call to this method may lead to errors.
   */
  public abstract void dispose();

  /** The bounding-box center can lie in another room in a U-shaped or L-shaped floor plan.
   * Keep the original center when possible, otherwise choose the widest interior span
   * through either center axis. This also avoids placing a light in a courtyard. */
  static java.awt.geom.Point2D.Float ceilingLightCenter(Room room) {
    float x = room.getXCenter(), y = room.getYCenter();
    var result = new java.awt.geom.Point2D.Float(x, y);
    if (room.containsPoint(x, y, 0)) return result;
    float[][] points = room.getPoints();
    float[] crossings = new float[points.length];
    float widest = 0;
    for (int axis = 0; axis < 2; axis++) {
      int other = 1 - axis;
      float center = axis == 0 ? x : y;
      int count = 0;
      for (int i = 0; i < points.length; i++) {
        float[] a = points[i], b = points[(i + 1) % points.length];
        if ((a[axis] > center) != (b[axis] > center)) {
          float t = (center - a[axis]) / (b[axis] - a[axis]);
          crossings[count++] = a[other] + t * (b[other] - a[other]);
        }
      }
      Arrays.sort(crossings, 0, count);
      for (int i = 1; i < count; i += 2) {
        float span = crossings[i] - crossings[i - 1];
        if (span > widest) {
          float middle = crossings[i - 1] + span / 2;
          result.setLocation(axis == 0 ? center : middle, axis == 0 ? middle : center);
          widest = span;
        }
      }
    }
    return result;
  }

  /** Scale direct light work without changing light placement, power or color. */
  protected int lightSamples(int full) {
    return switch (this.quality) {
      case LOW -> Math.max(1, full / 4);
      case MEDIUM -> Math.max(1, full / 2);
      default -> full;
    };
  }

  /**
   * Returns the value of the given rendering parameter.
   */
  protected String getRenderingParameterValue(String parameterName) {
    // Try to retrieve overridden parameter value from System property
    // (for example: System property com.eteks.sweethome3d.j3d.PhotoRenderer.lowQuality.antiAliasing.min)
    String baseName = getClass().getName();
    String key = this.quality.name().toLowerCase(Locale.ENGLISH) + "Quality." + parameterName;
    String value = System.getProperty(baseName + '.' + key);
    if (value != null) return value;
    ResourceBundle settings = ResourceBundle.getBundle(baseName);
    // Only the differences from the original two profiles need to be specified.
    if (!settings.containsKey(key)) {
      key = (this.quality.detailedMaterials() ? "highQuality." : "lowQuality.") + parameterName;
      value = System.getProperty(baseName + '.' + key);
    }
    return value != null ? value : settings.getString(key);
  }

  /**
   * Sets the transformations applied to <code>node</code> children.
   */
  void updateModelTransformations(Node node, Transformation[] transformations) {
    for (Transformation transformation : transformations) {
      String transformUserData = transformation.getName() + ModelManager.DEFORMABLE_TRANSFORM_GROUP_SUFFIX;
      updateTransformation(node, transformUserData, transformation.getMatrix());
    }
  }

  /**
   * Sets the transformation matrix of the children which user data is equal to <code>transformGroupUserData</code>.
   */
  private void updateTransformation(Node node, String transformGroupUserData, float[][] matrix) {
    if (node instanceof Group) {
      if (node instanceof TransformGroup
          && transformGroupUserData.equals(node.getUserData())) {
        Matrix4f transformMatrix = new Matrix4f();
        transformMatrix.setRow(0, matrix[0]);
        transformMatrix.setRow(1, matrix[1]);
        transformMatrix.setRow(2, matrix[2]);
        transformMatrix.setRow(3, new float [] {0, 0, 0, 1});
        ((TransformGroup)node).setTransform(new Transform3D(transformMatrix));
      } else {
        Enumeration<?> enumeration = ((Group)node).getAllChildren();
        while (enumeration.hasMoreElements()) {
          updateTransformation((Node)enumeration.nextElement(), transformGroupUserData, matrix);
        }
      }
    }
    // No Link parsing
  }

  /**
   * Returns <code>true</code> if the <code>node<code> or its children with a user data equal to
   * <code>transformGroupUserData</code> intersects with <code>lightBounds</code>.
   */
  boolean intersectsDeformedNode(Node node, Bounds lightBounds,
                                 String transformGroupUserData) {
    if (node instanceof Group) {
      if (node instanceof TransformGroup) {
        if (transformGroupUserData.equals(node.getUserData())
            && ModelManager.getInstance().getBounds(node).intersect(lightBounds)) {
          return true;
        }
      }
      Enumeration<?> enumeration = ((Group)node).getAllChildren();
      while (enumeration.hasMoreElements()) {
        if (intersectsDeformedNode((Node)enumeration.nextElement(), lightBounds, transformGroupUserData)) {
          return true;
        }
      }
    }
    // No Link parsing
    return false;
  }

  /**
   * Returns the transformation applied from <code>node<code> to its child which user data
   * is equal to <code>transformGroupUserData</code>.
   */
  Transform3D getDeformation(Node node, Transform3D parentTransformation,
                             String transformGroupUserData) {
    if (node instanceof Group) {
      if (node instanceof TransformGroup) {
        parentTransformation = new Transform3D(parentTransformation);
        Transform3D transform = new Transform3D();
        ((TransformGroup)node).getTransform(transform);
        parentTransformation.mul(transform);
        if (transformGroupUserData.equals(node.getUserData())) {
          return parentTransformation;
        }
      }
      Enumeration<?> enumeration = ((Group)node).getAllChildren();
      while (enumeration.hasMoreElements()) {
        Transform3D transform = getDeformation((Node)enumeration.nextElement(), parentTransformation,
            transformGroupUserData);
        if (transform != null) {
          return transform;
        }
      }
    }
    // No Link parsing
    return null;
  }

  /**
   * Returns sun direction at a given <code>time</code>.
   * @author Frédéric Mantegazza
   */
  float [] getSunDirection(Compass compass, long time) {
    float elevation = compass.getSunElevation(time);
    float azimuth = compass.getSunAzimuth(time);
    azimuth += compass.getNorthDirection() - Math.PI / 2f;
    return new float [] {(float)(Math.cos(azimuth) * Math.cos(elevation)),
                         (float)Math.sin(elevation),
                         (float)(Math.sin(azimuth) * Math.cos(elevation))};
  }

  /**
   * Returns texture coordinates generated with <code>texCoordGeneration</code> computed
   * as described in <code>TexCoordGeneration</code> javadoc.
   */
  TexCoord2f generateTextureCoordinates(float x, float y, float z,
                                        Vector4f planeS,
                                        Vector4f planeT) {
    return new TexCoord2f(x * planeS.x + y * planeS.y + z * planeS.z + planeS.w,
        x * planeT.x + y * planeT.y + z * planeT.z + planeT.w);
  }

  /**
   * Returns the sum of line integers in <code>stripVertexCount</code> array.
   */
  int getLineCount(int [] stripVertexCount) {
    int lineCount = 0;
    for (int strip = 0; strip < stripVertexCount.length; strip++) {
      lineCount += stripVertexCount [strip] - 1;
    }
    return lineCount;
  }

  /**
   * Returns the sum of triangle integers in <code>stripVertexCount</code> array.
   */
  int getTriangleCount(int [] stripVertexCount) {
    int triangleCount = 0;
    for (int strip = 0; strip < stripVertexCount.length; strip++) {
      triangleCount += stripVertexCount [strip] - 2;
    }
    return triangleCount;
  }

  /**
   * Applies to <code>vertex</code> the given transformation, and stores it in <code>vertices</code>.
   */
  void exportVertex(Transform3D transformationToParent,
                    Point3f vertex, int index,
                    float [] vertices) {
    transformationToParent.transform(vertex);
    index *= 3;
    vertices [index++] = vertex.x;
    vertices [index++] = vertex.y;
    vertices [index] = vertex.z;
  }

  /**
   * Applies to <code>normal</code> the given transformation, and stores it in <code>normals</code>.
   */
  void exportNormal(Transform3D transformationToParent,
                    Vector3f normal, int index,
                    float [] normals,
                    boolean backFaceNormalFlip) {
    if (backFaceNormalFlip) {
      normal.negate();
    }
    transformationToParent.transform(normal);
    int i = index * 3;
    normals [i++] = normal.x;
    normals [i++] = normal.y;
    normals [i] = normal.z;
  }

  /**
   * Stores <code>textureCoordinates</code> in <code>uvs</code>.
   */
  void exportTextureCoordinates(TexCoord2f textureCoordinates,
                                Transform3D textureTransform,
                                int index, float [] uvs) {
    index *= 2;
    if (textureTransform.getBestType() != Transform3D.IDENTITY) {
      Point3f transformedCoordinates = new Point3f(textureCoordinates.x, textureCoordinates.y, 0);
      textureTransform.transform(transformedCoordinates);
      uvs [index++] = transformedCoordinates.x;
      uvs [index] = transformedCoordinates.y;
    } else {
      uvs [index++] = textureCoordinates.x;
      uvs [index] = textureCoordinates.y;
    }
  }

  /**
   * Stores in <code>verticesIndices</code> the indices given at vertexIndex1, vertexIndex2.
   */
  void exportIndexedLine(IndexedGeometryArray geometryArray,
                         int vertexIndex1, int vertexIndex2,
                         int [] verticesIndices,
                         int index) {
    verticesIndices [index++] = geometryArray.getCoordinateIndex(vertexIndex1);
    verticesIndices [index] = geometryArray.getCoordinateIndex(vertexIndex2);
  }

  /**
   * Stores in <code>verticesIndices</code> the indices given at vertexIndex1, vertexIndex2, vertexIndex3.
   */
  int exportIndexedTriangle(IndexedGeometryArray geometryArray,
                            int vertexIndex1, int vertexIndex2, int vertexIndex3,
                            int [] verticesIndices, int [] normalsIndices, int [] textureCoordinatesIndices,
                            int index,
                            float [] vertices,
                            Set<Triangle> exportedTriangles,
                            int cullFace) {
    if (cullFace == PolygonAttributes.CULL_FRONT) {
      // Reverse vertex order
      int tmp = vertexIndex1;
      vertexIndex1 = vertexIndex3;
      vertexIndex3 = tmp;
    }

    int coordinateIndex1 = geometryArray.getCoordinateIndex(vertexIndex1);
    int coordinateIndex2 = geometryArray.getCoordinateIndex(vertexIndex2);
    int coordinateIndex3 = geometryArray.getCoordinateIndex(vertexIndex3);
    Triangle exportedTriangle = new Triangle(vertices, coordinateIndex1, coordinateIndex2, coordinateIndex3);
    if (!exportedTriangles.contains(exportedTriangle)) {
      exportedTriangles.add(exportedTriangle);
      verticesIndices [index] = coordinateIndex1;
      verticesIndices [index + 1] = coordinateIndex2;
      verticesIndices [index + 2] = coordinateIndex3;
      if (normalsIndices != null) {
        normalsIndices [index] = geometryArray.getNormalIndex(vertexIndex1);
        normalsIndices [index + 1] = geometryArray.getNormalIndex(vertexIndex2);
        normalsIndices [index + 2] = geometryArray.getNormalIndex(vertexIndex3);
      }
      if (textureCoordinatesIndices != null) {
        textureCoordinatesIndices [index] = geometryArray.getTextureCoordinateIndex(0, vertexIndex1);
        textureCoordinatesIndices [index + 1] = geometryArray.getTextureCoordinateIndex(0, vertexIndex2);
        textureCoordinatesIndices [index + 2] = geometryArray.getTextureCoordinateIndex(0, vertexIndex3);
      }
      return index + 3;
    }
    return index;
  }

  /**
   * Stores in <code>verticesIndices</code> the indices vertexIndex1 and vertexIndex2.
   */
  void exportLine(GeometryArray geometryArray,
                  int vertexIndex1, int vertexIndex2,
                  int [] verticesIndices, int index) {
    verticesIndices [index++] = vertexIndex1;
    verticesIndices [index] = vertexIndex2;
  }

  /**
   * Stores in <code>verticesIndices</code> the indices vertexIndex1, vertexIndex2, vertexIndex3.
   */
  int exportTriangle(GeometryArray geometryArray,
                     int vertexIndex1, int vertexIndex2, int vertexIndex3,
                     int [] verticesIndices, int index,
                     float [] vertices,
                     Set<Triangle> exportedTriangles,
                     int cullFace) {
    if (cullFace == PolygonAttributes.CULL_FRONT) {
      // Reverse vertex order
      int tmp = vertexIndex1;
      vertexIndex1 = vertexIndex3;
      vertexIndex3 = tmp;
    }

    Triangle exportedTriangle = new Triangle(vertices, vertexIndex1, vertexIndex2, vertexIndex3);
    if (!exportedTriangles.contains(exportedTriangle)) {
      exportedTriangles.add(exportedTriangle);
      verticesIndices [index++] = vertexIndex1;
      verticesIndices [index++] = vertexIndex2;
      verticesIndices [index++] = vertexIndex3;
    }
    return index;
  }

  /**
   * A triangle used to remove faces cited more that once (opposite faces included).
   */
  static class Triangle {
    private float [] point1;
    private float [] point2;
    private float [] point3;
    private int      hashCode;
    private boolean  hashCodeSet;

    public Triangle(float [] vertices, int index1, int index2, int index3) {
      this.point1 = new float [] {vertices [index1 * 3], vertices [index1 * 3 + 1], vertices [index1 * 3 + 2]};
      this.point2 = new float [] {vertices [index2 * 3], vertices [index2 * 3 + 1], vertices [index2 * 3 + 2]};
      this.point3 = new float [] {vertices [index3 * 3], vertices [index3 * 3 + 1], vertices [index3 * 3 + 2]};
    }

    @Override
    public int hashCode() {
      if (!this.hashCodeSet) {
        this.hashCode = 31 * Arrays.hashCode(this.point1)
            + 31 * Arrays.hashCode(this.point2)
            + 31 * Arrays.hashCode(this.point3);
        this.hashCodeSet = true;
      }
      return this.hashCode;
    }

    @Override
    public boolean equals(Object obj) {
      if (this == obj) {
        return true;
      } else if (obj instanceof Triangle) {
        Triangle triangle = (Triangle)obj;
        // Compare first with point with opposite face
        return Arrays.equals(this.point1, triangle.point3)
               && Arrays.equals(this.point2, triangle.point2)
               && Arrays.equals(this.point3, triangle.point1)
            || Arrays.equals(this.point1, triangle.point2)
               && Arrays.equals(this.point2, triangle.point1)
               && Arrays.equals(this.point3, triangle.point3)
            || Arrays.equals(this.point1, triangle.point1)
               && Arrays.equals(this.point2, triangle.point3)
               && Arrays.equals(this.point3, triangle.point2)
            || Arrays.equals(this.point1, triangle.point1)
               && Arrays.equals(this.point2, triangle.point2)
               && Arrays.equals(this.point3, triangle.point3);
      }
      return false;
    }
  }

  // Fixed Reinhard mapping in linear light. Keep exposure stable across video frames,
  // including when a bright window enters the frame. Preserve values above diffuse white.
  static int displayPixel(float red, float green, float blue, float alpha) {
    return Math.round(Math.clamp(alpha, 0f, 1f) * 255) << 24
        | displayChannel(red) << 16 | displayChannel(green) << 8 | displayChannel(blue);
  }

  private static int displayChannel(float radiance) {
    if (!(radiance > 0)) return 0;
    if (Float.isInfinite(radiance)) return 255;
    float value = radiance / (1 + radiance);
    return (int)Math.round(255 * (value <= .0031308 ? 12.92 * value
        : 1.055 * Math.pow(value, 1 / 2.4) - .055));
  }

  /**
   * A key used to manage textures at different levels of transparency.
   */
  static class TransparentTextureKey {
    private Texture texture;
    private float   transparency;

    public TransparentTextureKey(Texture texture, float transparency) {
      this.texture = texture;
      this.transparency = transparency;
    }

    @Override
    public boolean equals(Object obj) {
      return ((TransparentTextureKey)obj).texture.equals(this.texture)
          && ((TransparentTextureKey)obj).transparency == this.transparency;
    }

    @Override
    public int hashCode() {
      return this.texture.hashCode() + Float.floatToIntBits(this.transparency);
    }
  }

  /**
   * Default factory for photo creation with no ceiling for rooms when top camera is used.
   */
  static class PhotoObject3DFactory extends Object3DBranchFactory {
    @Override
    public boolean isDrawingModeEnabled() {
      return false;
    }

    public Object createObject3D(Home home, Selectable item, boolean waitForLoading) {
      if (item instanceof Room) {
        // Never display ceiling with top camera
        return new Room3D((Room)item, home, !(home.getCamera() instanceof ObserverCamera), waitForLoading);
      } else if (item instanceof DimensionLine) {
        return null;
      } else {
        return super.createObject3D(home, item, waitForLoading);
      }
    }
  }
}
