import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.HomeController;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import javax.media.j3d.Canvas3D;
import javax.swing.*;

/** Opt-in Windows desktop test. Sample the actual canvas while input is in progress. */
public final class ViewportMotionTest {
  private enum Gesture { ROTATE, ZOOM, PAN, HEIGHT, WIDTH, RESTORE }

  private final DefaultUserPreferences prefs = new DefaultUserPreferences() {
    public void write() { }
  };
  private final Path folder;
  private final Home home;
  private JFrame frame;
  private JSplitPane vertical, horizontal;
  private Canvas3D canvas;
  private Robot robot;
  private volatile int updates;
  private int left, top;

  private ViewportMotionTest(Path folder) throws Exception {
    this.folder = Files.createDirectories(folder);
    prefs.setNavigationPanelVisible(true);
    prefs.setEditingIn3DViewEnabled(false);
    String sample = prefs.getHomeExamples().stream()
        .map(example -> ((URLContent)example.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/2BedroomApartmentWithBowWindow.xml")).findFirst().orElseThrow();
    home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(sample);
    home.setCamera(home.getTopCamera());
    home.setSelectedItems(List.of());
  }

  private void open() {
    HomeController controller = new HomeController(home, prefs, new SwingViewFactory(), new FileContentManager(prefs));
    frame = new JFrame("Arwana 3D motion test");
    HomePane rootPane = (HomePane)controller.getView();
    verifyMenu(rootPane.getJMenuBar());
    frame.setContentPane(rootPane);
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    frame.setSize(Math.min(screen.width, 1200), Math.min(screen.height, 810));
    frame.setLocationRelativeTo(null);
    frame.setAlwaysOnTop(true);
    frame.setVisible(true);
    Component pane = (Component)controller.getHomeController3D().getView();
    vertical = (JSplitPane)SwingUtilities.getAncestorOfClass(JSplitPane.class, pane);
    horizontal = (JSplitPane)SwingUtilities.getAncestorOfClass(JSplitPane.class, vertical);
    left = horizontal.getWidth() / 4;
    top = vertical.getHeight() / 3;
    horizontal.setDividerLocation(left);
    vertical.setDividerLocation(top);
    frame.validate();
  }

  private void verifyMenu(JMenuBar bar) {
    for (int i = 0; i < bar.getMenuCount(); i++) {
      JMenu parent = bar.getMenu(i);
      if (parent == null) continue;
      for (Component child : parent.getMenuComponents()) {
        if (child instanceof JMenu menu && "displayQuality".equals(menu.getName())) {
          if (menu.getItemCount() != 2 || !"HD".equals(menu.getItem(0).getName())
              || !"PHOTOREALISTIC".equals(menu.getItem(1).getName()) || !menu.getItem(0).isSelected())
            throw new AssertionError("Incorrect display choices");
          menu.getItem(1).doClick(0);
          if (prefs.getDisplayQuality() != DisplayQuality.PHOTOREALISTIC || menu.getItem(0).isSelected())
            throw new AssertionError("Could not select Photorealistic");
          menu.getItem(0).doClick(0);
          if (prefs.getDisplayQuality() != DisplayQuality.HD) throw new AssertionError("Could not select HD");
          System.out.println("Quality menu: " + menu.getItem(0).getText() + ", " + menu.getItem(1).getText());
          return;
        }
      }
    }
    throw new AssertionError("Display quality menu missing");
  }

  private void attach() {
    canvas = findCanvas(vertical);
    if (canvas == null) throw new AssertionError("Missing 3D canvas");
    Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
      if (e.getSource() == canvas && e.getID() == PaintEvent.UPDATE) updates++;
    }, AWTEvent.PAINT_EVENT_MASK);
  }

  private static Canvas3D findCanvas(Container parent) {
    for (Component child : parent.getComponents()) {
      if (child instanceof Canvas3D surface) return surface;
      if (child instanceof Container nested) {
        Canvas3D result = findCanvas(nested);
        if (result != null) return result;
      }
    }
    return null;
  }

  private void drag(int id, int button, int x, int y) {
    canvas.dispatchEvent(new MouseEvent(canvas, id, System.currentTimeMillis(),
        id == MouseEvent.MOUSE_RELEASED ? 0 : MouseEvent.getMaskForButton(button),
        x, y, 1, false, id == MouseEvent.MOUSE_DRAGGED ? MouseEvent.NOBUTTON : button));
  }

