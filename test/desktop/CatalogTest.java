import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.FileUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.CatalogPieceOfFurniture;
import com.eteks.sweethome3d.model.CatalogTexture;
import com.eteks.sweethome3d.model.FurnitureCategory;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomePieceOfFurniture;
import com.eteks.sweethome3d.model.HomeTexture;
import com.eteks.sweethome3d.model.TexturesCategory;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.model.Wall;

/** Compare the installed defaults with the original catalogs, independent of display order. */
final class CatalogTest {
  private static void require(boolean valid, String message) {
    if (!valid) throw new AssertionError(message);
  }

  // toMap also fails if a library ID appears more than once.
  private static Map<String, CatalogPieceOfFurniture> furniture(UserPreferences prefs) {
    return prefs.getFurnitureCatalog().getCategories().stream().flatMap(c -> c.getFurniture().stream())
        .collect(Collectors.toMap(CatalogPieceOfFurniture::getId, Function.identity()));
  }

  private static Map<String, CatalogTexture> textures(UserPreferences prefs) {
    return prefs.getTexturesCatalog().getCategories().stream().flatMap(c -> c.getTextures().stream())
        .collect(Collectors.toMap(CatalogTexture::getId, Function.identity()));
  }

  private static String readIds(ZipFile archive, String catalog, Set<String> ids) throws Exception {
    Properties properties = new Properties();
    try (var input = archive.getInputStream(archive.getEntry(catalog))) {
      properties.load(input);
    }
    for (String key : properties.stringPropertyNames()) {
      if (key.startsWith("id#")) ids.add(properties.getProperty(key));
    }
    return properties.getProperty("id#1");
  }

  static void check() throws Exception {
    Locale original = Locale.getDefault();
    try {
      Locale.setDefault(Locale.ENGLISH);
      var prefs = new DefaultUserPreferences();
      var pieces = furniture(prefs);
      var surfaces = textures(prefs);
      var pieceIds = new HashSet<String>();
      var surfaceIds = new HashSet<String>();
      var home = new Home();
      var wall = new Wall(0, 0, 300, 0, 10, 250);
      home.addWall(wall);
      var jar = Path.of(DefaultUserPreferences.class.getProtectionDomain().getCodeSource().getLocation().toURI());
      try (var app = new ZipFile(jar.toFile());
           var libraries = Files.newDirectoryStream(Path.of("catalogs"), "*.sh3[ft]")) {
        readIds(app, "com/eteks/sweethome3d/io/DefaultFurnitureCatalog.properties", pieceIds);
        readIds(app, "com/eteks/sweethome3d/io/DefaultTexturesCatalog.properties", surfaceIds);
        for (Path path : libraries) {
          String name = path.getFileName().toString();
          boolean model = name.endsWith(".sh3f");
          String prefix = "catalogs/" + (model ? "furniture/" : "textures/") + name.substring(0, name.lastIndexOf('.')) + "/";
          try (var source = new ZipFile(path.toFile())) {
            // This covers all translations, licenses and sibling files used by multipart models.
            for (var entry : source.stream().filter(e -> !e.isDirectory()).toList()) {
              String file = entry.getName();
              var bundled = app.getEntry(file.contains("/") ? file : prefix + file);
              require(bundled != null && bundled.getCrc() == entry.getCrc(), name + " missing or changed " + file);
            }
            if (model) {
              String id = readIds(source, "PluginFurnitureCatalog.properties", pieceIds);
              home.addPieceOfFurniture(new HomePieceOfFurniture(pieces.get(id)));
            } else {
              String id = readIds(source, "PluginTexturesCatalog.properties", surfaceIds);
              var texture = new HomeTexture(surfaces.get(id));
              if (wall.getLeftSideTexture() == null) wall.setLeftSideTexture(texture);
              else wall.setRightSideTexture(texture);
            }
          }
        }
      }
      require(pieces.size() == 1688 && pieces.keySet().equals(pieceIds), "Unexpected furniture IDs");
      require(surfaces.size() == 423 && surfaces.keySet().equals(surfaceIds), "Unexpected texture IDs");
      Path dir = Files.createTempDirectory(Path.of("out/desktop"), "catalog-").toAbsolutePath();
      var recorder = new HomeFileRecorder(1);
      String file = dir.resolve("samples.sh3d").toString();
      recorder.writeHome(home, file);
      Home copy = recorder.readHome(file);
      require(copy.getFurniture().size() == 8, "Furniture samples missing");
      for (int i = 0; i < 8; i++) {
        require(home.getFurniture().get(i).getCatalogId().equals(copy.getFurniture().get(i).getCatalogId()),
            "Lost furniture ID on reopen");
      }
      var savedWall = copy.getWalls().iterator().next();
      require(wall.getLeftSideTexture().getCatalogId().equals(savedWall.getLeftSideTexture().getCatalogId())
          && wall.getRightSideTexture().getCatalogId().equals(savedWall.getRightSideTexture().getCatalogId()),
          "Lost texture IDs on reopen");
      checkImports(dir);
      System.out.println("Verified " + pieces.size() + " furniture pieces, " + surfaces.size()
          + " textures, archived assets, save/reopen and import priority.");
    } finally {
      Locale.setDefault(original);
    }
  }

