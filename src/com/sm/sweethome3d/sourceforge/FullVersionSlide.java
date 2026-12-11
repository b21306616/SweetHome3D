/*
 * FullVersionSlide.java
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

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.font.TextAttribute;
import java.awt.geom.Arc2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;

import com.eteks.sweethome3d.model.UserPreferences;

/**
 * Last slide of the onboarding presenting Sweet Home 3D full version,
 * with a button opening its web page and a link closing the onboarding.
 * It uses the colors, fonts and button of the other slides.
 */
class FullVersionSlide extends JPanel {
  static final String KEY_PREFIX = "FULL_VERSION";

  // Images displayed in a loop, named slide_1.png, slide_2.png...
  private static final String IMAGES_PATH       = "resources/onboarding/slide_";
  private static final int    MAX_IMAGE_COUNT   = 20;

  private static final float CONTENT_TOP_RATIO    = 0.196f;
  private static final int   CONTENT_MIN_GAP      = 24;
  private static final int   TITLE_MARGIN         = 19;
  private static final int   DESCRIPTION_MARGIN   = 38;
  private static final float SUBTITLE_FONT_SIZE   = 20;
  private static final int   SUBTITLE_MARGIN      = 22;
  private static final int   FEATURE_ICON_SIZE    = 18;
  private static final int   FEATURE_ICON_GAP     = 12;
  private static final int   FEATURE_SPACING      = 20;
  private static final float BUTTON_MIN_FONT_SIZE = 12;
  private static final int   LINK_MIN_GAP         = 14;
  private static final float MIN_GAP_SCALE        = 0.3f;

  private final UserPreferences                 preferences;
  private final JTextArea                       tagTextArea;
  private final JTextArea                       titleTextArea;
  private final JTextArea                       descriptionTextArea;
  private final JTextArea                       subtitleTextArea;
  private final FeatureIcon []                  featureIcons;
  private final JTextArea []                    featureTextAreas;
  private final ShapedButton                    discoverButton;
  private final Font                            discoverButtonFont;
  private final JLabel                          continueLabel;
  private final OnboardingDialog.PaginationDots paginationDots;

  FullVersionSlide(UserPreferences preferences, int slideCount,
                   ActionListener discoverListener, final ActionListener continueListener) {
    super(null);
    this.preferences = preferences;
    setBackground(OnboardingDialog.BACKGROUND);

    // Tag may be displayed on more than one line, as it's longer than in the other slides
    this.tagTextArea = OnboardingDialog.createTextArea(OnboardingDialog.loadInterFont("Inter-Bold-24.ttf",
        OnboardingDialog.TAG_FONT_SIZE, true), OnboardingDialog.ACCENT);
    this.tagTextArea.setText(getLocalizedString(KEY_PREFIX));
    Font textFont = OnboardingDialog.loadInterFont("Inter-Regular-16.ttf", OnboardingDialog.DESCRIPTION_FONT_SIZE, false);
    this.titleTextArea = OnboardingDialog.createTextArea(OnboardingDialog.loadInterFont("Inter-Bold-32.ttf",
        OnboardingDialog.TITLE_FONT_SIZE, true), OnboardingDialog.TITLE_COLOR);
    this.titleTextArea.setText(getLocalizedString(KEY_PREFIX + "_title"));
    this.descriptionTextArea = OnboardingDialog.createTextArea(textFont, Color.BLACK);
    this.descriptionTextArea.setText(getLocalizedString(KEY_PREFIX + "_description"));
    this.subtitleTextArea = OnboardingDialog.createTextArea(
        OnboardingDialog.loadInterFont("Inter-Bold-20.ttf", SUBTITLE_FONT_SIZE, true), Color.BLACK);
    this.subtitleTextArea.setText(getLocalizedString(KEY_PREFIX + "_subtitle"));

    FeatureIcon.Type [] iconTypes = FeatureIcon.Type.values();
    this.featureIcons = new FeatureIcon [iconTypes.length];
    this.featureTextAreas = new JTextArea [iconTypes.length];
    for (int i = 0; i < iconTypes.length; i++) {
      this.featureIcons [i] = new FeatureIcon(iconTypes [i]);
      this.featureTextAreas [i] = OnboardingDialog.createTextArea(textFont, Color.BLACK);
      this.featureTextAreas [i].setText(getLocalizedString(KEY_PREFIX + "_feature" + (i + 1)));
    }

    this.discoverButton = OnboardingDialog.createButton(getLocalizedString(KEY_PREFIX + "_discover"));
    this.discoverButtonFont = this.discoverButton.getFont();
    this.discoverButton.addActionListener(discoverListener);

    Map<TextAttribute, Object> underline = new HashMap<TextAttribute, Object>();
    underline.put(TextAttribute.UNDERLINE, TextAttribute.UNDERLINE_ON);
    this.continueLabel = new JLabel(getLocalizedString(KEY_PREFIX + "_continue"), JLabel.CENTER);
    this.continueLabel.setFont(textFont.deriveFont(underline));
    this.continueLabel.setForeground(Color.BLACK);
    this.continueLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    this.continueLabel.addMouseListener(new MouseAdapter() {
        @Override
        public void mouseClicked(MouseEvent ev) {
          continueListener.actionPerformed(null);
        }
      });

    this.paginationDots = new OnboardingDialog.PaginationDots(slideCount);
    this.paginationDots.setActiveDot(slideCount - 1);

    add(this.tagTextArea);
    add(this.titleTextArea);
    add(this.descriptionTextArea);
    add(this.subtitleTextArea);
    for (int i = 0; i < this.featureIcons.length; i++) {
      add(this.featureIcons [i]);
      add(this.featureTextAreas [i]);
    }
    add(this.discoverButton);
    add(this.continueLabel);
    add(this.paginationDots);
  }

