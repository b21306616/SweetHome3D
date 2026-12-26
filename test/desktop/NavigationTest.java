import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.viewcontroller.AerialView;
import com.eteks.sweethome3d.viewcontroller.AerialView.Preset;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.*;

/** Model checks run in DesktopTest. Run main on a desktop for real Java 3D input and projection checks. */
public final class NavigationTest {
  private static void near(double actual, double expected) {
    if (!(Math.abs(actual - expected) < .003)) throw new AssertionError(actual + " != " + expected);
  }

  private static void require(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  private static void same(Camera actual, Camera expected) {
    near(actual.getX(), expected.getX());
    near(actual.getY(), expected.getY());
    near(actual.getZ(), expected.getZ());
    near(actual.getYaw(), expected.getYaw());
    near(actual.getPitch(), expected.getPitch());
    near(AerialView.distance(actual), AerialView.distance(expected));
    require(AerialView.isParallel(actual) == AerialView.isParallel(expected), "Lost projection");
  }

  static void check() throws Exception {
    var prefs = new DefaultUserPreferences();
    Home home = new Home();
    Wall wall = new Wall(0, 0, 600, 0, 10, 250);
    home.addWall(wall);
    var controller = new HomeController3D(home, prefs, null, null, null);
    Camera camera = home.getCamera();
    controller.pan(20, -12, 800);
    Camera start = camera.clone();
    double distance = AerialView.distance(start);
    for (int count : new int[]{1, 5, 10}) {
      for (int i = 0; i < count; i++) controller.zoom(-5. / count, 625, 165, 800, 500, 0);
      near(AerialView.distance(camera), distance / 2);
      var anchor = new AerialView(start).ray(625, 165, 800, 500).times(distance / 2);
      near(camera.getX(), start.getX() + anchor.x());
      near(camera.getY(), start.getY() + anchor.y());
      near(camera.getZ(), start.getZ() + anchor.z());
      controller.zoom(5, 625, 165, 800, 500, 0);
      same(camera, start);
    }
    home.setSelectedItems(List.of(wall));
    wall.setXEnd(850);
    home.setSelectedItems(List.of());
    same(camera, start);
    require(!home.isModified(), "Navigation marked home as modified");
    controller.rotateCameraYaw(.52f);
    controller.setFrontDirection(false);
    require(home.isModified(), "Front was not marked as an edit");
    near(AerialView.yaw(new Home(), Preset.FRONT), Math.PI);
    Camera overview = camera.clone();
    controller.storeCamera("Overview");
    var target = new AerialView(camera).focus(distance);
    for (Preset preset : Preset.values()) {
      controller.viewPreset(preset);
      var current = new AerialView(camera).focus(AerialView.distance(camera));
      near(current.x(), target.x());
      near(current.y(), target.y());
      near(current.z(), target.z());
      near(AerialView.distance(camera), distance);
      require(AerialView.isParallel(camera), "Preset did not switch projection");
      if (preset == Preset.TOP) near(camera.getYaw(), Math.PI);
    }
    controller.viewPreset(Preset.FRONT);
    controller.pan(-90, 43, 800);
    controller.zoom(-3, 675, 314, 800, 500, 0);
    Camera front = camera.clone();
    controller.storeCamera("Front");
    controller.rotateCameraYaw(-.75f);
    controller.setFrontDirection(false);
    float newFront = camera.getYaw();
    controller.goToCamera(home.getStoredCameras().getFirst());
    same(camera, front);
    for (boolean xml : new boolean[]{false, true}) {
      var recorder = new HomeFileRecorder(0, false, prefs, false, xml);
      Path file = Files.createTempFile("navigation", ".sh3d");
      try {
        recorder.writeHome(home, file.toString());
        Home opened = recorder.readHome(file.toString());
        var restored = new HomeController3D(opened, prefs, null, null, null);
        same(opened.getCamera(), front);
        near(Math.cos(AerialView.yaw(opened, Preset.FRONT) - newFront), 1);
        restored.setFrontDirection(true);
        near(AerialView.yaw(opened, Preset.FRONT), Math.PI);
        same(opened.getCamera(), front);
        restored.goToCamera(opened.getStoredCameras().getLast());
        same(opened.getCamera(), overview);
        restored.goToCamera(opened.getStoredCameras().getLast());
        same(opened.getCamera(), front);
        restored.rotateCameraYaw(.1f);
        require(!AerialView.isParallel(opened.getCamera()), "Rotation stayed flat");
        restored.viewPreset(Preset.RIGHT);
        Camera right = opened.getCamera().clone();
        restored.viewFromObserver();
        restored.pan(80, 60, 800);
        Camera visitor = opened.getCamera().clone();
        recorder.writeHome(opened, file.toString());
        Home visit = recorder.readHome(file.toString());
        var visitController = new HomeController3D(visit, prefs, null, null, null);
        require(visit.getCamera() == visit.getObserverCamera(), "Lost visitor mode");
        same(visit.getCamera(), visitor);
        visitController.viewFromTop();
        same(visit.getCamera(), right);
      } finally {
        Files.deleteIfExists(file);
      }
    }
    controller.fitHome(800, 500, 200, 278);
    near(camera.getYaw(), front.getYaw());
    near(camera.getPitch(), front.getPitch());
    require(AerialView.isParallel(camera), "Fit changed projection");
    // Distinct projections and distances can share a physical eye position.
    var views = new Home();
    var saved = new HomeController3D(views, prefs, null, null, null);
    saved.viewPreset(Preset.FRONT);
    saved.storeCamera("Flat");
    views.getCamera().setProperty(AerialView.PARALLEL, null);
    saved.storeCamera("Perspective");
    views.getCamera().setProperty(AerialView.DISTANCE, "350");
    saved.storeCamera("Detail");
    require(views.getStoredCameras().size() == 3, "Distinct views were discarded");
    saved.storeCamera("Detail");
    require(views.getStoredCameras().size() == 3, "Replacing a name duplicated a viewpoint");

    // Legacy properties should never introduce a non-finite view.
    var legacy = new Home();
    legacy.getTopCamera().setProperty(AerialView.DISTANCE, "NaN");
    legacy.getTopCamera().setProperty(AerialView.PARALLEL, "true");
    var fallback = new HomeController3D(legacy, prefs, null, null, null);
    require(!AerialView.isParallel(legacy.getCamera()), "Bad distance activated flat rendering");
    fallback.fitHome(900, 200, 338, 200);
    require(!AerialView.isParallel(legacy.getCamera()), "Bad projection returned after Fit");
    require(Double.isFinite(legacy.getCamera().getY()), "Invalid empty home framing");
    System.out.println("Navigation model and file checks passed");
  }

  public static void main(String[] args) {
    try {
      check();
      if (args.length > 0) new NavigationTest().viewport(Path.of(args[0]));
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private final Home home = new Home();
  private HomeController3D controller;
  private HomeComponent3D pane;
  private JFrame frame;
  private Component canvas;

  private void event(int id, int button, int x, int y) {
    int mask = id == MouseEvent.MOUSE_RELEASED ? 0 : MouseEvent.getMaskForButton(button);
    canvas.dispatchEvent(new MouseEvent(canvas, id, System.currentTimeMillis(), mask, x, y, 1, false,
        id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : button));
  }

  private void click(int x, int y) {
    event(MouseEvent.MOUSE_PRESSED, 1, x, y);
    event(MouseEvent.MOUSE_RELEASED, 1, x, y);
  }

  private void wheel(double steps) {
    wheel(steps, canvas.getWidth()/2, canvas.getHeight()/2);
  }

  private void wheel(double steps, int x, int y) {
    canvas.dispatchEvent(new MouseWheelEvent(canvas, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
        x, y, 0, 0, 0, false,
        MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, (int)steps, steps));
  }

  private void turns(int x, int y) {
    float yaw = home.getCamera().getYaw();
    for (int i = 0; i < 20; i++) click(x + (i % 2 == 0 ? 0 : 15), y);
    near(home.getCamera().getYaw() - yaw, Math.toRadians(100));
  }

  private void key(String stroke) {
    pane.getActionMap().get(pane.getInputMap().get(KeyStroke.getKeyStroke(stroke))).actionPerformed(null);
  }

  private void checkCancellation() {
    float yaw = home.getCamera().getYaw();
    key("RIGHT");
    near(home.getCamera().getYaw() - yaw, Math.toRadians(3));
    key("LEFT");
    near(home.getCamera().getYaw(), yaw);
    for (boolean escape : new boolean[] {true, false}) {
      for (int button : new int[] {1, 2}) {
        event(MouseEvent.MOUSE_PRESSED, button, 400, 220);
        event(MouseEvent.MOUSE_DRAGGED, button, 420, 220);
        if (escape) {
          key("ESCAPE");
        } else {
          var lost = new java.awt.event.FocusEvent(pane, java.awt.event.FocusEvent.FOCUS_LOST);
          for (var listener : pane.getFocusListeners()) listener.focusLost(lost);
        }
        Camera stopped = home.getCamera().clone();
        event(MouseEvent.MOUSE_DRAGGED, button, 450, 220);
        event(MouseEvent.MOUSE_RELEASED, button, 450, 220);
        same(home.getCamera(), stopped);
      }
    }
  }

  private void checkWindow(DefaultUserPreferences prefs) throws Exception {
    var window = prefs.getFurnitureCatalog().getCategories().stream()
        .flatMap(category -> category.getFurniture().stream())
        .filter(piece -> "eTeks#window85x123".equals(piece.getId())).findFirst().orElseThrow();
    var opening = new HomeDoorOrWindow((DoorOrWindow)window);
    opening.setX(300);
    opening.setY(100);
    SwingUtilities.invokeAndWait(() -> {
      home.getEnvironment().setWallsAlpha(0);
      home.addPieceOfFurniture(opening);
      controller.viewPreset(Preset.FRONT);
      controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
      controller.rotateCameraYaw(.1f);
      controller.rotateCameraYaw(-.1f);
    });
    Thread.sleep(1100);
    SwingUtilities.invokeAndWait(() -> {
      Camera camera = home.getCamera();
      // The window sits 100 cm in front of the solid wall.
      Camera before = camera.clone();
      wheel(-100);
      near(camera.getY(), 4.5);
      controller.viewPreset(Preset.FRONT);
      controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
      controller.rotateCameraYaw(.1f);
      controller.rotateCameraYaw(-.1f);
      same(camera, before);
      int dx = (int)Math.round(42.0 / (camera.getY() - 100) * canvas.getWidth() / (2 * new AerialView(camera).tangent));
      wheel(-100, canvas.getWidth() / 2 + dx, canvas.getHeight() / 2);
      require(camera.getY() > 84 && camera.getY() < 125, "Solid frame missed at " + camera.getY());
      controller.viewPreset(Preset.TOP);
      controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
    });
  }

  private void checkEditing(DefaultUserPreferences prefs) throws Exception {
    var bed = new HomePieceOfFurniture(prefs.getFurnitureCatalog().getCategories().stream()
        .flatMap(category -> category.getFurniture().stream())
        .filter(piece -> "eTeks#bed140x190".equals(piece.getId())).findFirst().orElseThrow());
    bed.setX(300);
    bed.setY(300);
    SwingUtilities.invokeAndWait(() -> {
      home.addPieceOfFurniture(bed);
      home.setSelectedItems(List.of(bed));
      controller.viewPreset(Preset.TOP);
      controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
    });
    Thread.sleep(800);
    SwingUtilities.invokeAndWait(() -> {
      Camera camera = home.getCamera();
      Camera before = camera.clone();
      int x = canvas.getWidth() / 2;
      double perPixel = new AerialView(camera).offset(1, 0, canvas.getWidth()).x() * AerialView.distance(camera);
      int y = canvas.getHeight() / 2 + (int)Math.round((bed.getY() - camera.getY()) / perPixel);
      require(pane.getClosestSelectableItemAt(x, y) == bed, "Top picking missed the bed");
      click(121, 209);
      event(MouseEvent.MOUSE_PRESSED, 1, x, y);
      event(MouseEvent.MOUSE_DRAGGED, 1, x + 40, y + 20);
      event(MouseEvent.MOUSE_RELEASED, 1, x + 40, y + 20);
      near(bed.getX(), 300);
      near(bed.getY(), 300);
      require(home.getSelectedItems().equals(List.of(bed)), "Pan changed selection");
      controller.pan(-40, -20, canvas.getWidth());
      same(camera, before);
      key("ESCAPE");
    });
    Thread.sleep(200);
    SwingUtilities.invokeAndWait(() -> {
      Camera before = home.getCamera().clone();
      int x = canvas.getWidth() / 2;
      double perPixel = new AerialView(before).offset(1, 0, canvas.getWidth()).x() * AerialView.distance(before);
      int y = canvas.getHeight() / 2 + (int)Math.round((bed.getY() - before.getY()) / perPixel);
      event(MouseEvent.MOUSE_PRESSED, 1, x, y);
      event(MouseEvent.MOUSE_DRAGGED, 1, x + 40, y);
      event(MouseEvent.MOUSE_RELEASED, 1, x + 40, y);
      require(bed.getX() > 310, "Furniture drag failed after leaving pan");
      same(home.getCamera(), before);
      home.setSelectedItems(List.of());
    });
  }

  // Check the visible arrow ink against the same logical coordinates used for
  // dispatch. Event-only tests cannot detect a double-scaled display layer.
  private void checkArrowPositions(Path folder, String name) throws Exception {
    ScreenReview.nativeShot(canvas, name);
    var screen = javax.imageio.ImageIO.read(folder.resolve(name + "-native.png").toFile());
    double scale = canvas.getGraphicsConfiguration().getDefaultTransform().getScaleX();
    for (int[] point : new int[][] {{34, 100}, {166, 100}, {100, 34}, {100, 166}}) {
      int ink = 0;
      for (int y = -7; y <= 7; y++) {
        for (int x = -7; x <= 7; x++) {
          int rgb = screen.getRGB((int)((point[0] + x) * scale), (int)((point[1] + y) * scale));
          if ((rgb >> 16 & 255) < 120 && (rgb & 255) < 170) ink++;
        }
      }
      require(ink >= 4, name + " arrow off target at " + point[0] + ", " + point[1]);
    }
  }

  private void viewport(Path folder) throws Exception {
    ScreenReview.dir = Files.createDirectories(folder).toFile();
    var prefs = new DefaultUserPreferences();
    prefs.setNavigationPanelVisible(true);
    prefs.setEditingIn3DViewEnabled(true);
    home.addWall(new Wall(0, 0, 600, 0, 1, 250));
    home.setBasePlanLocked(true);
    // Keep an object selected so the first frame uses the direct Java 3D canvas.
    home.setSelectedItems(List.of(home.getWalls().iterator().next()));
    prefs.setDisplayQuality(UserPreferences.DisplayQuality.REFINE);
    SwingUtilities.invokeAndWait(() -> {
      controller = new com.eteks.sweethome3d.viewcontroller.HomeController(home, prefs, new SwingViewFactory())
          .getHomeController3D();
      frame = new JFrame("Arwana navigation test");
      pane = (HomeComponent3D)controller.getView();
      pane.setPreferredSize(new Dimension(800, 500));
      frame.setContentPane(pane);
      frame.pack();
      frame.setLocationRelativeTo(null);
      frame.setVisible(true);
    });
    try {
      Thread.sleep(1300);
      var field = HomeComponent3D.class.getDeclaredField("component3D");
      field.setAccessible(true);
      canvas = (Component)field.get(pane);
      checkArrowPositions(folder, "direct");
      SwingUtilities.invokeAndWait(() -> {
        prefs.setDisplayQuality(UserPreferences.DisplayQuality.ENHANCED);
        home.setSelectedItems(List.of());
      });
      var previewField = HomeComponent3D.class.getDeclaredField("preview");
      previewField.setAccessible(true);
      Object preview = previewField.get(pane);
      var overlay = preview.getClass().getDeclaredField("overlay");
      overlay.setAccessible(true);
      for (int i = 0; i < 80 && overlay.get(preview) == null; i++) Thread.sleep(100);
      require(overlay.get(preview) != null, "Enhanced HD preview never appeared");
      checkArrowPositions(folder, "aerial");
      SwingUtilities.invokeAndWait(() -> {
        Dimension original = frame.getSize();
        frame.setSize(original.width - 60, original.height - 40);
        frame.validate();
        try {
          require(overlay.get(preview) == null, "Stale preview stretched over resized canvas");
        } catch (IllegalAccessException ex) {
          throw new AssertionError(ex);
        }
        frame.setSize(original);
        frame.validate();
        turns(166, 100);
        controller.viewFromObserver();
        turns(162, 77);
        Camera eye = home.getCamera();
        float z = eye.getZ();
        event(MouseEvent.MOUSE_PRESSED, 2, 410, 210);
        event(MouseEvent.MOUSE_DRAGGED, 2, 450, 250);
        event(MouseEvent.MOUSE_RELEASED, 2, 450, 250);
        near(eye.getZ(), z + 20);
        wheel(-5);
        controller.viewFromTop();
        controller.viewPreset(Preset.FRONT);
        click(100, 34);
        require(AerialView.isParallel(home.getCamera()), "Disabled tilt left Front");
      });
      Thread.sleep(1200);
      ScreenReview.nativeShot(canvas, "front");
      SwingUtilities.invokeAndWait(() -> {
        int w = canvas.getWidth(), h = canvas.getHeight();
        Camera camera = home.getCamera();
        float[] a = pane.convertPixelLocationToVirtualWorld(w/2, h/2);
        float[] b = pane.convertPixelLocationToVirtualWorld(w/2+100, h/2);
        double expected = new AerialView(camera).offset(100, 0, w).x() * AerialView.distance(camera);
        System.out.println("Projected span " + (b[0]-a[0]) + " expected " + expected);
        near(b[0] - a[0], expected);
        require(pane.getClosestSelectableItemAt(w / 2, h / 2) instanceof Wall, "Flat picking missed the wall");
        Camera before = camera.clone();
        event(MouseEvent.MOUSE_PRESSED, 2, 400, 220);
        event(MouseEvent.MOUSE_DRAGGED, 2, 500, 220);
        event(MouseEvent.MOUSE_RELEASED, 2, 500, 220);
        near(camera.getX(), before.getX() - expected);
        controller.pan(-100, 0, w);
        same(camera, before);
        click(121, 209);
        event(MouseEvent.MOUSE_PRESSED, 1, 400, 220);
        event(MouseEvent.MOUSE_DRAGGED, 1, 500, 220);
        event(MouseEvent.MOUSE_RELEASED, 1, 500, 220);
        near(camera.getX(), before.getX() - expected);
        controller.pan(-100, 0, w);
        click(121, 209);
        click(166, 100);
        click(34, 100);
        require(!AerialView.isParallel(camera), "Arrow failed to restore perspective");
        double anchor = before.getX() + new AerialView(before).offset(75, 0, w).x() * (before.getY() - .5);
        wheel(-5, w/2 + 75, h/2);
        near(camera.getX(), (before.getX() + anchor) / 2);
        wheel(5, w/2 + 75, h/2);
        near(camera.getX(), before.getX());
        for (int i = 0; i < 10; i++) wheel(-.5);
        near(camera.getY() - .5, (before.getY() - .5) / 2);
        wheel(-100);
        near(camera.getY(), 4.5);
        wheel(-1);
        near(camera.getY(), 4.5);
        controller.moveCamera(100);
        near(camera.getY(), 4.5);
        wheel(1);
        require(camera.getY() > 4.5, "Stuck on wall");
      });
      SwingUtilities.invokeAndWait(() -> {
        controller.viewPreset(Preset.FRONT);
        controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
        controller.rotateCameraYaw(.1f);
        controller.rotateCameraYaw(-.1f);
        home.getEnvironment().setWallsAlpha(.6f);
      });
      Thread.sleep(400);
      SwingUtilities.invokeAndWait(() -> {
        wheel(-100);
        near(home.getCamera().getY(), 4);
        controller.viewPreset(Preset.TOP);
        click(100, 166);
        require(AerialView.isParallel(home.getCamera()), "Disabled tilt left Top");
        controller.fitHome(canvas.getWidth(), canvas.getHeight(), 0, 0);
        click(100, 100);
        require(AerialView.isParallel(home.getCamera()), "Cube click failed");
        click(100, 245);
        MenuElement[] path = MenuSelectionManager.defaultManager().getSelectedPath();
        require(path.length > 0 && path[0] instanceof JPopupMenu, "View menu did not open");
        JPopupMenu menu = (JPopupMenu)path[0];
        menu.setVisible(false);
        ((JMenuItem)menu.getComponent(0)).doClick(0);
        near(home.getCamera().getPitch(), 0);
        require(AerialView.isParallel(home.getCamera()), "Front menu choice failed");
        pane.requestFocusInWindow();
      });
      // Allow the heavyweight popup to return focus before beginning a new gesture.
      Thread.sleep(400);
      SwingUtilities.invokeAndWait(() -> event(MouseEvent.MOUSE_PRESSED, 1, 166, 100));
      Thread.sleep(650);
      SwingUtilities.invokeAndWait(() -> event(MouseEvent.MOUSE_RELEASED, 1, 166, 100));
      float stopped = home.getCamera().getYaw();
      require(stopped > Math.PI + Math.toRadians(5.5), "Hold did not repeat, yaw " + stopped);
      Thread.sleep(200);
      near(home.getCamera().getYaw(), stopped);
      checkWindow(prefs);
      checkEditing(prefs);
      SwingUtilities.invokeAndWait(this::checkCancellation);
      int mouseListeners = pane.getMouseListeners().length;
      int focusListeners = pane.getFocusListeners().length;
      // Re-create the canvas as when detaching the pane, using a short viewport.
      SwingUtilities.invokeAndWait(() -> {
        frame.setContentPane(new JPanel());
        frame.dispose();
        frame = new JFrame("Arwana detached navigation test");
        pane.setPreferredSize(new Dimension(690, 224));
        frame.setContentPane(pane);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
      });
      Thread.sleep(800);
      canvas = (Component)field.get(pane);
      SwingUtilities.invokeAndWait(() -> {
        require(pane.getMouseListeners().length == mouseListeners, "Reattachment duplicated mouse listeners");
        require(pane.getFocusListeners().length == focusListeners, "Reattachment duplicated focus listeners");
        turns(166, 100);
        click(286, 101);
        controller.rotateCameraPitch(-.9f);
      });
      Thread.sleep(600);
      ScreenReview.nativeShot(canvas, "compact");
      System.out.println("Viewport checks passed");
    } finally {
      SwingUtilities.invokeAndWait(frame::dispose);
    }
  }
}
