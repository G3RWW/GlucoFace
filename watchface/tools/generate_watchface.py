"""
Generates watchface/src/main/res/raw/watchface.xml (Watch Face Format).

The XML is repetitive (colour branches, hands, slots), so it is produced from this script.
After editing, regenerate from the project root:

    python3 watchface/tools/generate_watchface.py watchface/src/main/res/raw/watchface.xml

WFF rules this layout depends on:
  - configurations (ListConfiguration/BooleanConfiguration) must not be nested in the Scene
  - ComplicationSlots must sit outside configurations and Conditions (max 8 slots)
"""
import sys
out = sys.argv[1]
W = 450
C = W // 2

# Glucose colours come from the "Glucose colours" theme picked in the editor
# (ColorConfiguration glucoseColors: low, in range, high, stale).
LOW = "[CONFIGURATION.glucoseColors.0]"
INRANGE = "[CONFIGURATION.glucoseColors.1]"
HIGH = "[CONFIGURATION.glucoseColors.2]"
STALE = "[CONFIGURATION.glucoseColors.3]"
GLUCOSE_PROVIDER = "com.g3rww.glucoface/com.g3rww.glucoface.complication.GlucoseComplicationService"

# Glide animation for anything that follows the glucose value. WFF animates a Transform only
# when its value changes, i.e. once per reading (~every 5 min) for under a second.
GLIDE = '<Animation interpolation="EASE_OUT" duration="0.8" fps="30" />'

def ind(s, n):
    pad = " " * n
    return "\n".join(pad + l if l.strip() else l for l in s.strip("\n").split("\n"))

V = "[COMPLICATION.RANGED_VALUE_VALUE]"
GSTYLE = "[CONFIGURATION.glucoseStyle]"

def text_part(x, y, w, h, size, color, expr, align="CENTER", weight="BOLD"):
    return f'''<PartText x="{x}" y="{y}" width="{w}" height="{h}">
  <Text align="{align}" ellipsis="TRUE">
    <Font family="SYNC_TO_DEVICE" size="{size}" weight="{weight}" color="{color}">
      <Template>%s<Parameter expression="{expr}" /></Template>
    </Font>
  </Text>
</PartText>'''

def glucose_text(color):
    return text_part(0, 0, 260, 74, 66, color, "[COMPLICATION.TEXT]")

def title_text(y, h, size, x=0, w=260, align="CENTER"):
    return text_part(x, y, w, h, size, "#FFBDBDBD", "[COMPLICATION.TITLE]", align, "NORMAL")

# Range bar for the "Large + bar" style: red | green | amber over the 0..3 zone scale,
# with a dot at the current zone (GlucoseZone keeps fresh values within 0..3).
range_bar = f'''<PartDraw x="40" y="66" width="180" height="6">
  <RoundRectangle x="0" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{LOW}" />
  </RoundRectangle>
  <RoundRectangle x="61" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{INRANGE}" />
  </RoundRectangle>
  <RoundRectangle x="122" y="0" width="58" height="6" cornerRadiusX="3" cornerRadiusY="3">
    <Fill color="{HIGH}" />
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

def glucose_block(style, color, stale):
    if style == "compact":
        return "\n".join([
            text_part(0, 16, 150, 62, 50, color, "[COMPLICATION.TEXT]", "END"),
            title_text(30, 36, 22, x=160, w=100, align="START"),
        ])
    if style == "bar":
        parts = [text_part(0, 0, 260, 64, 56, color, "[COMPLICATION.TEXT]"), range_bar]
        if not stale:
            parts.append(range_marker)
        parts.append(title_text(76, 30, 22))
        return "\n".join(parts)
    return "\n".join([glucose_text(color), title_text(72, 34, 26)])

def glucose_condition():
    branches = []
    for style, prefix in (("compact", "c"), ("bar", "b"), ("large", "")):
        for state, color in (("stale", STALE), ("high", HIGH), ("low", LOW), ("ok", INRANGE)):
            body = ind(glucose_block(style, color, state == "stale"), 2)
            if style == "large" and state == "ok":
                branches.append(f"<Default>\n{body}\n</Default>")
            else:
                branches.append(f'<Compare expression="{prefix}{state}">\n{body}\n</Compare>')
    exprs = []
    for style, prefix, cond in (("compact", "c", f'{GSTYLE} == "2"'), ("bar", "b", f'{GSTYLE} == "1"'), ("large", "", None)):
        for state, test in (("stale", f"{V} &gt; 3"), ("high", f"{V} &gt; 2"), ("low", f"{V} &lt; 1"), ("ok", None)):
            if style == "large" and state == "ok":
                continue
            terms = [t for t in (cond, test) if t]
            exprs.append(f'<Expression name="{prefix}{state}">{" &amp;&amp; ".join(terms)}</Expression>')
    return f'''<Condition>
  <Expressions>
{ind(chr(10).join(exprs), 4)}
  </Expressions>
{ind(chr(10).join(branches), 2)}
</Condition>'''

def tick(i):
    major = i % 3 == 0
    w, h = (8, 26) if major else (4, 16)
    color = "[CONFIGURATION.theme.0]" if major else "#FFBDBDBD"
    return f'''<PartDraw x="0" y="0" width="{W}" height="{W}" angle="{i*30}" pivotX="0.5" pivotY="0.5">
  <RoundRectangle x="{C - w//2}" y="8" width="{w}" height="{h}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    <Fill color="{color}" />
  </RoundRectangle>
