Redesign navigation in Arwana’s 3D pane so users can inspect one room, switch to a side view and bring the whole home back into view. Scrolling should give fine control up close and cover more distance from farther away.

# In scope

- Double magnification in five full wheel steps in Aerial view. Keep the point under the pointer fixed.

- Extend Aerial view zoom for close inspection. Pass through clear window glass and transparent walls, then stop before the first solid surface.

- Keep the navigation panel open in the upper left. Give each arrow a large, distinct target. Turn or tilt 5° per tap, stopping at any movement limit.

- Pan across Aerial view without changing the angle or zoom. Support both middle drag and the hand tool.

- Add **Fit home** to frame the whole visible home on demand.

- Add an XYZ cube with Front, Back, Left, Right and Top presets. Keep the current focus and zoom when switching to a preset.

- Use orthographic projection for each preset and restore perspective when the user rotates freely.

- Use HD for orthographic views and restore the selected rendering quality on return to perspective.

# Controls by mode

In Aerial view, the camera orbits the home. In Virtual visit, the user walks through it. The cube, preset views and Fit home appear only in Aerial view.

| Control | Aerial view | Virtual visit |
| --- | --- | --- |
| Mouse wheel | Zoom in or out around the pointer. | Walk forward or backward. |
| Left drag | Rotate around the home. | Look around. |
| Middle drag | Pan horizontally and vertically without changing the angle or zoom. | Move sideways or adjust eye height. |
| Navigation arrows | Rotate and zoom. | Walk and turn. |
| XYZ cube | Switch to a flat view from the chosen side or from above. | Hidden. |
| Fit home | Frame the entire visible home. | Hidden. |

## Always open controls

**Keep the Aerial view controls together.** Place the turn and tilt arrows around the orientation cube. Keep Zoom out, Zoom in, Pan, Fit home and the preset menu in view. Show the XYZ indicator as the view rotates.

**Reach all five views.** Click a visible face or choose any preset from the menu. The menu also works when the desired face is hidden.

**Check small panes.** Arwana lets users shrink the 3D pane by dragging the divider. When space is tight, the proposed layout moves buttons beside the cube to keep them accessible. The existing preference for hiding navigation remains available.

**Switch projection automatically.** Selecting Front, Back, Left, Right or Top produces a flat architectural view. Panning and zooming keep it flat. Free rotation by mouse or arrow restores perspective. In Virtual visit, keep perspective.

**Keep the user’s display quality setting.** Adaptive HD and Enhanced HD stay as selected. With Photorealistic, Live – Smooth movement or Live – Maximum detail, use interactive HD while the view is flat. Return to the selected quality automatically when perspective resumes.

**Proposed orientation.** Use the bottom edge of the 2D plan as Front and align Top with the plan.

Try Front in the mockup, then press a turn arrow to restore perspective. The example demonstrates the layout and the projection change. The final button sizes and zoom range may differ.

![Always open controls and automatic projection](visualize:fde1_bGliZmlsZV9NV0I4eFA2TWZhQ3dicTAzNFdXWVBn_FileDrive_4115142c28f4819197e0d7ccc0d63652)

## Close inspection in Aerial view

Point at a sofa near the right edge of the pane and scroll. The same spot on the sofa should stay under the pointer as it grows or shrinks. The user can inspect the sofa without selecting it or panning first.

**Stop at the first solid surface.** In perspective, if the pointer is over a sofa seen through clear glass, zoom through the glass and stop before the sofa. Do the same for walls made transparent. Pointing at a solid window frame stops the camera at the frame. At the limit, further inward scrolling leaves the view still. Scrolling back moves away immediately.

**Keep flat views flat.** In orthographic views, zoom changes the scale around the pointer. The camera does not have to move through the building.

Move the slider five steps from the center to double or halve the size of the sofa.

![Zoom around the pointer in Aerial view](visualize:fde1_bGliZmlsZV95ZXlKNTBRZTVTTjdyRmZ2YXdPSU5n_FileDrive_4115142c28f4819197e0d7ccc0d63652)

## Focus and zoom

**Preserve the detail being inspected.** Pan to an upstairs window and choose Front. Keep the focus on that part of the building and match the apparent size at that point as closely as the angle permits. A wall or roof may hide a detail from some angles. Only Fit home should deliberately pull back to show the entire building.

