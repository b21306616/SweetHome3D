import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Properties;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;

import com.eteks.sweethome3d.SweetHome3D;
import com.eteks.sweethome3d.WelcomePane;
import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.swing.HomePane;
import com.eteks.sweethome3d.viewcontroller.HelpController;

/** Check shipped resources, including translations that aren't active on the build machine. */
final class BrandingTest {
  private static final String NAME = "Arwana 3D Home Design";
  private static final String ROOT = "com/eteks/sweethome3d/";
  private static final Pattern OBSOLETE = Pattern.compile(
      "sweet\\s+home|sweethome3d\\.com|sweethome3d\\.sourceforge\\.net|full version", Pattern.CASE_INSENSITIVE);

  static void checkPackage() throws Exception {
    Path path = Path.of(SweetHome3D.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    try (JarFile jar = new JarFile(path.toFile())) {
      var attributes = jar.getManifest().getMainAttributes();
      require(NAME.equals(attributes.getValue("Application-Name")), "Application-Name");
      require("Arwana".equals(attributes.getValue("Implementation-Vendor")), "Publisher");
      for (String entry : new String[]{"flatlaf-3.8.jar", "THIRDPARTY-LICENSE-FLATLAF.TXT",
          "THIRDPARTY-LICENSE-LUCIDE.TXT", ROOT + "swing/studio/FlatLightLaf.properties"}) {
        require(jar.getJarEntry(entry) != null,entry);
      }
      int pages = 0;
      for (var entry : jar.stream().toList()) {
        String file = entry.getName();
        if (file.contains("/help/") && file.endsWith(".html")) {
          try (var in = jar.getInputStream(entry)) {
            String html = new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
            require(!OBSOLETE.matcher(html).find(), file);
            String page = html
                .replaceAll("(?i)&(nbsp|#160|#xa0);", " ").replaceAll("<[^>]+>", " ");
            require(page.contains(NAME) && !OBSOLETE.matcher(page).find(), file);
            pages++;
          }
        } else if (file.startsWith("com/") && file.endsWith(".properties")) {
          Properties props = new Properties();
          try (var in = jar.getInputStream(entry)) {
            props.load(in);
          }
          for (String key : props.stringPropertyNames()) {
            // The existing user profile must still be found after an upgrade.
            if (file.equals(ROOT + "tools/OperatingSystem.properties") && key.startsWith("applicationSubFolder")) {
              continue;
            }
            require(!OBSOLETE.matcher(props.getProperty(key)).find(), file + " " + key);
          }
        }
        require(!file.matches(".*/(RemoteConfig|FullVersionSlide|ToolbarButton).*\\.class"), file);
      }
      require(pages >= 516, "Missing Help pages");
      imageSize(jar, "resources/splashScreen.jpg", 600, 300);
      imageSize(jar, "resources/splashScreen@2x.jpg", 1200, 600);
      imageSize(jar, "resources/frameIcon.png", 16, 16);
      imageSize(jar, "resources/frameIcon32x32.png", 32, 32);
      imageSize(jar, "resources/frameIcon128x128.png", 128, 128);
      var prefs = new DefaultUserPreferences();
      require(!prefs.isCheckUpdatesEnabled(), "Update default");
      for (String lang : prefs.getSupportedLanguages()) {
        prefs.setLanguage(lang);
        for (String key : new String[]{"welcome","open","create","examples","recent","tour","startup","catalog","plan","drawing"}) {
          require(!prefs.getLocalizedString(WelcomePane.class,key).isBlank(),lang + " " + key);
        }
        require(NAME.equals(prefs.getLocalizedString(SweetHome3D.class, "applicationName")), lang);
        require(prefs.getLocalizedString(HomePane.class, "about.message", "1","2","3","4","5")
            .contains(NAME), lang + " About");
        require(prefs.getLocalizedString(HelpController.class, "helpTitle").contains(NAME), lang + " Help");
      }
      System.out.println("Branding verified across " + pages + " Help pages and "
          + prefs.getSupportedLanguages().length + " locales.");
    }
  }

  private static void imageSize(JarFile jar, String path, int width, int height) throws IOException {
    try (var in = jar.getInputStream(jar.getJarEntry(ROOT + path))) {
      var img = ImageIO.read(in);
      require(img.getWidth() == width && img.getHeight() == height, path);
    }
  }

  private static void require(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
  }
}
