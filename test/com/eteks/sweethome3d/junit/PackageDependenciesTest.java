/*
 * PackageDependenciesTest.java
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 */
package com.eteks.sweethome3d.junit;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.Set;
import java.util.spi.ToolProvider;
import java.util.zip.ZipFile;
import com.eteks.sweethome3d.SweetHome3D;
import junit.framework.TestCase;

/** Check the packaged Java 25 classes with the JDK dependency analyzer. */
public class PackageDependenciesTest extends TestCase {
  private static final String ROOT = "com.eteks.sweethome3d";
  private static final String TOUR = "com.sm.sweethome3d.sourceforge";
  private static final Set<String> OPENGL_CLIENTS = Set.of(
      ROOT + ".swing.ViewportEffects", ROOT + ".swing.ViewportOverlay");
  private static final Map<String, Set<String>> ALLOWED = Map.of(
      ROOT, Set.of("model", "tools", "plugin", "viewcontroller", "io", "swing", "j3d", TOUR,
          "javax.accessibility", "javax.swing", "javax.swing.border", "javax.swing.plaf.basic"),
      // TutorialLesson creates its own preferences and drives a practice editor.
      TOUR, Set.of(ROOT, "model", "swing", "tools", "io", "viewcontroller", "javax.swing", "javax.swing.border"),
      "model", Set.of(),
      "tools", Set.of("model"),
      "plugin", Set.of("model", "tools", "viewcontroller", "javax.swing.undo"),
      "io", Set.of("model", "tools", "javax.xml.parsers", "org.xml.sax", "org.xml.sax.helpers"),
      "viewcontroller", Set.of("model", "tools", "javax.swing.event", "javax.swing.undo",
          "javax.swing.text", "javax.swing.text.html"),
      "j3d", Set.of("model", "tools", "viewcontroller", "javax.xml.parsers", "org.xml.sax",
          "org.xml.sax.helpers", "javax.media.j3d", "javax.vecmath", "javax.swing", "javax.imageio",
          "javax.imageio.stream", "com.sun.j3d.loaders", "com.sun.j3d.loaders.lw3d", "com.sun.j3d.utils.geometry",
          "com.sun.j3d.utils.image", "com.sun.j3d.utils.universe", "org.apache.batik.parser", "org.sunflow",
          "org.sunflow.core", "org.sunflow.core.light", "org.sunflow.core.primitive", "org.sunflow.image",
          "org.sunflow.math", "org.sunflow.system", "org.sunflow.system.ui"),
      "swing", Set.of(ROOT, "model", "tools", "plugin", "viewcontroller", "j3d", "com.eteks.parser",
          "com.formdev.flatlaf", "com.formdev.flatlaf.util", "com.lowagie.text", "com.lowagie.text.pdf",
          "com.sun.j3d.exp.swing",
          "com.sun.j3d.utils.geometry", "com.sun.j3d.utils.picking", "com.sun.j3d.utils.universe",
          "javax.accessibility", "javax.imageio", "javax.imageio.metadata", "javax.imageio.stream",
          "javax.media", "javax.media.control", "javax.media.datasink", "javax.media.format", "javax.media.j3d",
          "javax.media.protocol", "javax.swing", "javax.swing.border", "javax.swing.colorchooser",
          "javax.swing.event", "javax.swing.filechooser", "javax.swing.plaf", "javax.swing.plaf.basic",
          "javax.swing.plaf.synth", "javax.swing.table", "javax.swing.text", "javax.swing.text.html",
          "javax.swing.tree", "javax.vecmath", "org.freehep.graphicsio", "org.freehep.graphicsio.svg",
          "org.freehep.util"));

  public void testPackageDependencies() throws Exception {
    var jar = Path.of(SweetHome3D.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    // jdeps cannot look inside nested JARs. Check the actual shipped JOGL subset,
    // independent of any full JOGL installation on the developer's class path.
    Path jogl = Files.createTempFile("jogl-java3d-", ".jar");
    try (var application = new ZipFile(jar.toFile())) {
      var entry = application.getEntry("java3d-1.6/jogl-java3d.jar");
      assertNotNull("Missing bundled JOGL library in " + jar, entry);
      try (var input = application.getInputStream(entry)) {
        Files.copy(input, jogl, StandardCopyOption.REPLACE_EXISTING);
      }
      checkDependencies(jar, jogl);
    } finally {
      Files.deleteIfExists(jogl);
    }
  }

  private static String packageName(String className) {
    String name = className.substring(0, className.lastIndexOf('.'));
    return name.startsWith(ROOT + ".") ? name.substring(ROOT.length() + 1) : name;
  }

  private static void checkDependencies(Path jar, Path jogl) {
    var report = new StringWriter();
    var writer = new PrintWriter(report);
    int status = ToolProvider.findFirst("jdeps").orElseThrow().run(writer, writer,
        "-verbose:class", "-filter:none", "--class-path", jogl.toString(), jar.toString());
    assertEquals(report.toString(), 0, status);
    var analyzed = new java.util.HashSet<String>();
    for (String line : report.toString().lines().toList()) {
      String[] fields = line.trim().split("\\s+");
      if (fields.length < 3 || !fields[1].equals("->") || !fields[0].startsWith("com.")) continue;
      String from = packageName(fields[0]);
      String to = packageName(fields[2]);
      analyzed.add(from);
      // Only the viewport's shading and overlay passes may access OpenGL directly.
      if (to.equals("com.jogamp.opengl")) {
        assertTrue("Unexpected direct OpenGL dependency: " + line, OPENGL_CLIENTS.contains(fields[0]));
        assertTrue("OpenGL class missing from bundled JOGL: " + line,
            fields.length > 3 && fields[3].equals(jogl.getFileName().toString()));
        continue;
      }
      // The packaged JDK includes jdk.management. Only the renderer and the
      // export size policy query its operating-system memory counters.
      if (to.equals("com.sun.management") && fields.length > 3 && fields[3].equals("jdk.management")
          && (from.equals("j3d") || from.equals("viewcontroller"))) continue;
      if (!from.equals(to) && !to.startsWith("java.")) {
        assertTrue(line, ALLOWED.getOrDefault(from, Set.of()).contains(to));
      }
    }
    assertEquals(ALLOWED.keySet(), analyzed);
  }
}
