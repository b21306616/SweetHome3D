import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.model.Wall;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.viewcontroller.HomeController;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.FutureTask;
import javax.swing.*;

/** Real editor and Cycles, with an initial missing renderer and a disposable home. */
public final class PreviewHeaderTest {
  private static JLabel status;
  private static JButton retry;
  private static HomeController controller;
  private static HomeComponent3D view;

  private static void findControls(Container container) {
    for (Component c : container.getComponents()) {
      if ("previewStatus".equals(c.getName())) status = (JLabel)c;
      if ("retryPreview".equals(c.getName())) retry = (JButton)c;
      if (c instanceof Container child) findControls(child);
    }
  }

  private static void await(String text, boolean button) throws Exception {
    await(text, button, "");
  }

  private static void await(String text, boolean button, String detail) throws Exception {
    for (int i = 0; i < 6000; i++) {
      var check = new FutureTask<Boolean>(() -> retry.isShowing() == button
          && (text == null ? !status.isShowing() : status.isShowing() && status.getText().startsWith(text)
              && status.getText().matches(".*" + detail + ".*")));
      SwingUtilities.invokeAndWait(check);
      if (check.get()) return;
      Thread.sleep(50);
    }
    throw new AssertionError("Expected " + text + ", got " + status.getText());
  }

  public static void main(String[] args) {
    try {
      Locale.setDefault(Locale.ENGLISH);
      StudioTheme.install();
      ScreenReview.dir = Files.createDirectories(Path.of(args[0])).toFile();
      var prefs = new DefaultUserPreferences() {
        @Override public void write() { }
      };
      boolean detailed = args.length > 1 && "--bathroom".equals(args[1]);
      var home = detailed ? BathroomViewTest.bathroom(prefs) : new Home();
      if (!detailed) home.addWall(new Wall(0, 0, 300, 0, 12, 240));
      var wall = home.getWalls().iterator().next();
      String key = "arwana.cycles.executable";
      String engine = System.setProperty(key, "missing-preview-runtime.exe");
      SwingUtilities.invokeAndWait(() -> {
        controller = new HomeController(home, prefs, new SwingViewFactory(), new FileContentManager(prefs));
        JFrame window = new JFrame("3D view preview check");
        window.setContentPane((HomePane)controller.getView());
        window.setSize(980, 650);
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        view = (HomeComponent3D)controller.getHomeController3D().getView();
        findControls(window);
        status.addPropertyChangeListener("text", e -> System.out.println("Header " + e.getNewValue()));
      });
      await(null, false);
      SwingUtilities.invokeAndWait(() -> {
        home.setSelectedItems(List.of(wall));
        prefs.setDisplayQuality(DisplayQuality.PHOTOREALISTIC);
      });
      await("Clear selection", false);
      SwingUtilities.invokeAndWait(() -> home.setSelectedItems(List.of()));
      await("Preview unavailable", true);
      ScreenReview.nativeShot(status.getParent().getParent(), "error");
      SwingUtilities.invokeAndWait(() -> controller.detachView(view));
      if (detailed) {
        SwingUtilities.invokeAndWait(() -> {
          var detached = SwingUtilities.getWindowAncestor(view);
          detached.setSize(850, 380);
          detached.setLocationRelativeTo(null);
        });
      }
      await("Preview unavailable", true);
      if (SwingUtilities.getWindowAncestor(view) != SwingUtilities.getWindowAncestor(retry))
        throw new AssertionError("Missing detached retry");
      if (engine == null) System.clearProperty(key);
      else System.setProperty(key, engine);
      SwingUtilities.invokeAndWait(() -> retry.doClick(0));
      await("Preparing", false);
      ScreenReview.nativeShot(status.getParent().getParent(), "preparing");
      if (detailed) {
        await("Rendering preview", false, "[1-9][0-9]?%");
        ScreenReview.nativeShot(status.getParent().getParent(), "preview");
        await("Refining details", false, " left");
        SwingUtilities.invokeAndWait(() -> home.getCamera().setYaw(home.getCamera().getYaw() + .05f));
        await(null, false);
        await("Preparing", false);
        await("Refining details", false, "[1-9][0-9]% .* left");
      } else {
        await("Refining", false);
      }
      ScreenReview.nativeShot(status.getParent().getParent(), "refining");
      await("Maximum quality", false, "100%");
      ScreenReview.nativeShot(status.getParent().getParent(), "maximum");
      await(null, false);
      ScreenReview.nativeShot(status.getParent().getParent(), "complete");
      SwingUtilities.invokeAndWait(() -> {
        prefs.setDisplayQuality(DisplayQuality.HD);
        controller.attachView(view);
      });
      await(null, false);
      // Let the reattached canvas finish creating its graphics context before
      // shutting down Java 3D. Otherwise context creation can race JVM shutdown.
      Thread.sleep(900);
      SwingUtilities.invokeAndWait(() -> {
        if (!view.isShowing() || SwingUtilities.getWindowAncestor(view) != SwingUtilities.getWindowAncestor(status))
          throw new AssertionError("Header not reattached");
        SwingUtilities.getWindowAncestor(view).dispose();
      });
      System.out.println("Preview header, selection, failure, detach, Retry and maximum quality passed");
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
