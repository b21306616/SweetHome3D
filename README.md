# Arwana 3D Home Design — internal development

Arwana 3D Home Design 7.6.2 is a Java desktop application for drawing floor plans, arranging furniture and viewing interiors in 3D. Arwana publishes this internal build based on the Sweet Home 3D 7.6.1 source archive.

## Desktop interface

The Swing desktop uses the bundled FlatLaf 3.8 light theme. Edit the shared defaults in `src/com/eteks/sweethome3d/swing/studio/FlatLightLaf.properties`. The application also accepts `-Dswing.defaultlaf=<look-and-feel-class>` before `-jar`. The system appearance is the fallback if theme initialization fails. The desktop bootstrap loads FlatLaf from a nested JAR. The bundled FlatLaf 3.8 archive retains all classes and license files. The only native library retained under `com/formdev/flatlaf/natives/` is `flatlaf-windows-x86_64.dll`. Reapply that filter when updating the dependency and run the desktop archive checks.

The first run shows a four-step offline tour. Normal launches open Welcome, where you can create a project, open an existing file, or use a bundled example. Clear **Show Welcome on startup** here or in **File > Preferences > General** to go directly to the editor. Reopen Welcome from File and the tour from Help. Opening a file, importing a library and recovering a document bypass the project picker. New profiles start with searchable furniture thumbnails. The folder tree is still available in General.

The four panes remain resizable. The toolbar overflow button keeps less frequently used commands accessible in narrow windows. Zoom controls sit beside the floor plan scale, and the camera and window controls sit above the 3D view.

## Artwork

The editable logo is in `branding/Arwana.svg`. Run `java branding/Render.java` from this directory to rebuild the icons and both splash sizes using the bundled Inter fonts and architectural illustration. The rendered files are versioned so ordinary builds require no artwork tools.

## Repository contents

| Path | Contents |
| --- | --- |
| `src/` | Application sources, translations, help, models, textures, and example homes |
| `test/` | Upstream tests and their fixtures |
| `include/` | Native rendering headers |
| `lib/` | Bundled Java dependencies and Windows x64 native libraries |
| `libtest/` | Development and test dependencies |
| `install/windows/` | Launcher icon, native cleanup source and WiX installer resources |
| `build.xml` | Apache Ant build and packaging targets |
| `*-src-diff.zip` | Source patches for bundled FreeHEP and Sunflow dependencies |
| `README.TXT` | Upstream project notice |
| `LICENSE.TXT`, `COPYING.TXT`, `THIRDPARTY-LICENSE-*` | Upstream license notices and third-party terms |

The source layout and bundled dependencies support the existing Ant build. Commit these inputs, including JARs, native libraries, and the two source-patch ZIP archives. The `.gitignore` excludes generated build output, release packages, and local development files. Keep the versioned Windows packaging inputs when cleaning generated output.

## Build and run on Windows x64

The desktop targets Windows 11 and Windows 10 22H2 on x64. Windows 11 was exercised locally. Windows 10 verification is pending, including investigation of earlier builds. See the [Windows compatibility and repair report](test/desktop/WindowsAudit.md).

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
java -jar .\install\Arwana3DHomeDesign-7.6.2.jar
~~~

Each build target includes its prerequisites. Use `ant` alone for the executable JAR. It packages the Windows x64 Java 3D, JOGL and YafaRay libraries. Launch with `java -jar` so the JVM applies the manifest permissions. New profiles show a four-slide offline tutorial. Automatic and manual update checks are disabled. Close the running development copy before rebuilding to release Windows file locks.

## Windows packaging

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

The unsigned installer at `install/Arwana3DHomeDesign-7.6.2-windows.exe` requests administrator rights. Windows may display a publisher warning. The machine-wide installation uses an **Arwana 3D Home Design** directory under Program Files and a matching Start menu group. It adds Open with entries for SH3D, SH3X, SH3F, SH3L, SH3T and SH3P without assigning default handlers.

Version 7.6.2 uses the previous JDK 25 development installer's upgrade ID. An in-place upgrade still needs a disposable VM test. The JAR and EXE reuse the same per-user profile at `%APPDATA%\eTeks\Sweet Home 3D JDK 25`. Preferences, libraries, recovery files and single-instance activation are separate from the original installation. Opening a document and saving it still changes that document. Use a copy for compatibility tests.

