#!/usr/bin/env python3
"""そら模様 launcher icons: sun behind a cloud with two rain strokes.

All ink stays inside the adaptive-icon safe circle (radius 33 of the
108 canvas, centre 54,54); the script measures the farthest inked
pixel and fails if it leaves the safe radius. Generates adaptive
foreground PNGs, legacy mipmap PNGs and a masked preview.
Run: python3 tools/make-icons.py
"""
import math
import os
import sys

from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
RES = os.path.join(ROOT, "app/src/main/res")
BG = (0xEA, 0xF3, 0xFA, 255)
SUN = (0xF2, 0xA9, 0x3B, 255)
CLOUD = (0x8F, 0xA1, 0xB1, 255)
CLOUD_LIGHT = (0xA9, 0xBA, 0xC8, 255)
RAIN = (0x2E, 0x7F, 0xC2, 255)
SS = 8


def draw_glyph(size):
    """Sun + cloud + rain on transparent ground, 108 canvas coords."""
    img = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    s = size * SS / 108.0

    def pt(x, y):
        # Scale 0.88 about the centre so sun rays and rain strokes
        # stay inside the 33-unit safe radius.
        return ((54 + (x - 54) * 0.88) * s,
                (54 + (y - 54) * 0.88) * s)

    def circle(cx, cy, r, fill):
        d.ellipse([pt(cx - r, cy - r), pt(cx + r, cy + r)], fill=fill)

    # Sun, top-left, partly behind the cloud.
    scx, scy, sr = 41, 40, 10
    for i in range(8):
        a = math.pi * i / 4
        d.line([pt(scx + math.cos(a) * sr * 1.3,
                   scy + math.sin(a) * sr * 1.3),
                pt(scx + math.cos(a) * sr * 1.65,
                   scy + math.sin(a) * sr * 1.65)],
               fill=SUN, width=max(1, round(3.2 * s)))
    circle(scx, scy, sr, SUN)

    # Cloud: three lobes over a flat base.
    circle(44, 62, 11, CLOUD_LIGHT)
    circle(58, 55, 14, CLOUD_LIGHT)
    circle(70, 63, 10, CLOUD_LIGHT)
    d.rectangle([pt(36, 60), pt(78, 72)], fill=CLOUD_LIGHT)

    # Rain strokes.
    for x in (48, 64):
        d.line([pt(x + 3, 78), pt(x - 3, 88)], fill=RAIN,
               width=max(1, round(4 * s)))
    return img.resize((size, size), Image.LANCZOS)


def farthest_ink(img):
    """Farthest inked pixel from centre, in 108-canvas units."""
    alpha = img.split()[3]
    w, h = img.size
    px = alpha.load()
    farthest = 0.0
    for y in range(h):
        for x in range(w):
            if px[x, y] > 16:
                dx = (x + 0.5) / w * 108 - 54
                dy = (y + 0.5) / h * 108 - 54
                farthest = max(farthest, math.hypot(dx, dy))
    return farthest


def main():
    probe = draw_glyph(432)
    farthest = farthest_ink(probe)
    print(f"farthest ink {farthest:.1f} / 33 safe radius")
    if farthest > 32.5:
        print("ERROR: icon ink leaves the adaptive safe circle",
              file=sys.stderr)
        return 1

    for name, px in [("mdpi", 108), ("hdpi", 162), ("xhdpi", 216),
                     ("xxhdpi", 324), ("xxxhdpi", 432)]:
        out = os.path.join(RES, f"drawable-{name}")
        os.makedirs(out, exist_ok=True)
        draw_glyph(px).save(os.path.join(out, "ic_launcher_foreground.png"))

    for name, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96),
                     ("xxhdpi", 144), ("xxxhdpi", 192)]:
        out = os.path.join(RES, f"mipmap-{name}")
        os.makedirs(out, exist_ok=True)
        img = Image.new("RGBA", (px, px), BG)
        img.alpha_composite(draw_glyph(px))
        img.save(os.path.join(out, "ic_launcher.png"))
        mask = Image.new("L", (px * SS, px * SS), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, px * SS, px * SS], fill=255)
        mask = mask.resize((px, px), Image.LANCZOS)
        rnd = Image.new("RGBA", (px, px), (0, 0, 0, 0))
        rnd.paste(img, (0, 0), mask)
        rnd.save(os.path.join(out, "ic_launcher_round.png"))

    # Masked preview: circle + squircle + splash-size circle.
    fg = draw_glyph(432)
    base = Image.new("RGBA", (432, 432), BG)
    base.alpha_composite(fg)
    preview = Image.new("RGBA", (432 * 3 + 48, 432), (0xF7, 0xF8, 0xFA, 255))
    for i, squircle in enumerate([False, True, False]):
        mask = Image.new("L", (432 * SS, 432 * SS), 0)
        md = ImageDraw.Draw(mask)
        if squircle:
            md.rounded_rectangle([0, 0, 432 * SS, 432 * SS],
                                 radius=432 * SS * 0.28, fill=255)
        elif i == 2:
            # Splash masks tighter: centre 66% circle only.
            inset = 432 * SS * 0.17
            md.ellipse([inset, inset, 432 * SS - inset,
                        432 * SS - inset], fill=255)
        else:
            md.ellipse([0, 0, 432 * SS, 432 * SS], fill=255)
        mask = mask.resize((432, 432), Image.LANCZOS)
        tile = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
        tile.paste(base, (0, 0), mask)
        preview.alpha_composite(tile, (i * (432 + 24), 0))
    os.makedirs(os.path.join(ROOT, "preview"), exist_ok=True)
    preview.save(os.path.join(ROOT, "preview/icon-mask-preview.png"))
    print("icons done")
    return 0


if __name__ == "__main__":
    sys.exit(main())
