package com.eteks.sweethome3d.viewcontroller;

import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.eteks.sweethome3d.model.Baseboard;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomeDoorOrWindow;
import com.eteks.sweethome3d.model.HomeFurnitureGroup;
import com.eteks.sweethome3d.model.HomePieceOfFurniture;
import com.eteks.sweethome3d.model.Level;
import com.eteks.sweethome3d.model.ObserverCamera;
import com.eteks.sweethome3d.model.Wall;

/** Shared by plan keyboard movement and first-person navigation. Never constrains model setters. */
final class VisitorNavigation {
  static final double STEP = 2.5;
  static final double RECOVERY_RANGE = 180;
  private final Home home;
  private final ObserverCamera camera;
  private View3D view;
  private Point2D.Double lastClear;
  private Level eyeHeightFloor;
  private float lastEyeHeight = Float.NaN;

  VisitorNavigation(Home home) {
    this.home = home;
    this.camera = home.getObserverCamera();
  }

  void setView(View3D view) {
    this.view = view;
  }

  private Level walkingLevel() {
    Level level = home.getSelectedLevel();
    if (!home.getEnvironment().isObserverCameraElevationAdjusted()) {
      // With absolute eye elevations, infer the starting floor once. Raising the eyes
      // across a level boundary must not lift the visitor's feet above furniture.
      if (lastEyeHeight == camera.getZ() && eyeHeightFloor != null
          && eyeHeightFloor.isViewableAndVisible() && home.getLevels().contains(eyeHeightFloor)) {
        return eyeHeightFloor;
      }
      level = null;
      for (Level candidate : home.getLevels()) {
        if (candidate.isViewableAndVisible() && candidate.getElevation() < camera.getZ()
            && (level == null || candidate.getElevation() > level.getElevation())) {
          level = candidate;
        }
      }
    }
    return level;
  }

  void beforeDrag(boolean first) {
    if (first) {
      lastClear = null;
      if (view != null) view.resetVisitorDoors();
    }
    if (!new Scene(0, camera.getZ()).blocked()) lastClear = new Point2D.Double(camera.getX(), camera.getY());
  }

  void move(double dx, double dy) {
    if (!Double.isFinite(dx) || !Double.isFinite(dy) || dx == 0 && dy == 0) return;
    double x = camera.getX(), y = camera.getY();
    // Include the path ahead to doors that may need to swing open.
    double reach = Math.hypot(dx, dy) + (view != null ? 150 : 0);
    Scene scene = new Scene(reach, camera.getZ());
    Point2D.Double destination;
    if (scene.blocked()) {
      // A larger neighborhood is needed to find a way out of overlapping objects.
      scene = new Scene(RECOVERY_RANGE, camera.getZ());
      destination = scene.path.recover(x, y, lastClear);
    } else {
      destination = scene.path.walk(x, y, dx, dy);
    }
    lastClear = null;
    camera.setX((float)destination.x);
    camera.setY((float)destination.y);
    if (view != null) {
      Map<HomeDoorOrWindow, Double> approaches = new IdentityHashMap<>();
      for (VisitorDoor passage : scene.doors) {
        double distance = passage.approach(destination.x, destination.y, destination.x - x, destination.y - y,
            view.isVisitorDoorOpen(passage.door), scene.path);
        if (Double.isFinite(distance)) approaches.put(passage.door, distance);
      }
      view.updateVisitorDoors(approaches);
    }
  }

  void elevate(float z) {
    float current = camera.getZ();
    Level floor = walkingLevel();
    if (floor != null) z = Math.max(z, floor.getElevation() + 10);
    if (z > current && new Scene(0, z).blocked()) {
      // Allow ducking under a lintel, but never stand up through it.
      float limit = z;
      for (int i = 0; i < 16 && limit - current > .01f; i++) {
        float middle = (limit + current) / 2;
        if (new Scene(0, middle).blocked()) limit = middle;
        else current = middle;
      }
      z = current;
    }
    eyeHeightFloor = floor;
    lastEyeHeight = z;
    camera.setZ(z);
  }

