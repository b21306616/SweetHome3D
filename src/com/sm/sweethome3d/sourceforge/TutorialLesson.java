package com.sm.sweethome3d.sourceforge;

import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JSplitPane;
import javax.swing.SwingUtilities;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.model.*;
import com.eteks.sweethome3d.swing.*;
import com.eteks.sweethome3d.viewcontroller.HomeController;
import com.eteks.sweethome3d.viewcontroller.HomeView;
import com.eteks.sweethome3d.viewcontroller.HomeView.ActionType;
import static com.eteks.sweethome3d.viewcontroller.HomeView.ActionType.*;

/** Each lesson owns an unnamed, disposable home. No application or document window is registered. */
enum TutorialLesson {
  WALLS(CREATE_WALLS, SELECT, PAN),
  OPENINGS(SELECT, PAN, ADD_HOME_FURNITURE),
  ROOM(CREATE_ROOMS, SELECT, PAN),
  FURNITURE(SELECT, PAN, ADD_HOME_FURNITURE),
  EXPLORE(VIEW_FROM_OBSERVER, VIEW_FROM_TOP),
  PHOTO(CREATE_PHOTO, VIEW_FROM_OBSERVER, VIEW_FROM_TOP),
  VIDEO(CREATE_VIDEO, VIEW_FROM_OBSERVER, VIEW_FROM_TOP);

  private final List<ActionType> tools;

  TutorialLesson(ActionType... tools) {
    this.tools = List.of(tools);
  }

  boolean usesCamera() {
    return tools.contains(VIEW_FROM_OBSERVER);
  }

  HomePane createEditor(UserPreferences source) {
    UserPreferences practice = new PracticePreferences(source, this == OPENINGS);
    Home home = createHome(practice);
    SwingViewFactory factory = new SwingViewFactory() {
      @Override
      public HomeView createHomeView(Home home, UserPreferences preferences, HomeController controller) {
        return new HomePane(home, preferences, controller, tools);
      }
    };
    HomeController controller = new HomeController(home, practice, factory, new FileContentManager(practice));
    HomePane editor = (HomePane)controller.getView();
    // Leave the splitters under user control until the window changes size class.
    editor.addComponentListener(new ComponentAdapter() {
      private boolean initialized;
      private boolean compact;

      @Override
      public void componentResized(ComponentEvent event) {
        if (!editor.isShowing()) return;
        boolean shortWindow = editor.getHeight() < 430;
        if (initialized && compact == shortWindow) return;
        compact = shortWindow;
        initialized = true;
        JComponent plan = (JComponent)controller.getPlanController().getView();
        JComponent catalog = (JComponent)controller.getFurnitureCatalogController().getView();
        JSplitPane inventory = (JSplitPane)SwingUtilities.getAncestorOfClass(JSplitPane.class, catalog);
        JSplitPane main = (JSplitPane)SwingUtilities.getAncestorOfClass(JSplitPane.class, inventory);
        JSplitPane views = (JSplitPane)SwingUtilities.getAncestorOfClass(JSplitPane.class, plan);
        double catalogWidth = Math.max(.29, Math.min(.38, 260d / main.getWidth()));
        main.setDividerLocation(main.getComponentOrientation().isLeftToRight() ? catalogWidth : 1-catalogWidth);
        inventory.setDividerLocation(compact ? 1d : .66);
        if (views != main) {
          // On short screens expand the working view. The splitter still opens the other view.
          views.setDividerLocation(usesCamera() ? (compact ? 0d : .38) : (compact ? 1d : .62));
        }
        editor.validate();
        if (TutorialLesson.this != WALLS && plan.getHeight() > 0) {
          PlanComponent canvas = SwingTools.findChildren(plan, PlanComponent.class).getFirst();
          Rectangle area = canvas.getVisibleRect();
          controller.getPlanController().setScale(Math.min(area.width / 620f, area.height / 420f));
          editor.validate();
          area = canvas.getVisibleRect();
          canvas.moveView(350 - canvas.convertXPixelToModel(area.x + area.width / 2),
                          200 - canvas.convertYPixelToModel(area.y + area.height / 2));
        }
      }
    });
    return editor;
  }

