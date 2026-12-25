package com.eteks.sweethome3d.swing;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.DoubleConsumer;

import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.Timer;

import com.eteks.sweethome3d.model.Camera;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.viewcontroller.AerialView;
import com.eteks.sweethome3d.viewcontroller.AerialView.Preset;
import com.eteks.sweethome3d.viewcontroller.AerialView.Vector;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;

/** Painted in the canvas and preview layers, hit tested in logical Swing pixels. */
final class NavigationPanel {
  private enum Button { LEFT, RIGHT, UP, DOWN, IN, OUT, PAN, FIT, MENU, WALK, RETREAT }
  private static final Color INK = new Color(32, 66, 87);
  private static final Color LINE = new Color(178, 199, 208);
  private static final Color ACCENT = new Color(0, 136, 139);
  private static final Color ACTIVE = new Color(191, 239, 235);
  private static final Font FONT = new Font(Font.DIALOG, Font.PLAIN, 12);
  static final int AXES = 84;

  private final Home home;
  private final HomeController3D controller;
  private final Component canvas;
  private final Runnable refresh;
  private final DoubleConsumer zoom;
  private final Timer repeat = new Timer(40, e -> repeat());
  private final Map<Enum<?>, Shape> targets = new LinkedHashMap<>();
  private Enum<?> pressed, hover;
  private boolean pan, visible;
  private int width, height;
  private double scale;
  private Button zoomLimit;

  NavigationPanel(Home home, HomeController3D controller, Component canvas,
                  Runnable refresh, DoubleConsumer zoom) {
    this.home = home;
    this.controller = controller;
    this.canvas = canvas;
    this.refresh = refresh;
    this.zoom = zoom;
    repeat.setInitialDelay(300);
  }

  void cameraChanged() {
    zoomLimit = null;
  }

  private boolean aerial() {
    return home.getCamera() == home.getTopCamera();
  }

  boolean isPan() { return pan && visible && aerial(); }
  boolean isVisible() { return visible; }
  int getWidth() { return width; }
  int getHeight() { return height; }

  void setVisible(boolean visible) {
    this.visible = visible;
    if (!visible) cancel(true);
  }

  void cancel(boolean exitTool) {
    repeat.stop();
    pressed = hover = null;
    if (exitTool) pan = false;
    canvas.setCursor(isPan() ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : null);
    refresh.run();
  }

  boolean contains(int x, int y) {
    return visible && x >= 7 * scale && y >= 7 * scale && x < width - 6 * scale && y < height - 6 * scale;
  }

  private Enum<?> hit(int x, int y) {
    if (contains(x, y)) {
      for (var target : targets.entrySet()) {
        if (target.getValue().contains(x / scale, y / scale)) return target.getKey();
      }
    }
    return null;
  }

  void move(int x, int y) {
    Enum<?> target = hit(x, y);
    if (pressed != null && pressed != target) {
      cancel(false);
    } else if (hover != target) {
      hover = target;
      refresh.run();
    }
  }

  void press(int x, int y) {
    repeat.stop();
    hover = hit(x, y);
    pressed = enabled(hover) ? hover : null;
    if (pressed instanceof Preset preset) {
      controller.viewPreset(preset);
    } else if (pressed instanceof Button button) {
      switch (button) {
        case PAN -> {
          pan = !pan;
          canvas.setCursor(pan ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : null);
        }
        case FIT -> controller.fitHome(canvas.getWidth(), canvas.getHeight(), width, height);
        case MENU -> { /* Show on release so the press cannot also select an item. */ }
        default -> {
          step(button, 5);
          if (enabled(button) && button != zoomLimit) repeat.restart();
        }
      }
    }
    refresh.run();
  }

  void release(int x, int y) {
    repeat.stop();
    boolean show = pressed == Button.MENU && hit(x, y) == Button.MENU;
    pressed = null;
    refresh.run();
    if (show) showMenu();
  }

  private boolean enabled(Enum<?> target) {
    float pitch = home.getCamera().getPitch();
    if (target == Button.UP) return pitch > (aerial() ? 0 : -(float)Math.PI / 2);
    if (target == Button.DOWN) return pitch < (float)Math.PI / 2;
    return target != null;
  }

