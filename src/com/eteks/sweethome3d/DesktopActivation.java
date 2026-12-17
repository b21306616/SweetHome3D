package com.eteks.sweethome3d;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Windows launcher forwarding. Retain the existing desktop25 port and UTF-8 wire format. */
final class DesktopActivation {
  private static final String PORT = "singleInstancePort";
  private static final int TIMEOUT = 3000;

  private DesktopActivation() {}

  static boolean forward(Preferences node, String[] args) {
    int port = node.getInt(PORT, -1);
    if (port < 1 || port > 65535) return false;
    try (Socket socket = new Socket()) {
      socket.connect(new InetSocketAddress("127.0.0.1", port), TIMEOUT);
      socket.getOutputStream().write((String.join("\t", args) + "\t\n").getBytes(StandardCharsets.UTF_8));
      return true;
    } catch (IOException ex) {
      return false; // Stale port after an unexpected exit.
    }
  }

  static void listen(Preferences node, Consumer<String[]> activate) {
    try {
      ServerSocket server = new ServerSocket(0, 0, InetAddress.getByName("127.0.0.1"));
      int port = server.getLocalPort();
      try {
        node.putInt(PORT, port);
        node.flush();
      } catch (BackingStoreException ex) {
        server.close();
        return;
      }
      Runtime.getRuntime().addShutdownHook(new Thread(() -> {
        try {
          server.close();
          if (node.getInt(PORT, -1) == port) {
            node.remove(PORT);
            node.flush();
          }
        } catch (BackingStoreException | IOException ex) {
          // A stale port is harmless on the next launch.
        }
      }, "Desktop activation cleanup"));
      Thread.ofPlatform().daemon().name("Desktop activation").start(() -> {
        while (!server.isClosed()) {
          try (Socket client = server.accept()) {
            client.setSoTimeout(TIMEOUT);
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            String line = in.readLine();
            if (line != null) activate.accept(line.isEmpty() ? new String[0] : line.split("\t"));
          } catch (IOException ex) {
            // An interrupted launch must not stop subsequent Explorer activations.
          }
        }
      });
    } catch (IOException ex) {
      // A desktop without loopback access can still open files independently.
    }
  }
}
