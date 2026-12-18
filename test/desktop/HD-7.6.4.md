# Arwana 3D Home Design 7.6.4

Windows desktop interface and compatibility review · 18 December 2026

[Open the offline comparison gallery](screens/HD/index.html) · [Build and test instructions](../../DEVELOPMENT.md) · [Artwork sources](../../branding/README.md)

## What changed

The release keeps Java 25, Swing, FlatLaf 3.8 and Java 3D / JOGL. The editor, print system and plugins share Swing components. Keeping them together allowed the rendering and layout changes to reach the existing workflows without a second UI framework.

- [StudioTheme](../../src/com/eteks/sweethome3d/swing/StudioTheme.java) and the [FlatLaf defaults](../../src/com/eteks/sweethome3d/swing/studio/FlatLightLaf.properties) define the light background, navy headings, teal actions, hover and focus states, type sizes, form spacing and scrolling. Windows uses Segoe UI at 14 for body text and 13 for secondary text. The splash, Welcome, tutorial and section titles use 42, 36, 24 and 16 respectively. Swing supplies fallback glyphs. The document font is separate.
- [StudioImages](../../src/com/eteks/sweethome3d/swing/StudioImages.java) supplies the live logo and eleven application icon sizes from 16 through 256 pixels. The seven sheets contain all 125 SVG actions and nine additional symbols. A 20-unit action has 20, 25, 30, 35, 40, 50 and 60 pixel variants. The original URLs and small PNGs remain available to existing callers. Custom plugin resources retain their own artwork.
- The splash uses the 1774 × 887 interior illustration and draws the logo, text, version and animated progress strip at runtime. Welcome uses the same unlettered original. The recent-project list shortens long paths from the left, keeping the containing folder visible and the full path available through the tooltip. The legacy splash JPEGs remain in the archive for compatibility.
- Catalog thumbnails load asynchronously when a waiting component is provided. They retain source detail up to three times the requested height, with a bounded cache of 2,304 content entries and up to eight sizes per entry. The catalog avoids decoding every thumbnail to measure its grid. The ten catalog archives were left intact. Individual small source images can still look soft when enlarged.
- The grid uses its own drawing context so stroke alignment does not round document coordinates. The 3D navigation overlay uses the canvas scale and refreshes on graphics configuration changes. The underlying renderer, camera math and project format remain in place. Live 3D edge quality still depends on the driver and graphics hardware.
- Form fields scroll independently of the confirmation buttons. The scroll pane follows keyboard focus. Wizard sizing accounts for the progress row and dialog placement uses the monitor work area. Photo, video and batch dialogs restore saved positions when they still fit.

## Launch and display baseline

The Windows 11 x64 desktop reported 1920 × 1080 physical pixels, including a 1920 × 1020 usable area. Both launch routes reported a 1.25 × 1.25 graphics transform and Windows LCD HRGB antialiasing with contrast 120. Neither per-user nor machine-wide compatibility layers listed a scaling override for Arwana or Java. The existing launcher DPI declarations are unchanged. Java handles monitor scaling separately from the optional com.eteks.sweethome3d.resolutionScale setting.

The 7.6.3 JAR and previous staged Windows application were launched separately. The two old JAR hashes differed. The comparison screenshots use the standalone 7.6.3 JAR as the visual baseline. It reported Inter at size 13. The 7.6.4 JAR in the Windows application matches the standalone release byte for byte. Both launchers reported Segoe UI at 14.

The gallery contains **48 before-and-after pairs and two JAR / Windows comparisons**. Select a window, then open either image to inspect the original pixels. The transient splash was painted directly from the live window on the Swing event thread at its device transform. The other images use the highest-resolution variant returned by Robot.createMultiResolutionScreenCapture. Window shadows can include a thin strip of the desktop. The Studio editor fixture has an isolated controller, so some document commands are disabled. The two French launcher comparisons show the real application with separate test data.

The final French Welcome captures match pixel for pixel at 1300 × 975. Both blank editors measured 1401 × 815. Six pixels differed inside the editor after excluding the title bar and outer 11 pixels of the window frame. No visible scaling mismatch was found. The release comparisons are [JAR Welcome](screens/HD/launch/jar-welcome.png), [Windows Welcome](screens/HD/launch/package-welcome.png), [JAR editor](screens/HD/launch/jar-editor.png) and [Windows editor](screens/HD/launch/package-editor.png).

## Window inventory

The gallery covers the following application windows and states. Shared styling also applies to embedded subpanels and standard Swing prompts.