  private void repeat() {
    if (pressed instanceof Button button && enabled(button) && canvas.isShowing()) {
      step(button, 1.8); // 45 degrees per second at 25 ticks per second
    } else {
      repeat.stop();
    }
  }

  private void step(Button button, double degrees) {
    float angle = (float)Math.toRadians(degrees);
    switch (button) {
      case LEFT -> controller.rotateCameraYaw(-angle);
      case RIGHT -> controller.rotateCameraYaw(angle);
      case UP -> controller.rotateCameraPitch(-angle);
      case DOWN -> controller.rotateCameraPitch(angle);
      case WALK, RETREAT -> controller.moveCamera((float)(degrees * (button == Button.WALK ? 2.5 : -2.5)));
      case IN, OUT -> {
        double before = AerialView.distance(home.getCamera());
        zoom.accept(degrees / (button == Button.IN ? -5 : 5));
        zoomLimit = before == AerialView.distance(home.getCamera()) ? button : null;
        if (zoomLimit != null) {
          repeat.stop();
          refresh.run();
        }
      }
      default -> throw new IllegalStateException();
    }
  }

  private void showMenu() {
    JPopupMenu menu = new JPopupMenu();
    menu.setLightWeightPopupEnabled(false);
    for (Preset preset : Preset.values()) {
      JMenuItem item = menu.add(label(preset));
      item.addActionListener(e -> controller.viewPreset(preset));
    }
    menu.addSeparator();
    JMenuItem set = menu.add("Set current direction as Front");
    set.setEnabled(home.getCamera().getPitch() < (float)Math.PI / 2);
    set.addActionListener(e -> {
      controller.setFrontDirection(false);
      refresh.run();
    });
    JMenuItem reset = menu.add("Reset Front");
    reset.setEnabled(home.getProperty(AerialView.FRONT) != null);
    reset.addActionListener(e -> {
      controller.setFrontDirection(true);
      refresh.run();
    });
    Rectangle bounds = targets.get(Button.MENU).getBounds();
    menu.show(canvas, (int)(bounds.x * scale), (int)((bounds.y + bounds.height) * scale));
  }

  private static String label(Preset preset) {
    return switch (preset) {
      case FRONT -> "Front";
      case RIGHT -> "Right";
      case BACK -> "Back";
      case LEFT -> "Left";
      case TOP -> "Top";
    };
  }

  private String title() {
    Camera camera = home.getCamera();
    if (!AerialView.isParallel(camera)) return "Aerial angle";
    for (Preset preset : Preset.values()) {
      if ((camera.getPitch() > Math.PI / 4) == (preset == Preset.TOP)
          && Math.cos(camera.getYaw() - AerialView.yaw(home, preset)) > .999999) {
        return label(preset) + "  \u00b7  Ortho";
      }
    }
    return "Orthographic";
  }

  private static Graphics2D graphics(BufferedImage image, double size) {
    Graphics2D g = image.createGraphics();
    g.scale(image.getWidth() / size, image.getWidth() / size);
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    g.setFont(FONT);
    return g;
  }

