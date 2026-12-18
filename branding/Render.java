import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Run java branding/Render.java from the repository root with JDK 25. */
class Render {
  static final String BASE = "src/com/eteks/sweethome3d/";
  static final String HELP = BASE + "viewcontroller/resources/help/images/applicationIcon";
  static NodeList polygons;

  static Graphics2D graphics(BufferedImage img) {
    Graphics2D g = img.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
    return g;
  }

  static void mark(Graphics2D canvas, double x, double y, double size) {
    Graphics2D g = (Graphics2D)canvas.create();
    g.translate(x,y);
    g.scale(size/100,size/100);
    for (int i=0; i<polygons.getLength(); i++) {
      Element polygon = (Element)polygons.item(i);
      Path2D path = new Path2D.Double();
      for (String point : polygon.getAttribute("points").split("\\s+")) {
        String[] xy = point.split(",");
        int u = Integer.parseInt(xy[0]), v = Integer.parseInt(xy[1]);
        if (path.getCurrentPoint() == null) path.moveTo(u,v);
        else path.lineTo(u,v);
      }
      path.closePath();
      g.setColor(Color.decode(polygon.getAttribute("fill")));
      g.fill(path);
    }
    g.dispose();
  }

  static BufferedImage icon(int size) {
    BufferedImage img = new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = graphics(img);
    mark(g,0,0,size);
    g.dispose();
    return img;
  }

  static byte[] png(BufferedImage img) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(img,"png",out);
    return out.toByteArray();
  }

  static void windows() throws IOException {
    int[] sizes = {16,20,24,28,32,40,48,64,96,128,256};
    ByteBuffer dir = ByteBuffer.allocate(6+16*sizes.length).order(ByteOrder.LITTLE_ENDIAN);
    dir.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    for (int n : sizes) {
      byte[] bytes = png(icon(n));
      dir.put((byte)n).put((byte)n).putShort((short)0).putShort((short)1).putShort((short)32);
      dir.putInt(bytes.length).putInt(dir.capacity()+data.size());
      data.write(bytes);
    }
    try (OutputStream file = Files.newOutputStream(Path.of("install/windows/Arwana3DHomeDesign.ico"))) {
      file.write(dir.array());
      data.writeTo(file);
    }
  }

  static void splash(int scale) throws Exception {
    BufferedImage img = new BufferedImage(600*scale,300*scale,BufferedImage.TYPE_INT_RGB);
    Graphics2D g = graphics(img);
    g.drawImage(ImageIO.read(new File("branding/interior.png")),0,0,img.getWidth(),img.getHeight(),null);
    g.scale(scale,scale);
    String fonts = "src/com/sm/sweethome3d/sourceforge/resources/fonts/Inter-";
    Font title = Font.createFont(Font.TRUETYPE_FONT,new File(fonts+"Bold-32.ttf")).deriveFont(43f);
    Font sub = Font.createFont(Font.TRUETYPE_FONT,new File(fonts+"Regular-16.ttf")).deriveFont(20f);
    mark(g,34,46,62);
    g.setColor(Color.decode("#12324B"));
    g.setFont(title);
    g.drawString("Arwana",34,160);
    g.setFont(sub);
    g.drawString("3D Home Design",36,191);
    g.setColor(Color.decode("#14A89A"));
    g.fillRect(36,214,36,3);
    g.dispose();
    Path file = Path.of(BASE+"resources/splashScreen"+(scale==1?"":"@2x")+".jpg");
    ImageIO.write(img,"jpg",file.toFile());
  }

  public static void main(String[] args) throws Exception {
    polygons = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new File("branding/Arwana.svg")).getElementsByTagName("polygon");
    for (int n : new int[]{16,32,128,512}) {
      byte[] img = png(icon(n));
      if (n==16 || n==32 || n==128) {
        Files.write(Path.of(BASE+"resources/frameIcon"+(n==16?"":n+"x"+n)+".png"),img);
        Files.write(Path.of(HELP+(n==128?"":n)+".png"),img);
      }
      if (n==128) Files.write(Path.of(BASE+"swing/resources/aboutIcon.png"),img);
      if (n==512) Files.write(Path.of("branding/Arwana.png"),img);
    }
    windows();
    splash(1);
    splash(2);
  }
}