  private static Shape polygon(float[][] points) {
    Path2D.Float shape = new Path2D.Float();
    shape.moveTo(points[0][0], points[0][1]);
    for (int i = 1; i < points.length; i++) shape.lineTo(points[i][0], points[i][1]);
    shape.closePath();
    return shape;
  }

  /** Inspect only the relevant neighborhood. Read current positions, levels and visibility on each step. */
  private final class Scene {
    final VisitorPath path = new VisitorPath();
    final List<VisitorDoor> doors = new ArrayList<>();
    final Level level = walkingLevel();
    final double ground = level == null ? 0 : level.getElevation();
    final double head;
    final Rectangle2D region;

    Scene(double distance, float z) {
      head = ground + Math.max(1, (z - ground) * 15 / 14);
      double extent = distance + VisitorPath.RADIUS + 1;
      region = new Rectangle2D.Double(camera.getX() - extent, camera.getY() - extent, extent * 2, extent * 2);
      furniture(home.getFurniture());
      for (Wall wall : home.getWalls()) {
        Level level = wall.getLevel();
        if (level != null && !level.isViewableAndVisible()) continue;
        double base = level == null ? 0 : level.getElevation();
        double height = wall.getHeight() == null ? home.getWallHeight() : wall.getHeight();
        if (wall.getHeightAtEnd() != null) height = Math.max(height, wall.getHeightAtEnd());
        if (base >= head || base + height <= ground) continue;
        double trim = Math.max(trim(wall.getLeftSideBaseboard(), base), trim(wall.getRightSideBaseboard(), base));
        Shape outline = polygon(wall.getPoints(trim > 0));
        if (!outline.getBounds2D().intersects(region)) continue;
        if (doors.isEmpty()) {
          path.add(outline);
        } else {
          Area solid = new Area(outline);
          for (VisitorDoor door : doors) door.cut(wall, solid, trim);
          if (trim > 0) {
            // Cutting the trim must not deepen a shallow recess into a passage.
            Area core = new Area(polygon(wall.getPoints()));
            for (VisitorDoor door : doors) door.cut(wall, core, 0);
            solid.add(core);
          }
          if (!solid.isEmpty()) path.add(solid);
        }
      }
    }

    private double trim(Baseboard trim, double base) {
      return trim != null && base + trim.getHeight() > ground + STEP ? trim.getThickness() : 0;
    }

    boolean blocked() {
      return path.blocked(camera.getX(), camera.getY());
    }

    private void furniture(Collection<HomePieceOfFurniture> pieces) {
      for (HomePieceOfFurniture piece : pieces) {
        if (!piece.isVisible() || piece.getLevel() != null && !piece.getLevel().isViewableAndVisible()) continue;
        if (piece instanceof HomeFurnitureGroup group) {
          furniture(group.getFurniture());
          continue;
        }
        double base = piece.getGroundElevation(), top = base + piece.getHeightInPlan();
        String cut = piece.getStaircaseCutOutShape();
        boolean stairs = cut != null && !"false".equalsIgnoreCase(cut);
        // Room3D cuts the upper slab even when the stairs end at its underside.
        boolean stairwell = stairs && base < ground && level != null
            && base + piece.getHeight() >= ground - (level == home.getLevels().get(0) ? 0 : level.getFloorThickness());
        if (base >= head || top <= ground && !stairwell) continue;
        if (!piece.isDoorOrWindow() && !stairs && top <= ground + STEP) continue;
        double r = Math.hypot(piece.getWidthInPlan(), piece.getDepthInPlan()) / 2;
        if (!region.intersects(piece.getX() - r, piece.getY() - r, r * 2, r * 2)) continue;
        if (piece instanceof HomeDoorOrWindow door && VisitorDoor.passable(home, door)) {
          VisitorDoor opening = new VisitorDoor(door, ground, head, view);
          if (opening.fits()) {
            doors.add(opening);
            opening.addFrame(path);
            continue;
          }
        }
        Shape footprint = null;
        if (view != null && stairwell) {
          footprint = view.getVisitorStairwell(piece);
        } else if (view != null && !piece.isDoorOrWindow() && !stairs) {
          footprint = view.getVisitorFootprint(piece);
        }
        path.add(footprint != null ? footprint : polygon(piece.getPoints()));
      }
    }
  }
}
