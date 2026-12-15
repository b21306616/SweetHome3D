/*
 * SourceForgeSupport.java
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


import java.awt.Image;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import javax.swing.ImageIcon;
import javax.swing.JFrame;
import javax.swing.JToolBar;

import com.eteks.sweethome3d.HomeFramePane;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.tools.OperatingSystem;

/** Offline first-run tutorial. Keep the original profile keys across upgrades. */
public final class SourceForgeSupport {
  private static final String PREFERENCES_FOLDER       = "com.eteks.sweethome3d.preferencesFolder";
  private static final String PREFERENCES_FILE         = "preferences.xml";
  // Preferences node used by Sweet Home 3D versions older than 3.0
  private static final String LEGACY_PREFERENCES_NODE  = "/com/eteks/sweethome3d/io";
  private static LocalSettings settings;
  // Accessed in Event Dispatch Thread only
  private static boolean                 onboardingPending;
  private static final List<Runnable>    tasksAfterOnboarding = new ArrayList<Runnable>();

  private SourceForgeSupport() {
  }

  /**
   * Checks whether the current user is new.
   * Must be called once at launch, before Sweet Home 3D user preferences are read
   * because they create <code>preferences.xml</code> file used to detect existing users.
   */
  public static synchronized void initialize() {
    if (settings != null) {
      return;
    }
    File preferencesFolder;
    try {
      preferencesFolder = getPreferencesFolder();
    } catch (IOException ex) {
      // Without preferences folder, consider user isn't new and keep features disabled
      ex.printStackTrace();
      return;
    }

    settings = new LocalSettings(preferencesFolder);
    if (!settings.existed()) {
      // First launch of this version: evaluate once whether user is new
      settings.setBoolean(LocalSettings.NEW_USER, !isExistingInstallation(preferencesFolder));
      settings.write();
    }
  }

  /**
   * Returns the folder where Sweet Home 3D stores its preferences,
   * computed as in <code>SweetHome3D</code> and <code>FileUserPreferences</code> classes.
   */
  private static File getPreferencesFolder() throws IOException {
    String preferencesFolder = System.getProperty(PREFERENCES_FOLDER);
    return preferencesFolder != null
        ? new File(preferencesFolder)
        : OperatingSystem.getDefaultApplicationFolder();
  }

  /**
   * Returns <code>true</code> if a previous version of Sweet Home 3D
   * already stored preferences for the current user.
   */
  private static boolean isExistingInstallation(File preferencesFolder) {
    if (new File(preferencesFolder, PREFERENCES_FILE).exists()) {
      return true;
    }
    if (OperatingSystem.isWindows()) {
      return false; // The JDK 25 profile is independent of legacy installations.
    }
    try {
      Preferences root = Preferences.userRoot();
      return root.nodeExists(LEGACY_PREFERENCES_NODE)
          && root.node(LEGACY_PREFERENCES_NODE).keys().length > 0;
    } catch (BackingStoreException ex) {
      return false;
    } catch (SecurityException ex) {
      return false;
    }
  }

  /** Run on the event dispatch thread, before opening any documents. */
  public static void showOnboardingIfNeeded(UserPreferences preferences, Runnable next) {
    if (settings == null || !settings.getBoolean(LocalSettings.NEW_USER)
        || settings.getBoolean(LocalSettings.ONBOARDING_SHOWN)) {
      next.run();
      return;
    }
    onboardingPending = true;
    try {
      showOnboarding(preferences);
    } finally {
      onboardingPending = false;
      next.run();
      List<Runnable> tasks = new ArrayList<Runnable>(tasksAfterOnboarding);
      tasksAfterOnboarding.clear();
      for (Runnable task : tasks) {
        task.run();
      }
    }
  }

  /**
   * Keeps <code>task</code> to run it once the onboarding is closed and returns <code>true</code>,
   * if the onboarding is about to be displayed or is displayed. Returns <code>false</code> otherwise.
   * Must be called in Event Dispatch Thread.
   */
  public static boolean runAfterOnboarding(Runnable task) {
    if (onboardingPending) {
      tasksAfterOnboarding.add(task);
      return true;
    } else {
      return false;
    }
  }

  public static void replayTutorial(java.awt.Window owner, UserPreferences preferences) {
    new OnboardingDialog(owner, preferences).setVisible(true);
  }

  private static void showOnboarding(UserPreferences preferences) {
    // Record onboarding as shown before displaying it, to never show it twice
    settings.setBoolean(LocalSettings.ONBOARDING_SHOWN, true);
    settings.write();
    JFrame taskbarFrame = createTaskbarFrame(preferences);
    try {
      new OnboardingDialog(taskbarFrame, preferences).setVisible(true);
    } finally {
      if (taskbarFrame != null) {
        taskbarFrame.dispose();
      }
    }
  }

  /**
   * Returns an empty frame displayed only in the taskbar with the application name and icon,
   * to give the onboarding displayed before any other window a taskbar button under Windows and Linux,
   * or <code>null</code> under macOS where the application already appears in the Dock.
   */
  private static JFrame createTaskbarFrame(UserPreferences preferences) {
    if (OperatingSystem.isMacOSX()) {
      return null;
    }
    JFrame frame = new JFrame(preferences.getLocalizedString(com.eteks.sweethome3d.SweetHome3D.class, "applicationName"));
    List<Image> frameImages = new ArrayList<Image>(2);
    frameImages.add(new ImageIcon(HomeFramePane.class.getResource("resources/frameIcon.png")).getImage());
    frameImages.add(new ImageIcon(HomeFramePane.class.getResource("resources/frameIcon32x32.png")).getImage());
    try {
      // Call Java 1.6 setIconImages by reflection
      frame.getClass().getMethod("setIconImages", List.class).invoke(frame, frameImages);
    } catch (Exception ex) {
      // Call setIconImage available in previous versions
      frame.setIconImage(frameImages.get(0));
    }
    frame.setUndecorated(true);
    frame.setSize(0, 0);
    frame.setLocationRelativeTo(null);
    frame.setVisible(true);
    return frame;
  }

  /** Retained for binary compatibility with previous desktop builds. */
  public static void addToolbarButton(JToolBar toolBar, UserPreferences preferences) {
  }
}
