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
      "sweet(?:\\s+home|ホーム3D)|sweethome3d\\.com|sweethome3d\\.sourceforge\\.net|full version",
      Pattern.CASE_INSENSITIVE);

  private static void checkDependencies(String name, java.io.InputStream input) throws IOException {
    if (name.endsWith(".jar")) {
      try (var nested = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(input.readAllBytes()))) {
        for (var entry = nested.getNextEntry(); entry != null; entry = nested.getNextEntry()) {
          checkDependencies(name + "!/" + entry.getName(), nested);
        }
      }
    } else if (name.endsWith(".class")) {
      // Constant pool entries can use internal names or reflective class names.
      String contents = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1).replace('.', '/');
      require(!contents.contains("javax/jnlp/") && !contents.contains("com/apple/eawt/")
          && !contents.contains("com/apple/eio/"), "Obsolete Java API in " + name);
    } else if (name.endsWith(".dll")) {
      var dll = java.nio.ByteBuffer.wrap(input.readAllBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN);
      int header = dll.getInt(0x3c);
      require(dll.getInt(header) == 0x4550 && dll.getShort(header + 4) == (short)0x8664,
          "Expected Windows x64 DLL " + name);
    } else {
      require(!name.matches("(?i).*[.](so([.][0-9]+)*|jnilib|dylib|jnlp)"), "Unexpected resource " + name);
    }
  }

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
        require(!file.matches("(?i).*(?:^|/)(?:applet|macosx|linux|i386|i586|x86|jnlp[.]jar|AppleJavaExtensions[.]jar)(?:/.*)?")
            && !file.endsWith(".jnlp") && !file.endsWith(".so") && !file.endsWith(".dylib")
            && !file.contains("/MacOSXConfiguration"), "Unexpected platform resource " + file);
        if (file.endsWith(".dll") || file.endsWith(".jar") || file.endsWith(".class")) {
          try (var stream = jar.getInputStream(entry)) {
            checkDependencies(file, stream);
          }
        }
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
            byte[] bytes = in.readAllBytes();
            String source = new String(bytes, StandardCharsets.ISO_8859_1);
            require(!source.contains("\\x"), "Non-Java character escape in " + file);
            props.load(new java.io.ByteArrayInputStream(bytes));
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
      imageSize(jar,"resources/interior.png",1774,887);
      var sheet = new Properties();
      try (var stream = jar.getInputStream(jar.getJarEntry(ROOT+"swing/resources/hd/icons.properties"))) {
        sheet.load(stream);
      }
      int actions = 0;
      for (String name : sheet.stringPropertyNames()) {
        var original = jar.getJarEntry(ROOT+"swing/resources/actions/"+name);
        if (original == null) continue;
        actions++;
        var icon = com.eteks.sweethome3d.swing.SwingTools.getScaledImageIcon(
            SweetHome3D.class.getResource("swing/resources/actions/"+name));
        require(icon.getImage() instanceof java.awt.image.MultiResolutionImage,"Missing variants "+name);
        var multi = (java.awt.image.MultiResolutionImage)icon.getImage();
        require(multi.getResolutionVariants().size() == 7,"Resolution count "+name);
        for (int scale : new int[]{100,125,150,175,200,250,300}) {
          int size = icon.getIconWidth()*scale/100;
          var tile = (java.awt.image.BufferedImage)multi.getResolutionVariant(size,size);
          require(tile.getWidth()==size && tile.getHeight()==size,"Device size "+name);
          boolean ink = false;
          for (int y=0; y<size && !ink; y++) {
            for (int x=0; x<size; x++) if ((tile.getRGB(x,y)>>>24)>0) { ink=true; break; }
          }
          require(ink,"Blank asset "+name);
        }
      }
      require(actions==125,"Expected 125 action glyphs");
      for (int percent : new int[]{100,125,150,175,200,250,300}) {
        imageSize(jar,"swing/resources/hd/"+percent+".png",240*percent/100,240*percent/100);
      }
      imageSize(jar, "resources/splashScreen.jpg", 600, 300);
      imageSize(jar, "resources/splashScreen@2x.jpg", 1200, 600);
      imageSize(jar, "resources/frameIcon.png", 16, 16);
      imageSize(jar, "resources/frameIcon32x32.png", 32, 32);
      imageSize(jar, "resources/frameIcon128x128.png", 128, 128);
      String tutorial = "com/sm/sweethome3d/sourceforge/";
      for (String suffix : new String[]{"","_de","_es","_fr","_it","_pt"}) {
        Properties lessons = new Properties();
        try (var in = jar.getInputStream(jar.getJarEntry(tutorial + "package" + suffix + ".properties"))) {
          lessons.load(in);
        }
        for (String lesson : new String[]{"WALLS","OPENINGS","ROOM","FURNITURE","EXPLORE","PHOTO","VIDEO"}) {
          for (String field : new String[]{"_title","_description"}) {
            String key = "OnboardingDialog." + lesson + field;
            require(!lessons.getProperty(key,"").isBlank(),suffix + " " + key);
          }
        }
        for (String key : new String[]{"reset","temporary","no3D"}) {
          require(!lessons.getProperty("OnboardingDialog." + key,"").isBlank(),suffix + " " + key);
        }
      }
      require(jar.stream().noneMatch(entry -> entry.getName().startsWith(tutorial + "resources/onboarding/")),
          "Obsolete tutorial art packaged");
      var prefs = new DefaultUserPreferences();
      require(!prefs.isCheckUpdatesEnabled(), "Update default");
      for (String lang : prefs.getSupportedLanguages()) {
        prefs.setLanguage(lang);
        String suffix = lang.equals("en") ? "" : "_" + lang;
        Properties translated = new Properties();
        try (var in = jar.getInputStream(jar.getJarEntry(ROOT + "WelcomePane" + suffix + ".properties"))) {
          translated.load(in);
        }
        for (String key : new String[]{"welcome","open","create","examples","recent","tour","startup","catalog",
            "plan","drawing","furniture","general","empty","more","back","next","start","skip","drag"}) {
          String value = prefs.getLocalizedString(WelcomePane.class, key);
          require(!value.isBlank() && value.equals(translated.getProperty(key)), lang + " " + key);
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
