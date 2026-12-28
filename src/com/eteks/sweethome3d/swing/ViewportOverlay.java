package com.eteks.sweethome3d.swing;

import java.awt.*;
import java.awt.image.BufferedImage;
import com.eteks.sweethome3d.tools.OperatingSystem;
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
  static void draw(RenderPreview active, BufferedImage controls, BufferedImage axes) {
    RenderPreview.Frame frame = active == null ? null : active.frame();
    GLContext context = GLContext.getCurrent();
    // Windows composes windowed canvases. A second wait in the Intel driver can
    // cost two refresh cycles per swap. Only change the interactive GL context.
    if (active != null && OperatingSystem.isWindows() && context.getSwapInterval() != 0
        && context.getAttachedObject("arwana.swapConfigured") == null) {
      context.attachObject("arwana.swapConfigured", Boolean.TRUE);
      try {
        context.setSwapInterval(0);
      } catch (com.jogamp.opengl.GLException unsupported) {
        // Keep the driver default if the device does not offer swap control.
      }
    }
    if (active == null && controls == null) return;
    GL2 gl = context.getGL().getGL2();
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
      boolean fits = frame != null && active.fits(frame, width, height);
      if (active != null && (!fits || frame.previous() == null && frame.start() != 0)) {
        ViewportEffects.draw(context, left, bottom, width, height, active.focalLength(width));
      }
      // Java images are stored top row first. A fractional DPI can round the
      // two edges of the native canvas independently by one pixel.
      if (fits) {
        BufferedImage preview = frame.image();
        gl.glDisable(GL2.GL_BLEND);
        gl.glPixelZoom((float)width / preview.getWidth(), -(float)height / preview.getHeight());
        float opacity = frame.opacity(System.nanoTime());
        if (opacity < 1) {
          if (frame.previous() != null) drawImage(gl, frame.previous(), left, bottom + height);
          gl.glEnable(GL2.GL_BLEND);
          gl.glBlendColor(0, 0, 0, opacity);
          gl.glBlendFunc(GL2.GL_CONSTANT_ALPHA, GL2.GL_ONE_MINUS_CONSTANT_ALPHA);
        }
        drawImage(gl, preview, left, bottom + height);
        active.drawn(frame);
      }
      if (controls != null || axes != null) {
        gl.glEnable(GL2.GL_BLEND);
        gl.glBlendFunc(GL2.GL_SRC_ALPHA, GL2.GL_ONE_MINUS_SRC_ALPHA);
        gl.glPixelZoom(1, -1);
        if (controls != null) drawImage(gl, controls, left, bottom + height);
        if (axes != null) drawImage(gl, axes, left + width - axes.getWidth(), bottom + axes.getHeight());
      }
    } finally {
      gl.glPopClientAttrib();
      gl.glPopAttrib();
    }
  }

  static void paint(Graphics2D graphics, RenderPreview active, int w, int h) {
    RenderPreview.Frame frame = active.frame();
    var scale = graphics.getTransform();
    if (frame == null || !active.fits(frame, (int)Math.round(w * scale.getScaleX()),
        (int)Math.round(h * scale.getScaleY()))) return;
    Graphics2D g = (Graphics2D)graphics.create();
    try {
      if (frame.previous() != null) g.drawImage(frame.previous(), 0, 0, w, h, null);
      g.setComposite(AlphaComposite.SrcOver.derive(frame.opacity(System.nanoTime())));
      g.drawImage(frame.image(), 0, 0, w, h, null);
      active.drawn(frame);
      active.swapped();
    } finally { g.dispose(); }
  }

  // RenderPreview and NavigationPanel own tightly packed INT_RGB and INT_ARGB images.
  private static void drawImage(GL2 gl, BufferedImage image, int x, int top) {
    gl.glWindowPos2i(x, top);
    int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    gl.glDrawPixels(image.getWidth(), image.getHeight(), GL2.GL_BGRA, GL2.GL_UNSIGNED_INT_8_8_8_8_REV,
        IntBuffer.wrap(pixels));
  }
}
