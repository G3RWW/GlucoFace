# GlucoFace – glucose watch face for Galaxy Watch8 Classic

A battery-friendly Wear OS watch face that shows your CGM glucose from **xDrip+** or
**Nightscout**, with selectable clock styles, custom backgrounds (photos / animated GIF),
accent colours and extra complications (battery, steps, next calendar event, day/month).

> ⚠️ Not a medical device. Don't make treatment decisions from your watch. Check your
> CGM app or a meter first.

![preview](watchface/src/main/res/drawable/preview.png)

## Why it is built this way

The Galaxy Watch8 / Watch8 Classic runs **Wear OS 6**. Google has phased out the old
code-based faces (`WatchFaceService` / Canvas) in favour of the **Watch Face Format (WFF)**,
and new faces must use it. A WFF face is a declarative XML file
that the system renders itself, so no app code runs to draw the face. That also makes it
the most battery-efficient kind of watch face you can build.

WFF can't do network calls, so glucose reaches the face as a **complication**:

```
 Phone                                   Watch
┌──────────────────────────────┐        ┌──────────────────────────────────────┐
│ xDrip+ ──broadcast──┐        │        │ :wear  DataLayerListenerService      │
│                     ▼        │  Data  │          │ (woken only on new data)  │
│ :phone  XDripReceiver        │ Layer  │          ▼                           │
│         NightscoutPoller ────┼───────►│        PrefsStore ──► Glucose        │
│         (1 request/reading)  │  (BT)  │                      Complication ───┼──► :watchface (WFF)
└──────────────────────────────┘        └──────────────────────────────────────┘
```

| Module       | What it is |
|--------------|-----------|
| `:watchface` | The WFF face (`res/raw/watchface.xml`). Resources only, no code (`hasCode=false`). |
| `:wear`      | Watch app. Provides the **"Glucose (GlucoFace)" complication**, receives data from the phone, has an optional standalone Nightscout fallback and a small status screen. |
| `:phone`     | Phone companion. Receives xDrip+ broadcasts or polls Nightscout, holds the settings (units, range, URL), and pushes everything to the watch. |
| `:shared`    | Models, mmol/mg conversion, trend arrows, Nightscout client, Data Layer encoding. |

`:phone` and `:wear` share the applicationId `com.g3rww.glucoface`. That is required for
the Wearable Data Layer: both must have the **same package name and the same signing key**.
Debug builds from the same computer already meet this.

## Battery design

What keeps the watch side cheap:

- **The face is drawn by the system (WFF)**, not by our code.
- **No polling on the watch.** The complication has `UPDATE_PERIOD_SECONDS = 0`. It is
  refreshed only when a new reading arrives (about every 5 min), as one Data Layer push.
- **The "3m ago" text costs nothing.** It is a `TimeDifferenceComplicationText`, which the
  system re-renders by itself without waking our app.
- **Stale detection is one non-wakeup alarm** that each new reading replaces. While data flows
  it never fires. If data stops, it greys the number out the next time the watch is awake
  anyway. It never wakes the watch on its own.
- **WorkManager is not started unless you enable the watch's Nightscout fallback.** The app
  process wakes for every reading, so skipping that start-up work saves time on each wake.
- **All network work happens on the phone.** xDrip+ is push-based (no polling at all).
  Nightscout is fetched once per expected reading (last reading + 5 min 20 s) with inexact,
  Doze-friendly alarms.
- **Always-on display (AOD)** hides the background, photos, animation, seconds and
  extra complications. AOD keeps only the time, date (dimmed) and glucose on black.
- **The seconds hand/digits are off by default.** Turning them on forces a redraw every second.
- **The animated background plays once** when you raise your wrist or tap, then holds still.
  It never loops. The bundled GIF is small (300×300, 12 frames, about 4 MB once decoded), so the
  face loads quickly. A large GIF is the most common reason a watch face loads slowly.
- **The standalone Nightscout fallback on the watch is off by default.** When enabled it runs
  at most every 15 min, and only touches the network if the phone has gone quiet for more than 6 min.

