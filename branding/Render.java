import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Run java branding/Render.java from the repository root with JDK 25. */
class Render {
  static final String BASE = "src/com/eteks/sweethome3d/";
  static final String HELP = BASE + "viewcontroller/resources/help/images/applicationIcon";
  static final String WEB = "deploy/Arwana3DHomeDesign";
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

  static BufferedImage icon(int size, String label) {
    BufferedImage img = new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = graphics(img);
    if (label == null) {
      mark(g,0,0,size);
    } else {
      g.scale(size/100.,size/100.);
      Polygon page = new Polygon(new int[]{12,64,88,88,12},new int[]{3,3,27,97,97},5);
      g.setColor(Color.WHITE);
      g.fill(page);
      g.setColor(Color.decode("#12324B"));
      g.setStroke(new BasicStroke(3));
      g.draw(page);
      g.fillPolygon(new int[]{64,64,88},new int[]{3,27,27},3);
      if (size>=64) {
        g.setFont(new Font("SansSerif",Font.BOLD,14));
        g.drawString(label,50-g.getFontMetrics().stringWidth(label)/2,89);
      }
      mark(g,22,19,56);
    }
    g.dispose();
    return img;
  }

  static byte[] png(BufferedImage img) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    ImageIO.write(img,"png",out);
    return out.toByteArray();
  }

  static void windows() throws IOException {
    int[] sizes = {16,24,32,48,64,128,256};
    ByteBuffer dir = ByteBuffer.allocate(6+16*sizes.length).order(ByteOrder.LITTLE_ENDIAN);
    dir.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
    ByteArrayOutputStream data = new ByteArrayOutputStream();
    for (int n : sizes) {
      byte[] bytes = png(icon(n,null));
      dir.put((byte)n).put((byte)n).putShort((short)0).putShort((short)1).putShort((short)32);
      dir.putInt(bytes.length).putInt(dir.capacity()+data.size());
      data.write(bytes);
    }
    try (OutputStream file = Files.newOutputStream(Path.of("install/windows/Arwana3DHomeDesign.ico"))) {
      file.write(dir.array());
      data.writeTo(file);
    }
  }

  static void mac(String suffix, String label) throws IOException {
    ByteArrayOutputStream chunks = new ByteArrayOutputStream();
    DataOutputStream data = new DataOutputStream(chunks);
    int[] sizes = {16,32,64,128,256,512,1024};
    String[] types = {"icp4","icp5","icp6","ic07","ic08","ic09","ic10"};
    for (int i=0;i<sizes.length;i++) {
      byte[] bytes = png(icon(sizes[i],label));
      data.writeBytes(types[i]);
      data.writeInt(bytes.length+8);
      data.write(bytes);
    }
    String file = "Sweet Home 3D/Contents/Resources/SweetHome3D"+suffix+".icns";
    try (var out = new DataOutputStream(Files.newOutputStream(Path.of("install/macosx",file)))) {
      out.writeBytes("icns");
      out.writeInt(chunks.size()+8);
      chunks.writeTo(out);
    }
    if (label==null) Files.copy(Path.of("install/macosx",file),Path.of("install/macosx/10.4",file),
        StandardCopyOption.REPLACE_EXISTING);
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
    if (scale==1) Files.copy(file,Path.of(WEB+"SplashScreen.jpg"),StandardCopyOption.REPLACE_EXISTING);
  }

  public static void main(String[] args) throws Exception {
    polygons = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(new File("branding/Arwana.svg")).getElementsByTagName("polygon");
    for (int n : new int[]{16,32,48,128,512}) {
      byte[] img = png(icon(n,null));
      if (n==16 || n==32 || n==128) {
        Files.write(Path.of(BASE+"resources/frameIcon"+(n==16?"":n+"x"+n)+".png"),img);
        Files.write(Path.of(HELP+(n==128?"":n)+".png"),img);
      }
      if (n==32 || n==48) Files.write(Path.of(WEB+"Icon"+n+"x"+n+".png"),img);
      if (n==128) Files.write(Path.of(BASE+"swing/resources/aboutIcon.png"),img);
      if (n==512) Files.write(Path.of("branding/Arwana.png"),img);
    }
    ImageIO.write(icon(128,null),"gif",new File(WEB+"Icon.gif"));
    windows();
    mac("",null);
    mac("Document","SH3D");
    mac("LanguageLibrary","SH3L");
    mac("FurnitureLibrary","SH3F");
    mac("TexturesLibrary","SH3T");
    mac("Plugin","SH3P");
    splash(1);
    splash(2);
  }
}
