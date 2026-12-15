"""
Makes the bundled time fonts (watchface/src/main/res/font/time_*.ttf) from full Google Fonts
TTFs (all OFL, licences in watchface/fonts/). Keeps what the face writes in them: the time,
the glucose number and trend arrow, the delta / age line and the date (Latin letters incl.
Lithuanian). Most of these fonts have no arrows, so arrows are drawn here to match each font's
cap height and stroke; the watch then never has to fall back to another font mid-number.

    python3 watchface/tools/subset_fonts.py <folder with digital.ttf, tall.ttf, ...>
"""
import math
import os
import sys

from fontTools import subset
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import TTFont

SRC = sys.argv[1]
OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "res", "font")
TEXT = ("".join(chr(c) for c in range(0x20, 0x7F)) + "°·–—…"
        + "ąčęėįšųūžĄČĘĖĮŠŲŪŽ" + "äöüõéèàçñÄÖÜÉ")
ARROWS = {0x2191: 0, 0x2197: 45, 0x2192: 90, 0x2198: 135, 0x2193: 180}  # angle clockwise from up


def bounds(font, name):
    pen = BoundsPen(font.getGlyphSet())
    font.getGlyphSet()[name].draw(pen)
    return pen.bounds


def add_arrows(font):
    cmap = font.getBestCmap()
    if all(cp in cmap for cp in ARROWS):
        return
    cap = bounds(font, cmap[ord("H")])
    cap_h = cap[3] - cap[1]
    dash = bounds(font, cmap[ord("-")])
    stroke = min(max(dash[3] - dash[1], cap_h * 0.09), cap_h * 0.2)
    advance = round(cap_h * 0.95)
    cx, cy = advance / 2, cap[1] + cap_h / 2
    length, head_w, head_l = cap_h * 0.92, stroke * 3.2, stroke * 2.6
    # Up arrow around (0, 0), one outline.
    up = [(-stroke / 2, -length / 2), (stroke / 2, -length / 2), (stroke / 2, length / 2 - head_l),
          (head_w / 2, length / 2 - head_l), (0, length / 2), (-head_w / 2, length / 2 - head_l),
          (-stroke / 2, length / 2 - head_l)]
    glyf, hmtx = font["glyf"], font["hmtx"]
    for cp, angle in ARROWS.items():
        if cp in cmap:
            continue
        a = math.radians(-angle)
        scale = 0.9 if angle % 90 else 1.0
        pts = [(cx + scale * (x * math.cos(a) - y * math.sin(a)), cy + scale * (x * math.sin(a) + y * math.cos(a))) for x, y in up]
        area = sum(x0 * y1 - x1 * y0 for (x0, y0), (x1, y1) in zip(pts, pts[1:] + pts[:1]))
        if area > 0:  # TrueType outer contours run clockwise
            pts.reverse()
        pen = TTGlyphPen(None)
        pen.moveTo((round(pts[0][0]), round(pts[0][1])))
        for x, y in pts[1:]:
            pen.lineTo((round(x), round(y)))
        pen.closePath()
        name = f"uni{cp:04X}"
        glyf[name] = pen.glyph()
        hmtx[name] = (advance, round(min(x for x, _ in pts)))
        if name not in font.getGlyphOrder():  # newer fontTools add it on assignment
            font.setGlyphOrder(font.getGlyphOrder() + [name])
        for table in font["cmap"].tables:
            if table.isUnicode():
                table.cmap[cp] = name


for file in sorted(os.listdir(SRC)):
    if not file.endswith(".ttf"):
        continue
    font = TTFont(os.path.join(SRC, file))
    add_arrows(font)
    options = subset.Options()
    options.layout_features = ["kern", "liga"]
    options.name_IDs = ["*"]
    options.notdef_outline = True
    subsetter = subset.Subsetter(options)
    subsetter.populate(text=TEXT + "".join(map(chr, ARROWS)))
    subsetter.subset(font)
    dst = os.path.join(OUT, "time_" + file)
    font.save(dst)
    print(f"{dst}: {os.path.getsize(dst)} bytes")
