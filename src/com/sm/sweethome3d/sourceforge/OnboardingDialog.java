/*
 * OnboardingDialog.java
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

import com.eteks.sweethome3d.tools.URLTools;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import javax.swing.WindowConstants;

import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.swing.SwingTools;

/**
 * Onboarding displayed to new users at first launch.
 * Its first slides reproduce the onboarding of the store versions: texts on the left
 * with a continue button and pagination dots, an image on the right.
 * When a web page is available for the full version, a last slide presents it.
 */
class OnboardingDialog extends JDialog {
  // Colors and sizes shared with FullVersionSlide
  static final Color BACKGROUND               = new Color(0xF5F5F5);
  private static final Color IMAGE_BACKGROUND = new Color(0xF0F0F0);
  static final Color ACCENT                   = new Color(0x1D5FF9);
  private static final Color ACCENT_ROLLOVER  = new Color(0x1B59EA);
  private static final Color ACCENT_PRESSED   = new Color(0x1850D2);
  static final Color TITLE_COLOR              = new Color(0x434343);
  private static final Color DOT_COLOR        = new Color(0, 0, 0, 0x4D);

  // Sizes in pixels matching the CSS of the store versions onboarding (1rem = 16px)
  static final int           PADDING_X              = 40;
  static final int           PADDING_Y              = 30;
  static final float         TAG_FONT_SIZE          = 24;
  private static final int   TAG_MARGIN_BOTTOM      = 10;
  static final float         TITLE_FONT_SIZE        = 32;
  private static final int   TITLE_MARGIN_BOTTOM    = 48;
  static final float         DESCRIPTION_FONT_SIZE  = 16;
  private static final int   DESCRIPTION_MARGIN     = 20;
  static final float         BUTTON_FONT_SIZE       = 20;
  private static final int   BUTTON_PADDING_Y       = 17;
  private static final int   BUTTON_PADDING_X       = 20;
  static final float         BUTTON_WIDTH_RATIO     = 0.9f;
  static final float         BUTTON_BOTTOM_RATIO    = 0.1f;
  static final int           DOTS_BOTTOM            = 35;
  private static final int   DOT_SIZE               = 12;
  private static final int   DOT_MARGIN             = 5;
  private static final int   FADE_DURATION          = 300;
  private static final int   CAROUSEL_DELAY         = 2500;
  private static final int   CAROUSEL_FADE_DURATION = 500;

  /**
   * Slides as {key prefix of localized texts, image file}.
   */
  private static final String [][] SLIDES = {
      {"PRECISE",    "1.png"},
      {"EXHAUSTIVE", "2.png"},
      {"ACCESSIBLE", "3.png"},
      {"ACCURATE",   "4.png"}};

  private final UserPreferences  preferences;
  private final String           fullVersionUrl;
  private final int              slideCount;
  private final JLabel           tagLabel;
  private final JTextArea        titleTextArea;
  private final JTextArea        descriptionTextArea;
  private final ShapedButton     continueButton;
  private final PaginationDots   paginationDots;
  private final SlideImage       slideImage;
  private final JPanel           textPanel;
  private final FullVersionSlide fullVersionSlide;
  private int                    currentSlide;

  /**
   * Creates the onboarding dialog. If <code>fullVersionUrl</code> isn't <code>null</code>,
   * the last slide presents the full version with a button opening this URL.
   */
  OnboardingDialog(Frame owner, UserPreferences preferences, final String fullVersionUrl) {
    super(owner, "", true);
    this.preferences = preferences;
    this.fullVersionUrl = fullVersionUrl;
    this.slideCount = SLIDES.length + (fullVersionUrl != null ? 1 : 0);
    this.tagLabel = new JLabel();
    this.tagLabel.setFont(loadInterFont("Inter-Bold-24.ttf", TAG_FONT_SIZE, true));
    this.tagLabel.setForeground(ACCENT);
    this.titleTextArea = createTextArea(loadInterFont("Inter-Bold-32.ttf", TITLE_FONT_SIZE, true), TITLE_COLOR);
    this.descriptionTextArea = createTextArea(loadInterFont("Inter-Regular-16.ttf", DESCRIPTION_FONT_SIZE, false), Color.BLACK);
    this.continueButton = createButton(getLocalizedString("continue"));
    this.continueButton.addActionListener(new ActionListener() {
        public void actionPerformed(ActionEvent ev) {
          showNextSlide();
        }
      });
    this.paginationDots = new PaginationDots(this.slideCount);
    this.slideImage = new SlideImage();
    // Decode images of next slides in background to display them without delay
    List<String> images = new ArrayList<String>();
    for (int i = 1; i < SLIDES.length; i++) {
      images.add("resources/onboarding/" + SLIDES [i][1]);
    }
    if (fullVersionUrl != null) {
      images.addAll(Arrays.asList(FullVersionSlide.getImages()));
    }
    this.slideImage.preloadImages(images);

    this.textPanel = new TextPanel();
    this.textPanel.add(this.tagLabel);
    this.textPanel.add(this.titleTextArea);
    this.textPanel.add(this.descriptionTextArea);
    this.textPanel.add(this.continueButton);
    this.textPanel.add(this.paginationDots);
    if (fullVersionUrl != null) {
      this.fullVersionSlide = new FullVersionSlide(preferences, this.slideCount,
          new ActionListener() {
            public void actionPerformed(ActionEvent ev) {
              showFullVersionPage();
            }
          },
          new ActionListener() {
            public void actionPerformed(ActionEvent ev) {
              dispose();
            }
          });
    } else {
      this.fullVersionSlide = null;
    }
    JPanel contentPane = new ContentPanel();
    setContentPane(contentPane);

    // Let Enter key go to next slide, or close the onboarding on the last one
    contentPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
        KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "continue");
    contentPane.getActionMap().put("continue", new AbstractAction() {
        public void actionPerformed(ActionEvent ev) {
          showNextSlide();
        }
      });

    setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    setResizable(false);
    setBounds(getScreenBounds(owner));
    updateSlide(0);
  }

  /**
   * Returns a pill shaped button with the style of the store versions onboarding.
   */
  static ShapedButton createButton(String text) {
    ShapedButton button = new ShapedButton(text, ACCENT, ACCENT_ROLLOVER, ACCENT_PRESSED, Color.WHITE);
    button.setFont(loadInterFont("Inter-Bold-20.ttf", BUTTON_FONT_SIZE, true));
    button.setBorder(BorderFactory.createEmptyBorder(BUTTON_PADDING_Y, BUTTON_PADDING_X,
        BUTTON_PADDING_Y, BUTTON_PADDING_X));
    return button;
  }

  static JTextArea createTextArea(Font font, Color foreground) {
    JTextArea textArea = new JTextArea();
    textArea.setFont(font);
    textArea.setForeground(foreground);
    textArea.setLineWrap(true);
    textArea.setWrapStyleWord(true);
    textArea.setEditable(false);
    textArea.setFocusable(false);
    textArea.setOpaque(false);
    textArea.setHighlighter(null);
    textArea.setBorder(null);
    textArea.setMargin(new Insets(0, 0, 0, 0));
    return textArea;
  }

  /**
   * Returns Inter font used by the store versions onboarding with kerning and ligatures
   * enabled as in a browser, or a default font if it can't be loaded.
   * Each file is a static instance of Inter variable font at the weight and optical size
   * matching the font size where it's used, because Java doesn't support variable fonts.
   */
  static Font loadInterFont(String file, float size, boolean bold) {
    Font font = null;
    try {
      InputStream in = OnboardingDialog.class.getResourceAsStream("resources/fonts/" + file);
      if (in != null) {
        try {
          font = Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(size);
        } finally {
          in.close();
        }
      }
    } catch (Exception ex) {
      // FontFormatException or IOException: use default font
      ex.printStackTrace();
    }
    if (font == null) {
      font = new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, 12).deriveFont(size);
    }
    try {
      // Enable kerning and ligatures by reflection because these attributes exist only from Java 6
      Map<TextAttribute, Object> attributes = new HashMap<TextAttribute, Object>();
      attributes.put((TextAttribute)TextAttribute.class.getField("KERNING").get(null),
          TextAttribute.class.getField("KERNING_ON").get(null));
      attributes.put((TextAttribute)TextAttribute.class.getField("LIGATURES").get(null),
          TextAttribute.class.getField("LIGATURES_ON").get(null));
      return font.deriveFont(attributes);
    } catch (Exception ex) {
      return font;
    }
  }

  /**
   * Returns the usable bounds of the screen displaying <code>owner</code>.
   */
  private static Rectangle getScreenBounds(Frame owner) {
    GraphicsConfiguration configuration = owner != null
        ? owner.getGraphicsConfiguration()
        : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
    Rectangle bounds = configuration.getBounds();
    Insets screenInsets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
    return new Rectangle(bounds.x + screenInsets.left, bounds.y + screenInsets.top,
        bounds.width - screenInsets.left - screenInsets.right,
        bounds.height - screenInsets.top - screenInsets.bottom);
  }

  private String getLocalizedString(String key) {
    return this.preferences.getLocalizedString(OnboardingDialog.class, key);
  }

  private void showNextSlide() {
    if (this.currentSlide < this.slideCount - 1) {
      updateSlide(this.currentSlide + 1);
    } else {
      dispose();
    }
  }

  /**
   * Opens the web page of the full version, keeping the onboarding open.
   */
  private void showFullVersionPage() {
    try {
      SwingTools.showDocumentInBrowser(URLTools.toURL(this.fullVersionUrl));
    } catch (MalformedURLException ex) {
      ex.printStackTrace();
    }
  }

  private boolean isFullVersionSlide(int index) {
    return index == SLIDES.length;
  }

  private void updateSlide(int index) {
    this.currentSlide = index;
    boolean fullVersionSlide = isFullVersionSlide(index);
    this.textPanel.setVisible(!fullVersionSlide);
    if (this.fullVersionSlide != null) {
      this.fullVersionSlide.setVisible(fullVersionSlide);
    }
    if (fullVersionSlide) {
      // Keep the top left corner of the images where the application window is displayed
      this.slideImage.setImages(FullVersionSlide.getImages(), true);
      // Content pane is a JPanel: call JComponent#revalidate available from Java 1.2
      ((JComponent)getContentPane()).revalidate();
      getContentPane().repaint();
      return;
    }
    String keyPrefix = SLIDES [index][0];
    this.tagLabel.setText(getLocalizedString(keyPrefix));
    this.titleTextArea.setText(getLocalizedString(keyPrefix + "_title"));
    this.descriptionTextArea.setText(getLocalizedString(keyPrefix + "_description"));
    this.paginationDots.setActiveDot(index);
    this.slideImage.setImage("resources/onboarding/" + SLIDES [index][1], false);
    ((JComponent)getContentPane()).revalidate();
    getContentPane().repaint();
  }

  /**
   * Content pane splitting the dialog between texts on the left and image on the right.
   */
  private class ContentPanel extends JPanel {
    public ContentPanel() {
      super(null);
      add(textPanel);
      if (fullVersionSlide != null) {
        add(fullVersionSlide);
      }
      add(slideImage);
    }

    @Override
    public void doLayout() {
      int width = getWidth();
      int height = getHeight();
      // Texts use 38% of width, or 50% in narrow windows
      int textWidth = Math.round(width * (width <= 800 ? 0.5f : 0.38f));
      textPanel.setBounds(0, 0, textWidth, height);
      if (fullVersionSlide != null) {
        fullVersionSlide.setBounds(0, 0, textWidth, height);
      }
      slideImage.setBounds(textWidth, 0, width - textWidth, height);
    }
  }

  /**
   * Panel laying out tag, title, description, continue button and pagination dots
   * like the CSS of the store versions onboarding.
   */
  private class TextPanel extends JPanel {
    public TextPanel() {
      super(null);
      setBackground(BACKGROUND);
    }

    @Override
    public void doLayout() {
      int width = getWidth();
      int height = getHeight();
      int contentWidth = Math.max(0, width - 2 * PADDING_X);

      Dimension tagSize = tagLabel.getPreferredSize();
      int tagHeight = tagSize.height + TAG_MARGIN_BOTTOM;
      int titleHeight = getWrappedHeight(titleTextArea, contentWidth);
      int descriptionHeight = getWrappedHeight(descriptionTextArea, contentWidth);
      int textHeight = titleHeight + TITLE_MARGIN_BOTTOM + descriptionHeight + DESCRIPTION_MARGIN;
      // Texts block is the second of five children spread vertically (CSS justify-content: space-between)
      int gap = Math.max(0, (height - 2 * PADDING_Y - tagHeight - textHeight) / 4);
      int y = PADDING_Y;
      tagLabel.setBounds(PADDING_X, y, contentWidth, tagSize.height);
      y += tagHeight + gap;
      titleTextArea.setBounds(PADDING_X, y, contentWidth, titleHeight);
      y += titleHeight + TITLE_MARGIN_BOTTOM;
      descriptionTextArea.setBounds(PADDING_X, y, contentWidth, descriptionHeight);
      int textBottom = y + descriptionHeight + DESCRIPTION_MARGIN;

      Dimension dotsSize = paginationDots.getPreferredSize();
      int dotsY = height - DOTS_BOTTOM - dotsSize.height;
      int buttonWidth = Math.round(width * BUTTON_WIDTH_RATIO);
      int buttonHeight = continueButton.getPreferredSize().height;
      int buttonY = height - Math.round(height * BUTTON_BOTTOM_RATIO) - buttonHeight;
      if (buttonY < textBottom) {
        // Small window: place button and dots after texts
        buttonY = textBottom;
        dotsY = Math.max(dotsY, buttonY + buttonHeight + DESCRIPTION_MARGIN);
      }
      continueButton.setBounds((width - buttonWidth) / 2, buttonY, buttonWidth, buttonHeight);
      paginationDots.setBounds((width - dotsSize.width) / 2, dotsY, dotsSize.width, dotsSize.height);
    }

    private int getWrappedHeight(JTextArea textArea, int width) {
      // A text area computes its wrapped preferred height from its current width
      textArea.setSize(width, Short.MAX_VALUE);
      return textArea.getPreferredSize().height;
    }
  }

  /**
   * Dots showing the current slide.
   */
  static class PaginationDots extends JComponent {
    private final int count;
    private int       activeDot;

    public PaginationDots(int count) {
      this.count = count;
    }

    public void setActiveDot(int activeDot) {
      this.activeDot = activeDot;
      repaint();
    }

    @Override
    public Dimension getPreferredSize() {
      return new Dimension(this.count * (DOT_SIZE + 2 * DOT_MARGIN), DOT_SIZE);
    }

    @Override
    protected void paintComponent(Graphics g) {
      Graphics2D g2D = (Graphics2D)g.create();
      try {
        g2D.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int i = 0; i < this.count; i++) {
          g2D.setColor(i == this.activeDot ? Color.BLACK : DOT_COLOR);
          g2D.fillOval(DOT_MARGIN + i * (DOT_SIZE + 2 * DOT_MARGIN), 0, DOT_SIZE, DOT_SIZE);
        }
      } finally {
        g2D.dispose();
      }
    }
  }

  /**
   * Component filling its area with an image, cropped to keep its proportions
   * (CSS object-fit: cover), and displayed with a fade in. When it displays several
   * images, they're shown one after the other in a loop, with a cross fade.
   */
  private static class SlideImage extends JComponent {
    private BufferedImage [] images = new BufferedImage [0];
    private BufferedImage [] scaledImages = new BufferedImage [0];
    private boolean          topLeftAligned;
    private int              currentImage;
    // Image displayed under the current one during a cross fade, or -1 to fade from background
    private int              previousImage = -1;
    private float            opacity;
    private long             fadeStart;
    private int              fadeDuration;
    private int              deviceWidth;
    private int              deviceHeight;
    private final Timer      fadeTimer;
    private final Timer      carouselTimer;
    // Decoded images, kept as long as the onboarding is displayed
    private final Map<String, BufferedImage> loadedImages =
        Collections.synchronizedMap(new HashMap<String, BufferedImage>());

    public SlideImage() {
      this.fadeTimer = new Timer(15, new ActionListener() {
          public void actionPerformed(ActionEvent ev) {
            opacity = Math.min(1, (float)(System.currentTimeMillis() - fadeStart) / fadeDuration);
            if (opacity >= 1) {
              fadeTimer.stop();
              previousImage = -1;
            }
            repaint();
          }
        });
      this.carouselTimer = new Timer(CAROUSEL_DELAY, new ActionListener() {
          public void actionPerformed(ActionEvent ev) {
            showNextImage();
          }
        });
    }

    /**
     * Sets the displayed image, centered or aligned on its top left corner when it's cropped.
     */
    public void setImage(String resource, boolean topLeftAligned) {
      setImages(new String [] {resource}, topLeftAligned);
    }

    /**
     * Sets the images displayed in a loop, centered or aligned on their top left corner
     * when they're cropped.
     */
    public void setImages(String [] resources, boolean topLeftAligned) {
      this.carouselTimer.stop();
      List<BufferedImage> images = new ArrayList<BufferedImage>();
      for (String resource : resources) {
        BufferedImage image = readImage(resource);
        if (image != null) {
          images.add(image);
        }
      }
      this.images = images.toArray(new BufferedImage [images.size()]);
      this.scaledImages = new BufferedImage [this.images.length];
      this.topLeftAligned = topLeftAligned;
      this.currentImage = 0;
      this.previousImage = -1;
      startFade(FADE_DURATION);
      if (this.images.length > 1) {
        this.carouselTimer.start();
      }
    }

    /**
     * Decodes the given images in a background thread.
     */
    public void preloadImages(final List<String> resources) {
      Thread preloadingThread = new Thread(new Runnable() {
          public void run() {
            for (String resource : resources) {
              readImage(resource);
            }
          }
        }, "OnboardingImages");
      preloadingThread.setDaemon(true);
      preloadingThread.setPriority(Thread.MIN_PRIORITY);
      preloadingThread.start();
    }

    /**
     * Returns the image of the given resource, decoding it if it's not loaded yet.
     */
    private BufferedImage readImage(String resource) {
      BufferedImage image = this.loadedImages.get(resource);
      if (image == null) {
        try {
          InputStream in = OnboardingDialog.class.getResourceAsStream(resource);
          if (in != null) {
            try {
              image = ImageIO.read(in);
              if (image != null) {
                this.loadedImages.put(resource, image);
              }
            } finally {
              in.close();
            }
          }
        } catch (IOException ex) {
          ex.printStackTrace();
        }
      }
      return image;
    }

    private void showNextImage() {
      this.previousImage = this.currentImage;
      this.currentImage = (this.currentImage + 1) % this.images.length;
      // Scale next image before the cross fade to keep it smooth
      getScaledImage(this.currentImage);
      startFade(CAROUSEL_FADE_DURATION);
    }

    private void startFade(int duration) {
      this.opacity = 0;
      this.fadeDuration = duration;
      this.fadeStart = System.currentTimeMillis();
      this.fadeTimer.restart();
      repaint();
    }

    /**
     * Stops animations once this component is removed, for example when the dialog is disposed.
     */
    @Override
    public void removeNotify() {
      this.fadeTimer.stop();
      this.carouselTimer.stop();
      this.loadedImages.clear();
      super.removeNotify();
    }

    @Override
    protected void paintComponent(Graphics g) {
      int width = getWidth();
      int height = getHeight();
      g.setColor(IMAGE_BACKGROUND);
      g.fillRect(0, 0, width, height);
      if (this.images.length == 0 || width <= 0 || height <= 0) {
        return;
      }
      // Compute images at device resolution to stay sharp on HiDPI screens
      AffineTransform transform = ((Graphics2D)g).getTransform();
      this.deviceWidth = (int)Math.ceil(width * transform.getScaleX());
      this.deviceHeight = (int)Math.ceil(height * transform.getScaleY());
      if (this.previousImage >= 0) {
        g.drawImage(getScaledImage(this.previousImage), 0, 0, width, height, null);
      }
      Graphics2D g2D = (Graphics2D)g.create();
      try {
        g2D.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, this.opacity));
        g2D.drawImage(getScaledImage(this.currentImage), 0, 0, width, height, null);
      } finally {
        g2D.dispose();
      }
    }

    /**
     * Returns the image at the given index scaled at the last painted device size.
     */
    private BufferedImage getScaledImage(int index) {
      BufferedImage scaledImage = this.scaledImages [index];
      if (this.deviceWidth > 0 && this.deviceHeight > 0
          && (scaledImage == null
              || scaledImage.getWidth() != this.deviceWidth
              || scaledImage.getHeight() != this.deviceHeight)) {
        scaledImage = getCoverImage(this.images [index], this.deviceWidth, this.deviceHeight, this.topLeftAligned);
        this.scaledImages [index] = scaledImage;
      }
      return scaledImage;
    }

    /**
     * Returns <code>image</code> scaled to cover <code>width</code> x <code>height</code>,
     * centered or aligned on its top left corner.
     */
    private static BufferedImage getCoverImage(BufferedImage image, int width, int height,
                                               boolean topLeftAligned) {
      float scale = Math.max((float)width / image.getWidth(), (float)height / image.getHeight());
      int scaledWidth = Math.round(image.getWidth() * scale);
      int scaledHeight = Math.round(image.getHeight() * scale);
      // Downscale progressively by halves for a better quality
      BufferedImage scaled = image;
      while (scaled.getWidth() / 2 >= scaledWidth && scaled.getHeight() / 2 >= scaledHeight) {
        scaled = resize(scaled, scaled.getWidth() / 2, scaled.getHeight() / 2, 0, 0);
      }
      int x = topLeftAligned ? 0 : (width - scaledWidth) / 2;
      int y = topLeftAligned ? 0 : (height - scaledHeight) / 2;
      return resize(scaled, width, height, x, y, scaledWidth, scaledHeight);
    }

    private static BufferedImage resize(BufferedImage image, int width, int height, int x, int y) {
      return resize(image, width, height, x, y, width, height);
    }

    private static BufferedImage resize(BufferedImage image, int width, int height,
                                        int x, int y, int drawnWidth, int drawnHeight) {
      BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g2D = resized.createGraphics();
      try {
        g2D.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2D.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2D.drawImage(image, x, y, drawnWidth, drawnHeight, null);
      } finally {
        g2D.dispose();
      }
      return resized;
    }
  }
}
