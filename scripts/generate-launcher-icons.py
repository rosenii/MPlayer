#!/usr/bin/env python3
"""Renders the launcher icon set from assets/launcher-icon.png.

Source art is a blue rounded square with the white MPlayer mark on a transparent
canvas. The adaptive icon gets a solid background plus a white mark foreground;
legacy densities get the complete art with its own rounded corners.
"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "assets" / "launcher-icon.png"
RES = ROOT / "app" / "src" / "main" / "res"

BLUE = (20, 104, 252)
WHITE = (255, 255, 255)

DENSITIES = {
    "mdpi": 1.0,
    "hdpi": 1.5,
    "xhdpi": 2.0,
    "xxhdpi": 3.0,
    "xxxhdpi": 4.0,
}


def logo_alpha(square: Image.Image) -> Image.Image:
    """Extracts the white mark as a white image with an alpha channel."""
    px = square.load()
    w, h = square.size
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dst = out.load()
    # Project each pixel onto the blue -> white line; the result is the coverage of white.
    base = BLUE
    delta = tuple(c - b for c, b in zip(WHITE, base))
    denom = sum(d * d for d in delta)
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            t = sum((c - base[i]) * delta[i] for i, c in enumerate((r, g, b))) / denom
            t = max(0.0, min(1.0, t)) * (a / 255.0)
            if t > 0.004:
                dst[x, y] = (255, 255, 255, round(t * 255))
    return out


def main() -> None:
    art = Image.open(SOURCE).convert("RGBA")
    square = art.crop(art.getbbox())
    # The scan may be a pixel or two off-square; keep the mark undistorted.
    side = max(square.size)
    normalized = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    normalized.paste(square, ((side - square.width) // 2, (side - square.height) // 2))

    mark = logo_alpha(normalized)

    # The supplied artwork sits slightly low in its blue square. Centre the visible mark (the
    # play triangle including the M cut-out) before deriving any density, so both the legacy and
    # the adaptive icon share the same optical alignment.
    strong_alpha = mark.getchannel("A").point(lambda value: 255 if value > 32 else 0)
    mark_bbox = strong_alpha.getbbox()
    if mark_bbox is not None:
        dx = round(normalized.width / 2 - (mark_bbox[0] + mark_bbox[2]) / 2)
        dy = round(normalized.height / 2 - (mark_bbox[1] + mark_bbox[3]) / 2)
        if dx or dy:
            blue = Image.new("RGBA", normalized.size, BLUE + (255,))
            # Remove the old mark from the backdrop, then draw the centred one.
            clean = normalized.copy()
            clean.paste(blue, (0, 0), mark.getchannel("A").point(lambda value: 255 if value > 0 else 0))
            shifted = Image.new("RGBA", normalized.size, (0, 0, 0, 0))
            shifted.alpha_composite(mark, (dx, dy))
            normalized = Image.alpha_composite(clean, shifted)
            mark = shifted

    for name, scale in DENSITIES.items():
        folder = RES / f"mipmap-{name}"
        folder.mkdir(parents=True, exist_ok=True)

        # Legacy icon: the full art, including its rounded outline.
        legacy_px = round(48 * scale)
        legacy = normalized.resize((legacy_px, legacy_px), Image.LANCZOS)
        legacy.save(folder / "ic_launcher.png")

        # Legacy round icon: same art masked to a circle.
        circle = Image.new("L", (legacy_px, legacy_px), 0)
        ImageDraw.Draw(circle).ellipse((0, 0, legacy_px - 1, legacy_px - 1), fill=255)
        legacy_round = Image.new("RGBA", (legacy_px, legacy_px), (0, 0, 0, 0))
        legacy_round.paste(legacy, (0, 0), circle)
        legacy_round.save(folder / "ic_launcher_round.png")

        # Adaptive foreground: the art is designed on a 72dp visible square, so scale it into
        # that viewport inside the 108dp layer instead of filling the whole layer (which would
        # crop 18dp of padding on every side and make the mark 1.5x too large).
        fg_px = round(108 * scale)
        visible_px = round(72 * scale)
        foreground = Image.new("RGBA", (fg_px, fg_px), (0, 0, 0, 0))
        offset = (fg_px - visible_px) // 2
        foreground.alpha_composite(mark.resize((visible_px, visible_px), Image.LANCZOS), (offset, offset))
        foreground.save(folder / "ic_launcher_foreground.png")

    print("Launcher icons written to", RES)


if __name__ == "__main__":
    main()
