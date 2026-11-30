# Lumines visual direction

## Technical frame

- Native Android Kotlin `View` with a hardware accelerated Canvas renderer.
- Landscape only; target Android 6.0 and newer.
- Artwork is full-bleed at 1920×864 (2.22:1), cropped to the device viewport once per draw without creating resized bitmaps.
- The board remains 16×10 with square cells. One 384×384 transparent tile texture is cached and tinted for the active two-color palette.
- The generated emblem is transparent and remains separate from native title text and controls.

## Shape, value, and material

- Precise square geometry, evenly spaced 2×2 arrangements, and restrained bevels.
- Glass is translucent and faceted, with a cool upper-left highlight and darker lower edge.
- Backgrounds hold a near-black navy center; luminous crystalline detail stays near the outer edges.
- The title background moves from warm orange light at the left to electric cyan-blue at the right. Gameplay uses a darker violet-cyan treatment.

## Palette roles

- Canvas and panels: midnight navy `#070A16`, `#0C1221`.
- Settled play pieces: cyan `#30DFF5` and pink `#F04EAA`, with the matching highlight and shadow colors in `LuminesVisualTheme`.
- Primary title action: warm orange `#F47C20` with an upper highlight and deep lower edge.
- Gameplay action and sweep accents follow the active palette.
- Secondary text and grid lines use cool muted blue-gray values.

## Typography and feedback

- Native Android geometric sans-serif text, generously tracked on the title.
- Scores use monospaced numerals for stable alignment.
- Motion is limited to piece movement, the sweep, short clear particles, score feedback, screen reveal, and button press easing.
- Background artwork is static. No procedural background effects, shaders, or continuous particles.

## Runtime asset policy

- Backgrounds are compressed WebP; tile, emblem, and adaptive foreground retain PNG alpha.
- Decode and cache assets outside the draw loop. Reuse the tile bitmap with cached palette color filters.
- Gameplay and results share one static background. Color palettes share the same low-contrast gameplay image while accents change with the palette.
