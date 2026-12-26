package com.eteks.sweethome3d.swing;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.IntBuffer;

import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLContext;

/** Draws the preview and navigation in the current Java 3D back buffer. */
final class ViewportOverlay {
  private ViewportOverlay() { }

  // Canvas3D.postRender runs with Java 3D's GL2 context current. Keeping all
  // layers on one surface avoids the blank frame when Swing clips the canvas.
  // Use device pixels directly to preserve both HiDPI text and Cycles detail.
  static void draw(BufferedImage preview, BufferedImage controls, BufferedImage axes) {
    if (preview == null && controls == null) return;
    GL2 gl = GLContext.getCurrentGL().getGL2();
    int[] viewport = new int[4];
    gl.glGetIntegerv(GL2.GL_VIEWPORT, viewport, 0);
    int left = viewport[0], bottom = viewport[1], width = viewport[2], height = viewport[3];
    gl.glPushAttrib(GL2.GL_ENABLE_BIT | GL2.GL_CURRENT_BIT | GL2.GL_PIXEL_MODE_BIT | GL2.GL_COLOR_BUFFER_BIT);
    gl.glPushClientAttrib(GL2.GL_CLIENT_PIXEL_STORE_BIT);
    try {
      gl.glDisable(GL2.GL_DEPTH_TEST);
      gl.glDisable(GL2.GL_ALPHA_TEST);
      gl.glDisable(GL2.GL_STENCIL_TEST);
      gl.glDisable(GL2.GL_FOG);
      gl.glDisable(GL2.GL_TEXTURE_2D);
      gl.glPixelStorei(GL2.GL_UNPACK_ROW_LENGTH, 0);
      gl.glPixelStorei(GL2.GL_UNPACK_ALIGNMENT, 4);
      gl.glPixelStorei(GL2.GL_UNPACK_SKIP_PIXELS, 0);
      gl.glPixelStorei(GL2.GL_UNPACK_SKIP_ROWS, 0);
      // Java images are stored top row first. A fractional DPI can round the
      // two edges of the native canvas independently by one pixel.
      if (preview != null && Math.abs(width - preview.getWidth()) <= 1
          && Math.abs(height - preview.getHeight()) <= 1) {
        gl.glDisable(GL2.GL_BLEND);
        gl.glPixelZoom((float)width / preview.getWidth(), -(float)height / preview.getHeight());
        drawImage(gl, preview, left, bottom + height);
      }
      if (controls != null) {
        gl.glEnable(GL2.GL_BLEND);
        gl.glBlendFunc(GL2.GL_SRC_ALPHA, GL2.GL_ONE_MINUS_SRC_ALPHA);
        gl.glPixelZoom(1, -1);
        drawImage(gl, controls, left, bottom + height);
        if (axes != null) drawImage(gl, axes, left + width - axes.getWidth(), bottom + axes.getHeight());
      }
    } finally {
      gl.glPopClientAttrib();
      gl.glPopAttrib();
    }
  }

  // RenderPreview and NavigationPanel own tightly packed INT_RGB and INT_ARGB images.
  private static void drawImage(GL2 gl, BufferedImage image, int x, int top) {
    gl.glWindowPos2i(x, top);
    int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    gl.glDrawPixels(image.getWidth(), image.getHeight(), GL2.GL_BGRA, GL2.GL_UNSIGNED_INT_8_8_8_8_REV,
        IntBuffer.wrap(pixels));
  }
}
