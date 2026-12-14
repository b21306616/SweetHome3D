package com.eteks.sweethome3d.tools;

import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;

/** URL construction for external resources and relative paths inside archived models. */
public final class URLTools {
  private URLTools() {
  }

  public static URL toURL(String location) throws MalformedURLException {
    return toURL(null, location);
  }

  public static URL toURL(URL base, String location) throws MalformedURLException {
    try {
      // Existing catalogs may contain literal spaces, backslashes or unescaped percent signs.
      URI reference = new URI(location.replace('\\', '/').replace(" ", "%20")
          .replaceAll("%(?![0-9A-Fa-f]{2})", "%25"));
      if (reference.isAbsolute()) {
        return reference.toURL();
      }
      if (base == null) {
        throw new MalformedURLException("Missing protocol: " + location);
      }
      // jar: URIs are opaque. Resolve the entry separately to keep the archive URL intact.
      if ("jar".equals(base.getProtocol())) {
        String archive = base.toExternalForm();
        int entry = archive.indexOf("!/") + 1;
        URI path = new URI(archive.substring(entry));
        return new URI(archive.substring(0, entry) + path.resolve(reference)).toURL();
      }
      return base.toURI().resolve(reference).toURL();
    } catch (URISyntaxException | IllegalArgumentException ex) {
      throw (MalformedURLException)new MalformedURLException(location).initCause(ex);
    }
  }
}