  @Override
  public void doLayout() {
    int width = getWidth();
    int height = getHeight();
    int paddingX = OnboardingDialog.PADDING_X;
    int paddingY = OnboardingDialog.PADDING_Y;
    int contentWidth = Math.max(0, width - 2 * paddingX);
    int featureTextWidth = Math.max(0, contentWidth - FEATURE_ICON_SIZE - FEATURE_ICON_GAP);

    // Button and dots at the same place as in the other slides, link between them
    int buttonWidth = Math.round(width * OnboardingDialog.BUTTON_WIDTH_RATIO);
    // Keep the height of the other slides button even if its font is reduced to fit
    this.discoverButton.setFont(this.discoverButtonFont);
    int buttonHeight = this.discoverButton.getPreferredSize().height;
    this.discoverButton.setFont(getFittingFont(this.discoverButtonFont, this.discoverButton.getText(),
        buttonWidth - this.discoverButton.getInsets().left - this.discoverButton.getInsets().right));
    Dimension dotsSize = this.paginationDots.getPreferredSize();
    int linkHeight = this.continueLabel.getPreferredSize().height;
    int dotsY = height - OnboardingDialog.DOTS_BOTTOM - dotsSize.height;
    int buttonY = height - Math.round(height * OnboardingDialog.BUTTON_BOTTOM_RATIO) - buttonHeight;
    // Move button up if the link doesn't fit between button and dots
    buttonY = Math.min(buttonY, dotsY - 2 * LINK_MIN_GAP - linkHeight - buttonHeight);
    int linkY = buttonY + buttonHeight + (dotsY - buttonY - buttonHeight - linkHeight) / 2;

    int tagHeight = getWrappedHeight(this.tagTextArea, contentWidth);
    this.tagTextArea.setBounds(paddingX, paddingY, contentWidth, tagHeight);

    // Texts between tag and button, with gaps reduced proportionally when space is missing
    int titleHeight = getWrappedHeight(this.titleTextArea, contentWidth);
    int descriptionHeight = getWrappedHeight(this.descriptionTextArea, contentWidth);
    int subtitleHeight = getWrappedHeight(this.subtitleTextArea, contentWidth);
    int [] featureHeights = new int [this.featureTextAreas.length];
    int textsHeight = titleHeight + descriptionHeight + subtitleHeight;
    for (int i = 0; i < featureHeights.length; i++) {
      featureHeights [i] = getWrappedHeight(this.featureTextAreas [i], featureTextWidth);
      textsHeight += featureHeights [i];
    }
    int tagBottom = paddingY + tagHeight;
    int gapsHeight = 2 * CONTENT_MIN_GAP + TITLE_MARGIN + DESCRIPTION_MARGIN + SUBTITLE_MARGIN
        + (featureHeights.length - 1) * FEATURE_SPACING;
    int availableHeight = buttonY - tagBottom - textsHeight;
    float gapScale = availableHeight < gapsHeight
        ? Math.max(MIN_GAP_SCALE, (float)availableHeight / gapsHeight)
        : 1;
    int contentGap = Math.round(CONTENT_MIN_GAP * gapScale);
    int titleMargin = Math.round(TITLE_MARGIN * gapScale);
    int descriptionMargin = Math.round(DESCRIPTION_MARGIN * gapScale);
    int subtitleMargin = Math.round(SUBTITLE_MARGIN * gapScale);
    int featureSpacing = Math.round(FEATURE_SPACING * gapScale);
    int contentHeight = textsHeight + titleMargin + descriptionMargin + subtitleMargin
        + (featureHeights.length - 1) * featureSpacing;

    int y = Math.max(tagBottom + contentGap,
        Math.min(Math.round(height * CONTENT_TOP_RATIO), buttonY - contentGap - contentHeight));
    this.titleTextArea.setBounds(paddingX, y, contentWidth, titleHeight);
    y += titleHeight + titleMargin;
    this.descriptionTextArea.setBounds(paddingX, y, contentWidth, descriptionHeight);
    y += descriptionHeight + descriptionMargin;
    this.subtitleTextArea.setBounds(paddingX, y, contentWidth, subtitleHeight);
    y += subtitleHeight + subtitleMargin;
    for (int i = 0; i < featureHeights.length; i++) {
      if (i > 0) {
        y += featureSpacing;
      }
      // Center icon on the first line of its text
      int lineHeight = this.featureTextAreas [i].getFontMetrics(this.featureTextAreas [i].getFont()).getHeight();
      this.featureIcons [i].setBounds(paddingX, y + (lineHeight - FEATURE_ICON_SIZE) / 2,
          FEATURE_ICON_SIZE, FEATURE_ICON_SIZE);
      this.featureTextAreas [i].setBounds(paddingX + FEATURE_ICON_SIZE + FEATURE_ICON_GAP, y,
          featureTextWidth, featureHeights [i]);
      y += featureHeights [i];
    }
    // In very small windows, move bottom group down rather than overlapping texts
    int overflow = y + contentGap - buttonY;
    if (overflow > 0) {
      buttonY += overflow;
      linkY += overflow;
      dotsY += overflow;
    }

    this.discoverButton.setBounds((width - buttonWidth) / 2, buttonY, buttonWidth, buttonHeight);
    this.continueLabel.setBounds(paddingX, linkY, contentWidth, linkHeight);
    this.paginationDots.setBounds((width - dotsSize.width) / 2, dotsY, dotsSize.width, dotsSize.height);
  }