</PartDraw>'''

def hand(name, expr, w, top, length, color, tail=18):
    return f'''<!-- {name} hand -->
<PartDraw x="0" y="0" width="{W}" height="{W}" pivotX="0.5" pivotY="0.5">
  <Transform target="angle" value="{expr}" />
  <RoundRectangle x="{C - w//2}" y="{top}" width="{w}" height="{length + tail}" cornerRadiusX="{w//2}" cornerRadiusY="{w//2}">
    <Fill color="{color}" />
  </RoundRectangle>
</PartDraw>'''

ticks = "\n".join(tick(i) for i in range(12))
dial = f'''<!-- Hour markers (analog styles). Dimmed in always-on. -->
<Group name="dial" x="0" y="0" width="{W}" height="{W}">
  <Variant mode="AMBIENT" target="alpha" value="110" />
{ind(ticks, 2)}
</Group>'''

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

HOUR = "[HOUR_0_11] * 30 + [MINUTE] * 0.5"
MINUTE = "[MINUTE] * 6"
ACCENT = "[CONFIGURATION.theme.0]"
# (option id, string name, hour + minute hands)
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

orbit_hands = f'''<!-- Orbits: no hands, the hour and minute are planets on two orbits -->
<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Ellipse x="{C - 112}" y="{C - 112}" width="224" height="224">
    <Stroke color="#40FFFFFF" thickness="2" />
  </Ellipse>
  <Ellipse x="{C - 178}" y="{C - 178}" width="356" height="356">
    <Stroke color="#40FFFFFF" thickness="2" />
  </Ellipse>
  <Ellipse x="{C - 7}" y="{C - 7}" width="14" height="14">
    <Fill color="[CONFIGURATION.theme.0]" />
  </Ellipse>
</PartDraw>
{planet("Hour", HOUR, 112, 22, "#FFFFFFFF")}
{planet("Minute", MINUTE, 178, 16, ACCENT, ring=True)}'''

square_cap = f'''<PartDraw x="{C-12}" y="{C-12}" width="24" height="24">
  <Rectangle x="0" y="0" width="24" height="24">
    <Fill color="#FF000000" />
    <Stroke color="#FFFFFFFF" thickness="3" />
  </Rectangle>
