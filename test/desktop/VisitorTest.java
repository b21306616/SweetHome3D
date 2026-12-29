import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.SwingViewFactory;
import com.eteks.sweethome3d.viewcontroller.*;

import java.nio.file.Files;
import java.util.List;
import javax.swing.undo.UndoManager;
import javax.swing.undo.UndoableEditSupport;

/** Checks shared navigation without a canvas, including long movements that would skip thin walls. */
public final class VisitorTest {
  private final DefaultUserPreferences prefs = new DefaultUserPreferences();
  private final Home home = new Home();
  private final ObserverCamera eye = home.getObserverCamera();
  private final UndoableEditSupport edits = new UndoableEditSupport();
  private final PlanController plan = new PlanController(home, prefs, new SwingViewFactory(), null, edits);
  private final HomeController3D visit = new HomeController3D(home, plan, prefs, null, null, edits);

  private static void near(double got, double expected) {
    if (Math.abs(got - expected) > .02 || !Double.isFinite(got)) {
      throw new AssertionError(got + " instead of " + expected);
    }
  }

  private static void require(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  private void place(float x, float y) {
    eye.setX(x);
    eye.setY(y);
    eye.setZ(170);
    eye.setYaw(0);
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

  private void controls() {
    Wall wall = new Wall(-500, 0, 500, 0, 2, 250);
    home.addWall(wall);
    place(0, -200);
    visit.moveCamera(400);
    near(eye.getY(), -25);
    visit.zoom(-100, 0, 0, 0, 0, 0);
    near(eye.getY(), -25);
    visit.moveCamera(-75);
    near(eye.getY(), -100);
    eye.setYaw((float)-Math.PI / 4);
    visit.moveCamera((float)Math.sqrt(80000));
    near(eye.getY(), -25);
    near(eye.getX(), 200);
    Wall side = new Wall(300, -500, 300, 0, 2, 250);
    home.addWall(side);
    visit.moveCamera(300);
    near(eye.getX(), 275);
    near(eye.getY(), -25);
    home.deleteWall(side);
    place(0, 80);
    home.setSelectedItems(List.of(eye));
    for (float scale : new float[] {.05f, 1, 4}) {
      plan.setScale(scale);
      plan.moveSelection(0, -1000);
      near(eye.getY(), 25);
    }
    plan.moveItems(List.of(eye), 0, -125);
    near(eye.getY(), -100);
    plan.moveItems(List.of(eye), 0, 102);
    near(eye.getY(), 2);
    visit.rotateCameraYaw(.1f);
    near(eye.getY(), 2);
    plan.moveSelection(0, -80);
    near(eye.getY(), 25.1);
    plan.moveSelection(0, -1000);
    near(eye.getY(), 25);
    place(0, -2);
    visit.moveCamera(500);
    near(eye.getY(), -25.1);
    // Real drag state, including cancellation, must bypass the plan keyboard check.
    place(0, -100);
    plan.setScale(1);
    home.setSelectedItems(List.of(eye));
    plan.pressMouse(0, -100, 1, false, false, false, false);
    plan.moveMouse(0, 130);
    near(eye.getY(), 130);
    plan.escape();
    near(eye.getY(), -100);
    plan.pressMouse(0, -100, 1, false, false, false, false);
    plan.moveMouse(0, 3);
    plan.releaseMouse(0, 3);
    near(eye.getY(), 3);
    plan.moveSelection(0, 10);
    near(eye.getY(), -25.1);
    home.deleteWall(wall);
    require(!home.isModified(), "Walking should not change the design");
  }

  private void obstacles() {
    var box = piece("eTeks#texturableBox");
    box.setHeight(2.5f);
    box.setHeightInPlan(2.5f);
    place(0, -150);
    visit.moveCamera(300);
    near(eye.getY(), 150);
    box.setHeight(2.6f);
    box.setHeightInPlan(2.6f);
    visit.moveCamera(-300);
    near(eye.getY(), box.getDepthInPlan() / 2 + 24);
    box.setElevation(175);
    visit.moveCamera(-300);
    near(eye.getY(), box.getDepthInPlan() / 2 + 24);
    visit.elevateCamera(-20);
    visit.moveCamera(-box.getDepthInPlan() / 2 - 24);
    near(eye.getY(), 0);
    visit.elevateCamera(20);
    near(eye.getZ(), 175 * 14. / 15);
    box.setVisible(false);
    visit.moveCamera(-300);
    near(eye.getY(), -300);
    home.deletePieceOfFurniture(box);
  }

  private void contours() {
    var wall = new Wall(-200, 0, 200, 0, 8, 250);
    wall.setLeftSideBaseboard(Baseboard.getInstance(4, 10, null, null));
    wall.setRightSideBaseboard(wall.getLeftSideBaseboard());
    home.addWall(wall);
    place(0, -300);
    visit.moveCamera(600);
    near(eye.getY(), -32);
    home.deleteWall(wall);
    wall.setArcExtent((float)Math.PI / 2);
    home.addWall(wall);
    place(0, -300);
    visit.moveCamera(600);
    require(eye.getY() < 150 && eye.getY() > -150 && Math.abs(eye.getY() + 28) > 60,
        "Curved wall did not follow its arc");
    home.deleteWall(wall);

    var left = piece("eTeks#texturableBox");
    var right = piece("eTeks#texturableBox");
    home.deletePieceOfFurniture(left);
    home.deletePieceOfFurniture(right);
    float offset = left.getWidthInPlan() / 2 + 24.5f;
    left.setX(-offset);
    right.setX(offset);
    var group = new HomeFurnitureGroup(List.of(left, right), "Pair");
    home.addPieceOfFurniture(group);
    place(0, -200);
    visit.moveCamera(400);
    near(eye.getY(), 200); // 49 cm of open floor between the two children
    left.setX(1 - offset);
    right.setX(offset - 1);
    visit.moveCamera(-400);
    require(eye.getY() > 0, "Visitor squeezed through a 47 cm gap");
    place(-offset, 0);
    visit.moveCamera(400);
    require(!left.containsPoint(eye.getX(), eye.getY(), 0) && eye.getY() < 150, "Group recovery failed");
    group.setVisible(false);
    place(-offset, -200);
    visit.moveCamera(400);
    near(eye.getY(), 200);
    home.deletePieceOfFurniture(group);

    left.setVisible(true);
    left.setX(0);
    left.setAngle((float)Math.PI / 4);
    home.addPieceOfFurniture(left);
    place(-250, 0);
    visit.moveCameraSideways(-500);
    near(eye.getX(), -left.getWidthInPlan() / Math.sqrt(2) - 24);
    home.deletePieceOfFurniture(left);
  }

  private void levels() {
    Level first = new Level("Downstairs", 0, 12, 250);
    Level second = new Level("Upstairs", 262, 12, 250);
    home.addLevel(first);
    home.addLevel(second);
    home.setSelectedLevel(first);
    var stairs = piece("eTeks#staircase");
    place(0, -250);
    visit.moveCamera(500);
    near(eye.getY(), -stairs.getDepthInPlan() / 2 - 24);
    home.setSelectedLevel(second);
    near(eye.getZ(), 432);
    visit.moveCamera(500);
    near(eye.getY(), -stairs.getDepthInPlan() / 2 - 24);
    stairs.setHeight(250);
    stairs.setHeightInPlan(250);
    // The cutout persists when the staircase ends at the underside of the upper slab.
    visit.moveCamera(500);
    near(eye.getY(), -stairs.getDepthInPlan() / 2 - 24);
    home.deletePieceOfFurniture(stairs);
    var box = piece("eTeks#texturableBox");
    home.setSelectedLevel(first);
    near(eye.getZ(), 170);
    visit.moveCamera(500);
    require(eye.getY() > 0, "Other floor blocked the visitor");
    home.deletePieceOfFurniture(box);
    var cabinet = piece("eTeks#texturableBox");
    home.getEnvironment().setAllLevelsVisible(true);
    home.getEnvironment().setObserverCameraElevationAdjusted(false);
    place(0, -200);
    visit.elevateCamera(150);
    visit.moveCamera(400);
    near(eye.getY(), -cabinet.getDepthInPlan() / 2 - 24);
    home.getEnvironment().setObserverCameraElevationAdjusted(true);
    home.deletePieceOfFurniture(cabinet);
    home.deleteLevel(second);
    home.deleteLevel(first);
  }

  private void openings() throws Exception {
    Wall wall = new Wall(-500, 0, 500, 0, 7.5f, 250);
    home.addWall(wall);
    var door = (HomeDoorOrWindow)piece("eTeks#door");
    door.setModelMirrored(true);
    place(0, -100);
    visit.moveCamera(200);
    near(eye.getY(), 100);
    visit.moveCamera(-200);
    near(eye.getY(), -100);
    place(30, -100);
    visit.moveCamera(200);
    require(eye.getY() < 0, "Visitor must fit inside the frame");
    var box = piece("eTeks#texturableBox");
    box.setY(120);
    place(0, -100);
    visit.moveCamera(500);
    near(eye.getY(), 120 - box.getDepthInPlan() / 2 - 24);
    home.deletePieceOfFurniture(box);
    door.setHeight(171);
    door.setHeightInPlan(171);
    place(0, -100);
    visit.moveCamera(200);
    require(eye.getY() < 0, "Head must clear the lintel");
    visit.elevateCamera(-20);
    visit.moveCamera(200);
    require(eye.getY() > 0, "Lower viewpoint should clear the lintel");
    home.deletePieceOfFurniture(door);
    var window = piece("SpaceMushrooms#TNL9UTl6GG207ZHHOeUq");
    window.setElevation(0);
    place(0, -100);
    visit.moveCamera(200);
    require(eye.getY() < 0, "Full-height windows must block passage");
    home.setSelectedItems(List.of(window));
    var windowEditor = new HomeFurnitureController(home, prefs, new SwingViewFactory(), edits);
    require(Boolean.FALSE.equals(windowEditor.getPassableDoor()), "An unmarked window must stay solid");
    // An explicit designation applies just to this opening, including previously recognized models.
    windowEditor.setPassableDoor(true);
    windowEditor.modifyFurniture();
    visit.moveCamera(200);
    require(eye.getY() > 0, "Catalog opening could not be designated as a door");
    window.setElevation(11);
    visit.moveCamera(-400);
    require(eye.getY() > 0, "Designation bypassed the threshold limit");
    home.deletePieceOfFurniture(window);
    var frame = piece("eTeks#doorFrame");
    place(-20, -100);
    eye.setYaw((float)-Math.atan(.2));
    visit.moveCamera(205);
    require(eye.getY() > 0, "Angled approach to an empty frame blocked");
    home.deletePieceOfFurniture(frame);
    door = (HomeDoorOrWindow)piece("eTeks#door");
    door.setCatalogId(null);
    place(0, -100);
    visit.moveCamera(200);
    require(eye.getY() < 0, "Unknown opening was treated as a door");
    home.setSelectedItems(List.of(door));
    var undo = new UndoManager();
    edits.addUndoableEditListener(undo);
    var editor = new HomeFurnitureController(home, prefs, new SwingViewFactory(), edits);
    require(Boolean.FALSE.equals(editor.getPassableDoor()), "Unexpected custom opening default");
    editor.setPassableDoor(true);
    editor.modifyFurniture();
    visit.moveCamera(200);
    require(eye.getY() > 0, "Custom door is still blocked");
    undo.undo();
    visit.moveCamera(-300);
    require(eye.getY() > 0, "Undo failed to restore solid opening");
    undo.redo();
    visit.moveCamera(-200);
    require(eye.getY() < 0, "Redo failed to restore passage");
    for (boolean xml : new boolean[] {false, true}) {
      var recorder = new HomeFileRecorder(0, false, prefs, false, xml);
      var file = Files.createTempFile("visitor", ".sh3d");
      try {
        recorder.writeHome(home, file.toString());
        var reopened = recorder.readHome(file.toString());
        var controller = new HomeController3D(reopened, prefs, null, null, null);
        controller.moveCamera(400);
        require(reopened.getObserverCamera().getY() > 0, "Passage property lost on save");
      } finally {
        Files.deleteIfExists(file);
      }
    }
    home.deletePieceOfFurniture(door);
    home.deleteWall(wall);
  }

  static Home apartment(DefaultUserPreferences prefs) throws Exception {
    var file = prefs.getHomeExamples().stream()
        .map(example -> ((com.eteks.sweethome3d.tools.URLContent)example.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/2BedroomApartment.xml")).findFirst().orElseThrow();
    return new HomeFileRecorder(0, false, prefs, false, true, true).readHome(file);
  }

  private void doubleDoor() throws Exception {
    var sample = apartment(prefs);
    var leaf = (HomeDoorOrWindow)sample.getFurniture().stream()
        .filter(p -> "eTeks#doubleFrenchWindow126x200".equals(p.getCatalogId())).findFirst().orElseThrow();
    var frame = sample.getFurniture().stream()
        .filter(p -> "eTeks#doorFrame".equals(p.getCatalogId())).findFirst().orElseThrow();
    var visitor = sample.getObserverCamera();
    var support = new UndoableEditSupport();
    var history = new UndoManager();
    support.addUndoableEditListener(history);
    var factory = new SwingViewFactory();
    var plan = new PlanController(sample, prefs, factory, null, support);
    var walk = new HomeController3D(sample, plan, prefs, null, null, support);
    walk.viewFromObserver();
    float x = leaf.getX(), y = leaf.getY();
    visitor.setX(x - 120);
    visitor.setY(y);
    visitor.setZ(170);
    visitor.setYaw(leaf.getAngle());
    // The French window and the frame are separate objects. Order, name and language are immaterial.
    leaf.setName("Custom");
    leaf.setModelMirrored(true);
    walk.moveCamera(180);
    near(visitor.getX(), x + 60);
    sample.setSelectedItems(List.of(visitor));
    plan.moveSelection(-180, 0);
    near(visitor.getX(), x - 120);

    sample.setSelectedItems(List.of(leaf));
    var edit = new HomeFurnitureController(sample, prefs, factory, support);
    require(Boolean.TRUE.equals(edit.getPassableDoor()), "Editor and navigation disagree about the glazed door");
    edit.setPassableDoor(false);
    edit.modifyFurniture();
    walk.moveCamera(180);
    require(visitor.getX() < x, "Explicitly blocked leaf ignored");
    history.undo();
    walk.moveCamera(90);
    require(visitor.getX() > x, "Restored frame was blocked");
    history.redo();
    walk.moveCamera(-180);
    require(visitor.getX() > x, "Redo lost the override");
    history.undo();
    frame.setVisible(false);
    walk.moveCamera(-180);
    require(visitor.getX() > x, "Hidden frame changed a window into a door");
    frame.setVisible(true);
    frame.setY(y + 80);
    walk.moveCamera(-180);
    require(visitor.getX() > x, "An adjacent frame made a window passable");
    frame.setY(y);
    walk.moveCamera(-90);
    require(visitor.getX() < x, "Moved frame was not re-evaluated");
  }

  private static void catalogOpenings() {
    var locale = java.util.Locale.getDefault();
    try {
      // Use the English catalog as an independent reference for the stock model IDs.
      java.util.Locale.setDefault(java.util.Locale.ENGLISH);
      var test = new VisitorTest();
      test.visit.viewFromObserver();
      int doors = 0, other = 0, raised = 0;
      for (var category : test.prefs.getFurnitureCatalog().getCategories()) {
        for (var item : category.getFurniture()) {
          if (!(item instanceof DoorOrWindow model)) continue;
          var opening = new HomeDoorOrWindow(model);
          opening.setX(0);
          opening.setY(0);
          test.home.addPieceOfFurniture(opening);
          float thickness = opening.getDepth() * opening.getWallThickness();
          float line = opening.getDepth() * (opening.getWallDistance() + opening.getWallThickness() / 2 - .5f);
          var wall = new Wall(-1000, line, 1000, line, thickness, 250);
          test.home.addWall(wall);
          boolean door = item.getName().toLowerCase(java.util.Locale.ROOT).contains("door");
          boolean step = opening.getElevation() <= 2.5;
          if (door) {
            doors++;
            if (!step) raised++;
          } else {
            other++;
          }
          String label = item.getId() + " (" + item.getName() + ")";
          test.home.setSelectedItems(List.of(opening));
          var editor = new HomeFurnitureController(test.home, test.prefs, new SwingViewFactory(), test.edits);
          require(Boolean.valueOf(door).equals(editor.getPassableDoor()), "Incorrect classification of " + label);
          float distance = opening.getDepth() + 100;
          test.place(0, -distance);
          test.visit.moveCamera(2 * distance);
          require((test.eye.getY() > line) == (door && step), "Incorrect default passage for " + label);
          opening.setModelMirrored(true);
          opening.setElevation(0);
          test.place(0, distance);
          test.visit.moveCamera(-2 * distance);
          require((test.eye.getY() < line) == door, "Incorrect reverse passage at floor level for " + label);
          test.home.deleteWall(wall);
          test.home.deletePieceOfFurniture(opening);
        }
      }
      require(doors >= 53 && other >= 62, "Stock catalog coverage incomplete");
      System.out.println("Passage verified for " + doors + " doors including " + raised
          + " raised thresholds and " + other + " other openings");
    } finally {
      java.util.Locale.setDefault(locale);
    }
  }

  private void furnishedHomes() throws Exception {
    var recorder = new HomeFileRecorder(0, false, prefs, false, true, true);
    long[] samples = new long[prefs.getHomeExamples().size() * 200];
    int i = 0;
    for (var example : prefs.getHomeExamples()) {
      String url = ((com.eteks.sweethome3d.tools.URLContent)example.getContent()).getURL().toString();
      Home sample = recorder.readHome(url);
      var walk = new HomeController3D(sample, prefs, null, null, null);
      walk.viewFromObserver();
      for (int step = 0; step < 200; step++) {
        long start = System.nanoTime();
        walk.moveCamera(step % 100 < 50 ? 3 : -3);
        walk.moveCameraSideways(step % 40 < 20 ? 1 : -1);
        samples[i++] = System.nanoTime() - start;
        require(Float.isFinite(sample.getCamera().getX()) && Float.isFinite(sample.getCamera().getY()),
            "Invalid movement in " + url);
      }
    }
    java.util.Arrays.sort(samples);
    System.out.printf("Movement in %d example homes, %d pairs of steps, median %.3f ms, p95 %.3f ms%n",
        prefs.getHomeExamples().size(), i, samples[i / 2] / 1e6, samples[i * 95 / 100] / 1e6);
  }

  static void check() throws Exception {
    VisitorTest test = new VisitorTest();
    test.visit.viewFromObserver();
    test.controls();
    test.obstacles();
    test.contours();
    test.levels();
    test.openings();
    test.doubleDoor();
    catalogOpenings();
    System.out.println("Virtual visit movement and door checks passed");
  }

  public static void main(String[] args) {
    try {
      if (args.length == 1 && args[0].equals("examples")) new VisitorTest().furnishedHomes();
      else check();
      System.exit(0);
    } catch (Throwable failure) {
      failure.printStackTrace();
      System.exit(1);
    }
  }
}
