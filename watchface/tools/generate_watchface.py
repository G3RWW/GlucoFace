"""
Generates watchface/src/main/res/raw/watchface.xml (Watch Face Format).

The XML is repetitive (colour branches, hands, slots), so it is produced from this script.
After editing, regenerate from the project root:

    python3 watchface/tools/generate_watchface.py watchface/src/main/res/raw/watchface.xml

The look (clock, fonts, hands, colours, background, ring, night mode, seconds) is chosen in the
phone app's face builder and reaches the face through the GlucoFace complication (see FIELD
below), so the face has no options of its own in the Customise screen except the complications.
Everything style-dependent is therefore drawn inside the glucose complication slot, which covers
the whole screen and sits at the bottom of the Scene.

WFF rules this layout depends on:
  - ComplicationSlots must sit outside Conditions (max 8 slots)
  - every supported complication type needs a <Complication> block
"""
import math
import re
import sys
out = sys.argv[1]
W = 450
C = W // 2

GLUCOSE_PROVIDER = "com.g3rww.glucoface/com.g3rww.glucoface.complication.GlucoseComplicationService"

# Glide animation for anything that follows the glucose value. WFF animates a Transform only
# when its value changes, i.e. once per reading (~every 5 min) for under a second.
GLIDE = '<Animation interpolation="EASE_OUT" duration="0.8" fps="30" />'

# ---------------------------------------------------------------------------------------------
# Style comes from the phone app's face builder, not from the watch's Customise screen.
# The GlucoFace complication packs it into the RANGED_VALUE min / max (shared/FaceStyle.kt):
#   min = -1 - code1, max = 1000 + code2; each code is a mixed-radix number of option indexes.
# Field order and radixes MUST match FaceStyle.CODE1 / CODE2.
# ---------------------------------------------------------------------------------------------
CODE1 = [("clockStyle", 3), ("handStyle", 9), ("accent", 16), ("glucoseStyle", 3), ("glucoseColors", 6), ("ring", 3)]
CODE2 = [("timeFont", 11), ("nightMode", 5), ("seconds", 2), ("background", 7), ("glucoseFont", 2),
         ("colors", 2),  # colors: set by watch apps 2.8+ that send the colour list (FaceStyle.COLORS_FLAG)
         # 2.9: charging face (0 = on) and the items the face draws itself (FaceStyle.COMP_ITEMS)
         ("noChargingFace", 2), ("itemTL", 5), ("itemTR", 5), ("itemBL", 5), ("itemBR", 5)]
_A = "(-1 - [COMPLICATION.RANGED_VALUE_MIN])"
_B = "([COMPLICATION.RANGED_VALUE_MAX] - 1000)"
FIELD = {}
for _code, _fields in ((_A, CODE1), (_B, CODE2)):
    _div = 1
    for _name, _radix in _fields:
        # digit = floor(code / div) - floor(code / (div * radix)) * radix   (exact for small ints)
        FIELD[_name] = f"(floor({_code} / {_div}) - floor({_code} / {_div * _radix}) * {_radix})"
        _div *= _radix

def is_(field, value):
    return f"{FIELD[field]} == {value}"

def are(**values):
    """Several neighbouring fields of one code tested with one expression (shorter XML)."""
    for code, fields in ((_A, CODE1), (_B, CODE2)):
        names = [n for n, _ in fields]
        if all(n in names for n in values):
            idx = sorted(names.index(n) for n in values)
            assert idx == list(range(idx[0], idx[-1] + 1)), f"{list(values)} are not neighbours"
            lo = 1
            for _, r in fields[:idx[0]]:
                lo *= r
            span, key, mult = 1, 0, 1
            for n, r in fields[idx[0]:idx[-1] + 1]:
                key += values[n] * mult
                mult *= r
            return f"(floor({code} / {lo}) - floor({code} / {lo * mult}) * {mult}) == {key}"
    raise AssertionError(f"{list(values)} are not in one code")

def all_of(*terms):
    return " &amp;&amp; ".join(t for t in terms if t)

# Accent colours (FaceStyle.ACCENTS) and glucose themes: low, in range, high, stale (FaceStyle.GLUCOSE_PALETTES).
ACCENTS = ["#FF4DD0A1", "#FF7FC8FF", "#FFFFC857", "#FFFF7AA2", "#FFB39DFF", "#FFFFFFFF", "#FFE0B0FF",
           "#FFFF7F66", "#FFFFA24D", "#FFFFE66D", "#FFB5F25E", "#FF3EE0C8", "#FF5CC8FF", "#FF8FA2FF", "#FFE28CFF", "#FFE8D3B0"]

def tint(color, white=0.35):
    """A lighter version of a colour (seconds use a light tint of the accent)."""
    r, g, b = (int(color[i:i + 2], 16) for i in (3, 5, 7))
    mix = lambda c: round(c + (255 - c) * white)
    return f"#FF{mix(r):02X}{mix(g):02X}{mix(b):02X}"
GLUCOSE_COLORS = [
    ("#FFFF5C5C", "#FF6EF0A0", "#FFFFC14D", "#FF8C8C8C"),  # classic red / green / amber
    ("#FFFF7A3D", "#FF56B4E9", "#FFF0E442", "#FF8C8C8C"),  # colour-blind friendly (Okabe-Ito based)
    ("#FFFF8FA3", "#FF8EE6C9", "#FFFFD38A", "#FF8C8C8C"),  # soft
    ("#FFFF6B6B", "#FFFFFFFF", "#FFFFD166", "#FF7A7A7A"),  # white in range
    ("#FFB34747", "#FF4F9E72", "#FFB38A3A", "#FF5A5A5A"),  # night, dimmed
    ("#FFFF3B5C", "#FF5CE1FF", "#FFFFD43B", "#FF6E6A8C"),  # cosmic fox: red / cyan / yellow (low and high differ in lightness)
]
NEUTRAL = "#FFE0E0E0"

# Own colours (FaceStyle.palette): the glucose complication sends accent, second, third as its
# RANGED_VALUE colour list (WFF 4). Layers write "@P0".."@P2" as a colour; finish() turns each
# into a white colour with a Transform that picks the list entry. Without the list (watch app
# older than 2.8, colors flag 0) the same layers are drawn in the fixed FALLBACK colours.
PALETTE = "[COMPLICATION.RANGED_VALUE_COLORS]"
PAL_POS = ("0", "0.5", "0.99")
FALLBACK = {"@P0": "#FFE0B0FF", "@P1": "#FFEFD7FF", "@P2": "#FFFFFFFF"}
OWN = f"{FIELD['colors']} == 1"

def own_or_fixed(name, test, make):
    """Two branches: own colours when the list is there, else the fixed fallback colours."""
    return [(f"{name}P", all_of(test, OWN), make("@P0", "@P1", "@P2")),
            (f"{name}F", test, make(FALLBACK["@P0"], FALLBACK["@P1"], FALLBACK["@P2"]))]

def finish(xml_text):
    def repl(m):
        tag, before, token, after, close = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5)
        expr = f"extractColorFromColors({PALETTE}, false, {PAL_POS[int(token[2])]})"
        transform = f'<Transform target="color" value="{expr}" />'
        head = f'<{tag}{before} color="#FFFFFFFF"{after}'
        return f"{head}>{transform}</{tag}>" if close else f"{head}>{transform}"
    return re.sub(r'<(Fill|Stroke|Font)([^<>]*?) color="(@P[012])"([^<>]*?)\s*(/?)>', repl, xml_text)  # icons / progress in the user's own complications (they can't read the style)

def ind(s, n):
    pad = " " * n
    return "\n".join(pad + l if l.strip() else l for l in s.strip("\n").split("\n"))

V = "[COMPLICATION.RANGED_VALUE_VALUE]"
STATES = (("stale", 3, f"{V} &gt; 3"), ("high", 2, f"{V} &gt; 2"), ("low", 0, f"{V} &lt; 1"), ("ok", 1, None))

# Something to draw when no branch applies: fully transparent.
NOTHING = '''<PartDraw x="0" y="0" width="1" height="1">
  <Rectangle x="0" y="0" width="1" height="1">
    <Fill color="#00000000" />
  </Rectangle>
</PartDraw>'''

