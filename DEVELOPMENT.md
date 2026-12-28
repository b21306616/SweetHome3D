# Building and testing Arwana 3D Home Design

## Build and run on Windows x64

The desktop targets Windows 11 and Windows 10 22H2 on x64. Local tests covered Windows 11. Windows 10 verification is pending. See the [Windows compatibility and repair report](test/desktop/WindowsAudit.md).

This desktop build targets **Java 25**. It was tested with Eclipse Temurin JDK 25.0.5.1 x64 and Apache Ant 1.10.18. Set `JAVA_HOME` to the full JDK, set `ANT_HOME` to the Ant installation and add both bin directories to PATH. Open a new PowerShell session after changing environment variables.

The JAR build also uses Visual Studio Build Tools with the x64 MSVC compiler and linker. Ant finds the tools through vswhere and builds a small YafaRay cleanup DLL from source. No developer shell is required. Use the original ISO-8859-1 encoding when editing Java sources.

Run these commands in the repository root.

~~~powershell
java -version
javac -version
ant -version
ant -projecthelp
ant build
ant application
ant jarExecutable
java -jar .\install\Arwana3DHomeDesign-7.6.5.jar
~~~

Use `ant` alone for the executable JAR. It packages the Windows x64 Java 3D, JOGL and YafaRay libraries. Launch with `java -jar` so the JVM applies the manifest permissions. New profiles show seven interactive offline lessons. Each uses a temporary home that survives Back and Next until the tutorial closes or the lesson is reset. Photos and videos can be saved explicitly. Automatic and manual update checks are disabled. Close the running development copy before rebuilding to release Windows file locks.

## Windows packaging

### Rendering runtime

The installer includes an offline Blender 5.3 x64 distribution in a private `app/cycles` directory. Use a clean official distribution for packaging. The tested build was 5.3.0 revision 02f0899d78e3. The default build path is `C:\Program Files\Blender Foundation\Blender 5.3`. To use a different location, run `ant "-Dcycles.home=C:\tools\blender-5.3" windowsInstaller`. The two staging targets are for diagnostics. A release should use `windowsInstaller` to rebuild the JAR and image together.

The executable JAR also recognizes `cycles\blender.exe` beside it. A developer may set `-Darwana.cycles.executable=C:\tools\blender-5.3\blender.exe` before `-jar`, or use the default build path. Force CPU mode for testing with `-Darwana.cycles.cpu=true`. The installer never needs to install a separate application or download a renderer at first launch. Review `THIRDPARTY-LICENSE-BLENDER.TXT` and arrange matching source distribution before publishing an installer.

`CyclesScene` writes versioned triangle and material data from a detached home. `CyclesRenderer` starts one worker in a private temporary folder and sends one camera request per frame. After a GPU failure it starts a fresh CPU process once. Final renders share a semaphore and suspend previews. `MovieWriter` streams JPEG frames to a 64-bit QuickTime file and refuses to complete short jobs. The old JMF helper remains available to existing integrations.

**Display and export quality** are independent. The editor stores `HD` or `PHOTOREALISTIC` in the user profile. Adaptive and Enhanced settings migrate to HD, the default. Refine and both old Live settings migrate to Photorealistic. This changes no project or export quality fields.

Java 3D draws HD at all times. Windows uses a 16 ms minimum frame cycle on the interactive canvas. The optional GL shading pass uses screen depth to shade nearby corners and smooths diagonal edges. Use `-Darwana.disableViewportEffects=true` before the main class for a driver comparison. A shader setup failure leaves native HD active. The navigation overlay and Cycles images bypass this shading pass.

In Photorealistic mode the editor waits for navigation to end. It requests a denoised three sample preview followed by a final pass with up to 128 samples. Both use the full pane size in physical pixels. Each result blends over the current view in 180 ms. The scheduler advances only after the matching image has been drawn and the buffer swapped, or after an equivalent Swing paint. A size mismatch beyond one pixel triggers one correction using the actual viewport size. Movement clears both layers. Selection, flat presets, exports and hidden panes suspend refinement. Selecting only the virtual visitor allows it.

The header shows the current stage, its own percentage or the reason for a pause. For the final pass it counts down the Cycles estimate between sample reports. If no estimate is supplied it can use the rate between two samples. Expired estimates disappear. Progress stays below 100% until the final frame is displayed, then the header confirms maximum quality for 2.5 seconds. A render error or two minutes without progress offers **Retry**. Missing measurements do not automatically cancel the job. Retry keeps a valid first preview while restarting a failed final pass. Enable `-Darwana.tracePreview=true` to log request revisions, preparation time, device, pass timing, cancellations and display confirmation.