| Action | Proposed behavior |
| --- | --- |
| Release a pan, rotate, edit furniture or clear a selection | Keep the current focus. |
| Select a different item | Recenter only if the user enabled **Aerial view centered on selection**. |
| Press **Fit home** | Clear the pan and frame all visible levels. Keep the angle and projection. |
| Recall a saved viewpoint | Restore the saved focus, zoom, projection and visible levels. |

# Proposed technical design

**One focus point for Aerial view.** The 3D controller keeps the point the camera rotates around, viewing angle, projection and visible width at that point. This lets the renderer show the same area after panning or switching to a flat view. Keep the existing visitor camera independent.

**Input and feedback.** The 3D pane passes the pointer position, precise scroll amount and viewport dimensions to the controller. A button press acts once immediately. Holding repeats after a short delay. Releasing, cancelling or losing focus stops repetition. Show when an action has reached its limit.

**Zoom and pan.** Use a consistent ratio for each full wheel step and accept fractional steps. Limit each movement to the available distance to the first solid surface. Move the focus only as far as the camera actually moved. Middle drag or the hand tool should move the view without selecting furniture.

**Switching views.** A preset changes the angle and switches the interactive renderer to parallel projection. Free rotation converts back to perspective using the same focus and visible width. Fit home computes the scale from the visible building and the usable pane area.

**Compatibility.** Keep existing keyboard commands, editing gestures and right-click menus. Keep camera navigation independent of photo and video export settings. Check that the new controls work both in the main window and in the detached 3D pane.

# Implementation phases

Review each phase before implementation. The proposed order starts with the unreliable button presses. The new navigation panel can then reuse the same input handling.

| Phase | Proposed outcome |
| --- | --- |
| 1. Button response | Make every valid tap count and stop movement on release. |
| 2. Wheel zoom | Keep the pointer on the detail and stop at the first solid surface. |
| 3. Pan and Fit home | Keep a movable focus point, restore a full view on demand and support sideways movement in Virtual visit. |
| 4. Gizmo and presets | Add the open layout, cube, flat views and automatic HD switching. |
| 5. Saved views and final checks | Verify saved framing, older home files, editing and rendering across the complete workflow. |

## Phase 1. Reliable navigation buttons

**Goal.** A quick click on an enabled button gives one visible response in Aerial view and Virtual visit. Each later click counts, even while the previous movement is still being drawn.

**Reproduce the failure.** Try short presses at the centers and edges of the buttons with the camera away from its movement limits. Check the number of button presses, camera changes and visible movements separately. Repeat with live preview active.

**Handle the press directly.** In `HomeComponent3D`, use the whole button area and send one action on press. Track the pressed button until release or cancellation, independently of repaint requests. Prevent the same press from selecting furniture or starting a camera drag.

**Turn or tilt 5° per click.** A valid press moves immediately. For a hold, the proposed starting values are a 300 ms delay followed by a steady 45° per second. Stop on release, pointer exit, loss of focus or mode change. Show when a direction is unavailable. Leave keyboard shortcuts unchanged.

**Verify.** In each camera mode, 20 quick horizontal taps in one direction must turn the camera exactly 100°. Include a press that gives the pane focus and a release before the first timer tick. Check that a held button stops without an extra step or selection change. Test docked and detached panes at 100%, 125%, 150% and 200% Windows display scaling.

**Test coverage.** Extend camera input checks in `HomeCameraTest.java` and preview event checks in `LiveDetailTest.java`. Add a focused desktop check for action counts, disabled directions and cancellation. The planning example tests the proposed feel. Verification in Arwana remains part of implementation.

## Phase 2. Wheel zoom

**Goal.** A short scroll adjusts the view precisely. A long scroll covers more distance without requiring extra turns of the wheel. Keep the point under the pointer fixed. In Virtual visit, keep the wheel for walking.

**Use Balanced zoom.** Five ordinary wheel steps in double magnification, and five steps out halve it. Each inward step multiplies magnification by about 1.149. Use the reciprocal when zooming out. Reverse the same number of steps to restore the starting view if no limit intervenes.

**Process every step.** Read precise wheel input in `HomeComponent3D` and pass the full amount, pointer location and pane dimensions to `HomeController3D`. Treat fractional and combined steps consistently. Base each change on the latest requested camera state so a fast scroll does not build up a queue of movements.