def flat_condition(name, branches, default=NOTHING, ambient_alpha=None):
    """branches: [(expression name, expression, body)] -> Group with one Condition (first match wins)."""
    exprs = "\n".join(f'<Expression name="{n}">{e}</Expression>' for n, e, _ in branches)
    compares = "\n".join(f'<Compare expression="{n}">\n{ind(body, 2)}\n</Compare>' for n, _, body in branches)
    variant = f'\n  <Variant mode="AMBIENT" target="alpha" value="{ambient_alpha}" />' if ambient_alpha is not None else ""
    return f'''<Group name="{name}" x="0" y="0" width="{W}" height="{W}">{variant}
  <Condition>
    <Expressions>
{ind(exprs, 6)}
    </Expressions>
{ind(compares, 4)}
    <Default>
{ind(default, 6)}
    </Default>
  </Condition>
</Group>'''

def text_part(x, y, w, h, size, color, expr, align="CENTER", weight="BOLD", family="SYNC_TO_DEVICE"):
    weight_attr = f' weight="{weight}"' if family == "SYNC_TO_DEVICE" else ""
    return f'''<PartText x="{x}" y="{y}" width="{w}" height="{h}">
  <Text align="{align}" ellipsis="TRUE">
    <Font family="{family}" size="{size}"{weight_attr} color="{color}">
      <Template>%s<Parameter expression="{expr}" /></Template>
    </Font>
  </Text>
</PartText>'''

# ------------------------------------------------------------------ fonts
# (font family, size for digital, size for analog + digital) in FaceStyle.TIME_FONTS order.
# Sizes differ because the fonts differ in width; all fit between the edge arcs.
# Bundled fonts live in res/font (OFL, made by tools/subset_fonts.py); licences in watchface/fonts/.
TIME_FONTS = [
    ("SYNC_TO_DEVICE", 84, 52),
    ("time_digital", 70, 44),   # Orbitron
    ("time_tall", 104, 64),     # Bebas Neue
    ("time_mono", 76, 48),      # Space Mono
    ("time_rounded", 82, 52),   # Comfortaa
    ("time_dots", 82, 52),      # Doto: dot matrix
    ("time_pixel", 74, 46),     # Silkscreen: pixel
    ("time_brutal", 58, 37),    # Rubik Mono One: heavy, brutalist
    ("time_neon", 68, 43),      # Monoton: neon lines, cosmic retro
    ("time_wide", 62, 39),      # Michroma: wide, space-age
    ("time_hairline", 76, 48),  # Bungee Hairline: ultra thin
]

def font_scale(f, lo=0.0, hi=9.0):
    """How big font f is drawn compared with the system font (from its digital time size)."""
    return min(hi, max(lo, TIME_FONTS[f][1] / TIME_FONTS[0][1]))

def font_used(f):
    """GlucoFace texts (glucose, title, date) use font f: the time font unless set to system."""
    if f == 0:
        return f"({FIELD['glucoseFont']} == 1 || {FIELD['timeFont']} == 0)"
    return all_of(is_("glucoseFont", 0), is_("timeFont", f))

# ------------------------------------------------------------------ background
scrim = f'''<!-- Darken the image so text stays readable -->
<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#73000000" />
  </Rectangle>
</PartDraw>'''
BLACK = f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#FF000000" />
  </Rectangle>
</PartDraw>'''
BACKGROUNDS = [
    (1, f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#FF000000">
      <RadialGradient centerX="{C}" centerY="140" radius="330" colors="#FF1C2B3A #FF000000" positions="0 1" />
    </Fill>
  </Rectangle>
</PartDraw>'''),
    # 2: your photos, picked in the watch face editor (Customise on the watch, or Galaxy
    # Wearable). The photo layer under this slot draws them (photo_layer); here we only darken
    # them so text stays readable.
    (2, scrim),
    # 3: bundled GIF (res/drawable/bg_anim.gif). Plays once on wake / tap, never loops.
    (3, f'''<PartAnimatedImage x="0" y="0" width="{W}" height="{W}">
  <AnimatedImage resource="bg_anim" format="AGIF" />
  <AnimationController play="TAP ON_VISIBLE" />
</PartAnimatedImage>
{scrim}'''),
    (4, f'''<PartImage x="0" y="0" width="{W}" height="{W}">
  <Image resource="bg_cosmic" />
</PartImage>'''),
    # 5: Cosmic fox animated: the constellation draws itself on wake / tap, then holds.
    (5, f'''<PartAnimatedImage x="0" y="0" width="{W}" height="{W}">
  <AnimatedImage resource="bg_cosmic_anim" format="AGIF" />
  <AnimationController play="TAP ON_VISIBLE" />
</PartAnimatedImage>'''),
]
background = "<!-- Background (hidden in always-on: AOD stays black) -->\n" + flat_condition(
    "background", [(f"bg{i}", is_("background", i), body) for i, body in BACKGROUNDS], default=BLACK, ambient_alpha=0)

def date_text(family, size):
    return f'''<PartText x="85" y="52" width="280" height="42">
  <Text align="CENTER">
    <Font family="{family}" size="{size}"{' weight="BOLD"' if family == "SYNC_TO_DEVICE" else ""} color="#FFE0E0E0">
      <Template>%s %s %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /><Parameter expression="[MONTH_S]" /></Template>
    </Font>
  </Text>
</PartText>'''

PLAIN_DATE = date_text("SYNC_TO_DEVICE", 30)
date = "<!-- Day / month, straight from the system clock, in the GlucoFace text font -->\n" + flat_condition("date", [
    (f"date{f}", font_used(f), date_text(fam, round(30 * font_scale(f, 0.8, 1.1)))) for f, (fam, _, _) in enumerate(TIME_FONTS)
], default=PLAIN_DATE, ambient_alpha=170)

# ------------------------------------------------------------------ dial
ORBIT_DOTS = 8  # FaceStyle.HAND_ORBIT_DOTS: draws its own dotted orbits instead of hour markers

def ticks(major, color):
    out = []
    for i in range(12):
        if (i % 3 == 0) != major:
            continue
        w, h = (8, 26) if major else (4, 16)
        out.append(f'''<PartDraw x="0" y="0" width="{W}" height="{W}" angle="{i*30}" pivotX="0.5" pivotY="0.5">
  <RoundRectangle x="{C - w//2}" y="8" width="{w}" height="{h}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    <Fill color="{color}" />
  </RoundRectangle>
</PartDraw>''')
    return "\n".join(out)

DIAL_ON = all_of(f"{FIELD['clockStyle']} != 0", f"{FIELD['handStyle']} != {ORBIT_DOTS}")
dial = "<!-- Hour markers for the analog styles (dimmed in always-on) -->\n" + flat_condition(
    "dialMinor", [("dialMinor", DIAL_ON, ticks(False, "#FFBDBDBD"))], ambient_alpha=110) + "\n" + flat_condition(
    "dial", own_or_fixed("dial", DIAL_ON, lambda a, b, c: ticks(True, a)), ambient_alpha=110)

# ------------------------------------------------------------------ glucose ring
RING_R = 221            # outermost band; hour markers end at radius 217
G_A0, G_SPAN = -50, 100  # top gauge: 10 o'clock .. 2 o'clock through 12

def ring_arc(a0, a1, color, thick=6):
    return f'''<Arc centerX="{C}" centerY="{C}" width="{2 * RING_R}" height="{2 * RING_R}" startAngle="{a0}" endAngle="{a1}">
  <Stroke color="{color}" thickness="{thick}" cap="ROUND" />
</Arc>'''

