# Arwana 3D Home Design 7.6.2 verification

Windows x64, 14 December 2026. The build used Java 25, Apache Ant and WiX.

| Check | Observed result |
| --- | --- |
| Windows build | `ant windowsInstaller` produced the executable JAR, application folder with runtime and unsigned installer. The two copies of the JAR had matching SHA-256 hashes. |
| Packaged resources | `ant -f test/desktop/build.xml` verified 516 Help pages and 19 locales. Desktop translations, Help files and launch artwork matched the source files. |
| Startup | On fresh test profiles the four tutorial pages advanced into the editor at 100% and 200% scaling. About and Help displayed the new name and artwork. |
| Saved profile | `VerifyLaunch.ps1` launched both distributions with an isolated French profile containing old promotion and update flags. Both opened directly in the editor with the saved language. |
| Upstream services | Source and archive checks found no update endpoint or remote promotion configuration in the desktop code. These checks did not capture system-wide network traffic. |
| Projects | The desktop test edited a copy of a sample home and reopened it with matching wall and furniture counts. |
| Import and export | The local OBJ and PNG tests increased furniture and texture catalog counts by one each. The Studio demo exported to SVG and OBJ. The OBJ header and a test PDF creator field used the new name. |
| Rendering | Both Sunflow and YafaRay passed repeated rendering, cancellation and disposal checks. |
| Installer | `VerifyInstaller.ps1` checked the staged MSI product, manufacturer, version, upgrade ID, installation folder, Start menu shortcut, icon, command and six Open with registrations. |
| Legacy packaging | Static checks covered two macOS bundles, four Linux launchers, seven Launch4j configurations, both Inno Setup scripts, the web descriptors and the two embedded JNLP copies. |

## Remaining validation

No disposable Windows VM was available to install, upgrade and uninstall the application. The lifecycle procedure in the [development guide](../../README.md) still needs a VM. No changes were made to the host installation. The historical platform templates were not built or launched on their native systems.