**Keep focus and stop safely.** Introduce the movable aerial focus that Phase 3 will also use. In perspective, check the full path toward the point under the mouse. Allow clearance before the first solid surface, including locked items and thin walls. Apply the same movement limit to the focus point to prevent sideways drift. Over empty space, use the current focus depth. In flat views, apply the same ratio to the visible width.

**Verify.** Five separate steps, ten half steps and a single event covering five steps should each double the apparent size at the focus depth. Check the reverse direction, the first step away from a limit, locked objects, clear glass, solid frames, thin walls and empty space. Repeat at pane edges, in a detached pane and with live preview. Confirm that motion stops when input ends.

## Phase 3. Panning and Fit home

**Move the view.** In Aerial view, hold the middle mouse button or select the hand tool and drag with the left button. The proposed behavior makes the scene follow the pointer horizontally, vertically or diagonally. Release to stop. Clicking the hand again or pressing Escape leaves the tool.

**Keep the focus after a drag.** Reuse the focus point introduced in Phase 2. Convert screen movement to a change in camera position and focus using the current zoom and orientation. Keep the same distance and angle. A pan must never move furniture or change the selection.

**Move the virtual visitor.** Middle drag moves the visitor sideways and adjusts eye height within the existing limits. Use the visitor controller’s sideways and elevation controls. Keep wheel walking and left drag to look around.

**Fit home.** Calculate the visible bounds across all displayed levels. Allow space for the always open controls and a small margin. The proposed behavior preserves the current angle and projection, so fitting from Front still shows Front. Check flat views again after Phase 4.

**Verify.** Pan in every direction at several zoom levels, across selected furniture and past the gizmo. Confirm the view stays put on release, during the next zoom and after a resize. Fit a tall home, a wide home and a multilevel home in both docked and detached panes. Check an empty home and the visitor’s height limits.

## Open questions

- Should Fit home keep the current viewing angle and projection or return to a standard aerial perspective?

# What the code shows

**Wheel.** The 3D pane reads whole wheel steps. One ordinary step moves the aerial camera 12.5 cm at every distance and moves the visitor 2.5 cm. See `HomeComponent3D.java` at lines 1990–2001 and `HomeController3D.java` at lines 1270–1305 and 1467–1472.

**Arrows.** The two center buttons have a target just 12 pixels across. Movement depends on a timer, and the pane uses repaint requests to decide whether a button took a click. These are possible causes of missed taps. Reproduce the problem in the app before confirming the cause. See `HomeComponent3D.java` at lines 743–835 and 1909–1978.

**Panning.** The current camera recalculates the center after a drag, changes to the home and viewpoint recall. The existing **Aerial view centered on selection** preference is off by default. See `HomeController3D.java` at lines 952–956, 1035–1054 and 1342–1355 and `DefaultUserPreferences.properties` at line 74.

**Zoom range.** Aerial view stops at a minimum distance based on the size of the home. For a 10 m × 10 m × 3 m home, the camera stops about 7.6 m from the center. Centering the aerial view on a selection can reduce that distance. A faster wheel alone reaches the same limit sooner. See `HomeController3D.java` at lines 1270–1305.

**Surface detection.** The existing code in `HomeComponent3D.java` at lines 2392–2417 identifies the object under the pointer. The zoom limit also needs the distance to its surface. Java 3D can provide that distance. Test rapid scrolling against thin walls and locked furniture in the running app.

**Transparent surfaces.** Arwana’s selection code already skips transparent parts of doors and windows and walls made transparent. Use that behavior to guide zoom and test glass panes separately from their solid frames. See `HomePieceOfFurniture3D.java` at lines 602–605 and 1148–1164, and `Wall3D.java` at line 186.

**Preset views.** Arwana’s 3D pane currently uses perspective. The existing camera can face all five directions. Flat elevations need additional work because the current side view renderer omits the navigation controls and fixes the viewing angle. See `HomeComponent3D.java` at lines 558–588, 938–940 and 1748–1762.

**Live preview.** The current Cycles preview uses a perspective camera. Pause it for orthographic views and discard late frames so they cannot cover the flat view. Restore it on return to perspective. Test switching projections while a render is in progress. See `RenderPreview.java` at lines 71–81 and 117–169 and `cycles_worker.py` at lines 174–190.

**Saved views.** The current camera stores its position and lens. The proposed design also remembers the projection, zoom and point the view rotates around. Older homes would open in perspective. Keep photo and video export settings independent of navigation. See `HomeController3D.java` at lines 208–237 and 1342–1348.