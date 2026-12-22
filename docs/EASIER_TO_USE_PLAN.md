# 3.3: easier to use (build plan)

Status on 2026-12-22: **the design is approved, no app code is written yet.** Version stays 3.3
(code 36). No release or tag until the owner says so.

Approved boards (pictures here; the live ones are on the design canvas linked in
`REDESIGN_PLAN.md`, page "Update 3.3"):

- [Presets and Face tab](design/3.3/FacePresets33.png)
- [Alerts](design/3.3/Alerts33.png)
- [Home, Data and Backup](design/3.3/HomeDataBackup33.png)

The `.dc.html` files next to them hold the exact sizes, colours and texts. The boards show Cosmic
dark only; Simple, Orrery and the light looks get the same layout in their own colours (`Pal`).

Already merged for 3.3: a logo per theme (PR 45), hidden "Save current" card, fonts and accents
fixed (PR 46).

## To build

### Face tab (`phone/.../ui/FacePage.kt`, `Presets.kt`)
- [ ] "My presets" first, GlucoFace presets after them.
- [ ] "Save this look" under the preview on every Face tab; when the look is already a preset, show
      its name instead.
- [ ] Tapping a preset shows an Undo bar that restores the earlier look, saved or not. It stays
      until something else is changed or the tab is left. Now a tap replaces the look for good.
- [ ] A ⋮ menu on own presets: Rename, Replace with current look, Delete. It replaces the long
      press. Delete asks first and does not change the look on the watch.
- [ ] The preview shrinks and stays on top while scrolling, with the save button beside it.
- [ ] Style tab "Slots" becomes "Complications"; the preview chip becomes "Show slots".
- [ ] One list of 5 places (4 left, 5 right, 1 bottom left, 2 bottom right, 3 bottom line), numbers
      as on the preview. Tapping one picks what it shows. Drop the wrong "8 slots" count: the face
      has 6 slots, and slot 0 (glucose) stays with GlucoFace.
- [ ] Updates, Force update and watch setup stay at the bottom, as now.

### Alerts (`AlertsPage.kt`, `sync/WatchCommands.kt`, watch `alert/GlucoseAlerts.kt`)
- [ ] Alerts off: a red card says the watch won't warn about lows, highs or missing data, urgent
      low included, with "Turn on alerts". Remove "always on": with alerts off the watch returns
      before it checks urgent low, so the label is not true.
- [ ] Hide snooze while alerts are off; otherwise move it to the top.
- [ ] Snoozed: "Until 15:12", minutes left and "End snooze". The phone can't cancel a snooze yet:
      `CMD_SNOOZE + minutes` exists, so check how the watch handles 0 or add a command. If no watch
      is connected, say so and change nothing.
- [ ] Charging options, alert screen time and recent alerts stay below.

### Home (`HomePage.kt`)
- [ ] With no readings: "Where do your readings come from?" with "Connect xDrip+" and "Connect
      Nightscout". Each opens Data with that source chosen. Gone after the first reading.

### Data (`DataPage.kt`)
- [ ] No "Save and send to watch": choices save when tapped, typed text when the field is left.
      Also save when the tab or app is left, and never save an invalid range or address.
- [ ] Tag: "Saved ✓", or "Waiting for watch" until it connects.

### Backup (`SettingsBackup.kt`, `AppPage.kt`)
- [ ] Export also holds own presets with their photos.
- [ ] Import asks first, replaces settings and the current look, adds the presets and keeps the ones
      already there. Older backup files must still import.

### Everywhere
- [ ] Lithuanian and Russian for each new text (`StringsLt.kt`, `StringsRu.kt`; `I18nTest` fails if
      one is missing). If "Complications" is too long there, let the tab row scroll sideways.
- [ ] Unit tests for new logic: backup with presets, old backup files, ending a snooze.
- [ ] README, and tick "Design feedback" in `TODO.md`.

## Checking
- `./gradlew --parallel test :phone:assembleDebug :phone:assembleRelease :wear:assembleDebug`
- Use a blank, offline emulator with no accounts. Never run test builds on an emulator that is
  paired with a real phone or watch: its default settings (alerts off) can reach the real watch.
- Not checked yet from PR 45 and 46: a real phone and watch, and leaving the app through a file
  picker while "icon follows the theme" is on.

## Later (3.4 ideas, not approved yet)
Move updates to App; guided first setup; install one step at a time; a tappable Watch card; explain
target range versus alert levels; move "Charging face" to Face; "Feel it" beside the patterns;
bigger, brighter small text; longer snooze choices on the watch.
