"""
Draws the "Cosmic fox" backgrounds:
  res/drawable/bg_cosmic.png       450x450 still image
  res/drawable/bg_cosmic_anim.gif  300x300, 14 frames: the fox constellation draws itself and
                                   the stars twinkle, then it holds on the last frame.
The GIF plays once when the watch wakes (or on tap), so keep it small: every frame is decoded
into memory (300 x 300 x 4 bytes x 14 frames ≈ 5 MB).

    python3 watchface/tools/make_cosmic_bg.py      (needs Pillow: pip install pillow)
"""
from PIL import Image, ImageDraw, ImageFilter
import math, random, os

# The fox sits behind the clock and complications, so it is a faint watermark: brighter lines,
# glow or nodes made the time unreadable on the watch.

OUT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "res", "drawable")
FOX = [(0.30, 0.52), (0.36, 0.36), (0.44, 0.50), (0.56, 0.50), (0.64, 0.36), (0.70, 0.52),
       (0.62, 0.70), (0.50, 0.82), (0.38, 0.70)]
EYES = [(0.43, 0.62), (0.57, 0.62)]
NOSE = (0.5, 0.72)

def base(S, seed=7):
    random.seed(seed)
    img = Image.new("RGB", (S, S), (5, 4, 16))
    neb = Image.new("RGB", (S, S), (0, 0, 0)); d = ImageDraw.Draw(neb)
    for cx, cy, r, col in [(0.30, 0.30, 0.42, (70, 30, 120)), (0.75, 0.65, 0.40, (30, 25, 95)),
                           (0.62, 0.28, 0.22, (130, 45, 70)), (0.25, 0.78, 0.25, (20, 60, 100))]:
        d.ellipse([(cx - r) * S, (cy - r) * S, (cx + r) * S, (cy + r) * S], fill=col)
    neb = neb.filter(ImageFilter.GaussianBlur(S * 0.12))
    img = Image.blend(img, neb, 0.55)
    stars = [(random.random() * S, random.random() * S, random.choice([1, 1, 1, 1.5, 2, 2.5]) * S / 900,
              random.randint(70, 220), random.random() * math.tau) for _ in range(260)]
    return img, stars

def frame(S, img, stars, progress=1.0, phase=0.0):
    """progress 0..1 = how much of the constellation is drawn; phase = twinkle time."""
    img = img.copy()
    d = ImageDraw.Draw(img, "RGBA")
    for x, y, r, a, ph in stars:
        tw = a * (0.55 + 0.45 * math.sin(phase + ph)) if phase else a
        r = max(r, 0.6)
        d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, int(tw)))
    P = lambda p: (p[0] * S, (p[1] * 0.75 + 0.25) * S)
    pts = [P(p) for p in FOX]
    segs = [(pts[i], pts[(i + 1) % len(pts)]) for i in range(len(pts))] + [(pts[7], P(NOSE))]
    drawn = progress * len(segs)
    w = max(1, round(S / 300))
    glow = Image.new("RGBA", (S, S), (0, 0, 0, 0)); g = ImageDraw.Draw(glow)
    shown = []
    for i, (a, b) in enumerate(segs):
        f = min(1.0, drawn - i)
        if f <= 0: break
        end = (a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f)
        g.line([a, end], fill=(255, 122, 47, 55), width=4 * w)
        shown.append((a, end))
    glow = glow.filter(ImageFilter.GaussianBlur(4 * w))
    img.paste(glow, (0, 0), glow)
    d = ImageDraw.Draw(img, "RGBA")
    for a, end in shown:
        d.line([a, end], fill=(255, 150, 90, 85), width=max(1, round(1.5 * w)))
    nodes = pts + [P(e) for e in EYES] + [P(NOSE)]
    for i, (x, y) in enumerate(nodes):
        if i < len(pts) and i > drawn: continue
        if i >= len(pts) and progress < 1: continue
        r = 6 * w; d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 140, 70, 35))
        r = 2.5 * w; d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 230, 210, 150))
    v = Image.new("L", (S, S), 0); vd = ImageDraw.Draw(v)
    vd.ellipse([S * 0.02, S * 0.02, S * 0.98, S * 0.98], fill=255)
    v = v.filter(ImageFilter.GaussianBlur(S * 0.06))
    return Image.composite(img, Image.new("RGB", (S, S), (0, 0, 0)), v)

# Still image, drawn at 2x and scaled down for smooth edges.
img, stars = base(900)
frame(900, img, stars).resize((450, 450), Image.LANCZOS).save(os.path.join(OUT, "bg_cosmic.png"), optimize=True)

# Animation: 10 frames drawing the fox, then 4 twinkle frames; the last frame is the still look.
S = 300
img, stars = base(S)
frames, durations = [], []
for i in range(10):
    frames.append(frame(S, img, stars, progress=(i + 1) / 10, phase=0.6 * i + 0.01)); durations.append(70)
for i in range(3):
    frames.append(frame(S, img, stars, progress=1, phase=6 + 0.9 * i)); durations.append(110)
frames.append(frame(S, img, stars, progress=1)); durations.append(1000)
pal = [f.quantize(colors=64, method=Image.Quantize.MEDIANCUT) for f in frames]
pal[0].save(os.path.join(OUT, "bg_cosmic_anim.gif"), save_all=True, append_images=pal[1:],
            duration=durations, loop=1, optimize=True, disposal=1)
print("ok")
