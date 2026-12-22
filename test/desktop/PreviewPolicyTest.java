package com.eteks.sweethome3d.swing;

import java.awt.Dimension;
import com.eteks.sweethome3d.j3d.CyclesRenderer.Pass;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;

/** Check camera motion, the first stationary frame, and both refinement steps. */
public final class PreviewPolicyTest {
  public static void check() {
    DisplayQuality detail = DisplayQuality.LIVE_DETAIL;
    for (var pane : new Dimension[] {new Dimension(995, 620), new Dimension(1334, 842),
                                     new Dimension(3840, 2160), new Dimension(1440, 2560)}) {
      Pass[] stages = {Pass.DETAIL, Pass.MEDIUM, Pass.FINAL};
      for (int stage = 0; stage < stages.length; stage++) {
        Pass pass = RenderPreview.nextPass(detail, false, stage);
        if (pass != stages[stage] || !pane.equals(RenderPreview.renderSize(detail, pass, pane.width, pane.height)))
          throw new AssertionError("Reduced resolution or incorrect pass at " + pane + " stage " + stage);
      }
    }
    if (RenderPreview.nextPass(detail, true, 0) != Pass.DETAIL
        || RenderPreview.nextPass(DisplayQuality.LIVE_SMOOTH, true, 0) != Pass.MOTION
        || RenderPreview.renderSize(DisplayQuality.LIVE_SMOOTH, Pass.MOTION, 1600, 900).width != 320)
      throw new AssertionError("Live priorities lost");
    System.out.println("Full-size preview and refinement sequence passed");
  }
}
