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
  public static final Color MUTED = new Color(0x59636E);
  public static final Color TEAL = new Color(0x087D73);
  public static final Color LINE = new Color(0xD0D7DE);
  public static final Color CANVAS = new Color(0xF6F8FA);
  static final Color DOCUMENT_INK = new Color(0x172D3C);
  private static Font documentFont;
  private static float textScale = 1;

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
    // Preserve the document fallback used by earlier versions, even if the
    // Windows UI font, accessibility setting or display changes.
    documentFont = inter("Regular-16");
    inter("Bold-20");
    Font system = UIManager.getLookAndFeelDefaults().getFont("defaultFont");
    if (system == null) system = UIManager.getFont("Label.font");
    textScale = Math.max(1f, system.getSize2D() / 12f) * SwingTools.getResolutionScale();
    UIManager.put("defaultFont", resource("Segoe UI",14));
    UIManager.put("ToolTip.font", resource("Segoe UI",13));
    UIManager.put("TitledBorder.font", resource("Segoe UI Semibold",16));
    UIManager.put("TableHeader.font", resource("Segoe UI Semibold",13));
    UIManager.put("OptionPane.buttonFont", resource("Segoe UI",14));
    UIManager.put("OptionPane.messageFont", resource("Segoe UI",14));
  }

  private static javax.swing.plaf.FontUIResource resource(String family, int size) {
    return new javax.swing.plaf.FontUIResource(type(family,size));
  }

  public static Font type(String family, float size) {
    // StyleContext supplies a composite font for scripts missing from Segoe UI.
    Font font = javax.swing.text.StyleContext.getDefaultStyleContext().getFont(family,Font.PLAIN,14);
    return font.deriveFont(Math.max(1f,Math.round(size * textScale)));
  }

  public static Font secondaryFont() { return type("Segoe UI",13); }

  static boolean hasDocumentStyle() {
    return documentFont != null;
  }

  static boolean isDocumentFont(Font font) {
    return documentFont != null && font == documentFont;
  }

  static Font documentFont(Font fallback) {
    return documentFont != null ? documentFont : fallback;
  }

  private static Font inter(String name) {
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
    label.setFont(type(size >= 32 ? "Segoe UI Light" : "Segoe UI Semibold",size));
    label.setForeground(INK);
    return label;
  }

  public static void primary(JButton button) {
    button.setBackground(TEAL);
    button.setForeground(Color.WHITE);
    button.setFont(type("Segoe UI Semibold",14));
    button.putClientProperty("FlatLaf.style", "hoverBackground: #09665e; pressedBackground: #08544f; focusedBackground: #087d73");
  }

  static Border section(String text) {
    return BorderFactory.createCompoundBorder(
        BorderFactory.createTitledBorder(BorderFactory.createMatteBorder(1,0,0,0,LINE),
            text, 0, 0, type("Segoe UI Semibold",16), INK),
        BorderFactory.createEmptyBorder(6,8,8,8));
  }

  /** Restore non-modal photo and movie windows in the owner's work area. */
  static void placeMediaDialog(JDialog dialog, Component owner, Number x, Number y,
                               Number width, Number height) {
    Rectangle screen = workArea(owner);
    int w = Math.min(screen.width,Math.max(dialog.getWidth(),width == null ? 0 : width.intValue()));
    int h = Math.min(screen.height,Math.max(dialog.getHeight(),height == null ? 0 : height.intValue()));
    dialog.setSize(w,h);
    if (x != null && y != null && screen.contains(new Rectangle(x.intValue(),y.intValue(),w,h))) {
      dialog.setLocation(x.intValue(),y.intValue());
    } else if (owner != null) {
      int right = screen.x+screen.width-w;
      int bottom = screen.y+screen.height-h;
      dialog.setLocation(Math.max(screen.x,Math.min(right,owner.getX()+owner.getWidth()+8)),
          Math.max(screen.y,Math.min(bottom,owner.getY()+32)));
    } else {
      dialog.setLocationRelativeTo(null);
    }
  }

  /** Keep option buttons in view on small screens, including at high DPI. */
  static JComponent fit(JComponent content) {
    return fit(content,KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow());
  }

  public static Rectangle workArea(Component owner) {
    GraphicsConfiguration gc = owner == null ? null : owner.getGraphicsConfiguration();
    if (gc == null) return GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
    Rectangle bounds = gc.getBounds();
    Insets i = Toolkit.getDefaultToolkit().getScreenInsets(gc);
    return new Rectangle(bounds.x+i.left,bounds.y+i.top,
        bounds.width-i.left-i.right,bounds.height-i.top-i.bottom);
  }

  /** AWT may center a large dialog over the taskbar or beside its parent.
   * Constrain the packed window to the owner's monitor, including negative origins. */
  static void constrainToWorkArea(Window window, Component owner) {
    Rectangle work = workArea(owner != null ? owner : window);
    Rectangle b = window.getBounds();
    if (!work.contains(b)) {
      int width = Math.min(b.width,work.width);
      int height = Math.min(b.height,work.height);
      int x = Math.max(work.x,Math.min(b.x,work.x + work.width - width));
      int y = Math.max(work.y,Math.min(b.y,work.y + work.height - height));
      window.setBounds(x,y,width,height);
    }
  }

  static JComponent fit(JComponent content, Component owner) {
    return fit(content,owner,0);
  }

  static int contentHeight(Rectangle screen) {
    return screen.height - Math.round(158 * textScale);
  }

  static JComponent fit(JComponent content, Component owner, int headerHeight) {
    Rectangle screen = workArea(owner);
    Dimension d = content.getPreferredSize();
    int width = Math.max(280, screen.width - Math.round(100*textScale));
    int height = Math.max(80, contentHeight(screen) - headerHeight);
    if (d.width <= width && d.height <= height) return content;
    JScrollPane pane = new JScrollPane(content);
    pane.setBorder(BorderFactory.createEmptyBorder());
    pane.getHorizontalScrollBar().setUnitIncrement(24);
    // Keep the focused input visible when tabbing through a long form.
    pane.addHierarchyListener(new java.awt.event.HierarchyListener() {
      private final java.beans.PropertyChangeListener focus = e -> {
        if (e.getNewValue() instanceof JComponent field && SwingUtilities.isDescendingFrom(field,content)) {
          field.scrollRectToVisible(new Rectangle(0,0,field.getWidth(),field.getHeight()));
        }
      };
      public void hierarchyChanged(java.awt.event.HierarchyEvent e) {
        if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
          var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
          if (pane.isShowing()) manager.addPropertyChangeListener("focusOwner",focus);
          else manager.removePropertyChangeListener("focusOwner",focus);
        }
      }
    });
    pane.getVerticalScrollBar().setUnitIncrement(24);
    pane.setPreferredSize(new Dimension(Math.min(width,d.width+24), Math.min(height,d.height+24)));
    return pane;
  }
}
