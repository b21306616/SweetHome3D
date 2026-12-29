package com.eteks.sweethome3d.viewcontroller;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Set;

import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomeDoorOrWindow;
import com.eteks.sweethome3d.model.HomeFurnitureGroup;
import com.eteks.sweethome3d.model.HomePieceOfFurniture;
import com.eteks.sweethome3d.model.PieceOfFurniture;
import com.eteks.sweethome3d.model.Sash;
import com.eteks.sweethome3d.model.Wall;

/** Passage classification and the clear part of an opening, in the door's local coordinates. */
final class VisitorDoor {
  static final String PASSABLE = "arwana.virtualVisit.passableDoor";
  // The catalog's doorOrWindow flag also includes glazing, vents and service hatches.
  private static final Set<String> DOORS = Set.of(
      "eTeks#door", "eTeks#doorFrame", "eTeks#roundDoorFrame", "eTeks#roundedDoor",
      "eTeks#openDoor", "eTeks#frontDoor", "eTeks#garageDoor",
      "SpaceMushrooms#zkwkNRtjmUlLKmHzxMPk", "SpaceMushrooms#xDv5zM3EMrNPGakNDHBz",
      "SpaceMushrooms#vJ1rEhuMaRXNSDqFn3S9", "SpaceMushrooms#u29nGjl0QzUxoNyzJxT3",
      "Artist373#frontDoorDark", "Geantick#garageDoor", "Artist373#patioGlassDoorUnit",
      "Siath#sixDoorFrenchStyle", "Artist373#frenchDoors", "Siath#emergencyGlassDoubleDoor",
      "Pencilart#accordionFoldDoors", "Pencilart#garageDoor2", "PeterSmolik#doorGlassPanels",
      "PeterSmolik#door1", "Pencilart#glassDoorsOpened", "Pencilart#patioDoorOpened",
      "Pencilart#patioDoor", "Pencilart#patioSideDoor", "PencilArt#fancyFrontDoor",
      "Mchnz#craftsmanDoorClosed", "OlaKristianHoff#sliderPocketDoor",
      "OlaKristianHoff#door_window_thick_double_2x4", "OlaKristianHoff#door_window_thick_double",
      "OlaKristianHoff#door_window_thick", "DorinVatavu#door_glass",
      "OlaKristianHoff#double_door", "OlaKristianHoff#glass_door_framless",
      "RonnieTantriady#japanesedoor", "OlaKristianHoff#revdoor", "SeberRider#frontDoor2",
      "Kator Legaz#exterior-door-01", "Kator Legaz#exterior-door-02", "Kator Legaz#exterior-door-03",
      "Kator Legaz#exterior-door-05", "Kator Legaz#exterior-door-07",
      "Scopia#puerta", "Scopia#elevator-door", "Scopia#garage-door", "Scopia#door",
      "Scopia#double_door_2", "Scopia#double_door_with_little_part", "Scopia#double_door",
      "Scopia#glass_door", "Scopia#garage-door2", "Scopia#glassDoor2", "Scopia#double_plain_door_with_little_part");

  // These models are also used as glazed leaves in a separate door frame. A free-standing
  // French window (even one at floor level) is still a window unless the user designates it.
  private static final Set<String> GLAZED_LEAVES = Set.of(
      "eTeks#frenchWindow85x200", "eTeks#doubleFrenchWindow126x200", "eTeks#sliderWindow126x200",
      "SeberRider#doubleFrenchWindow2", "SeberRider#frenchWindow2", "Scopia#window_2x1_with_sliders",
      "Scopia#window_2x3", "Scopia#window_2x6", "Scopia#window_3x1", "Scopia#window_4x1",
      "Scopia#window_4x3", "Scopia#window_4x5");

  /** Shared by the editor and navigation. Never classify an opening by its localized display name. */
  static boolean passable(Home home, HomeDoorOrWindow opening) {
    String override = opening.getProperty(PASSABLE);
    if (override != null) return Boolean.parseBoolean(override);
    String id = opening.getCatalogId();
    return id != null && (DOORS.contains(id)
        || GLAZED_LEAVES.contains(id) && hasMatchingFrame(opening, home.getFurniture()));
  }

