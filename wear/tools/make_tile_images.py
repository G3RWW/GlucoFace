"""Renders the tile digit images and tile previews (tiles can't load custom fonts).

    python wear/tools/make_tile_images.py

Writes white glyphs (tinted per glucose colour by the tile) in the Doto dot-matrix font to
wear/src/main/res/drawable-nodpi/tile_d*.png, plus the two tile previews.
"""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "src/main/res/font/ui_dots.ttf")
MONO = os.path.join(ROOT, "src/main/res/font/ui_mono_bold.ttf")
OUT = os.path.join(ROOT, "src/main/res/drawable-nodpi")
os.makedirs(OUT, exist_ok=True)

H = 96  # glyph image height, px
font = ImageFont.truetype(FONT, 110)
GLYPHS = {str(d): f"tile_d{d}" for d in range(10)}
GLYPHS["."] = "tile_ddot"
GLYPHS["-"] = "tile_ddash"

# Common vertical box so every digit lines up.
asc, desc = font.getmetrics()
top = min(font.getbbox(c)[1] for c in "0123456789")
bottom = max(font.getbbox(c)[3] for c in "0123456789")
for ch, name in GLYPHS.items():
    l, _, r, _ = font.getbbox(ch)
    w = max(r - l, 1) + 6
    img = Image.new("RGBA", (w, bottom - top + 6), (0, 0, 0, 0))
    ImageDraw.Draw(img).text((3 - l, 3 - top), ch, font=font, fill=(255, 255, 255, 255))
    # Trim empty sides (Doto is monospaced, so "." would be as wide as a digit), keep a margin.
    ink = img.getchannel("A").getbbox()
    if ink:
        img = img.crop((max(0, ink[0] - 6), 0, min(img.width, ink[2] + 6), img.height))
    scale = H / img.height
    img = img.resize((max(1, round(img.width * scale)), H), Image.LANCZOS)
    img.save(os.path.join(OUT, name + ".png"))
    print(name, img.size)


def preview(name, draw_fn):
    s = 384
    img = Image.new("RGB", (s, s), (0, 0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse((0, 0, s - 1, s - 1), outline=(40, 40, 40), width=2)
    draw_fn(d, s)
    img.save(os.path.join(OUT, name + ".png"))


def glucose_preview(d, s):
    mono = ImageFont.truetype(MONO, 18)
    big = ImageFont.truetype(FONT, 96)
    d.arc((10, 10, s - 10, s - 10), 200, 260, fill=(255, 59, 92), width=8)
    d.arc((10, 10, s - 10, s - 10), 262, 470, fill=(92, 225, 255), width=8)
    d.arc((10, 10, s - 10, s - 10), 112, 160, fill=(255, 212, 59), width=8)
    d.text((s / 2, 110), "XDRIP+ 10:05", font=mono, fill=(187, 153, 181), anchor="mm")
    d.text((s / 2, 180), "7.4", font=big, fill=(92, 225, 255), anchor="mm")
    d.text((s / 2, 245), "+0.2 →", font=mono, fill=(247, 238, 248), anchor="mm")
    d.rectangle((s / 2 - 60, 280, s / 2 + 60, 316), outline=(247, 238, 248), width=3)
    d.text((s / 2, 298), "SYNC", font=mono, fill=(247, 238, 248), anchor="mm")


def actions_preview(d, s):
    mono = ImageFont.truetype(MONO, 18)
    labels = ["SNOOZE", "SYNC", "VIBRATE", "62%"]
    for i, lab in enumerate(labels):
        x = s / 2 + (-72 if i % 2 == 0 else 72)
        y = s / 2 + (-50 if i < 2 else 50)
        d.rectangle((x - 66, y - 40, x + 66, y + 40), outline=(247, 238, 248), width=3)
        d.text((x, y), lab, font=mono, fill=(247, 238, 248), anchor="mm")


preview("tile_preview_glucose", glucose_preview)
preview("tile_preview_actions", actions_preview)
