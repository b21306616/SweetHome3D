/*
 * ToolbarButton.java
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
import java.awt.Font;

import javax.swing.BorderFactory;

/**
 * Button displayed at the right edge of the main toolbar: white text
 * on a blue pill shape.
 */
class ToolbarButton extends ShapedButton {
  private static final Color BACKGROUND          = new Color(0x1D5FF9);
  private static final Color ROLLOVER_BACKGROUND = new Color(0x1B59EA);
  private static final Color PRESSED_BACKGROUND  = new Color(0x1850D2);
  private static final int   PADDING_Y           = 6;
  private static final int   PADDING_X           = 18;
  // Font size reduction from the default font of the look and feel
  private static final float FONT_SIZE_DELTA     = -1.5f;

  ToolbarButton(String text) {
    super(text, BACKGROUND, ROLLOVER_BACKGROUND, PRESSED_BACKGROUND, Color.WHITE);
    setFont(getFont().deriveFont(Font.BOLD, getFont().getSize2D() + FONT_SIZE_DELTA));
    setBorder(BorderFactory.createEmptyBorder(PADDING_Y, PADDING_X, PADDING_Y, PADDING_X));
  }
}
