import java.awt.*;
import java.io.File;
import java.nio.file.Files;
import java.util.Locale;
import javax.swing.*;
import com.eteks.sweethome3d.SweetHome3D;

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

  private static void testRoute(File folder,String scenario) throws Exception {
    var file = new File(folder,"Saved.sh3d").toPath();
    var source = java.nio.file.Path.of("test/com/eteks/sweethome3d/junit/resources/home1.sh3d");
    Files.copy(source,file);
    var prefs = new java.util.Properties();
    prefs.setProperty("language","en");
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
      waitFor("direct".equals(scenario) ? "Saved" : "[Recovered]");
      for (Window w:Window.getWindows()) {
        if ("welcome".equals(w.getName()) && w.isShowing()) throw new AssertionError("Unexpected welcome");
      }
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

  public static void main(String[] args) throws Exception {
    try {
      Locale.setDefault(Locale.ENGLISH);
      File folder = Files.createTempDirectory(new File("out").toPath(),"welcome-").toFile();
      ScreenReview.dir = new File(args[0]);
      ScreenReview.dir.mkdirs();
      String prefix = "com.eteks.sweethome3d.";
      System.setProperty(prefix+"singleInstance","false");
      System.setProperty(prefix+"preferencesFolder",folder.getAbsolutePath());
      System.setProperty(prefix+"applicationFolders",folder.getAbsolutePath());
      if (args.length > 1 && !"tour".equals(args[1])) {
        testRoute(folder,args[1]);
        System.exit(0);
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
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
