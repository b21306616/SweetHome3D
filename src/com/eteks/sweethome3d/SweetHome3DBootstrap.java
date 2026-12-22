/*
 * SweetHome3DBootstrap.java 2 sept. 07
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
package com.eteks.sweethome3d;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import javax.swing.JOptionPane;

import com.eteks.sweethome3d.tools.ExtensionsClassLoader;

/**
 * This bootstrap class loads the application classes from jars in classpath
 * or from extension jars stored as resources.
 * @author Emmanuel Puybaret
 */
public class SweetHome3DBootstrap {
  public static void main(String [] args) throws MalformedURLException, IllegalAccessException,
        InvocationTargetException, NoSuchMethodException, ClassNotFoundException {
    Class<?> bootstrapClass = SweetHome3DBootstrap.class;
    if (!System.getProperty("os.name").startsWith("Windows")
        || !"amd64".equalsIgnoreCase(System.getProperty("os.arch"))) {
      JOptionPane.showMessageDialog(null, "Arwana 3D Home Design requires Windows x64 and Java 25 x64.");
      System.exit(1);
    }
    String[] extensionJarsAndDlls = {
        "batik-svgpathparser-1.7.jar", "jeksparser-calculator.jar", "iText-2.1.7.jar",
        "freehep-vectorgraphics-svg-2.1.1c.jar", "sunflow-0.07.3i.jar", "flatlaf-3.8.jar", "jmf.jar",
        "java3d-1.6/j3dcore.jar", "java3d-1.6/vecmath.jar", "java3d-1.6/j3dutils.jar",
        "java3d-1.6/gluegen-rt.jar", "java3d-1.6/jogl-java3d.jar",
        "java3d-1.6/windows/amd64/gluegen_rt.dll", "java3d-1.6/windows/amd64/jogl_desktop.dll",
        "java3d-1.6/windows/amd64/nativewindow_awt.dll", "java3d-1.6/windows/amd64/nativewindow_win32.dll"};
    System.setProperty("jogamp.gluegen.UseTempJarCache", "false");
    String yafarayPluginsFolder = "yafaray/windows/x64/yafaray-plugins/";
    String[] yafarayWindowsDlls = {
        "yafaray/windows/x64/libgcc_s_seh-1.dll", "yafaray/windows/x64/libstdc++-6.dll",
        "yafaray/windows/x64/libwinpthread-1.dll", "yafaray/windows/x64/libyafaray_v3_core.dll",
        "yafaray/windows/x64/libyafarayjni.dll", "yafaray/windows/x64/sh3d-yafaray-cleanup.dll"};

    String [] applicationPackages = {
        "com.eteks.sweethome3d",
        "com.sm.sweethome3d.",
        "com.formdev.flatlaf.",
        "javax.media",
        "javax.vecmath",
        "com.sun.j3d",
        "com.sun.opengl",
        "com.sun.gluegen.runtime",
        "com.jogamp",
        "jogamp",
        "javax.media.opengl",
        "javax.media.nativewindow",
        "com.sun.media",
        "com.ibm.media",
        "jmpapps.util",
        "org.sunflow",
        "org.apache.batik",
        "com.eteks.parser"};
    String applicationClassName = "com.eteks.sweethome3d.SweetHome3D";
    File cacheFolder = new File(System.getProperty("java.io.tmpdir"));
    String cachedFilesPrefix = "Arwana3DHomeDesign-cache-";
    ClassLoader java3DClassLoader = new ExtensionsClassLoader(
        bootstrapClass.getClassLoader(), bootstrapClass.getProtectionDomain(),
        extensionJarsAndDlls, null, applicationPackages, cacheFolder, cachedFilesPrefix);

    try {
      URL location = bootstrapClass.getProtectionDomain().getCodeSource().getLocation();
      File applicationJar = new File(location.toURI());
      if (applicationJar.isFile()) {
        File cycles = new File(applicationJar.getParentFile(), "cycles/blender.exe");
        if (cycles.isFile() && System.getProperty("arwana.cycles.executable") == null) {
          System.setProperty("arwana.cycles.executable", cycles.getAbsolutePath());
        }
        File nativeFolder = new File(cacheFolder, cachedFilesPrefix + "yafaray-64-"
            + applicationJar.length() + "-" + applicationJar.lastModified());
        File plugins = new File(nativeFolder, "yafaray-plugins");
        Files.createDirectories(plugins.toPath());
        try (ZipFile archive = new ZipFile(applicationJar)) {
          for (Enumeration<? extends ZipEntry> entries = archive.entries(); entries.hasMoreElements();) {
            ZipEntry entry = entries.nextElement();
            if (!entry.isDirectory() && entry.getName().startsWith(yafarayPluginsFolder)) {
              copyFileToFolder(archive, entry.getName(), plugins);
            }
          }
          for (String dll : yafarayWindowsDlls) {
            copyFileToFolder(archive, dll, nativeFolder);
          }
        }
        System.setProperty("com.eteks.sweethome3d.j3d.YafarayPluginsFolder", plugins.getAbsolutePath());
      }
    } catch (URISyntaxException | IOException ex) {
      ex.printStackTrace();
    }
    Class<?> applicationClass = java3DClassLoader.loadClass(applicationClassName);
    Method applicationClassMain =
        applicationClass.getMethod("main", Array.newInstance(String.class, 0).getClass());
    // Call application class main method with reflection
    applicationClassMain.invoke(null, new Object [] {args});
  }

  // Concurrent launches must never see a partially extracted DLL.
  private static void copyFileToFolder(ZipFile archive, String name, File folder) throws IOException {
    ZipEntry entry = archive.getEntry(name);
    if (entry == null) throw new IOException("Missing native library " + name);
    Path target = folder.toPath().resolve(name.substring(name.lastIndexOf('/') + 1));
    if (Files.isRegularFile(target) && Files.size(target) == entry.getSize()) return;
    Path temp = Files.createTempFile(folder.toPath(), "native-", ".tmp");
    try (InputStream input = archive.getInputStream(entry)) {
      Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
      try {
        Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
      } catch (IOException ex) {
        if (!Files.isRegularFile(target) || Files.size(target) != entry.getSize()) throw ex;
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }
}
