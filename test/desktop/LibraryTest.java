import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.swing.undo.UndoableEditSupport;
import javax.tools.ToolProvider;

import com.eteks.sweethome3d.io.FileUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.HomeApplication;
import com.eteks.sweethome3d.model.HomeRecorder;
import com.eteks.sweethome3d.model.RecorderException;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.plugin.PluginManager;

/** Install test archives only in an isolated application folder. */
final class LibraryTest {
  private static void entry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
    zip.putNextEntry(new ZipEntry(name));
    zip.write(bytes);
    zip.closeEntry();
  }

  static void check() throws Exception {
    var dir = Files.createTempDirectory(Path.of("out"), "library test ").toAbsolutePath();
    var app = Files.createDirectory(dir.resolve("profile"));
    var prefs = new FileUserPreferences(app.toFile(), new File[] {app.toFile()});
    var failures = new ArrayList<String>();
    Path language = dir.resolve("sample.sh3l");
    try (var zip = new ZipOutputStream(Files.newOutputStream(language))) {
      entry(zip, "Example_zz.properties", "welcome=Hello".getBytes());
    }
    prefs.addLanguageLibrary(language.toString());
    if (!List.of(prefs.getSupportedLanguages()).contains("zz")) throw new AssertionError("Missing language");
    var installed = app.resolve("languages").resolve(language.getFileName());
    try {
      prefs.addLanguageLibrary(installed.toString());
    } catch (RecorderException ex) {
      failures.add("Could not reimport the installed language");
    }
    if (!Files.exists(installed) || Files.mismatch(language, installed) != -1) failures.add("Language lost");
    try {
      prefs.addLanguageLibrary(dir.resolve("missing/sample.sh3l").toString());
      failures.add("Accepted missing file");
    } catch (RecorderException expected) {
      if (!Files.exists(installed) || Files.mismatch(language, installed) != -1) failures.add("Failed update lost library");
    }
    prefs.addLanguageLibrary(language.toString());
    var languages = prefs.getLibraries().stream().filter(lib -> lib.getLocation().endsWith("sample.sh3l")).toList();
    if (languages.size() != 1) throw new AssertionError("Duplicate or missing language library");
    prefs.deleteLibraries(languages);
    if (Files.exists(installed) || List.of(prefs.getSupportedLanguages()).contains("zz")) {
      failures.add("Language still available after removal");
    }

    // Compile against the packaged public API. Only the archive can supply this class to PluginManager.
    Path source = dir.resolve("SamplePlugin.java");
    Files.writeString(source, """
        import com.eteks.sweethome3d.plugin.*;
        public class SamplePlugin extends Plugin {
          public PluginAction[] getActions() { return new PluginAction[0]; }
          public void init() { getHome().setName("loaded"); }
          public void destroy() { getHome().setName("released"); }
        }
        """);
    if (ToolProvider.getSystemJavaCompiler().run(null, null, null, source.toString()) != 0) {
      throw new AssertionError("Plugin API did not compile");
    }
    Path archive = dir.resolve("example.sh3p");
    try (var zip = new ZipOutputStream(Files.newOutputStream(archive))) {
      entry(zip, "SamplePlugin.class", Files.readAllBytes(dir.resolve("SamplePlugin.class")));
      entry(zip, "ApplicationPlugin.properties", """
          name=Example
          class=SamplePlugin
          description=Example plugin
          version=1
          license=Test
          provider=Test
          applicationMinimumVersion=6.0
          javaMinimumVersion=17
          """.getBytes());
    }
    File folder = app.resolve("plugins").toFile();
    var installer = new PluginManager(folder);
    installer.addPlugin(archive.toString());
    Path copy = folder.toPath().resolve(archive.getFileName());
    installer.addPlugin(copy.toString());
    if (Files.mismatch(archive, copy) != -1) {
      failures.add("Plugin damaged");
      installer.addPlugin(archive.toString());
    }
    var manager = new PluginManager(folder);
    var application = new HomeApplication() {
      public HomeRecorder getHomeRecorder() { return new HomeFileRecorder(); }
      public UserPreferences getUserPreferences() { return prefs; }
    };
    Home home = new Home();
    application.addHome(home);
    var plugins = manager.getPlugins(application, home, prefs, new UndoableEditSupport());
    if (plugins.size() != 1 || !"loaded".equals(home.getName())) failures.add("Plugin did not load");
    installer.addPlugin(archive.toString());
    application.deleteHome(home);
    if (!"released".equals(home.getName())) failures.add("Plugin did not release the project");
    try {
      manager.deletePlugins(manager.getPluginLibraries());
    } catch (RecorderException ex) {
      failures.add(ex.getMessage());
    }
    if (Files.exists(copy) || !manager.getPluginLibraries().isEmpty()) failures.add("Plugin removal failed");
    if (!failures.isEmpty()) throw new AssertionError(failures);
    System.out.println("Library preservation and plugin install, load, release and removal passed.");
  }
}
