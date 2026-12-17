package com.eteks.sweethome3d;

import java.net.Socket;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.prefs.AbstractPreferences;

/** Exercise the Windows activation protocol without publishing a port in the user's registry. */
public final class ActivationTest {
  public static void check() throws Exception {
    var node = new IsolatedNode();
    var activations = new LinkedBlockingQueue<String[]>();
    DesktopActivation.listen(node, activations::add);
    // An abandoned connection must not take down the listener.
    try (var socket = new Socket("127.0.0.1", node.getInt("singleInstancePort", -1))) {
      socket.shutdownOutput();
    }
    for (var args : new String[][] {{"-open", "C:\\A room #1\\\u0414\u043e\u043c.sh3d"}, {}, {"project.sh3d"}}) {
      if (!DesktopActivation.forward(node, args) || !Arrays.equals(args, activations.poll(5, TimeUnit.SECONDS))) {
        throw new AssertionError("Lost activation " + Arrays.toString(args));
      }
    }
    System.out.println("Desktop file forwarding and reactivation passed.");
  }

  private static final class IsolatedNode extends AbstractPreferences {
    private final java.util.Map<String, String> entries = new java.util.HashMap<>();
    IsolatedNode() { super(null, ""); }
    protected void putSpi(String key, String value) { entries.put(key, value); }
    protected String getSpi(String key) { return entries.get(key); }
    protected void removeSpi(String key) { entries.remove(key); }
    protected void removeNodeSpi() { entries.clear(); }
    protected String[] keysSpi() { return entries.keySet().toArray(String[]::new); }
    protected String[] childrenNamesSpi() { return new String[0]; }
    protected AbstractPreferences childSpi(String name) { throw new UnsupportedOperationException(); }
    protected void syncSpi() {}
    protected void flushSpi() {}
  }
}