| Area | Windows and states | Evidence |
| --- | --- | --- |
| Startup | Splash, walls, furniture, 3D and rendering tutorial steps, Welcome, empty recent list, New and Open, examples | [Splash](screens/HD/after/splash.png) · [Welcome](screens/HD/after/welcome.png) · [Tour](screens/HD/after/tour2.png) |
| Workspace | Blank project, four-pane Studio editor, catalog grid and tree, search, table, menus and toolbar, overflow, plan, rulers, 3D controls, detached view | [Studio](screens/HD/after/studio.png) · [Compact](screens/HD/after/compact.png) · [Detached](screens/HD/after/detached.png) |
| Preferences | General, drawing and 3D tabs, unit and language controls | [Preferences](screens/HD/after/editingPreferences.png) |
| Properties | Furniture, rooms, walls, levels, compass, labels, polylines and dimensions | [Furniture](screens/HD/after/editingFurniture.png) · [Walls](screens/HD/after/editingWalls.png) · [Dimensions](screens/HD/after/editingDimensions.png) |
| Finishes | Color chooser, textures, model materials and preview | [Color](screens/HD/after/ColorButton.png) · [Textures](screens/HD/after/TextureChoiceComponent.png) · [Materials](screens/HD/after/ModelMaterialsComponent.png) |
| Imports | All four furniture steps, both texture steps and all three background image steps | [Orientation](screens/HD/after/furniture2.png) · [Texture](screens/HD/after/texture2.png) · [Scale](screens/HD/after/background2.png) |
| Cameras | Virtual visitor, 3D attributes, store and delete viewpoints | [Visitor](screens/HD/after/editingVirtualVisitor.png) · [Viewpoints](screens/HD/after/cameras.png) |
| Rendering | Single photo, photos at saved viewpoints, video creation, resolution and quality controls | [Photo](screens/HD/after/creatingPhotos.png) · [Batch](screens/HD/after/creatingPhotosAtPointsOfView.png) · [Video](screens/HD/after/creatingVideos.png) |
| Files and printing | Example selection, Open, Save / Save As chooser, save confirmation, page setup and print preview | [Examples](screens/HD/after/examples.png) · [Save](screens/HD/after/save.png) · [Preview](screens/HD/after/printPreview.png) |
| Assistance and feedback | Help, About, progress, errors and confirmation prompts | [Help](screens/HD/after/help.png) · [About](screens/HD/after/about.png) · [Progress](screens/HD/after/progress.png) |

Nested controls such as baseboards, furniture transformations and additional properties, libraries, recovery prompts and exceptional warnings use the common theme or dialog helpers. Their individual variations were not all opened or photographed. Native system dialogs retain Windows styling. Third-party plugins using custom painting may supply their own colors, fonts or icons.

## Display checks

The physical screen was tested at its normal 125% setting. All other scales used a separate Java process with a scale override. The size tests used hidden, realized editor frames with a 48-unit taskbar allowance. They check that each pane has a visible area and that toolbar controls remain in bounds. They do not emulate a physical GPU or prove monitor switching.

| Display | Layouts that passed |
| --- | --- |
| 1366 × 768 | 100% |
| 1920 × 1080 | 100%, 125%, 150% |
| 2560 × 1440 | 100%, 125%, 150%, 175%, 200% |
| 3840 × 2160 | 100%, 125%, 150%, 175%, 200%, 250%, 300% |

Welcome passed label, button and first-card visibility checks at normal and minimum sizes for 19 languages and all seven scales, covering 266 combinations. Preferences opened in all 19 languages at 125% and 200%. These checks do not assess translation quality. The checks covered Bulgarian, Czech, German, Greek, English, Spanish, French, Hungarian, Italian, Japanese, Dutch, Polish, Portuguese, Brazilian Portuguese, Russian, Swedish, Vietnamese, Simplified Chinese and Traditional Chinese.

The 1920 × 1080 screen at simulated 300% leaves a 640 × 340 logical work area. That stress test exposed a missing allowance for wizard progress and a separate placement problem in the example picker. The dialogs now reserve the progress row and constrain the final window bounds to the work area. The editor, 23 secondary windows and all three materials selectors opened within bounds in that stress test. Scrollbars provide access to the remainder of large forms. The example picker, About and the three wizard entry screens passed a follow-up bounds check at every scale. The color, texture and material dialogs were also tested at 125% and 200%.

## Functional results

