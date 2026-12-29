import java.awt.image.BufferedImage;
import java.net.URL;
import com.eteks.sweethome3d.model.CatalogLight;
import com.eteks.sweethome3d.model.LightSource;
import com.eteks.sweethome3d.model.Transformation;
import com.eteks.sweethome3d.viewcontroller.AbstractPhotoController;
import com.eteks.sweethome3d.viewcontroller.PhotoController;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;
import com.eteks.sweethome3d.viewcontroller.VideoController;
import java.util.List;
import com.eteks.sweethome3d.model.ObjectProperty;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.j3d.AbstractPhotoRenderer;
import com.eteks.sweethome3d.j3d.PhotoRenderer;
import com.eteks.sweethome3d.j3d.YafarayRenderer;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomePieceOfFurniture;
import com.eteks.sweethome3d.model.Wall;
import com.eteks.sweethome3d.tools.URLTools;

/** Standalone checks against the resources and native code shipped in the executable JAR. */
public class DesktopTest {
  public static void main(String[] args) {
    try {
      BrandingTest.checkPackage();
      checkProperties();
      checkRenderDefaults();
      com.eteks.sweethome3d.j3d.SceneFidelityTest.checkLightPosition();
      com.eteks.sweethome3d.j3d.SceneFidelityTest.checkMeshIndices();
      checkStoredLevels();
      NavigationTest.check();
      VisitorTest.check();
      com.eteks.sweethome3d.swing.VisitorModelTest.check();
      com.eteks.sweethome3d.ActivationTest.check();
      checkNotifications();
      com.eteks.sweethome3d.swing.MediaOutputTest.check();
      LibraryTest.check();
      CatalogTest.check();
      checkHome();
      ExampleTest.check();
      checkRenderer(false);
      checkRenderer(true);
      System.out.println("Desktop checks passed.");
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static void checkStoredLevels() throws Exception {
    var home = new Home();
    var lower = new com.eteks.sweethome3d.model.Level("Ground", 0, 12, 250);
    var upper = new com.eteks.sweethome3d.model.Level("Upper", 262, 12, 250);
    home.addLevel(lower);
    home.addLevel(upper);
    var controller = new HomeController3D(home, new DefaultUserPreferences(), null, null, null);
    home.setSelectedLevel(upper);
    home.setSelectedLevel(lower);
    controller.viewFromObserver();
    controller.storeCamera("Ground view");
    var groundView = home.getStoredCameras().getFirst();
    check(lower.getId().equals(HomeController3D.viewLevel(home, groundView, null)), "Missing stored floor");
    home.setSelectedLevel(upper);
    controller.goToCamera(groundView);
    check(home.getSelectedLevel() == lower && !upper.isVisible(), "Wrong floor after restoring view");
    var snapshot = home.clone();
    HomeController3D.displayViewLevel(snapshot, "*");
    check(snapshot.getLevels().getLast().isVisible() && !upper.isVisible(), "Snapshot changed editor");
    HomeController3D.displayViewLevel(snapshot, HomeController3D.viewLevel(snapshot, groundView, null));
    check(!snapshot.getLevels().getLast().isVisible(), "Batch leaked floor visibility");
    check(HomeController3D.viewLevel(snapshot, home.getTopCamera(), "legacy").equals("legacy"),
        "Legacy viewpoint overrode visible floors");
    controller.viewFromTop();
    controller.viewPreset(com.eteks.sweethome3d.viewcontroller.AerialView.Preset.TOP);
    controller.storeCamera("Ground plan");
    var plan = home.getStoredCameras().getFirst();
    home.setSelectedLevel(upper);
    controller.rotateCameraYaw(.25f);
    controller.goToCamera(plan);
    check(home.getSelectedLevel() == lower && !upper.isVisible()
        && com.eteks.sweethome3d.viewcontroller.AerialView.isParallel(home.getCamera()),
        "Restoring the flat view lost its floor or projection");
  }

  private static void checkRenderDefaults() throws Exception {
    var folder = java.nio.file.Files.createTempDirectory("render-preferences").toFile();
    var profile = new com.eteks.sweethome3d.io.FileUserPreferences(folder, new java.io.File[] {folder});
    var modes = com.eteks.sweethome3d.model.UserPreferences.DisplayQuality.values();
    check(modes.length == 2 && profile.getDisplayQuality().name().equals("HD"), "Missing HD default");
    for (var key : java.util.List.of("ADAPTIVE", "ENHANCED", "REFINE", "LIVE_SMOOTH", "LIVE_DETAIL",
                                    "unknown", "HD", "PHOTOREALISTIC")) {
      var saved = new java.util.Properties();
      saved.setProperty("displayQuality", key);
      try (var out = java.nio.file.Files.newOutputStream(folder.toPath().resolve("preferences.xml"))) {
        saved.storeToXML(out, "test");
      }
      var migrated = new com.eteks.sweethome3d.io.FileUserPreferences(folder, new java.io.File[] {folder});
      boolean realistic = java.util.Set.of("REFINE", "LIVE_SMOOTH", "LIVE_DETAIL", "PHOTOREALISTIC").contains(key);
      check(migrated.getDisplayQuality().name().equals(realistic ? "PHOTOREALISTIC" : "HD"), "Migration " + key);
    }
    var legacy = new Home();
    legacy.getEnvironment().setPhotoQuality(0);
    legacy.getEnvironment().setVideoQuality(1);
    var still = new PhotoController(legacy, profile, null, null, null);
    var batch = new com.eteks.sweethome3d.viewcontroller.PhotosController(legacy, profile, null, null, null);
    var film = new VideoController(legacy, profile, null, null);
    check(still.getQuality() == 3 && film.getQuality() == 3 && batch.getQuality() == 3,
        "Legacy draft settings overrode new defaults");
    var notifications = new java.util.ArrayList<Object>();
    batch.addPropertyChangeListener(AbstractPhotoController.Property.QUALITY, e -> notifications.add(e.getNewValue()));
    still.setQuality(2);
    film.setQuality(0);
    check(batch.getQuality() == 2 && notifications.equals(List.of(2)), "Photo dialogs out of sync");
    check(legacy.getEnvironment().getPhotoQuality() == 0 && legacy.getEnvironment().getVideoQuality() == 1,
        "Changing output preferences changed the home");
    profile.setDisplayQuality(modes[1]);
    profile.write();
    var reopened = new com.eteks.sweethome3d.io.FileUserPreferences(folder, new java.io.File[] {folder});
    check(reopened.getDisplayQuality() == modes[1], "Lost Photorealistic setting");
    var home = new Home();
    check(new PhotoController(home, reopened, null, null, null).getQuality() == 2
        && new VideoController(home, reopened, null, null).getQuality() == 0,
        "Export preferences lost after restart or switching homes");
    com.eteks.sweethome3d.swing.PreviewPolicyTest.check();
    var env = home.getEnvironment();
    int before = env.getPhotoWidth(), videoWidth = env.getVideoWidth();
    var prefs = new DefaultUserPreferences();
    var photo = new PhotoController(home, prefs, null, null, null);
    var video = new VideoController(home, prefs, null, null);
    check(photo.getWidth() >= 1920 && video.getHeight() >= 720, "Low default export resolution");
    check(env.getPhotoWidth() == before && env.getVideoWidth() == videoWidth, "Changed settings on open");
    check(AbstractPhotoRenderer.engine(null).endsWith(".CyclesRenderer"), "Incorrect default engine");
    check(photo.getRenderer() == null && home.getCamera().getRenderer() == null, "Opening changed the camera");
    video.setWidth(320);
    video.setAspectRatio(com.eteks.sweethome3d.model.AspectRatio.RATIO_4_3);
    check(new VideoController(home, prefs, null, null).getWidth() == 320, "Lost manual video size");
    var cam = home.getCamera().clone();
    cam.setRenderer(YafarayRenderer.class.getName());
    cam.setTime(cam.getTime() + 60000);
    long time = home.getCamera().getTime();
    env.setVideoCameraPath(java.util.List.of(cam));
    var recorded = new VideoController(home, prefs, null, null);
    check(recorded.getRenderer().equals(cam.getRenderer()) && home.getCamera().getTime() == time,
        "Wrong recorded renderer or changed camera time");
    try {
      AbstractPhotoRenderer.createInstance("missing.engine", home, null, AbstractPhotoRenderer.Quality.HIGH);
      throw new AssertionError("Silently substituted an unavailable renderer");
    } catch (java.io.IOException expected) { }
    System.out.println("Preview preferences, Auto, manual size and camera precedence passed.");
  }

  private static void checkProperties() {
    for (int mask = 0; mask < 8; mask++) {
      boolean show = (mask & 1) != 0;
      boolean edit = (mask & 2) != 0;
      boolean export = (mask & 4) != 0;
      for (var property : List.of(
          new ObjectProperty("stock", ObjectProperty.Type.STRING, show, edit, export),
          ObjectProperty.fromDescription("stock:STRING displayable=" + show + " modifiable=" + edit
              + " exportable=" + export + " displayedName=Stock code"))) {
        check(property.isDisplayable() == show && property.isModifiable() == edit
            && property.isExportable() == export, "Property flags " + mask);
      }
    }
    for (String malformed : List.of(" ", ":STRING", " :STRING")) {
      try {
        ObjectProperty.fromDescription(malformed);
        throw new AssertionError("Accepted unnamed property");
      } catch (IllegalArgumentException expected) {
        // The application reports malformed custom column settings and continues.
      }
    }
    var home = new Home();
    var stock = new ObjectProperty("stock");
    var notes = new ObjectProperty("notes");
    home.setFurnitureSortedPropertyName("NAME");
    home.setFurnitureAdditionalProperties(List.of(stock));
    check("NAME".equals(home.getFurnitureSortedPropertyName()), "Lost standard sort");
    home.setFurnitureSortedPropertyName("stock");
    home.setFurnitureVisiblePropertyNames(List.of("NAME", "stock"));
    home.setFurnitureAdditionalProperties(List.of(stock, notes));
    check("stock".equals(home.getFurnitureSortedPropertyName()), "Lost custom sort");
    home.setFurnitureAdditionalProperties(List.of(notes));
    check(home.getFurnitureSortedPropertyName() == null
        && home.getFurnitureVisiblePropertyNames().equals(List.of("NAME")), "Removed custom column");
    System.out.println("Property flags and sort preservation passed.");
  }

  private static void checkNotifications() {
    var home = new Home();
    var events = new java.util.ArrayList<String>();
    var light = new CatalogLight("lamp", "Lamp", null, null, null, null, 15, 20, 30, 0, true,
        new LightSource[0], null, null, true, false, false, null, null);
    check(!light.isDeformable() && !light.isTexturable(), "Light editing restrictions");
    var piece = new HomePieceOfFurniture(light);
    piece.addPropertyChangeListener(event -> events.add(event.getPropertyName()));
    piece.setModelTransformations(new Transformation[] {new Transformation("hinge", new float[3][4])});
    piece.setModelTransformations(new Transformation[0]);
    piece.setModelTransformations(new Transformation[0]);
    check(events.equals(List.of("MODEL_TRANSFORMATIONS", "MODEL_TRANSFORMATIONS")), "Transform events " + events);
    events.clear();
    var prefs = new DefaultUserPreferences();
    var video = new VideoController(home, prefs, null, null);
    var photo = new PhotoController(home, prefs, null, null, null);
    java.beans.PropertyChangeListener listener = e -> events.add(e.getPropertyName() + "=" + e.getNewValue());
    video.addPropertyChangeListener(VideoController.Property.FRAME_RATE, listener);
    video.addPropertyChangeListener(VideoController.Property.QUALITY, listener);
    photo.addPropertyChangeListener(AbstractPhotoController.Property.QUALITY, listener);
    int rate = video.getFrameRate() == 25 ? 30 : 25;
    video.setFrameRate(rate);
    check(events.equals(List.of("FRAME_RATE=" + rate)) && home.getEnvironment().getVideoFrameRate() == rate,
        "Frame-rate event " + events);
    video.setSpeed(0);
    video.setFrameRate(0);
    check(video.getSpeed() > 0 && video.getFrameRate() > 0, "Invalid video timing");
    video.setQuality(1);
    photo.setQuality(1);
    events.clear();
    video.setQuality(20);
    video.setQuality(30);
    photo.setQuality(-2);
    check(events.equals(List.of("QUALITY=3", "QUALITY=0")), "Clamped quality events " + events);
    System.out.println("Light flags, model transformations, frame rate and render quality passed.");
  }

  private static void checkHome() throws Exception {
    URL base = URLTools.toURL("jar:file:/a%20b.zip!/models/room.obj");
    check(URLTools.toURL(base, "../images/a b%23.png").toString()
        .equals("jar:file:/a%20b.zip!/images/a%20b%23.png"), "Archive URL resolution");
    DefaultUserPreferences prefs = new DefaultUserPreferences();
    check(prefs.getFurnitureCatalog().getCategoriesCount() > 0, "Furniture catalog");
    check(prefs.getTexturesCatalog().getCategoriesCount() > 0, "Texture catalog");
    for (String fixture : List.of("home1.sh3d", "holes.sh3d")) {
      checkHomeRoundTrip(prefs, fixture);
    }
    System.out.println("Catalogs and archived paths passed.");
  }

  private static void checkHomeRoundTrip(DefaultUserPreferences prefs, String fixture) throws Exception {
    HomeFileRecorder recorder = new HomeFileRecorder(1);
    Home home = recorder.readHome("test/com/eteks/sweethome3d/junit/resources/" + fixture);
    home.addWall(new Wall(0, 0, 300, 0, 10, 250));
    home.addPieceOfFurniture(new HomePieceOfFurniture(
        prefs.getFurnitureCatalog().getCategory(0).getPieceOfFurniture(0)));
    Path file = Files.createTempFile(Path.of("out/desktop"), "Home # ", ".sh3d");
    try {
      recorder.writeHome(home, file.toString());
      Home copy = recorder.readHome(file.toString());
      check(home.getFurniture().size() == copy.getFurniture().size(), fixture + " furniture round trip");
      check(home.getWalls().size() == copy.getWalls().size(), fixture + " wall round trip");
    } finally {
      Files.deleteIfExists(file);
    }
    System.out.println(fixture + " opened, edited, saved and reopened.");
  }

  private static void checkRenderer(boolean yafaray) throws Exception {
    Home home = new Home();
    home.addWall(new Wall(0, 0, 300, 0, 10, 250));
    for (int pass = 0; pass < 2; pass++) {
      AbstractPhotoRenderer renderer = yafaray
          ? new YafarayRenderer(home, null, AbstractPhotoRenderer.Quality.LOW)
          : new PhotoRenderer(home, AbstractPhotoRenderer.Quality.LOW);
      check(renderer.isAvailable(), renderer.getName() + " unavailable");
      try {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        renderer.render(image, home.getCamera(), null);
        check(java.util.Arrays.stream(image.getRGB(0, 0, 64, 48, null, 0, 64))
            .distinct().limit(2).count() == 2, renderer.getName() + " blank image");
        renderer.render(image, home.getCamera(), null);
        if (pass == 0) {
          FutureTask<Void> render = new FutureTask<>(() -> {
            renderer.render(new BufferedImage(1024, 768, BufferedImage.TYPE_INT_RGB), home.getCamera(), null);
            return null;
          });
          Thread worker = new Thread(render, "Cancellation test");
          worker.start();
          Thread.sleep(100);
          renderer.stop();
          render.get(30, TimeUnit.SECONDS);
        }
      } finally {
        renderer.dispose();
        renderer.dispose();
        renderer.stop();
        check(!Thread.currentThread().isInterrupted(), "stop() interrupted an idle caller");
      }
      System.out.println(renderer.getName() + " pass " + (pass + 1));
    }
  }

  private static void check(boolean ok, String description) {
    if (!ok) throw new AssertionError(description);
  }
}