`CyclesScene` preserves corner order and separate indices for normals, colors and texture coordinates. Avoid `GeometryInfo.indexify(true)` on the bundled Java 3D library. Its index rows all share a single hash value, making scene preparation particularly slow for dense meshes.

The photo and batch dialogs share a profile. Movies have a separate profile. Both initially use Photorealistic. User preferences store the enum names, and the older numeric values in home files remain readable. Changing a profile leaves dimensions, frame rate and renderer alone. Auto suggests a size separately. Camera bookmarks in multilevel homes can carry the visible floor range in `arwana.viewLevel`. A level ID means through that level and `*` means all viewable levels. Older bookmarks use the active range.

### Long video renders

Create video shows the active frame, playback duration, elapsed time, estimated time left for the frame and video, and the active engine. For example, 16 frames at 25 fps play for 0.64 seconds. The 8K preset processes 33,177,600 pixels per frame. Playback duration alone cannot predict render time.

Cycles reports samples, tiles and render phases through the private worker log. The sample limit is an upper bound with adaptive sampling. Only the worker's completion message and an image of the requested dimensions complete a render. Sunflow and YafaRay report their finished image areas. CPU is the process share of the computer's logical processors. On Windows, GPU shows the busiest GPU engine for the Cycles process when the driver exposes it. An em dash means a reading or estimate is unavailable. The in-process engines show CPU for all of Arwana.

No elapsed-time limit ends a Cycles frame. Video offers **Retry frame** after two minutes without progress or measurable activity, or after ten minutes without progress messages even if the device remains active. The second warning also covers missing measurements. Neither warning discards work automatically. A worker exit or protocol failure still follows the normal error handling and device retry rules.

**Pause** holds the private Cycles process on supported Windows x64 systems. It resumes in place. If process suspension is unavailable, or for Sunflow and YafaRay, pause takes effect between frames. Active rendering time excludes pauses. **Stop** retains the saved scene and completed frames. Open **Create video → Recover video** to continue or discard a job. Recovery restores the captured camera path, quality, engine and format without modifying the open project. An unfinished frame starts again. Choosing a different engine after an error restarts the movie to avoid combining engines.

Recovery stores a full local scene and a partial MOV under `%LOCALAPPDATA%\Arwana 3D Home Design\video-recovery`, or under the configured preferences directory in isolated profiles. Treat that data as private project material. Each frame is flushed before its size and CRC32 record is committed. Recovery verifies the continuous prefix before appending to the movie. Save removes the recovery record and scene after the destination copy succeeds. Closing the dialog releases the remaining working movie. Unsaved jobs stay available until saved or discarded.

### Rendering checks

For a real smoke test, build the JAR and run the desktop Ant checks below. Then run these commands in PowerShell from the repository root. Leave the staging image unchanged during the run.