Best battery settings: **Background = Black**, seconds off, xDrip+ as the source,
only the complications you actually use.

## Build and install (Android Studio)

1. **Open** this folder in Android Studio (Narwhal or newer). Let it sync. If it offers to
   bump AGP or library versions, accepting is fine.
2. **Connect the watch** (Galaxy Watch8 Classic):
   - On the watch, go to Settings → About watch → Software information → tap
     *Software version* 5× to enable Developer options.
   - Turn on Settings → Developer options → **ADB debugging** and **Wireless debugging**.
   - In Wireless debugging, tap *Pair new device*, then on the computer run:
     ```
     adb pair <watch-ip>:<pair-port>      # enter the code shown on the watch
     adb connect <watch-ip>:<port>
     ```
3. **Install all three apps:**
   - `wear` run configuration → the watch
   - `watchface` → the watch. It has no activity: in the run configuration set
     *Launch: Nothing*, or run `./gradlew :watchface:installDebug`.
   - `phone` run configuration → your phone
4. **Choose the face:** long-press the current face → swipe to the end → **+** → *GlucoFace*.
   You can also do this in the Galaxy Wearable app → Watch faces.

## The watch app

Open **GlucoFace** from the watch's app list, or tap the glucose value on the face. It shows
the current value (coloured like the face), delta, age and source, plus a **Refresh** button.
The layout scales to the screen size and scrolls with touch or the rotating bezel, so the
button stays reachable on any watch size. With Nightscout as the source, Refresh fetches
right away. Otherwise it redraws the complication with the latest stored reading.

## Data source setup (phone app)

Open **GlucoFace** on the phone:

**xDrip+ (recommended: no polling, lowest battery use)**
1. In GlucoFace select *xDrip+*, then save.
2. In xDrip+ go to Settings → Inter-app settings, then:
   - turn on **Broadcast locally**
   - set **Identify receiver** to `com.g3rww.glucoface`

   Android 8+ blocks implicit broadcasts to manifest receivers, so the receiver name is needed.

   Already using **Identify receiver** for AndroidAPS or another app? xDrip+ accepts several
   package names **separated by a space**, e.g. `info.nightscout.androidaps com.g3rww.glucoface`.
3. Optional, for the **Sync now** button: in the same xDrip+ screen turn on
   **xDrip Web Service**. GlucoFace then asks xDrip+ for its latest reading on demand
   (local only: `http://127.0.0.1:17580`, no password needed from the same phone).

**Nightscout**
1. Select *Nightscout* and enter your site URL, e.g. `https://my-ns.herokuapp.com`.
2. Token (optional): a Nightscout *access token* (`name-0123456789abcdef`, role `readable`)
   is sent as `?token=`. Anything else is treated as `API_SECRET` and sent as SHA-1.
3. Optional: *Watch fetches Nightscout itself…* lets an LTE / Wi-Fi watch keep updating
   when the phone is away.

**Sync now** (button in the phone app): fetches the latest reading from the selected source
(the xDrip+ web service or Nightscout) and re-sends settings and the reading to the watch, even if
nothing changed. That is useful after installing or reinstalling the watch app, or if the watch missed an update.
The message shows whether a new reading came in and which watch received it.

**Units and range:** mmol/L is the default (3.9–10.0). mg/dL is available too. Changing the
range recolours the face right away.

## Customising on the watch

Long-press the face → **Customise** (or use Galaxy Wearable app → Watch faces → Customise):

| Option | Choices |
|--------|---------|
| Clock style | Digital · Analog · Analog + digital |
| Glucose style | **Large** · **Large + range bar** (red/green/amber bar with a dot showing where you are) · **Compact** (value and delta on one line) |
| Background | Black (best battery) · Gradient · **My photos** · **Animated** |
| Accent colour | Mint · Ice · Amber · Rose · Violet · White |
| Seconds | on / off (off is better for battery) |
| Complications | Tap any slot to change its data source, or set it to *Empty* to hide it. See the slot map below. |

Complication slots:

