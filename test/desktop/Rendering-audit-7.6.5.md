# Arwana 7.6.5 rendering audit

## Release decision

The original implementation was incomplete. The original build and desktop suite passed, but a real viewport capture exposed lost resolution. All export jobs forced one quality profile. A size shortcut occupied the Quality field. Several example viewpoints rendered walls, empty floors or a roof. Windows upgrade testing and minimum-hardware performance remain open.

This development build follows the approved revision. Live – Maximum detail uses the pane's full device resolution and progressive Cycles sampling. The Quality dropdown controls the selected engine independently of output size. Photo and batch share one saved preference, and video has another. Both start at Photorealistic. The older requirement to force maximum quality for every export has been superseded.

## Comparison with the supplied plans

The first document describes the intended user experience. The second records a review of an older source tree. The third proposes an implementation and acceptance tests. The assessment below distinguishes behavior already present in the checkout from changes made in this review.

| Requirement | Evidence from the earlier checkout | Result of this review |
| --- | --- | --- |
| Editor controls and default | The five choices and Adaptive HD default already existed. The two Live options shared the same draft after motion. | Maximum detail now uses 2, 16 and up to 128 samples on the physical pixel grid. Smooth movement retains its smaller moving budget. Adaptive and Enhanced remain Java 3D modes. |
| Sharp motion and refinement | The first stationary pass was limited to a 640 × 360 pixel budget. Java 3D compositing introduced another reduction at fractional display scaling. | Native Swing compositing preserves device pixels. A change to the camera clears its old image. Selection of the virtual visitor allows refinement. Furniture selection returns to the interactive scene for editing. Sustained real-time path tracing on this CPU remains impractical. |
| Engine integration | A private Blender 5.3 worker, CPU path, fixed seed, AgX and on-demand startup were already present. | Retained the installed local process and its version check. The earlier standalone C++ proposal was not implemented. The worker reuses compatible scenes and returns a complete frame per pass. |
| Materials, lighting and views | Basic glass, texture, reflection and lamp support already existed. Sunflow and YafaRay clipped bright values. Automatic room lights could fall outside concave rooms. | Fixed per-frame exposure mapping preserves highlight variation. All engines use an interior point when the room's bounding-box center falls outside. The mirror comparison uses a real mirror surface on a copy of the Studio model. Imported materials still depend on the source meshes and textures. |
| Saved cameras and floors | Some example cameras were behind walls or above the active floor range. A mixed batch could retain the prior view's ceiling treatment. | Corrected the affected sample poses and recorded the floor range for upper and exterior views. Newly stored multilevel viewpoints retain the range. Other legacy views keep the current range. Batch rendering rebuilds the scene when the range or camera type changes. Hidden levels marked non-viewable stay excluded. |
| Quality and size controls | The text on the former button described a size recommendation. The UI called a job fixed to High. Older claims that Low bypassed the renderer described an earlier code version. | Low, Medium, High and Photorealistic use the chosen engine in all three dialogs. Auto is by the dimensions or movie preset. Timing history is separated by engine and quality. Three bundled examples with stale 400-pixel defaults now start at the recommended size. |
| Profile persistence | Home files contained numeric quality settings. Jobs ignored individual preference changes. | Named user-profile settings survive restarts. Opening an older home leaves the numeric values intact. Changing quality leaves dimensions, frame rate and home modification state unchanged. Jobs capture the profile at creation. |
| Rendering and recovery | Shared export serialization, pause during export, an explicit engine prompt and CPU retry were already in place. | All candidates use the captured profile. An engine change retries the current batch photo or restarts the movie. A worker storage failure bypasses device retry. Windows cleanup tolerates temporary directory locks. |
| Video settings and completion | The existing writer uses explicit 95% JPEG quality, 64-bit offsets, synchronous single-frame encoding and a required frame count. | Checked presets, short moves, finalization, incomplete movies, replacement safety and HD playback data. No unbounded frame queue is used. A permanently blocked filesystem write has no independent timeout. |
| Packaging and offline operation | The private engine, Java runtime, notices, upgrade identity and installer recipe were already present. | Rebuilt the JAR and Windows image using the existing 7.6.5 version. Staged-file verification and launch checks are separate from installation on a clean offline system. |

## Engine profiles

| Engine | Low | Medium | High | Photorealistic |
| --- | --- | --- | --- | --- |
| Cycles | 4 samples, 3 bounces | 16 samples, 5 bounces | 48 samples, 7 bounces | 128 samples, 8 bounces |
| YafaRay | Direct, 1 sample | Direct, 4 samples | Path tracing, 8 samples, 2 diffuse bounces | Path tracing, 16 samples, 3 diffuse bounces |
| Sunflow | Box filter, AA 0/0 | Filtered adaptive AA 0/1 | AA 1/2, 6 indirect samples, 2 diffuse bounces | AA 1/2, 16 indirect samples, 3 diffuse bounces |

