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

  static void shot(Component part, String name) throws Exception {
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

  public static void main(String[] args) throws Exception {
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
        frame.setSize(1180,760);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        ctrl.getPlanController().setScale(.35f);
      });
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
      if (args[1].equals("files")) {
        exerciseFiles();
        SwingUtilities.invokeAndWait(ScreenReview::exerciseEditing);
        Thread.sleep(1000);
        System.exit(0);
      }
      if (args[1].equals("capture")) {
        SwingUtilities.invokeAndWait(() -> {
          plan.setScale(.46f);
          frame.setAlwaysOnTop(true);
          frame.toFront();
        });
        Thread.sleep(1200);
        ImageIO.write(new Robot().createScreenCapture(frame.getBounds()),"png",new File(dir,"studio.png"));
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
        SwingUtilities.invokeAndWait(() -> prefs.setFurnitureCatalogViewedInTree(false));
        System.out.println("3D detach/attach and catalog switching passed");
        System.exit(0);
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
        System.exit(0);
      }
      if (args[1].equals("locales")) {
        for (String language : prefs.getSupportedLanguages()) {
          SwingUtilities.invokeAndWait(() -> prefs.setLanguage(language));
          check(language,ctrl::editPreferences);
        }
        System.exit(0);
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
      check("examples",pane::showNewHomeFromExampleDialog);
      check("about",ctrl::about);
      check("importingFurnitureStep1",ctrl::importFurniture);
      check("importingTextureStep1",ctrl::importTexture);
      check("importingBackgroundStep1",ctrl::importBackgroundImage);
      check("creatingPhotos",ctrl::createPhoto);
      check("creatingPhotosAtPointsOfView",ctrl::createPhotos);
      check("creatingVideos",ctrl::createVideo);
      check("editingLevels",()->{plan.addLevel();plan.modifySelectedLevel();});
      check("open",pane::showOpenDialog);
      check("help",ctrl::help);
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
