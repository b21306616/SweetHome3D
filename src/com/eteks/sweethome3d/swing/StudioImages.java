package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.swing.*;

/** UI artwork only. Document and texture coordinates remain in model units. */
public final class StudioImages {
  private StudioImages() {}

  private static final class Atlas {
    static final int[] SCALES = {100,125,150,175,200,250,300};
    static final BufferedImage[] sheets = new BufferedImage[SCALES.length];
    static final Properties index = new Properties();
    static final Map<String,ImageIcon> icons = new ConcurrentHashMap<>();
    static {
      try (var stream = StudioImages.class.getResourceAsStream("resources/hd/icons.properties")) {
        index.load(stream);
        for (int i=0; i<SCALES.length; i++) {
          sheets[i] = ImageIO.read(StudioImages.class.getResource("resources/hd/"+SCALES[i]+".png"));
        }
      } catch (IOException ex) {
        throw new ExceptionInInitializerError(ex);
      }
    }
  }

  static ImageIcon bundled(URL url) {
    String path = url.getPath();
    int pos = path.lastIndexOf("/com/eteks/sweethome3d/swing/resources/");
    if (pos < 0) return null;
    String name = path.substring(path.lastIndexOf('/')+1);
    if (!Atlas.index.containsKey(name)) return null;
    // Do not shadow plug-in or language-pack artwork with the same file name.
    URL local = StudioImages.class.getResource(path.substring(pos));
    return local != null && local.toExternalForm().equals(url.toExternalForm()) ? action(name) : null;
  }

  public static ImageIcon action(String name) {
    return Atlas.icons.computeIfAbsent(name, key -> {
      String[] entry = Atlas.index.getProperty(key).split(",");
      int slot = Integer.parseInt(entry[0]);
      int size = Integer.parseInt(entry[1]);
      int logical = Math.max(1, Math.round(size * SwingTools.getResolutionScale()));
      var variants = new java.util.ArrayList<Image>();
      for (int i=0; i<Atlas.SCALES.length; i++) {
        int cell = 20 * Atlas.SCALES[i] / 100;
        int n = size * Atlas.SCALES[i] / 100;
        BufferedImage tile = Atlas.sheets[i].getSubimage(slot%12*cell,slot/12*cell,n,n);
        if (variants.isEmpty() && (n > logical || i == Atlas.SCALES.length-1 && n < logical))
          variants.add(resize(tile,logical,logical));
        if (n >= logical) variants.add(tile);
      }
      return new ImageIcon(new BaseMultiResolutionImage(variants.toArray(Image[]::new)));
    });
  }

  static BufferedImage resize(BufferedImage source, int width, int height) {
    BufferedImage image = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.drawImage(source,0,0,width,height,null);
    g.dispose();
    return image;
  }

  public static List<Image> windowIcons() {
    return Windows.icons;
  }

  private static final class Windows {
    static final List<Image> icons = java.util.stream.IntStream.of(16,20,24,28,32,40,48,64,96,128,256)
        .mapToObj(n -> {
          BufferedImage image = new BufferedImage(n,n,BufferedImage.TYPE_INT_ARGB);
          Graphics2D g = image.createGraphics();
          mark(g,0,0,n);
          g.dispose();
          return (Image)image;
        }).toList();
  }

  /** Shared paths of the four polygons in branding/Arwana.svg. */
  public static void mark(Graphics graphics,int x,int y,int size) {
    Graphics2D g = (Graphics2D)graphics.create();
    g.translate(x,y);
    g.scale(size/100d,size/100d);
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(StudioTheme.INK);
    g.fillPolygon(new int[]{2,50,98,78,50,22},new int[]{92,6,92,92,41,92},6);
    g.setColor(new Color(0x14A89A));
    g.fillPolygon(new int[]{50,98,78,50},new int[]{6,92,92,41},4);
    g.fillPolygon(new int[]{30,50,69,57,50,43},new int[]{92,57,92,92,80,92},6);
    g.setColor(StudioTheme.INK);
    g.fillPolygon(new int[]{50,69,57,50},new int[]{57,92,92,80},4);
    g.dispose();
  }

  public static Icon logo(int size) {
    return new Icon() {
      public void paintIcon(Component c,Graphics g,int x,int y) { mark(g,x,y,size); }
      public int getIconWidth() { return size; }
      public int getIconHeight() { return size; }
    };
  }

  public static Image interior() {
    return new ImageIcon(StudioImages.class.getResource("/com/eteks/sweethome3d/resources/interior.png")).getImage();
  }

  /** Apply desktop text hints on opaque UI surfaces only. */
  static void textHints(Graphics2D g) {
    if (Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints") instanceof Map<?,?> hints) {
      g.addRenderingHints(hints);
    } else {
      g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }
  }
}