def gauge(pal, color, stale):
    third = G_SPAN / 3
    track = "\n".join(ring_arc(round(G_A0 + k * third + (2 if k else 0)), round(G_A0 + (k + 1) * third - (2 if k < 2 else 0)), c)
                      for k, c in enumerate((pal[0], pal[1], pal[2])))
    parts = [f'''<Group name="gaugeTrack" x="0" y="0" width="{W}" height="{W}" alpha="70">
  <PartDraw x="0" y="0" width="{W}" height="{W}">
{ind(track, 4)}
  </PartDraw>
</Group>''']
    if not stale:
        parts.append(f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Arc centerX="{C}" centerY="{C}" width="{2 * RING_R}" height="{2 * RING_R}" startAngle="{G_A0}" endAngle="{G_A0}">
    <Transform target="endAngle" value="{G_A0} + {V} / 3 * {G_SPAN}">
      {GLIDE}
    </Transform>
    <Stroke color="{color}" thickness="6" cap="ROUND" />
  </Arc>
</PartDraw>
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{G_A0} + {V} / 3 * {G_SPAN}">
    {GLIDE}
  </Transform>
  <Ellipse x="{C - 8}" y="{C - RING_R - 8}" width="16" height="16">
    <Fill color="#FFFFFFFF" />
    <Stroke color="{color}" thickness="3" />
  </Ellipse>
</PartDraw>''')
    return "\n".join(parts)

def halo(color):
    return f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Ellipse x="{C - RING_R}" y="{C - RING_R}" width="{2 * RING_R}" height="{2 * RING_R}">
    <Stroke color="{color}" thickness="5" />
  </Ellipse>
</PartDraw>'''

ring_branches = []
for ring, rid in (("gauge", 1), ("halo", 2)):
    for t, pal in enumerate(GLUCOSE_COLORS):
        for state, idx, test in STATES:
            body = gauge(pal, pal[idx], state == "stale") if ring == "gauge" else halo(pal[idx])
            ring_branches.append((f"{ring}{t}_{state}", all_of(is_("ring", rid), is_("glucoseColors", t), test), body))
ring_layer = "<!-- Glucose ring: top gauge or halo, in the current glucose colour (hidden in always-on) -->\n" + flat_condition(
    "glucoseRing", ring_branches, ambient_alpha=0)

# ------------------------------------------------------------------ glucose number
GX, GY, GW, GH = 95, 96, 260, 106  # glucose number area

def title_text(y, h, size, x=0, w=260, align="CENTER", family="SYNC_TO_DEVICE"):
    return text_part(x, y, w, h, size, "#FFBDBDBD", "[COMPLICATION.TITLE]", align, "NORMAL", family)

def glucose_text(color, family="SYNC_TO_DEVICE", size=66):
    return text_part(0, 0, 260, 74, size, color, "[COMPLICATION.TEXT]", family=family)

def range_bar(pal):
    return f'''<PartDraw x="40" y="66" width="180" height="6">
  <RoundRectangle x="0" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{pal[0]}" />
  </RoundRectangle>
  <RoundRectangle x="61" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{pal[1]}" />
  </RoundRectangle>
  <RoundRectangle x="122" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{pal[2]}" />
  </RoundRectangle>
</PartDraw>'''

range_marker = f'''<PartDraw x="34" y="63" width="12" height="12">
  <Transform target="x" value="34 + {V} * 60">
    {GLIDE}
  </Transform>
  <Ellipse x="0" y="0" width="12" height="12">
    <Fill color="#FFFFFFFF" />
    <Stroke color="#FF000000" thickness="2" />
  </Ellipse>
</PartDraw>'''

def area(name, body):
    """Condition sized to the glucose area."""
    return body.replace(f'width="{W}" height="{W}">', f'width="{GW}" height="{GH}">', 1)

# Range bar (style "Large + bar"): per colour theme, marker hidden when stale.
bar_branches = []
for t, pal in enumerate(GLUCOSE_COLORS):
    bar_branches.append((f"bar{t}_stale", all_of(is_("glucoseStyle", 1), is_("glucoseColors", t), f"{V} &gt; 3"), range_bar(pal)))
    bar_branches.append((f"bar{t}", all_of(is_("glucoseStyle", 1), is_("glucoseColors", t)), range_bar(pal) + "\n" + range_marker))

# Title ("+0.2 3m"): grey, per font x glucose style.
TITLE_SPOTS = [  # (x, y, w, h, size, align) per glucose style
    (0, 72, 260, 34, 26, "CENTER"), (0, 76, 260, 30, 22, "CENTER"), (160, 30, 100, 36, 22, "START")]
title_branches = []
for f, (fam, _, _) in enumerate(TIME_FONTS):
    k = font_scale(f, 0.8, 1.1)
    for g, (x, y, w, h, size, align) in enumerate(TITLE_SPOTS):
        title_branches.append((f"title{f}_{g}", all_of(font_used(f), is_("glucoseStyle", g)),
                               title_text(y, h, round(size * k), x, w, align, fam)))

# Number: drawn once per font x colour theme x state at the "Large" size; the group around it
# moves and shrinks it for the other glucose styles (1: smaller, 2: compact, left of the title).
num_branches = []
for f, (fam, _, _) in enumerate(TIME_FONTS):
    size = round(66 * font_scale(f, 0.6, 1.12))
    for t, pal in enumerate(GLUCOSE_COLORS):
        for state, idx, test in STATES:
            num_branches.append((f"n{f}_{t}_{state}", all_of(font_used(f), is_("glucoseColors", t), test),
                                 glucose_text(pal[idx], fam, size)))
_g = FIELD["glucoseStyle"]
glucose_layer = f'''<!-- Glucose number and title, in the GlucoFace text font (the time font unless set to system) -->
<Group name="glucose" x="{GX}" y="{GY}" width="{GW}" height="{GH}">
{ind(area("bar", flat_condition("glucoseBar", bar_branches)), 2)}
{ind(area("title", flat_condition("glucoseTitle", title_branches, default=title_text(72, 34, 26))), 2)}
  <Group name="glucoseNumber" x="0" y="0" width="{GW}" height="{GH}" pivotX="0.5" pivotY="0">
    <!-- glucose style 0 / 1 / 2: scale 1 / 0.85 / 0.76, compact moves left and down -->
    <Transform target="scaleX" value="1 - 0.183 * {_g} + 0.031 * {_g} * {_g}" />
    <Transform target="scaleY" value="1 - 0.183 * {_g} + 0.031 * {_g} * {_g}" />
    <Transform target="x" value="-27.5 * {_g} * ({_g} - 1)" />
    <Transform target="y" value="8 * {_g} * ({_g} - 1)" />
{ind(area("number", flat_condition("glucoseNumberInner", num_branches, default=glucose_text(GLUCOSE_COLORS[0][1]))), 4)}
  </Group>
</Group>'''

# ------------------------------------------------------------------ hands
def bar_hand(name, expr, w, length, color, tail=18, outline=False):
    paint = f'<Stroke color="{color}" thickness="3" />' if outline else f'<Fill color="{color}" />'
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <RoundRectangle x="{C - w//2}" y="{C - length}" width="{w}" height="{length + tail}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    {paint}
  </RoundRectangle>
</PartDraw>'''

def lollipop_hand(name, expr, w, length, dot, color):
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <RoundRectangle x="{C - w//2}" y="{C - length + dot}" width="{w}" height="{length - dot + 16}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    <Fill color="{color}" />
  </RoundRectangle>
  <Ellipse x="{C - dot//2}" y="{C - length}" width="{dot}" height="{dot}">
    <Fill color="{color}" />
  </Ellipse>
</PartDraw>'''

def dot_hand(name, expr, dot, step, start, length, color):
    """Dot-matrix hand: a row of round dots (Nothing-style)."""
    dots = "\n".join(
        f'  <Ellipse x="{C - dot//2}" y="{C - r - dot//2}" width="{dot}" height="{dot}">\n    <Fill color="{color}" />\n  </Ellipse>'
        for r in range(start, length + 1, step))
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
{dots}
</PartDraw>'''

def slab_hand(name, expr, w, length, tail, color, window):
    """Brutalist slab: square ends, a black window cut near the tip."""
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <Rectangle x="{C - w//2}" y="{C - length}" width="{w}" height="{length + tail}">
    <Fill color="{color}" />
  </Rectangle>
  <Rectangle x="{C - window//2}" y="{C - length + 8}" width="{window}" height="{window * 2}">
    <Fill color="#FF000000" />
  </Rectangle>
</PartDraw>'''

def comet_hand(name, expr, w, length, head, head_color):
    """Comet: a tail that fades towards the centre, bright head with a soft glow."""
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <RoundRectangle x="{C - w//2}" y="{C - length}" width="{w}" height="{length}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    <Fill color="#FFFFFFFF">
      <LinearGradient startX="{C}" startY="{C - length}" endX="{C}" endY="{C}" colors="#E6FFFFFF #00FFFFFF" positions="0 1" />
    </Fill>
  </RoundRectangle>
  <Ellipse x="{C - head}" y="{C - length - head//2}" width="{head * 2}" height="{head * 2}">
    <Fill color="#33FFFFFF" />
  </Ellipse>
  <Ellipse x="{C - head//2}" y="{C - length}" width="{head}" height="{head}">
    <Fill color="{head_color}" />
  </Ellipse>
</PartDraw>'''

def planet(name, expr, radius, size, color, ring=False):
    extra = (f'\n  <Ellipse x="{C - size}" y="{C - radius - size}" width="{size * 2}" height="{size * 2}">\n    <Stroke color="{color}" thickness="2" />\n  </Ellipse>') if ring else ""
    return f'''<!-- {name} planet -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <Ellipse x="{C - size//2}" y="{C - radius - size//2}" width="{size}" height="{size}">
    <Fill color="{color}" />
  </Ellipse>{extra}
</PartDraw>'''

HOUR = "[HOUR_0_11] * 30 + [MINUTE] * 0.5"
MINUTE = "[MINUTE] * 6"

ORBIT_RING = f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Ellipse x="{C - 112}" y="{C - 112}" width="224" height="224">
    <Stroke color="#40FFFFFF" thickness="2" />
  </Ellipse>
  <Ellipse x="{C - 178}" y="{C - 178}" width="356" height="356">
    <Stroke color="#40FFFFFF" thickness="2" />
  </Ellipse>
</PartDraw>'''

def dot(x, y, size, color):
    return f'  <Ellipse x="{x - size / 2:g}" y="{y - size / 2:g}" width="{size}" height="{size}">\n    <Fill color="{color}" />\n  </Ellipse>'

def dot_ring(radius, count, size, color, big_every=0, big_size=0, big_color=None):
    dots = []
    for i in range(count):
        a = math.radians(i * 360 / count)
        big = big_every and i % big_every == 0
        dots.append(dot(round(C + radius * math.sin(a), 1), round(C - radius * math.cos(a), 1),
                        big_size if big else size, (big_color or color) if big else color))
    return f'<PartDraw x="0" y="0" width="{W}" height="{W}">\n' + "\n".join(dots) + "\n</PartDraw>"

# Orbit · dots: the Orbit idea drawn in dots. 40-dot hour orbit, 60-dot minute orbit (bigger
# dot every 5 minutes), the hour and minute are dot clusters travelling on them.
ORBIT_DOT_RINGS = dot_ring(112, 40, 4, "#4DFFFFFF") + "\n" + dot_ring(178, 60, 4, "#4DFFFFFF", 5, 7, "#80FFFFFF")

def cluster(name, expr, radius, size, gap, color, ring_count):
    """A hexagonal cluster (centre + ring of ring_count dots) on an orbit."""
    pts = [(0.0, 0.0)] + [(gap * math.sin(math.radians(k * 360 / ring_count)), -gap * math.cos(math.radians(k * 360 / ring_count)))
                          for k in range(ring_count)]
    dots = "\n".join(dot(round(C + x, 1), round(C - radius + y, 1), size, color) for x, y in pts)
    return f'''<!-- {name} cluster -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
{dots}
</PartDraw>'''

def centre_grid(color):
    return f'<PartDraw x="0" y="0" width="{W}" height="{W}">\n' + "\n".join(
        dot(C + dx * 7, C + dy * 7, 4, color) for dx in (-1, 0, 1) for dy in (-1, 0, 1)) + "\n</PartDraw>"

def orbit_centre(accent):
    return f'''<PartDraw x="{C - 7}" y="{C - 7}" width="14" height="14">
  <Ellipse x="0" y="0" width="14" height="14">
    <Fill color="{accent}" />
  </Ellipse>
</PartDraw>'''

square_cap = f'''<PartDraw x="{C-12}" y="{C-12}" width="24" height="24">
  <Rectangle x="0" y="0" width="24" height="24">
    <Fill color="#FF000000" />
    <Stroke color="#FFFFFFFF" thickness="3" />
  </Rectangle>
</PartDraw>'''

cap = f'''<PartDraw x="{C-9}" y="{C-9}" width="18" height="18">
  <Ellipse x="0" y="0" width="18" height="18">
    <Fill color="#FFFFFFFF" />
  </Ellipse>
</PartDraw>
<PartDraw x="{C-4}" y="{C-4}" width="8" height="8">
  <Ellipse x="0" y="0" width="8" height="8">
    <Fill color="#FF000000" />
  </Ellipse>
</PartDraw>'''

WHITE = "#FFFFFFFF"
# Hand styles (FaceStyle.HAND_STYLES order), in layers: (decor: hidden in always-on,
# hour hand(third colour), minute hand(accent), cap: on top).
HAND_STYLES = [
    ("", lambda c: bar_hand("Hour", HOUR, 12, 120, c), lambda a: bar_hand("Minute", MINUTE, 8, 180, a), cap),
    ("", lambda c: bar_hand("Hour", HOUR, 6, 115, c, tail=24), lambda a: bar_hand("Minute", MINUTE, 4, 188, a, tail=24), cap),
    ("", lambda c: bar_hand("Hour", HOUR, 16, 118, c, outline=True), lambda a: bar_hand("Minute", MINUTE, 12, 180, a, outline=True), cap),
    ("", lambda c: lollipop_hand("Hour", HOUR, 5, 112, 22, c), lambda a: lollipop_hand("Minute", MINUTE, 4, 182, 18, a), cap),
    ("", lambda c: dot_hand("Hour", HOUR, 12, 18, 24, 114, c), lambda a: dot_hand("Minute", MINUTE, 9, 15, 24, 189, a), ""),
    ("", lambda c: slab_hand("Hour", HOUR, 26, 112, 30, c, 8), lambda a: slab_hand("Minute", MINUTE, 14, 186, 40, a, 4), square_cap),
    ("", lambda c: comet_hand("Hour", HOUR, 10, 112, 18, c), lambda a: comet_hand("Minute", MINUTE, 8, 182, 16, a), ""),
    (ORBIT_RING, lambda c: planet("Hour", HOUR, 112, 22, c),
     lambda a: planet("Minute", MINUTE, 178, 16, a, ring=True) + "\n" + orbit_centre(a), ""),
    (ORBIT_DOT_RINGS, lambda c: cluster("Hour", HOUR, 112, 7, 9, c, 6),
     lambda a: cluster("Minute", MINUTE, 178, 6, 7, a, 4) + "\n" + centre_grid(a), ""),
]
ANALOG = f"{FIELD['clockStyle']} != 0"
hands = "<!-- Analog hands (analog and analog + digital): decor, hour, minute, cap -->\n" + "\n".join([
    flat_condition("handsDecor", [(f"decor{h}", all_of(ANALOG, is_("handStyle", h)), d)
                                  for h, (d, _, _, _) in enumerate(HAND_STYLES) if d], ambient_alpha=0),
    flat_condition("hourHand", [b for h, (_, hr, _, _) in enumerate(HAND_STYLES)
                                for b in own_or_fixed(f"hour{h}", all_of(ANALOG, is_("handStyle", h)), lambda a, b, c, hr=hr: hr(c))]),
    flat_condition("minuteHand", [b for h, (_, _, make, _) in enumerate(HAND_STYLES)
                                  for b in own_or_fixed(f"minute{h}", all_of(ANALOG, is_("handStyle", h)), lambda a, b, c, make=make: make(a))]),
    flat_condition("handCap", [(f"cap{h}", all_of(ANALOG, is_("handStyle", h)), cp)
                               for h, (_, _, _, cp) in enumerate(HAND_STYLES) if cp]),
])

# ------------------------------------------------------------------ digital time
def time_text(y, h, family, size, color):
    """hh:mm drawn as text: 12 or 24 hours as the watch is set. Not DigitalClock/TimeText: its
    Font can't hold the Transform that paints your own colour (strict schema check on the phone,
    phone/sync/FacePhotoBuilder), and a complication can't hold a DigitalClock directly."""
    weight = ' weight="BOLD"' if family == "SYNC_TO_DEVICE" else ""
    def part(hour):
        return f'''<PartText x="0" y="{y}" width="{W}" height="{h}">
  <Text align="CENTER">
    <Font family="{family}" size="{size}"{weight} color="{color}">
      <Template>%s:%s<Parameter expression="{hour}" /><Parameter expression="[MINUTE_Z]" /></Template>
    </Font>
  </Text>
</PartText>'''
    return f'''<Group name="hhmm" x="0" y="0" width="{W}" height="{W}">
  <Condition>
    <Expressions>
      <Expression name="h24">[IS_24_HOUR_MODE]</Expression>
    </Expressions>
    <Compare expression="h24">
{ind(part("[HOUR_0_23_Z]"), 6)}
    </Compare>
    <Default>
{ind(part("[HOUR_1_12_Z]"), 6)}
    </Default>
  </Condition>
</Group>'''

# Default (also used before the first style arrives): digital, system font, mint.
DEFAULT_TIME = time_text(200, 108, "SYNC_TO_DEVICE", 84, ACCENTS[0])
time_layer = "<!-- Digital time: font, in the accent (digital) and font (analog + digital) -->\n" + flat_condition("time", [
    b for f, (fam, big, _) in enumerate(TIME_FONTS)
    for b in own_or_fixed(f"digital{f}", all_of(is_("clockStyle", 0), is_("timeFont", f)),
                          lambda a, b_, c, fam=fam, big=big: time_text(200, 108, fam, big, a))
] + [
    (f"hybrid{f}", all_of(is_("clockStyle", 2), is_("timeFont", f)), time_text(222, 64, fam, small, "#FFE0E0E0"))
    for f, (fam, _, small) in enumerate(TIME_FONTS)
] + [("analogOnly", is_("clockStyle", 1), NOTHING)], default=DEFAULT_TIME)

# ------------------------------------------------------------------ seconds
SECOND = "[SECOND] * 6"

def needle(color, w, length, tail, rounded=True):
    shape = "RoundRectangle" if rounded else "Rectangle"
    corners = f' cornerRadiusX="{w / 2:g}" cornerRadiusY="{w / 2:g}"' if rounded else ""
    return f'''<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{SECOND}" />
  <{shape} x="{C - w / 2:g}" y="{C - length}" width="{w}" height="{length + tail}"{corners}>
    <Fill color="{color}" />
  </{shape}>
</PartDraw>'''

def centre_dot(color, size=10):
    return f'''<PartDraw x="{C - size // 2}" y="{C - size // 2}" width="{size}" height="{size}">
  <Ellipse x="0" y="0" width="{size}" height="{size}">
    <Fill color="{color}" />
  </Ellipse>
</PartDraw>'''

def ring_tip(color, radius, size):
    """Hollow ring near the tip (Outline seconds)."""
    return f'''<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{SECOND}" />
  <Ellipse x="{C - size // 2}" y="{C - radius - size // 2}" width="{size}" height="{size}">
    <Stroke color="{color}" thickness="2" />
  </Ellipse>
</PartDraw>'''

def seconds_trail(color):
    """Orbit · dots seconds: one dot lights up per second on a 60-dot ring, with a fading trail."""
    parts = []
    for back, size, alpha in ((12, 4, 89), (6, 6, 166), (0, 8, 255)):
        parts.append(f'''<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5" alpha="{alpha}">
  <Transform target="angle" value="{SECOND} - {back}" />
{dot(C, C - 202, size, color)}
</PartDraw>''')
    return "\n".join(parts)

# Seconds per hand style (HAND_STYLES order), in the second colour.
SECOND_HANDS = [
    lambda c: needle(c, 3, 195, 30) + "\n" + centre_dot(c),
    lambda c: needle(c, 2, 200, 30) + "\n" + centre_dot(c, 6),
    lambda c: needle(c, 2, 160, 30) + "\n" + ring_tip(c, 176, 16) + "\n" + centre_dot(c, 8),
    lambda c: needle(c, 2, 180, 24) + "\n" + lollipop_hand("Second", SECOND, 2, 200, 14, c).split("\n", 1)[1] + "\n" + centre_dot(c, 8),
    lambda c: dot_hand("Second", SECOND, 5, 12, 24, 198, c),
    lambda c: needle(c, 4, 196, 40, rounded=False) + "\n" + f'''<PartDraw x="{C - 6}" y="{C - 6}" width="12" height="12">
  <Rectangle x="0" y="0" width="12" height="12">
    <Fill color="{c}" />
  </Rectangle>
</PartDraw>''',
    lambda c: comet_hand("Second", SECOND, 4, 196, 10, c),
    lambda c: planet("Second", SECOND, 200, 10, c),
    seconds_trail,
]

def digital_seconds(family, size):
    weight = ' weight="NORMAL"' if family == "SYNC_TO_DEVICE" else ""
    return f'''<DigitalClock x="190" y="292" width="70" height="30">
  <TimeText x="0" y="0" width="70" height="30" format="ss" align="CENTER">
    <Font family="{family}" size="{size}"{weight} color="#FFBDBDBD" />
  </TimeText>
</DigitalClock>'''

SECONDS_RING = dot_ring(202, 60, 3, "#33FFFFFF")  # Orbit · dots: the ring the lit second dot runs on
seconds = "<!-- Seconds (off by default: a redraw every second costs battery) -->\n" + flat_condition("secondsRing", [
    ("secondsRing", all_of(is_("seconds", 1), ANALOG, is_("handStyle", ORBIT_DOTS)), SECONDS_RING)], ambient_alpha=0) + "\n" + flat_condition("seconds", [
    (f"digitalSeconds{f}", all_of(is_("seconds", 1), is_("clockStyle", 0), is_("timeFont", f)),
     digital_seconds(fam, round(24 * font_scale(f, 0.75, 1.15)))) for f, (fam, _, _) in enumerate(TIME_FONTS)
] + [
    b for h, make in enumerate(SECOND_HANDS)
    for b in own_or_fixed(f"sec{h}", all_of(is_("seconds", 1), ANALOG, is_("handStyle", h)), lambda a, b_, c, make=make: make(b_))
], ambient_alpha=0)

# ------------------------------------------------------------------ night mode
NIGHT_HOURS = [(1, 22, 7), (2, 23, 6), (3, 21, 6)]
veil = f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#A6000000" />
  </Rectangle>
</PartDraw>'''
night = "<!-- Night mode: dark veil between the chosen hours (always-on is dim already) -->\n" + flat_condition("night", [
    (f"night{i}", all_of(is_("nightMode", i), f"([HOUR_0_23] &gt;= {a} || [HOUR_0_23] &lt; {b})"), veil) for i, a, b in NIGHT_HOURS
] + [("nightAlways", is_("nightMode", 4), veil)], ambient_alpha=0)

# ------------------------------------------------------------------ face-drawn items
# Design "Complications in GlucoFace style": battery, steps, heart rate and weather drawn by the
# face itself, in the GlucoFace text font and accent, at the spots of slots 6 / 7 (upper sides)
# and 1 / 2 (lower). Item 0 leaves the spot to the slot's own app complication. Uses only data
# the watch already has (no extra sensor work).
ITEM_SPOTS = [  # (field, x, y, w, h)
    ("itemTL", 24, 136, 70, 58), ("itemTR", 356, 136, 70, 58),
    ("itemBL", 100, 304, 120, 64), ("itemBR", 230, 304, 120, 64),
]
DOT_ICONS = {  # 5 x 5 dot matrix, like the phone app's icons
    1: ["..XX.", ".XX..", "XXXXX", "..XX.", ".XX.."],   # battery: bolt
    2: ["XX...", "XX.XX", ".X.XX", "...X.", "....."],   # steps: two feet
    3: [".X.X.", "XXXXX", "XXXXX", ".XXX.", "..X.."],   # heart
    4: [".....", ".XX..", "XXXX.", "XXXXX", "....."],   # weather: cloud
}
ITEM_TEXT = {1: "[BATTERY_PERCENT]", 2: "[STEP_COUNT]", 3: "[HEART_RATE]", 4: "[WEATHER.TEMPERATURE]"}
ITEM_SUFFIX = {1: "%", 2: "", 3: "", 4: "°"}
ITEM_BAR = {1: "[BATTERY_PERCENT]", 2: "clamp([STEP_PERCENT], 0, 100)"}
TEXT_LIGHT = "#FFF7EEF8"

def dot_icon(item, x, y, color, dot=3, step=4):
    out = []
    for r, line in enumerate(DOT_ICONS[item]):
        for c, ch in enumerate(line):
            if ch == "X":
                out.append(f'  <Ellipse x="{x + c * step}" y="{y + r * step}" width="{dot}" height="{dot}">\n    <Fill color="{color}" />\n  </Ellipse>')
    return "\n".join(out)

def item_icon(item, w, h, color):
    """Dot icon on top, plus a progress bar at the bottom for battery and steps."""
    body = dot_icon(item, (w - 19) // 2, 0, color)
    if item in ITEM_BAR:
        bw = min(76, w - 16)
        bx = (w - bw) // 2
        body += (f'\n  <Rectangle x="{bx}" y="{h - 6}" width="{bw}" height="5">\n    <Fill color="#FF2A1238" />\n  </Rectangle>'
                 f'\n  <Rectangle x="{bx}" y="{h - 6}" width="{bw}" height="5">'
                 f'\n    <Transform target="width" value="{ITEM_BAR[item]} / 100 * {bw}" />'
                 f'\n    <Fill color="{color}" />\n  </Rectangle>')
    return f'<PartDraw x="0" y="0" width="{w}" height="{h}">\n{body}\n</PartDraw>'

def fixed_text(x, y, w, h, size, color, template, params=(), family="SYNC_TO_DEVICE", weight="BOLD"):
    weight_attr = f' weight="{weight}"' if family == "SYNC_TO_DEVICE" else ""
    p = "".join(f'<Parameter expression="{e}" />' for e in params)
    return (f'<PartText x="{x}" y="{y}" width="{w}" height="{h}">\n  <Text align="CENTER" ellipsis="TRUE">\n'
            f'    <Font family="{family}" size="{size}"{weight_attr} color="{color}">\n'
            f'      <Template>{template}{p}</Template>\n    </Font>\n  </Text>\n</PartText>')

def item_value(item, w, h, family, size, color):
    return fixed_text(0, 20, w, h - 26, size, color, "%s" + ITEM_SUFFIX[item], [ITEM_TEXT[item]], family)

def spot_condition(name, x, y, w, h, branches, ambient_alpha):
    g = flat_condition(name, branches, ambient_alpha=ambient_alpha)
    return g.replace(f'x="0" y="0" width="{W}" height="{W}">', f'x="{x}" y="{y}" width="{w}" height="{h}">', 1)

item_layers = []
for field, x, y, w, h in ITEM_SPOTS:
    icons = []
    for item in DOT_ICONS:
        icons += own_or_fixed(f"{field}Icon{item}", is_(field, item), lambda a, b, c, item=item: item_icon(item, w, h, a))
    texts = [(f"{field}NoWeather", all_of(is_(field, 4), "![WEATHER.IS_AVAILABLE]"), f'<PartDraw x="0" y="0" width="{w}" height="{h}">\n  <Rectangle x="{w // 2 - 12}" y="{20 + (h - 26) // 2 - 2}" width="24" height="4">\n    <Fill color="{TEXT_LIGHT}" />\n  </Rectangle>\n</PartDraw>')]  # no weather yet: a dash
    for item in ITEM_TEXT:
        for f, (fam, _, _) in enumerate(TIME_FONTS):
            size = round((24 if w < 100 else 27) * font_scale(f, 0.7, 1.05))
            test = all_of(is_(field, item), font_used(f))
            # Values in light text; the dot icon (and the bar) carry the accent.
            texts.append((f"{field}T{item}f{f}", test, item_value(item, w, h, fam, size, TEXT_LIGHT)))
    item_layers.append(spot_condition(f"{field}Icon", x, y, w, h, icons, 150))
    item_layers.append(spot_condition(f"{field}Text", x, y, w, h, texts, 170))
items = "<!-- Items the face draws itself (battery, steps, heart rate, weather), dimmed in always-on -->\n" + "\n".join(item_layers)

# ------------------------------------------------------------------ charging face
# Design W2Charging: while the watch charges, a ring of dots fills with the battery, a dot runs
# round it (interactive only), time and glucose stay big. Covers the face (and the items) with
# black; your own app complications still draw on top. Off with FaceStyle.chargingFace.
CHG = all_of("[BATTERY_CHARGING_STATUS]", is_("noChargingFace", 0))
CHG_R = 208
CHG_DASH = f'dashIntervals="0.01 {2 * math.pi * CHG_R / 60:.2f}"'

def chg_arc(color, fill=False):
    t = '\n    <Transform target="endAngle" value="[BATTERY_PERCENT] * 3.6" />' if fill else ""
    return (f'<PartDraw x="0" y="0" width="{W}" height="{W}">\n'
            f'  <Arc centerX="{C}" centerY="{C}" width="{2 * CHG_R}" height="{2 * CHG_R}" startAngle="0" endAngle="360">{t}\n'
            f'    <Stroke color="{color}" thickness="10" cap="ROUND" {CHG_DASH} />\n  </Arc>\n</PartDraw>')

chg_base = "\n".join([
    BLACK,
    chg_arc("#FF2A1238"),
    fixed_text(85, 92, 280, 30, 22, "#FFBB99B5", "%s %s %s", ["[DAY_OF_WEEK_S]", "[DAY]", "[MONTH_S]"]),
    fixed_text(75, 274, 300, 28, 20, TEXT_LIGHT, "%s", ["[COMPLICATION.TITLE]"], weight="NORMAL"),
    f'<PartDraw x="0" y="0" width="{W}" height="{W}">\n{dot_icon(1, 166, 334, "#FFE0B0FF")}\n</PartDraw>',
    fixed_text(188, 326, 100, 34, 24, TEXT_LIGHT, "%s%%".replace("%%", "%"), ["[BATTERY_PERCENT]"]),
])
chg_glucose = []
for t, pal in enumerate(GLUCOSE_COLORS):
    for state, idx, test in STATES:
        chg_glucose.append((f"chg{t}_{state}", all_of(CHG, is_("glucoseColors", t), test),
                            fixed_text(75, 214, 300, 58, 48, pal[idx], "%s", ["[COMPLICATION.TEXT]"], "time_dots")))
chg_dot = (f'<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">\n'
           f'  <Transform target="angle" value="([SECOND_MILLISECOND] % 3) * 120" />\n'
           f'  <Ellipse x="{C - 9}" y="{C - CHG_R - 9}" width="18" height="18">\n    <Fill color="{TEXT_LIGHT}" />\n  </Ellipse>\n</PartDraw>')
charging = "<!-- Charging face (design W2Charging) -->\n" + "\n".join([
    flat_condition("chargeBase", [("chgBase", CHG, chg_base)]),
    flat_condition("chargeAccent", own_or_fixed("chgAccent", CHG, lambda a, b, c: chg_arc(a, fill=True) + "\n" + time_text(122, 96, "time_dots", 92, a))),
    flat_condition("chargeGlucose", chg_glucose),
    flat_condition("chargeDot", [("chgDot", CHG, chg_dot)], ambient_alpha=0),
])

# ------------------------------------------------------------------ photo layer
# Two ways to a photo, both through WFF's own Photos element:
# - photos picked in the watch face editor (PhotosConfiguration "bgPhotos"), and
# - when none are picked, its default image bg_photo: the phone app swaps your photo into that
#   resource of the face APK, re-signs and validates it on the phone, and pushes it (2.8.6+;
#   phone/sync/FacePhotoBuilder.kt). bg_photo is 449x449 so the build can find it in the APK.
# 2.6-2.8.4 sent the photo through a complication instead; Samsung's watch never drew it.
# This layer sits under the main slot, whose other backgrounds are opaque and cover it; with
# "My photo" the main slot only darkens it.
photo_layer = f'''<!-- Background photo: from the editor, else the one baked in by the phone app (shown with the "My photo" background) -->
<Group name="photos" x="0" y="0" width="{W}" height="{W}">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <PartImage x="0" y="0" width="{W}" height="{W}">
    <Photos source="[CONFIGURATION.bgPhotos]" defaultImageResource="bg_photo" change="TAP ON_VISIBLE" changeAfterEvery="3" />
  </PartImage>
</Group>'''

# ------------------------------------------------------------------ main slot
main_slot = f'''<!--
  Main slot: the GlucoFace complication drives the whole face. It sends RANGED_VALUE where
    value = glucose zone on a fixed 0..4 scale (shared/GlucoseZone.kt):
            < 1 low, 1..2 in range, > 2 high, > 3 stale (no reading for 11+ min)
    TEXT = "7.4↗", TITLE = "+0.2 3m" (the age ticks on its own)
    min / max = the look chosen in the phone app's face builder (shared/FaceStyle.kt)
    colour list = accent, second, third colour (FaceStyle.palette, needs WFF 4)
  It covers the whole screen and sits at the bottom of the Scene; your other complications
  draw on top. Its BoundingBox must be the whole screen too: Samsung's renderer clips a slot's
  drawing to its BoundingBox, so a box around the glucose number alone left only that box
  visible (no background, date or clock). Taps outside the other slots therefore open GlucoFace.
-->
<ComplicationSlot slotId="0" x="0" y="0" width="{W}" height="{W}" supportedTypes="RANGED_VALUE SHORT_TEXT" isCustomizable="TRUE">
  <DefaultProviderPolicy defaultSystemProvider="EMPTY" defaultSystemProviderType="SHORT_TEXT" primaryProvider="{GLUCOSE_PROVIDER}" primaryProviderType="RANGED_VALUE" />
  <BoundingBox x="0" y="0" width="{W}" height="{W}" />
  <Complication type="RANGED_VALUE">
{ind(background, 4)}
{ind(date, 4)}
{ind(dial, 4)}
{ind(ring_layer, 4)}
{ind(glucose_layer, 4)}
{ind(time_layer, 4)}
{ind(hands, 4)}
{ind(seconds, 4)}
{ind(items, 4)}
{ind(charging, 4)}
{ind(night, 4)}
  </Complication>
  <!-- Another provider in this slot (e.g. xDrip+'s complication): plain default look -->
  <Complication type="SHORT_TEXT">
{ind(PLAIN_DATE, 4)}
    <Group name="glucoseText" x="{GX}" y="{GY}" width="{GW}" height="{GH}">
{ind(glucose_text("#FFFFFFFF"), 6)}
{ind(title_text(72, 34, 26), 6)}
    </Group>
{ind(DEFAULT_TIME, 4)}
  </Complication>
</ComplicationSlot>'''

# ------------------------------------------------------------------ your complications
def small_slot(slot_id, x, provider, ptype):
    return f'''<ComplicationSlot slotId="{slot_id}" x="{x}" y="304" width="120" height="64" supportedTypes="SHORT_TEXT RANGED_VALUE" isCustomizable="TRUE">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <DefaultProviderPolicy defaultSystemProvider="{provider}" defaultSystemProviderType="{ptype}" />
  <BoundingBox x="0" y="0" width="120" height="64" />
  <Complication type="SHORT_TEXT">
    <PartImage x="48" y="2" width="24" height="24" tintColor="{NEUTRAL}">
      <Image resource="[COMPLICATION.MONOCHROMATIC_IMAGE]" />
    </PartImage>
    <PartText x="0" y="26" width="120" height="36">
      <Text align="CENTER" ellipsis="TRUE">
        <Font family="SYNC_TO_DEVICE" size="28" weight="BOLD" color="#FFFFFFFF">
          <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>
        </Font>
      </Text>
    </PartText>
  </Complication>
  <Complication type="RANGED_VALUE">
    <PartImage x="48" y="0" width="22" height="22" tintColor="{NEUTRAL}">
      <Image resource="[COMPLICATION.MONOCHROMATIC_IMAGE]" />
    </PartImage>
    <PartText x="0" y="20" width="120" height="34">
      <Text align="CENTER" ellipsis="TRUE">
        <Font family="SYNC_TO_DEVICE" size="27" weight="BOLD" color="#FFFFFFFF">
          <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>
        </Font>
      </Text>
    </PartText>
    <!-- Progress bar: track + fill whose width follows the value -->
    <PartDraw x="20" y="56" width="80" height="6">
      <RoundRectangle x="0" y="0" width="80" height="6" cornerRadiusX="3" cornerRadiusY="3">
        <Fill color="#FF3A3A3A" />
      </RoundRectangle>
      <RoundRectangle x="0" y="0" width="80" height="6" cornerRadiusX="3" cornerRadiusY="3">
        <Transform target="width" value="([COMPLICATION.RANGED_VALUE_VALUE] - [COMPLICATION.RANGED_VALUE_MIN]) / ([COMPLICATION.RANGED_VALUE_MAX] - [COMPLICATION.RANGED_VALUE_MIN]) * 80" />
        <Fill color="{NEUTRAL}" />
      </RoundRectangle>
    </PartDraw>
  </Complication>
</ComplicationSlot>'''

calendar_slot = '''<ComplicationSlot slotId="3" x="90" y="370" width="270" height="44" supportedTypes="LONG_TEXT SHORT_TEXT" isCustomizable="TRUE">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <DefaultProviderPolicy defaultSystemProvider="NEXT_EVENT" defaultSystemProviderType="LONG_TEXT" />
  <BoundingBox x="0" y="0" width="270" height="44" />
  <Complication type="LONG_TEXT">
    <PartText x="0" y="0" width="270" height="44">
      <Text align="CENTER" ellipsis="TRUE">
        <Font family="SYNC_TO_DEVICE" size="24" weight="NORMAL" color="#FFE0E0E0">
          <Template>%s %s<Parameter expression="[COMPLICATION.TITLE]" /><Parameter expression="[COMPLICATION.TEXT]" /></Template>
        </Font>
      </Text>
    </PartText>
  </Complication>
  <Complication type="SHORT_TEXT">
    <PartText x="0" y="0" width="270" height="44">
      <Text align="CENTER" ellipsis="TRUE">
        <Font family="SYNC_TO_DEVICE" size="24" weight="NORMAL" color="#FFE0E0E0">
          <Template>%s %s<Parameter expression="[COMPLICATION.TITLE]" /><Parameter expression="[COMPLICATION.TEXT]" /></Template>
        </Font>
      </Text>
    </PartText>
  </Complication>
</ComplicationSlot>'''

def arc_slot(slot_id, side):
    """
    Edge complication that follows the bezel (like Samsung's own faces): readable curved text
    plus, for ranged values (battery, steps goal...), a thin progress band along the edge.
    side = "left" (centred on 9 o'clock) or "right" (3 o'clock). Empty until the user picks a
    data source. Angles: 0 = 12 o'clock, clockwise.
    """
    # Lower part of each side: the upper sides hold the weather / heart-rate slots
    centre = 252 if side == "left" else 108
    span = 46                       # degrees covered by text and band
    a0, a1 = centre - span // 2, centre + span // 2
    r_out, r_in = 224, 168
    pts = [(C + r * math.sin(math.radians(a)), C - r * math.cos(math.radians(a)))
           for r in (r_in, r_out) for a in range(a0, a1 + 1, 5)]
    bx0, by0 = int(min(p[0] for p in pts)), int(min(p[1] for p in pts))
    bx1, by1 = int(max(p[0] for p in pts)) + 1, int(max(p[1] for p in pts)) + 1
    band = f'''<!-- Dark band behind the text so it stays readable over photos / hour markers -->
<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Arc centerX="{C}" centerY="{C}" width="{2 * 196}" height="{2 * 196}" startAngle="{a0 - 3}" endAngle="{a1 + 3}">
    <Stroke color="#8C000000" thickness="50" cap="ROUND" />
  </Arc>
</PartDraw>'''
    def curved_text(template, params, size=26, color="#FFFFFFFF"):
        p = "".join(f'<Parameter expression="{e}" />' for e in params)
        return f'''<PartText x="0" y="0" width="{W}" height="{W}">
  <TextCircular centerX="{C}" centerY="{C}" width="{2 * 186}" height="{2 * 186}" startAngle="{a0}" endAngle="{a1}" align="CENTER" direction="CLOCKWISE" ellipsis="TRUE">
    <Font family="SYNC_TO_DEVICE" size="{size}" weight="BOLD" color="{color}">
      <Template>{template}{p}</Template>
    </Font>
  </TextCircular>
</PartText>'''
    frac = f"({V} - [COMPLICATION.RANGED_VALUE_MIN]) / ([COMPLICATION.RANGED_VALUE_MAX] - [COMPLICATION.RANGED_VALUE_MIN])"
    progress = f'''<!-- Progress band along the bezel -->
<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Arc centerX="{C}" centerY="{C}" width="{2 * 214}" height="{2 * 214}" startAngle="{a0}" endAngle="{a1}">
    <Stroke color="#40FFFFFF" thickness="7" cap="ROUND" />
  </Arc>
  <Arc centerX="{C}" centerY="{C}" width="{2 * 214}" height="{2 * 214}" startAngle="{a0}" endAngle="{a1}">
    <Transform target="endAngle" value="{a0} + {frac} * {span}" />
    <Stroke color="{NEUTRAL}" thickness="7" cap="ROUND" />
  </Arc>
</PartDraw>'''
    return f'''<ComplicationSlot slotId="{slot_id}" x="0" y="0" width="{W}" height="{W}" supportedTypes="SHORT_TEXT RANGED_VALUE" isCustomizable="TRUE">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <DefaultProviderPolicy defaultSystemProvider="EMPTY" defaultSystemProviderType="SHORT_TEXT" />
  <BoundingBox x="{bx0}" y="{by0}" width="{bx1 - bx0}" height="{by1 - by0}" />
  <Complication type="SHORT_TEXT">
{ind(band, 4)}
{ind(curved_text("%s %s", ["[COMPLICATION.TEXT]", "[COMPLICATION.TITLE]"]), 4)}
  </Complication>
  <Complication type="RANGED_VALUE">
{ind(band, 4)}
{ind(progress, 4)}
{ind(curved_text("%s %s", ["[COMPLICATION.TEXT]", "[COMPLICATION.TITLE]"]), 4)}
  </Complication>
</ComplicationSlot>'''

def compact_slot(slot_id, x, provider, ptype):
    """Small icon + value slot at the upper sides (10 and 2 o'clock): weather, heart rate."""
    w, h = 70, 58
    def body(t):
        return f'''  <Complication type="{t}">
    <PartImage x="{(w - 22) // 2}" y="0" width="22" height="22" tintColor="{NEUTRAL}">
      <Image resource="[COMPLICATION.MONOCHROMATIC_IMAGE]" />
    </PartImage>
    <PartText x="0" y="22" width="{w}" height="34">
      <Text align="CENTER" ellipsis="TRUE">
        <Font family="SYNC_TO_DEVICE" size="24" weight="BOLD" color="#FFFFFFFF">
          <Template>%s<Parameter expression="[COMPLICATION.TEXT]" /></Template>
        </Font>
      </Text>
    </PartText>
  </Complication>'''
    policy = (f'defaultSystemProvider="{provider}" defaultSystemProviderType="{ptype}"')
    return f'''<ComplicationSlot slotId="{slot_id}" x="{x}" y="136" width="{w}" height="{h}" supportedTypes="SHORT_TEXT RANGED_VALUE" isCustomizable="TRUE">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <DefaultProviderPolicy {policy} />
  <BoundingBox x="0" y="0" width="{w}" height="{h}" />
{body("SHORT_TEXT")}
{body("RANGED_VALUE")}
</ComplicationSlot>'''

extras = f'''<!--
  Your complications: battery, steps, next calendar event, weather (top left, pick your weather
  app in Customise: Wear OS has no built-in weather default), heart rate (top right), plus two
  a curved edge slot. Change or hide each one in Customise on the watch (tap the slot -> "Empty").
  Hidden in always-on.
-->
{small_slot(1, 100, "WATCH_BATTERY", "RANGED_VALUE")}
{small_slot(2, 230, "STEP_COUNT", "SHORT_TEXT")}
{calendar_slot}
<!-- Edge arcs on the lower left / right: empty by default -->
{arc_slot(4, "left")}
{arc_slot(5, "right")}
<!-- Upper sides: weather and heart rate -->
{compact_slot(6, 24, "EMPTY", "SHORT_TEXT")}
{compact_slot(7, 356, "HEART_RATE", "SHORT_TEXT")}'''

xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!--
  GlucoFace - Watch Face Format (WFF) v4 (Wear OS 6: colours computed from data).
  The whole face is declarative: the system renders it, no app code runs on the watch
  to draw it. That is the most battery-efficient kind of watch face on Wear OS, and the
  only kind Wear OS 6 / Galaxy Watch8 installs.

  Generated by watchface/tools/generate_watchface.py - edit that script and regenerate.
  The look is set in the phone app (Watch face builder) and arrives with the glucose data.

  Slots:  0 glucose + whole look (GlucoFace app, full screen)   1 battery   2 steps
          3 next calendar event   4 / 5 left / right edge arcs (empty)
          6 top left (weather, you pick the app)   7 top right (heart rate)
  Background photo: picked in the watch face editor (PhotosConfiguration "bgPhotos"), else bg_photo (set by the phone app).
  Inside slot 0 (2.9): the corner items the face draws itself (battery / steps / heart / weather,
  style digits itemTL..itemBR) and the charging face ([BATTERY_CHARGING_STATUS], unless
  noChargingFace). Digital time is PartText, not DigitalClock: a TimeText Font can't hold the
  colour Transform, and the phone's validator (strict XSD 1.1) rejects it.
-->
<WatchFace width="{W}" height="{W}">
  <Metadata key="CLOCK_TYPE" value="DIGITAL" />
  <Metadata key="PREVIEW_TIME" value="10:08:32" />

  <UserConfigurations>
    <PhotosConfiguration id="bgPhotos" configType="MULTIPLE" />
  </UserConfigurations>

  <Scene backgroundColor="#FF000000">
{ind(photo_layer, 4)}

{ind(main_slot, 4)}

{ind(extras, 4)}
  </Scene>
</WatchFace>
'''
xml = finish(xml)
assert "@P" not in xml, "a palette colour token was not resolved"

# Sanity checks for rules the watch enforces at load time (a violation makes the face
# impossible to select: "Failed to add favorite").
import xml.etree.ElementTree as ET
_root = ET.fromstring(xml.encode("utf-8"))
_slots = list(_root.iter("ComplicationSlot"))
assert len(_slots) <= 8, f"WFF allows at most 8 complication slots, found {len(_slots)}"
for _slot in _slots:
    _supported = _slot.get("supportedTypes").split()
    _policy = _slot.find("DefaultProviderPolicy")
    for _attr in ("defaultSystemProviderType", "primaryProviderType", "secondaryProviderType"):
        _type = _policy.get(_attr) if _policy is not None else None
        assert _type is None or _type in _supported, (
            f"Slot {_slot.get('slotId')}: {_attr}={_type} must be one of supportedTypes {_supported}")
    _rendered = {c.get("type") for c in _slot.findall("Complication")}
    assert set(_supported) <= _rendered, (
        f"Slot {_slot.get('slotId')}: every supported type needs a <Complication> ({set(_supported) - _rendered} missing)")
for _cond in _root.iter("Condition"):
    _names = {e.get("name") for e in _cond.iter("Expression")}
    for _cmp in _cond.findall("Compare"):
        assert _cmp.get("expression") in _names, f"Compare uses undefined expression {_cmp.get('expression')}"
# The style comes from the phone; the only editor setting is the background photos.
assert set(re.findall(r"\[CONFIGURATION\.(\w+)\]", xml)) <= {"bgPhotos"}, "only the photos setting may be a user configuration"
assert len(list(_root.iter("PhotosConfiguration"))) == 1 and not list(_root.iter("ListConfiguration")), "one PhotosConfiguration, nothing else"
assert "[COMPLICATION." not in xml.split("<Scene")[0], "complication data used outside a slot"

# Half indentation: the file is big (many branches) and only machines read it.
xml = "\n".join(" " * ((len(l) - len(l.lstrip(" "))) // 2) + l.lstrip(" ") for l in xml.split("\n"))
open(out, "w").write(xml)