- The desktop Ant suite verified 516 Help pages, 19 locales, 875 action icon variants, 1,688 furniture pieces and 423 textures. It checked library and plugin installation, release and removal, archive paths and import priority. It opened, edited, saved and reopened two older projects. Sunflow and YafaRay each passed two render cycles.
- The interactive checks exercised the tutorial, Skip, replay, the Welcome preference, New, cancelled Open, recent projects, damaged project handling, startup recovery and direct opening. Menu and toolbar actions, drawing, furniture drop and movement, undo, redo, maximize, restore, 100 repeated furniture editing cycles, camera switching, 3D detachment and reattachment passed.
- Furniture, texture and background imports completed. Batch photography stopped and restarted with distinct outputs. All 15 video presets and the final camera position were checked. A short camera move produced a MOV with three decodable JPEG frames at 176 × 132. The encoder check used the smallest preset to limit the render time.
- For the Studio example, a line-by-line comparison against 7.6.3 found only generation metadata differences in the SVG, OBJ and MTL files. The PDF retained all five pages, page sizes, table column geometry and the 48 thumbnail placements. The plan and 3D page drawing streams matched. The first three pages still differ in some drawing commands, including the shape of the table checkboxes. Physical printing and exact visual equivalence for arbitrary documents remain unverified.
- The full JUnit run passed 51 tests in 27 classes. Three older tests assumed a particular catalog sort order or a unique display name. Their fixtures now select the original wardrobe, bath and box by catalog ID. Geometry assertions remain unchanged. A two-pixel observer-camera drag failed in an early run and passed unchanged on rerun and in the full suite. After layout and export corrections, the seven affected classes passed again. The final JAR passed another run of FurnitureTableTest and PrintTest, the recent-project scenario, the file and import checks, the desktop Ant suite and both launch checks. The JDK Java 2D disposer logged “Exception while removing reference.” after PrintTest reported success. The message was intermittent across runs. No assertion failed or stack trace accompanied it, and the cause is unresolved.

## Release files and limitations

| File | Bytes | SHA-256 |
| --- | ---: | --- |
| [Standalone JAR](../../install/Arwana3DHomeDesign-7.6.4.jar) | 279,300,165 | `EB293F94FE8C8EB66E5659ADE775ABA4033D2873AC217967B570B8EDA4FA9489` |
| [Windows installer](../../install/Arwana3DHomeDesign-7.6.4-windows.exe) | 290,993,152 | `AA930D0896BEBBBD1A3E1740BE73D29E2D3C73AE7AFCAA05AA3EE740EA4AF2D3` |

The [self-contained Windows launcher](../../install/windows/build/Arwana%203D%20Home%20Design/Arwana%203D%20Home%20Design.exe) runs without installation. Keep its entire directory together. The standalone JAR requires a Windows x64 Java 25 runtime. Build products are local and ignored by Git. The source, gallery and report are in the project tree.

The unsigned x64 installer was built with jpackage and WiX. Inspection of the staged MSI verified the version, installation scope, upgrade identity, installation folder, Start menu shortcut and six Open with registrations. The Windows app image used its private Java 25 runtime. The launcher opened a project copy in an existing process. All launcher tests used disposable profiles.

No separate machine installation was found in the standard installation locations and registry checks. No installation, upgrade or removal was performed on this PC. A clean installation and an in-place upgrade remain to be tested in a disposable Windows environment. Windows 10, physical 4K and mixed-DPI monitor transitions, separate Windows accessibility text sizes, third-party custom plugin windows and physical printer output remain unverified.

## Startup and memory samples

The times below cover process start through detection of the expected main-window title. They include the test harness, profile loading and Windows process polling. Each cell is one observation from this machine. These are approximate readiness measurements.

| Startup route | 7.6.3 time | 7.6.4 time | 7.6.3 working set | 7.6.4 working set |
| --- | ---: | ---: | ---: | ---: |
| JAR to Welcome | 9.45 s | 9.12 s | 264 MiB | 276 MiB |
| EXE to Welcome | 9.96 s | 9.27 s | 304 MiB | 324 MiB |
| JAR to editor | 12.00 s | 11.97 s | 407 MiB | 481 MiB |
| EXE to editor | 14.94 s | 13.26 s | 356 MiB | 380 MiB |

The tested launches completed in similar or shorter times, with higher sampled memory usage. The largest change was 74 MiB for the JAR opening the editor. Garbage collection, pending thumbnails and concurrent activity affect the working set. These samples cannot establish long-term memory use or rule out a performance regression. The repeated editing scenario completed. GPU frame rates and prolonged large-project sessions were not benchmarked.

For repeatable commands and the installer lifecycle checklist, see [DEVELOPMENT.md](../../DEVELOPMENT.md).
