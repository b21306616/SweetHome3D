import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.HomeComponent3D;
import com.eteks.sweethome3d.swing.SwingViewFactory;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;
import java.awt.Dimension;
import java.awt.Component;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/** Matched captures. The example, catalog models and saved cameras on disk stay untouched. */
public final class BathroomViewTest {
  private static HomeTexture tile(UserPreferences prefs, String id, float scale) {
    CatalogTexture tile = prefs.getTexturesCatalog().getCategories().stream()
        .flatMap(c -> c.getTextures().stream()).filter(t -> id.equals(t.getId())).findFirst().orElseThrow();
    return new HomeTexture(tile, 0, scale, true);
  }

  static Home bathroom(UserPreferences prefs) throws Exception {
    String sample = prefs.getHomeExamples().stream()
        .map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/1BedroomApartmentWithRoundWall.xml")).findFirst().orElseThrow();
    Home home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(sample);
    var fixture = prefs.getFurnitureCatalog().getCategories().stream()
        .flatMap(c -> c.getFurniture().stream()).filter(p -> "SpaceMushrooms#xTNHuJ4e8zQEac0QuTYj".equals(p.getId()))
        .findFirst().orElseThrow();
    var original = home.getFurniture().stream()
        .filter(p -> "eTeks#shower".equals(p.getCatalogId())).findFirst().orElseThrow();
    var shower = new HomePieceOfFurniture(fixture);
    shower.setX(original.getX());
    shower.setY(original.getY() + 11);
    // The old shower shared its footprint with a bathtub. Keep sightlines clear
    // in the matched bathroom captures and leave the original example untouched.
    for (HomePieceOfFurniture piece : List.copyOf(home.getFurniture())) {
      if (piece.getX() > 140 && piece.getX() < 530 && piece.getY() > 315 && piece.getY() < 509) {
        if (piece == original || List.of("Bath", "Carpet", "Bookcase", "Pendant lamp", "Pipe").contains(piece.getName()))
          home.deletePieceOfFurniture(piece);
        else if (piece.getName().contains("cabinet")) piece.setColor(0xE4E1D9);
      }
    }
    home.addPieceOfFurniture(shower);
    var bath = home.getRooms().stream().filter(r -> "Bathroom".equals(r.getName())).findFirst().orElseThrow();
    bath.setFloorTexture(tile(prefs, "eTeks#stoneTiles", 1.3f));
    HomeTexture light = tile(prefs, "eTeks#wallBeigeTile", 1.8f);
    HomeTexture dark = tile(prefs, "eTeks#stone3Wall", 1.4f);
    for (Wall wall : home.getWalls()) {
      HomeTexture surface = wall.getYStart() < 320 && wall.getYEnd() < 320 ? dark : light;
      wall.setLeftSideTexture(surface);
      wall.setRightSideTexture(surface);
    }
    home.setSelectedItems(List.of());
    home.setCamera(home.getObserverCamera());
    home.getCamera().setX(445);
    home.getCamera().setY(480);
    home.getCamera().setZ(147);
    home.getCamera().setYaw(1.99f);
    home.getCamera().setPitch(.20f);
    home.getCamera().setFieldOfView(1.42f);
    return home;
  }

  // A simple close view of white curved edges against a dark wall. All
  // geometry is disposable and uses the app's own built-in catalog.
  private static Home basin(UserPreferences prefs) {
    Home home = new Home();
    Room room = new Room(new float[][] {{0, 0}, {210, 0}, {210, 240}, {0, 240}});
    room.setFloorColor(0xCDCAC5);
    home.addRoom(room);
    for (Wall wall : List.of(new Wall(-5, 0, 215, 0, 10, 250),
        new Wall(0, 0, 0, 240, 10, 250), new Wall(210, 0, 210, 240, 10, 250))) {
      wall.setLeftSideColor(0x08477A);
      wall.setRightSideColor(0x08477A);
      home.addWall(wall);
    }
    for (String id : List.of("eTeks#washbasinWithCabinet", "eTeks#shower")) {
      var item = prefs.getFurnitureCatalog().getCategories().stream().flatMap(c -> c.getFurniture().stream())
          .filter(p -> id.equals(p.getId())).findFirst().orElseThrow();
      var piece = new HomePieceOfFurniture(item);
      piece.setX(id.endsWith("shower") ? 45 : 139);
      piece.setY(5 + piece.getDepth() / 2);
      home.addPieceOfFurniture(piece);
    }
    home.setCamera(home.getObserverCamera());
    Camera camera = home.getCamera();
    camera.setX(76);
    camera.setY(143);
    camera.setZ(138);
    camera.setYaw((float)Math.PI + .39f);
    camera.setPitch(.43f);
    camera.setFieldOfView(1.27f);
    return home;
  }

