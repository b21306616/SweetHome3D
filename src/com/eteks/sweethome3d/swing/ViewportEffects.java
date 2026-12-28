package com.eteks.sweethome3d.swing;

import com.jogamp.opengl.GL2;
import com.jogamp.opengl.GLContext;
import com.jogamp.opengl.GLException;
import java.nio.Buffer;
import java.nio.charset.StandardCharsets;

/** A single full-resolution HD pass, before Cycles, axes and navigation are drawn.
 * The color and depth copies belong to this canvas's GL context, never to the model. */
final class ViewportEffects {
  private static final String KEY = ViewportEffects.class.getName();
  private static final boolean DISABLED = Boolean.getBoolean("arwana.disableViewportEffects");
  private static final String VERTEX = """
      #version 120
      varying vec2 uv;
      void main() {
        gl_Position = gl_Vertex;
        uv = 0.5 * gl_Vertex.xy + 0.5;
      }
      """;
  private static final String FRAGMENT = """
      #version 120
      varying vec2 uv;
      uniform sampler2D scene;
      uniform sampler2D depths;
      uniform vec2 pixel;
      uniform float focal;

      // In perspective, inverse distance is linear across a plane in screen space.
      // Opposing slopes cancel on flat tiles. Only nearby inside corners darken.
      float slope(vec2 offset, float z, float radius) {
        float neighbor = 1.0 - texture2D(depths, uv + offset * pixel).r;
        float diff = (neighbor - z) / max(z, 0.000001);
        float s = diff * focal / radius;
        return s * inversesqrt(1.0 + s*s) * (1.0 - smoothstep(0.12, 0.50, abs(diff)));
      }
      float pairShade(vec2 offset, float z, float radius) {
        return max(0.0, slope(offset, z, radius) + slope(-offset, z, radius) - 0.04);
      }
      // Fixed spiral offsets. No time-dependent noise or history from an earlier camera.
      float shade(float r, float z) {
        float ao = 0.0;
        vec2 dir = vec2(1.0, 0.0);
        for (int i = 0; i < 14; i++) {
          float t = (float(i) + 0.5) / 14.0;
          float radius = 1.0 + 4.3*r*t*t;
          ao += pairShade(dir * radius, z, radius);
          dir = mat2(0.36237,0.93204,-0.93204,0.36237) * dir;
        }
        return ao / 14.0;
      }
      float luma(vec3 c) { return dot(c, vec3(0.299,0.587,0.114)); }
      void main() {
        vec3 color = texture2D(scene, uv).rgb;
        float z = 1.0 - texture2D(depths, uv).r;
        // Limit smoothing to high contrast, slanted edges. Do not soften grout
        // or horizontal and vertical edges that already line up with the grid.
        vec2 dx = vec2(pixel.x, 0.0), dy = vec2(0.0, pixel.y);
        vec3 left = texture2D(scene, uv-dx).rgb, right = texture2D(scene, uv+dx).rgb;
        vec3 up = texture2D(scene, uv+dy).rgb, down = texture2D(scene, uv-dy).rgb;
        float gx = luma(right-left), gy = luma(up-down);
        float edge = smoothstep(0.07,0.30,min(abs(gx),abs(gy)));
        if (edge > 0.0) {
          vec2 stepUV = normalize(vec2(-gy,gx)) * pixel * 0.86;
          vec3 along = 0.5 * (texture2D(scene,uv+stepUV).rgb + texture2D(scene,uv-stepUV).rgb);
          color = mix(color, along, 0.80 * edge);
        }
        // Temper isolated bright or dark pixels along thin metal and glass
        // edges. A continuous line has at least one matching neighbor.
        vec4 neighbors = vec4(luma(left),luma(right),luma(up),luma(down));
        vec2 hi = max(neighbors.xy,neighbors.zw), lo = min(neighbors.xy,neighbors.zw);
        float y = luma(color);
        float spike = max(y - max(hi.x,hi.y), min(lo.x,lo.y) - y);
        color = mix(color, 0.25 * (left+right+up+down), 0.45 * smoothstep(0.12,0.46,spike));
        if (z > 0.00001 && focal > 0.0) {
          float r = clamp(focal * 0.004, 2.0, 7.0);
          float ao = shade(r,z);
          color *= 1.0 - min(0.27, 0.39*ao);
        }
        gl_FragColor = vec4(color, 1.0);
      }
      """;

  private final int[] textures = new int[2];
  private int program, pixel, focal, width, height;
  private boolean unsupported;

  static void draw(GLContext context, int x, int y, int w, int h, float focalLength) {
    if (DISABLED || w < 2 || h < 2 || !context.hasGLSL()) return;
    ViewportEffects effects = (ViewportEffects)context.getAttachedObject(KEY);
    if (effects == null) {
      effects = new ViewportEffects();
      context.attachObject(KEY, effects);
    }
    if (!effects.unsupported) effects.apply(context.getGL().getGL2(), x, y, w, h, focalLength);
  }

