import java.awt.EventQueue;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.undo.UndoManager;
import javax.swing.undo.UndoableEditSupport;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.j3d.PhotoRenderer;
import com.eteks.sweethome3d.j3d.YafarayRenderer;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomeFurnitureGroup;
import com.eteks.sweethome3d.model.HomeLight;
import com.eteks.sweethome3d.model.HomePieceOfFurniture;
import com.eteks.sweethome3d.model.Level;
import com.eteks.sweethome3d.model.Selectable;
import com.eteks.sweethome3d.swing.SwingViewFactory;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.PlanController;

/** Exercises the XML examples with the same recorder as Welcome and the File menu. */
final class ExampleTest {
  static void check() throws Exception {
    var prefs = new DefaultUserPreferences();
    var recorder = new HomeFileRecorder(0, false, prefs, false, true, true);
    var examples = prefs.getHomeExamples();
    require(examples.size() == 9, "Missing bundled examples");
    boolean checkedBowWindow = false;
    for (var example : examples) {
      String url = ((URLContent)example.getContent()).getURL().toString();
      Home home = recorder.readHome(url);
      require(!home.getWalls().isEmpty() && !home.getRooms().isEmpty(), url);
      record Point(float x, float y) {}
      record Partition(Level level, Set<Point> ends) {}
      var partitions = new HashSet<Partition>();
      for (var wall : home.getWalls()) {
        require(wall.getStartPointToEndPointDistance() > 0, "Empty wall in " + url);
        if (wall.getArcExtent() == null) {
          var ends = Set.of(new Point(wall.getXStart(), wall.getYStart()), new Point(wall.getXEnd(), wall.getYEnd()));
          require(partitions.add(new Partition(wall.getLevel(), ends)), "Duplicate wall in " + url);
        }
      }
      for (var piece : home.getFurniture()) {
        if (piece instanceof HomeLight lamp && "eTeks#pendantLamp".equals(lamp.getCatalogId())) {
          var source = lamp.getLightSources()[0];
          require(source.getZ() == .125f && source.getDiameter() == 1 / 3f, "Pendant light in " + url);
        }
      }
      EventQueue.invokeAndWait(() -> checkLock(home, prefs));
      if (url.endsWith("/2BedroomApartmentWithBowWindow.xml")) {
        checkedBowWindow = true;
        checkPhotos(home.clone());
        checkReopen(home, recorder);
      }
      System.out.println("Example passed: " + url.substring(url.lastIndexOf('/') + 1));
    }
    require(checkedBowWindow, "Missing bow-window apartment");
  }

  private static void checkLock(Home home, DefaultUserPreferences prefs) {
    var edits = new UndoableEditSupport();
    var undo = new UndoManager();
    edits.addUndoableEditListener(undo);
    var plan = new PlanController(home, prefs, new SwingViewFactory(), null, edits);
    var wall = home.getWalls().iterator().next();
    var room = home.getRooms().getFirst();
    var door = home.getFurniture().stream().filter(HomePieceOfFurniture::isDoorOrWindow).findFirst().orElseThrow();
    var chair = home.getFurniture().stream().filter(p -> p.isMovable() && !p.isDoorOrWindow()).findFirst().orElseThrow();
    home.setSelectedItems(List.of(wall, room, door, chair));
    plan.lockBasePlan();
    require(home.isBasePlanLocked() && home.getSelectedItems().equals(List.of(chair)), "Selection after lock");
    undo.undo();
    require(!home.isBasePlanLocked() && home.isItemSelected(wall), "Undo lock");
    undo.redo();
    plan.selectAllAtAllLevels();
    require(home.getSelectedItems().stream().noneMatch(plan::isItemLocked), "Select all levels");
    home.setSelectedItems(List.of());
    for (var partition : home.getWalls()) {
      var hits = plan.getSelectableItemsAt((partition.getXStart() + partition.getXEnd()) / 2,
          (partition.getYStart() + partition.getYEnd()) / 2);
      require(hits.stream().noneMatch(plan::isItemLocked), "Locked item under the pointer");
    }
    for (Selectable item : List.of(wall, room, door)) {
      plan.selectItem(item);
      require(home.getSelectedItems().isEmpty(), "Select object bypassed lock");
      plan.toggleItemSelection(item);
      require(home.getSelectedItems().isEmpty(), "Toggle selection bypassed lock");
      // A stale selection from another view must not let an arrow key move a protected item.
      var before = item.getPoints();
      home.setSelectedItems(List.of(item));
      plan.moveSelection(10, 5);
      plan.moveItems(List.of(item), 10, 5);
      if (item == wall && wall.isAtLevel(home.getSelectedLevel())) {
        // Even with an old selection, dragging the endpoint must not resize a locked wall.
        float x = wall.getXStart(), y = wall.getYStart();
        plan.pressMouse(x, y, 1, false, false);
        plan.moveMouse(x + 30, y + 20);
        plan.releaseMouse(x + 30, y + 20);
      }
      require(Arrays.deepEquals(before, item.getPoints()), "Moved locked item");
      home.setSelectedItems(List.of());
    }
    plan.deleteItems(List.of(wall, room, door));
    require(home.getWalls().contains(wall) && home.getRooms().contains(room) && home.getFurniture().contains(door),
        "Deleted locked item");
    var mixed = new HomeFurnitureGroup(List.of(door.clone(), chair.clone()), "Mixed group");
    mixed.setMovable(true);
    require(plan.isItemLocked(mixed), "Grouping a door bypassed lock");
    require(!plan.isItemLocked(chair) && !plan.isItemLocked(home.getObserverCamera()), "Overly broad lock");
    plan.unlockBasePlan();
    plan.selectItem(wall);
    require(home.isItemSelected(wall), "Wall still locked");
    plan.lockBasePlan();
  }

