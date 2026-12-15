package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.io.InputStream;
import javax.swing.*;
import javax.swing.border.Border;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

/** Desktop appearance. Document typography and print colors live outside this theme. */
public final class StudioTheme {
  public static final Color INK = new Color(0x12324B);
  public static final Color MUTED = new Color(0x596B79);
  public static final Color TEAL = new Color(0x087D73);
  public static final Color LINE = new Color(0xDDE4E7);
  public static final Color CANVAS = new Color(0xF5F6F4);
  private static Font bold;

  private StudioTheme() {}

  public static void install() throws Exception {
    String laf = System.getProperty("swing.defaultlaf");
    try {
      if (laf != null) {
        UIManager.setLookAndFeel(laf);
        return;
      }
      FlatLaf.registerCustomDefaultsSource("com.eteks.sweethome3d.swing.studio", StudioTheme.class.getClassLoader());
      UIManager.setLookAndFeel(new FlatLightLaf());
      UIManager.put("ClassLoader", StudioTheme.class.getClassLoader());
    } catch (Exception | LinkageError failure) {
      failure.printStackTrace();
      UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
      return;
    }
    Font regular = font("Regular-16");
    bold = font("Bold-20");
    UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(regular.deriveFont(13f)));
  }

  private static Font font(String name) {
    try (InputStream stream = StudioTheme.class.getResourceAsStream(
        "/com/sm/sweethome3d/sourceforge/resources/fonts/Inter-" + name + ".ttf")) {
      Font font = Font.createFont(Font.TRUETYPE_FONT, stream);
      GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
      // Swing composite fonts retain system fallback glyphs.
      return javax.swing.text.StyleContext.getDefaultStyleContext()
          .getFont(font.getFamily(), name.startsWith("Bold") ? Font.BOLD : Font.PLAIN, 13);
    } catch (Exception ex) {
      return UIManager.getFont("Label.font");
    }
  }

  public static JLabel heading(String text, float size) {
    JLabel label = new JLabel(text);
    label.setFont((bold != null ? bold : label.getFont()).deriveFont(Font.BOLD, size));
    label.setForeground(INK);
    return label;
  }

  public static void primary(JButton button) {
    button.setBackground(TEAL);
    button.setForeground(Color.WHITE);
    button.setFont(button.getFont().deriveFont(Font.BOLD));
    button.putClientProperty("FlatLaf.style", "hoverBackground: #09665e; pressedBackground: #08544f; focusedBackground: #087d73");
  }

  static Border section(String text) {
    return BorderFactory.createCompoundBorder(
        BorderFactory.createTitledBorder(BorderFactory.createMatteBorder(1,0,0,0,LINE),
            text, 0, 0, heading(text, 13).getFont(), INK),
        BorderFactory.createEmptyBorder(5,6,6,6));
  }

  /** Keep option buttons in view on small screens, including at high DPI. */
  static JComponent fit(JComponent content) {
    Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    Dimension d = content.getPreferredSize();
    int width = Math.max(280, screen.width - 112);
    int height = Math.max(160, screen.height - 164);
    if (d.width <= width && d.height <= height) return content;
    JScrollPane pane = new JScrollPane(content);
    pane.setBorder(BorderFactory.createEmptyBorder());
    pane.getVerticalScrollBar().setUnitIncrement(24);
    pane.setPreferredSize(new Dimension(Math.min(width,d.width+24), Math.min(height,d.height+24)));
    return pane;
  }
}
