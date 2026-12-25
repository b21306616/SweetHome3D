package com.eteks.sweethome3d.viewcontroller;

import com.eteks.sweethome3d.model.Camera;
import com.eteks.sweethome3d.model.Home;

/**
 * Aerial geometry in plan coordinates (Z up). The camera stores its physical
 * perspective position even in a flat view. Only the interactive renderer
 * moves the eye back for an elevation. This keeps the orbit point and scale
 * independent of the depth of the building.
 */
public final class AerialView {
  public enum Preset { FRONT, RIGHT, BACK, LEFT, TOP }

  public static final String DISTANCE = "arwana.orbitDistance";
  public static final String PARALLEL = "arwana.orthographic";
  public static final String FRONT = "arwana.frontYaw";
  // A 4 cm gap keeps a solid surface beyond the renderer's 2.5 cm near plane.
  private static final double CLEARANCE = 4;
  private static final double MIN_SCALE_DISTANCE = .1;
  private static final double MAX_DISTANCE = 1E7;

  public record Vector(double x, double y, double z) {
    public Vector plus(Vector v) {
      return new Vector(x + v.x, y + v.y, z + v.z);
    }

    public Vector times(double factor) {
      return new Vector(x * factor, y * factor, z * factor);
    }

    public double dot(Vector v) {
      return x * v.x + y * v.y + z * v.z;
    }
  }

  public final Vector eye;
  public final Vector forward;
  public final Vector right;
  public final Vector down;
  public final double tangent;
  private final Camera camera;

  public AerialView(Camera camera) {
    this.camera = camera;
    this.eye = new Vector(camera.getX(), camera.getY(), camera.getZ());
    double sy = Math.sin(camera.getYaw()), cy = Math.cos(camera.getYaw());
    double sp = Math.sin(camera.getPitch()), cp = Math.cos(camera.getPitch());
    this.forward = new Vector(-sy * cp, cy * cp, -sp);
    this.right = new Vector(-cy, -sy, 0);
    this.down = new Vector(sy * sp, -cy * sp, -cp);
    double fov = camera.getFieldOfView();
    this.tangent = Math.tan((fov > 0 && fov < Math.PI ? fov : Math.toRadians(63)) / 2);
  }

  private static double number(String value, double fallback) {
    if (value != null) {
      try {
        double result = Double.parseDouble(value);
        if (Double.isFinite(result)) return result;
      } catch (NumberFormatException ex) {
        // Files saved by other versions may contain an unknown value.
      }
    }
    return fallback;
  }

  /** Zero denotes the legacy automatic framing behavior. */
  public static double distance(Camera camera) {
    double distance = number(camera.getProperty(DISTANCE), 0);
    return distance >= MIN_SCALE_DISTANCE && distance <= MAX_DISTANCE ? distance : 0;
  }

  public static boolean isParallel(Camera camera) {
    return "true".equals(camera.getProperty(PARALLEL)) && distance(camera) > 0;
  }

  public static float yaw(Home home, Preset preset) {
    double front = number(home.getProperty(FRONT), Math.PI);
    if (Math.abs(front) > 2 * Math.PI) front = Math.PI;
    return (float)switch (preset) {
      case FRONT -> front;
      case RIGHT -> front - Math.PI / 2;
      case BACK -> front - Math.PI;
      case LEFT -> front - 3 * Math.PI / 2;
      case TOP -> Math.PI;
    };
  }

  public Vector focus(double distance) {
    return eye.plus(forward.times(distance));
  }

  public Vector offset(double dx, double dy, int width) {
    return right.times(dx).plus(down.times(dy)).times(2 * tangent / Math.max(1, width));
  }

  public Vector ray(double x, double y, int width, int height) {
    return forward.plus(offset(x - width / 2., y - height / 2., width));
  }

  void place(Vector target, double distance) {
    Vector origin = target.plus(forward.times(-distance));
    camera.setX((float)origin.x);
    camera.setY((float)origin.y);
    camera.setZ((float)origin.z);
    camera.setProperty(DISTANCE, Double.toString(distance));
  }

  void rotate(double distance, float yaw, float pitch, boolean parallel) {
    Vector target = focus(distance);
    camera.setYaw(yaw);
    camera.setPitch(pitch);
    new AerialView(camera).place(target, distance);
    camera.setProperty(PARALLEL, parallel ? "true" : null);
  }

  void zoom(double distance, double steps, double dx, double dy, int width, double surfaceDepth) {
    // In perspective the picked depth defines the plane of magnification.
    // The ray is parameterized by axial distance, not Euclidean length.
    if (!isParallel(camera) && surfaceDepth > 0 && surfaceDepth <= MAX_DISTANCE) {
      distance = surfaceDepth;
    }
    double limit = isParallel(camera) ? MIN_SCALE_DISTANCE : CLEARANCE;
    double next = distance * Math.pow(2, steps / 5);
    next = Math.clamp(next, Math.min(distance, limit), MAX_DISTANCE);
    if (next != distance) {
      place(focus(distance).plus(offset(dx, dy, width).times(distance - next)), next);
    }
  }

  /** Keep keyboard and Alt-drag increments in centimeters and respect the same solid surface. */
  void move(double distance, double delta, double depth) {
    double minimum = isParallel(camera) ? MIN_SCALE_DISTANCE : CLEARANCE;
    if (!isParallel(camera) && depth > 0 && delta > 0) {
      delta = Math.min(delta, Math.max(0, depth - CLEARANCE));
    }
    double next = Math.clamp(distance - delta, Math.min(minimum, distance), MAX_DISTANCE);
    if (next != distance) place(focus(distance), next);
  }

  void fit(float[] lower, float[] upper, int width, int height, int panelWidth, int panelHeight) {
    // Reserve the smaller fraction of the viewport to the left or above.
    double left = Math.min(.8, (double)panelWidth / width);
    double top = Math.min(.8, (double)panelHeight / height);
    if (left <= top) top = 0; else left = 0;
    double vertical = tangent * height / width;
    Vector center = new Vector((lower[0] + upper[0]) / 2., (lower[1] + upper[1]) / 2.,
        (lower[2] + upper[2]) / 2.);
    double distance = CLEARANCE;
    boolean parallel = isParallel(camera);
    for (int i = 0; i < 8; i++) {
      Vector corner = new Vector((i & 1) == 0 ? lower[0] : upper[0],
          (i & 2) == 0 ? lower[1] : upper[1], (i & 4) == 0 ? lower[2] : upper[2]);
      Vector v = corner.plus(center.times(-1));
      double depth = parallel ? 0 : v.dot(forward);
      // Solve the four frustum inequalities at the corner's actual depth.
      double x = Math.abs(v.dot(right) / tangent - left * depth);
      double y = Math.abs(v.dot(down) / vertical - top * depth);
      distance = Math.max(distance, Math.max(x / (.90 * (1 - left)),
          y / (.90 * (1 - top))) - depth);
      distance = Math.max(distance, CLEARANCE - depth);
    }
    distance = Math.min(MAX_DISTANCE, distance);
    place(center.plus(right.times(-left * distance * tangent))
        .plus(down.times(-top * distance * vertical)), distance);
  }
}