  private static void checkReopen(Home home, HomeFileRecorder recorder) throws Exception {
    home.getObserverCamera().setRenderer(YafarayRenderer.class.getName());
    home.getTopCamera().setRenderer(PhotoRenderer.class.getName());
    var group = home.getFurniture().stream().filter(p -> p instanceof HomeFurnitureGroup && p.isMovable())
        .findFirst().orElseThrow();
    group.setMovable(false);
    Path file = Files.createTempFile(Path.of("out/desktop"), "Example ", ".sh3d");
    try {
      recorder.writeHome(home, file.toString());
      Home copy = recorder.readHome(file.toString());
      require(copy.isBasePlanLocked(), "Lost lock on reopen");
      require(!copy.getFurniture().get(home.getFurniture().indexOf(group)).isMovable(), "Lost group lock");
      require(YafarayRenderer.class.getName().equals(copy.getObserverCamera().getRenderer())
          && PhotoRenderer.class.getName().equals(copy.getTopCamera().getRenderer()), "Lost renderer");
    } finally {
      Files.deleteIfExists(file);
    }
  }

  private static void checkPhotos(Home home) throws Exception {
    var visitor = home.getObserverCamera();
    home.setCamera(visitor);
    var hall = visitor.clone();
    // Just inside the partition by the sofa. Its near face is clipped in the 3D pane.
    visitor.setX(345);
    visitor.setY(736.5f);
    visitor.setYaw(2.318f);
    visitor.setPitch(.238f);
    for (boolean yafaray : new boolean[] {true, false}) {
      var quality = AbstractPhotoRenderer.Quality.HIGH;
      AbstractPhotoRenderer renderer = yafaray ? new YafarayRenderer(home, null, quality)
          : new PhotoRenderer(home, quality);
      try {
        var image = new BufferedImage(320, 96, BufferedImage.TYPE_INT_RGB);
        System.out.println("Checking high quality in " + renderer.getName());
        renderer.render(image, visitor, null);
        require(Arrays.stream(image.getRGB(0, 0, 320, 96, null, 0, 320)).distinct().limit(100).count() == 100,
            renderer.getName() + " rendered the near wall");
        if (yafaray) {
          renderer.render(image, hall, null);
          // Sample the center of the previously dark stripe across the white hall door.
          double brightness = Arrays.stream(image.getRGB(213, 14, 16, 6, null, 0, 16))
              .map(rgb -> (rgb >> 8) & 255).average().orElseThrow();
          require(brightness > 125, "Dark band on the hall door: " + brightness);
        }
      } finally {
        renderer.dispose();
      }
    }
  }

  private static void require(boolean ok, String message) {
    if (!ok) throw new AssertionError(message);
  }
}