</PartDraw>'''

# (option id, string name, hour + minute hands, draw the round centre cap)
HAND_STYLES = [
    ("0", "hand_classic", bar_hand("Hour", HOUR, 12, 120, "#FFFFFFFF") + "\n" + bar_hand("Minute", MINUTE, 8, 180, ACCENT), True),
    ("1", "hand_slim", bar_hand("Hour", HOUR, 6, 115, "#FFFFFFFF", tail=24) + "\n" + bar_hand("Minute", MINUTE, 4, 188, ACCENT, tail=24), True),
    ("2", "hand_skeleton", bar_hand("Hour", HOUR, 16, 118, "#FFFFFFFF", outline=True) + "\n" + bar_hand("Minute", MINUTE, 12, 180, ACCENT, outline=True), True),
    ("3", "hand_lollipop", lollipop_hand("Hour", HOUR, 5, 112, 22, "#FFFFFFFF") + "\n" + lollipop_hand("Minute", MINUTE, 4, 182, 18, ACCENT), True),
    ("4", "hand_dots", dot_hand("Hour", HOUR, 12, 18, 24, 114, "#FFFFFFFF") + "\n" + dot_hand("Minute", MINUTE, 9, 15, 24, 189, ACCENT), False),
    ("5", "hand_brutal", slab_hand("Hour", HOUR, 26, 112, 30, "#FFFFFFFF", 8) + "\n" + slab_hand("Minute", MINUTE, 14, 186, 40, ACCENT, 4) + "\n" + square_cap, False),
    ("6", "hand_comet", comet_hand("Hour", HOUR, 10, 112, 18, "#FFFFFFFF") + "\n" + comet_hand("Minute", MINUTE, 8, 182, 16, ACCENT), False),
    ("7", "hand_orbit", orbit_hands, False),
]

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

# Something to draw when no branch applies (e.g. hands in digital mode): fully transparent.
NOTHING = '''<PartDraw x="0" y="0" width="1" height="1">
  <Rectangle x="0" y="0" width="1" height="1">
    <Fill color="#00000000" />
  </Rectangle>
</PartDraw>'''

def flat_condition(name, branches):
    """branches: [(expression name, expression, body)] -> one top-level Condition (WFF can't nest configurations)."""
    exprs = "\n".join(f'<Expression name="{n}">{e}</Expression>' for n, e, _ in branches)
    compares = "\n".join(f'<Compare expression="{n}">\n{ind(body, 2)}\n</Compare>' for n, _, body in branches)
    return f'''<Group name="{name}" x="0" y="0" width="{W}" height="{W}">
  <Condition>
    <Expressions>
{ind(exprs, 6)}
    </Expressions>
{ind(compares, 4)}
    <Default>
{ind(NOTHING, 6)}
    </Default>
  </Condition>
</Group>'''

hands_layer = "<!-- Analog hands: clock style (analog / analog + digital) x hand style -->\n" + flat_condition("hands", [
    (f"hands{i}", f'[CONFIGURATION.clockStyle] != "0" &amp;&amp; [CONFIGURATION.handStyle] == "{i}"', body + ("\n" + cap if with_cap else ""))
    for i, _, body, with_cap in HAND_STYLES
])

# (option id, string name, font family, size for digital, size for analog + digital).
# Sizes differ because the fonts differ in width; all fit between the edge arcs.
# Bundled fonts live in res/font (OFL, digits and colon only); licences in watchface/fonts/.
TIME_FONTS = [
    ("0", "font_system", "SYNC_TO_DEVICE", 84, 52),
    ("1", "font_digital", "time_digital", 70, 44),
    ("2", "font_tall", "time_tall", 104, 64),
    ("3", "font_mono", "time_mono", 76, 48),
    ("4", "font_rounded", "time_rounded", 82, 52),
    ("5", "font_dots", "time_dots", 82, 52),          # Doto: dot matrix
    ("6", "font_pixel", "time_pixel", 74, 46),        # Silkscreen: pixel
    ("7", "font_brutal", "time_brutal", 58, 37),      # Rubik Mono One: heavy, brutalist
    ("8", "font_neon", "time_neon", 68, 43),          # Monoton: neon lines, cosmic retro
    ("9", "font_wide", "time_wide", 62, 39),          # Michroma: wide, space-age
    ("10", "font_hairline", "time_hairline", 76, 48), # Bungee Hairline: ultra thin
]

def time_text(y, h, family, size, color):
    weight = ' weight="BOLD"' if family == "SYNC_TO_DEVICE" else ""
    return f'''<DigitalClock x="0" y="{y}" width="{W}" height="{h}">
  <TimeText x="0" y="0" width="{W}" height="{h}" format="hh:mm" hourFormat="SYNC_TO_DEVICE" align="CENTER">
    <Font family="{family}" size="{size}"{weight} color="{color}" />
  </TimeText>