## Verification and troubleshooting

~~~powershell
ant -f test\desktop\build.xml
.\test\desktop\VerifyInstaller.ps1
.\test\desktop\VerifyLaunch.ps1
.\test\desktop\ReviewUI.ps1
.\test\desktop\RunUpstream.ps1
~~~

The first command requires the executable JAR. It checks archived resource paths, catalogs, library and plugin installation, editing and reopening a sample home, repeated rendering, cancellation and disposal with both Sunflow and YafaRay. Plugin and language archives are loaded from session copies on Windows so the originals can be updated or removed. The second command reads the staged MSI after windowsInstaller. It checks installation scope, version, upgrade identity, folder, shortcut and all six registrations without changing the machine. The third opens and closes both launchers in a temporary French profile, checking Welcome and direct-to-editor startup. It also invokes the EXE with a copied project and verifies that the running EXE opens it.

Use PowerShell 7 for the scripts. VerifyInstaller also checks the packaged JAR hash, Java version and x64 launcher and JVM. Run the GUI tests one at a time on an unlocked desktop, preferably a test account. Keep the mouse and keyboard idle. The upstream GUI tests use the system clipboard. The [UI review checklist](test/desktop/Studio.md) covers interactive tests, screenshot comparison and known limits.

RunUpstream compiles the 27 upstream JUnit classes and launches each with an isolated profile and working directory in `out/junit-*`. Each class has a log and a 180-second timeout. Provide JUnit 4.13.2 and Hamcrest (tested with 3.0) using the JUNIT_JAR and HAMCREST_JAR environment variables or the options below. The script also detects a local VS Code Java extension installation.

~~~powershell
.\test\desktop\RunUpstream.ps1 -JUnit C:\deps\junit-4.13.2.jar -Hamcrest C:\deps\hamcrest-3.0.jar -Tests PhotoCreationTest,HomeFileRecorderTest
ant sourceArchive
ant javadoc
ant dependencies
~~~

The last three targets create the source ZIP, the API documentation ZIP and package dependency graphs. The graphs use Java 25's jdeps and go into `build/dependencies`. The jarExecutable target clears that directory.

### Installer lifecycle test

Use a disposable VM per Windows build. Snapshot before each scenario. Leave the working installation on the development machine alone.

1. Record the default handlers for the six extensions. Put a copy of a sample home in a writable folder with spaces and Unicode in its name.
2. Install the current package as administrator. As a standard user, check the Start menu shortcut, open the home via Explorer and open another project while the first remains open. Verify forwarding to the same editor process. Check the original default handlers.
3. Uninstall and check the application folder, menu entry and six Open with registrations are removed. Verify the documents and user profile survive. Revert the snapshot.
4. Install the archived 7.6.1 Java 25 development package. Change a preference, save an edited project copy and exit. Install 7.6.2 over it. Check the upgrade ID has one registered product and the preference and file survive. Repeat the launch, file activation and removal checks.

### Troubleshooting

If the build reports missing tools, check JAVA_HOME, the MSVC x64 workload, and WiX extensions. If a launch immediately exits, check whether a development copy is already open. If the 3D view fails, check the graphics driver and run the JAR from PowerShell to see the original error. Desktop compiler warnings fail the build. Do not add compiler suppression flags.

## Licensing and internal use

Sweet Home 3D is licensed under GNU GPL version 2 or, at your option, any later version. The root `LICENSE` reproduces the GPLv2 text in `COPYING.TXT`. The upstream license notice establishes the version-or-later grant. Bundled third-party components and assets have their own accompanying notices. See [LICENSE.TXT](LICENSE.TXT), [COPYING.TXT](COPYING.TXT), and the `THIRDPARTY-LICENSE-*` files.

The GNU GPL FAQ explains that an organization may develop and use a modified version internally without publishing those modifications. Transfers outside the organization bring distribution obligations into consideration. See the [GNU GPL FAQ on internal distribution](https://www.gnu.org/licenses/gpl-faq.html#InternalDistribution).
