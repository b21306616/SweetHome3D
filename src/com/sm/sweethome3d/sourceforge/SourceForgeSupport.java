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

import com.eteks.sweethome3d.tools.URLTools;

import java.awt.EventQueue;
import java.awt.GridBagLayout;
import java.awt.Image;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.ImageIcon;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JToolBar;

import com.eteks.sweethome3d.HomeFramePane;
import com.eteks.sweethome3d.model.UserPreferences;
import com.eteks.sweethome3d.swing.SwingTools;
import com.eteks.sweethome3d.tools.OperatingSystem;

/**
 * Features specific to the version of Sweet Home 3D distributed on SourceForge:
 * an onboarding displayed to new users only and a toolbar button,
 * both controlled by a remote configuration.
 */
public final class SourceForgeSupport {
  private static final String PREFERENCES_FOLDER       = "com.eteks.sweethome3d.preferencesFolder";
  private static final String PREFERENCES_FILE         = "preferences.xml";
  // Preferences node used by Sweet Home 3D versions older than 3.0
  private static final String LEGACY_PREFERENCES_NODE  = "/com/eteks/sweethome3d/io";
  // Slightly more than connect and read timeouts of the remote configuration download
  private static final long   REMOTE_CONFIG_WAIT_DELAY = RemoteConfig.CONNECT_TIMEOUT + RemoteConfig.READ_TIMEOUT + 1000;
  private static final int    TOOLBAR_BUTTON_MARGIN_Y  = 8;
  private static final int    TOOLBAR_BUTTON_MARGIN_X  = 12;

  private static LocalSettings           settings;
  private static final CountDownLatch    remoteConfigDownloaded = new CountDownLatch(1);
  private static volatile RemoteConfig   remoteConfig;
  private static volatile RemoteConfig   toolbarButtonConfig = new RemoteConfig(false, false, false, null, null);
  private static final List<Runnable>    toolbarButtonListeners = new CopyOnWriteArrayList<Runnable>();
  // Accessed in Event Dispatch Thread only
  private static boolean                 onboardingPending;
  private static final List<Runnable>    tasksAfterOnboarding = new ArrayList<Runnable>();

  private SourceForgeSupport() {
  }