  private void input(Gesture gesture, int i, int steps) {
    double fraction = (double)i / steps;
    int x = canvas.getWidth() / 2, y = canvas.getHeight() / 2;
    switch (gesture) {
      case ROTATE, PAN -> {
        int button = gesture == Gesture.ROTATE ? 1 : 2;
        if (i == 0) drag(MouseEvent.MOUSE_PRESSED, button, x, y);
        int dx = (int)Math.round(Math.sin(2 * Math.PI * fraction) * (button == 1 ? 140 : 65));
        int dy = (int)Math.round(Math.sin(Math.PI * fraction) * 44);
        drag(MouseEvent.MOUSE_DRAGGED, button, x + dx, y + dy);
        if (i == steps) drag(MouseEvent.MOUSE_RELEASED, button, x, y);
      }
      case ZOOM -> {
        if (i == 0) return;
        canvas.dispatchEvent(new MouseWheelEvent(canvas, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(),
            0, x, y, 0, 0, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, 0, i <= steps / 2 ? -.15 : .15));
      }
      case HEIGHT -> vertical.setDividerLocation((int)(top * (1 - fraction)));
      case WIDTH -> horizontal.setDividerLocation((int)(left * (1 - fraction)));
      case RESTORE -> {
        horizontal.setDividerLocation((int)(left * fraction));
        vertical.setDividerLocation((int)(top * fraction));
      }
    }
    frame.validate();
  }

  // Check the room separately so controls cannot hide a missing scene.
  private static long fingerprint(BufferedImage image, Rectangle region) {
    int min = 255, max = 0;
    long hash = 1;
    for (int y = region.y; y < region.y + region.height; y += 4) {
      for (int x = region.x; x < region.x + region.width; x += 4) {
        int green = image.getRGB(x, y) >> 8 & 255;
        min = Math.min(min, green);
        max = Math.max(max, green);
        hash = hash * 31 + green;
      }
    }
    return max - min < 32 ? 0 : hash;
  }

  private static long scene(BufferedImage shot) {
    int w = shot.getWidth(), h = shot.getHeight();
    // In Virtual visit a flat wall can fill the center with one color.
    // Include the rest of the room but leave both navigation overlays out.
    int left = w >= 650 ? 220 : w / 3;
    int right = w >= 650 ? w - 100 : 2 * w / 3;
    return fingerprint(shot, new Rectangle(left, 8, right - left, h - 16));
  }

  private static boolean panelVisible(BufferedImage shot) {
    return fingerprint(shot, new Rectangle(10, 10, 180, 180)) != 0;
  }

  // First compilation of the Java 3D scene can take several seconds. Start
  // input only once a complete, visible home exists, then count every sample.
  private void awaitHome() throws Exception {
    Rectangle bounds = new Rectangle();
    for (int i = 0; i < 300; i++) {
      Thread.sleep(100);
      SwingUtilities.invokeAndWait(() -> {
        if (canvas.isShowing()) bounds.setBounds(new Rectangle(canvas.getLocationOnScreen(), canvas.getSize()));
      });
      if (bounds.width < 600 || bounds.height < 200) continue;
      BufferedImage shot = robot.createScreenCapture(bounds);
      if (scene(shot) != 0 && panelVisible(shot)) {
        System.out.printf("Home visible at %dx%d after %d checks%n", bounds.width, bounds.height, i + 1);
        return;
      }
    }
    throw new AssertionError("No complete scene before first gesture");
  }

  // The model preview uses the same canvas implementation. Cover and uncover
  // the home with it to check that a native expose still triggers a redraw.
  private void checkExposure() throws Exception {
    var model = prefs.getFurnitureCatalog().getCategories().stream()
        .flatMap(category -> category.getFurniture().stream())
        .filter(piece -> "eTeks#bed140x190".equals(piece.getId())).findFirst().orElseThrow();
    Rectangle bounds = new Rectangle();
    var dialog = new java.util.concurrent.FutureTask<JDialog>(() -> {
      var preview = new ModelPreviewComponent();
      preview.setModel(model.getModel());
      JDialog window = new JDialog(frame, "Model preview");
      window.setContentPane(preview);
      window.setSize(360, 310);
      window.setLocationRelativeTo(canvas);
      window.setVisible(true);
      bounds.setBounds(new Rectangle(preview.getLocationOnScreen(), preview.getSize()));
      return window;
    });
    SwingUtilities.invokeAndWait(dialog);
    JDialog window = dialog.get();
    try {
      Thread.sleep(900);
      BufferedImage modelShot = robot.createScreenCapture(bounds);
      ImageIO.write(modelShot, "png", folder.resolve("model.png").toFile());
      if (scene(modelShot) == 0) throw new AssertionError("Blank furniture preview");
    } finally {
      SwingUtilities.invokeAndWait(window::dispose);
    }
    Thread.sleep(350);
    SwingUtilities.invokeAndWait(() -> bounds.setBounds(new Rectangle(canvas.getLocationOnScreen(), canvas.getSize())));
    BufferedImage shot = robot.createScreenCapture(bounds);
    ImageIO.write(shot, "png", folder.resolve("uncovered.png").toFile());
    if (scene(shot) == 0 || !panelVisible(shot)) throw new AssertionError("Blank after uncovering");
  }