```powershell
$cp = 'install/Arwana3DHomeDesign-7.6.5.jar;out/desktop;out/desktop/*;out/desktop/java3d-1.6/*'
$engine = Join-Path $PWD 'install/windows/build/Arwana 3D Home Design/app/cycles/blender.exe'
$vm = @('--enable-native-access=ALL-UNNAMED','--add-opens=java.desktop/java.awt=ALL-UNNAMED',
    '--add-opens=java.desktop/sun.awt=ALL-UNNAMED','-Djogamp.gluegen.UseTempJarCache=false',
    '-Djava.library.path=out/desktop/java3d-1.6/windows/amd64;out/desktop/yafaray/windows/x64',
    "-Darwana.cycles.executable=$engine",'-cp',$cp)
java @vm CyclesTest Studio Kitchen 384
java @vm CyclesTest 2BedroomApartmentWithBowWindow Hall 384
java @vm CyclesTest --examples
java @vm CyclesTest --views
java @vm com.eteks.sweethome3d.j3d.SceneFidelityTest out/render-review/fidelity
java @vm com.eteks.sweethome3d.swing.ExportMatrixTest out/render-review/matrix 32
java @vm com.eteks.sweethome3d.swing.ExportMatrixTest out/render-review/kitchen 96 --stills
foreach ($scale in 1,1.25,1.5,2) {
    java @vm "-Dsun.java2d.uiScale=$scale" NavigationTest "out/render-review/navigation-$scale"
    if ($LASTEXITCODE) { throw "Navigation check failed at $scale" }
}
java @vm '-Dsun.java2d.uiScale=1' ViewportMotionTest out/render-review/motion
if ($LASTEXITCODE) { throw '3D pane went blank or stalled' }
java @vm com.eteks.sweethome3d.swing.ViewportCadenceTest out/render-review/timing HD
java @vm com.eteks.sweethome3d.swing.ViewportCadenceTest out/render-review/timing-photo PHOTOREALISTIC
java @vm com.eteks.sweethome3d.swing.ViewportRecoveryTest
java @vm PreviewHeaderTest out/render-review/header
java @vm PreviewHeaderTest out/render-review/header-details --bathroom
java @vm BathroomViewTest out/render-review/bathroom HD
java @vm BathroomViewTest out/render-review/bathroom-photo PHOTOREALISTIC
java @vm BathroomViewTest out/render-review/bathroom-wide PHOTOREALISTIC 1903 842
java @vm BathroomViewTest out/render-review/basin PHOTOREALISTIC 795 445 --basin
java @vm LiveDetailTest out/render-review/viewport
java @vm com.eteks.sweethome3d.swing.RenderWorkflowTest 96
java @vm com.eteks.sweethome3d.swing.RenderWorkflowTest 1280 Cycles LOW
java @vm com.eteks.sweethome3d.swing.RenderWorkflowTest --verify 1280 Cycles LOW
java @vm com.eteks.sweethome3d.swing.MovieWriterTest out/cycles-test/presets.mov --presets
# Use --sparse on NTFS volumes with room for a temporary 4 GiB file.
java @vm com.eteks.sweethome3d.swing.MovieWriterTest out/cycles-test/index.mov --sparse
.\test\desktop\CheckCyclesRetry.ps1
.\test\desktop\CheckCyclesRetry.ps1 -Stall
java @vm com.eteks.sweethome3d.j3d.CyclesProgressTest --live
# Optional memory-intensive first-sample, pause and stop test.
java @vm com.eteks.sweethome3d.j3d.CyclesProgressTest --8k
$job = "out/recovery-$([guid]::NewGuid())"
java @vm com.eteks.sweethome3d.swing.VideoRecoveryTest $job interrupt
java @vm com.eteks.sweethome3d.swing.VideoRecoveryTest $job recover
.\test\desktop\ReviewUI.ps1 -Scenarios quality -Scales 1,1.25,1.5,2
.\test\desktop\ReviewUI.ps1 -Scenarios rendering,video,batch,rendererRecovery
```

The NavigationTest window needs an unlocked desktop with enough space for the whole 800 by 500 logical pixel window and title bar at the selected scale. The test checks arrow alignment in both display modes, quick taps, holds, zoom through glass, solid frames, panning over selected furniture, cancellation, preview resizing and reattaching a short pane. The desktop Ant suite runs the camera math and file checks without opening this window.

ViewportMotionTest opens a furnished example in the editor and captures the visible 3D pane. Leave the window uncovered. For each display quality it samples rotation, wheel zoom, pan, expansion along each divider and restoration. It repeats the three camera gestures with both dividers fully expanded. Each gesture has 49 samples during input and 10 after release. The test saves a representative frame and the first blank sample of any failing gesture. It also checks the model preview and the home after the preview closes. Pass an optional quality name such as `HD` after the output directory to repeat one mode.

Use ViewportCadenceTest for frame intervals. Run it on an idle PC without other graphics tests. It records Java 3D buffer swaps during four seconds of continuous rotation in each camera and pane size. The test covers a furnished apartment and a multilevel house. It fails if the 95th percentile exceeds 33.4 ms or any gap exceeds 100 ms. GPU buffer swaps measure rendering cadence. They do not measure when pixels reach the monitor.

ViewportMotionTest separately detects blank frames and freezes during screen capture, allowing one capture interval in addition to the 100 ms threshold. It also checks the two menu choices and Virtual visit. Keep the `java.desktop/sun.awt` launch option above. On Windows, the canvas uses it to prevent native background erasure during resize and exposure.

