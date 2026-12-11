/*
 * ShapedButton.java
 *
 * Sweet Home 3D, Copyright (c) 2026 Space Mushrooms <info@sweethome3d.com>
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA 02111-1307 USA
 */
package com.sm.sweethome3d.sourceforge;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.RoundRectangle2D;

import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;
import javax.swing.plaf.basic.BasicButtonUI;

/**
 * A button that paints its own background shape and colors, whatever the look and feel.
 * It uses a basic UI so that platform styles (like Mac OS X segmented buttons)
 * don't apply to it.
 */
class ShapedButton extends JButton {
  private final Color background;
  private final Color rolloverBackground;
  private final Color pressedBackground;

  ShapedButton(String text, Color background, Color rolloverBackground, Color pressedBackground, Color foreground) {
    super(text);
    this.background = background;
    this.rolloverBackground = rolloverBackground;
    this.pressedBackground = pressedBackground;
    setForeground(foreground);
    setContentAreaFilled(false);
    setBorderPainted(false);
    setFocusPainted(false);
    setFocusable(false);
    setOpaque(false);
    setRolloverEnabled(true);
    // Replace look and feel border to get the same insets on all platforms
    setBorder(BorderFactory.createEmptyBorder(4, 14, 4, 14));
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
  }

  /**
   * Keeps a basic UI even after a look and feel change.
   */
  @Override
  public void updateUI() {
    setUI(new BasicButtonUI());
  }

  /**
   * Returns the shape filled behind the text of this button.
   * The default shape is a pill which ends are half circles.
   */
  protected Shape getButtonShape(float width, float height) {
    return new RoundRectangle2D.Float(0, 0, width, height, height, height);
  }

  @Override
  protected void paintComponent(Graphics g) {
    Graphics2D g2D = (Graphics2D)g.create();
    try {
      g2D.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      ButtonModel model = getModel();
      if (model.isPressed() && model.isArmed()) {
        g2D.setColor(this.pressedBackground);
      } else if (model.isRollover()) {
        g2D.setColor(this.rolloverBackground);
      } else {
        g2D.setColor(this.background);
      }
      g2D.fill(getButtonShape(getWidth(), getHeight()));
    } finally {
      g2D.dispose();
    }
    // Let the basic UI paint the text
    super.paintComponent(g);
  }

  /**
   * Accepts clicks only inside the shape of this button.
   */
  @Override
  public boolean contains(int x, int y) {
    return getButtonShape(getWidth(), getHeight()).contains(x, y);
  }
}
