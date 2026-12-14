# Sweet Home 3D — internal development

This repository contains the Sweet Home 3D 7.6.1 source baseline for company-specific development and internal use. Sweet Home 3D is a Java desktop application for drawing floor plans, arranging furniture, and viewing interiors in 3D.

The baseline was imported from `SweetHome3D-7.6.1-src.zip`. The upstream release is available on [SourceForge](https://sourceforge.net/projects/sweethome3d/files/SweetHome3D-source/SweetHome3D-7.6.1-src/).

## Repository contents

| Path | Contents |
| --- | --- |
| `src/` | Application sources, translations, help, models, textures, and example homes |
| `test/` | Upstream tests and their fixtures |
| `include/` | Native rendering headers |
| `lib/` | Bundled Java dependencies and native libraries for supported platforms |
| `libtest/` | Build compatibility libraries and test/development dependencies |
| `deploy/` | Web deployment templates, scripts, and assets |
| `install/` | Platform launchers, installer definitions, and packaging templates |
| `build.xml` | Apache Ant build and packaging targets |
| `*-src-diff.zip` | Source patches for bundled FreeHEP and Sunflow dependencies |
| `README.TXT` | Upstream development instructions |
| `LICENSE.TXT`, `COPYING.TXT`, `THIRDPARTY-LICENSE-*` | Upstream license notices and third-party terms |

The source layout and bundled dependencies support the existing Ant build. Commit these inputs, including JARs, native libraries, and the two source-patch ZIP archives. The `.gitignore` excludes generated build output, release packages, and local development files. Both `install/` and `deploy/` contain versioned inputs alongside generated output.

## Build and run on Windows 11 x64

This desktop build targets **Java 25**. It was tested with Eclipse Temurin JDK 25.0.5.1 x64 and Apache Ant 1.10.18. Set `JAVA_HOME` to the full JDK, set `ANT_HOME` to the Ant installation and add both bin directories to PATH. Open a new PowerShell session after changing environment variables.

The JAR build also uses Visual Studio Build Tools with the x64 MSVC compiler and linker. Ant finds the tools through vswhere and builds a small YafaRay cleanup DLL from source. No developer shell is required. Use the original ISO-8859-1 encoding when editing Java sources.

Run these commands in the repository root.

~~~powershell
java -version
javac -version
ant -version
ant -projecthelp
ant jarExecutable
java -jar .\install\SweetHome3D-7.6.1.jar
~~~

The default Ant target also builds the executable JAR. It packages the Windows x64 Java 3D, JOGL and YafaRay libraries. Launch with `java -jar` so the JVM applies the manifest permissions. The first launch can present the SourceForge introduction before opening the editor. Close the running development copy before rebuilding to release Windows file locks.

## Windows packaging

The full JDK supplies jpackage and jlink. Building the installer also requires WiX Toolset 6.0.2 with its matching UI and Util extensions. Verify them with the two WiX commands below.

~~~powershell
wix --version
wix extension list --global
ant windowsLauncher
& ".\install\windows\build\Sweet Home 3D\Sweet Home 3D.exe"
~~~

Keep the entire application directory together. The launcher uses its private Java 25 runtime. Close it before building the installer.

~~~powershell
ant windowsInstaller
~~~

The unsigned installer at `install/SweetHome3D-7.6.1-windows.exe` requests administrator rights. Windows may display a publisher warning. The machine-wide installation uses a separate **Sweet Home 3D JDK 25** directory under Program Files and a matching Start menu group. It adds Open with entries for SH3D, SH3X, SH3F, SH3L, SH3T and SH3P without assigning default handlers.

The development JAR and EXE use the same per-user profile at `%APPDATA%\eTeks\Sweet Home 3D JDK 25`. Preferences, libraries, recovery files and single-instance activation are separate from the original installation. Opening a document and saving it still changes that document. Use a copy for compatibility tests.

## Verification and troubleshooting

~~~powershell
ant -f test\desktop\build.xml
.\test\desktop\VerifyInstaller.ps1
~~~

The first command requires the executable JAR. It checks archived resource paths, catalogs, editing and reopening a sample home, repeated rendering, cancellation and disposal with both Sunflow and YafaRay. The second command reads the staged MSI after windowsInstaller. It checks installation scope, version, upgrade identity, folder, shortcut and all six registrations without changing the machine.

### Installer lifecycle test

Use a disposable Windows 11 x64 VM with a snapshot. Do not run this test against a working installation on the host.

1. Install the original Inno Setup edition in the VM. Record its installation directory, profile contents and default handlers for the six extensions. Copy a sample home outside both application folders.
2. Build a previous-version test installer with the command below. It uses the same development upgrade ID and a lower version for Windows Installer. Rebuild the current version afterwards.
3. Install the lower version as administrator. Launch from the new Start menu group under a standard account. Open the sample home, change a preference and exit.
4. Run the current installer as administrator. Verify that only one development copy is registered, the changed preference survives and the original installation still opens independently. Confirm that Open with launches the new EXE and double-click still uses the original default.
5. Uninstall the development copy. Verify that its application folder, shortcut and Open with entries are gone. Check that the original application, associations, profile and sample file remain unchanged. Revert the VM snapshot.

~~~powershell
ant '-Dversion=7.6.0' windowsInstaller
ant windowsInstaller
~~~

### Troubleshooting

If the build reports missing tools, check JAVA_HOME, the MSVC x64 workload, and WiX extensions. If a launch immediately exits, check whether a development copy is already open. If the 3D view fails, check the graphics driver and run the JAR from PowerShell to see the original error. Desktop compiler warnings fail the build. Do not add compiler suppression flags.

The supported targets for this workflow are build, application, jarExecutable, windowsLauncher and windowsInstaller. Historical applet, Web Start, signed, portable and other platform recipes are outside this Windows x64 build. README.TXT describes the upstream project.

## Licensing and internal use

Sweet Home 3D is licensed under GNU GPL version 2 or, at your option, any later version. The root `LICENSE` reproduces the GPLv2 text in `COPYING.TXT`. The upstream license notice establishes the version-or-later grant. Bundled third-party components and assets have their own accompanying notices. See [LICENSE.TXT](LICENSE.TXT), [COPYING.TXT](COPYING.TXT), and the `THIRDPARTY-LICENSE-*` files.

The GNU GPL FAQ explains that an organization may develop and use a modified version internally without publishing those modifications. Transfers outside the organization bring distribution obligations into consideration. See the [GNU GPL FAQ on internal distribution](https://www.gnu.org/licenses/gpl-faq.html#InternalDistribution).
