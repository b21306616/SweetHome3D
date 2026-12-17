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
