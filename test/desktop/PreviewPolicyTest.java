package com.eteks.sweethome3d.swing;

import com.eteks.sweethome3d.j3d.CyclesProgress;
import com.eteks.sweethome3d.j3d.CyclesRenderer.Pass;
import com.eteks.sweethome3d.model.UserPreferences.DisplayQuality;
import com.eteks.sweethome3d.swing.RenderPreview.State;
import com.eteks.sweethome3d.swing.RenderPreview.Status;
import java.awt.image.BufferedImage;

public final class PreviewPolicyTest {
  private static CyclesProgress.Status sample(double fraction, long millis) {
    return new CyclesProgress.Status("sampling", 1, 1, (int)(fraction * 100), 100, fraction,
        millis, "CPU", 50, -1, false, false, false);
  }

  private static void checkProgress() {
    var draft = new RenderPreview.PassProgress(null, 0, false);
    var previous = sample(.33, 400);
    if (!draft.read(previous, 0).equals(new Status(State.RENDERING, 33, -1)))
      throw new AssertionError("Preview ETA confused with time to maximum quality");
    var pass = new RenderPreview.PassProgress(previous, 0, true);
    if (!pass.read(previous, 0).equals(new Status(State.REFINING)))
      throw new AssertionError("Reused progress from the previous render");
    long second = 1_000_000_000L;
    if (!pass.read(sample(.10, 90500), second).equals(new Status(State.REFINING, 10, 91))
        || !pass.read(sample(.10, 90500), 3 * second).equals(new Status(State.REFINING, 10, 89)))
      throw new AssertionError("Clock restarted between samples");
    if (!pass.read(sample(.25, -1), 4 * second).equals(new Status(State.REFINING, 25, 15)))
      throw new AssertionError("Missing fallback estimate");
    if (pass.read(sample(.25, -1), 20 * second).remainingSeconds() != -1)
      throw new AssertionError("Expired estimate");
    if (!pass.read(sample(1, 0), 21 * second).equals(new Status(State.REFINING, 99, -1))
        || new Status(State.COMPLETE).percent() != 100)
      throw new AssertionError("Completion must wait for display");
    var retry = new RenderPreview.PassProgress(null, 0, true);
    if (retry.read(sample(.10, -1), second).remainingSeconds() != -1
        || retry.read(null, 121 * second).state() != State.QUIET)
      throw new AssertionError("Stale ETA or missing retry warning");
  }

  public static void check() {
    checkProgress();
    for (var mode : DisplayQuality.values()) {
      for (boolean moving : new boolean[] {false, true}) {
        for (boolean parallel : new boolean[] {false, true}) {
          for (int stage = 0; stage <= 2; stage++) {
            Pass expected = null;
            if (mode == DisplayQuality.PHOTOREALISTIC && !moving && !parallel) {
              if (stage == 0) expected = Pass.DRAFT;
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
