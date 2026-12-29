package com.eteks.sweethome3d.swing;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import javax.swing.Timer;

import com.eteks.sweethome3d.j3d.HomePieceOfFurniture3D;
import com.eteks.sweethome3d.model.HomeDoorOrWindow;

/** Owns transient door motion for one interactive canvas. Runs on the event dispatch thread. */
final class VisitorDoorAnimator {
  private final Map<HomeDoorOrWindow, Motion> active = new IdentityHashMap<>();
  private final Timer timer = new Timer(16, ev -> tick(System.nanoTime()));
  private final Runnable changed;

  VisitorDoorAnimator(Runnable changed) {
    this.changed = changed;
  }

  boolean isOpen(HomeDoorOrWindow door) {
    return active.containsKey(door);
  }

  boolean isActive() {
    return !active.isEmpty();
  }

  void approach(Map<HomeDoorOrWindow, Double> distances,
                Function<HomeDoorOrWindow, HomePieceOfFurniture3D> lookup) {
    if (active.isEmpty() && distances.isEmpty()) return;
    long now = System.nanoTime();
    for (var entry : active.entrySet()) {
      if (!distances.containsKey(entry.getKey())) entry.getValue().leave(now);
    }
    for (var entry : distances.entrySet()) {
      HomeDoorOrWindow door = entry.getKey();
      if ("eTeks#doorFrame".equals(door.getCatalogId()) || "eTeks#roundDoorFrame".equals(door.getCatalogId())) continue;
      HomePieceOfFurniture3D branch = lookup.apply(door);
      if (branch == null) continue;
      Motion motion = active.computeIfAbsent(door, key -> new Motion(branch, now));
      motion.closeAt = 0;
      // Fast steps can cover the opening interval in one event. Never intersect a lagging panel.
      motion.fraction = Math.max(motion.fraction, Math.clamp((130 - entry.getValue()) / 55, 0, 1));
    }
    if (!active.isEmpty()) {
      tick(now);
      if (!timer.isRunning() && active.values().stream().anyMatch(Motion::moving)) timer.start();
    }
  }

  void tick(long now) {
    active.values().removeIf(motion -> motion.advance(now));
    if (active.values().stream().noneMatch(Motion::moving)) timer.stop();
    if (active.isEmpty()) changed.run();
  }

  void reset() {
    timer.stop();
    if (active.isEmpty()) return;
    for (Motion motion : active.values()) motion.branch.setVisitorOpening(0);
    active.clear();
    changed.run();
  }

  private static final class Motion {
    final HomePieceOfFurniture3D branch;
    long previous, closeAt;
    double fraction;

    Motion(HomePieceOfFurniture3D branch, long now) {
      this.branch = branch;
      this.previous = now;
    }

    boolean moving() {
      return closeAt != 0 || fraction < 1;
    }

    void leave(long now) {
      if (closeAt == 0) closeAt = now + 300_000_000L;
    }

    boolean advance(long now) {
      if (closeAt == 0) {
        fraction = Math.min(1, fraction + (now - previous) / 350_000_000.);
      } else if (now > closeAt) {
        fraction = Math.max(0, fraction - (now - Math.max(previous, closeAt)) / 450_000_000.);
      }
      previous = now;
      branch.setVisitorOpening(fraction * fraction * (3 - 2 * fraction));
      return fraction == 0 && closeAt != 0;
    }
  }
}
