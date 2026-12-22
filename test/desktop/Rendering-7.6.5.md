# Rendering verification for Arwana 7.6.5

This report describes the earlier build. The [follow-up audit and results](Rendering-audit-7.6.5.md) cover the current preview, export profiles and tests.

This development build uses Blender 5.3.0 x64 (02f0899d78e3) in background mode for Cycles. The Windows installer stages its own copy. The Java application remains the editor. The render service starts on demand and communicates locally. A scene edit can require re-exporting the snapshot. Camera-only updates reuse the process while it is available.

## How quality behaves

| Setting | Moving | After settling |
| --- | --- | --- |
| Adaptive HD | Native Java 3D, with antialiasing adjusted after sustained frame time changes | Oversampling for small panes, aiming for the pixel count of 1280 by 720, with a native fallback and extra headroom on fast devices |
| Enhanced HD | Antialiasing enabled where supported | Higher oversampling budget up to the equivalent of 1920 by 1080 for small panes |
| Refine when still | Native navigation | A draft followed by a denoised Cycles preview |
| Live with smooth movement | One sample per pixel with a reduced pixel budget | Same stationary preview |
| Live with maximum detail | Five samples per pixel with the full preview pixel budget | Same stationary preview |

The renderer uses a single in-flight preview. During continuous Live movement the last completed motion frame can lag input. A change of scene, selection, view size, navigation gesture or display mode invalidates previous work. The native view handles selection and remains usable while Cycles is unavailable. Preview time depends on the graphics driver, scene size and processor. The stationary Cycles profile uses up to 32 samples. Final Cycles frames use up to 128 samples, adaptive sampling, eight bounces, Open Image Denoise, a fixed seed and AgX.

The Auto size is a suggestion based on system resources, scene item count and recent render speed. Manual choices stay available. The HD profiles do not invent surface detail on objects without detailed geometry or textures. Lens, lighting, scale, camera position and the quality of imported assets all affect realism.

## Evidence from the development PC

This machine has approximately 16 GB of RAM. The smoke tests used CPU rendering. Timings below are observations at small sizes, not benchmarks for minimum hardware. Compilation and test workloads ran concurrently during some tests.

* The Studio Kitchen test produced a 384 by 216 draft in 5.25 seconds, changed the camera in 0.24 seconds and produced a final frame in 7.06 seconds with the locally installed runtime. Equivalent tests using the privately staged runtime produced distinct draft, motion and final frames for the bow-window apartment Hall and the four-bedroom house Living room.
* The 250-frame moving camera test used the four-bedroom house and the final Cycles profile at 96 by 54. The job completed in 267 seconds. Blender independently identified a 25 fps, 250-frame movie. A separate test decoded all 250 generated JPEG samples from an indexed 720 by 405 movie and checked their values. An intentionally incomplete file failed finalization.
* The editor tests used disposable profiles and captured native pixels at 100%, 125%, 150% and 200% Java display scaling on one screen. The preview checks exercised all five modes and the return to Adaptive HD. Batch cancellation, restart and a short saved movie were exercised through the Swing dialogs.
* The desktop test suite checks that preferences survive restart, opening export controllers leaves project dimensions intact, the recorded camera takes precedence for movie rendering, unavailable engines produce an explicit error and Auto respects manual overrides.

## Additional checks

* Cycles produced a nonblank 160 by 90 final-profile frame from the first stored viewpoint of each of the nine example homes. The complete desktop suite passed in 6 minutes 17 seconds. This included the existing near-wall and hall-door checks for legacy renderers. Earlier runs hit time limits under concurrent load.
* A final 1280 by 720 Studio Kitchen image took 303 seconds on the CPU with a six-thread render budget while other tests and packaging ran. This timing is specific to this workload. Full-size video on a weak PC can take hours or days.
* The GUI tests exercised all 15 presets, saved a three-frame movie, cancelled and restarted a batch, and verified the Cancel and explicit Sunflow choices with a missing Cycles runtime. The CPU retry test injected one GPU initialization failure in a temporary copy of the worker. The actual CPU renderer completed the retry. The lens checks produced distinct frames at midday and midnight, tested pinhole, normal, fisheye and spherical cameras, and stopped a render in progress.
* The video test decoded each of the 250 rendered samples. A separate encoder test wrote and decoded a synthetic image at every available resolution including 7680 by 4320. A sparse MOV exercised offsets around 2 and 4 GiB. A full-length 8K export was outside this test.
* The Windows installer is unsigned. Size is 639,069,696 bytes and the staged application is approximately 1.28 GB. SHA-256 of the installer is 5D842C464315EF91F28DA898AD55FAA206460EE33DADC96790D6037A368A84CB. The MSI passed inspection of the renderer, runtime, version, files, upgrade code and six file associations. The staged EXE and JAR both opened and closed with disposable profiles. Project forwarding to an already running EXE passed. On the test PC under load, the EXE took 20 to 23 seconds to reach a window, with working set between 212 and 574 MiB at that point. These figures exclude active Cycles rendering.
* PhotoCreationTest, HomeFileRecorderTest and UserPreferencesPanelTest passed. New rendering controls have English and Russian strings. Other languages use the English fallback for new strings.

## Remaining qualification

Before a public release, run the same installer in offline Windows 10 and 11 virtual machines with no installed Blender. Exercise fresh install, upgrade and uninstall. Check the matching source and notices for all redistributed components. Measure memory and paging on a physical 8 GB integrated-graphics PC and test supported GPU backends with real device failures. Test long, fully populated files exceeding 4 GiB and an 8K scene on suitable hardware. Compare full-size day and night photos and decoded walkthroughs with high-sample reference renders. Inspect shadow shimmer, glass, mirrors, reflections, texture scale, custom lights, moving selections and display scaling across multiple monitors. Use the commands in [DEVELOPMENT.md](../../DEVELOPMENT.md).