| Slot | Position | Default | Shows |
|------|----------|---------|-------|
| Glucose | top centre | Glucose (GlucoFace) | value + trend, delta + age, colour by range |
| Left / right | 9 and 3 o'clock (round) | empty | any short text, or a ring for ranged values (battery, goals…) |
| Bottom left / bottom right | below the time | watch battery / steps | short text or a value with a bar |
| Bottom | lowest line | next calendar event | long text |

To use a side slot: Customise → swipe to the complications page → tap the left or right circle
→ pick a data source. Any complication works there, including Glucose (GlucoFace), e.g. as a
second, compact glucose readout.

Glucose colours: **red** = below range, **green** = in range, **amber** = above range,
**grey** = no reading for 11+ min. Under the value you see the delta and the reading's age,
e.g. `+0.2 3m`.

### Your own background photos
Pick *Background → My photos*, then choose images in the photo picker of the face editor
(on the phone). You can pick several. They rotate on every third wrist-raise or tap.
Until you pick something, `bg_default.png` is shown.

### Your own GIF
WFF has no picker for animated images, so a GIF has to be bundled into the APK:
1. Replace `watchface/src/main/res/drawable/bg_anim.gif` with your GIF. Keep the same file
   name. It is stretched to fill the screen, so **300×300** is plenty.
2. Keep it small: the watch decodes **every frame** into memory when the face loads
   (width × height × 4 bytes × frames). 300×300 × 12 frames ≈ 4 MB. A 450×450 GIF with
   60 frames would be ≈ 49 MB, which makes the face slow to load and can get it killed.
   Aim for ≤ 15 frames and ≤ 64 colours.
3. Reinstall `:watchface` and pick *Background → Animated*.

### Changing the layout
Everything visual lives in `watchface/src/main/res/raw/watchface.xml`, on a 450×450 canvas
that the system scales to the real screen (438×438 on the Watch8 Classic, other sizes on other
watches).

That XML is **generated** by `watchface/tools/generate_watchface.py`, because the colour and
style branches are repetitive. Edit the script, then regenerate from the project root:

```
python3 watchface/tools/generate_watchface.py watchface/src/main/res/raw/watchface.xml
```

Two Watch Face Format rules the layout relies on (breaking them makes options stop applying
or slots disappear):
- configurations (`ListConfiguration`, `BooleanConfiguration`) must **not be nested** inside each other in the Scene;
- `ComplicationSlot`s must sit **outside** configurations and `Condition`s, at most 8 in total.
  Combine options with a `Condition` expression instead, e.g.
  `[CONFIGURATION.showSeconds] == "TRUE" && [CONFIGURATION.clockStyle] == "0"`.

## Checking the watch face XML

Google publishes a validator for WFF files: <https://github.com/google/watchface>
(`third_party/wff/specification/validator`). Run it against `res/raw/watchface.xml` after
edits. Google Play also runs it on upload.

## Troubleshooting

- **Editor changes show in the preview but not on the face.** Wear OS caches a face's
  options and slot bindings per installed instance. After reinstalling a changed
  `watchface.xml`, long-press the face, swipe it up to remove it from your favourites,
  add GlucoFace again with **+**, and only then customise it. On the emulator, a
  cold boot (Device Manager → ⋮ → Cold Boot) also clears stale state.
- **The editor won't re-apply a slot's default after reinstalling.** A slot that already has a data
  source keeps it. Tap the slot in the editor and pick the source you want.

- **The glucose slot is empty or shows "---".** Long-press → Customise → tap the glucose
  slot → choose **Glucose (GlucoFace)**. Wear OS may ask once for permission to show its data.
- **No data on the watch.** Open GlucoFace on the watch. If it says "No reading yet", check the
  phone app's status line. If the phone has a value but the watch doesn't, make sure both apps
  came from the same build/keystore.
- **xDrip+ values don't arrive.** Re-check *Identify receiver* (`com.g3rww.glucoface`), and that
  battery optimisation on the phone isn't restricting GlucoFace.
- **Nightscout values arrive late.** Phone Doze can delay inexact alarms by several minutes
  when the phone has been idle for a long time. xDrip+ broadcast mode has no such delay.