Cycles denoises all four export profiles and uses adaptive sampling above Low. The YafaRay numbers are minimum camera samples for a pinhole. Its depth-of-field lens uses 2, 6, 16 and 24. Sunflow AA entries describe the minimum and maximum levels. YafaRay and Sunflow reduce direct light sampling at the two faster settings. Fixed highlight compression preserves detail without recalculating exposure for each video frame. These engines have different material and lighting models. Identical appearance and a fixed order of elapsed times on tiny scenes are not expected.

## Verification and measured limits

The test system ran Windows 11 Education, Java 25 and Blender 5.3.0 on an i7-12700H with 16 GB of RAM and Intel UHD graphics. Cycles used the CPU. Some runs shared the machine with other tests and packaging. Treat times as observations for this workload.

* The unchanged build and desktop tests passed. The baseline JUnit run passed 26 of 27 classes. The dependency test rejected the existing free-memory queries in the renderer and view controller. Its permitted dependencies now include the shipped management module in those two packages.
* The rebuilt JAR passed 25 of 27 classes on its first full run. A keyboard test expected three walls and found none. The language test stalled. An earlier sample showed time spent querying the Windows printer. A subsequent thread dump showed a lock cycle between off-thread wizard layout and an event-thread text update. The deadlocked test process was stopped. The language test now constructs Swing panels on the event thread, keeping its assertions. Both affected classes passed on the isolated rerun with the same release JAR. All 27 classes passed across the two runs. The keyboard test remains timing-sensitive.
* The desktop checks cover 516 Help pages, 19 locales, 1,688 furniture items, 423 textures, archive paths, plugins, all nine sample homes, editing, lock behavior, undo, redo, saving, reopening, repeated renders, cancellation and preservation of existing files.
* The bow-window apartment at 125% scaling originally stretched 608 × 379 over 995 × 620. The three replacement passes produced 995 × 620 each. The packaged build reached those passes after 8.08, 16.38 and 51.61 seconds. An earlier stress run with concurrent workloads took 16.32, 31.65 and 153.96 seconds. The mean absolute channel difference between the final capture and source was 0.56 out of 255 outside the controls. The independent matching Cycles photo had zero difference on the compared pixels. A dispatched orbit gesture moved the camera and removed the stale frame. The larger and portrait viewport checks exercise size calculations.
* The Studio matrix rendered one PNG, two JPEG viewpoints and two indexed movie frames per engine and profile at 32 × 18. All 36 paths passed decoding, dimensions and image-content checks. These exercise shared rendering and file writers. Swing workflows were checked separately. Small frames cannot establish large-format visual quality.
* The Studio test replaces only the material tag on a disposable copy of the plain box called Mirror. At 320 × 200, 25,099 pixels changed by more than 20 blue-channel values and the reflected door and lamp appeared. Day and night Hall and Living room renders were inspected. The near-wall and hall-door checks also ran in the desktop suite.
* A four-bedroom house camera pan produced 250 distinct frames at 1280 × 720, 25 fps, in 3,002.3 seconds using Cycles Low on the CPU. This is 10 seconds of playback and about 12 seconds of rendering per frame. The run used the new profile during development, before the later example and room-light fixes. A separate verification read all 250 indexed JPEGs. Source-to-decoded peak signal-to-noise ratios at frames 0, 124 and 249 were 46.45, 46.77 and 47.36 dB. The largest adjacent change in whole-frame mean luma was 0.250 out of 255. This measure cannot rule out local flicker. An earlier HD YafaRay run was stopped for time and excluded from completed movies.
* All 15 MOV presets passed a synthetic image round trip through 7680 × 4320. Separate sparse-file checks crossed 2 GiB and 4 GiB. These tests do not establish scene rendering performance or playback compatibility for a real 8K movie.

## Matched kitchen images

The packaged-worker comparison used the same Studio kitchen camera and a fixed 96 × 54 output. Each profile started a new job. Times include scene setup. The first Cycles job included cold startup, and other checks ran concurrently. These figures justify no fixed speed or hardware claims.

| Time in seconds | Low | Medium | High | Photorealistic |
| --- | ---: | ---: | ---: | ---: |
| Cycles | 13.95 | 3.79 | 5.00 | 5.75 |
| YafaRay | 0.63 | 0.73 | 5.30 | 11.76 |
| Sunflow | 0.79 | 1.28 | 24.17 | 93.02 |

