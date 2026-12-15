# Face update plan (version 2.6)

> **Status: built in v2.6.** Differences from the plan: other apps' complications can't follow the
> font (a face can't pass its style to another app's slot), so only GlucoFace's own texts do
> (glucose, delta / age, date). Photo colours snap to 16 fixed accents (the face can only draw
> colours it was built with). Compact glucose is now centred left of the delta instead of
> right-aligned (the number is one shared, scaled element per font and colour, to keep the face
> file under ~900 KB).

Requests from the owner after 2.5, with the plan for each. Mock-ups: the **Face update** page of
the GlucoFace design canvas (Claude Design).

Order of work: 1 → 6, then 7 once its test on the watch is done. Everything ships together as one
version bump (`gradle.properties`).

## 1. Bug: "My photo" never reaches the watch

How it works today: the phone shrinks the photo to a 256 px JPEG and puts it in a Data Layer item
(`/face-photo`). The watch app saves it and sends it to the face as the GlucoFace complication's
small image, which the face draws as the background.

Likely causes (can't be seen without the watch, so fix all of them):
- **The watch app only hears about the photo when it changes.** After the watch app is reinstalled
  (as with the 2.5 key change) the Data Layer still holds the photo, but the new app is never told,
  so it has no photo file. Same for the face style if it was sent before the reinstall.
- **Errors are swallowed.** `FacePhoto.receive` runs in `runCatching`, so a failed read leaves no
  trace.
- **Nothing re-sends it.** Sync now and the automatic watch update re-send settings, not the photo.

Fix:
- Watch app: when it starts, or the face asks for data and the photo or style is missing, read the
  current `/face-photo` and `/face-style` items with `DataClient.getDataItems` (no phone needed).
- Phone: re-send style and photo on **Sync now** and after it installs or updates the watch app.
- Watch reports in `WATCH_INFO` whether it has a photo (and its size). The Face page shows
  "On watch ✓" or "Not on watch yet" under My photo.
- Log failures (tag `GlucoFace`) instead of dropping them.
- If it still doesn't show after that, the next suspect is the face format not drawing a small image
  from a RANGED_VALUE complication; then the photo moves to its own SMALL_IMAGE complication from
  the same app (a hidden full-screen slot is not possible: 8 of 8 slots are used, so it would replace
  one edge slot). Decide only if needed.

## 2. Face page cleanup

Today: one long list of 10 pill rows, then complications, then updates.

New:
- The preview stays at the top, with *Try low / Try high / No data / Slots* under it.
- Four tabs under the preview: **Clock · Glucose · Look · Slots**.
  - Clock: Digital / Analog / Both, time fonts as tiles drawn in each font, hands as small dials,
    Seconds switch.
  - Glucose: number style, colour themes (3 swatches each), ring.
  - Look: background tiles (with My photo and its "on watch" status), accent, colours from photo,
    night dimming.
  - Slots: complications-in-my-font switch, the 8 slots, Change complications on the watch.
- One line at the bottom: watch app and face versions, with **Update**. *Install watch app* moves
  to the first-launch sheet (item 6) and stays reachable from that line.
- Sections that don't apply are hidden (no hands for Digital, no time font for Analog).

## 3. Seconds follow the hand style

Today one orange needle for every hand style; digital seconds use the system font.

New: each hand style gets its own second hand, generated in `generate_watchface.py` next to its
hour and minute hands, in a lighter tint of the accent:
Classic (needle + counterweight), Slim (hairline), Outline (outlined), Lollipop (ring tip),
Dot matrix (small dots), Brutal slab (bar + block tip), Comet (small comet), Orbit (moon on an outer
orbit), Orbit · dots (one lit dot on a 60-dot ring). Digital seconds use the time font.

Cost: the seconds layer becomes hand style × accent branches, like the hands. Seconds stay off by
default and are hidden in always-on.

## 4. New hand style: Orbit · dot matrix

Orbits drawn as rings of dots (40 inner, 60 middle), hour and minute as dot clusters, seconds as
one lit dot stepping round a 60-dot outer ring. Added as hand style 8, so `HAND_STYLES` grows to 9
and its radix in `FaceStyle.CODE1` and the generator goes from 8 to 9 (both change together; the
phone, watch app and face all ship in the same version).

## 5. Complications in your time font

The face draws every complication's text itself, so the text can use the chosen time font for all
apps' complications, not only GlucoFace's. Steps:
- Bundled fonts today contain only digits and `:`. Re-subset them with A–Z, a–z, digits and common
  symbols (`% ° . , - + : / ♥` where the font has them); fonts without small letters show capitals.
- Each slot's text elements get one branch per time font (11), chosen by the style code.
- A switch on the Slots tab turns it off (one more field in `CODE2`).
- Size check: the face XML grows; keep the validator and the 8-slot rules passing.

## 6. First launch: set up the watch

When the phone app opens and no watch app has reported (`WATCH_INFO` missing), a bottom sheet
explains the one-time install with three steps and offers **Set up my watch** (opens the
installer), **It's already on it** (asks the watch to report; hides the sheet when it does) and
**Later**. It keeps showing on later launches until a watch app reports.

## 7. Colours from your photo (optional)

The phone shrinks the photo to 64×64, groups it into 5 colours and picks the most vivid one that
stays readable on the darkened photo as the accent; the person can tap another. Glucose colours
never change.

Open question, tested first on the watch: can the face take a colour from data? If the face format
lets a colour come from the complication (via an expression such as `extractColorFromColors`), any
colour works. If not, the phone picks the nearest of a larger fixed set (16 accents instead of 7).