</DigitalClock>'''

time_layer = "<!-- Digital time: clock style (digital / analog + digital) x time font -->\n" + flat_condition("time", [
    (f"digital{i}", f'[CONFIGURATION.clockStyle] == "0" &amp;&amp; [CONFIGURATION.timeFont] == "{i}"',
     time_text(200, 108, family, big, ACCENT)) for i, _, family, big, _ in TIME_FONTS
] + [
    (f"hybrid{i}", f'[CONFIGURATION.clockStyle] == "2" &amp;&amp; [CONFIGURATION.timeFont] == "{i}"',
     time_text(222, 64, family, small, "#FFE0E0E0")) for i, _, family, _, small in TIME_FONTS
])

def small_slot(slot_id, x, provider, ptype):
    return f'''<ComplicationSlot slotId="{slot_id}" x="{x}" y="304" width="120" height="64" supportedTypes="SHORT_TEXT RANGED_VALUE" isCustomizable="TRUE">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <DefaultProviderPolicy defaultSystemProvider="{provider}" defaultSystemProviderType="{ptype}" />
  <BoundingBox x="0" y="0" width="120" height="64" />
  <Complication type="SHORT_TEXT">
    <PartImage x="48" y="2" width="24" height="24" tintColor="[CONFIGURATION.theme.0]">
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
    <PartImage x="48" y="0" width="22" height="22" tintColor="[CONFIGURATION.theme.0]">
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
        <Fill color="[CONFIGURATION.theme.0]" />
      </RoundRectangle>
    </PartDraw>
  </Complication>
</ComplicationSlot>'''

glucose_branches = "\n".join([
    f'<Compare expression="stale">\n{ind(glucose_text(STALE), 2)}\n</Compare>',
    f'<Compare expression="high">\n{ind(glucose_text(HIGH), 2)}\n</Compare>',
    f'<Compare expression="low">\n{ind(glucose_text(LOW), 2)}\n</Compare>',
    f'<Default>\n{ind(glucose_text(INRANGE), 2)}\n</Default>',
])

# Glucose ring (option "Glucose ring"): Off / Top gauge / Halo. Drawn inside the glucose slot,
# which therefore covers the whole screen; its tap area stays on the number.
RING_R = 221            # outermost band; hour markers end at radius 217
G_A0, G_SPAN = -50, 100  # top gauge: 10 o'clock .. 2 o'clock through 12

def ring_arc(a0, a1, color, thick=6):
    return f'''<Arc centerX="{C}" centerY="{C}" width="{2 * RING_R}" height="{2 * RING_R}" startAngle="{a0}" endAngle="{a1}">
  <Stroke color="{color}" thickness="{thick}" cap="ROUND" />
</Arc>'''

def gauge(color, stale):
    third = G_SPAN / 3
    track = "\n".join(ring_arc(round(G_A0 + k * third + (2 if k else 0)), round(G_A0 + (k + 1) * third - (2 if k < 2 else 0)), c)
                       for k, c in enumerate((LOW, INRANGE, HIGH)))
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

def ring_condition():
    states = (("stale", STALE, f"{V} &gt; 3"), ("high", HIGH, f"{V} &gt; 2"), ("low", LOW, f"{V} &lt; 1"), ("ok", INRANGE, None))
    branches = []
    for ring, rid, draw in (("gauge", "1", gauge), ("halo", "2", None)):
        for state, color, test in states:
            terms = [f'[CONFIGURATION.glucoseRing] == "{rid}"'] + ([test] if test else [])
            # Order matters (first match wins): stale before high, so "ok" needs no range test.
            body = gauge(color, state == "stale") if ring == "gauge" else halo(color)
            branches.append((f"{ring}_{state}", " &amp;&amp; ".join(terms), body))
    return flat_condition("glucoseRing", branches).replace(
        f'<Group name="glucoseRing" x="0" y="0" width="{W}" height="{W}">',
        f'<Group name="glucoseRing" x="0" y="0" width="{W}" height="{W}">\n  <Variant mode="AMBIENT" target="alpha" value="0" />', 1)

GX, GY, GW, GH = 95, 96, 260, 106  # glucose number area

glucose_slot = f'''<!--
  Glucose. Default data source is the GlucoFace watch app. It sends RANGED_VALUE where
  value is a zone on a fixed 0..4 scale (see shared/GlucoseZone.kt), so colouring works
  for both mmol/L and mg/dL and for any target range set on the phone:
    < 1 low (red), 1..2 in range (green), > 2 high (amber), > 3 stale (grey).
  TEXT = "7.4↗", TITLE = "+0.2 3m" (the age ticks on its own).
  The "Glucose style" option picks Large, Large + range bar, or Compact.
  The slot covers the whole screen so the optional glucose ring can follow the bezel;
  the tap area (BoundingBox) is only the number.
