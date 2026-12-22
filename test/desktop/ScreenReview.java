import java.awt.*;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Locale;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;
import com.eteks.sweethome3d.io.*;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.*;

/** Interactive desktop only. Exercises a disposable example and captures application-owned windows. */
public class ScreenReview {
  static JFrame frame;
  static Home home;
  static HomePane pane;
  static HomeController ctrl;
  static DefaultUserPreferences prefs;
  static File dir;

  // Keep layout-only captures for off-screen fixtures. Use the actual device
  // pixels for visible windows, including the hardware Java 3D surface.
  static void nativeShot(Component part, String name) throws Exception {
    var gc = part.getGraphicsConfiguration();
    Rectangle rect = new Rectangle(part.getLocationOnScreen(), part.getSize());
    if (!gc.getBounds().contains(rect)) return;
    // A window from another process can take focus between steps. Raise only
    // the test window while reading device pixels, then restore its z-order flag.
    Window window = part instanceof Window w ? w : SwingUtilities.getWindowAncestor(part);
    boolean top = window.isAlwaysOnTop();
    java.awt.image.MultiResolutionImage captures;
    try {
      SwingUtilities.invokeAndWait(() -> {
        window.setAlwaysOnTop(true);
        window.toFront();
      });
      Thread.sleep(160);
      captures = new Robot(gc.getDevice()).createMultiResolutionScreenCapture(rect);
    } finally {
      SwingUtilities.invokeAndWait(() -> window.setAlwaysOnTop(top));
    }
    var image = (BufferedImage)captures.getResolutionVariants().getLast();
    ImageIO.write(image,"png",new File(dir,name+"-native.png"));
    System.out.println(name + " physical " + image.getWidth() + "x" + image.getHeight()
        + " transform=" + gc.getDefaultTransform() + " font=" + UIManager.getFont("Label.font")
        + " hints=" + Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints"));
  }

  static void shot(Component part, String name) throws Exception {
    if (part instanceof Window && part.isShowing() && !SwingUtilities.isEventDispatchThread()) {
      if (part instanceof JDialog || name.equals("help")) {
        // Read the monitor directly, including when comparing an older JAR.
        GraphicsConfiguration config = part.getGraphicsConfiguration();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        Rectangle work = config.getBounds();
        work.setBounds(work.x + insets.left, work.y + insets.top,
            work.width - insets.left - insets.right, work.height - insets.top - insets.bottom);
        // Allow one unit for rounding at fractional monitor scales.
        work.grow(1,1);
        if (!work.contains(part.getBounds())) {
          String problem = name + " outside work area " + work + " at " + part.getBounds();
          if (!Boolean.getBoolean("arwana.review.observeBounds")) throw new AssertionError(problem);
          System.out.println(problem);
        }
      }
      nativeShot(part, name);
    }
    SwingUtilities.invokeAndWait(() -> {
      try {
        var image = new BufferedImage(part.getWidth(), part.getHeight(), BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        part.printAll(g);
        g.dispose();
        ImageIO.write(image,"png",new File(dir,name+".png"));
        System.out.println(name + " " + part.getSize());
      } catch (Exception e) { throw new RuntimeException(e); }
    });
  }

  static void check(String key, Runnable action) throws Exception {
    SwingUtilities.invokeLater(action);
    for (int i=0;i<50;i++) {
      Thread.sleep(100);
      for (Window win : Window.getWindows()) {
        if (win != frame && win.isShowing() && win.getWidth()>100 && (win instanceof JDialog || win instanceof JFrame)) {
          Thread.sleep(440);
          if (!win.isShowing()) continue;
          shot(win,key);
          SwingUtilities.invokeAndWait(() -> {
            win.dispatchEvent(new WindowEvent(win,WindowEvent.WINDOW_CLOSING));
            win.dispose();
          });
          Thread.sleep(140);
          return;
        }
      }
    }
    throw new AssertionError("Missing dialog " + key);
  }

  static void select(Selectable item, Runnable action) {
    home.setSelectedItems(List.of(item));
    action.run();
  }

  static void wizard(String name, WizardController wizard) throws Exception {
    SwingUtilities.invokeLater(() -> wizard.displayView(pane));
    Window dialog = WelcomeTest.waitFor(wizard.getTitle());
    for (int step=1;step<=4;step++) {
      for (int i=0;i<60 && !wizard.isNextStepEnabled();i++) Thread.sleep(100);
      if (!wizard.isNextStepEnabled()) throw new AssertionError("Cannot advance " + name);
      Thread.sleep(450);
      shot(dialog,name+step);
      if (wizard.isLastStep()) {
        SwingUtilities.invokeAndWait(wizard::finish);
        SwingUtilities.invokeAndWait(dialog::dispose);
        return;
      }
      SwingUtilities.invokeAndWait(wizard::goToNextStep);
    }
    throw new AssertionError("Unexpected step " + name);
  }

  static void checkVideoPresets() {
    var video = new VideoController(home, prefs, new SwingViewFactory(), new FileContentManager(prefs));
    var panel = (VideoPanel)video.getView();
    try {
      var field = VideoPanel.class.getDeclaredField("videoFormatComboBox");
      field.setAccessible(true);
      var formats = (JComboBox<?>)field.get(panel);
      int quality = video.getQuality();
      for (int i = formats.getItemCount() - 1; i >= 0; i--) {
        formats.setSelectedIndex(i);
        var preset = (javax.media.format.VideoFormat)formats.getItemAt(i);
        if (formats.getSelectedIndex() != i || video.getFrameRate() != preset.getFrameRate()
            || video.getWidth() != preset.getSize().width || video.getHeight() != preset.getSize().height
            || video.getQuality() != quality) throw new AssertionError("Invalid video format " + preset);
      }
      var start = home.getCamera().clone();
      var end = start.clone();
      end.setX(start.getX() + 0.125f);
      video.setCameraPath(List.of(start, end));
      var method = VideoPanel.class.getDeclaredMethod("getVideoFramesPath", float.class, int.class);
      method.setAccessible(true);
      var frames = (Camera[])method.invoke(panel, 1f, 25);
      if (frames.length != 2 || frames[1].getX() != end.getX()) throw new AssertionError("Lost final camera");
      System.out.println("Video presets passed: " + formats.getItemCount());
    } catch (ReflectiveOperationException ex) {
      throw new AssertionError(ex);
    }
  }

  private static JComboBox<?> qualityControl(JComponent panel) {
    for (Component child : panel.getComponents()) {
      if (child instanceof JComboBox<?> box && box.getSelectedItem() instanceof UserPreferences.ExportQuality)
        return box;
      if (child instanceof JComponent nested) {
        var found = qualityControl(nested);
        if (found != null) return found;
      }
    }
    return null;
  }

  static void checkExportControls() throws Exception {
    var view = ctrl.getHomeController3D().getView();
    var factory = new SwingViewFactory();
    var content = new FileContentManager(prefs);
    var photo = new PhotoController(home, prefs, view, factory, content);
    var batch = new PhotosController(home, prefs, view, factory, content);
    var video = new VideoController(home, prefs, factory, content);
    for (String kind : List.of("photo", "batch", "video")) {
      var open = new java.util.concurrent.FutureTask<JComponent>(() -> {
        switch (kind) {
          case "photo" -> { photo.displayView(pane); return (JComponent)photo.getView(); }
          case "batch" -> { batch.displayView(pane); return (JComponent)batch.getView(); }
          default -> { video.displayView(pane); return (JComponent)video.getView(); }
        }
      });
      SwingUtilities.invokeAndWait(open);
      JComponent panel = open.get();
      Thread.sleep(600);
      Window dialog = SwingUtilities.getWindowAncestor(panel);
      shot(dialog, "quality-" + kind);
      SwingUtilities.invokeAndWait(() -> {
        var selector = qualityControl(panel);
        int expected = kind.equals("batch") ? 2 : 3;
        if (selector == null || selector.getItemCount() != 4 || selector.getSelectedIndex() != expected)
          throw new AssertionError("Wrong quality choices or defaults in " + kind);
        int w = photo.getWidth(), h = photo.getHeight(), vw = video.getWidth(), vh = video.getHeight();
        int rate = video.getFrameRate();
        int bw = batch.getWidth(), bh = batch.getHeight();
        boolean modified = home.isModified();
        for (int i : new int[] {0, 1, 3, 2}) {
          selector.setSelectedIndex(i);
          if (kind.equals("video") ? video.getQuality() != i || photo.getQuality() != 2
              : photo.getQuality() != i || batch.getQuality() != i || video.getQuality() != 3)
            throw new AssertionError("Incorrect quality binding in " + kind);
          if (photo.getWidth() != w || photo.getHeight() != h || video.getWidth() != vw
              || video.getHeight() != vh || video.getFrameRate() != rate || home.isModified() != modified
              || batch.getWidth() != bw || batch.getHeight() != bh)
            throw new AssertionError("Quality changed the home, dimensions or fps in " + kind);
        }
        selector.showPopup();
      });
      Thread.sleep(400);
      nativeShot(dialog, "choices-" + kind);
      SwingUtilities.invokeAndWait(() -> {
        qualityControl(panel).hidePopup();
        dialog.dispose();
      });
    }
    System.out.println("All four export choices, independent sizes and shared photo settings passed");
  }

  // These dialogs use a custom header, artwork or a list of project previews.
  // Check their packed size and placement separately on very short work areas.
  static void checkProjectDialogs() throws Exception {
    check("examples",pane::showNewHomeFromExampleDialog);
    check("about",ctrl::about);
    check("importingFurnitureStep1",ctrl::importFurniture);
    check("importingTextureStep1",ctrl::importTexture);
    check("importingBackgroundStep1",ctrl::importBackgroundImage);
  }

  static void checkPreviews(HomeComponent3D viewport) throws Exception {
    var field = HomeComponent3D.class.getDeclaredField("preview");
    field.setAccessible(true);
    Object preview = field.get(viewport);
    if (preview == null || prefs.getDisplayQuality() != UserPreferences.DisplayQuality.ADAPTIVE)
      throw new AssertionError("Missing Adaptive HD preview");
    var overlay = preview.getClass().getDeclaredField("overlay");
    var renderer = preview.getClass().getDeclaredField("cycles");
    overlay.setAccessible(true);
    renderer.setAccessible(true);
    if (renderer.get(preview) != null) throw new AssertionError("Unexpected Cycles at startup");
    nativeShot(viewport, "adaptive");
    for (var mode : List.of(UserPreferences.DisplayQuality.ENHANCED, UserPreferences.DisplayQuality.REFINE,
                            UserPreferences.DisplayQuality.LIVE_SMOOTH, UserPreferences.DisplayQuality.LIVE_DETAIL)) {
      SwingUtilities.invokeAndWait(() -> {
        home.setCamera(home.getObserverCamera());
        home.setSelectedItems(List.of(home.getObserverCamera()));
        prefs.setDisplayQuality(mode);
        home.getCamera().setYaw(home.getCamera().getYaw() + .08f);
      });
      Thread.sleep(650);
      for (int i = 0; i < 600 && overlay.get(preview) == null; i++) Thread.sleep(100);
      if (overlay.get(preview) == null) throw new AssertionError("No frame for " + mode);
      Thread.sleep(200);
      nativeShot(viewport, mode.name());
      SwingUtilities.invokeAndWait(() -> home.getCamera().setYaw(home.getCamera().getYaw() - .08f));
    }
    SwingUtilities.invokeAndWait(() -> prefs.setDisplayQuality(UserPreferences.DisplayQuality.ADAPTIVE));
    Thread.sleep(800);
    if (renderer.get(preview) != null) throw new AssertionError("Cycles remained attached");
    System.out.println("All five display settings passed");
  }

  static void checkRendererRecovery() throws Exception {
    String key = "arwana.cycles.executable";
    String previous = System.getProperty(key);
    try {
      System.setProperty(key, new File(dir, "missing-runtime.exe").getAbsolutePath());
      var photo = new PhotoController(new Home(), prefs, ctrl.getHomeController3D().getView(),
          new SwingViewFactory(), new FileContentManager(prefs));
      photo.setAspectRatio(AspectRatio.SQUARE_RATIO);
      photo.setWidth(64);
      photo.setRenderer(com.eteks.sweethome3d.j3d.CyclesRenderer.class.getName());
      SwingUtilities.invokeAndWait(() -> photo.displayView(pane));
      var panel = (PhotoPanel)photo.getView();
      var createField = PhotoPanel.class.getDeclaredField("createButton");
      var saveField = PhotoPanel.class.getDeclaredField("saveButton");
      createField.setAccessible(true);
      saveField.setAccessible(true);
      JButton create = (JButton)createField.get(panel);
      JButton save = (JButton)saveField.get(panel);
      Action initial = create.getAction();
      for (String choice : List.of("Cancel", "Sunflow")) {
        SwingUtilities.invokeAndWait(() -> create.doClick(0));
        var selected = new java.util.concurrent.atomic.AtomicBoolean();
        for (int tries = 0; !selected.get() && tries < 300; tries++) {
          Thread.sleep(100);
          SwingUtilities.invokeAndWait(() -> {
            for (Window w : Window.getWindows()) {
              if (w instanceof JDialog dialog && dialog.isShowing() && dialog.isModal()) {
                JButton option = WelcomeTest.find(dialog, JButton.class, choice);
                if (option != null) {
                  option.doClick(0);
                  selected.set(true);
                  return;
                }
              }
            }
          });
        }
        if (!selected.get()) throw new AssertionError("Missing choice " + choice);
        for (int tries = 0; tries < 1000; tries++) {
          Thread.sleep(100);
          if (create.isEnabled() && create.getAction() == initial) break;
        }
        if (save.isEnabled() == choice.equals("Cancel")) throw new AssertionError("Failed choice " + choice);
      }
      SwingUtilities.invokeAndWait(() -> SwingUtilities.getWindowAncestor(panel).dispose());
      System.out.println("Missing Cycles, cancel, explicit Sunflow retry and Save passed");
    } finally {
      if (previous == null) System.clearProperty(key);
      else System.setProperty(key, previous);
    }
  }

  static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
    for (int i=0; i<600; i++) {
      var result = new java.util.concurrent.FutureTask<Boolean>(condition::getAsBoolean);
      SwingUtilities.invokeAndWait(result);
      if (result.get()) return;
      Thread.sleep(100);
    }
    throw new AssertionError("Video control timeout");
  }

  static void checkMovie() throws Exception {
    File target = new File(java.nio.file.Files.createTempDirectory(dir.toPath(),"movie ").toFile(),"Studio.mov");
    var output = new FileContentManager(prefs) {
      @Override public String showSaveDialog(View parent,String title,ContentType type,String name) {
        if (type != ContentType.MOV) throw new AssertionError(type);
        return target.getAbsolutePath();
      }
    };
    var video = new VideoController(home,prefs,new SwingViewFactory(),output);
    var ready = new java.util.concurrent.CountDownLatch(1);
    var saved = new java.util.concurrent.CountDownLatch(1);
    SwingUtilities.invokeAndWait(() -> {
      var start = home.getCamera().clone();
      var end = start.clone();
      end.setX(start.getX()+10);
      video.setCameraPath(List.of(start,end));
      video.displayView(pane);
      var panel = (VideoPanel)video.getView();
      try {
        var format = VideoPanel.class.getDeclaredField("videoFormatComboBox");
        var create = VideoPanel.class.getDeclaredField("createButton");
        var save = VideoPanel.class.getDeclaredField("saveButton");
        for (var field : List.of(format,create,save)) field.setAccessible(true);
        ((JComboBox<?>)format.get(panel)).setSelectedIndex(1);
        video.setRenderer(com.eteks.sweethome3d.j3d.CyclesRenderer.class.getName());
        video.setQuality(2);
        var saveButton = (JButton)save.get(panel);
        saveButton.addPropertyChangeListener("enabled",e -> {
          if (Boolean.TRUE.equals(e.getNewValue())) {
            if (ready.getCount() > 0) {
              ready.countDown();
              SwingUtilities.invokeLater(() -> saveButton.doClick(0));
            } else {
              saved.countDown();
            }
          }
        });
        ((JButton)create.get(panel)).doClick(0);
      } catch (ReflectiveOperationException ex) {
        throw new AssertionError(ex);
      }
    });
    var panel = (VideoPanel)video.getView();
    var createField = VideoPanel.class.getDeclaredField("createButton");
    createField.setAccessible(true);
    var createButton = (JButton)createField.get(panel);
    var bar = WelcomeTest.find(panel,JProgressBar.class,null);
    var pause = WelcomeTest.find(panel,JButton.class,"Pause");
    if (pause == null || bar == null) throw new AssertionError("Missing render controls");
    waitFor(() -> pause.isEnabled() && bar.getValue() > 0);
    SwingUtilities.invokeAndWait(() -> pause.doClick(0));
    Thread.sleep(950);
    shot(SwingUtilities.getWindowAncestor(panel), "video-pause");
    if (!pause.getText().equals("Resume")) throw new AssertionError("Pause missing");
    SwingUtilities.invokeAndWait(() -> pause.doClick(0));
    Thread.sleep(650);
    shot(SwingUtilities.getWindowAncestor(panel), "video-render");
    java.nio.file.Path jobs = java.nio.file.Path.of(System.getProperty("com.eteks.sweethome3d.preferencesFolder"),"video-recovery");
    waitFor(() -> {
      try (var paths = java.nio.file.Files.list(jobs)) {
        return paths.anyMatch(f -> f.resolve("frames").toFile().length() >= 8);
      } catch (java.io.IOException unavailable) { return false; }
    });
    SwingUtilities.invokeAndWait(() -> createButton.doClick(0));
    var recover = WelcomeTest.find(panel,JButton.class,"Recover video\u2026");
    waitFor(() -> recover.isShowing() && recover.isEnabled());
    shot(SwingUtilities.getWindowAncestor(panel), "video-stop");
    SwingUtilities.invokeLater(() -> recover.doClick(0));
    waitFor(() -> {
      for (Window w : Window.getWindows()) {
        if (w instanceof JDialog dialog && dialog.isShowing() && dialog.isModal()) {
          JButton option = WelcomeTest.find(dialog, JButton.class, "Resume");
          if (option != null) { option.doClick(0); return true; }
        }
      }
      return false;
    });
    if (!ready.await(150,java.util.concurrent.TimeUnit.SECONDS)
        || !saved.await(10,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Movie not saved");
    byte[] data = java.nio.file.Files.readAllBytes(target.toPath());
    String atoms = new String(data,java.nio.charset.StandardCharsets.ISO_8859_1);
    if (!atoms.contains("moov") || !atoms.contains("mdat")) throw new AssertionError("Incomplete movie");
    int frames = 0;
    for (int i=0; i+1<data.length; i++) {
      if (data[i]==(byte)0xff && data[i+1]==(byte)0xd8) {
        var image = ImageIO.read(new java.io.ByteArrayInputStream(data,i,data.length-i));
        if (image == null || image.getWidth()!=video.getWidth() || image.getHeight()!=video.getHeight())
          throw new AssertionError("Invalid movie frame");
        frames++;
      }
    }
    if (frames<2) throw new AssertionError("Missing camera movement");
    System.out.println("Saved and decoded " + frames + " frames at " + video.getWidth() + "x" + video.getHeight());
  }

  static void checkOverflow() {
    var bar = WelcomeTest.find(frame, JToolBar.class, null);
    var more = (JButton)bar.getComponent(bar.getComponentCount() - 1);
    if (more.getWidth() <= 0) throw new AssertionError("Missing overflow button");
    more.doClick(0);
    var menus = MenuSelectionManager.defaultManager();
    try {
      for (var element : menus.getSelectedPath()) {
        if (element instanceof JPopupMenu menu) {
          int index = 0;
          for (Component component : bar.getComponents()) {
            if (component instanceof AbstractButton button && button != more && button.getWidth() == 0) {
              var item = (JMenuItem)menu.getComponent(index++);
              if (item.getText() == null || item.getText().isBlank() || item.isEnabled() != button.isEnabled()
                  || item.isSelected() != button.isSelected()) throw new AssertionError("Invalid overflow entry");
            }
          }
          if (index > 0 && index == menu.getComponentCount()) return;
        }
      }
      throw new AssertionError("Incomplete toolbar overflow");
    } finally {
      menus.clearSelectedPath();
    }
  }

  static void exerciseEditing() {
    var plan = ctrl.getPlanController();
    int walls = home.getWalls().size();
    ctrl.setMode(PlanController.Mode.WALL_CREATION);
    for (int x : new int[]{-500,-200}) {
      plan.moveMouse(x,-200);
      plan.pressMouse(x,-200,1,false,false,false,false,View.PointerType.MOUSE);
      plan.releaseMouse(x,-200);
    }
    plan.escape();
    ctrl.setMode(PlanController.Mode.SELECTION);
    if (home.getWalls().size()!=walls+1) throw new AssertionError("Drawing a wall");
    ctrl.undo();
    if (home.getWalls().size()!=walls) throw new AssertionError("Wall undo");
    ctrl.redo();
    if (home.getWalls().size()!=walls+1) throw new AssertionError("Wall redo");

    int count = home.getFurniture().size();
    var piece = new HomePieceOfFurniture(prefs.getFurnitureCatalog().getCategories().getFirst().getFurniture().getFirst());
    ctrl.drop(List.of(piece),plan.getView(),-400,-350);
    if (home.getFurniture().size()!=count+1) throw new AssertionError("Furniture drop");
    float x = piece.getX();
    plan.moveSelection(25,0);
    if (piece.getX()!=x+25) throw new AssertionError("Moving furniture");
    ctrl.undo();
    if (piece.getX()!=x) throw new AssertionError("Undo move");
    ctrl.undo();
    if (home.getFurniture().size()!=count) throw new AssertionError("Undo drop");
    ctrl.redo();
    if (home.getFurniture().size()!=count+1) throw new AssertionError("Redo drop");
    System.out.println("Wall drawing, furniture drop, move, undo and redo passed.");
  }

  static void exerciseSession() throws Exception {
    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(JFrame.MAXIMIZED_BOTH));
    Thread.sleep(1000);
    if ((frame.getExtendedState() & JFrame.MAXIMIZED_BOTH) != JFrame.MAXIMIZED_BOTH)
      throw new AssertionError("Maximize failed");
    shot(frame, "maximized");
    SwingUtilities.invokeAndWait(() -> frame.setExtendedState(JFrame.NORMAL));
    Thread.sleep(1000);
    if (frame.getExtendedState() != JFrame.NORMAL) throw new AssertionError("Restore failed");
    shot(frame, "restored");
    int initial = home.getFurniture().size();
    var catalog = prefs.getFurnitureCatalog().getCategories().getFirst().getFurniture().getFirst();
    var plan = ctrl.getPlanController();
    var furniture = ctrl.getFurnitureController();
    for (int cycle = 0; cycle < 100; cycle++) {
      SwingUtilities.invokeAndWait(() -> {
        var a = new HomePieceOfFurniture(catalog);
        var b = new HomePieceOfFurniture(catalog);
        b.move(150, 0);
        ctrl.drop(List.of(a, b), plan.getView(), -300, -300);
        home.setSelectedItems(List.of(a, b));
        furniture.groupSelectedFurniture();
        if (home.getFurniture().size() != initial + 1
            || !(home.getSelectedItems().getFirst() instanceof HomeFurnitureGroup group)
            || group.getFurniture().size() != 2) throw new AssertionError("Grouping");
        float x = group.getX();
        plan.moveSelection(15, 0);
        ctrl.undo();
        if (group.getX() != x) throw new AssertionError("Undo group movement");
        ctrl.redo();
        if (group.getX() != x + 15) throw new AssertionError("Redo group movement");
        furniture.ungroupSelectedFurniture();
        if (home.getFurniture().size() != initial + 2 || !home.getFurniture().containsAll(List.of(a, b)))
          throw new AssertionError("Ungrouping");
        ctrl.undo(); // ungroup
        ctrl.undo(); // movement
        ctrl.undo(); // group
        ctrl.undo(); // drop
        if (home.getFurniture().size() != initial || home.getFurniture().contains(a) || home.getFurniture().contains(b))
          throw new AssertionError("Undo drop");
      });
    }
    System.out.println("Maximize, restore and 100 furniture editing cycles passed.");
  }

  static void checkBatchPhotos() throws Exception {
    var folder = java.nio.file.Files.createTempDirectory(dir.toPath(), "photos # ");
    var output = new FileContentManager(prefs) {
      @Override public String showSaveDialog(View parent, String title, ContentType type, String name) {
        if (type != ContentType.PHOTOS_DIRECTORY) throw new AssertionError(type);
        return folder.toString();
      }
    };
    var sample = new Home();
    sample.setName("Room.sh3d");
    var first = sample.getCamera().clone();
    var second = sample.getCamera().clone();
    first.setName("A/B");
    second.setName("A:B");
    sample.setStoredCameras(List.of(first, second));
    var photos = new PhotosController(sample, prefs, ctrl.getHomeController3D().getView(),
        new SwingViewFactory(), output);
    photos.setQuality(0);
    photos.setAspectRatio(AspectRatio.SQUARE_RATIO);
    photos.setWidth(160);
    SwingUtilities.invokeAndWait(() -> photos.displayView(pane));
    var panel = (PhotosPanel)photos.getView();
    var buttonField = PhotosPanel.class.getDeclaredField("startStopButton");
    buttonField.setAccessible(true);
    var button = (JButton)buttonField.get(panel);
    var start = button.getAction();
    for (boolean stop : new boolean[] {true, false}) {
      var ready = new java.util.concurrent.CountDownLatch(1);
      java.beans.PropertyChangeListener completed = event -> {
        if (event.getNewValue() == start) ready.countDown();
      };
      SwingUtilities.invokeAndWait(() -> {
        button.addPropertyChangeListener("action", completed);
        button.doClick(0);
        if (button.getAction() == start) throw new AssertionError("Batch did not start");
        if (stop) button.doClick(0);
      });
      if (!ready.await(120,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("Batch hung");
      SwingUtilities.invokeAndWait(() -> {
        button.removePropertyChangeListener("action", completed);
        if (!button.isEnabled()) throw new AssertionError("Cannot restart batch");
      });
      try (var files = java.nio.file.Files.list(folder)) {
        if (files.count() != (stop ? 0 : 2)) throw new AssertionError("Incorrect batch output count");
      }
    }
    for (String name : List.of("Room - A-B.png","Room - A-B (2).png")) {
      var photo = ImageIO.read(folder.resolve(name).toFile());
      if (photo.getWidth() != 160 || photo.getHeight() != 160) throw new AssertionError(name);
    }
    SwingUtilities.invokeAndWait(() -> SwingUtilities.getWindowAncestor(panel).dispose());
    System.out.println("Batch photo cancellation, restart and distinct outputs passed.");
  }

  static void exerciseFiles() throws Exception {
    var factory = new SwingViewFactory();
    var files = new FileContentManager(prefs);
    String path = new File("test/com/eteks/sweethome3d/junit/resources/test").getAbsolutePath();
    var models = prefs.getFurnitureCatalog();
    var materials = prefs.getTexturesCatalog();
    int furniture = models.getCategories().stream().mapToInt(c->c.getFurniture().size()).sum();
    int textures = materials.getCategories().stream().mapToInt(c->c.getTextures().size()).sum();
    wizard("furniture",new ImportedFurnitureWizardController(path+".obj",prefs,factory,files));
    wizard("texture",new ImportedTextureWizardController(path+".png",prefs,factory,files));
    if (models.getCategories().stream().mapToInt(c->c.getFurniture().size()).sum()!=furniture+1
        || materials.getCategories().stream().mapToInt(c->c.getTextures().size()).sum()!=textures+1)
      throw new AssertionError("Import failed");
    Home sample = new Home();
    sample.setBackgroundImage(new BackgroundImage(new URLContent(new File(path+".png").toURI().toURL()),
        120,10,10,90,10,0,0));
    wizard("background",new BackgroundImageWizardController(sample,prefs,factory,files,
        new javax.swing.undo.UndoableEditSupport()));
    check("save",()->pane.showSaveDialog("Studio.sh3d"));
    check("savePrompt",()->pane.confirmSave("Studio.sh3d"));
    check("camera",()->pane.showStoreCameraDialog("Studio"));
    check("cameras",pane::showDeletedCamerasDialog);
    check("error",()->pane.showError("Sample project unavailable"));
    check("progress",()->new ThreadedTaskController(() -> { Thread.sleep(2400);return null; },
        "Loading project", e -> {},prefs,factory).executeTask(pane));
    pane.exportToSVG(new File(dir,"Studio.svg").toString());
    pane.exportToOBJ(new File(dir,"Studio.obj").toString());
    pane.printToPDF(new File(dir,"Studio.pdf").toString());
    for (String type:List.of("svg","obj","pdf")) {
      if (new File(dir,"Studio."+type).length()==0) throw new AssertionError(type);
    }
    System.out.println("Imports, dialogs and PDF, OBJ and SVG exports passed.");
  }

  // Let AWT remove canvases before the JVM releases its native graphics contexts.
  static void finish() throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      for (Window window : Window.getWindows()) {
        if (window.isDisplayable()) window.dispose();
      }
    });
    var idle = new java.util.concurrent.CountDownLatch(1);
    SwingUtilities.invokeAndWait(() -> {
      com.eteks.sweethome3d.j3d.ModelManager.getInstance().clear();
      PlanComponent.releaseFurnitureIconRenderer(idle::countDown);
    });
    if (!idle.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("3D shutdown hung");
    System.exit(0);
  }

  // Use a realized, hidden frame to exercise larger and smaller work areas
  // independently of the attached monitor. This checks layout, not GPU output.
  static void checkLayouts() {
    frame.pack();
    double scale = frame.getGraphicsConfiguration().getDefaultTransform().getScaleX();
    for (int[] display : new int[][]{{1366,768},{1920,1080},{2560,1440},{3840,2160}}) {
      int width = (int)Math.floor(display[0]/scale);
      int height = (int)Math.floor(display[1]/scale) - 48;
      if (width < 1200 || height < 660) continue;
      frame.setSize(width,height);
      frame.validate();
      for (var view : List.of(ctrl.getFurnitureCatalogController().getView(),
                             ctrl.getFurnitureController().getView(),
                             ctrl.getPlanController().getView(),
                             ctrl.getHomeController3D().getView())) {
        JComponent c = (JComponent)view;
        Rectangle visible = c.getVisibleRect();
        if (visible.width <= 0 || visible.height <= 0)
          throw new AssertionError("Hidden " + c.getClass().getSimpleName() + " at " + frame.getSize());
      }
      var bar = WelcomeTest.find(frame,JToolBar.class,null);
      if (bar.getHeight() == 0 || bar.getWidth() > pane.getWidth()) throw new AssertionError("Toolbar size");
      for (var c : bar.getComponents()) {
        if (c.getWidth() > 0 && !bar.contains(c.getX()+c.getWidth()-1,c.getY()))
          throw new AssertionError("Toolbar clipping at " + frame.getSize());
      }
      System.out.println("Layout passed " + display[0] + "x" + display[1] + " at " + scale
          + " (" + width + "x" + height + " logical work area)");
    }
  }

  static void watchForFailures() {
    Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
      System.err.println("Uncaught exception on " + thread.getName());
      error.printStackTrace();
      System.exit(1);
    });
    Thread.ofPlatform().daemon().name("UI watchdog").start(() -> {
      try {
        Thread.sleep(180000);
        Thread.getAllStackTraces().forEach((thread, stack) -> {
          System.err.println(thread);
          for (var element : stack) System.err.println("  at " + element);
        });
        System.err.println("UI scenario timed out");
        Runtime.getRuntime().halt(2);
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
    });
  }

  public static void main(String[] args) throws Exception {
    watchForFailures();
    try {
      Locale.setDefault(Locale.ENGLISH);
      dir = new File(args[0]);
      dir.mkdirs();
      if (args[1].equals("before")) UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
      else Class.forName("com.eteks.sweethome3d.swing.StudioTheme").getMethod("install").invoke(null);
      prefs = new DefaultUserPreferences() {
        public void write() {}
      };
      home = new HomeFileRecorder(0,false,prefs,false,true,true).readHome(
          ((URLContent)prefs.getHomeExamples().getFirst().getContent()).getURL().toString());
      SwingUtilities.invokeAndWait(() -> {
        ctrl = new HomeController(home,prefs,new SwingViewFactory(),new FileContentManager(prefs));
        pane = (HomePane)ctrl.getView();
        frame = new JFrame("Studio");
        frame.setContentPane(pane);
        if (args[1].equals("layouts")) {
          checkLayouts();
          return;
        }
        frame.setSize(1180,760);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        ctrl.getPlanController().setScale(.35f);
      });
      if (args[1].equals("layouts")) {
        finish();
        return;
      }
      Thread.sleep(1900);
      SwingUtilities.invokeAndWait(() -> {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        frame.setSize(Math.min(1180,screen.width),Math.min(760,screen.height));
        frame.setLocationRelativeTo(null);
        frame.toFront();
      });
      Thread.sleep(1200);
      var plan = ctrl.getPlanController();
      var viewport = (HomeComponent3D)ctrl.getHomeController3D().getView();
      shot(frame,"editor");
      shot((Component)plan.getView(),"plan");
      shot((Component)ctrl.getFurnitureCatalogController().getView(),"catalog");
      if (args[1].equals("quality")) {
        checkExportControls();
        finish();
      }
      if (args[1].equals("rendererRecovery")) {
        checkRendererRecovery();
        finish();
      }
      if (args[1].equals("rendering")) {
        checkPreviews(viewport);
        finish();
      }
      if (args[1].equals("video")) {
        SwingUtilities.invokeAndWait(ScreenReview::checkVideoPresets);
        checkMovie();
        finish();
      }
      if (args[1].equals("wizards")) {
        checkProjectDialogs();
        finish();
      }
      if (args[1].equals("batch")) {
        checkBatchPhotos();
        finish();
      }
      if (args[1].equals("session")) {
        exerciseSession();
        Thread.sleep(1000);
        finish();
      }
      if (args[1].equals("files")) {
        exerciseFiles();
        SwingUtilities.invokeAndWait(ScreenReview::exerciseEditing);
        Thread.sleep(1000);
        finish();
      }
      if (args[1].equals("capture")) {
        var manager = com.eteks.sweethome3d.j3d.Component3DManager.getInstance();
        var oldObserver = manager.getRenderingErrorObserver();
        try {
          var calls = new java.util.concurrent.atomic.AtomicInteger();
          manager.setRenderingErrorObserver((code, message) -> calls.incrementAndGet());
          var field = manager.getClass().getDeclaredField("renderingErrorListener");
          field.setAccessible(true);
          var listener = (javax.media.j3d.RenderingErrorListener)field.get(manager);
          var error = new javax.media.j3d.RenderingError(javax.media.j3d.RenderingError.OFF_SCREEN_BUFFER_ERROR, "test");
          var thumbnail = manager.getOffScreenCanvas3D(16,16);
          error.setCanvas3D(thumbnail);
          listener.errorOccurred(error);
          thumbnail.setOffScreenBuffer(null);
          if (calls.get() != 0) throw new AssertionError("Thumbnail error closed the editor");
          listener.errorOccurred(new javax.media.j3d.RenderingError(javax.media.j3d.RenderingError.GRAPHICS_CONFIG_ERROR, "test"));
          if (calls.get() != 1) throw new AssertionError("Lost graphics error");
          manager.setRenderingErrorObserver(null);
          if (field.get(manager) != null) throw new AssertionError("Stale 3D error listener");
        } finally {
          manager.setRenderingErrorObserver(oldObserver);
        }
        SwingUtilities.invokeAndWait(() -> {
          plan.setScale(.46f);
          frame.setAlwaysOnTop(true);
          frame.toFront();
        });
        Thread.sleep(1200);
        nativeShot(frame,"studio");
        SwingUtilities.invokeAndWait(() -> {
          frame.setAlwaysOnTop(false);
          ctrl.detachView(viewport);
        });
        Thread.sleep(600);
        var detached = SwingUtilities.getWindowAncestor(viewport);
        if (detached == frame || detached == null) throw new AssertionError("detaching viewport");
        shot(detached,"detached");
        SwingUtilities.invokeAndWait(() -> ctrl.attachView(viewport));
        Thread.sleep(750);
        if (SwingUtilities.getWindowAncestor(viewport) != frame) throw new AssertionError("reattaching viewport");
        SwingUtilities.invokeAndWait(() -> {
          prefs.setFurnitureCatalogViewedInTree(true);
          frame.setSize(760,540);
        });
        Thread.sleep(700);
        shot(frame,"compact");
        SwingUtilities.invokeAndWait(ScreenReview::checkOverflow);
        SwingUtilities.invokeAndWait(() -> prefs.setFurnitureCatalogViewedInTree(false));
        SwingUtilities.invokeAndWait(ScreenReview::checkVideoPresets);
        System.out.println("3D detach/attach and catalog switching passed");
        finish();
      }
      if (args[1].equals("details")) {
        SwingUtilities.invokeLater(() -> select(home.getFurniture().getFirst(),ctrl.getFurnitureController()::modifySelectedFurniture));
        Window parent=WelcomeTest.waitFor("Modify furniture");
        for (Class<? extends JButton> type : List.of(ColorButton.class,TextureChoiceComponent.class,ModelMaterialsComponent.class)) {
          JButton button = WelcomeTest.find(parent,type,null);
          if (button == null || !button.isEnabled()) throw new AssertionError("Missing control " + type);
          SwingUtilities.invokeLater(button::doClick);
          Window child = null;
          for (int i=0;i<60 && child==null;i++) {
            Thread.sleep(120);
            for (Window win:Window.getWindows()) {
              if (win != parent && win instanceof JDialog && win.isShowing()) child=win;
            }
          }
          if (child == null) throw new AssertionError("Missing dialog " + type);
          Thread.sleep(1000);
          shot(child,type.getSimpleName());
          SwingUtilities.invokeAndWait(child::dispose);
          Thread.sleep(300);
        }
        finish();
      }
      if (args[1].equals("locales") || args[1].equals("toolbar")) {
        JToolTip tip = new JToolTip();
        SwingUtilities.invokeAndWait(() -> {
          prefs.setLanguage("fr");
          var bar = WelcomeTest.find(frame, JToolBar.class, null);
          var more = (JButton)bar.getComponent(bar.getComponentCount() - 1);
          tip.setComponent(more);
          tip.setTipText(more.getToolTipText());
          tip.setSize(tip.getPreferredSize());
        });
        shot(tip, "toolbar-fr");
        if (!"Autres outils".equals(tip.getTipText())
            || !tip.getTipText().equals(tip.getComponent().getAccessibleContext().getAccessibleName())) {
          throw new AssertionError("Stale French toolbar tooltip " + tip.getTipText());
        }
        if (args[1].equals("toolbar")) {
          finish();
        }
        for (String language : prefs.getSupportedLanguages()) {
          SwingUtilities.invokeAndWait(() -> prefs.setLanguage(language));
          check(language,ctrl::editPreferences);
        }
        finish();
      }
      check("editingPreferences",ctrl::editPreferences);
      check("editingFurniture",()->select(home.getFurniture().getFirst(),ctrl.getFurnitureController()::modifySelectedFurniture));
      check("editingWalls",()->select(home.getWalls().iterator().next(),plan::modifySelectedWalls));
      if (!home.getRooms().isEmpty()) check("editingRooms",()->select(home.getRooms().getFirst(),plan::modifySelectedRooms));
      check("editingCompass",plan::modifyCompass);
      check("editingVirtualVisitor",plan::modifyObserverCamera);
      check("editing3DView",ctrl.getHomeController3D()::modifyAttributes);
      check("editingDimensions",()->select(new DimensionLine(0,0,500,0,10),plan::modifySelectedDimensionLines));
      check("editingPolylines",()->select(new Polyline(new float[][]{{0,0},{150,150}}),plan::modifySelectedPolylines));
      check("editingLabels",()->select(new com.eteks.sweethome3d.model.Label("Studio",10,10),plan::modifySelectedLabels));
      check("pageSetup",ctrl::setupPage);
      check("printPreview",ctrl::previewPrint);
      checkProjectDialogs();
      check("creatingPhotos",ctrl::createPhoto);
      check("creatingPhotosAtPointsOfView",ctrl::createPhotos);
      check("creatingVideos",ctrl::createVideo);
      check("editingLevels",()->{plan.addLevel();plan.modifySelectedLevel();});
      check("open",pane::showOpenDialog);
      check("help",ctrl::help);
      finish();
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
