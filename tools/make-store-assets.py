#!/usr/bin/env python3
"""Playストア掲載用アセット生成（アイコン512 + フィーチャーグラフィック）。

ランチャーアイコンの描画（tools/make-icons.py の draw_glyph）を再利用する。
スクリーンショットは実画面が必要なためここでは作らない。
生成物: preview/store-assets/{icon-512,feature-graphic}.png
Run: python3 tools/make-store-assets.py
"""
import importlib.util
import os

from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
OUT = os.path.join(ROOT, "preview", "store-assets")
BOLD = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
REGULAR = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
INK = (0x2B, 0x3A, 0x47, 255)
SUB = (0x5A, 0x6B, 0x7A, 255)

spec = importlib.util.spec_from_file_location(
    "make_icons", os.path.join(ROOT, "tools", "make-icons.py"))
make_icons = importlib.util.module_from_spec(spec)
spec.loader.exec_module(make_icons)


def main():
    os.makedirs(OUT, exist_ok=True)

    # アイコン 512x512（背景色全面＋グリフ。Play側で角丸マスクされる）
    icon = Image.new("RGBA", (512, 512), make_icons.BG)
    icon.alpha_composite(make_icons.draw_glyph(512))
    icon.convert("RGB").save(os.path.join(OUT, "icon-512.png"))

    # フィーチャーグラフィック 1024x500
    fg = Image.new("RGBA", (1024, 500), make_icons.BG)
    glyph = make_icons.draw_glyph(440)
    fg.alpha_composite(glyph, (40, 30))
    d = ImageDraw.Draw(fg)
    title_font = ImageFont.truetype(BOLD, 120)
    sub_font = ImageFont.truetype(REGULAR, 34)
    d.text((490, 130), "そら模様", font=title_font, fill=INK)
    d.text((494, 302), "天気・雨雲レーダー・防災情報", font=sub_font, fill=SUB)
    fg.convert("RGB").save(os.path.join(OUT, "feature-graphic.png"))

    print("store assets done:", OUT)


if __name__ == "__main__":
    main()
