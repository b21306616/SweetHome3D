package com.eteks.sweethome3d.swing;

import com.eteks.sweethome3d.io.DefaultUserPreferences;
import com.eteks.sweethome3d.io.HomeFileRecorder;
import com.eteks.sweethome3d.model.Home;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.tools.URLContent;
import com.eteks.sweethome3d.viewcontroller.HomeController3D;
import java.awt.Dimension;
import java.awt.Robot;
import java.awt.Rectangle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;

/** Opt-in desktop benchmark. Do not run other desktop checks or builds at the same time. */
public final class ViewportCadenceTest extends HomeComponent3D {
  private final HomeController3D controls;
  private final long[] times = new long[8192];
  private int count;
  private boolean recording;

  private ViewportCadenceTest(Home home, DefaultUserPreferences prefs, HomeController3D controls) {
    super(home, prefs, controls);
    this.controls = controls;
  }

  @Override synchronized void frameSwapped() {
    if (recording && count < times.length) times[count++] = System.nanoTime();
  }

  private boolean runRoute(String name, Path folder) throws Exception {
    // Keep input advancing while the renderer draws. No Robot or file IO in this interval.
    long start = System.nanoTime();
    long end = start + 4_000_000_000L;
    int inputs = 0;
    float previous = 0;
    synchronized (this) {
      recording = true;
      count = 0;
    }
    while (System.nanoTime() < end) {
      float angle = (float)(.28 * Math.sin((System.nanoTime() - start) * Math.PI / 2e9));
      float delta = angle - previous;
      previous = angle;
      SwingUtilities.invokeAndWait(() -> controls.rotateCameraYaw(delta));
      inputs++;
      Thread.sleep(8);
    }
    long[] samples;
    synchronized (this) {
      recording = false;
      samples = Arrays.copyOf(times, count);
    }
    if (samples.length < 2) throw new AssertionError("No swaps during navigation");
    long[] gaps = new long[samples.length - 1];
    for (int i = 1; i < samples.length; i++) gaps[i - 1] = samples[i] - samples[i - 1];
    Arrays.sort(gaps);
    double p95 = gaps[(int)Math.ceil(.95 * gaps.length) - 1] / 1e6;
    double longest = Math.max(gaps[gaps.length - 1], Math.max(end - samples[samples.length - 1],
        samples[0] - start)) / 1e6;
    System.out.printf(Locale.ROOT, "%s inputs=%d swaps=%d fps=%.1f first=%.1fms p95=%.1fms max=%.1fms%n",
        name, inputs, samples.length, samples.length / 4., (samples[0] - start) / 1e6, p95, longest);
    float restore = -previous;
    SwingUtilities.invokeAndWait(() -> controls.rotateCameraYaw(restore));
    Thread.sleep(180);
    Robot robot = new Robot(getGraphicsConfiguration().getDevice());
    var shot = robot.createMultiResolutionScreenCapture(new Rectangle(getLocationOnScreen(), getSize()));
    ImageIO.write((java.awt.image.BufferedImage)shot.getResolutionVariants().getLast(), "png",
        folder.resolve(name + ".png").toFile());
    return p95 <= 33.4 && longest <= 100;
  }

  private static boolean measure(Path folder, String file, DisplayQuality mode) throws Exception {
    var prefs = new DefaultUserPreferences();
    prefs.setDisplayQuality(mode);
    prefs.setNavigationPanelVisible(true);
    String sample = prefs.getHomeExamples().stream()
        .map(e -> ((URLContent)e.getContent()).getURL().toString())
        .filter(url -> url.endsWith("/" + file + ".xml")).findFirst().orElseThrow();
    Home home = new HomeFileRecorder(0, false, prefs, false, true, true).readHome(sample);
    home.setCamera(home.getTopCamera());
    home.setSelectedItems(List.of());
    var window = new JFrame("Arwana frame timing");
    try {
      SwingUtilities.invokeAndWait(() -> {
        var controller = new HomeController3D(home, prefs, new SwingViewFactory(), null, null);
        var pane = new ViewportCadenceTest(home, prefs, controller);
        pane.setPreferredSize(new Dimension(870, 400));
        window.setContentPane(pane);
        window.pack();
        window.setAlwaysOnTop(true);
        window.setVisible(true);
      });
      var pane = (ViewportCadenceTest)window.getContentPane();
      boolean passed = true;
      for (boolean visitor : new boolean[] {false, true}) {
        if (visitor) SwingUtilities.invokeAndWait(pane.controls::viewFromObserver);
        for (boolean large : new boolean[] {false, true}) {
          SwingUtilities.invokeAndWait(() -> {
            var border = window.getInsets();
            window.setSize((large ? 1168 : 870) + border.left + border.right,
                           (large ? 620 : 400) + border.top + border.bottom);
            window.validate();
          });
          Thread.sleep(large ? 900 : 2400);
          System.out.println("Logical pane " + pane.getWidth() + "x" + pane.getHeight());
          passed &= pane.runRoute(file + (visitor ? "-visit" : "-aerial") + (large ? "-large" : ""), folder);
        }
      }
      return passed;
    } finally {
      SwingUtilities.invokeAndWait(window::dispose);
    }
  }

  public static void main(String[] args) {
    try {
      Path folder = Files.createDirectories(Path.of(args[0]));
      DisplayQuality mode = DisplayQuality.valueOf(args[1]);
      boolean passed = true;
      for (String file : args.length > 2 ? Arrays.copyOfRange(args, 2, args.length)
          : new String[] {"2BedroomApartmentWithBowWindow", "3BedroomHouseWithMezzanine"}) {
        passed &= measure(folder, file, mode);
      }
      if (!passed) throw new AssertionError("Frame interval target missed");
      System.exit(0);
    } catch (Throwable ex) {
      ex.printStackTrace();
      System.exit(1);
    }
  }
}
