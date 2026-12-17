# Arwana 3D Home Design 7.6.2 Windows audit

15–17 December 2026. See the [build and test instructions](../../README.md) and the [screen inventory](Studio.md). Results apply to the tested Windows configuration. They do not establish the absence of undiscovered bugs.

## Compatibility

| Windows x64 environment | Scope | Result |
| --- | --- | --- |
| Windows 11, local build 26300 | Primary | Desktop build, rendering, automated editing, launcher and packaging checks on the development machine |
| Windows 10 22H2, build 19045 | Primary target | No test image available |
| Windows 10 21H2 / LTSC 2021, build 19044 | Enterprise investigation | No test image available |
| Windows 10 1809 / LTSC 2019, build 17763 | Earlier runtime | No test image available |
| Windows 10 1607, build 14393 | Earlier runtime | No test image available |
| Windows 10 1507, build 10240 | Original release | No test image available |

[Microsoft Windows 10 release information](https://learn.microsoft.com/en-us/windows/release-health/release-information) identifies builds and servicing channels. Servicing status and [Temurin platform support](https://adoptium.net/supported-platforms/) are separate from whether this package works on a particular build. The highest observed subsystem version in the runtime and extracted desktop DLLs was 10.0. Those headers do not establish a minimum working Windows 10 build. Driver support, imported Windows APIs, installation, file activation and native rendering still need execution on each build.

Use the [disposable VM procedure](../../README.md#installer-lifecycle-test) first on Windows 11 and 10 22H2. Repeat on older builds with recorded GPU driver, display scale, OS revision and package hash. Verify the editor and both renderers with 3D acceleration. If adjacent rows differ, test intervening Windows releases between the last failure and first success. No VM was available for installation, upgrade, Explorer shell integration or removal. The host installation was left in place.

## Repository and distribution

- Removed 292 tracked files across deployment (13), installers (33), runtime libraries (206), development libraries (5) and application sources and resources (35). Removed applet and viewer code, deployment scripts, Web Start and Apple dependencies, Launch4j, Inno Setup, signing and portable targets, old Java 3D and non-x64 or non-Windows binaries. Kept notices, source patches, offline HTML help, shared Java code, public plugin interfaces and project formats.
- The source archive contains 2,567 files. Both the source and API documentation archives passed ZIP integrity checks. The Windows build retains Java 25, Ant, MSVC, FlatLaf 3.8, Java 3D 1.6, JOGL, Sunflow, YafaRay, jpackage and WiX. Browser links use Java Desktop. The launcher uses Windows x64 resources and stages native files before moving them into its cache. File forwarding uses UTF-8 loopback activation and the existing desktop25 profile.
- Filtered six unused native assets out of FlatLaf. Compared all retained entries byte for byte, including classes and license. The original archive SHA-256 was `8d8489dee6b9512a669be7670fd2d010f6a7dcfb23b622329ce3c61f8529e76b`. The desktop tests inspect nested libraries as well as the outer JAR.
- Built 243 application sources on Temurin 25.0.5.1 x64 with Ant 1.10.18. Desktop compilation passed with the configured warnings treated as errors. The upstream JUnit sources use legacy APIs and emit a separate deprecation note. Javadoc passed with missing-comment checks excluded. The old JDepend analyzer failed on modern class files. The dependencies target now builds its package graph with the JDK's jdeps.
- The application image contains a private Java 25.0.5.1 runtime. The installer EXE, desktop launcher, all 77 runtime EXEs and DLLs, and 51 application DLLs passed x64 checks. Static inspection of 6,392 Java class files, including those in 12 nested JARs, found no Java Web Start or Apple Java API dependencies. The unsigned MSI payload specifies machine-wide scope, Arwana as manufacturer, version 7.6.2, upgrade ID `159afc0e-b980-4e0c-9a78-b6af218917b4`, the Arwana 3D Home Design folder and shortcut, and six Open with entries. It leaves existing defaults intact in the MSI tables.

| Build artifact | SHA-256 |
| --- | --- |
| Standalone and application-image JAR | `3F56B70D7AA8DCAA86D6867776545185D6F4E594B538BD17B7B659300C7DAD2D` |
| Unsigned Windows installer | `E9C02F07B0E4930C85E0069D10ED3926C90062DD54EA54A4CC9E15C680F67A0B` |

## Diagnoses and repairs

| Problem | Change and regression check |
| --- | --- |
| Configuring extra columns erased built-in sorting | Retain built-in sorts and clear only a removed custom sort. Test both paths. |
| Property constructor discarded its Boolean arguments | Pass all three arguments through. Test all eight combinations. |
| Explicit Boolean values parsed incorrectly | Parse each named attribute independently, handle whitespace and reject empty property names. Exercise the constructor and parser together. |
| More tools stayed in the previous language | Refresh the tooltip and accessible name on a language change. Switch English to French on the running toolbar. |
| First example clipped in compact Welcome | Reclaim vertical space on short screens with no recent projects. Check the example row at 200%. |
| Broken accents and truncated startup labels in Preferences | Convert 121 unsupported escape sequences in ten translations into Java Unicode escapes. Give the startup checkbox the full row width and check the Czech and Vietnamese labels at 200%. Validate all 19 Welcome resource keys in each language. |
| Catalog lights ignored editing restrictions | Preserve the deformable and texturable flags. Check both disabled. |
| Transform and frame rate changes notified the wrong listeners | Send MODEL_TRANSFORMATIONS and FRAME_RATE. Check exact events and suppress redundant normalized quality changes. |
| Video format selection changed during dependent updates | Guard preset synchronization, preserve exact cinema heights, and retain the final camera for very short movements. Check all 15 presets and a sub-frame move. |
| Video output could be empty in a folder with spaces | The media sink used URL escapes as literal filename characters. Supply a filesystem path. Check decoded photos and QuickTime media and metadata in saved files. |
| Invalid video timing metadata could cause excessive frame allocation | Normalize nonpositive frame rates and invalid speeds to application defaults and clamp rendering quality to the supported range. |
| Failed exports could damage an existing photo or movie | Encode or copy to a sibling file, reject empty or incomplete output and check for cancellation before replacement. Dispose the image writer even on failure. Test failed and cancelled saves and successful replacement. |
| Batch cameras could produce duplicate or unusable Windows filenames | Sanitize camera names and suffix collisions. Stop the batch, check for no output, restart it and decode both photos for names A/B and A:B. |
| Reimporting a library from its installed path deleted it, and an unsuccessful update could lose the previous file | Check whether the source and destination identify the same file. Stage and verify a nonempty copy before replacing the old one. Exercise self-import and missing input with a disposable language library. Furniture and texture imports share the copy method. |
| A plugin could overwrite itself or stay locked after being loaded on Windows | Preserve the installed file on self-import. Load plugin classes and language bundles from temporary copies. Restore the original list of languages after removing the last language library. Compile a sample plugin using the packaged API and verify installation, initialization, update, release and removal. |
| Closing immediately after forwarding a project could race Java 3D cleanup | Stop pending model loads, release the shared furniture icon renderer after queued work, and check for an open window again before exiting. Repeat the EXE forwarding and immediate close test. |
| Rendering cleanup and cancellation | Serialize use of the shared offscreen scene, detach models on failures and fall back to the catalog image. Drop the Java 3D error listener when its observer is cleared. Clean up each canvas listener. Avoid interrupting Java 3D during offscreen capture and wait for worker cleanup before enabling restart. |

### Visual evidence

| Reproduction | Before | After |
| --- | --- | --- |
| Change the language to French while the editor stays open | [Stale tooltip](screens/ToolbarBefore.png) | [French tooltip](screens/ToolbarAfter.png) |
| Czech Preferences at 200% | [Incorrect accents](screens/CzechBefore.png) | [Corrected labels](screens/CzechAfter.png) |
| Vietnamese Preferences at 200% | [Damaged startup label](screens/VietnameseBefore.png) | [Corrected label](screens/VietnameseAfter.png) |
| Welcome on a short display at 200% | [Clipped example](screens/CompactWelcomeBefore.png) | [Full first row](screens/CompactWelcomeAfter.png) |

## Test results for the packaged JAR

- All **51 tests in 27 JUnit classes** passed in a single run. The SHA-256 of the test snapshot matched the standalone and packaged JARs above. All 62 embedded library files extracted for the tests matched the corresponding packaged entries byte for byte. The desktop checks also passed, including compilation of a sample plugin against the packaged API.
- The standalone and packaged launchers passed the French Welcome and direct startup checks. A second EXE forwarded a copied project with spaces and a # character to the first process, which displayed its filename. This checks the application side of Explorer activation.
- Installed plugin locations remain available through the library metadata. Plugins that infer their installation directory from the class loader itself will see a temporary copy.
### Test reliability

- Running screenshot capture alongside Abbot interfered with mouse input in an earlier camera test. The build instructions recommend running the UI suites separately. A separate camera test failure occurred while Swing painted a text selection. The test changed spinner values from its worker thread during repaint. The fixture now requests focus and changes camera coordinates, sliders, colors, textures and spinners on the Swing event thread. The coordinate and dialog assertions are unchanged.
- An earlier PhotoCreationTest run printed a Java 2D cleanup message on JVM exit. A diagnostic trace showed Windows shell folder disposal still running when the JDK shut down its shell executor. The test now disposes the windows and allows the Java 2D reference queue to drain before shutdown. It activates Save on the Swing event thread, verifies the button is visible and enabled, opens the real chooser, decodes the images and checks QuickTime metadata. Both repeated export runs passed with clean test output. The runner flags extra output and keeps each log.

### Upstream JUnit coverage

| Area | Classes | Tests |
| --- | ---: | ---: |
| Projects, file handling, controller and preferences | 4 | 15 |
| Plans, levels, rooms, walls and cameras | 7 | 13 |
| Catalog, furniture table, editing and transfers | 4 | 6 |
| Background image, furniture, texture and wizard navigation | 4 | 4 |
| Icons, models, OBJ export, photo, movie and printing | 5 | 10 |
| Operating system, dependencies and background tasks | 3 | 3 |
| **Total** | **27** | **51** |

The above totals exclude the separate desktop, UI, launcher and MSI checks. Run each suite on its own as described in the [verification instructions](../../README.md#verification-and-troubleshooting). Each upstream class runs in its own JVM with a three-minute limit. The runner stores its test JAR and logs in a unique folder under `out`.

## Verification scope

The audit combined source searches across 243 Java files in nine packages, targeted code review, compilation, archive inspection and execution. It did not manually trace every path in the 156,175 lines of application source.

- The development builds captured 26 common views at each of 100%, 125%, 150% and 200% Java UI scale. Each scale also covered Preferences in all 19 languages and Welcome in all 19 languages at both default and minimum (660 by 450) sizes. The 152 Welcome captures include automated bounds checks. Preference comparisons at 200% were repeated after fixing the labels. The package check covered 516 Help pages and 19 languages. The samples do not cover every dialog in every language at every scale.
- Across the Windows development builds, verified maximize and restore and 100 cycles of inserting, grouping, moving, undoing, redoing, ungrouping and removing furniture on a disposable example. Checked compact toolbar overflow, all 15 video presets, a short camera movement, 3D detachment and reattachment, and cancelling and restarting a batch photo export. The last packaging run repeated direct startup, camera switching, the tutorial, Welcome in all 19 languages at 200%, the desktop suite, and both launchers.
- GUI runs exercised tutorial, Welcome, recent, direct, error, example and recovery paths, editor focus, drawing and camera commands, compact toolbar overflow, catalog switching and live 3D detachment and reattachment. Early runs logged rendering errors during teardown. After the observer, icon and window-disposal changes the targeted repeat passed. The invalid project case intentionally produces a read error.
- Exercised furniture and texture imports, background image workflow, editing and undo, sample save and reopen, PDF, SVG and OBJ output, and repeated rendering, cancellation and disposal with both Sunflow and YafaRay. The original damaged project fixtures reference some historical models whose digests differ from the current catalog. Checks assert the exact unresolved entries, restore matching content and test complete repair and resave on separately damaged archives with matching assets. Recovery cannot recreate unavailable model data.
- The upstream runner uses JUnit 4.13.2, Hamcrest and Abbot, with independent working directories, profiles, timeouts and logs. Updated outdated UI fixture assumptions, used the JDK dependency analyzer for Java 25 and invoked the plan's Ctrl+Escape binding directly to avoid the Windows Start menu during duplication. Coordinate checks remain exact.
- Remaining manual work includes physical printing, changing monitors with different DPI, extended real-world use, assistive technology, rare dialogs, hover and keyboard states, real-world third-party plugins and libraries, and broader GPU and project samples. No existing project needs conversion for the tested workflows.