  BufferedImage render(double dpi) {
    boolean compact = aerial() && canvas.getHeight() < 276 && canvas.getWidth() >= 315;
    int w = compact ? 338 : 200;
    int h = !aerial() ? 154 : compact ? 200 : 278;
    scale = Math.min(1, Math.min((double)canvas.getWidth() / w, (double)canvas.getHeight() / h));
    width = (int)Math.ceil(w * scale);
    height = (int)Math.ceil(h * scale);
    targets.clear();
    BufferedImage image = new BufferedImage(Math.max(1, (int)Math.round(width * dpi)),
        Math.max(1, (int)Math.round(height * dpi)), BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = graphics(image, w);
    g.setColor(new Color(24, 54, 70, 35));
    g.fillRoundRect(9, 12, w - 18, h - 18, 30, 30);
    g.setColor(new Color(248, 250, 251, 248));
    g.fillRoundRect(10, 10, w - 20, h - 20, 28, 28);
    g.setColor(LINE);
    g.drawRoundRect(10, 10, w - 20, h - 20, 28, 28);
    if (aerial()) {
      cube(g);
      button(g, Button.LEFT, 34, 100);
      button(g, Button.RIGHT, 166, 100);
      button(g, Button.UP, 100, 34);
      button(g, Button.DOWN, 100, 166);
      g.setColor(LINE);
      if (compact) g.drawLine(190, 25, 190, 175); else g.drawLine(20, 187, 180, 187);
      button(g, Button.OUT, compact ? 234 : 39, compact ? 54 : 209);
      button(g, Button.IN, compact ? 286 : 80, compact ? 54 : 209);
      button(g, Button.PAN, compact ? 234 : 121, compact ? 101 : 209);
      button(g, Button.FIT, compact ? 286 : 162, compact ? 101 : 209);
      Rectangle menu = compact ? new Rectangle(198, 136, 122, 36) : new Rectangle(18, 230, 164, 32);
      targets.put(Button.MENU, menu);
      paintButton(g, Button.MENU, menu);
      g.drawString(title(), menu.x + 9, menu.y + menu.height / 2 + 4);
      chevron(g, menu.x + menu.width - 14, menu.y + menu.height / 2, 0);
    } else {
      button(g, Button.WALK, 100, 36);
      button(g, Button.RETREAT, 100, 118);
      button(g, Button.LEFT, 38, 77);
      button(g, Button.RIGHT, 162, 77);
      button(g, Button.UP, 79, 77);
      button(g, Button.DOWN, 121, 77);
    }
    g.dispose();
    return image;
  }

  private void paintButton(Graphics2D g, Button button, Rectangle r) {
    boolean active = pressed == button || button == Button.PAN && pan;
    boolean hot = active || hover == button && enabled(button);
    g.setStroke(new BasicStroke(1));
    Shape box = new RoundRectangle2D.Double(r.x, r.y, r.width, r.height, 15, 15);
    g.setColor(hot ? ACTIVE : new Color(241, 245, 246));
    g.fill(box);
    g.setColor(hot ? ACCENT : LINE);
    g.draw(box);
    g.setColor(!enabled(button) || button == zoomLimit ? LINE : active ? ACCENT : INK);
    g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
  }

  private void button(Graphics2D g, Button button, int x, int y) {
    targets.put(button, new Rectangle(x - 19, y - 19, 38, 38));
    paintButton(g, button, new Rectangle(x - 16, y - 16, 32, 32));
    switch (button) {
      case LEFT -> chevron(g, x, y, 1);
      case RIGHT -> chevron(g, x, y, -1);
      case UP -> chevron(g, x, y, 2);
      case DOWN -> chevron(g, x, y, 0);
      case WALK, RETREAT -> {
        int sign = button == Button.WALK ? -1 : 1;
        chevron(g, x, y + sign * 3, sign == 1 ? 0 : 2);
        g.drawLine(x, y - sign * 8, x, y + sign * 6);
      }
      case IN, OUT -> {
        g.drawLine(x - 6, y, x + 6, y);
        if (button == Button.IN) g.drawLine(x, y - 6, x, y + 6);
      }
      case PAN -> {
        int[] px = {-4,-4,-3,-1,-1,0,2,2,3,5,5,6,7,7,5,0,-4,-8,-7,-4};
        int[] py = {0,-6,-7,-6,-8,-9,-8,-6,-7,-6,-4,-5,-4,4,7,7,5,0,-2,0};
        g.translate(x, y);
        g.setStroke(new BasicStroke(1.35f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawPolygon(px, py, px.length);
        for (int i = -1; i < 6; i += 3) g.drawLine(i, i == 5 ? -4 : -6, i, 0);
        g.translate(-x, -y);
      }
      case FIT -> {
        for (int i : new int[]{-1,1}) for (int j : new int[]{-1,1}) {
          g.drawLine(x + 8*i, y + 8*j, x + 4*i, y + 8*j);
          g.drawLine(x + 8*i, y + 8*j, x + 8*i, y + 4*j);
        }
        g.drawPolygon(new int[]{x-4,x,x+4,x+4,x-4}, new int[]{y,y-4,y,y+4,y+4}, 5);
      }
      default -> throw new IllegalStateException();
    }
  }

  private void chevron(Graphics2D g, int x, int y, int turns) {
    g.rotate(turns * Math.PI / 2, x, y);
    g.drawPolyline(new int[]{x-5,x,x+5}, new int[]{y-3,y+2,y-3}, 3);
    g.rotate(-turns * Math.PI / 2, x, y);
  }

  private void cube(Graphics2D g) {
    AerialView view = new AerialView(home.getCamera());
    double yaw = AerialView.yaw(home, Preset.FRONT);
    Vector front = new Vector(Math.sin(yaw), -Math.cos(yaw), 0);
    Vector right = new Vector(-Math.cos(yaw), -Math.sin(yaw), 0);
    Vector up = new Vector(0, 0, 1);
    face(g, view, Preset.FRONT, front, right, up);
    face(g, view, Preset.BACK, front.times(-1), right.times(-1), up);
    face(g, view, Preset.RIGHT, right, front.times(-1), up);
    face(g, view, Preset.LEFT, right.times(-1), front, up);
    face(g, view, Preset.TOP, up, right, front.times(-1));
  }

  private void face(Graphics2D g, AerialView view, Preset preset, Vector normal, Vector u, Vector v) {
    double facing = -normal.dot(view.forward);
    // Give the cube a little depth when two faces are aligned with the screen.
    double perspective = AerialView.isParallel(home.getCamera()) ? 0 : .10;
    if (facing <= perspective + .001) return;
    Path2D path = new Path2D.Double();
    for (int i = 0; i < 4; i++) {
      Vector corner = normal.plus(u.times(i == 0 || i == 3 ? -1 : 1)).plus(v.times(i < 2 ? -1 : 1));
      double size = 29 / (1 + perspective * corner.dot(view.forward));
      double x = 100 + size * corner.dot(view.right), y = 100 + size * corner.dot(view.down);
      if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
    }
    path.closePath();
    targets.put(preset, path);
    g.setColor(hover == preset ? ACTIVE : preset == Preset.TOP ? Color.WHITE
        : new Color(208 + (int)(29*facing), 221 + (int)(21*facing), 227 + (int)(18*facing)));
    g.fill(path);
    g.setColor(hover == preset ? ACCENT : LINE);
    g.draw(path);
    if (facing > .33) {
      Graphics2D text = (Graphics2D)g.create();
      text.clip(path);
      double size = 29 / (1 - perspective * facing);
      text.translate(100 + size * normal.dot(view.right), 100 + size * normal.dot(view.down));
      text.setColor(INK);
      text.setFont(FONT.deriveFont(Font.BOLD, 10f));
      if (preset != Preset.TOP) {
        text.shear(0, u.dot(view.down) / u.dot(view.right));
        text.scale(Math.min(1, 1.42 * u.dot(view.right)), 1);
      }
      String name = label(preset);
      text.drawString(name, -text.getFontMetrics().stringWidth(name) / 2, 4);
      text.dispose();
    }
  }

  BufferedImage axes(double dpi) {
    if (!aerial() || canvas.getWidth() < width + AXES && canvas.getHeight() < height + AXES) return null;
    int pixels = (int)Math.round(AXES * dpi);
    BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = graphics(image, AXES);
    AerialView view = new AerialView(home.getCamera());
    g.setFont(FONT.deriveFont(Font.BOLD, 11f));
    g.setStroke(new BasicStroke(1.8f));
    int[] x = {axisEnd(view.right.x()), axisEnd(view.right.y()), axisEnd(view.right.z())};
    int[] y = {axisEnd(view.down.x()), axisEnd(view.down.y()), axisEnd(view.down.z())};
    Color[] colors = {new Color(191, 49, 48), new Color(33, 121, 75), new Color(29, 89, 168)};
    // Draw the lines first so an axis facing the viewer keeps its label.
    for (int i = 0; i < 3; i++) {
      g.setColor(colors[i]);
      g.drawLine(40, 40, x[i], y[i]);
    }
    for (int i = 0; i < 3; i++) {
      g.setColor(colors[i]);
      g.fillOval(x[i] - 9, y[i] - 9, 18, 18);
      g.setColor(Color.WHITE);
      g.drawString("XYZ".substring(i, i + 1), x[i] - 4, y[i] + 4);
    }
    g.dispose();
    return image;
  }

  private static int axisEnd(double component) {
    return 40 + (int)Math.round(27 * component);
  }
}