  private static void attach(GL2 gl, int program, int type, String source) {
    int shader = gl.glCreateShader(type);
    try {
      gl.glShaderSource(shader, 1, new String[] {source}, (int[])null, 0);
      gl.glCompileShader(shader);
      int[] result = new int[1];
      gl.glGetShaderiv(shader, GL2.GL_COMPILE_STATUS, result, 0);
      if (result[0] == 0) {
        byte[] message = new byte[1024];
        gl.glGetShaderInfoLog(shader, message.length, result, 0, message, 0);
        throw new GLException(new String(message, 0, result[0], StandardCharsets.UTF_8));
      }
      gl.glAttachShader(program, shader);
    } finally {
      gl.glDeleteShader(shader);
    }
  }

  private void init(GL2 gl) {
    program = gl.glCreateProgram();
    attach(gl, program, GL2.GL_VERTEX_SHADER, VERTEX);
    attach(gl, program, GL2.GL_FRAGMENT_SHADER, FRAGMENT);
    gl.glLinkProgram(program);
    int[] status = new int[1];
    gl.glGetProgramiv(program, GL2.GL_LINK_STATUS, status, 0);
    if (status[0] == 0) throw new GLException("Cannot link HD shaders");
    gl.glUseProgram(program);
    gl.glUniform1i(gl.glGetUniformLocation(program, "scene"), 0);
    gl.glUniform1i(gl.glGetUniformLocation(program, "depths"), 1);
    pixel = gl.glGetUniformLocation(program, "pixel");
    focal = gl.glGetUniformLocation(program, "focal");
    gl.glGenTextures(2, textures, 0);
  }

  private void apply(GL2 gl, int x, int y, int w, int h, float focalLength) {
    int[] saved = new int[2];
    gl.glGetIntegerv(GL2.GL_CURRENT_PROGRAM, saved, 0);
    gl.glGetIntegerv(GL2.GL_ACTIVE_TEXTURE, saved, 1);
    gl.glPushAttrib(GL2.GL_TEXTURE_BIT | GL2.GL_POLYGON_BIT | GL2.GL_CURRENT_BIT);
    try {
      if (program == 0) init(gl);
      for (int i = 0; i < 2; i++) {
        gl.glActiveTexture(GL2.GL_TEXTURE0 + i);
        gl.glBindTexture(GL2.GL_TEXTURE_2D, textures[i]);
        if (w != width || h != height) {
          gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MIN_FILTER, GL2.GL_LINEAR);
          gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_MAG_FILTER, GL2.GL_LINEAR);
          gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_S, GL2.GL_CLAMP_TO_EDGE);
          gl.glTexParameteri(GL2.GL_TEXTURE_2D, GL2.GL_TEXTURE_WRAP_T, GL2.GL_CLAMP_TO_EDGE);
          gl.glTexImage2D(GL2.GL_TEXTURE_2D, 0, i == 0 ? GL2.GL_RGBA8 : GL2.GL_DEPTH_COMPONENT24,
              w, h, 0, i == 0 ? GL2.GL_RGBA : GL2.GL_DEPTH_COMPONENT, GL2.GL_UNSIGNED_INT, (Buffer)null);
        }
        gl.glCopyTexSubImage2D(GL2.GL_TEXTURE_2D, 0, 0, 0, x, y, w, h);
      }
      if (gl.glGetError() != GL2.GL_NO_ERROR) throw new GLException("Cannot copy HD buffers");
      width = w;
      height = h;
      gl.glUseProgram(program);
      gl.glUniform2f(pixel, 1f / w, 1f / h);
      gl.glUniform1f(focal, focalLength);
      gl.glDisable(GL2.GL_CULL_FACE);
      gl.glDisable(GL2.GL_BLEND);
      gl.glPolygonMode(GL2.GL_FRONT_AND_BACK, GL2.GL_FILL);
      gl.glBegin(GL2.GL_TRIANGLE_STRIP);
      gl.glVertex2f(-1, -1);
      gl.glVertex2f(1, -1);
      gl.glVertex2f(-1, 1);
      gl.glVertex2f(1, 1);
      gl.glEnd();
    } catch (GLException ex) {
      unsupported = true;
      if (program != 0) gl.glDeleteProgram(program);
      gl.glDeleteTextures(2, textures, 0);
      System.err.println("Using native HD shading: " + ex.getMessage());
    } finally {
      gl.glUseProgram(saved[0]);
      gl.glPopAttrib();
      gl.glActiveTexture(saved[1]);
    }
  }
}
