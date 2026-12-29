package com.eteks.sweethome3d.viewcontroller;

import java.awt.BasicStroke;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.PathIterator;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;

/** Continuous contact between a walking visitor's circular footprint and solid outlines, in cm. */
final class VisitorPath {
  static final double RADIUS = 24;
  private static final double EPS = 0.001;
  private final List<Shape> solids = new ArrayList<>();
  private final List<Edge> edges = new ArrayList<>();

  void add(Shape outline) {
    solids.add(outline);
    collectEdges(outline, edges);
  }

  private static void collectEdges(Shape outline, List<Edge> result) {
    double[] point = new double[6];
    double x = 0, y = 0, startX = 0, startY = 0;
    for (PathIterator it = outline.getPathIterator(null, .05); !it.isDone(); it.next()) {
      int type = it.currentSegment(point);
      if (type == PathIterator.SEG_MOVETO) {
        startX = x = point[0];
        startY = y = point[1];
      } else {
        double nextX = type == PathIterator.SEG_CLOSE ? startX : point[0];
        double nextY = type == PathIterator.SEG_CLOSE ? startY : point[1];
        double length = Math.hypot(nextX - x, nextY - y);
        if (length > 1E-7) {
          result.add(new Edge(x, y, (nextX - x) / length, (nextY - y) / length, length));
        }
        x = nextX;
        y = nextY;
      }
    }
  }

  private record Edge(double x, double y, double ux, double uy, double length) {
    double projection(double px, double py) {
      return Math.clamp((px - x) * ux + (py - y) * uy, 0, length);
    }

    boolean overlaps(double px, double py) {
      double along = projection(px, py);
      double dx = px - x - along * ux, dy = py - y - along * uy;
      return dx * dx + dy * dy < (RADIUS - EPS) * (RADIUS - EPS);
    }

    void sweep(double px, double py, double dx, double dy, Hit hit) {
      double rx = px - x, ry = py - y;
      // The side of a segment expanded by the visitor radius.
      double normal = ry * ux - rx * uy;
      double speed = dy * ux - dx * uy;
      if (normal * speed < 0) {
        double t = (Math.copySign(RADIUS, normal) - normal) / speed;
        if (t < hit.time && t * Math.abs(speed) >= -EPS) {
          double along = (rx + t * dx) * ux + (ry + t * dy) * uy;
          if (along >= 0 && along <= length) {
            double sign = Math.signum(normal);
            hit.set(t, -uy * sign, ux * sign);
          }
        }
      }
      // Each vertex supplies the round end of the preceding edge as well.
      double approach = -(rx * dx + ry * dy);
      if (approach <= 0) return;
      double speed2 = dx * dx + dy * dy;
      double distance2 = rx * rx + ry * ry;
      double discriminant = approach * approach - speed2 * (distance2 - RADIUS * RADIUS);
      if (discriminant <= 0) return;
      double t = (approach - Math.sqrt(discriminant)) / speed2;
      if (t < hit.time && (t >= 0 || distance2 >= (RADIUS - EPS) * (RADIUS - EPS))) {
        hit.set(t, (rx + t * dx) / RADIUS, (ry + t * dy) / RADIUS);
      }
    }
  }

  private static final class Hit {
    double time = 1, nx, ny;
    void set(double t, double nx, double ny) {
      this.time = Math.max(0, t);
      this.nx = nx;
      this.ny = ny;
    }
  }

  boolean blocked(double x, double y) {
    for (Shape solid : solids) if (solid.contains(x, y)) return true;
    for (Edge edge : edges) if (edge.overlaps(x, y)) return true;
    return false;
  }

  boolean clearSegment(double x, double y, double dx, double dy) {
    Hit hit = new Hit();
    for (Edge edge : edges) {
      edge.sweep(x, y, dx, dy, hit);
      if (hit.time < 1) return false;
    }
    return true;
  }

  Point2D.Double walk(double x, double y, double dx, double dy) {
    // Stop at the earliest contact, then retry only the remaining tangential displacement.
    for (int i = 0; i < 5 && dx * dx + dy * dy > 1E-12; i++) {
      Hit hit = new Hit();
      for (Edge edge : edges) edge.sweep(x, y, dx, dy, hit);
      double t = hit.time;
      if (t < 1) t = Math.max(0, t - EPS / Math.hypot(dx, dy));
      x += t * dx;
      y += t * dy;
      if (hit.time == 1) break;
      double into = dx * hit.nx + dy * hit.ny;
      dx = (dx - into * hit.nx) * (1 - hit.time);
      dy = (dy - into * hit.ny) * (1 - hit.time);
    }
    return new Point2D.Double(x, y);
  }

  /** Only used after an unrestricted placement or a scene change leaves the visitor embedded. */
  Point2D.Double recover(double x, double y, Point2D.Double previous) {
    Area occupied = new Area();
    VisitorPath barriers = new VisitorPath();
    BasicStroke clearance = new BasicStroke((float)(2 * RADIUS + .2), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    for (Shape solid : solids) {
      Area expanded = new Area(solid);
      expanded.add(new Area(clearance.createStrokedShape(solid)));
      occupied.add(expanded);
      if (!expanded.contains(x, y)) barriers.add(solid);
    }
    List<Edge> boundary = new ArrayList<>();
    collectEdges(occupied, boundary);
    Point2D.Double best = new Point2D.Double(x, y);
    double score = Double.POSITIVE_INFINITY;
    for (Edge edge : boundary) {
      double d = edge.projection(x, y);
      double cx = edge.x + d * edge.ux, cy = edge.y + d * edge.uy;
      double distance = Point2D.distance(x, y, cx, cy);
      if (distance > VisitorNavigation.RECOVERY_RANGE || blocked(cx, cy)) continue;
      if (previous != null && (cx - x) * (previous.x - x) + (cy - y) * (previous.y - y) < 0) {
        distance += VisitorNavigation.RECOVERY_RANGE;
      }
      if (distance < score && barriers.clearSegment(x, y, cx - x, cy - y)) {
        best.setLocation(cx, cy);
        score = distance;
      }
    }
    return best;
  }
}
