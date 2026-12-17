import java.awt.*;
import java.awt.event.FocusEvent;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
import javax.swing.*;
import com.eteks.sweethome3d.SweetHome3D;
import com.eteks.sweethome3d.swing.PlanComponent;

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
      if ("example".equals(scenario)) {
        click(welcome,"Open project");
        var chooser=waitFor("Open");
        SwingUtilities.invokeAndWait(() -> find(chooser,JFileChooser.class,null).cancelSelection());
        if (!welcome.isShowing()) throw new AssertionError("Cancelled open closed Welcome");
        click(welcome,"Studio");
        waitFor("Untitled");
        Thread.sleep(3000); // Let the preview renderer finish its first frame before JVM shutdown.
        if (welcome.isShowing()) throw new AssertionError("Welcome still showing");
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
      for (int i=1;i<=4;i++) {
        ScreenReview.shot(tour,"tour"+i);
        if (i==2) { click(tour,"Back"); click(tour,"Next"); }
        click(tour,i==4?"Get started":"Next");
      }
      var welcome=waitFor("Welcome");
      ScreenReview.shot(welcome,"welcome");
      SwingUtilities.invokeAndWait(() -> {
        var example = find(welcome, JButton.class, "Studio");
        if (example == null || example.getVisibleRect().height < example.getHeight()) {
          throw new AssertionError("First example is clipped at " + welcome.getSize());
        }
      });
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
