import java.awt.*;
import java.awt.event.FocusEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
import javax.swing.*;
import com.eteks.sweethome3d.SweetHome3D;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomeDoorOrWindow;
import com.eteks.sweethome3d.model.Room;
import com.eteks.sweethome3d.model.Wall;
import com.eteks.sweethome3d.swing.FurnitureCatalogListPanel;
import com.eteks.sweethome3d.swing.HomeComponent3D;
import com.eteks.sweethome3d.swing.HomePane;
import com.eteks.sweethome3d.swing.PlanComponent;
import com.eteks.sweethome3d.swing.SwingTools;
import com.eteks.sweethome3d.viewcontroller.HomeView.ActionType;

/** Startup smoke test. Always uses a fresh profile, separate from the developer's files. */
public class WelcomeTest {
  static <T> T find(Component root,Class<T> type,String text) {
    if (type.isInstance(root) && (text==null || root instanceof AbstractButton b && text.equals(b.getText())))
      return type.cast(root);
    if (root instanceof Container panel) for (Component child:panel.getComponents()) {
      T match=find(child,type,text);
      if (match!=null) return match;
    }
    return null;
  }

  static Window waitFor(String match) throws Exception {
    for (int i=0;i<160;i++) {
      for (Window win : Window.getWindows()) {
        String title=win instanceof JFrame f ? f.getTitle() : win instanceof JDialog d ? d.getTitle() : "";
        if (win.isShowing() && win.getWidth()>80 && title.contains(match)) {
          Thread.sleep(450);
          return win;
        }
      }
      Thread.sleep(150);
    }
    throw new AssertionError("Missing window " + match);
  }

  static void click(Window root,String name) throws Exception {
    SwingUtilities.invokeLater(() -> find(root,AbstractButton.class,name).doClick());
    Thread.sleep(450);
  }

  static JMenuItem command(JFrame editor, String name) {
    for (Component component : editor.getJMenuBar().getComponents()) {
      if (component instanceof JMenu menu) {
        for (Component child : menu.getMenuComponents()) {
          if (child instanceof JMenuItem item && name.equals(item.getText())) return item;
        }
      }
    }
    throw new AssertionError("Missing command " + name);
  }

