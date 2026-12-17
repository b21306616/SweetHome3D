package com.eteks.sweethome3d;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import javax.swing.*;

/** Check translated controls at the default and minimum sizes using an isolated profile. */
public final class WelcomeMatrix {
  private final SweetHome3D app = new SweetHome3D();
  private WelcomePane pane;

  public String[] languages() {
    return app.getUserPreferences().getSupportedLanguages();
  }

  public JFrame open(String lang) {
    app.getUserPreferences().setLanguage(lang);
    pane = new WelcomePane(app);
    pane.showWindow();
    return (JFrame)SwingUtilities.getWindowAncestor(pane);
  }

  public void check() {
    checkControls(pane);
    var first = app.getUserPreferences().getHomeExamples().getFirst();
    var card = findCard(pane, first.getName());
    if (card == null || card.getVisibleRect().height < card.getHeight() || card.getHeight() == 0) {
      throw new AssertionError("First example clipped in " + app.getUserPreferences().getLanguage()
          + " at " + pane.getSize());
    }
  }

  private static JButton findCard(Container parent, String name) {
    for (Component child : parent.getComponents()) {
      if (child instanceof JButton b && name.equals(b.getText())) return b;
      if (child instanceof Container c) {
        JButton result = findCard(c, name);
        if (result != null) return result;
      }
    }
    return null;
  }

  private static void checkControls(Container parent) {
    for (Component child : parent.getComponents()) {
      if (!child.isShowing()) continue;
      if (child instanceof JLabel || child instanceof AbstractButton) {
        Dimension needed = child.getPreferredSize();
        if (child.getWidth() < needed.width || child.getHeight() < needed.height) {
          throw new AssertionError("Clipped control " + child + " needs " + needed);
        }
      }
      if (child instanceof Container c) checkControls(c);
    }
  }
}
