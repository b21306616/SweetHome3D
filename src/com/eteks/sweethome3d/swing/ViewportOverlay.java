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
    BufferedImage notice = active == null ? null : active.notice();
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
      if (active != null && (frame == null || frame.previous() == null && frame.start() != 0)) {
        ViewportEffects.draw(context, left, bottom, width, height, active.focalLength(width));
      }
      // Java images are stored top row first. A fractional DPI can round the
      // two edges of the native canvas independently by one pixel.
      BufferedImage preview = frame == null ? null : frame.image();
      if (preview != null && Math.abs(width - preview.getWidth()) <= 1
          && Math.abs(height - preview.getHeight()) <= 1) {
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
      }
      if (controls != null || notice != null) {
        gl.glEnable(GL2.GL_BLEND);
        gl.glBlendFunc(GL2.GL_SRC_ALPHA, GL2.GL_ONE_MINUS_SRC_ALPHA);
        gl.glPixelZoom(1, -1);
        if (notice != null) drawImage(gl, notice, left + (width - notice.getWidth()) / 2, bottom + notice.getHeight() + 10);
        if (controls != null) drawImage(gl, controls, left, bottom + height);
        if (axes != null) drawImage(gl, axes, left + width - axes.getWidth(), bottom + axes.getHeight());
      }
    } finally {
      gl.glPopClientAttrib();
      gl.glPopAttrib();
    }
  }

  static void paint(Graphics2D graphics, RenderPreview.Frame frame, BufferedImage notice, int w, int h) {
    Graphics2D g = (Graphics2D)graphics.create();
    if (frame != null) {
      if (frame.previous() != null) g.drawImage(frame.previous(), 0, 0, w, h, null);
      g.setComposite(AlphaComposite.SrcOver.derive(frame.opacity(System.nanoTime())));
      g.drawImage(frame.image(), 0, 0, w, h, null);
    }
    if (notice != null) {
      g.setComposite(AlphaComposite.SrcOver);
      g.drawImage(notice, (w - notice.getWidth()) / 2, h - notice.getHeight() - 10, null);
    }
    g.dispose();
  }

  static BufferedImage message(Component canvas, String text) {
    float dpi = canvas instanceof javax.media.j3d.Canvas3D
        ? (float)canvas.getGraphicsConfiguration().getDefaultTransform().getScaleX() : 1;
    Font font = new Font(Font.DIALOG, Font.PLAIN, Math.round(13 * dpi));
    FontMetrics fm = canvas.getFontMetrics(font);
    BufferedImage image = new BufferedImage(fm.stringWidth(text) + 26, fm.getHeight() + 14, BufferedImage.TYPE_INT_ARGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setColor(new Color(24, 54, 70, 235));
    g.fillRoundRect(0, 0, image.getWidth(), image.getHeight(), 12, 12);
    g.setFont(font);
    g.setColor(Color.WHITE);
    g.drawString(text, 13, fm.getAscent() + 7);
    g.dispose();
    return image;
  }

  // RenderPreview and NavigationPanel own tightly packed INT_RGB and INT_ARGB images.
  private static void drawImage(GL2 gl, BufferedImage image, int x, int top) {
    gl.glWindowPos2i(x, top);
    int[] pixels = ((DataBufferInt)image.getRaster().getDataBuffer()).getData();
    gl.glDrawPixels(image.getWidth(), image.getHeight(), GL2.GL_BGRA, GL2.GL_UNSIGNED_INT_8_8_8_8_REV,
        IntBuffer.wrap(pixels));
  }
}