  static void planEvent(JFrame editor, int event) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var plan = find(editor,PlanComponent.class,null);
      if (event == FocusEvent.FOCUS_LOST) {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().redispatchEvent(
            plan,new FocusEvent(plan,FocusEvent.FOCUS_LOST));
        return;
      }
      Rectangle area = plan.getVisibleRect();
      plan.dispatchEvent(new MouseEvent(plan,event,System.currentTimeMillis(),
          event == MouseEvent.MOUSE_PRESSED ? MouseEvent.BUTTON1_DOWN_MASK : 0,
          area.x + 5,area.y + 5,1,false,MouseEvent.BUTTON1));
    });
    // The plan listener updates the menu on the next event queue turn.
    SwingUtilities.invokeAndWait(() -> {});
  }

  private static void clickPlan(PlanComponent plan, int x, int y, int clicks) {
    Point point = new Point(plan.convertXModelToScreen(x), plan.convertYModelToScreen(y));
    SwingUtilities.convertPointFromScreen(point,plan);
    if (!plan.getVisibleRect().contains(point)) throw new AssertionError("Practice target off screen");
    plan.dispatchEvent(new MouseEvent(plan,MouseEvent.MOUSE_MOVED,System.currentTimeMillis(),0,
        point.x,point.y,0,false));
    for (int n=1;n<=clicks;n++) {
      for (int type : new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_RELEASED,MouseEvent.MOUSE_CLICKED}) {
        plan.dispatchEvent(new MouseEvent(plan,type,System.currentTimeMillis(),
            type==MouseEvent.MOUSE_PRESSED ? MouseEvent.BUTTON1_DOWN_MASK : 0,
            point.x,point.y,n,false,MouseEvent.BUTTON1));
      }
    }
  }

  private static void dragPlan(PlanComponent plan, int x, int y) {
    Point p = new Point(plan.convertXModelToScreen(x), plan.convertYModelToScreen(y));
    SwingUtilities.convertPointFromScreen(p, plan);
    plan.scrollRectToVisible(new Rectangle(p.x - 5, p.y - 5, 40, 40));
    if (!plan.getVisibleRect().contains(p)) throw new AssertionError("Drag target off screen");
    for (int type : new int[]{MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_PRESSED,
        MouseEvent.MOUSE_DRAGGED, MouseEvent.MOUSE_RELEASED}) {
      if (type == MouseEvent.MOUSE_DRAGGED) p.translate(20, 18);
      boolean down = type == MouseEvent.MOUSE_PRESSED || type == MouseEvent.MOUSE_DRAGGED;
      boolean button = type == MouseEvent.MOUSE_PRESSED || type == MouseEvent.MOUSE_RELEASED;
      plan.dispatchEvent(new MouseEvent(plan, type, System.currentTimeMillis(),
          down ? MouseEvent.BUTTON1_DOWN_MASK : 0, p.x, p.y, button ? 1 : 0, false,
          button ? MouseEvent.BUTTON1 : MouseEvent.NOBUTTON));
    }
  }

  private static void checkExampleLock(JFrame editor) throws Exception {
    var field = HomePane.class.getDeclaredField("home");
    field.setAccessible(true);
    var pane = find(editor, HomePane.class, null);
    var home = (Home)field.get(pane);
    SwingUtilities.invokeAndWait(() -> {
      var plan = find(editor, PlanComponent.class, null);
      var scroll = (JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class, plan);
      var lock = (JToggleButton)scroll.getCorner(JScrollPane.UPPER_LEADING_CORNER);
      if (!lock.isShowing() || !lock.isEnabled() || home.getName() != null)
        throw new AssertionError("Missing lock in untitled example");
      command(editor, "Virtual visit").doClick(0);
      if (home.getCamera() != home.getObserverCamera()) throw new AssertionError("Expected virtual visit");
      // The wall beside the hall, the hall floor, a door and a window in the bow-window apartment.
      int[][] points = {{531, 735}, {440, 740}, {533, 505}, {811, 567}};
      Class<?>[] kinds = {Wall.class, Room.class, HomeDoorOrWindow.class, HomeDoorOrWindow.class};
      for (int i = 0; i < points.length; i++) {
        int x = points[i][0], y = points[i][1];
        plan.makePointVisible(x, y);
        clickPlan(plan, x, y, 1);
        if (home.getSelectedItems().size() != 1 || !kinds[i].isInstance(home.getSelectedItems().getFirst()))
          throw new AssertionError("Unexpected unlocked target at " + x + ", " + y + ": " + home.getSelectedItems());
        var target = home.getSelectedItems().getFirst();
        var original = target.getPoints();
        var icon = lock.getIcon();
        lock.doClick(0);
        if (!home.isBasePlanLocked() || !lock.isSelected() || !home.getSelectedItems().isEmpty() || lock.getIcon() == icon
            || !"Unlock base plan".equals(lock.getAccessibleContext().getAccessibleName())
            || !command(editor, "Unlock base plan").isEnabled())
          throw new AssertionError("Lock button, menu and selection disagree");
        dragPlan(plan, x, y);
        if (!home.isBasePlanLocked() || home.isItemSelected(target)
            || !java.util.Arrays.deepEquals(original, target.getPoints()))
          throw new AssertionError("Dragged locked " + kinds[i].getSimpleName());
        if (i % 2 == 0) lock.doClick(0);
        else command(editor, "Unlock base plan").doClick(0);
        if (home.isBasePlanLocked() || lock.isSelected() || !command(editor, "Lock base plan").isEnabled())
          throw new AssertionError("Unlock failed");
        dragPlan(plan, x, y);
        if (java.util.Arrays.deepEquals(original, target.getPoints()))
          throw new AssertionError("Could not drag unlocked " + kinds[i].getSimpleName());
        pane.getActionMap().get(ActionType.UNDO).actionPerformed(null);
      }
      lock.doClick(0);
    });
    ScreenReview.shot(editor, "example-locked");
    System.out.println("Welcome example lock, menu and drag checks passed.");
  }

  private static void practiceEdit(Window tour,int step) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      var editor = find(tour,HomePane.class,null);
      var plan = find(editor,PlanComponent.class,null);
      if (step==1) {
        clickPlan(plan,60,60,1);
        clickPlan(plan,280,60,2);
      } else if (step==3) {
        clickPlan(plan,350,200,2);
      } else {
        var catalog = find(editor,FurnitureCatalogListPanel.class,null);
        var list = find(catalog,JList.class,null);
        if (list.getModel().getSize()==0 || list.getTransferHandler()==null || plan.getTransferHandler()==null)
          throw new AssertionError("Missing catalog transfer support");
        list.setSelectedIndex(0);
        // Exercise both transfer handlers without touching the system clipboard.
        var clipboard = new java.awt.datatransfer.Clipboard("practice");
        list.getTransferHandler().exportToClipboard(list,clipboard,TransferHandler.COPY);
        if (!plan.getTransferHandler().importData(plan,clipboard.getContents(null)))
          throw new AssertionError("Could not transfer catalog item");
      }
      if (!editor.getActionMap().get(ActionType.UNDO).isEnabled())
        throw new AssertionError("Practice edit failed at step " + step);
    });
  }

  private static void render(Window tour,Window media,boolean video) throws Exception {
    var ready = new java.util.concurrent.CountDownLatch(1);
    SwingUtilities.invokeAndWait(() -> {
      if (video) {
        var record = SwingTools.findChildren(((JDialog)media).getRootPane(),JButton.class).stream()
            .filter(b -> "Add current camera location to animation".equals(b.getToolTipText())).findFirst().orElseThrow();
        record.doClick(0);
        var camera = find(tour,HomeComponent3D.class,null);
        Object forward = camera.getInputMap().get(KeyStroke.getKeyStroke("UP"));
        camera.getActionMap().get(forward).actionPerformed(new java.awt.event.ActionEvent(camera,0,"forward"));
        record.doClick(0);
      }
      find(media,JButton.class,"Save...").addPropertyChangeListener("enabled",e -> {
        if (Boolean.TRUE.equals(e.getNewValue())) ready.countDown();
      });
      var create = find(media,JButton.class,"Create");
      if (!create.isEnabled()) throw new AssertionError("Cannot start rendering");
      create.doClick(0);
    });
    if (!ready.await(60,java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("No rendered output");
  }

  private static void checkGrid(Window welcome, boolean recent) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      JButton first = find(welcome, JButton.class, "Studio");
      JButton second = find(welcome, JButton.class, "1-Bedroom apartment");
      if (first == null || second == null || first.getY() != second.getY()
          || first.getX() == second.getX() || first.getVisibleRect().height != first.getHeight()) {
        throw new AssertionError("Expected a visible row of example cards");
      }
      if (recent) {
        JScrollPane gallery = (JScrollPane)SwingUtilities.getAncestorOfClass(JScrollPane.class, first);
        Container sections = gallery.getParent().getParent();
        if (sections.getComponentCount() != 2 || sections.getComponent(0).getWidth() != sections.getComponent(1).getWidth()) {
          throw new AssertionError("Welcome sections should have equal widths");
        }
      }
    });
  }

  private static void checkEditorReplay(JFrame editor) throws Exception {
    // Open a regular photo window first. The tutorial mustn't take it over or close it.
    SwingUtilities.invokeLater(() -> command(editor,"Create photo...").doClick(0));
    Window original = waitFor("Create photo");
    SwingUtilities.invokeLater(() -> command(editor,"View tutorial").doClick(0));
    Window tour = waitFor("View tutorial");
    click(tour,"Create walls");
    practiceEdit(tour,1);
    for (int step=1;step<6;step++) click(tour,"Next");
    click(tour,"Create photo...");
    SwingUtilities.invokeAndWait(() -> {
      boolean ownPhoto = java.util.Arrays.stream(tour.getOwnedWindows())
          .anyMatch(w -> w instanceof JDialog d && d.isShowing() && "Create photo".equals(d.getTitle()));
      if (!ownPhoto || !original.isShowing()) throw new AssertionError("Render windows aren't independent");
    });
    click(tour,"Skip");
    SwingUtilities.invokeAndWait(() -> {
      if (!original.isShowing() || find(editor,HomePane.class,null).getActionMap().get(ActionType.UNDO).isEnabled()) {
        throw new AssertionError("Tutorial affected the document");
      }
      original.dispose();
    });
  }

  /** Exercise the real frame, including commands added after the HomePane was built. */
  static void checkEditorCommands(JFrame editor) throws Exception {
    SwingUtilities.invokeAndWait(() -> {
      // Additional commands may use listeners without a Swing Action.
      JMenu extras = new JMenu("Extras");
      extras.add(new JMenuItem("Available"));
      extras.add(new JMenuItem("Unavailable")).setEnabled(false);
      editor.getJMenuBar().add(extras);
    });
    // Losing focus can prevent the plan from receiving a mouse release.
    for (int endEvent : new int[]{MouseEvent.MOUSE_RELEASED,FocusEvent.FOCUS_LOST}) {
      planEvent(editor,MouseEvent.MOUSE_PRESSED);
      planEvent(editor,endEvent);
      SwingUtilities.invokeAndWait(() -> {
        for (String name : new String[]{"Welcome","New","Save","Import furniture...","Select","Pan",
            "Create walls","Create rooms","Aerial view","Virtual visit","Create photo...","View tutorial","Available"}) {
          if (!command(editor,name).isEnabled()) throw new AssertionError("Disabled menu command " + name);
        }
        if (command(editor,"Unavailable").isEnabled() || command(editor,"Cut").isEnabled()) {
          throw new AssertionError("Enabled an unavailable command");
        }
        var toolbar = find(editor,JToolBar.class,null);
        for (String name : new String[]{"Create walls","Create rooms","Pan","Select"}) {
          var button = find(toolbar,JToggleButton.class,name);
          if (button == null || !button.isEnabled()) throw new AssertionError("Unavailable tool " + name);
          button.doClick(0);
          if (!command(editor,name).isSelected()) throw new AssertionError("Inactive mode " + name);
        }
        for (String name : new String[]{"Virtual visit","Aerial view"}) {
          var camera = command(editor,name);
          camera.doClick(0);
          if (!camera.isSelected()) throw new AssertionError("Inactive camera " + name);
        }
      });
    }
    System.out.println("Editor menus, drawing tools and camera switching passed.");
  }

  private static void testRoute(File folder,String scenario) throws Exception {
    var file = new File(folder,"Saved.sh3d").toPath();
    var source = java.nio.file.Path.of("test/com/eteks/sweethome3d/junit/resources/home1.sh3d");
    Files.copy(source,file);
    var prefs = new java.util.Properties();
    prefs.setProperty("language","en");
    if ("direct".equals(scenario)) {
      prefs.setProperty("ignoredActionTip#1","CREATE_WALLS");
      prefs.setProperty("ignoredActionTip#2","CREATE_ROOMS");
    }
    prefs.setProperty("recentHomes#1",file.toString());
    if ("recovery".equals(scenario)) {
      Files.copy(source,Files.createDirectory(folder.toPath().resolve("recovery")).resolve("Saved.recovered"));
    } else if ("broken".equals(scenario)) {
      Files.writeString(file,"Not a project");
    }
    try (var out=Files.newOutputStream(folder.toPath().resolve("preferences.xml"))) {
      prefs.storeToXML(out,null);
    }
    SweetHome3D.main("direct".equals(scenario) ? new String[]{file.toString()} : new String[0]);
    if ("direct".equals(scenario) || "recovery".equals(scenario)) {
      JFrame editor = (JFrame)waitFor("direct".equals(scenario) ? "Saved" : "[Recovered]");
      for (Window w:Window.getWindows()) {
        if ("welcome".equals(w.getName()) && w.isShowing()) throw new AssertionError("Unexpected welcome");
      }
      if ("direct".equals(scenario)) checkEditorCommands(editor);
      // Allow the first frame and queued furniture thumbnails to finish.
      Thread.sleep(2500);
    } else {
      var welcome=waitFor("Welcome");
      checkGrid(welcome,true);
      ScreenReview.shot(welcome,"welcome-recent");
      if ("example".equals(scenario) || "exampleLock".equals(scenario)) {
        click(welcome,"Open project");
        var chooser=waitFor("Open");
        SwingUtilities.invokeAndWait(() -> find(chooser,JFileChooser.class,null).cancelSelection());
        if (!welcome.isShowing()) throw new AssertionError("Cancelled open closed Welcome");
        click(welcome, "exampleLock".equals(scenario) ? "Apartment with bow window" : "Studio");
        var editor = (JFrame)waitFor("Untitled");
        Thread.sleep(3000); // Let the preview renderer finish its first frame before JVM shutdown.
        if (welcome.isShowing()) throw new AssertionError("Welcome still showing");
        if ("exampleLock".equals(scenario)) checkExampleLock(editor);
      } else {
        var row=find(welcome,JButton.class,"");
        if (row==null || row.getToolTipText()==null) throw new AssertionError("No recent file");
        SwingUtilities.invokeLater(row::doClick);
        if ("broken".equals(scenario)) {
          Thread.sleep(1800);
          if (!welcome.isShowing()) throw new AssertionError("Lost Welcome on error");
          boolean error=false;
          for (Window win:Window.getWindows()) if (win instanceof JDialog && win.isShowing()) error=true;
          if (!error) throw new AssertionError("Missing error dialog");
        } else {
          waitFor("Saved");
          if (welcome.isShowing()) throw new AssertionError("Welcome still showing");
        }
      }
    }
    System.out.println(scenario + " passed");
  }

  private static void checkLanguages() throws Exception {
    com.eteks.sweethome3d.swing.StudioTheme.install();
    var matrix = new com.eteks.sweethome3d.WelcomeMatrix();
    for (String lang : matrix.languages()) {
      var window = new java.util.concurrent.atomic.AtomicReference<JFrame>();
      SwingUtilities.invokeAndWait(() -> window.set(matrix.open(lang)));
      JFrame frame = window.get();
      try {
        Thread.sleep(280);
        ScreenReview.shot(frame, lang);
        SwingUtilities.invokeAndWait(() -> {
          matrix.check();
          frame.setSize(frame.getMinimumSize());
        });
        Thread.sleep(200);
        ScreenReview.shot(frame, lang + "-compact");
        SwingUtilities.invokeAndWait(matrix::check);
      } finally {
        SwingUtilities.invokeAndWait(frame::dispose);
      }
    }
    System.out.println("Welcome passed for " + matrix.languages().length + " languages.");
  }

  public static void main(String[] args) throws Exception {
    ScreenReview.watchForFailures();
    try {
      Locale.setDefault(Locale.ENGLISH);
      File folder = Files.createTempDirectory(new File("out").toPath(),"welcome-").toFile();
      ScreenReview.dir = new File(args[0]);
      ScreenReview.dir.mkdirs();
      String prefix = "com.eteks.sweethome3d.";
      System.setProperty(prefix+"singleInstance","false");
      System.setProperty(prefix+"preferencesFolder",folder.getAbsolutePath());
      System.setProperty(prefix+"applicationFolders",folder.getAbsolutePath());
      if (args.length > 1 && "welcomeLanguages".equals(args[1])) {
        checkLanguages();
        System.exit(0);
      }
      if (args.length > 1 && !"tour".equals(args[1])) {
        testRoute(folder,args[1]);
        ScreenReview.finish();
      }
      SweetHome3D.main(new String[0]);
      var tour=waitFor("View tutorial");
      if (!UIManager.getLookAndFeel().getName().contains("FlatLaf")) throw new AssertionError("Missing theme");
      for (int i=1;i<=7;i++) {
        int step = i;
        SwingUtilities.invokeAndWait(() -> {
          JProgressBar progress = find(tour,JProgressBar.class,null);
          if (progress.getMaximum()!=7 || progress.getValue()!=step || find(tour,HomePane.class,null)==null
              || (step<5 ? find(tour,PlanComponent.class,null) : find(tour,HomeComponent3D.class,null))
                  .getVisibleRect().isEmpty()) {
            throw new AssertionError("Missing practice editor at step " + step);
          }
        });
        ScreenReview.shot(tour,"tour"+i);
        if (i==1) {
          click(tour,"Create walls");
          practiceEdit(tour,i);
          var original = find(tour,HomePane.class,null);
          click(tour,"Next");
          click(tour,"Back");
          if (original!=find(tour,HomePane.class,null)) throw new AssertionError("Lost practice on Back");
          click(tour,"Reset lesson");
          if (original==find(tour,HomePane.class,null)) throw new AssertionError("Reset kept old editor");
        } else if (i<=4) {
          if (i==3) click(tour,"Create rooms");
          practiceEdit(tour,i);
        } else if (i==5) {
          click(tour,"Virtual visit");
          click(tour,"Aerial view");
        } else if (i>=6) {
          String tool = i==6 ? "Create photo" : "Create video";
          click(tour,tool+"...");
          Window media = waitFor(tool);
          if (media.getOwner()!=tour) throw new AssertionError("Wrong render window owner");
          render(tour,media,i==7);
          ScreenReview.shot(media,"practice-"+i);
        }
        click(tour,i==7?"Get started":"Next");
      }
      var welcome=waitFor("Welcome");
      checkGrid(welcome,false);
      ScreenReview.shot(welcome,"welcome");
      click(welcome,"View tutorial");
      click(waitFor("View tutorial"),"Skip");
      click(welcome,"Show Welcome on startup");
      if (!Files.readString(new File(folder,"preferences.xml").toPath()).contains("showWelcomeOnStartup")) {
        throw new AssertionError("Welcome preference was not saved");
      }
      click(welcome,"New project");
      var editor=(JFrame)waitFor("Untitled");
      if (welcome.isShowing()) throw new AssertionError("Welcome still visible");
      ScreenReview.shot(editor,"empty");
      checkEditorReplay(editor);
      SwingUtilities.invokeLater(() -> editor.getJMenuBar().getMenu(0).getItem(0).doClick());
      var again=waitFor("Welcome");
      SwingUtilities.invokeLater(() -> again.dispatchEvent(new java.awt.event.WindowEvent(again,java.awt.event.WindowEvent.WINDOW_CLOSING)));
      Thread.sleep(500);
      if (!editor.isShowing()) throw new AssertionError("Lost editor");
      System.out.println("Tutorial, welcome, replay, preference, new project and menu passed.");
      ScreenReview.finish();
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
