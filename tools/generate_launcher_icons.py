#!/usr/bin/env python3
"""Generate Lumines' adaptive and legacy launcher icons from the current game palette.

All geometry and colors are authored here; no external artwork is used.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFilter


ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
SUPERSAMPLE = 4
DESIGN_SIZE = 160.0
TILE_SIZE = 51.0
TILE_RADIUS = 6.0
GLOW_SIGMA = 5.0
GLOW_ALPHA = 128

BACKGROUND_STOPS = [(0.0, "#120B07"), (1.0, "#050403")]
ORANGE_STOPS = [(0.0, "#FFC46B"), (0.30, "#F47C20"), (1.0, "#C9520B")]
IVORY_STOPS = [(0.0, "#FFFFFF"), (0.30, "#F0ECE4"), (1.0, "#C8BFB2")]
ORANGE_GLOW = "#F47C20"
IVORY_GLOW = "#F0ECE4"
ORANGE_BORDER = "#FFE5BF"
IVORY_BORDER = "#FFFCF6"

TILES = [
    (27.0, 27.0, ORANGE_STOPS, ORANGE_BORDER, ORANGE_GLOW),
    (82.0, 27.0, IVORY_STOPS, IVORY_BORDER, IVORY_GLOW),
    (27.0, 82.0, IVORY_STOPS, IVORY_BORDER, IVORY_GLOW),
    (82.0, 82.0, ORANGE_STOPS, ORANGE_BORDER, ORANGE_GLOW),
]

# The source tile field spans 106 logical units. Scaling it to 66 dp places all
# four tiles in Android's central 66x66 dp safe square; their diagonal also fits
# inside the full 108 dp circular mask.
ADAPTIVE_TILE_FIELD_DP = 66.0
ADAPTIVE_SCALE_DP_PER_UNIT = ADAPTIVE_TILE_FIELD_DP / 106.0


def rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[index : index + 2], 16) for index in (0, 2, 4))


def color_at(stops: list[tuple[float, str]], amount: float) -> tuple[int, int, int]:
    amount = min(1.0, max(0.0, amount))
    for index in range(1, len(stops)):
        right_position, right_color = stops[index]
        if amount <= right_position:
            left_position, left_color = stops[index - 1]
            blend = (amount - left_position) / (right_position - left_position)
            left, right = rgb(left_color), rgb(right_color)
            return tuple(round(a + (b - a) * blend) for a, b in zip(left, right))
    return rgb(stops[-1][1])


def gradient_image(
    width: int,
    height: int,
    stops: list[tuple[float, str]],
) -> Image.Image:
    """Create a TL-to-BR gradient whose endpoints are the canvas corners."""
    horizontal_line = bytes(round(index * 255 / max(1, width - 1)) for index in range(width))
    vertical_line = bytes(round(index * 255 / max(1, height - 1)) for index in range(height))
    horizontal = Image.frombytes("L", (width, 1), horizontal_line).resize(
        (width, height), Image.Resampling.BILINEAR
    )
    vertical = Image.frombytes("L", (1, height), vertical_line).resize(
        (width, height), Image.Resampling.BILINEAR
    )
    diagonal = ImageChops.add(horizontal, vertical, scale=2.0)

    channels = []
    for channel in range(3):
        lookup = [color_at(stops, value / 255.0)[channel] for value in range(256)]
        channels.append(diagonal.point(lookup))
    alpha = Image.new("L", (width, height), 255)
    return Image.merge("RGBA", (*channels, alpha))


def mapped(value: float, center: float, scale: float) -> float:
    return center + (value - DESIGN_SIZE / 2.0) * scale


def bounds(x: float, y: float, scale: float, center: float) -> tuple[int, int, int, int]:
    left = round(mapped(x, center, scale))
    top = round(mapped(y, center, scale))
    right = round(mapped(x + TILE_SIZE, center, scale))
    bottom = round(mapped(y + TILE_SIZE, center, scale))
    return left, top, right, bottom


def make_tile(
    width: int,
    height: int,
    scale: float,
    stops: list[tuple[float, str]],
    border_color: str,
) -> Image.Image:
    gradient = gradient_image(width, height, stops)
    outer = Image.new("L", (width, height), 0)
    draw_outer = ImageDraw.Draw(outer)
    draw_outer.rounded_rectangle(
        (0, 0, width - 1, height - 1),
        radius=max(1, round(TILE_RADIUS * scale)),
        fill=255,
    )

    inset = max(1, round(scale))
    inner = Image.new("L", (width, height), 0)
    draw_inner = ImageDraw.Draw(inner)
    if width > inset * 2 and height > inset * 2:
        draw_inner.rounded_rectangle(
            (inset, inset, width - inset - 1, height - inset - 1),
            radius=max(0, round(TILE_RADIUS * scale) - inset),
            fill=255,
        )

    tile = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    tile.paste(gradient, (0, 0), inner)
    border_mask = ImageChops.subtract(outer, inner)
    border = Image.new("RGBA", (width, height), (*rgb(border_color), 0))
    border.putalpha(border_mask)
    return Image.alpha_composite(tile, border)


def draw_crystals(
    canvas: Image.Image,
    scale: float,
    center: float,
    *,
    protect_inter_tile_gaps: bool,
) -> None:
    glow_layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    for x, y, _, _, glow_color in TILES:
        left, top, right, bottom = bounds(x, y, scale, center)
        glow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
        ImageDraw.Draw(glow).rounded_rectangle(
            (left, top, right - 1, bottom - 1),
            radius=max(1, round(TILE_RADIUS * scale)),
            fill=(*rgb(glow_color), GLOW_ALPHA),
        )
        glow = glow.filter(ImageFilter.GaussianBlur(GLOW_SIGMA * scale))
        glow_layer = Image.alpha_composite(glow_layer, glow)

    if protect_inter_tile_gaps:
        clear = Image.new("L", canvas.size, 255)
        clear_draw = ImageDraw.Draw(clear)
        x1 = round(mapped(78.0, center, scale))
        x2 = round(mapped(82.0, center, scale))
        y1 = round(mapped(27.0, center, scale))
        y2 = round(mapped(133.0, center, scale))
        clear_draw.rectangle((x1, y1, x2 - 1, y2 - 1), fill=0)
        x1 = round(mapped(27.0, center, scale))
        x2 = round(mapped(133.0, center, scale))
        y1 = round(mapped(78.0, center, scale))
        y2 = round(mapped(82.0, center, scale))
        clear_draw.rectangle((x1, y1, x2 - 1, y2 - 1), fill=0)
        glow_layer.putalpha(ImageChops.multiply(glow_layer.getchannel("A"), clear))

    canvas.alpha_composite(glow_layer)
    for x, y, stops, border_color, _ in TILES:
        left, top, right, bottom = bounds(x, y, scale, center)
        tile = make_tile(right - left, bottom - top, scale, stops, border_color)
        canvas.alpha_composite(tile, (left, top))


def downsample(image: Image.Image, size: int) -> Image.Image:
    return image.resize((size, size), Image.Resampling.LANCZOS)


def render_legacy(size: int) -> Image.Image:
    high = size * SUPERSAMPLE
    scale = size / DESIGN_SIZE * SUPERSAMPLE
    center = high / 2.0
    background = Image.new("RGBA", (high, high), (0, 0, 0, 0))
    left = round(5.0 * scale)
    top = round(5.0 * scale)
    right = round(155.0 * scale)
    bottom = round(155.0 * scale)
    card = gradient_image(right - left, bottom - top, BACKGROUND_STOPS)
    card_mask = Image.new("L", card.size, 0)
    ImageDraw.Draw(card_mask).rounded_rectangle(
        (0, 0, card.width - 1, card.height - 1),
        radius=round(33.0 * scale),
        fill=255,
    )
    card.putalpha(card_mask)
    background.alpha_composite(card, (left, top))
    draw_crystals(background, scale, center, protect_inter_tile_gaps=True)
    return downsample(background, size)


def render_adaptive_background(size: int) -> Image.Image:
    high = size * SUPERSAMPLE
    return downsample(gradient_image(high, high, BACKGROUND_STOPS), size)


def render_adaptive_foreground(size: int) -> Image.Image:
    high = size * SUPERSAMPLE
    scale = ADAPTIVE_SCALE_DP_PER_UNIT * (size / 108.0) * SUPERSAMPLE
    canvas = Image.new("RGBA", (high, high), (0, 0, 0, 0))
    draw_crystals(canvas, scale, high / 2.0, protect_inter_tile_gaps=True)
    return downsample(canvas, size)


def adaptive_mask(size: int, kind: str) -> Image.Image:
    mask = Image.new("L", (size, size), 0)
    draw = ImageDraw.Draw(mask)
    if kind == "circle":
        draw.ellipse((0, 0, size - 1, size - 1), fill=255)
    elif kind == "rounded-square":
        draw.rounded_rectangle((0, 0, size - 1, size - 1), radius=round(size * 0.22), fill=255)
    elif kind == "squircle":
        # Superellipse (n=4) mask sampled smoothly around its perimeter.
        import math

        points = []
        radius = size / 2.0
        for index in range(2048):
            angle = 2.0 * math.pi * index / 2048
            cosine, sine = math.cos(angle), math.sin(angle)
            x = radius + radius * (1 if cosine >= 0 else -1) * abs(cosine) ** 0.5
            y = radius + radius * (1 if sine >= 0 else -1) * abs(sine) ** 0.5
            points.append((x, y))
        draw.polygon(points, fill=255)
    else:
        raise ValueError(f"Unsupported mask: {kind}")
    return mask


def save_png(image: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path, format="PNG", optimize=True)


def generate(preview_dir: Path | None) -> None:
    for density, size in {
        "ldpi": 36,
        "mdpi": 48,
        "hdpi": 72,
        "xhdpi": 96,
        "xxhdpi": 144,
        "xxxhdpi": 192,
    }.items():
        folder = RES / f"mipmap-{density}"
        icon = render_legacy(size)
        save_png(icon, folder / "ic_launcher.png")
        save_png(icon, folder / "ic_launcher_round.png")

    adaptive_dir = RES / "drawable-xxxhdpi"
    save_png(render_adaptive_background(432), adaptive_dir / "ic_launcher_background.png")
    save_png(render_adaptive_foreground(432), adaptive_dir / "ic_launcher_foreground.png")

    if preview_dir:
        preview_dir.mkdir(parents=True, exist_ok=True)
        for size in (512, 192, 96, 48):
            save_png(render_legacy(size), preview_dir / f"legacy-{size}.png")
        masks = ["circle", "rounded-square", "squircle"]
        sheet = Image.new("RGBA", (512 * len(masks), 512), (16, 20, 34, 255))
        adaptive = render_adaptive_background(512)
        adaptive.alpha_composite(render_adaptive_foreground(512))
        for index, mask in enumerate(masks):
            masked = adaptive.copy()
            masked.putalpha(adaptive_mask(512, mask))
            save_png(masked, preview_dir / f"adaptive-{mask}.png")
            sheet.alpha_composite(masked, (index * 512, 0))
        save_png(sheet, preview_dir / "adaptive-masks-512.png")
        (preview_dir / "previews.json").write_text(
            json.dumps(
                {
                    "sizes": [512, 192, 96, 48],
                    "mask_order": masks,
                    "source": "tools/generate_launcher_icons.py",
                },
                indent=2,
            )
            + "\n",
            encoding="utf-8",
        )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--preview-dir",
        type=Path,
        help="Also write requested size previews and a 3-mask adaptive preview sheet here.",
    )
    args = parser.parse_args()
    generate(args.preview_dir)


if __name__ == "__main__":
    main()
