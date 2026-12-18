# Arwana desktop review

For version 7.6.4 see the [HD interface review](HD-7.6.4.md) and [window comparisons](screens/HD/index.html).

Windows 11 x64 · Java 25 · FlatLaf 3.8 · Arwana 7.6.2 · 15 December 2026

Compare the [previous interface](screens/Before.png) with the [redesigned interface](screens/After.png). The sheets show the same Studio example and comparable dialogs. They record the design review during development. For the packaged build, see the full-size [Welcome](screens/Welcome.png) and [editor](screens/Editor.png) captures.

See the [Windows audit](WindowsAudit.md) for the toolbar and compact Welcome comparisons and the current verification boundary.

## Screen inventory

| Area | Coverage | Images |
| --- | --- | --- |
| Startup | Splash at two resolutions, four tutorial slides, Welcome, empty recent list, examples, blank editor | [Splash](../../src/com/eteks/sweethome3d/resources/splashScreen@2x.jpg) · [Startup](screens/Startup.png) |
| Workspace | Menus, overflow toolbar, catalog search and grid, tree, furniture table, plan, rulers, 3D controls | [Studio](screens/Editor.png) · [760 × 540](screens/Compact.png) |
| Project properties | Preferences, furniture, walls, rooms, levels, compass, dimensions, labels and polylines | [Comparison sheet](screens/After.png) |
| Finishes | Color, texture and model materials opened from furniture properties | [Selectors](screens/Finishes.png) |
| 3D | Aerial and visitor views, 3D settings, virtual visitor, single photo, batch photos and video | [Views and dialogs](screens/After.png) |
| Import | Four furniture steps, two texture steps and three background image steps | [All steps](screens/Imports.png) |
| Documents and feedback | Open, examples, page setup, print preview, Save, confirmation, camera dialogs, error and progress | [Documents](screens/After.png) · [Prompts](screens/Imports.png) |
| Reference | Help viewer and About | [Reference windows](screens/After.png) |

The dialog harness creates a standalone HomeController with a disposable project. It has no application version provider and some file commands are disabled in that fixture. Swing printAll omits hardware-rendered Java 3D surfaces, which appear gray in some images. The full-size Studio capture includes the live viewport.

## Checks performed

- Fresh profile, tour navigation and replay, startup preference persistence, new project, File menu reopening, recent project, invalid project, canceled Open, unnamed example, direct file and recovery routes.
- Four Java UI scales (100%, 125%, 150%, 200%) for 26 common views during development. The tour and Welcome were also exercised at 100% and 200%. Preferences were captured in 19 locales.
- Catalog switching, 3D detach and reattach, wall drawing, furniture drop and movement through the controllers, undo and redo, project save and reopen, successful furniture and texture imports, background wizard, and nonempty PDF, SVG and OBJ files.
- Branding and resource checks across 19 locales and 516 Help pages. Two passes each for Sunflow and YafaRay including cancellation and disposal.
- French startup with Welcome enabled and disabled through both packaged launchers. The MSI inspection covered installation scope, version, upgrade ID, folder, shortcut and six Open with registrations. The packaged and standalone JAR hashes matched.

## Repeat the checks

Use PowerShell 7 at the repository root with an interactive Windows desktop and the build prerequisites in the [developer guide](../../DEVELOPMENT.md). Keep the editor unobscured during the live viewport capture. The tests use temporary profiles and generate output under `out/`.

```powershell
ant windowsInstaller
ant -f test/desktop/build.xml
.\test\desktop\VerifyInstaller.ps1
.\test\desktop\VerifyLaunch.ps1
.\test\desktop\ReviewUI.ps1
.\test\desktop\ReviewUI.ps1 -Scenarios after -Scales '1.25','1.5','2'
.\test\desktop\ReviewUI.ps1 -Scenarios welcomeLanguages,locales -Scales '1','1.25','1.5','2'
.\test\desktop\ReviewUI.ps1 -Scenarios session,batch
.\test\desktop\ReviewUI.ps1 -Scenarios capture,toolbar,tour -Scales '2'
```

Run these tests separately from the JUnit suite on an unlocked desktop. The language checks capture Welcome at normal and minimum sizes and open Preferences for each supported language. The session test repeats 100 editing cycles. The batch check stops and restarts photo creation with conflicting camera names. See the [audit report](WindowsAudit.md) for the comparison screenshots.

To compare a saved pre-redesign application, use `ReviewUI.ps1 -Scenarios before -Jar out/baseline.jar` with that JAR. Compare the individual PNGs in `out/ui-before-1` and `out/ui-after-1`. The baseline binary is a local build artifact.

## Remaining manual coverage

The screenshots sample the most common screens. Some secondary dialogs retain their original field layout with shared styling. The new controls have 19 language resources. Tutorial descriptions retain English fallback where a translation is unavailable.

- Check physical mouse drag and drop, keyboard-only workflows, assistive technology, hardware printing and movement between monitors with different DPI settings.
- Review rare warnings, library management, plugin integration and transient menu states in context. Check long translations at the smallest supported display size.
- Exercise clean installation, upgrade and removal on a disposable Windows system. The installer was built and inspected without changing the installed application.
