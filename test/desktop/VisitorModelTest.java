package com.eteks.sweethome3d.swing;

import java.awt.Shape;
import java.util.Map;
import javax.media.j3d.Group;
import javax.media.j3d.Node;
import javax.media.j3d.Shape3D;
import javax.media.j3d.Transform3D;
import javax.media.j3d.TransformGroup;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.j3d.HomePieceOfFurniture3D;
import com.eteks.sweethome3d.j3d.ModelManager;
import com.eteks.sweethome3d.model.*;

/** Exercise real catalog meshes, including compiled Java 3D capability checks. */
public final class VisitorModelTest {
  private final Home home = new Home();
  private final DefaultUserPreferences prefs = new DefaultUserPreferences();

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }

  private HomePieceOfFurniture piece(String id) {
    var item = prefs.getFurnitureCatalog().getCategories().stream()
        .flatMap(c -> c.getFurniture().stream()).filter(p -> id.equals(p.getId())).findFirst().orElseThrow();
    HomePieceOfFurniture piece = item instanceof DoorOrWindow door
        ? new HomeDoorOrWindow(door) : new HomePieceOfFurniture(item);
    piece.setX(0);
    piece.setY(0);
    home.addPieceOfFurniture(piece);
    return piece;
  }

  private static TransformGroup panel(Node node, String prefix) {
    if (node instanceof TransformGroup tg && node.getUserData() instanceof String n
        && n.startsWith(prefix)) return tg;
    if (node instanceof Group group) {
      for (int i = 0; i < group.numChildren(); i++) {
        TransformGroup result = panel(group.getChild(i), prefix);
        if (result != null) return result;
      }
    }
    return null;
  }

  private static boolean visible(Node node) {
    if (node instanceof Shape3D shape) {
      var rendering = shape.getAppearance().getRenderingAttributes();
      return rendering == null || rendering.getVisible();
    }
    if (node instanceof Group g) {
      for (int i = 0; i < g.numChildren(); i++) if (visible(g.getChild(i))) return true;
    }
    return false;
  }

  private static Transform3D pose(TransformGroup tg) {
    Transform3D value = new Transform3D();
    tg.getTransform(value);
    return value;
  }

  private void doors() {
    for (String id : new String[] {"eTeks#door", "eTeks#frontDoor", "eTeks#openDoor", "eTeks#roundedDoor"}) {
      var door = (HomeDoorOrWindow)piece(id);
      door.setModelMirrored(true);
      var branch = new HomePieceOfFurniture3D(door, home, false, true);
      branch.compile();
      var panel = panel(branch, ModelManager.HINGE_PREFIX);
      require(panel != null, "No hinge for " + id);
      Transform3D saved = pose(panel);
      var animation = new VisitorDoorAnimator(() -> { });
      animation.approach(Map.of(door, 103.), d -> branch);
      var mid = pose(panel);
      require(!mid.equals(saved), "No animation on " + id);
      animation.approach(Map.of(door, 0.), d -> branch);
      var open = pose(panel);
      require(!open.equals(mid) && !open.equals(saved), "Door did not fully open");
      branch.update();
      require(pose(panel).epsilonEquals(open, .0001), "Scene update reset an active door");
      animation.tick(System.nanoTime() + 2_000_000_000L);
      require(pose(panel).epsilonEquals(open, .0001), "Closed on stationary visitor");
      animation.approach(Map.of(), d -> branch);
      animation.tick(System.nanoTime() + 3_000_000_000L);
      require(pose(panel).equals(saved) && !animation.isActive(), "Door did not return to original position");
      require(door.isVisible() && door.getModelTransformations() == null, "Door design changed");
      if ("eTeks#door".equals(id)) {
        // Save a partly open pose as the furniture editor would.
        var matrix = new javax.vecmath.Matrix4f();
        mid.get(matrix);
        float[][] rows = new float[3][4];
        for (int row = 0; row < rows.length; row++) matrix.getRow(row, rows[row]);
        var original = new Transformation(ModelManager.HINGE_PREFIX + "1", rows);
        door.setModelTransformations(new Transformation[] {original});
        branch.update();
        var partlyOpen = pose(panel);
        require(partlyOpen.epsilonEquals(mid, .001), "Partial opening did not apply");
        animation.approach(Map.of(door, 0.), d -> branch);
        require(!partlyOpen.equals(pose(panel)), "Partly open door did not move");
        animation.reset();
        require(partlyOpen.equals(pose(panel)) && original.equals(door.getModelTransformations()[0]),
            "Visit changed the saved partial opening");
      }
    }
    // Exercise the rail mechanism independently of the catalog's passage classification.
    var slider = new HomePieceOfFurniture3D(piece("eTeks#slidingDoors"), home, false, true);
    slider.compile();
    var rail = panel(slider, ModelManager.RAIL_PREFIX);
    require(rail != null, "Missing tagged sliding panel");
    var closed = pose(rail);
    slider.setVisitorOpening(1);
    require(!closed.equals(pose(rail)), "Sliding panel did not move");
    slider.setVisitorOpening(0);
    require(closed.equals(pose(rail)), "Sliding panel did not return");
    var garage = (HomeDoorOrWindow)piece("eTeks#garageDoor");
    var branch = new HomePieceOfFurniture3D(garage, home, false, true);
    branch.compile();
    require(visible(branch), "Missing initial garage model");
    branch.setVisitorOpening(1);
    require(garage.isVisible() && !visible(branch), "Unsupported model must disappear only in the view");
    branch.setVisitorOpening(0);
    require(visible(branch), "Missing restored garage model");
  }

  private static Shape silhouette(HomePieceOfFurniture3D branch) throws InterruptedException {
    long start = System.nanoTime();
    Shape outline;
    while ((outline = branch.getVisitorFootprint()) == null) {
      if (System.nanoTime() - start > 10_000_000_000L) throw new AssertionError("Outline did not load");
      Thread.sleep(10);
    }
    return outline;
  }

  private void shapes() throws InterruptedException {
    var table = piece("eTeks#roundTable");
    var branch = new HomePieceOfFurniture3D(table, home, false, true);
    branch.compile();
    Shape round = silhouette(branch);
    require(round.contains(0, 0) && !round.contains(55, 55), "Round table treated as a rectangle");
    table.setX(300);
    branch.update();
    Shape moved = silhouette(branch);
    require(moved.contains(300, 0) && !moved.contains(0, 0), "Stale footprint after furniture moved");
    var sofa = piece("eTeks#cornerSofa");
    Shape outline = silhouette(new HomePieceOfFurniture3D(sofa, home, false, true));
    require(!outline.contains(-80, 50) || !outline.contains(80, 50), "Corner sofa blocks empty space");
  }

  public static void check() throws Exception {
    VisitorModelTest test = new VisitorModelTest();
    try {
      javax.swing.SwingUtilities.invokeAndWait(test::doors);
      test.shapes();
    } finally {
      // compile() locks the capability bits of shared geometry. Other rendering tests
      // need fresh, uncompiled model data, just as they have on application startup.
      ModelManager.getInstance().clear();
    }
    System.out.println("Virtual visit animation and geometry checks passed");
  }

  public static void main(String[] args) {
    try {
      check();
      System.exit(0);
    } catch (Throwable failure) {
      failure.printStackTrace();
      System.exit(1);
    }
  }
}