-->
<ComplicationSlot slotId="0" x="0" y="0" width="{W}" height="{W}" supportedTypes="RANGED_VALUE SHORT_TEXT" isCustomizable="TRUE">
  <DefaultProviderPolicy defaultSystemProvider="EMPTY" defaultSystemProviderType="SHORT_TEXT" primaryProvider="{GLUCOSE_PROVIDER}" primaryProviderType="RANGED_VALUE" />
  <BoundingBox x="{GX}" y="{GY}" width="{GW}" height="{GH}" />
  <Complication type="RANGED_VALUE">
{ind(ring_condition(), 4)}
    <!-- Style (Large / Large + bar / Compact) x colour state, flattened into one Condition -->
    <Group name="glucose" x="{GX}" y="{GY}" width="{GW}" height="{GH}">
{ind(glucose_condition(), 6)}
    </Group>
  </Complication>
  <!-- Any other short-text provider (e.g. xDrip+'s own complication) -->
  <Complication type="SHORT_TEXT">
    <Group name="glucoseText" x="{GX}" y="{GY}" width="{GW}" height="{GH}">
{ind(glucose_text("#FFFFFFFF"), 6)}
{ind(title_text(72, 34, 26), 6)}
    </Group>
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

import math

def arc_slot(slot_id, side):
    """
    Edge complication that follows the bezel (like Samsung's own faces): readable curved text
    plus, for ranged values (battery, steps goal...), a thin progress band along the edge.
    side = "left" (centred on 9 o'clock) or "right" (3 o'clock). Empty until the user picks a
    data source. Angles: 0 = 12 o'clock, clockwise.
    """
    centre = 270 if side == "left" else 90
    span = 70                       # degrees covered by text and band
    a0, a1 = centre - span // 2, centre + span // 2
    # Tap area: a box around the arc (BoundingBox is supported by every WFF version).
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
    <Stroke color="[CONFIGURATION.theme.0]" thickness="7" cap="ROUND" />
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

scrim = f'''<!-- Darken the image so text stays readable -->
<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#73000000" />
  </Rectangle>
</PartDraw>'''

background = f'''<!--
  Background. Hidden entirely in always-on mode: AOD stays mostly black pixels,
  which is what keeps the OLED panel cheap to drive.
-->
<Group name="background" x="0" y="0" width="{W}" height="{W}">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <ListConfiguration id="background">
    <!-- 0: pure black - best for battery -->
    <ListOption id="0">
      <PartDraw x="0" y="0" width="{W}" height="{W}">
        <Rectangle x="0" y="0" width="{W}" height="{W}">
          <Fill color="#FF000000" />
        </Rectangle>
      </PartDraw>
    </ListOption>
    <!-- 1: soft radial gradient -->
    <ListOption id="1">
      <PartDraw x="0" y="0" width="{W}" height="{W}">
        <Rectangle x="0" y="0" width="{W}" height="{W}">
          <Fill color="#FF000000">
            <RadialGradient centerX="{C}" centerY="140" radius="330" colors="#FF1C2B3A #FF000000" positions="0 1" />
          </Fill>
        </Rectangle>
      </PartDraw>
    </ListOption>
    <!-- 2: your own photos, picked in the watch face editor on the phone. Cycles on wrist-raise / tap. -->
    <ListOption id="2">
      <PartImage x="0" y="0" width="{W}" height="{W}">
        <Photos source="[CONFIGURATION.bgPhotos]" defaultImageResource="bg_default" change="TAP ON_VISIBLE" changeAfterEvery="3" />
      </PartImage>
{ind(scrim, 6)}
    </ListOption>
    <!--
      3: animated background (GIF bundled in the APK: watchface/src/main/res/drawable/bg_anim.gif).
      Plays once when the watch wakes or on tap, then holds still - looping animation is the
      single biggest battery drain a watch face can have.
    -->
    <ListOption id="3">
      <PartAnimatedImage x="0" y="0" width="{W}" height="{W}">
        <AnimatedImage resource="bg_anim" format="AGIF" />
        <AnimationController play="TAP ON_VISIBLE" />
      </PartAnimatedImage>
{ind(scrim, 6)}
    </ListOption>
    <!-- 4: Cosmic fox - static image, starfield + fox constellation (res/drawable/bg_cosmic.png) -->
    <ListOption id="4">
      <PartImage x="0" y="0" width="{W}" height="{W}">
        <Image resource="bg_cosmic" />
      </PartImage>
    </ListOption>
    <!--
      5: Cosmic fox, animated: stars twinkle and the fox constellation draws itself when the
      watch wakes or on tap, then holds still (bg_cosmic_anim.gif, 300x300, 14 frames).
    -->
    <ListOption id="5">
      <PartAnimatedImage x="0" y="0" width="{W}" height="{W}">
        <AnimatedImage resource="bg_cosmic_anim" format="AGIF" />
        <AnimationController play="TAP ON_VISIBLE" />
      </PartAnimatedImage>
    </ListOption>
  </ListConfiguration>
</Group>'''

date = f'''<!-- Day / month, straight from the system clock (no complication needed) -->
<PartText x="85" y="52" width="280" height="42">
  <Variant mode="AMBIENT" target="alpha" value="170" />
  <Text align="CENTER">
    <Font family="SYNC_TO_DEVICE" size="30" weight="BOLD" color="#FFE0E0E0">
      <Template>%s %s %s<Parameter expression="[DAY_OF_WEEK_S]" /><Parameter expression="[DAY]" /><Parameter expression="[MONTH_S]" /></Template>
    </Font>
  </Text>
</PartText>'''

dial_layer = f'''<!-- Hour markers for the analog styles; below the complications so edge arcs cover them -->
<Group name="dialLayer" x="0" y="0" width="{W}" height="{W}">
  <Condition>
    <Expressions>
      <Expression name="analog">[CONFIGURATION.clockStyle] != "0"</Expression>
    </Expressions>
    <Compare expression="analog">
{ind(dial, 6)}
    </Compare>
  </Condition>
</Group>'''

extras = f'''<!--
  Extra complications: battery, steps, next calendar event, plus two curved edge slots. Change or hide each one in the
  editor (tap the slot -> "Empty"). Hidden in always-on via Variant.
  Slots sit directly in the Scene: WFF does not allow them inside configurations/conditions.
-->
{small_slot(1, 100, "WATCH_BATTERY", "RANGED_VALUE")}
{small_slot(2, 230, "STEP_COUNT", "SHORT_TEXT")}
{calendar_slot}
<!-- Edge arcs at 9 and 3 o'clock: empty by default, pick a source in the editor -->
{arc_slot(4, "left")}
{arc_slot(5, "right")}'''

# Seconds live in their own top-level Condition because configurations cannot be nested.
seconds = f'''<!--
  Seconds (off by default: they force a redraw every second). Configurations can't be
  nested in WFF, so style + toggle are combined in one Condition instead.
-->
<Group name="seconds" x="0" y="0" width="{W}" height="{W}">
  <Variant mode="AMBIENT" target="alpha" value="0" />
  <Condition>
    <Expressions>
      <Expression name="digitalSeconds">[CONFIGURATION.showSeconds] == "TRUE" &amp;&amp; [CONFIGURATION.clockStyle] == "0"</Expression>
      <Expression name="analogSeconds">[CONFIGURATION.showSeconds] == "TRUE" &amp;&amp; [CONFIGURATION.clockStyle] != "0"</Expression>
    </Expressions>
    <Compare expression="digitalSeconds">
      <DigitalClock x="190" y="292" width="70" height="30">
        <TimeText x="0" y="0" width="70" height="30" format="ss" align="CENTER">
          <Font family="SYNC_TO_DEVICE" size="24" weight="NORMAL" color="#FFBDBDBD" />
        </TimeText>
      </DigitalClock>
    </Compare>
    <Compare expression="analogSeconds">
{ind(hand("Second", "[SECOND] * 6", 3, C - 195, 195, "#FFFF7043", tail=30), 6)}
      <PartDraw x="{C-5}" y="{C-5}" width="10" height="10">
        <Ellipse x="0" y="0" width="10" height="10">
          <Fill color="#FFFF7043" />
        </Ellipse>
      </PartDraw>
    </Compare>
  </Condition>
</Group>'''

# Night dimming: a dark veil over the whole face between the chosen hours (less glare in bed,
# and darker pixels cost an OLED panel less). Always-on is already dim, so it skips that mode.
NIGHT_HOURS = [("1", 22, 7), ("2", 23, 6), ("3", 21, 6)]
night_branches = [(f"night{i}", f'[CONFIGURATION.nightMode] == "{i}" &amp;&amp; ([HOUR_0_23] &gt;= {a} || [HOUR_0_23] &lt; {b})', "")
                  for i, a, b in NIGHT_HOURS] + [("nightAlways", '[CONFIGURATION.nightMode] == "4"', "")]
veil = f'''<PartDraw x="0" y="0" width="{W}" height="{W}">
  <Rectangle x="0" y="0" width="{W}" height="{W}">
    <Fill color="#A6000000" />
  </Rectangle>
</PartDraw>'''
night = flat_condition("night", [(n, e, veil) for n, e, _ in night_branches]).replace(
    f'<Group name="night" x="0" y="0" width="{W}" height="{W}">',
    f'<!-- Night dimming (option "Night mode") -->\n<Group name="night" x="0" y="0" width="{W}" height="{W}">\n  <Variant mode="AMBIENT" target="alpha" value="0" />', 1)

colors = [
    ("0", "color_mint", "#FF4DD0A1 #FF1B4D3C"),
    ("1", "color_ice", "#FF7FC8FF #FF1D3A52"),
    ("2", "color_amber", "#FFFFC857 #FF4D3A12"),
    ("3", "color_rose", "#FFFF7AA2 #FF4D1F2E"),
    ("4", "color_violet", "#FFB39DFF #FF2E2552"),
    ("5", "color_white", "#FFFFFFFF #FF3A3A3A"),
    ("6", "color_fox", "#FFFF7A2F #FF3B1F5C"),   # Cosmic fox: fox orange on deep violet
]
# Glucose colour themes: low, in range, high, stale (no reading for 11+ min)
GLUCOSE_COLORS = [
    ("0", "gcolors_classic", "#FFFF5C5C #FF6EF0A0 #FFFFC14D #FF8C8C8C"),      # red / green / amber
    ("1", "gcolors_colorblind", "#FFFF7A3D #FF56B4E9 #FFF0E442 #FF8C8C8C"),   # Okabe-Ito based: vermillion / sky blue / yellow
    ("2", "gcolors_soft", "#FFFF8FA3 #FF8EE6C9 #FFFFD38A #FF8C8C8C"),         # pastel
    ("3", "gcolors_white", "#FFFF6B6B #FFFFFFFF #FFFFD166 #FF7A7A7A"),        # white when in range, colour only when out
    ("4", "gcolors_night", "#FFB34747 #FF4F9E72 #FFB38A3A #FF5A5A5A"),        # dimmed, less glare at night
    ("5", "gcolors_cosmic", "#FFFF4F8B #FF5CE1FF #FFFF9A3C #FF6E6A8C"),       # Cosmic fox: magenta / cyan / fox orange
]
glucose_color_opts = "\n".join(f'<ColorOption id="{i}" displayName="{n}" colors="{c}" />' for i, n, c in GLUCOSE_COLORS)

color_opts = "\n".join(f'<ColorOption id="{i}" displayName="{n}" colors="{c}" />' for i, n, c in colors)

xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!--
  GlucoFace - Watch Face Format (WFF) v2.
  The whole face is declarative: the system renders it, no app code runs on the watch
  to draw it. That is the most battery-efficient kind of watch face on Wear OS, and the
  only kind Wear OS 6 / Galaxy Watch8 installs.

  Generated by watchface/tools/generate_watchface.py - edit that script and regenerate.

  Slots:  0 glucose (GlucoFace app, full screen for the ring)   1 battery   2 steps   3 next calendar event
          4 left edge arc (empty)     5 right edge arc (empty)
-->
<WatchFace width="{W}" height="{W}">
  <Metadata key="CLOCK_TYPE" value="DIGITAL" />
  <Metadata key="PREVIEW_TIME" value="10:08:32" />

  <UserConfigurations>
    <ListConfiguration id="clockStyle" displayName="cfg_clock_style" defaultValue="0">
      <ListOption id="0" displayName="style_digital" />
      <ListOption id="1" displayName="style_analog" />
      <ListOption id="2" displayName="style_hybrid" />
    </ListConfiguration>
    <ListConfiguration id="background" displayName="cfg_background" defaultValue="0">
      <ListOption id="0" displayName="bg_black" />
      <ListOption id="1" displayName="bg_gradient" />
      <ListOption id="2" displayName="bg_photo" />
      <ListOption id="3" displayName="bg_animated" />
      <ListOption id="4" displayName="bg_cosmic" />
      <ListOption id="5" displayName="bg_cosmic_anim" />
    </ListConfiguration>
    <ListConfiguration id="glucoseStyle" displayName="cfg_glucose_style" defaultValue="0">
      <ListOption id="0" displayName="glucose_large" />
      <ListOption id="1" displayName="glucose_bar" />
      <ListOption id="2" displayName="glucose_compact" />
    </ListConfiguration>
    <ListConfiguration id="timeFont" displayName="cfg_time_font" defaultValue="0">
{ind(chr(10).join(f'<ListOption id="{i}" displayName="{n}" />' for i, n, *_ in TIME_FONTS), 6)}
    </ListConfiguration>
    <ListConfiguration id="handStyle" displayName="cfg_hand_style" defaultValue="0">
{ind(chr(10).join(f'<ListOption id="{i}" displayName="{n}" />' for i, n, *_ in HAND_STYLES), 6)}
    </ListConfiguration>
    <ColorConfiguration id="glucoseColors" displayName="cfg_glucose_colors" defaultValue="0">
{ind(glucose_color_opts, 6)}
    </ColorConfiguration>
    <PhotosConfiguration id="bgPhotos" configType="MULTIPLE" />
    <ColorConfiguration id="theme" displayName="cfg_theme" defaultValue="0">
{ind(color_opts, 6)}
    </ColorConfiguration>
    <ListConfiguration id="glucoseRing" displayName="cfg_glucose_ring" defaultValue="0">
      <ListOption id="0" displayName="ring_off" />
      <ListOption id="1" displayName="ring_gauge" />
      <ListOption id="2" displayName="ring_halo" />
    </ListConfiguration>
    <ListConfiguration id="nightMode" displayName="cfg_night_mode" defaultValue="0">
      <ListOption id="0" displayName="night_off" />
      <ListOption id="1" displayName="night_22_07" />
      <ListOption id="2" displayName="night_23_06" />
      <ListOption id="3" displayName="night_21_06" />
      <ListOption id="4" displayName="night_always" />
    </ListConfiguration>
    <BooleanConfiguration id="showSeconds" displayName="cfg_show_seconds" defaultValue="FALSE" />
  </UserConfigurations>

  <Scene backgroundColor="#FF000000">
{ind(background, 4)}

{ind(date, 4)}

{ind(glucose_slot, 4)}

{ind(dial_layer, 4)}

{ind(extras, 4)}

{ind(time_layer, 4)}

{ind(hands_layer, 4)}

{ind(seconds, 4)}

{ind(night, 4)}
  </Scene>
</WatchFace>
'''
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

open(out, "w").write(xml)