  /**
   * Checks whether the current user is new and starts the download of the remote configuration.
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
      remoteConfigDownloaded.countDown();
      return;
    }

    settings = new LocalSettings(preferencesFolder);
    if (!settings.existed()) {
      // First launch of this version: evaluate once whether user is new
      settings.setBoolean(LocalSettings.NEW_USER, !isExistingInstallation(preferencesFolder));
      settings.write();
    }
    // Use the last downloaded configuration for the toolbar button until a new one is available
    toolbarButtonConfig = new RemoteConfig(false, false,
        settings.getBoolean(LocalSettings.TOOLBAR_BUTTON_ENABLED),
        settings.getString(LocalSettings.TOOLBAR_BUTTON_URL), null);

    Thread downloadThread = new Thread(new Runnable() {
        public void run() {
          try {
            RemoteConfig config = RemoteConfig.download();
            remoteConfig = config;
            settings.setBoolean(LocalSettings.ONBOARDING_FORCED, config.isOnboardingForced());
            settings.setBoolean(LocalSettings.TOOLBAR_BUTTON_ENABLED, config.isToolbarButtonEnabled());
            settings.setString(LocalSettings.TOOLBAR_BUTTON_URL, config.getToolbarButtonUrl());
            settings.write();
            updateToolbarButtonConfig(config);
          } catch (IOException ex) {
            System.err.println("Can't read remote configuration: " + ex);
          } catch (RuntimeException ex) {
            // Unexpected error: keep the same behavior as an unavailable configuration
            System.err.println("Can't read remote configuration: " + ex);
          } finally {
            remoteConfigDownloaded.countDown();
          }
        }
      }, "SourceForgeRemoteConfig");
    downloadThread.setDaemon(true);
    downloadThread.start();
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

  /**
   * Displays the onboarding if the user is new, didn't see it yet and the remote
   * configuration enables it, then runs <code>next</code> once the onboarding is closed,
   * or immediately if the onboarding isn't displayed. If the remote configuration
   * can't be downloaded, the onboarding isn't displayed and will be proposed again
   * at next launch. Must be called in Event Dispatch Thread.
   * Onboarding is also displayed to all users at each launch when it's forced for tests,
   * from the launch following the download of a configuration that forces it, to avoid
   * waiting for the remote configuration at each launch when it isn't forced.
   */
  public static void showOnboardingIfNeeded(final UserPreferences preferences, final Runnable next) {
    final boolean newUserOnboarding = settings != null
        && settings.getBoolean(LocalSettings.NEW_USER)
        && !settings.getBoolean(LocalSettings.ONBOARDING_SHOWN);
    if (!newUserOnboarding
        && (settings == null || !settings.getBoolean(LocalSettings.ONBOARDING_FORCED))) {
      next.run();
      return;
    }
    // Defer tasks requested while waiting for remote configuration and during onboarding
    onboardingPending = true;
    Thread waitingThread = new Thread(new Runnable() {
        public void run() {
          try {
            remoteConfigDownloaded.await(REMOTE_CONFIG_WAIT_DELAY, TimeUnit.MILLISECONDS);
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
          }
          final RemoteConfig config = remoteConfig;
          EventQueue.invokeLater(new Runnable() {
              public void run() {
                try {
                  if (config != null) {
                    if (config.isOnboardingForced()) {
                      showOnboarding(preferences, config.getFullVersionUrl());
                    } else if (newUserOnboarding && config.isOnboardingEnabled()
                        && !settings.getBoolean(LocalSettings.ONBOARDING_SHOWN)) {
                      showOnboarding(preferences, config.getFullVersionUrl());
                    }
                  }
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
            });
        }
      }, "SourceForgeOnboarding");
    waitingThread.setDaemon(true);
    waitingThread.start();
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

  /**
   * Displays the onboarding, with a last slide presenting the full version
   * if <code>fullVersionUrl</code> isn't <code>null</code>, and returns once it's closed.
   */
  private static void showOnboarding(UserPreferences preferences, String fullVersionUrl) {
    // Record onboarding as shown before displaying it, to never show it twice
    settings.setBoolean(LocalSettings.ONBOARDING_SHOWN, true);
    settings.write();
    JFrame taskbarFrame = createTaskbarFrame();
    try {
      new OnboardingDialog(taskbarFrame, preferences, fullVersionUrl).setVisible(true);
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
  private static JFrame createTaskbarFrame() {
    if (OperatingSystem.isMacOSX()) {
      return null;
    }
    JFrame frame = new JFrame("Sweet Home 3D");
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

  private static void updateToolbarButtonConfig(RemoteConfig config) {
    toolbarButtonConfig = config;
    EventQueue.invokeLater(new Runnable() {
        public void run() {
          for (Runnable listener : toolbarButtonListeners) {
            listener.run();
          }
        }
      });
  }

  /**
   * Adds at the right edge of <code>toolBar</code> a button opening the web page
   * set in remote configuration. The button is hidden when remote configuration disables it.
   */
  public static void addToolbarButton(final JToolBar toolBar, UserPreferences preferences) {
    final ToolbarButton button = new ToolbarButton(
        preferences.getLocalizedString(ToolbarButton.class, "text"));
    button.addActionListener(new ActionListener() {
        public void actionPerformed(ActionEvent ev) {
          String url = toolbarButtonConfig.getToolbarButtonUrl();
          if (url != null) {
            try {
              SwingTools.showDocumentInBrowser(URLTools.toURL(url));
            } catch (MalformedURLException ex) {
              ex.printStackTrace();
            }
          }
        }
      });
    preferences.addPropertyChangeListener(UserPreferences.Property.LANGUAGE,
        new LanguageChangeListener(button, preferences));

    final Runnable visibilityUpdater = new Runnable() {
        public void run() {
          button.getParent().setVisible(toolbarButtonConfig.isToolbarButtonEnabled());
          toolBar.revalidate();
          toolBar.repaint();
        }
      };
    // Wrap the button in a panel to keep the toolbar from grouping it
    // with other buttons and to center it vertically
    JPanel buttonPanel = new JPanel(new GridBagLayout()) {
        @Override
        public void addNotify() {
          super.addNotify();
          toolbarButtonListeners.add(visibilityUpdater);
          visibilityUpdater.run();
        }

        @Override
        public void removeNotify() {
          toolbarButtonListeners.remove(visibilityUpdater);
          super.removeNotify();
        }
      };
    buttonPanel.setOpaque(false);
    // Margin around the button in the toolbar
    buttonPanel.setBorder(BorderFactory.createEmptyBorder(TOOLBAR_BUTTON_MARGIN_Y, TOOLBAR_BUTTON_MARGIN_X,
        TOOLBAR_BUTTON_MARGIN_Y, TOOLBAR_BUTTON_MARGIN_X));
    buttonPanel.add(button);
    buttonPanel.setMaximumSize(buttonPanel.getPreferredSize());
    // Push the button to the right edge of the toolbar
    toolBar.add(Box.createGlue());
    toolBar.add(buttonPanel);
    buttonPanel.setVisible(toolbarButtonConfig.isToolbarButtonEnabled());
  }

  /**
   * Updates toolbar button text when language changes, without keeping the button
   * from being garbage collected once its window is closed.
   */
  private static class LanguageChangeListener implements PropertyChangeListener {
    private final WeakReference<ToolbarButton> button;
    private final UserPreferences              preferences;

    public LanguageChangeListener(ToolbarButton button, UserPreferences preferences) {
      this.button = new WeakReference<ToolbarButton>(button);
      this.preferences = preferences;
    }

    public void propertyChange(PropertyChangeEvent ev) {
      ToolbarButton button = this.button.get();
      if (button == null) {
        this.preferences.removePropertyChangeListener(UserPreferences.Property.LANGUAGE, this);
      } else {
        button.setText(this.preferences.getLocalizedString(ToolbarButton.class, "text"));
        if (button.getParent() != null) {
          button.getParent().setMaximumSize(button.getParent().getPreferredSize());
          ((JComponent)button.getParent()).revalidate();
        }
      }
    }
  }
}
