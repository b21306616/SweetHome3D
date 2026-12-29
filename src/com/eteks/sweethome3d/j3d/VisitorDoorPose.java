package com.eteks.sweethome3d.j3d;

import java.util.ArrayList;
import java.util.List;

import javax.media.j3d.CapabilityNotSetException;
import javax.media.j3d.Group;
import javax.media.j3d.Node;
import javax.media.j3d.Transform3D;
import javax.media.j3d.TransformGroup;
import javax.vecmath.Point3f;
import javax.vecmath.Vector3f;

/** Temporary transforms of the live, per-view model. Neither the project nor the model cache is edited. */
final class VisitorDoorPose {
  private final List<Panel> panels = new ArrayList<>();

  VisitorDoorPose(Node filled, Node outline, boolean alreadyAjar) {
    try {
      collect(filled, alreadyAjar);
      if (outline != null) collect(outline, alreadyAjar);
    } catch (IllegalArgumentException | CapabilityNotSetException ex) {
      // Imported models can have named hinges without readable geometry or bounds.
      panels.clear();
    }
  }

  private void collect(Node node, boolean alreadyAjar) {
    if (!(node instanceof Group group)) return;
    Node reference = null;
    for (int i = 0; i < group.numChildren(); i++) {
      Node child = group.getChild(i);
      // ModelManager places each pivot or common rail just before the movable groups.
      if (child instanceof TransformGroup part && child.getUserData() instanceof String name
          && name.endsWith(ModelManager.DEFORMABLE_TRANSFORM_GROUP_SUFFIX) && reference != null
          && (name.startsWith(ModelManager.HINGE_PREFIX) || name.startsWith(ModelManager.RAIL_PREFIX))) {
        Panel panel = panel(part, reference, name.startsWith(ModelManager.RAIL_PREFIX), alreadyAjar);
        if (panel != null) panels.add(panel);
      } else {
        if (!(child instanceof TransformGroup)) reference = child;
        collect(child, alreadyAjar);
      }
    }
  }

  private static Panel panel(TransformGroup group, Node reference, boolean sliding, boolean alreadyAjar) {
    ModelManager models = ModelManager.getInstance();
    Transform3D initial = new Transform3D();
    group.getTransform(initial);
    Point3f pivot = models.getCenter(reference);
    Point3f center = models.getCenter(group);
    Vector3f axis = models.getSize(reference);
    Vector3f size = models.getSize(group);
    if (sliding) {
      if (axis.y > Math.max(axis.x, axis.z)) return null;
      Vector3f travel = new Vector3f();
      Vector3f offset = new Vector3f();
      initial.get(offset);
      if (axis.x >= axis.z) {
        travel.x = Math.copySign(Math.max(0, size.x - Math.abs(offset.x)), center.x - pivot.x);
      } else {
        travel.z = Math.copySign(Math.max(0, size.z - Math.abs(offset.z)), center.z - pivot.z);
      }
      return new Panel(group, initial, travel, 0);
    }
    if (axis.y <= Math.max(axis.x, axis.z)) return null;
    // The standard open-door mesh already has a 45 degree swing baked into its geometry.
    Vector3f facing = new Vector3f(1, 0, 0);
    initial.transform(facing);
    double angle = Math.atan2(-facing.z, facing.x);
    if (alreadyAjar) angle -= Math.PI / 4;
    double direction = Math.abs(angle) > .01 ? angle : (center.x - pivot.x) * (center.z - pivot.z);
    double remaining = Math.copySign(Math.max(0, Math.PI / 2 - Math.abs(angle)), direction);
    return new Panel(group, initial, remaining == 0 ? new Vector3f() : new Vector3f(pivot), remaining);
  }

  boolean supported() {
    return !panels.isEmpty();
  }

  void apply(double fraction) {
    for (Panel panel : panels) panel.apply(fraction);
  }

  private record Panel(TransformGroup group, Transform3D initial, Vector3f vector, double swing) {
    void apply(double fraction) {
      if (fraction == 0) {
        group.setTransform(initial);
        return;
      }
      Transform3D motion = new Transform3D();
      Vector3f translation = new Vector3f(vector);
      if (swing != 0) {
        motion.rotY(swing * fraction);
        motion.transform(translation);
        translation.sub(vector, translation);  // T(pivot) R T(-pivot)
      } else {
        translation.scale((float)fraction);
      }
      motion.setTranslation(translation);
      motion.mul(initial);
      group.setTransform(motion);
    }
  }
}
