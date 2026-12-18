import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

/** Keep launcher tests out of the registry. Only share the activation port between JVMs. */
public final class LaunchPreferences implements PreferencesFactory {
  public LaunchPreferences() {
    String path = System.getProperty("arwana.capture");
    if (path != null) {
      Thread.ofPlatform().daemon().start(() -> {
        try {
          Files.createDirectories(Path.of(path).getParent());
          boolean splash = false;
          for (int i = 0; i < 400; i++) {
            Thread.sleep(30);
            for (var win : java.awt.Window.getWindows()) {
              if (!win.isShowing() || win.getWidth() < 100) continue;
              boolean frame = win instanceof javax.swing.JFrame;
              if (!frame && (splash || win instanceof java.awt.Dialog)) continue;
              var gc = win.getGraphicsConfiguration();
              java.awt.image.BufferedImage img;
              if (frame) {
                java.awt.EventQueue.invokeAndWait(() -> {
                  win.setAlwaysOnTop(true);
                  win.toFront();
                });
                Thread.sleep(1700);
                if (!win.isShowing()) continue;
                var capture = new java.awt.Robot(gc.getDevice()).createMultiResolutionScreenCapture(win.getBounds());
                img = (java.awt.image.BufferedImage)capture.getResolutionVariants().getLast();
                java.awt.EventQueue.invokeAndWait(() -> win.setAlwaysOnTop(false));
              } else {
                // The splash can disappear before Robot reads the desktop. Paint
                // this actual window at native resolution on the event thread.
                var transform = gc.getDefaultTransform();
                var buffer = new java.awt.image.BufferedImage(
                    (int)Math.ceil(win.getWidth()*transform.getScaleX()),
                    (int)Math.ceil(win.getHeight()*transform.getScaleY()),
                    java.awt.image.BufferedImage.TYPE_INT_RGB);
                java.awt.EventQueue.invokeAndWait(() -> {
                  var g = buffer.createGraphics();
                  g.transform(transform);
                  win.paint(g);
                  g.dispose();
                });
                img = buffer;
              }
              String prefix = path + (frame ? "" : "-splash");
              javax.imageio.ImageIO.write(img, "png", new java.io.File(prefix + ".png"));
              if (frame) {
                Files.writeString(Path.of(prefix + ".txt"), gc.getDefaultTransform() + "\n"
                    + javax.swing.UIManager.getFont("Label.font") + "\n"
                    + java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints"));
                return;
              }
              splash = true;
            }
          }
        } catch (Exception e) { e.printStackTrace(); }
      });
    }
  }

  private final Node root = new Node(null, "");

  public Preferences userRoot() { return root; }
  public Preferences systemRoot() { return root; }

  private static final class Node extends AbstractPreferences {
    private final Map<String, String> values = new HashMap<>();
    private final Path port = Path.of(System.getProperty("com.eteks.sweethome3d.preferencesFolder"), "port");

    Node(Node parent, String name) { super(parent, name); }
    protected void putSpi(String key, String value) {
      values.put(key, value);
      if (key.equals("singleInstancePort")) {
        try { Files.writeString(port, value); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
      }
    }
    protected String getSpi(String key) {
      if (key.equals("singleInstancePort") && Files.exists(port)) {
        try { return Files.readString(port); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
      }
      return values.get(key);
    }
    protected void removeSpi(String key) {
      values.remove(key);
      if (key.equals("singleInstancePort")) {
        try { Files.deleteIfExists(port); }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
      }
    }
    protected void removeNodeSpi() { values.clear(); }
    protected String[] keysSpi() { return values.keySet().toArray(String[]::new); }
    protected String[] childrenNamesSpi() { return new String[0]; }
    protected AbstractPreferences childSpi(String name) { return new Node(this, name); }
    protected void syncSpi() {}
    protected void flushSpi() {}
  }
}
