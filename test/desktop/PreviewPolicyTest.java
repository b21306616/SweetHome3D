package com.eteks.sweethome3d.swing;

import com.eteks.sweethome3d.j3d.CyclesRenderer.Pass;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import java.awt.image.BufferedImage;

public final class PreviewPolicyTest {
  public static void check() {
    for (var mode : DisplayQuality.values()) {
      for (boolean moving : new boolean[] {false, true}) {
        for (boolean parallel : new boolean[] {false, true}) {
          for (int stage = 0; stage <= 2; stage++) {
            Pass expected = null;
            if (mode == DisplayQuality.PHOTOREALISTIC && !moving && !parallel) {
              if (stage == 0) expected = Pass.MEDIUM;
              if (stage == 1) expected = Pass.FINAL;
            }
            if (RenderPreview.nextPass(mode, moving, parallel, stage) != expected)
              throw new AssertionError(mode + " motion=" + moving + " flat=" + parallel + " stage=" + stage);
          }
        }
      }
    }
    var frame = new RenderPreview.Frame(null, new BufferedImage(1,1,BufferedImage.TYPE_INT_RGB), 1);
    float last = 0;
    for (int t = 0; t <= 300; t++) {
      float opacity = frame.opacity(1 + t * 1_000_000L);
      if (t == 0 && opacity != 0 || opacity < last || opacity > 1) throw new AssertionError("Preview flicker");
      last = opacity;
    }
    if (last != 1) throw new AssertionError("Unfinished transition");
    System.out.println("HD, perspective refinement and flat view policy passed");
  }
}
