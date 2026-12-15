import java.awt.image.BufferedImage;
import java.net.URL;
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
      checkHome();
      checkRenderer(false);
      checkRenderer(true);
      System.out.println("Desktop checks passed.");
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }

  private static void checkHome() throws Exception {
    URL base = URLTools.toURL("jar:file:/a%20b.zip!/models/room.obj");
    check(URLTools.toURL(base, "../images/a b%23.png").toString()
        .equals("jar:file:/a%20b.zip!/images/a%20b%23.png"), "Archive URL resolution");
    DefaultUserPreferences prefs = new DefaultUserPreferences();
    check(prefs.getFurnitureCatalog().getCategoriesCount() > 0, "Furniture catalog");
    check(prefs.getTexturesCatalog().getCategoriesCount() > 0, "Texture catalog");
    HomeFileRecorder recorder = new HomeFileRecorder(1);
    Home home = recorder.readHome("test/com/eteks/sweethome3d/junit/resources/home1.sh3d");
    home.addWall(new Wall(0, 0, 300, 0, 10, 250));
    home.addPieceOfFurniture(new HomePieceOfFurniture(
        prefs.getFurnitureCatalog().getCategory(0).getPieceOfFurniture(0)));
    Path file = Files.createTempFile(Path.of("out/desktop"), "Home # ", ".sh3d");
    try {
      recorder.writeHome(home, file.toString());
      Home copy = recorder.readHome(file.toString());
      check(home.getFurniture().size() == copy.getFurniture().size(), "Furniture round trip");
      check(home.getWalls().size() == copy.getWalls().size(), "Wall round trip");
    } finally {
      Files.deleteIfExists(file);
    }
    System.out.println("Catalogs, archived paths and home round trip passed.");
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
