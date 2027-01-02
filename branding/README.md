# Finora launcher artwork

![Circle, rounded square, squircle and two sample system palettes](launcher-preview.svg)

The white wallet sits on black. The F and rising arrow are cut through the front panel. Their transparency lets Android supply the background when users enable themed icons. The two green palettes above are examples. Android and the launcher choose the actual colors.

## Transparent marks

| Surface | Vector | 512 × 512 |
| --- | --- | --- |
| Light | [Black SVG](finora-black.svg) | [Black PNG](finora-black-512.png) |
| Dark | [White SVG](finora-white.svg) | [White PNG](finora-white-512.png) |

More and About tint `ic_finora_mark` with the theme’s foreground color. The standalone crop removes the extra space reserved for launcher motion.

Android launchers apply their own mask and may add a background. A transparent canvas cannot guarantee a floating wallet on every launcher, and a white wallet can disappear against light wallpaper. Standard launcher icons keep the black backing for contrast. Themed icons use the transparent silhouette with system colors.

## Source and exports

- [Editable SVG](finora.svg) has separate rim, spine, clasp and face paths. The full canvas represents the 108 dp adaptive layer. Keep the paths within the central 66 dp safe circle.
- [Play Store PNG](finora-play-512.png) uses a centered square crop with opaque black corners. It is a 512 × 512 RGBA asset without baked-in rounding or shadows.
- The manifest uses the same standard and round mipmap names on every supported version. The default adaptive XML pairs a black background with a white vector. API 33 and later also use the vector as the monochrome layer. The WebP fallbacks are 48, 72, 96, 144 and 192 pixels.

Run `node scripts/launcher.mjs` from the project root with Node.js, Inkscape and ImageMagick 7 installed. The generator expects the current SVG structure and path IDs. It builds the standalone exports, both Android vectors, both density sets, Play PNG and this mask preview. Check the preview and the smallest WebPs after each geometry change. The black background is defined in ic_launcher_background.xml.

## Verification

[LauncherIconTest](../app/src/androidTest/java/com/shawkikjoha/finora/LauncherIconTest.kt) checks the packaged adaptive resources, inspects transparent and opaque pixels and checks the full silhouette against the safe circle at 4× density. On API 33 and later it also compares the themed layer with the foreground.

[Milestone 7](../docs/M7-QA.md#m78-launcher-icon-and-android-presentation) covered Pixel Launcher and Samsung One UI. For each artwork change, inspect a fresh install and an upgrade. Check clipping during animation, small sizes, round and custom masks, light and dark wallpapers, themed icons on and off, and high-DPI screens. Confirm the clasp, rim, letter and arrow remain distinct.
