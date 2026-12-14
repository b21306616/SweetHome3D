/*
 * RemoteConfig.java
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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.Map;

/**
 * Configuration downloaded at launch from a public, read-only JSON file.
 * Its content isn't secret: anyone can read it, only its owner can change it.
 * Expected format, kept short to limit download size:
 * <pre>
 * {"o":1,"t":1,"u":"https://...","f":"https://...","a":0}
 * </pre>
 * where <code>o</code> enables onboarding, <code>t</code> enables toolbar button,
 * <code>u</code> is the URL opened by toolbar button, <code>f</code> is the URL opened
 * by the onboarding slide presenting the full version and <code>a</code> displays onboarding
 * at each launch to all users, for tests only. Enabled values are 1 or true.
 */
final class RemoteConfig {
  static final String CONFIG_URL          = "https://firebasestorage.googleapis.com/v0/b/sweet-home-3d-project.firebasestorage.app/o/sourceforge%2Fconfig.json?alt=media";
  // System property that may replace CONFIG_URL to test other configurations
  static final String CONFIG_URL_PROPERTY = "com.sm.sweethome3d.sourceforge.configUrl";

  private static final String ONBOARDING_ENABLED     = "o";
  private static final String TOOLBAR_BUTTON_ENABLED = "t";
  private static final String TOOLBAR_BUTTON_URL     = "u";
  private static final String FULL_VERSION_URL       = "f";
  private static final String ONBOARDING_FORCED      = "a";

  // Firebase Storage may need several seconds to send its first byte
  static final int         CONNECT_TIMEOUT  = 5000;
  static final int         READ_TIMEOUT     = 10000;
  private static final int MAX_CONTENT_SIZE = 64 * 1024;

  private final boolean onboardingEnabled;
  private final boolean onboardingForced;
  private final boolean toolbarButtonEnabled;
  private final String  toolbarButtonUrl;
  private final String  fullVersionUrl;

  RemoteConfig(boolean onboardingEnabled, boolean onboardingForced, boolean toolbarButtonEnabled,
               String toolbarButtonUrl, String fullVersionUrl) {
    this.onboardingEnabled = onboardingEnabled;
    this.onboardingForced = onboardingForced;
    this.toolbarButtonUrl = isWebUrl(toolbarButtonUrl) ? toolbarButtonUrl : null;
    this.fullVersionUrl = isWebUrl(fullVersionUrl) ? fullVersionUrl : null;
    // Never show a button that can't open a valid web page
    this.toolbarButtonEnabled = toolbarButtonEnabled && this.toolbarButtonUrl != null;
  }

  public boolean isOnboardingEnabled() {
    return this.onboardingEnabled;
  }

  /**
   * Returns <code>true</code> if onboarding should be displayed at each launch to all users,
   * even existing ones or those who already saw it, to test it.
   */
  public boolean isOnboardingForced() {
    return this.onboardingForced;
  }

  public boolean isToolbarButtonEnabled() {
    return this.toolbarButtonEnabled;
  }

  public String getToolbarButtonUrl() {
    return this.toolbarButtonUrl;
  }

  /**
   * Returns the URL opened by the onboarding slide presenting the full version,
   * or <code>null</code> if this slide shouldn't be displayed.
   */
  public String getFullVersionUrl() {
    return this.fullVersionUrl;
  }

  /**
   * Downloads and parses the remote configuration.
   * @throws IOException if the configuration can't be read or is invalid
   */
  public static RemoteConfig download() throws IOException {
    URLConnection connection = URLTools.toURL(System.getProperty(CONFIG_URL_PROPERTY, CONFIG_URL)).openConnection();
    connection.setConnectTimeout(CONNECT_TIMEOUT);
    connection.setReadTimeout(READ_TIMEOUT);
    connection.setUseCaches(false);
    connection.setRequestProperty("Accept", "application/json");
    if (connection instanceof HttpURLConnection) {
      HttpURLConnection httpConnection = (HttpURLConnection)connection;
      try {
        if (httpConnection.getResponseCode() != HttpURLConnection.HTTP_OK) {
          throw new IOException("Unexpected response code " + httpConnection.getResponseCode());
        }
        return parse(readContent(httpConnection.getInputStream()));
      } finally {
        httpConnection.disconnect();
      }
    } else {
      return parse(readContent(connection.getInputStream()));
    }
  }

  /**
   * Returns the configuration matching the given JSON <code>text</code>.
   * Missing values are considered as disabled.
   * @throws IOException if the text isn't a valid JSON object
   */
  static RemoteConfig parse(String text) throws IOException {
    Object root;
    try {
      root = JsonParser.parse(text);
    } catch (IllegalArgumentException ex) {
      throw new IOException("Invalid configuration: " + ex.getMessage());
    }
    if (!(root instanceof Map)) {
      throw new IOException("Invalid configuration: not an object");
    }
    Map<?, ?> config = (Map<?, ?>)root;
    return new RemoteConfig(isEnabled(config.get(ONBOARDING_ENABLED)),
        isEnabled(config.get(ONBOARDING_FORCED)),
        isEnabled(config.get(TOOLBAR_BUTTON_ENABLED)),
        getString(config.get(TOOLBAR_BUTTON_URL)),
        getString(config.get(FULL_VERSION_URL)));
  }

  private static String getString(Object value) {
    return value instanceof String ? (String)value : null;
  }

  private static boolean isEnabled(Object value) {
    return Boolean.TRUE.equals(value)
        || (value instanceof Double && ((Double)value).doubleValue() == 1);
  }

  /**
   * Returns <code>true</code> if <code>url</code> is an absolute http or https URL.
   */
  static boolean isWebUrl(String url) {
    if (url == null) {
      return false;
    }
    try {
      String protocol = URLTools.toURL(url).getProtocol();
      return "https".equals(protocol) || "http".equals(protocol);
    } catch (IOException ex) {
      return false;
    }
  }

  private static String readContent(InputStream in) throws IOException {
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte [] buffer = new byte [4096];
      int size;
      while ((size = in.read(buffer)) != -1) {
        out.write(buffer, 0, size);
        if (out.size() > MAX_CONTENT_SIZE) {
          throw new IOException("Configuration too large");
        }
      }
      return new String(out.toByteArray(), "UTF-8");
    } finally {
      in.close();
    }
  }
}
