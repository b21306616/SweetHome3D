# Arwana 3D Home Design artwork

The two nested rooflines in [Arwana.svg](Arwana.svg) form the Arwana A. The master uses navy `#12324B` and teal `#14A89A` on a transparent background. [Arwana.png](Arwana.png) is the 512 px export.

Run `java branding/Render.java` from the repository root with JDK 25 after editing the artwork. The renderer reads the SVG polygons in a 100 by 100 coordinate system, the house illustration and the bundled Inter fonts. It writes the desktop, Help, Windows, macOS and web icons and both splash resolutions. Keep polygon coordinates as comma-separated integer pairs when editing the SVG.

## Illustration source

[house.png](house.png) was created with the built-in image generation tool. The renderer adds the name and mark separately so the illustration can be reused at both resolutions.

### Generation prompt

A wide landscape 2:1 illustration for a professional architectural software splash screen. Editorial architect's ink drafting of a beautiful modern two-story residential house in three-quarter perspective, a cantilevered upper story, lightly hatched wood screens, glass, flat roofs, subtle open interiors, minimal landscaping and wispy hand sketched trees, faint extended construction lines. Precise fine navy outlines, sparse pale teal watercolor shadows and very restrained warm wood accents on a uniform warm white background. Critical layout: the house occupies the RIGHT 58 percent and lower right corner of the picture, near the right edge, with an extended low foreground ground line. The left 42 percent must be completely empty warm white negative space for typesetting later. Softly fade any detail before reaching the left 42 percent. Full bleed wide image. No text anywhere, no labels, numbers, letters, branding, borders, or logos.