  // Keep the camera fixed through both Cycles passes, then move it and check
  // that the HD view is available before the next event in Virtual visit.
  private static void refine(HomeComponent3D pane, UserPreferences prefs, Home home) throws Exception {
    var field = HomeComponent3D.class.getDeclaredField("preview");
    field.setAccessible(true);
    Object preview = field.get(pane);
    var canvasField = preview.getClass().getDeclaredField("canvas");
    canvasField.setAccessible(true);
    Component canvas = (Component)canvasField.get(preview);
    var scale = canvas.getGraphicsConfiguration().getDefaultTransform();
    int w = (int)Math.round(canvas.getWidth() * scale.getScaleX());
    int h = (int)Math.round(canvas.getHeight() * scale.getScaleY());
    ScreenReview.nativeShot(canvas, "hd");
    var overlay = preview.getClass().getDeclaredField("overlay");
    overlay.setAccessible(true);
    long start = System.nanoTime();
    SwingUtilities.invokeAndWait(() -> prefs.setDisplayQuality(UserPreferences.DisplayQuality.PHOTOREALISTIC));
    BufferedImage last = null;
    for (String phase : List.of("preview", "maximum")) {
      BufferedImage image;
      do {
        if (System.nanoTime() - start > 900_000_000_000L) throw new AssertionError("Timed out at " + phase);
        Thread.sleep(50);
        image = LiveDetailTest.completedImage(overlay.get(preview));
      } while (image == null || image == last);
      last = image;
      System.out.printf(java.util.Locale.ROOT, "%s %dx%d after %.2f s%n",
          phase, image.getWidth(), image.getHeight(), (System.nanoTime() - start) / 1e9);
      if (image.getWidth() != w || image.getHeight() != h) throw new AssertionError("Wrong render size");
      ScreenReview.nativeShot(canvas, "visit-" + phase);
      var file = ScreenReview.dir.toPath().resolve("visit-" + phase + "-native.png");
      ImageIO.write(image, "png", ScreenReview.dir.toPath().resolve(phase + "-source.png").toFile());
      LiveDetailTest.compare(image, ImageIO.read(file.toFile()), null, null, 3);
    }
    SwingUtilities.invokeAndWait(() -> home.getCamera().setYaw(home.getCamera().getYaw() + .05f));
    if (overlay.get(preview) != null) throw new AssertionError("Stale Virtual visit frame");
    SwingUtilities.invokeAndWait(() -> prefs.setDisplayQuality(UserPreferences.DisplayQuality.HD));
  }

  public static void main(String[] args) {
    try {
      ScreenReview.dir = Files.createDirectories(Path.of(args[0])).toFile();
      var prefs = new DefaultUserPreferences();
      prefs.setNavigationPanelVisible(false);
      boolean compare = args[1].equals("PHOTOREALISTIC");
      prefs.setDisplayQuality(UserPreferences.DisplayQuality.valueOf(compare ? "HD" : args[1]));
      Home home = args.length > 4 && args[4].equals("--basin") ? basin(prefs) : bathroom(prefs);
      var window = new JFrame("Arwana bathroom quality");
      SwingUtilities.invokeAndWait(() -> {
        var controller = new HomeController3D(home, prefs, new SwingViewFactory(), null, null);
        var pane = new HomeComponent3D(home, prefs, controller);
        Dimension size = new Dimension(800, 500);
        if (args.length >= 4) {
          var tx = window.getGraphicsConfiguration().getDefaultTransform();
          size.setSize(Math.round(Integer.parseInt(args[2]) / tx.getScaleX()) + 4,
              Math.round(Integer.parseInt(args[3]) / tx.getScaleY()) + 4);
          window.setUndecorated(true);
        }
        pane.setPreferredSize(size);
        window.setContentPane(pane);
        window.setAlwaysOnTop(true);
        window.pack();
        window.setVisible(true);
      });
      var pane = window.getContentPane();
      Thread.sleep(4000);
      ScreenReview.nativeShot(pane, "visit");
      if (compare) refine((HomeComponent3D)pane, prefs, home);
      SwingUtilities.invokeAndWait(() -> {
        Camera camera = home.getTopCamera();
        home.setCamera(camera);
        camera.setX(335);
        camera.setY(412);
        camera.setZ(740);
        camera.setYaw((float)Math.PI);
        camera.setPitch((float)Math.PI / 2);
        camera.setFieldOfView(.78f);
      });
      Thread.sleep(1100);
      ScreenReview.nativeShot(pane, "aerial");
      SwingUtilities.invokeAndWait(window::dispose);
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }
}