  private static void checkImports(Path dir) throws Exception {
    File profile = Files.createDirectory(dir.resolve("profile")).toFile();
    var prefs = new FileUserPreferences(profile, new File[] {profile});
    require(prefs.getLibraries().isEmpty(), "Defaults listed as removable imports");
    String trees = makeLibrary(dir, "Trees.sh3f", "PluginFurnitureCatalog");
    String tiles = makeLibrary(dir, "Contributions.sh3t", "PluginTexturesCatalog");
    prefs.addFurnitureLibrary(trees);
    prefs.addTexturesLibrary(tiles);
    prefs.addFurnitureLibrary(trees);
    prefs.addTexturesLibrary(tiles);
    checkOverrides(prefs);
    prefs.setLanguage("fr");
    checkOverrides(prefs);
    prefs.setGridVisible(false);
    prefs.write();
    prefs = new FileUserPreferences(profile, new File[] {profile});
    checkOverrides(prefs);
    require(!prefs.isGridVisible() && prefs.getLanguage().equals("fr"), "Profile changed");
    require(furniture(prefs).get("Blend Swap CC-0#armchair").getName().equals("Fauteuil")
        && textures(prefs).get("eTeksScopia#beige_fabric").getCategory().getName().equals("Tissu"),
        "Bundled translations missing");
    // Removing a user library must leave its built-in entries available.
    require(prefs.getLibraries().size() == 2, "Missing or repeated user libraries");
    prefs.deleteLibraries(prefs.getLibraries());
    var pieces = furniture(prefs);
    var surfaces = textures(prefs);
    require(pieces.size() == 1688 && surfaces.size() == 423
        && pieces.get("Diestel#blackTupelo").getName().equals("Nyssa")
        && surfaces.get("Puybaret#darkBlueTiles").getName().equals("Carreaux bleus foncés"),
        "Bundled fallback missing");
    require(pieces.get("OlaKristianHoff#door_window_thick").matchesFilter("PORTE FENETRE")
        && surfaces.get("Puybaret#darkBlueTiles").matchesFilter("BLEUS FONCES"), "Accent-insensitive search");

    // Individually imported items have no library ID and must survive even with the same name.
    var bed = pieces.get("eTeks#bed140x190");
    var floor = surfaces.get("eTeks#woodenFloor");
    prefs.getFurnitureCatalog().add(new FurnitureCategory("Personal"), new CatalogPieceOfFurniture(
        bed.getName(), bed.getIcon(), bed.getModel(), 158, 208, 70, 0, true, null, null,
        bed.getModelRotation(), 0, bed.getModelSize(), "Test", 0, 0, 1, true));
    prefs.getTexturesCatalog().add(new TexturesCategory("Personal"),
        new CatalogTexture(floor.getName(), floor.getImage(), 50, 50, true));
    prefs.write();
    prefs = new FileUserPreferences(profile, new File[] {profile});
    prefs.setLanguage("en");
    require(furniture(prefs).get(null).getName().equals(bed.getName())
        && textures(prefs).get(null).getName().equals(floor.getName()), "Lost personal items");
  }

  // Build a small user library with one changed item and one new item of the same name.
  private static String makeLibrary(Path dir, String name, String family) throws Exception {
    Path file = dir.resolve(name);
    try (var source = new ZipFile(Path.of("catalogs", name).toFile());
         var zip = new ZipOutputStream(Files.newOutputStream(file))) {
      Properties original = new Properties();
      try (var in = source.getInputStream(source.getEntry(family + ".properties"))) {
        original.load(in);
      }
      Properties custom = new Properties();
      for (String key : original.stringPropertyNames()) {
        if (key.endsWith("#1")) {
          custom.setProperty(key, original.getProperty(key));
          custom.setProperty(key.replace("#1", "#2"), original.getProperty(key));
        }
      }
      custom.setProperty("name#1", "Personal version");
      custom.setProperty("name#2", "Personal version");
      custom.setProperty("id#2", "personal#extra");
      zip.putNextEntry(new ZipEntry(family + ".properties"));
      custom.store(zip, null);
      zip.closeEntry();
      String model = original.getProperty("model#1", "");
      String directory = model.substring(0, model.lastIndexOf('/') + 1);
      for (var entry : source.stream().filter(e -> !e.isDirectory()).toList()) {
        String path = "/" + entry.getName();
        if (custom.containsValue(path) || (!directory.isEmpty() && path.startsWith(directory))) {
          zip.putNextEntry(new ZipEntry(entry.getName()));
          try (var in = source.getInputStream(entry)) {
            in.transferTo(zip);
          }
          zip.closeEntry();
        }
      }
    }
    return file.toString();
  }

  private static void checkOverrides(UserPreferences prefs) {
    var pieces = furniture(prefs);
    var surfaces = textures(prefs);
    require(pieces.size() == 1689 && pieces.containsKey("personal#extra")
        && pieces.get("Diestel#blackTupelo").getName().equals("Personal version"), "Furniture import priority");
    require(surfaces.size() == 424 && surfaces.containsKey("personal#extra")
        && surfaces.get("Puybaret#darkBlueTiles").getName().equals("Personal version"), "Texture import priority");
  }
}
