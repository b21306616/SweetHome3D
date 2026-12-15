# Arwana 3D Home Design artwork

The two nested rooflines in [Arwana.svg](Arwana.svg) form the Arwana A. The master uses navy `#12324B` and teal `#14A89A` on a transparent background. [Arwana.png](Arwana.png) is the 512 px export.

Run `java branding/Render.java` from the repository root with JDK 25 after editing the artwork. The renderer reads the SVG polygons in a 100 by 100 coordinate system, the cutaway illustration and the bundled Inter fonts. It writes the desktop, Help, Windows, macOS and web icons and both splash resolutions. Keep polygon coordinates as comma-separated integer pairs when editing the SVG.

## Illustration source

The image generation tool produced [the interior illustration](interior.png) and four offline tutorial illustrations. The splash artwork transitions from navy architectural linework to a sunlit, wood-paneled living room. The left side is clear for the logo and type. The Java renderer adds those elements to both JPEGs. The startup window adds its version and moving indicator at runtime. Welcome uses the right part of the high-resolution splash.

## Action icons

The action masters in `src/com/eteks/sweethome3d/swing/resources/actions` use Lucide 0.468.0 artwork with adjusted colors and stroke widths. The license is in `THIRDPARTY-LICENSE-LUCIDE.TXT`. Edit the SVG files and run the following from the repository root to regenerate the two PNG sizes. Ordinary Java builds use the checked-in PNGs and do not require Node.

~~~powershell
npm.cmd install --prefix out/icon-tools --no-audit --no-fund --ignore-scripts @resvg/resvg-js@2.6.2
node branding/icons.cjs
~~~