  private static boolean hasMatchingFrame(HomeDoorOrWindow leaf, List<HomePieceOfFurniture> pieces) {
    for (HomePieceOfFurniture piece : pieces) {
      if (!piece.isVisible() || piece.getLevel() != null && !piece.getLevel().isViewableAndVisible()) continue;
      if (piece instanceof HomeFurnitureGroup group) {
        if (hasMatchingFrame(leaf, group.getFurniture())) return true;
      } else if (piece instanceof HomeDoorOrWindow frame
          && ("eTeks#doorFrame".equals(frame.getCatalogId()) || "eTeks#roundDoorFrame".equals(frame.getCatalogId()))
          && !"false".equalsIgnoreCase(frame.getProperty(PASSABLE)) && aligned(leaf, frame)) {
        return true;
      }
    }
    return false;
  }

  private static double wallOffset(HomeDoorOrWindow door) {
    return door.getDepth() * (door.getWallDistance() + door.getWallThickness() / 2 - .5);
  }

  private static double sideOffset(HomeDoorOrWindow door) {
    return (door.getWallLeft() + door.getWallWidth() / 2 - .5)
        * (door.isModelMirrored() ? -door.getWidth() : door.getWidth());
  }

  private static boolean aligned(HomeDoorOrWindow leaf, HomeDoorOrWindow frame) {
    // Compare the openings in the wall, since a wide open leaf may shift the model's center.
    double angle = frame.getAngle(), delta = leaf.getAngle() - angle;
    double width = frame.getWidth() * frame.getWallWidth();
    double height = frame.getHeight() * frame.getWallHeight();
    if (Math.abs(Math.sin(delta)) > .05
        || Math.abs(leaf.getGroundElevation() - frame.getGroundElevation()) > VisitorNavigation.STEP
        || Math.abs(leaf.getHeight() * leaf.getWallHeight() - height) > height * .1
        || Math.abs(leaf.getWidth() * leaf.getWallWidth() - width) > width * .2) return false;
    double dx = leaf.getX() - frame.getX(), dy = leaf.getY() - frame.getY();
    double side = dx * Math.cos(angle) + dy * Math.sin(angle)
        + sideOffset(leaf) * Math.cos(delta) - wallOffset(leaf) * Math.sin(delta) - sideOffset(frame);
    double normal = dy * Math.cos(angle) - dx * Math.sin(angle)
        + sideOffset(leaf) * Math.sin(delta) + wallOffset(leaf) * Math.cos(delta) - wallOffset(frame);
    return Math.abs(side) <= width * .1
        && Math.abs(normal) < (leaf.getDepth() * leaf.getWallThickness() + frame.getDepth() * frame.getWallThickness()) / 2;
  }

  final HomeDoorOrWindow door;
  private final double cos, sin, width, depth, centerY, left, right;
  private final AffineTransform transform;
  private final Shape bounds;

  VisitorDoor(HomeDoorOrWindow door, double floor, double head, View3D view) {
    this.door = door;
    this.cos = Math.cos(door.getAngle());
    this.sin = Math.sin(door.getAngle());
    this.width = door.getWidth();
    this.depth = door.getDepth();
    this.centerY = wallOffset(door);
    transform = AffineTransform.getTranslateInstance(door.getX(), door.getY());
    transform.rotate(door.getAngle());
    if (door.isModelMirrored()) transform.scale(-1, 1);
    bounds = rectangle(-width / 2, width / 2, 0, depth);
    double min = width * door.getWallLeft(), max = min + width * door.getWallWidth();
    double height = door.getHeight();
    double top = door.getGroundElevation() + height * (1 - door.getWallTop());
    double bottom = top - height * door.getWallHeight();
    String id = door.getCatalogId();
    // The stock frames have 5.5 cm jambs. Scale them with the resized model.
    if ("eTeks#door".equals(id) || "eTeks#openDoor".equals(id) || "eTeks#doorFrame".equals(id)
        || "eTeks#roundedDoor".equals(id) || "eTeks#frontDoor".equals(id)) {
      double jamb = (max - min) * 5.5 / ("eTeks#frontDoor".equals(id) ? 101.5 : 91.5);
      min += jamb;
      max -= jamb;
      top -= (top - bottom) * 5.5 / 208.5;
    } else if (door.getSashes().length > 0) {
      double a = 1, b = 0;
      for (Sash sash : door.getSashes()) {
        double hinge = sash.getXAxis();
        double end = hinge + sash.getWidth() * closedProjection(sash);
        a = Math.min(a, Math.min(hinge, end));
        b = Math.max(b, Math.max(hinge, end));
      }
      min = Math.max(min, a * width);
      max = Math.min(max, b * width);
    }
    String cut = door.getCutOutShape();
    if (cut != null && !PieceOfFurniture.DEFAULT_CUT_OUT_SHAPE.equals(cut) && view != null
        && max > min && head > bottom && head <= top) {
      Shape shape = view.getVisitorCutOut(cut);
      if (shape != null) {
        // Find the widest continuous strip that clears the arch from sill to head.
        double middle = (min + max) / 2;
        double x0 = width * door.getWallLeft(), span = width * door.getWallWidth();
        double y0 = Math.max(0, (top - head) / (top - bottom));
        min = clearEdge(shape, x0, span, y0, middle, min);
        max = clearEdge(shape, x0, span, y0, middle, max);
      }
    }
    left = min - width / 2;
    right = bottom <= floor + VisitorNavigation.STEP && head <= top ? max - width / 2 : left;
  }