  /** Supply prerequisites even when earlier lessons were skipped. Dimensions are in cm. */
  private Home createHome(UserPreferences preferences) {
    Home home = new Home(250);
    home.getCompass().setVisible(false);
    home.getTopCamera().setPitch(1.12f);
    if (this == WALLS) return home;
    Wall[] walls = {
        new Wall(100,40,600,40,10,250), new Wall(600,40,600,360,10,250),
        new Wall(600,360,100,360,10,250), new Wall(100,360,100,40,10,250)
    };
    for (int i = 0; i < walls.length; i++) {
      Wall next = walls[(i+1) % walls.length];
      walls[i].setWallAtEnd(next);
      next.setWallAtStart(walls[i]);
      home.addWall(walls[i]);
    }
    if (this == OPENINGS || this == ROOM) return home;

    Room room = new Room(new float[][] {{105,45},{595,45},{595,355},{105,355}});
    room.setFloorColor(0xE5CDAF);
    home.addRoom(room);
    if (usesCamera()) {
      FurnitureCatalog catalog = preferences.getFurnitureCatalog();
      CatalogPieceOfFurniture window = catalog.getPieceOfFurnitureWithId("eTeks#doubleWindow126x123");
      if (window instanceof DoorOrWindow opening) {
        HomeDoorOrWindow frame = new HomeDoorOrWindow(opening);
        frame.setX(330);
        frame.setY(40);
        frame.setBoundToWall(true);
        home.addPieceOfFurniture(frame);
      }
      place(home, catalog, "sofa", 330, 100, 0x237F7B);
      place(home, catalog, "coffeeTable", 330, 210, 0xC78A51);
      place(home, catalog, "plant", 160, 100, null);
      place(home, catalog, "bookcase", 510, 70, 0xA36F47);
      ObserverCamera visitor = home.getObserverCamera();
      visitor.setX(350);
      visitor.setY(330);
      visitor.setZ(150);
      visitor.setYaw((float)Math.PI);
      visitor.setPitch(.47f);
      visitor.setFieldOfView(1.55f);
      if (this == PHOTO || this == VIDEO) home.setCamera(visitor);
      home.getEnvironment().setPhotoQuality(0);
      home.getEnvironment().setVideoQuality(0);
      home.getEnvironment().setVideoWidth(320);
    }
    return home;
  }

  private static void place(Home home, FurnitureCatalog catalog, String id, float x, float y, Integer color) {
    CatalogPieceOfFurniture item = catalog.getPieceOfFurnitureWithId("eTeks#" + id);
    if (item == null) return;
    HomePieceOfFurniture piece = new HomePieceOfFurniture(item);
    piece.setX(x);
    piece.setY(y);
    piece.setColor(color);
    home.addPieceOfFurniture(piece);
  }

  private static final class PracticePreferences extends DefaultUserPreferences {
    PracticePreferences(UserPreferences source, boolean openings) {
      super(false, source);
      setUnit(source.getLengthUnit());
      setFurnitureCatalogViewedInTree(false);
      setEditingIn3DViewEnabled(false);
      // Adding an item to a catalog changes its category. Only add independent copies.
      List<String> items = openings
          ? List.of("door", "window85x123", "doubleWindow126x123", "openDoor")
          : List.of("sofa", "coffeeTable", "plant", "bookcase", "chair", "roundTable", "armchair",
              "doubleWindow126x123");
      for (String id : items) {
        CatalogPieceOfFurniture item = source.getFurnitureCatalog().getPieceOfFurnitureWithId("eTeks#" + id);
        if (item != null) getFurnitureCatalog().add(item.getCategory(), item.clone());
      }
      for (TexturesCategory category : source.getTexturesCatalog().getCategories()) {
        for (CatalogTexture texture : category.getTextures()) {
          if (!texture.isModifiable()) {
            getTexturesCatalog().add(category, new CatalogTexture(texture.getName(), texture.getImage(),
                texture.getWidth(), texture.getHeight()));
            break;
          }
        }
      }
    }

    @Override public void write() {
      // Practice settings and catalog changes last only until the lesson is discarded.
    }
  }
}
