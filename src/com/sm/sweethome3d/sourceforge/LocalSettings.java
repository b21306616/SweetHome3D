/*
 * LocalSettings.java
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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Properties;

/**
 * Settings of the SourceForge version stored in a properties file
 * placed in Sweet Home 3D preferences folder, next to <code>preferences.xml</code>,
 * so that portable installations keep them in their own folder.
 */
final class LocalSettings {
  private static final String FILE_NAME = "sourceforge.properties";

  static final String NEW_USER               = "newUser";
  static final String ONBOARDING_SHOWN       = "onboardingShown";
  // Last downloaded value of the remote option that displays onboarding at each launch
  static final String ONBOARDING_FORCED      = "onboardingForced";
  static final String TOOLBAR_BUTTON_ENABLED = "toolbarButton.enabled";
  static final String TOOLBAR_BUTTON_URL     = "toolbarButton.url";

  private final File       file;
  private final Properties properties;
  private final boolean    existed;

  LocalSettings(File preferencesFolder) {
    this.file = new File(preferencesFolder, FILE_NAME);
    this.properties = new Properties();
    this.existed = this.file.exists();
    if (this.existed) {
      try {
        InputStream in = new FileInputStream(this.file);
        try {
          this.properties.load(in);
        } finally {
          in.close();
        }
      } catch (IOException ex) {
        ex.printStackTrace();
      }
    }
  }

  /**
   * Returns <code>true</code> if the settings file existed when this object was created.
   */
  public boolean existed() {
    return this.existed;
  }

  public synchronized boolean getBoolean(String key) {
    return Boolean.parseBoolean(this.properties.getProperty(key));
  }

  public synchronized String getString(String key) {
    return this.properties.getProperty(key);
  }

  public synchronized void setBoolean(String key, boolean value) {
    this.properties.setProperty(key, String.valueOf(value));
  }

  public synchronized void setString(String key, String value) {
    if (value == null) {
      this.properties.remove(key);
    } else {
      this.properties.setProperty(key, value);
    }
  }

  /**
   * Writes settings to their file, creating the preferences folder if needed.
   */
  public synchronized void write() {
    try {
      File folder = this.file.getParentFile();
      if (!folder.exists()) {
        folder.mkdirs();
      }
      OutputStream out = new FileOutputStream(this.file);
      try {
        this.properties.store(out, "Sweet Home 3D SourceForge settings");
      } finally {
        out.close();
      }
    } catch (IOException ex) {
      ex.printStackTrace();
    }
  }
}
