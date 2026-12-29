import java.awt.Component;
import java.awt.Dimension;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.HomeComponent3D;
import com.eteks.sweethome3d.swing.SwingViewFactory;
import com.eteks.sweethome3d.viewcontroller.HomeController;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;

/** Optional native-window regression. Pass the directory for viewport captures as the first argument. */
public final class VisitorViewportTest {
  private final Home home;
  private final DefaultUserPreferences prefs = new DefaultUserPreferences();
  private final ObserverCamera eye;

  private VisitorViewportTest(Home home) {
    this.home = home;
    this.eye = home.getObserverCamera();
  }
  private HomeController3D controller;
  private HomeComponent3D pane;
  private JFrame frame;
  private HomePieceOfFurniture table;

  private static Object field(Object object, String name) throws Exception {
    var f = object.getClass().getDeclaredField(name);
    f.setAccessible(true);
    return f.get(object);
  }

  private CatalogPieceOfFurniture find(String id) {
    return prefs.getFurnitureCatalog().getCategories().stream().flatMap(c -> c.getFurniture().stream())
        .filter(p -> id.equals(p.getId())).findFirst().orElseThrow();
  }

  private void show() {
    prefs.setDisplayQuality(UserPreferences.DisplayQuality.HD);
    home.addWall(new Wall(-350, 0, 350, 0, 7.5f, 250));
    var door = new HomeDoorOrWindow((DoorOrWindow)find("eTeks#door"));
    door.setX(0);
    door.setY(0);
    home.addPieceOfFurniture(door);
    table = new HomePieceOfFurniture(find("eTeks#roundTable"));
    table.setX(0);
    table.setY(300);
    home.addPieceOfFurniture(table);
    home.setCamera(eye);
    eye.setX(0);
    eye.setY(-220);
    eye.setZ(160);
    eye.setYaw(0);
    eye.setPitch(.22f);
    showPane();
  }

  private void showPane() {
    controller = new HomeController(home, prefs, new SwingViewFactory()).getHomeController3D();
    pane = (HomeComponent3D)controller.getView();
    pane.setPreferredSize(new Dimension(800, 500));
    frame = new JFrame("Arwana Virtual visit test");
    frame.setContentPane(pane);
    frame.pack();
    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
  }

  private void walk(float step, float expected, boolean open, String name) throws Exception {
    SwingUtilities.invokeAndWait(() -> controller.moveCamera(step));
    Thread.sleep(1100);
    SwingUtilities.invokeAndWait(() -> {
      try {
        if (Math.abs(eye.getY() - expected) > .1) throw new AssertionError(name + " y=" + eye.getY());
        var active = (java.util.Map<?, ?>)field(field(pane, "visitorDoors"), "active");
        if (active.isEmpty() == open) throw new AssertionError(name + " active doors=" + active.size());
        if (open && field(field(pane, "preview"), "overlay") != null) throw new AssertionError("Stale preview");
        pane.getVisitorFootprint(table);
      } catch (Exception e) {
        throw new AssertionError(e);
      }
    });
    ScreenReview.nativeShot((Component)field(pane, "component3D"), name);
  }

  private void check(Path folder) throws Exception {
    ScreenReview.dir = Files.createDirectories(folder).toFile();
    SwingUtilities.invokeAndWait(this::show);
    try {
      Thread.sleep(1200);
      walk(0, -220, false, "closed");
      Wall barrier = new Wall(-200, -55, 200, -55, 5, 250);
      SwingUtilities.invokeAndWait(() -> home.addWall(barrier));
      walk(105, -115, false, "obstructed");
      SwingUtilities.invokeAndWait(() -> home.deleteWall(barrier));
      walk(5, -110, true, "approach");
      walk(-80, -190, false, "retreat");
      walk(75, -115, true, "reopened");
      SwingUtilities.invokeAndWait(() -> prefs.setDisplayQuality(UserPreferences.DisplayQuality.PHOTOREALISTIC));
      walk(115, 0, true, "threshold");
      walk(56, 56, true, "swing");
      walk(109, 165, false, "clear");
      SwingUtilities.invokeAndWait(() -> {
        if (pane.getVisitorFootprint(table) == null) throw new AssertionError("No live table outline");
        controller.rotateCameraYaw((float)Math.PI);
      });
      walk(60, 105, true, "return");
      walk(280, -175, false, "restored");
      SwingUtilities.invokeAndWait(() -> {
        controller.moveCamera(-80);
        if (!pane.isVisitorDoorOpen((HomeDoorOrWindow)home.getFurniture().get(0))) {
          throw new AssertionError("Backing up did not open the door");
        }
        controller.viewFromTop();
        if (pane.isVisitorDoorOpen((HomeDoorOrWindow)home.getFurniture().get(0))) {
          throw new AssertionError("Switching to aerial view left a door open");
        }
      });
    } finally {
      SwingUtilities.invokeAndWait(() -> frame.dispose());
    }
  }

  private void apartment() throws Exception {
    var door = (HomeDoorOrWindow)home.getFurniture().stream()
        .filter(p -> "eTeks#doubleFrenchWindow126x200".equals(p.getCatalogId())).findFirst().orElseThrow();
    SwingUtilities.invokeAndWait(() -> {
      prefs.setDisplayQuality(UserPreferences.DisplayQuality.HD);
      home.setCamera(eye);
      eye.setX(door.getX() - 162);
      eye.setY(door.getY());
      eye.setZ(168);
      eye.setYaw(door.getAngle());
      eye.setPitch(.11f);
      showPane();
    });
    try {
      Thread.sleep(2300);
      Component canvas = (Component)field(pane, "component3D");
      ScreenReview.nativeShot(canvas, "apartment-closed");
      for (int direction : new int[] {1, -1}) {
        SwingUtilities.invokeAndWait(() -> controller.moveCamera(direction == 1 ? 44 : -24));
        Thread.sleep(700);
        SwingUtilities.invokeAndWait(() -> {
          if (!pane.isVisitorDoorOpen(door)) throw new AssertionError("The glass double door stayed closed");
        });
        ScreenReview.nativeShot(canvas, direction == 1 ? "apartment-open" : "apartment-return");
        SwingUtilities.invokeAndWait(() -> {
          for (int i = 0; i < (direction == 1 ? 30 : 32); i++) controller.moveCamera(6.5f * direction);
          if (direction * (eye.getX() - door.getX()) < 50) throw new AssertionError("Blocked at " + eye.getX());
        });
      }
      Thread.sleep(1000);
      SwingUtilities.invokeAndWait(() -> {
        if (pane.isVisitorDoorOpen(door)) throw new AssertionError("The glass double door stayed open");
      });
      ScreenReview.nativeShot(canvas, "apartment-restored");
    } finally {
      SwingUtilities.invokeAndWait(() -> frame.dispose());
    }
  }

  public static void main(String[] args) {
    try {
      ScreenReview.dir = Files.createDirectories(Path.of(args[0])).toFile();
      new VisitorViewportTest(VisitorTest.apartment(new DefaultUserPreferences())).apartment();
      if (args.length == 1) new VisitorViewportTest(new Home()).check(Path.of(args[0]));
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }
}