The walkthrough renders 250 frames in the four-bedroom house. The default is Cycles Photorealistic. An optional engine and profile select other configurations. The 1280 example measures HD delivery at Low. Verification compares decoded frames 0, 124 and 249 with the saved originals and checks timing, repeated frames and brightness changes across the movie. The 36-case matrix uses small real frames to check all export paths. Run the native viewport test on an unlocked display without other GUI automation. See the [rendering audit](test/desktop/Rendering-audit-7.6.5.md) for measured results and remaining hardware tests.

The full JDK supplies jpackage and jlink. Building the installer also requires WiX Toolset 6.0.2 with its matching UI and Util extensions. Verify them with the two WiX commands below.

~~~powershell
wix --version
wix extension list --global
ant windowsLauncher
& ".\install\windows\build\Arwana 3D Home Design\Arwana 3D Home Design.exe"
~~~

Keep the entire application directory together. The launcher uses its private Java 25 runtime. Close it before building the installer.

~~~powershell
ant windowsInstaller
~~~

The unsigned installer at `install/Arwana3DHomeDesign-7.6.5-windows.exe` requests administrator rights. Windows may display a publisher warning. The machine-wide installation uses an **Arwana 3D Home Design** directory under Program Files and a matching Start menu group. It adds Open with entries for SH3D, SH3X, SH3F, SH3L, SH3T and SH3P without assigning default handlers.

Version 7.6.5 uses the previous JDK 25 development installer's upgrade ID. An in-place upgrade still needs a disposable VM test. The JAR and EXE share the same per-user profile. Keep the existing profile path, package names and file associations stable so upgrades can reuse settings, libraries and recovery files. Opening a document and saving it still changes that document. Use a copy for compatibility tests.

## Verification and troubleshooting

~~~powershell
ant -f test\desktop\build.xml
.\test\desktop\VerifyInstaller.ps1
.\test\desktop\VerifyLaunch.ps1
.\test\desktop\ReviewUI.ps1
.\test\desktop\RunJUnit.ps1
~~~

The first command requires the executable JAR. It checks archived resource paths, catalogs, library and plugin installation, editing and reopening older projects, repeated rendering, cancellation and disposal with both Sunflow and YafaRay. Plugin and language archives are loaded from session copies on Windows so the originals can be updated or removed. The second command reads the staged MSI after windowsInstaller. It checks installation scope, version, upgrade identity, folder, shortcut and all six registrations without changing the machine. The third opens and closes both launchers in a temporary French profile, checking Welcome and direct-to-editor startup. It also invokes the EXE with a copied project and verifies that the running EXE opens it.

Use PowerShell 7 for the scripts. VerifyInstaller also checks the packaged JAR hash, Java version and x64 launcher and JVM. Run the GUI tests one at a time on an unlocked desktop, preferably a test account. Keep the mouse and keyboard idle. The GUI tests use the system clipboard. The [UI review checklist](test/desktop/Studio.md) covers interactive tests, screenshot comparison and known limits.

The desktop checks also load all nine examples, validate the floor plans and pendant lights, and exercise lock, undo and redo. The bow-window apartment checks cover saving and reopening, a near-wall photo with both renderers and the lighting on the hall door. To exercise the lock button and Plan menu in the editor, run the following after the desktop checks. This opens the apartment through Welcome and drags a wall, room, door and window with the base plan locked and unlocked.

~~~powershell
.\test\desktop\ReviewUI.ps1 -Scenarios exampleLock -Scales 1.25
~~~

`RunJUnit.ps1` compiles the 27 JUnit classes and launches each with an isolated profile and working directory in `out/junit-*`. Each class has a log and a 180-second timeout. Provide JUnit 4.13.2 and Hamcrest (tested with 3.0) using the JUNIT_JAR and HAMCREST_JAR environment variables or the options below. The script also detects a local VS Code Java extension installation.

~~~powershell
.\test\desktop\RunJUnit.ps1 -JUnit C:\deps\junit-4.13.2.jar -Hamcrest C:\deps\hamcrest-3.0.jar -Tests PhotoCreationTest,HomeFileRecorderTest
ant sourceArchive
ant javadoc
ant dependencies
~~~

The last three targets create the source ZIP, the API documentation ZIP and package dependency graphs. The graphs use Java 25's jdeps and go into `build/dependencies`. The `jarExecutable` target clears that directory.

### Display and scaling checks