  private static double closedProjection(Sash sash) {
    // In a double-action door both endpoints can be wide open (+90 to -90 degrees).
    // The closed position is the horizontal direction inside the swing interval.
    double low = Math.min(sash.getStartAngle(), sash.getEndAngle());
    double high = Math.max(sash.getStartAngle(), sash.getEndAngle());
    double closed = Math.ceil((low - 1E-6) / Math.PI) * Math.PI;
    if (closed <= high + 1E-6) return Math.cos(closed);
    double start = Math.cos(low), end = Math.cos(high);
    return Math.abs(start) >= Math.abs(end) ? start : end;
  }

  private static double clearEdge(Shape shape, double x0, double span, double y, double clear, double edge) {
    double middle = clear;
    for (int i = 0; i < 16; i++) {
      double x = (edge + clear) / 2;
      if (shape.contains((Math.min(x, middle) - x0) / span, y, Math.abs(middle - x) / span, 1 - y - 1E-6)) {
        clear = x;
      } else {
        edge = x;
      }
    }
    return clear;
  }

  boolean fits() {
    return right - left >= VisitorPath.RADIUS * 2;
  }

  private Shape rectangle(double from, double to, double cy, double thickness) {
    return transform.createTransformedShape(new Rectangle2D.Double(from, cy - thickness / 2, to - from, thickness));
  }

  void addFrame(VisitorPath path) {
    double thickness = Math.min(depth, depth * door.getWallThickness() + 7);
    if (left > -width / 2) path.add(rectangle(-width / 2, left, centerY, thickness));
    if (right < width / 2) path.add(rectangle(right, width / 2, centerY, thickness));
  }

  void cut(Wall wall, Area solid, double trim) {
    if (!bounds.getBounds2D().intersects(solid.getBounds2D()) || !door.isParallelToWall(wall)) return;
    Area overlap = new Area(bounds);
    overlap.intersect(solid);
    if (overlap.isEmpty()) return;
    double extra = trim + (door.isWallCutOutOnBothSides() ? 2 * wall.getThickness() : 0);
    solid.subtract(new Area(rectangle(left, right, 0, depth + 2 * extra + .02)));
  }

  /** Distance from a visitor approaching the clear opening, or infinity when off course. */
  double approach(double x, double y, double dx, double dy, boolean open, VisitorPath path) {
    double rx = x - door.getX(), ry = y - door.getY();
    double u = (rx * cos + ry * sin) * (door.isModelMirrored() ? -1 : 1);
    double v = -rx * sin + ry * cos - centerY;
    double vn = -dx * sin + dy * cos;
    double distance = Math.max(0, Math.abs(v) - door.getWallThickness() * depth / 2);
    if (distance <= 35 && u >= left && u <= right) return distance;
    // Hold the panel while the visitor is in its swing, also when walking backwards.
    boolean hold = open && distance <= Math.min(100, width) && u >= left && u <= right;
    if (!hold && (distance > 130 || v * vn >= 0 || Math.abs(vn) < 1E-6)) return Double.POSITIVE_INFINITY;
    double mirror = door.isModelMirrored() ? -1 : 1;
    double cross = hold ? u : u - v / vn * (dx * cos + dy * sin) * mirror;
    if (cross < left || cross > right || u < left - 40 || u > right + 40) return Double.POSITIVE_INFINITY;
    // Don't open a door behind another wall or a cabinet.
    double du = (Math.clamp(cross, left + VisitorPath.RADIUS, right - VisitorPath.RADIUS) - u) * mirror;
    return path.clearSegment(x, y, du * cos + v * sin, du * sin - v * cos)
        ? distance : Double.POSITIVE_INFINITY;
  }
}
