# Generated art record

All raster art below was produced with the built-in `image_gen` tool for this Lumines project, then normalized with Pillow. No external game art, brand marks, or stock assets were used. Generated source outputs were visually inspected before integration; the final assets are listed in [asset-manifest.json](asset-manifest.json).

## Title background

**Use:** full-bleed static Android title screen background. **Final:** `app/src/main/res/drawable-nodpi/lumines_title_background.webp`, 1920×864, WebP quality 88.

**Prompt (built-in image_gen):** “Use case: stylized-concept. Asset type: static full-screen Android game title background. Primary request: create original premium electronic music album artwork for a landscape puzzle game. Composition: extremely wide 21:9 landscape panoramic frame; keep the entire middle 60 percent dark, low contrast, and almost empty for a logo, title, and buttons; concentrate all visual interest toward the left and right edges. Scene: deep midnight navy and near-black atmosphere, sculptural translucent crystalline geometric planes and a few floating beveled glass squares, delicate fine light trails, restrained atmospheric haze. Lighting: warm orange illumination from the far left and electric cyan-blue illumination from the far right, both fading smoothly toward the dark center. Materials: elegant crystal glass with subtle internal reflections, precise edges, no heavy bloom, no visual noise. Premium independent electronic puzzle game aesthetic. No text, typography, logo, interface elements, buttons, or recognizable copyrighted artwork.”

## Gameplay background

**Use:** static low-contrast backdrop shared by gameplay and results. **Final:** `app/src/main/res/drawable-nodpi/lumines_game_background.webp`, 1920×864, WebP quality 88.

**Prompt (built-in image_gen):** “Use case: stylized-concept. Asset type: static full-screen Android gameplay background, matching the same visual family as premium midnight electronic album art. Primary request: create an original, very wide 21:9 landscape ambient backdrop for a rhythm puzzle game. Composition: keep the central 70 percent almost black midnight navy with extremely low contrast so a bright 16-by-10 puzzle board stays unmistakably dominant; confine delicate visual interest to the far left and right edges. Scene: sparse translucent crystalline planes, hairline cyan and muted magenta light ribbons, subtle atmospheric haze, a few low-intensity reflected glints. Lighting is cool blue/cyan at right, restrained violet-magenta at left, with no warm orange focal point. Premium, calm, refined, dark electronic visualiser aesthetic. Static artwork, no particles, no motion streak clutter, no bloom halos, no text, no typography, no logos, no game tiles, no interface elements, no borders, no recognizable copyrighted artwork.”

## Crystal tile

**Use:** shared game cell material tinted by the active palette. **Final:** `app/src/main/res/drawable-nodpi/lumines_crystal_tile.png`, 384×384 RGBA.

**Prompt (built-in image_gen):** “Use case: stylized-concept. Asset type: reusable square tile texture for a mobile puzzle game, rendered front-on. Primary request: one neutral cool-white translucent crystal-glass square tile with precise identical geometry on every edge, softly bevelled edges, subtly rounded corners (about 7 percent), restrained internal facets and reflections, bright upper and left edge highlights, darker lower and right edge, luminous but readable at small screen size. Orthographic straight-on view, perfectly square, centered, with consistent transparent padding around the silhouette. Premium minimal electronic game material; monochrome neutral silver-white with slight icy-cyan reflections so code tinting works. No cast shadow beyond the transparent tile boundary, no perspective, no duplicate tiles, no symbols, no text, no background or checkerboard. Actual transparent alpha.”

**Normalization:** cropped to the main tile silhouette, removed near-transparent generated specks, preserved alpha, and resized with Lanczos. A contact sheet showed the tinted cyan and pink variants on the intended dark gameplay background.

## Crystal emblem

**Use:** native title/result mark and adaptive launcher foreground. **Final:** `app/src/main/res/drawable-nodpi/lumines_crystal_emblem.png`, 512×512 RGBA.

**Prompt (built-in image_gen):** “Use case: logo-brand. Asset type: transparent game wordmark symbol and adaptive app icon foreground for Lumines. Primary request: a distinctive original emblem made of exactly four equal crystalline square tiles in a precise 2-by-2 grid, with a narrow, consistent central gap and generous transparent outer padding. Color arrangement: cyan top-left and bottom-right, rich magenta-pink top-right and bottom-left. Front-facing orthographic geometry, square faces, slightly softened beveled corners, translucent illuminated crystal glass, internal facets and reflections, crisp small-size silhouette. Keep tile edges and proportions identical; do not add letters or text. Restrained cyan and pink rim-light, no excessive halo, no extra symbols, no background, no checkerboard, no perspective distortion, no cropped edges. Actual transparent alpha.”

**Normalization:** cropped around the 2×2 group using the generated alpha bounds, removed low-alpha specks outside the group, retained transparent padding, and resized with Lanczos.

## Launcher icon

**Use:** legacy Android densities and adaptive icon master. **Final:** `assets/generated/lumines_app_icon_512.png`, 512×512 RGB. Density variants are under `app/src/main/res/mipmap-*`; the transparent adaptive foreground is `app/src/main/res/drawable-xxxhdpi/ic_launcher_foreground.png`.

**Prompt (built-in image_gen):** “Use case: logo-brand. Asset type: original Android mobile game launcher icon. Primary request: premium, recognisable square app icon for an electronic rhythm-puzzle game. Center a bold, uncomplicated 2-by-2 formation of exactly four equal luminous crystalline square tiles, alternating electric cyan and rich magenta pink diagonally. Precisely aligned geometric grid, narrow even gaps, generous safe-area padding from all edges. Translucent glass material with restrained bevels and internal reflections, strong silhouette and contrast that remains legible at small launcher size. Deep midnight navy near-black background with a very subtle blue-violet tonal vignette, no fine decoration. Sophisticated independent electronic game identity. No text, letters, extra marks, interface elements, borders, or recognizable existing game branding.”

**Normalization:** density variants were downscaled from the generated square master with Lanczos. The adaptive foreground uses the separate transparent emblem centered inside the Android safe area over a solid navy background color.