See the [7.6.4 verification report](test/desktop/HD-7.6.4.md) and [offline comparison gallery](test/desktop/screens/HD/index.html). Build the JAR and run the Ant desktop tests before starting the review. Run one GUI test at a time and use a fresh output prefix each time.

~~~powershell
.\test\desktop\VerifyLaunch.ps1 -CaptureFolder out/launch-review
$scales = '1','1.25','1.5','1.75','2','2.5','3'
.\test\desktop\ReviewUI.ps1 -Scenarios layouts,welcomeLanguages,after -Scales $scales -Output out/display
.\test\desktop\ReviewUI.ps1 -Scenarios tour,capture,files,details,locales -Scales 1.25 -Output out/display
~~~

VerifyLaunch records window readiness and working set. Use -JarOnly for an archived JAR with -Version, or -InstalledExe with an absolute EXE path to include an existing installation in the launcher comparison. The test opens temporary profiles and never runs an installer. ReviewUI uses Java scaling for each process. The layouts scenario checks four-pane visibility and toolbar bounds with hidden frames at common display sizes. Visible tests save device pixels with the -native.png suffix when the whole window fits the monitor. Plain PNGs are logical Swing renders and can omit the 3D surface. The wizards scenario checks example selection, About and the import forms. The video scenario creates and decodes a short MOV. Use the same scenarios with -Jar, -ObserveBounds and a different output prefix to compare an earlier FlatLaf release. The optional switch records overflow without failing the baseline run.

### Installer lifecycle test

Use a disposable VM per Windows build. Snapshot before each scenario. Leave the working installation on the development machine alone.

1. Record the default handlers for the six extensions. Put a copy of a sample home in a writable folder with spaces and Unicode in its name.
2. Install the current package as administrator. As a standard user, check the Start menu shortcut, open the home via Explorer and open another project while the first remains open. Verify forwarding to the same editor process. Check the original default handlers.
3. Uninstall and check the application folder, menu entry and six Open with registrations are removed. Verify the documents and user profile survive. Revert the snapshot.
4. Install the archived 7.6.3 Java 25 development package. Change a preference, save an edited project copy and exit. Install 7.6.4 over it. Check the upgrade ID has one registered product and the preference and file survive. Repeat the launch, file activation and removal checks.

### Troubleshooting

If the build reports missing tools, check JAVA_HOME, the MSVC x64 workload, and WiX extensions. If a launch immediately exits, check whether a development copy is already open. If the 3D view fails, check the graphics driver and run the JAR from PowerShell to see the original error. Desktop compiler warnings fail the build. Do not add compiler suppression flags.

## Project files

- Keep the eight `.sh3f` and two `.sh3t` archives in `catalogs/` intact. The Ant `furniture` and `textures` targets preserve asset paths and place each library's catalog, translations and notices under `catalogs/<type>/<name>/` in the JAR. The Windows image also exposes the notices under `app/licenses/catalogs/`.
- The catalog readers load the original defaults, then imported libraries, then the bundled additions. The first item per ID wins within each catalog. When changing libraries, update the archive list in `build.xml`, the corresponding reader and the expected counts in `test/desktop/CatalogTest.java`. The desktop checks compare the packaged files and item IDs against the originals and exercise import priority, removal, translation and save/reopen.
- Application code, translations, offline help, furniture, textures and sample designs live in `src/`. Some resources load by name at runtime. Project recovery checks the bytes of every file in a multipart furniture model. Even changing an export comment can prevent a match with an older design.
- The desktop uses FlatLaf 3.8. Edit the [theme defaults](src/com/eteks/sweethome3d/swing/studio/FlatLightLaf.properties) or supply `-Dswing.defaultlaf=<class>` before `-jar` to test another look and feel. When updating the bundled FlatLaf JAR, keep the classes, notices and Windows x64 native library. Run the desktop checks after updating.
- Follow the [artwork instructions](branding/README.md) to regenerate logos, legacy splash screens and multi-resolution action icons. Ordinary builds use the checked-in artwork.
- Keep `lib/`, `libtest/`, `include/`, the FreeHEP and Sunflow source patches, and the files under `install/windows/` outside its generated `build/` folder. They support builds, tests and source distribution.
- Ant writes release files to `install/`. The desktop checks write under `out/`. Check for local tools and reference files before removing any output.

See [LICENSE.TXT](LICENSE.TXT), [COPYING.TXT](COPYING.TXT) and the accompanying `THIRDPARTY-LICENSE-*` files for credits and license terms.
