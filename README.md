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

## Build and run

Install a full Java Development Kit and Apache Ant. JDK 8 is the starting choice for this legacy build. Set `JAVA_HOME` to the JDK directory and add its `bin` directory and Ant's `bin` directory to `PATH`.

Check the tools from the repository root.

```text
java -version
javac -version
ant -version
```

Build the executable JAR.

```text
ant jarExecutable
```

The default `ant` command runs the same target. The resulting application is `install/SweetHome3D-7.6.1.jar`.

```text
java -jar install/SweetHome3D-7.6.1.jar
```

List the other build targets with `ant -projecthelp`. The `build` target creates the intermediate `build/SweetHome3D.jar`. Platform installers require additional packaging tools and platform-specific Java runtimes, as described in `build.xml`. Runtime locations are Ant properties and can be supplied with `-Dproperty=value`. Signed packaging targets also require your signing configuration.

The upstream Java compiler tasks use `ISO-8859-1` source encoding. Configure your editor accordingly when editing existing Java files. The upstream README describes direct IDE launches, native-library paths, and additional VM arguments for Java 16 and later. The supplied Ant file defines packaging targets and a JDepend target, while the test suite resides in `test/` for IDE execution. See [README.TXT](README.TXT) and [build.xml](build.xml).

## Licensing and internal use

Sweet Home 3D is licensed under GNU GPL version 2 or, at your option, any later version. The root `LICENSE` reproduces the GPLv2 text in `COPYING.TXT`. The upstream license notice establishes the version-or-later grant. Bundled third-party components and assets have their own accompanying notices. See [LICENSE.TXT](LICENSE.TXT), [COPYING.TXT](COPYING.TXT), and the `THIRDPARTY-LICENSE-*` files.

The GNU GPL FAQ explains that an organization may develop and use a modified version internally without publishing those modifications. Transfers outside the organization bring distribution obligations into consideration. See the [GNU GPL FAQ on internal distribution](https://www.gnu.org/licenses/gpl-faq.html#InternalDistribution).