  private boolean exercise(Gesture gesture, boolean expanded) throws Exception {
    int steps = 48, blanks = 0, changes = 0;
    int initialUpdates = updates;
    long startFrame = canvas.getView().getFrameNumber();
    long previous = 0, lastChange = System.nanoTime(), longest = 0, lastCapture = lastChange, gap = 0;
    String name = prefs.getDisplayQuality() + "-" + (home.getCamera() == home.getObserverCamera() ? "VISIT_" : "")
        + (expanded ? "FULL_" : "") + gesture;
    BufferedImage failure = null, middle = null;
    Rectangle bounds = new Rectangle();
    for (int i = 0; i <= steps; i++) {
      int index = i;
      SwingUtilities.invokeAndWait(() -> {
        input(gesture, index, steps);
        bounds.setBounds(new Rectangle(canvas.getLocationOnScreen(), canvas.getSize()));
      });
      Thread.sleep(i % 3 * 4 + 2);
      BufferedImage shot = robot.createScreenCapture(bounds);
      long now = System.nanoTime();
      gap = Math.max(gap, now - lastCapture);
      lastCapture = now;
      long scene = scene(shot);
      if (scene == 0 || !panelVisible(shot)) {
        System.out.printf("%s blank at step %d, frame %d%n", name, i, canvas.getView().getFrameNumber());
        blanks++;
        if (failure == null) failure = shot;
      }
      if (i == steps / 2) middle = shot;
      longest = Math.max(longest, now - lastChange);
      if (scene != 0 && scene != previous) {
        changes++;
        lastChange = now;
        previous = scene;
      }
      Thread.sleep(9);
    }
    int after = 0;
    for (int i = 0; i < 10; i++) {
      Thread.sleep(40);
      BufferedImage shot = robot.createScreenCapture(bounds);
      if (scene(shot) == 0 || !panelVisible(shot)) {
        System.out.printf("%s blank after release at sample %d, frame %d%n", name, i, canvas.getView().getFrameNumber());
        after++;
        if (failure == null) failure = shot;
      }
    }
    if (failure != null) ImageIO.write(failure, "png", folder.resolve(name + "-blank.png").toFile());
    ImageIO.write(middle, "png", folder.resolve(name + ".png").toFile());
    System.out.printf("%s samples=%d blank=%d blankAfter=%d changes=%d longest=%dms sampleGap=%dms frames=%d updates=%d%n",
        name, steps + 1, blanks, after, changes, longest / 1000000, gap / 1000000,
        canvas.getView().getFrameNumber() - startFrame, updates - initialUpdates);
    // Robot blocks while reading the screen. ViewportCadenceTest measures actual swaps,
    // including the stricter 100 ms limit, without these pauses.
    return blanks == 0 && after == 0 && changes > 2 && longest < 100_000_000L + gap;
  }

  public static void main(String[] args) {
    try {
      StudioTheme.install();
      var test = new ViewportMotionTest(Path.of(args[0]));
      boolean passed = true;
      SwingUtilities.invokeAndWait(test::open);
      try {
        SwingUtilities.invokeAndWait(test::attach);
        test.robot = new Robot(test.canvas.getGraphicsConfiguration().getDevice());
        test.awaitHome();
        if (scene(new BufferedImage(870, 400, BufferedImage.TYPE_INT_RGB)) != 0)
          throw new AssertionError("Blank detection failed");
        for (DisplayQuality mode : args.length > 1
            ? new DisplayQuality[] {DisplayQuality.valueOf(args[1])} : DisplayQuality.values()) {
          SwingUtilities.invokeAndWait(() -> test.prefs.setDisplayQuality(mode));
          Thread.sleep(1100);
          for (Gesture gesture : Gesture.values()) {
            passed &= test.exercise(gesture, false);
            if (gesture == Gesture.WIDTH) {
              SwingUtilities.invokeAndWait(() -> {
                if (test.horizontal.getDividerLocation() > 1 || test.vertical.getDividerLocation() > 1)
                  throw new AssertionError("Both dividers must be fully expanded");
                System.out.printf("Expanded pane %dx%d%n", test.canvas.getWidth(), test.canvas.getHeight());
              });
              for (Gesture camera : List.of(Gesture.ROTATE, Gesture.ZOOM, Gesture.PAN)) {
                passed &= test.exercise(camera, true);
              }
            }
          }
          SwingUtilities.invokeAndWait(() -> test.home.setCamera(test.home.getObserverCamera()));
          Thread.sleep(550);
          passed &= test.exercise(Gesture.ROTATE, false);
          SwingUtilities.invokeAndWait(() -> test.home.setCamera(test.home.getTopCamera()));
        }
        test.checkExposure();
      } finally {
        SwingUtilities.invokeAndWait(test.frame::dispose);
      }
      if (!passed) throw new AssertionError("Blank or stalled 3D pane");
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }
}