  /**
   * Returns the resource paths of the images of this slide, found in the order
   * slide_1.png, slide_2.png... until a number is missing.
   */
  static String [] getImages() {
    List<String> images = new ArrayList<String>();
    for (int i = 1; i <= MAX_IMAGE_COUNT; i++) {
      String image = IMAGES_PATH + i + ".png";
      if (OnboardingDialog.class.getResource(image) == null) {
        break;
      }
      images.add(image);
    }
    return images.toArray(new String [images.size()]);
  }

  private String getLocalizedString(String key) {
    return this.preferences.getLocalizedString(OnboardingDialog.class, key);
  }

  private static int getWrappedHeight(JTextArea textArea, int width) {
    // A text area computes its wrapped preferred height from its current width
    textArea.setSize(width, Short.MAX_VALUE);
    return textArea.getPreferredSize().height;
  }

  /**
   * Returns <code>font</code> reduced if needed to display <code>text</code> on one line
   * in the given <code>width</code>, for languages with longer texts.
   */
  private Font getFittingFont(Font font, String text, int width) {
    Font fittingFont = font;
    FontMetrics metrics = getFontMetrics(fittingFont);
    while (metrics.stringWidth(text) > width
        && fittingFont.getSize2D() > BUTTON_MIN_FONT_SIZE) {
      fittingFont = fittingFont.deriveFont(fittingFont.getSize2D() - 1);
      metrics = getFontMetrics(fittingFont);
    }
    return fittingFont;
  }

  /**
   * Outlined icon displayed in front of each feature, drawn in a 24 x 24 grid.
   */
  private static class FeatureIcon extends JComponent {
    enum Type {LAYOUT, CUBE, LIST, HOUSE}

    private static final float GRID_SIZE    = 24;
    private static final float STROKE_WIDTH = 1.8f;

    private final Type type;

    public FeatureIcon(Type type) {
      this.type = type;
    }

    @Override
    protected void paintComponent(Graphics g) {
      Graphics2D g2D = (Graphics2D)g.create();
      try {
        g2D.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2D.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float scale = Math.min(getWidth(), getHeight()) / GRID_SIZE;
        g2D.scale(scale, scale);
        g2D.setColor(OnboardingDialog.ACCENT);
        g2D.setStroke(new BasicStroke(STROKE_WIDTH, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (this.type) {
          case LAYOUT :
            g2D.draw(new Rectangle2D.Float(3, 3, 18, 18));
            g2D.draw(new Line2D.Float(3, 8, 21, 8));
            g2D.draw(new Line2D.Float(9, 8, 9, 21));
            break;
          case CUBE :
            GeneralPath cube = new GeneralPath();
            cube.moveTo(12, 2.5f);
            cube.lineTo(20.5f, 7);
            cube.lineTo(20.5f, 17);
            cube.lineTo(12, 21.5f);
            cube.lineTo(3.5f, 17);
            cube.lineTo(3.5f, 7);
            cube.closePath();
            cube.moveTo(3.5f, 7);
            cube.lineTo(12, 11.5f);
            cube.lineTo(20.5f, 7);
            cube.moveTo(12, 11.5f);
            cube.lineTo(12, 21.5f);
            g2D.draw(cube);
            break;
          case LIST :
            g2D.draw(new Line2D.Float(4, 6.5f, 20, 6.5f));
            g2D.draw(new Line2D.Float(4, 12, 20, 12));
            g2D.draw(new Line2D.Float(4, 17.5f, 20, 17.5f));
            break;
          case HOUSE :
            GeneralPath house = new GeneralPath();
            house.moveTo(9, 21);
            house.lineTo(3.5f, 21);
            house.lineTo(3.5f, 10);
            house.lineTo(12, 3);
            house.lineTo(20.5f, 10);
            house.lineTo(20.5f, 21);
            house.lineTo(15, 21);
            house.lineTo(15, 17);
            house.append(new Arc2D.Float(9, 14, 6, 6, 0, 180, Arc2D.OPEN), true);
            house.lineTo(9, 21);
            g2D.draw(house);
            break;
        }
      } finally {
        g2D.dispose();
      }
    }
  }
}
