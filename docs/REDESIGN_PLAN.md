# GlucoFace redesign plan

Status: **design in progress, no app code yet.** Code starts only once the design is signed off.

Design canvas (owner's claude.ai account): https://claude.ai/artifact/Dj2VV3qYvSLd93cajscbH6
It has two pages: **Phone app** and **Watch app**.

## 1. Look and feel

"Cosmic brutalist" with a Nothing-style dot-matrix treatment, built from the GlucoFace logo
(deep plum, mauve, white orbit ring).

| Role | Colour | Notes |
|---|---|---|
| Background | `#12041C` | phone; the watch uses pure `#000` so the OLED stays off |
| Surface | `#200A30` | cards |
| Bezel / track | `#2A1238` | |
| Text | `#F7EEF8` | 17.5:1 on background |
| Muted text | `#BB99B5` | 7.9:1 |
| Border | `#8E6C9E` | 4.5:1 |
| Accent (phone) | `#E0B0FF` lilac (hover `#F0D6FF`) | **only on things you can tap** |
| Accent (watch app, tiles) | `#F7EEF8` white | decided: white on the small screen, so it can't be confused with in-range cyan |
| Glucose low | `#FF3B5C` | only on glucose values |
| Glucose in range | `#5CE1FF` | |
| Glucose high | `#FFD43B` | |

- Low vs high differ in lightness (2.4:1), not only hue, so they stay apart with red-green colour
  blindness (checked with a deuteranopia simulation; see the "Colour check" board).
- Known weak spot: lilac and cyan look alike with deuteranopia. On the phone shape tells them
  apart (a filled button vs a number); on the watch the accent is white (decided).
- Fonts: Space Grotesk (text), Space Mono (labels), Doto (dot-matrix numbers), Rubik Mono One
  (one builder clock style).
- Icons: dot-matrix set on a 7×7 grid (home, face, alerts, data, back, sync, out, bolt, photo).
  The selected tab is marked with a small orbit ring instead of a dot.
- Background: plum glow, starfield, tilted orbit ellipses.
- Brutalist details: square corners, 2 px borders, hard offset shadows, dotted dividers.

## 2. Phone app

Four tabs, four screens: **Home · Face · Alerts · Data**.

### Home
- Big dot-matrix reading with trend, delta, age and range tag.
- Dotted 3 h graph, time in range as 20 dots.
- Watch battery and watch status cards.
- "Style watch face" and "Sync now" buttons.

### Face (watch face builder)
- Live round preview of the face: glucose arc, reading, time, complications.
- Clock (digital / analog / both), time font, accent colour, background (dot grid, gradient,
  Cosmic fox, own photo), glucose ring, glucose colours, night dimming, seconds.
- **Complications section**:
  - "Show slots" draws each slot's outline and number on the preview; tapping a slot in the
    list highlights it.
  - Counter: 8 / 8 slots used (Wear OS allows 8 at most).
  - Slots: G glucose (must stay on GlucoFace, it carries the style), 1 bottom left (battery),
    2 bottom right (steps), 3 bottom line (next event), 4 / 5 curved left and right edges (empty,
    shortened to the lower half of each side), **6 top left (weather)** and **7 top right (heart
    rate)**, both new (decided), small icon + value.
  - Limits shown in the app: slots can't move, other complications keep their own colours,
    keep slot G on GlucoFace.
  - "Edit complications on watch" button, plus "open Galaxy Wearable on this phone".
    To check while building: whether the phone can open the watch's Customise screen directly;
    fallback is a message to our watch app that shows "Long-press the face → Customise".

### Alerts
- Watch alerts switch; rows for urgent low < 3.1 (always on), low < 3.9, high > 13.9,
  no data 20 min. Each row shows its vibration pattern and opens the Vibration screen.
- Snooze all: 30 min / 1 h / 2 h. Urgent low always comes through.
- Recent alerts log (what fired, when, what happened).

### Vibration (opens from an alert row)
- Presets: Long pulses, Heartbeat, Rising, Double tap, My pattern; strength Soft / Normal / Strong.
- **Record your own**: three tap zones (soft / medium / strong); each tap adds a buzz, holding
  makes it longer. Timeline of buzzes, length counter (max 4.0 s).
- **Battery budget**: strong buzzes cost more than soft ones; when the budget is full the zones
  lock ("FULL · BATTERY-SAFE"). Max length **4 s** (decided); budget starts at 1.8 s of buzzing
  at full strength and gets tuned on the real watch.
- "Feel it on watch" plays the pattern now. Urgent low always uses a strong pattern.
- Needs amplitude control on the watch motor; without it only the rhythm counts.

### Data
- Source: xDrip+ / Nightscout, last reading age.
- Target range (mmol/L) with dotted range bar.
- Watch battery over 3 days, average drain and wakeups.
- Export / Import settings.

### Motion
- App launch: planet on the orbit, twinkling stars.
- New reading: pop + pulse. Graph draws in. Sync: spin + fade.
- Tab switch: new screen opens as a circle from the tapped tab (350 ms), cards rise 60 ms apart;
  the orbit mark slides to the new tab.
- Back (button or edge swipe): screen slides right (300 ms).
- Reduced motion: plain 150 ms crossfade.

## 3. Watch app (Galaxy Watch 8 Classic, round 450 px design)

Rules: black background, glucose colours only on glucose values, white only on tappable things,
48 px+ touch targets, rotating bezel scrolls.

### App screens (scroll)
1. **Now**: reading + trend, delta, "xDrip+ · 3 min ago", range tag, mini graph. No clock
   (the face already shows it).
2. **Graph**: last 3 h as dots with range band, 07–10 axis, time in range row and percentage.
3. **Watch battery**: %, drain per hour, time left, 24 h graph, wakeups.
4. **Sync and update**: source status, Sync now, Update (only when one is waiting), versions.

### Alerts
- Full-screen **Low** (red dotted ring), **High** (yellow ring), **No data** (grey, "Is the phone
  nearby?", Retry).
- Snooze / OK; Snooze opens the **picker** (15 min / 30 min / 1 h / 2 h, chosen with the bezel).
- **Feel vibration**: pattern bars + "Feel it"; bezel moves to the next pattern.

### Tiles (no need to open the app)
- **Glucose tile**: reading, delta/age, 3 h dot graph, time-in-range ring around the edge, Sync.
- **Same tile while alerting**: switches to the alert with Snooze 30 min / 1 h buttons.
- **Quick actions tile**: Snooze all, Sync, Vibrate (feel pattern), Watch battery.
- Buttons run in the background (tile click actions), the app does not open.
- Refresh only on change (new reading ~5 min, button tap), no timer: negligible battery.
- Tiles can't load web fonts: the big number is drawn from bundled digit images (0–9 and the
  decimal point) to keep the dot-matrix look; small text uses the system font. No animations.

## 4. Watch face

Add 2 complication slots (decided): top left defaults to weather, top right to heart rate, both
short text with icon. The left and right edge slots get shorter to make room. That fills all 8
slots. Limits that stay: slots fixed in place, other complications can't follow the accent,
style travels inside the glucose complication.

## 5. Implementation order (once the design is final)

1. Palette swap (already prepared in `git stash` "logo palette colour swap"): face, watch app
   (white accent), phone theme. Bump `versionCode` of face, wear and phone.
2. Watch face: weather and heart rate slots, shorter edge slots (generator + regenerate).
3. Phone: new theme, fonts, dot-matrix icons, 4-tab navigation, transitions.
4. Phone: Home, Data, Alerts screens.
5. Phone: builder complications section and links.
6. Vibration: shared pattern model (level + duration list) and budget check, phone editor,
   watch playback, sync over the Data Layer.
7. Watch app: new screens, alert screens, snooze picker with bezel.
8. Watch tiles: glucose tile, alert state, quick actions, digit images.
9. Docs (README), version bumps, PR into `Main`.

## 6. Decisions

- Accent: lilac on the phone, white in the watch app and tiles.
- Free complication slots: weather (top left) and heart rate (top right).
- Custom vibration pattern: up to 4 seconds.

## 7. Still open

- Exact vibration budget, measured on the watch.
- Can the phone open the watch's Customise screen directly? (checked while building)