Cycles gave the smoothest result in this scene. The legacy engines produced brighter lighting and retained some visible noise even with higher sampling. Sunflow's top setting is particularly slow on this processor. A smaller output or a lower profile is available without switching engines. The release matrix separately passed all 36 combinations at 32 × 18.

## Rebuilt Windows package

The desktop suite passed in 6 minutes 20 seconds. The release JAR rendered 51 stored views from nine examples at 96 × 60 using Cycles Low and one Photorealistic frame per example at 160 × 90. These are screening tests for missing content. The attic bookmark displays the attic floor with the separate roof layer hidden. The exterior shows the roof. The corrected corridor shows the doors and wall lighting.

The three Swing quality controls passed at 100%, 125%, 150% and 200% scaling on a single screen. At 125%, the five preview modes, all 15 movie preset selections, a short saved three-frame movie, batch cancellation and restart, and the missing-engine prompt with Cancel and explicit Sunflow recovery also passed.

The staged worker passed a simulated GPU initialization failure followed by a real CPU render, four lenses, a day/night change and active cancellation. Injected GPU and CPU failure together stopped after one retry. Cancellation during CPU retry returned an interruption. A simulated storage error generated zero CPU retries.

The Windows build took 7 minutes 53 seconds. The installer weighs 639,077,888 bytes, an increase of 8,192 bytes over the previous installer in this workspace. The application image contains 1,265,763,175 bytes. Installer inspection verified the Java 25 x64 image, Blender assets, scope, version, upgrade identity, folder, shortcut and six Open with registrations. Standalone and staged application JARs had the same SHA-256 digest.

Both the JAR and staged Windows launcher opened the editor and Welcome screen with disposable profiles. Forwarding a copied document to the running EXE passed. The staged EXE editor window appeared after 19.3 seconds with a working set of 390 MiB at that instant. Welcome appeared after 16.9 seconds at 310 MiB. These readings under concurrent load are neither idle nor peak measurements.

## Video progress and recovery follow-up

The old worker wait failed after 30 minutes without a protocol reply. The old dialog displayed an indeterminate bar through the first frame and rounded 16 frames at 25 fps to one second. That path actually lasts 0.64 seconds. A screenshot cannot establish whether the stopped job had reached the old timeout.

* On this Windows CPU, a live 720 × 405 photorealistic Studio frame paused at sample 1 of 128 and resumed to completion. A synthetic clock covered active, idle, paused and unknown-device cases beyond 30 minutes. A separate silent Blender process triggered an idle warning after 153 seconds from startup under load. Retrying started a fresh worker and completed the same frame.
* The staged Cycles runtime started a real 7680 × 4320 Photorealistic Studio render on CPU, reported 12 tiles and 128 maximum samples, paused at the first sample and stopped cleanly while paused. CPU usage was 82% at that sample. The worker initially estimated 4,057 seconds remaining for the frame. This is an early, scene-specific estimate. The test deliberately stopped before the first complete 8K frame.
* The 125% display test paused, resumed, stopped and recovered a four-frame Cycles movie. The test saved and decoded all four 320 × 240 frames. Separate JVMs wrote and reopened a partial movie with a deliberately corrupted second frame and torn journal tail. Recovery retained the first frame and produced identical bytes to a clean export. The test also checked exclusive access, saved settings and camera coordinates, recovery after finalization and resetting the movie after an engine change.
* All 36 small export combinations passed with video telemetry enabled. The writer tests decoded all 15 predefined sizes through 7680 × 4320 at 25 fps, checked 250 samples and exercised 64-bit offsets across 2 and 4 GiB. The format checks use generated test frames. They do not measure the time required for a full 8K photorealistic walkthrough.

## Outstanding acceptance tests

* Clean offline Windows 10 22H2 and Windows 11 installation, upgrade, first render and uninstall in disposable environments. The development machine already has Blender. The installed application and user documents were left alone.
* Real dedicated GPU execution and failure, a physical 8 GB integrated PC, 4 GB where practical, peak paging, multi-monitor DPI transitions and sustained input latency. Device errors can be simulated without validating a real GPU driver.
* Longer full-size Photorealistic movies for each engine, per-pixel temporal comparisons, sudden power loss, a physical disk-full event and an indefinitely blocked encoder or filesystem. Keep these distinct from tests using fault injection, sample offsets or small frames.

The test commands are in [DEVELOPMENT.md](../../DEVELOPMENT.md). Local screenshots, measurements and runs are under `out/render-review` and `out/cycles-test`. Generated captures and movies are outside the source archive.
