# GlucoFace – glucose watch face for Wear OS 6

A battery-friendly Wear OS watch face that shows your CGM glucose from **xDrip+** or
**Nightscout**, with selectable clock styles, custom backgrounds (photos / animated GIF),
accent colours and extra complications (battery, steps, next calendar event, weather, heart rate).
It also has a glucose graph, low/high/no-data alerts with your own vibration patterns, tiles,
built-in battery tracking, settings backup, phone home-screen widgets and three app looks (light or
dark), in English, Lithuanian and Russian.

> ⚠️ **Not a medical device.** GlucoFace only displays what your CGM app or Nightscout reports,
> and can be late, wrong or silent (for example when the phone and watch lose their connection).
> Don't make treatment decisions from your watch: check your CGM app or a meter first, and keep
> your CGM app's own alarms on.

![preview](watchface/src/main/res/drawable/preview.png)

## Install

You need:
- an Android phone (Android 10 or newer) with **xDrip+**, or a **Nightscout** site;
- a **Wear OS 6** watch (Watch Face Push needs Wear OS 6). Built and tested on the
  Galaxy Watch8 Classic; other Wear OS 6 watches should work but are untested.

1. **Phone app.** On your phone, open **https://g3rww.github.io/GlucoFace/** and tap
   *Download for Android*, then open the file. Android asks once to allow installs from your
   browser. (The same `GlucoFace-<version>-phone.apk` is on the
   [latest release](https://github.com/G3RWW/GlucoFace/releases/latest) page.)
2. **Watch app (once).** Wear OS can't install an app from the phone without the Play Store,
   so the first install goes over the watch's *Wireless debugging*, and the phone app does it:
   - On the watch: Settings → About watch → Software → tap *Software version* 5 times
     (Developer options), then Settings → Developer options → turn on **ADB debugging** and
     **Wireless debugging**. Phone and watch must be on the same Wi-Fi.
   - Phone app → **Face** → **Install watch app**. On the watch tap *Pair new device*; the phone
     finds it, you type the 6-digit code, tap **Pair**, then **Install watch app**.
   - Turn Wireless debugging off again afterwards (it uses battery).

   After this one install, the phone app updates the watch app and face by itself.
   <details><summary>Or from a PC with adb</summary>

   With [platform-tools](https://developer.android.com/tools/releases/platform-tools), and
   *Pair new device* open on the watch:
   ```
   adb pair <ip>:<pairing port>      (enter the 6-digit code)
   adb connect <ip>:<port>           (the port shown on the Wireless debugging screen)
   adb install GlucoFace-<version>-watch.apk
   ```
   </details>
3. **Watch face.** Open GlucoFace on the phone → **Face** → **Update**. On the watch,
   long-press the face and pick *GlucoFace*.
4. **Glucose data.** Phone app → **Data**: choose xDrip+ or Nightscout (see
   [Data source setup](#data-source-setup-phone-app)) and set your range. Choices save when you tap
   them and typed text when you leave the field; the tag at the top says *Saved ✓*, or *Waiting for
   watch* until the watch connects. With no readings yet, **Home** asks where they come from and
   opens Data with xDrip+ or Nightscout chosen.

**Updates:** the phone app checks GitHub for a new release twice a day and shows *Install
update* on Home (or tap App → About → *Check for updates*). After the phone app updates, it
sends the new watch app and face to the watch automatically.

**Privacy:** your readings stay on your phone and watch. The apps only talk to xDrip+ (on the
phone), your own Nightscout site if you set one, and GitHub (update check). No accounts, no
analytics.

**Licence:** [GPL-3.0](LICENSE). Bundled fonts are under the SIL Open Font License
(`watchface/fonts/`).

---

The rest of this README is for building and changing GlucoFace.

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
| `:watchface` | The WFF face (`res/raw/watchface.xml`). Resources only, no code (`hasCode=false`). Package `com.g3rww.glucoface.watchfacepush.glucoface`, delivered with **Watch Face Push**. |
| `:wear`      | Watch app. Provides the **"Glucose (GlucoFace)" complication**, receives data from the phone, **installs/updates the watch face** (Watch Face Push), has an optional standalone Nightscout fallback and a small status screen. |
| `:phone`     | Phone companion. Receives xDrip+ broadcasts or polls Nightscout, holds the settings (units, range, URL), pushes everything to the watch, and **carries the watch face** for one-tap installs and updates. |
| `buildSrc`   | `WatchFacePushPackageTask`: validates the face with Google's Watch Face Push validator at build time and bundles it, with its validation token and the APK entry of its photo (`bg_photo`), into `:phone` and `:wear`. |
| `:shared`    | Models, mmol/mg conversion, trend arrows, Nightscout client, Data Layer encoding. |

`:phone` and `:wear` share the applicationId `com.g3rww.glucoface`. That is required for
the Wearable Data Layer: both must have the **same package name and the same signing key**
(see [Releases and signing](#releases-and-signing)).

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

- **Alerts cost no extra wakeups.** They are checked when a reading arrives anyway. Only the
  no-data alert needs one alarm, and every new reading pushes it back, so it fires only when
  data really stops.
- **Battery tracking costs no extra wakeups either.** The watch app notes the battery level each
  time it is awake for a reading, and sends the log to the phone at most every 30 min as a
  non-urgent item that rides along with the next Bluetooth exchange.
- **The graph is drawn only when you look at it** (watch app or phone app), from stored readings.

Best battery settings: **Background = Black**, seconds off, xDrip+ as the source,
only the complications you actually use. *Night mode* dims the face between set hours, which
also saves a little on an OLED screen.

### Measuring battery use
**Built in:** the phone app's *Watch battery* section (and the bottom of the watch app) shows
the current level, % per hour now and since unplugging, the estimated time left, a 24 h chart
(charging shaded blue) and how many times GlucoFace woke the watch in 24 h. About 288 (one per
5-minute reading) is normal. Rough guide for a Watch8 Classic: under 2 %/h is good, 3–4 %/h is
typical with always-on display, above 5 %/h means something keeps the watch awake.

**Per-app breakdown:** `tools/battery-report.ps1` shows what really drains the watch:

```powershell
# 1. watch connected over Wireless debugging: start a measurement
powershell -ExecutionPolicy Bypass -File .\tools\battery-report.ps1 -Reset
# 2. turn Wireless debugging OFF, unplug, wear the watch normally for 3+ hours
# 3. reconnect and print the report
powershell -ExecutionPolicy Bypass -File .\tools\battery-report.ps1
```

The report lists battery use per app, wake locks (apps keeping the watch awake), wake-up alarms
per app, and screen / always-on display time. GlucoFace and the watch face renderer are
highlighted in yellow.

Things that commonly drain a Galaxy Watch far more than the face:
- **Always-on display.** The panel stays lit all the time; expect roughly a third less battery.
- **Wireless debugging left on.** It keeps Wi-Fi up. Turn it off after installing.
- **Other apps that wake the watch.** For example a CGM app scanning for a sensor on the
  watch, or a companion app retrying a server it can't reach.

## Build and install (Android Studio)

1. **Open** this folder in a current Android Studio (one that supports AGP 9.5; since 2.9 the
   project uses Gradle 9.9, AGP 9.5 with its built-in Kotlin 2.5, compileSdk 37 and JDK 21).
   Let it sync; it downloads the Android 37 platform if missing. If it offers to bump AGP or
   library versions, accepting is fine.
2. **Connect the watch** (Galaxy Watch8 Classic):
   - On the watch, go to Settings → About watch → Software information → tap
     *Software version* 5× to enable Developer options.
   - Turn on Settings → Developer options → **ADB debugging** and **Wireless debugging**.
   - In Wireless debugging, tap *Pair new device*, then on the computer run:
     ```
     adb pair <watch-ip>:<pair-port>      # enter the code shown on the watch
     adb connect <watch-ip>:<port>
     ```
3. **Install the two apps** (the watch face travels inside them, see below):
   - `wear` run configuration → the watch
   - `phone` run configuration → your phone

   Building either one first builds `:watchface` and checks it with Google's Watch Face Push
   validator. If the face has a problem, the build stops and lists what to fix.
4. **Install the face:** in the phone app press **Install / update watch face on watch**. The
   watch confirms with a message on the phone.
5. **Choose the face:** long-press the current face → swipe to the end → **+** → *GlucoFace*.
   You can also do this in your watch's companion app on the phone, if it has one.

> Coming from an older version that installed the face with adb
> (`com.g3rww.glucoface.watchface`)? Remove it once:
> `adb uninstall com.g3rww.glucoface.watchface`. Otherwise you'll see two GlucoFace entries.

## Updating the watch (no Play Store, no watch debugging)

The phone app carries **both** the watch app and the watch face. After you install a new phone
app, it brings the watch up to date by itself:

1. The phone compares what the watch reports with what it carries.
2. If the **watch app** is older, it sends it; the watch app installs its own update.
3. The updated watch app restarts and reports its new version, so the phone sends the
   **watch face** if that is older too (Watch Face Push, below).

The **Update** button on the Face tab does the same right away, and the phone app's
About section shows the versions on both sides.

**The first watch app update needs you once.** Android asks before an app installs updates to
itself. When the phone says the update is on the watch, open **GlucoFace on the watch**, tap
**Install update**, allow installs from GlucoFace, and confirm. From then on GlucoFace is the
app's own installer, and Android 12+ lets later updates install silently in the background.

Notes:
- The watch app must be version **1.4 or newer** (installed once from Android Studio) to receive
  updates this way.
- Bump `glucoface.versionCode` (and `versionName`) in `gradle.properties` for every change: all
  three APKs share it, and the phone only sends a higher version than the watch has.
- The bundled watch app is the minified release build, signed with the same key as the phone
  app (see "Release signing"). A watch app signed with another key refuses the update; the
  watch then says so, and the fix is to uninstall it on the watch once and install again.

## Updating the watch face (no Play Store)

The face is installed with **Watch Face Push** (Wear OS 6), the same mechanism watch face store
apps use. It works like this:

```
 build ─► :watchface APK ─► Google validator ─► token ──┐
                                                         ▼
 phone app (carries APK + token) ──Bluetooth──► watch app ──► Watch Face Push API ──► installed face
```

With **My photo** the phone app builds its own copy first: your photo swapped into the APK,
signed with the phone's key, validated on the phone for a new token (`sync/FacePhotoBuilder.kt`,
see *Your own background photo*).

To ship a face change:
1. Change the face (`watchface.xml` / the generator), then **bump `glucoface.versionCode`** in
   `gradle.properties`. The watch only installs a higher version.
2. Install the `phone` app on your phone (Android Studio, or copy the APK over). There's no need
   to connect to the watch.
3. Press **Install / update watch face on watch**. You'll get "Watch face updated to version N",
   or "already up to date". Your customisations are kept.

Notes:
- Wear OS 6 lets one app hold **one** pushed face. GlucoFace uses that one slot.
- The **watch app** itself still updates with adb / Android Studio (rarely needed), and it
  also carries the face as its *default watch face*, installed along with it.
- If the validator rejects the face and you need a build anyway, add
  `-Pglucoface.skipWatchFacePush=true` (or put `glucoface.skipWatchFacePush=true` in
  `gradle.properties`). That build carries no face.
- The face is signed with its **own key**, separate from the apps' key, as Watch Face Push
  expects: the `watchface` key in the release keystore. Without a release keystore the first
  build creates a personal one in `~/.android/glucoface-watchface.jks`. **Keep whichever you
  use**: a face already on the watch can only be updated with the same key.

## The phone app

A short launch animation plays when the app starts (the theme's fox comes together from dots; tap to skip).
Five tabs at the bottom:
- **Home**: the current reading, a graph (3 / 6 / 12 / 24 h), time in range for 24 h, the
  watch's battery and connection, and **Style watch face** / **Sync now**.
- **Face**: the watch face builder (see below), the 5 places you can change (Complications), a
  button that shows you the way to the watch's editor, and a one-line watch app / face version
  with **Update**.
- **Alerts**: turn watch alerts on or off (while off, a red card says plainly that nothing alerts,
  urgent low included), snooze all alerts at the top (30 min / 1 h / 2 h; while snoozed it shows
  until when, the minutes left and **End snooze**), set the low / high / no-data levels (tap a
  value and turn the dial, or type it), pick each alert's vibration and see the last alerts with
  what you did about them (snoozed, dismissed, back in range).
- **Data**: source (xDrip+ or Nightscout), units, target range (tap a field for the dial), the watch battery over 3 days.
  It saves by itself (3.3) and never saves a range or address that isn't valid.
- **App** (3.3): theme, glucose colours, the app language (Auto · English · Lietuvių · Русский), export / import of
  all settings, and versions.

Swipe left or right to move between the tabs, or tap one: it opens with a circle growing from it.
With Android's *Remove animations* on,
screens switch at once. Fonts: Space Grotesk, Space Mono and Doto (SIL Open Font License).

### Themes

**App → Theme** picks the look; only colours, icons and the background art change, never the layout.
The logo follows the theme as well: a curled fox, flat on Simple, in dots on Cosmic, in lines on
Orrery. Turn on **App → App icon follows the theme** to give the home-screen icon the same look. It
is off at first, because some launchers drop the icon from the home screen when it changes; it
changes when you leave the app, one icon per look. Android's themed (one-colour) icons work too.
The watch app always has the Cosmic icon.
**App → Glucose colours** picks one of four sets (Cosmic fox, Classic, Colour-blind, Soft) for the app,
its widgets and the watch app; light themes use darker versions. The watch face keeps its own
(Face → Glucose).
Pick one of three looks, then **Auto**, **Dark** or **Light** (Auto follows the phone's dark mode):
- **Simple**: a calm, ordinary look with no decoration: plain background, no star or orbit art,
  no dot grids or hard shadows, plain numbers instead of the dot-matrix font, grey lines and one
  indigo accent.
- **Cosmic** (the default, on Auto): the violet starfield, or the same in peach and violet when light.
- **Orrery**: black or white with star dust and thin orbit line art.

The glucose card, graphs and widgets follow the theme too. On light themes the range colours
(low / in range / high) are darker, so they stay readable on the light cards. The watch app and
tiles follow the look at once, but always on a black background (OLED), so Auto is dark there;
alerts, charging and always-on stay black.

### Home-screen widget (3.0)

Long-press the home screen → Widgets → GlucoFace. Three sizes: **small 2×1** (value and arrow),
**medium 2×2** (adds a small 3 h graph) and **wide 4×2** (adds a larger graph, the range tag and time in range). They
redraw only when a new reading arrives (and once when it turns old), so they cost no battery
in between. Tap a widget to open the app.

### Languages

The phone app, the watch app and its tiles speak English, Lithuanian and Russian. They follow
the phone's and the watch's language; on Android 13+ you can also pick the language for
GlucoFace alone (Settings → Apps → GlucoFace → Language). The watch face itself shows only
numbers, arrows and the date, which comes from the watch in its own language.

For developers: code writes English and wraps it in `tr("…")` (`shared/.../i18n/I18n.kt`); the
translations are in `StringsLt.kt` and `StringsRu.kt`, keyed by the English text. `I18nTest`
fails when a `tr("…")` in the phone or watch code has no Lithuanian or Russian text, so add
both when you add a text.

### Alert vibrations
Tap an alert's pattern (Alerts tab) to open **Vibration**:
- presets: Long pulses, Heartbeat, Rising, Double tap, SOS pulses, Flutter, each at **soft /
  normal / strong**;
- **record your own**: tap the soft, medium or strong zone to add a buzz, hold a zone for a
  longer one (up to 1 s). A pattern can be at most **4 s**, and a **battery budget** (strong
  buzzes cost more than soft ones) stops the recording when it is full ("FULL · BATTERY-SAFE");
- **Feel it on watch** plays it on your wrist right away.

**Urgent low** (below 3.1 mmol/L) always plays at full strength and comes through even when
alerts are snoozed. Watches without strength control play the same rhythm at one strength.

## The watch app

Open **GlucoFace** from the watch's app list, a tile, or tap the glucose value on the face.
Four round screens; turn the bezel or swipe, and each one snaps into place:
1. **Now**: the reading, trend, delta, source and age, the range as a tag.
2. **Graph**: the last 3 h (dots coloured by range) and time in range today.
3. **Watch battery**: level, drain rate, time left, 24 h chart, GlucoFace wakeups.
4. **Actions**: Sync now, Feel vibration, Snooze 30 min, Update (when the phone delivered a newer
   app), versions.

With Nightscout as the source, Sync fetches right away. Otherwise it redraws with the latest
stored reading. Since 2.9 the app follows the design file: a quiet starfield behind the normal
screens (alert, charging and always-on screens stay pure black), every element on a fixed line
of the round screen, page dots, a short tick and a lilac press state on every button, and Sync
showing Syncing… then Synced ✓ or No answer.

**Alerts** fill the screen (also with the display off): the value in its colour, **Snooze**
(turn the bezel to pick 15 min / 30 min / 1 h / 2 h, tap to set) and **OK**. A no-data alert
offers **Retry**. The alert notification keeps its 30 / 60 min snooze buttons. The screen always labels the
latest reading (LOW / HIGH / URGENT LOW / NO DATA, redrawn every 30 s) and closes itself once
glucose is back in range; before 2.8.7 a screen left open could say HIGH over a low reading.

Since 2.9 the alert screen also closes after a while without a touch (1 min by default; 30 s /
1 min / 2 min on the phone's Alerts page, a ring counts down) and when the display goes off, so
the lock screen shows the watch face, not the alert. The alert itself stays active until glucose
is back in range, you snooze or tap OK; the tile and the face keep showing it.

**While the watch charges** (phone, Alerts page): no vibration by default (alerts still show,
the phone keeps alerting), with an option to let an urgent low (below 3.1 mmol/L) still
vibrate. The face switches to a **charging face**: a ring of dots fills with the battery, the
time in big dot digits, glucose and the battery percentage; always-on shows it still. It can be
turned off there too.

### Tiles
Swipe from the watch face to add them (long-press a tile → add):
- **Glucose**: the reading in dot-matrix digits, delta and reading time, a 2-hour sparkline,
  time in range as a ring around the edge, and **Sync**. While an alert is going on it turns into
  the alert, with **30 min** / **1 h** snooze buttons.
- **GlucoFace actions**: Snooze (or end the snooze), Sync, Vibrate (try the alert patterns),
  watch Battery.

Tile buttons work in the background, without opening the app. Tiles cost nothing while
shown: the watch app sends a new tile only when something changes (a reading, settings, an
alert, a snooze). Tiles can't load fonts, so the digits are images
(`wear/tools/make_tile_images.py` renders them from the Doto font).

### Checking versions
Both apps show what's installed, which helps after an update:
- **Phone app → App → About**: phone app version, the watch face version it carries, and what the
  watch reports (watch app version + installed watch face version).
- **Watch app → Sync & update screen**: its own version and the installed watch face version.

The phone app, watch app and watch face always carry the same version number, set once in
`gradle.properties` (`glucoface.versionCode` / `glucoface.versionName`).

The watch reports its versions when you open GlucoFace on the watch, press **Sync now**, save
settings, or install a face.

## Data source setup (phone app)

Open **GlucoFace** on the phone:

**xDrip+ (recommended: no polling, lowest battery use)**
1. In GlucoFace select *xDrip+*, then save.
2. In xDrip+ go to Settings → Inter-app settings, then:
   - turn on **Broadcast locally**
   - set **Identify receiver** to `com.g3rww.glucoface` (the phone app's Data tab has a Copy button for it)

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

**Graph:** at the top of the phone app; tap it to switch between 3, 6, 12 and 24 h. **Sync now**
also fetches the last 24 h from xDrip+ (web service) or Nightscout and sends it to the watch, so
the graph is full right after installing.

**Alerts on the watch** (off by default): turn on *Vibrate on the watch…*, set *Alert below*
(default 3.9 mmol/L), *Alert above* (default 13.9 mmol/L) and *No-data alert after* (default
20 min, 0 = off), then **Save**. On the watch, allow GlucoFace notifications when asked (open
the watch app once). Each alert type has its own vibration rhythm: lows long, highs short.
- Low repeats every 15 min, high every 60 min, until back in range or snoozed.
- Below **3.1 mmol/L** (55 mg/dL) it alerts every 5 min **even while snoozed**.
- Snooze 30 or 60 min from the alert's buttons, or 30 min from the watch app.
- These are a convenience, not a replacement for xDrip+ / CGM alarms.

**Backup:** App → **Export** saves source, units, range, alerts and Nightscout details, the look on
your watch and (3.3) your own presets with their photos to a JSON file (it contains your Nightscout
token, keep it private). **Import** asks first: settings and the current look are replaced, the
presets in the file are added and yours stay. Older backup files still import; they hold no
presets. Complications you picked in the watch's own editor are stored on the watch and aren't part of it.

**Animations:** the phone app has a moving starfield behind the settings (parallax when you
scroll, the odd shooting star), sections slide in, the fox logo floats, graphs draw from left to
right, and buttons give a little when pressed. It runs only while the app is on screen, at about
30 fps, and stops entirely if Android's *Remove animations* setting is on. The watch app pops the
value in and draws its graphs when opened. On the watch face, the glucose ring and range-bar
marker glide to each new reading (0.8 s, once per reading), and the animated Cosmic fox background
plays once per wake. Nothing on the face loops, so the battery cost is negligible.

**Theme:** the phone and watch apps use the *Cosmic fox* look (deep space, orbit lilac from the
logo, star cyan). The watch face has matching *Cosmic fox* options for background, accent and
glucose colours. Colours have one job each: lilac only marks things you can tap; glucose uses
red (low), cyan (in range) and yellow (high), which appear nowhere else. Low and high differ in
lightness as well as hue, so they stay apart with red-green colour blindness.

## Watch face builder (phone app)

You style the face in the GlucoFace phone app, not in the watch maker's app: **GlucoFace →
Face** tab. You get a live preview (chips under it try low, in range, high and no data, and
show the slots), **Save this look** under it, the options in five tabs (**Presets**, **Clock**,
**Glucose**, **Look**, **Complications**), and each change is on the watch a moment later. While
you scroll, a small preview with the save button stays on top, so each font or colour shows at once.

| Option | Choices |
|--------|---------|
| Clock | Digital · Analog · Analog + digital |
| Font | System · Digital · Tall · Mono · Rounded · **Dot matrix** · **Pixel** · **Brutal** · **Neon (cosmic)** · **Wide (space)** · **Hairline**: the time, and also GlucoFace's own texts (glucose number, delta / age, date) unless you switch that off on the Glucose tab |
| Hands | Classic · Slim · Outline · Lollipop · **Dot matrix** (hands made of dots) · **Brutal slab** (square blocks, cut-out window, square cap) · **Comet** (fading tail, glowing head) · **Orbit** (no hands: hour and minute are planets on two orbits) · **Orbit · dots** (Orbit drawn in dots: dotted orbits, dot clusters for hour and minute) (analog styles) |
| Colours | 16 preset accents (Mint · Ice · Amber · Rose · Violet · White · Cosmic fox · Coral · Orange · Lemon · Lime · Teal · Sky · Periwinkle · Orchid · Sand), or **any colour** with the **RGB** wheel: set the accent (time, minute hand, markers), the seconds and the hour hand separately. **Colours from my photo** offers 3–5 palettes taken from your photo. Glucose colours never follow the photo |
| Background | Black (best battery) · Gradient · **My photo** (turn it on here, then pick the photo on the watch, see *Your own background photo*) · **Animated** · **Cosmic fox** (starfield with a fox constellation) · **Cosmic fox (animated)** (the constellation draws itself when the watch wakes, then holds still) |
| Glucose number | **Large** · **Large + range bar** (red/green/amber bar with a dot showing where you are) · **Compact** (value and delta on one line) |
| Glucose colours | Classic (red/green/amber) · Colour-blind friendly · Soft · White in range · Night (dimmed) · Cosmic fox (red / cyan / yellow) |
| Glucose ring | Off · **Top gauge** (arc along the top edge with a marker in the current colour) · **Halo** (thin ring round the edge in the current glucose colour). Hidden in always-on. |
| Seconds | off / on (off is better for battery). Drawn in your hand style in the seconds colour (a light tint of the accent unless you set your own) (a lit dot running round a dotted ring for Orbit · dots); digital seconds use your font |
| Night dimming | Off · 22:00–07:00 · 23:00–06:00 · 21:00–06:00 · Always (always-on is dim already) |

Your look is included in **Export settings** and restored by **Import settings**.

**How it works.** Android lets only the system face editor change a face's own options, so the
face has none. Instead the look travels with the glucose data: the phone sends it to the watch
app, and the GlucoFace complication packs it into its RANGED_VALUE *min* / *max*
(`shared/FaceStyle.kt`; the value is still the glucose zone). The face decodes those numbers and
draws background, clock, hands and ring from them. The three face colours ride in the same
complication's colour list (`RANGED_VALUE_COLORS`, read with `extractColorFromColors`, Watch Face
Format 4 / Wear OS 6); a flag in *max* tells the face they are there, so an older watch app still
gets the old fixed colours. The photo is different: it is built into the face itself (see
*Your own background photo*), so only a photo change reinstalls the face. So:
- keep the **glucose slot** set to *Glucose (GlucoFace)*. With another source in that slot the
  face falls back to a plain digital look;
- the look changes only while the watch app runs normally (no extra wakeups: it is sent once,
  then reused with every reading);
- **other apps' complications can't follow your font or accent**: a watch face can't hand its
  style to another app's slot, so they keep the watch's own font. GlucoFace's texts do follow it.

### Presets (2.9, easier in 3.3)
The Face page opens on **Presets**: yours first, then GlucoFace's own looks (Cosmic, Midnight, My
photo, Analog, Orbit, Night). **Save this look** (under the preview, on every tab) keeps the whole
look (clock, hands, fonts, colours, background, the items the face draws, and the photo of a photo
preset); when the look already is a preset, its name shows instead. Tap a preset to use it: an
**Undo** bar brings your earlier look back, saved or not, until you change something else or leave
the tab. **⋮** on one of yours: Rename, Replace with current look, Delete (asks first; the face on
the watch stays as it is).

### Items drawn by the face (2.9)
**Complications** tab (was Slots): one list of the 5 places you can change, numbered as on the
preview. Tap one to pick what it shows. Places 4, 5, 1 and 2 (left side / right side / bottom left /
bottom right) can show battery, steps, heart rate or weather drawn by the face
itself, in your font and accent, instead of the system complication. The item sits exactly where
the slot draws, so set that slot to **Empty** in the watch's Customise screen (the app reminds
you which one) or both show on top of each other. The battery item showed "Error" in 2.9; fixed
in 2.9.1.

### Force update watch face (2.9)
Face page, under Update: **Force update watch face** builds the face again (with your photo
when "My photo" is on), removes and adds it on the watch even at the same version, and shows a
report: what the watch had, each build step, and the watch's answer (installed or not, active or
not). If the photo build fails, it says at which step and why, and sends the face without the
photo so the watch always has a working face. Complications you changed go back to their
defaults.

## Customising on the watch

On the watch (long-press the face → **Customise**) you pick **complications** (tap any slot to
change its data source, or set it to *Empty* to hide it) and your **background photos**.

Complication slots:

| Slot | Position | Default | Shows |
|------|----------|---------|-------|
| G Glucose | covers the whole screen (the face is drawn inside it, see below) | Glucose (GlucoFace) | value + trend, delta + age, colour by range, optional ring |
| 1 / 2 Bottom left / right | below the time | watch battery / steps | short text or a value with a bar |
| 3 Bottom | lowest line | next calendar event | long text |
| 4 Left side | tall slot left of the time | empty: pick your **weather** app | icon (in a progress ring for ranged values), big value, title |
| 5 Right side | tall slot right of the time | heart rate | same as 4 |

Six slots (a face may have eight). 2.9.1 merged the old edge arcs (4 / 5) with the small upper
slots (6 / 7) into the two big side slots, so complications set there before may need setting
once more. Wear OS has no built-in weather source, so slot 4 starts empty: Customise → tap the
left slot → pick your weather app. The phone app's Face tab shows the slots on its preview (**Show slots**).

Tapping the face anywhere outside the other slots opens GlucoFace: the glucose slot has to cover
the whole screen, because the watch's renderer (at least on Galaxy watches) only draws a slot inside its tap area.

Any complication works in the side slots, including Glucose (GlucoFace), e.g. as a second,
compact glucose readout.

Glucose colours (Classic theme): **red** = below range, **green** = in range, **amber** =
above range, **grey** = no reading for 11+ min. Other themes swap these colours. *Colour-blind
friendly* uses vermillion / sky blue / yellow (Okabe–Ito based). *White in range* only colours
out-of-range values. *Night* is dimmed. Under the value you see the delta and the reading's age,
e.g. `+0.2 3m`.

### Your own background photo
1. In the phone app's Face tab, turn on **Background → My photo**.
2. Pick the photo on the watch: long-press the face → **Customise** → **Background photos**. Or on
   the phone in Samsung's **Galaxy Wearable** app: Watch faces → GlucoFace → Customise.

You can pick several: a tap or waking the watch shows the next one, every third time.

**Choose a photo for the preview** in GlucoFace is for the live preview and *Colours from my
photo*. GlucoFace also builds that photo into the face (about a minute), but it may not show on your
watch, so pick it on the watch too. Photos picked on
the watch always come first.

For developers, the build does what watch face store apps do:
1. it takes the face this app carries and swaps its built-in photo (`bg_photo`) for yours;
2. signs it with a key made on your phone (kept in the app's private files);
3. runs Google's Watch Face Push validator on the phone, which issues the install token;
4. the watch app installs it with Watch Face Push.

Only a new photo (or a new face version) does this; colours, clock and hands still change
instantly. The first photo face replaces the stock face, which is signed with another key, so the
watch reinstalls the face once: complications you changed go back to their defaults, and you may
have to pick GlucoFace again (long-press the face). If the phone app is reinstalled it makes a
new key, and the same one-time reinstall happens.

History: 2.6–2.8.4 sent the photo through a hidden complication, which the Galaxy Watch renderer never
drew; 2.8.5 went back to the editor's photos only; 2.8.6 also builds the app's photo in; 3.3 points to
the editor first.

### Fonts
The time fonts are Google Fonts under the SIL Open Font License: Orbitron, Bebas Neue, Space
Mono, Comfortaa, Doto (dot matrix), Silkscreen (pixel), Rubik Mono One (brutal), Monoton (neon),
Michroma (wide) and Bungee Hairline. They are bundled in `watchface/src/main/res/font/` (and the
phone's preview), cut down by `watchface/tools/subset_fonts.py` to Latin letters (Lithuanian
included), digits and symbols; the script draws trend arrows into fonts that have none, matched
to each font's stroke (about 260 KB together). Licences are in `watchface/fonts/`.

### Your own GIF
WFF has no picker for animated images, so a GIF has to be bundled into the APK:
1. Replace `watchface/src/main/res/drawable/bg_anim.gif` with your GIF. Keep the same file
   name. It is stretched to fill the screen, so **300×300** is plenty.
2. Keep it small: the watch decodes **every frame** into memory when the face loads
   (width × height × 4 bytes × frames). 300×300 × 12 frames ≈ 4 MB. A 450×450 GIF with
   60 frames would be ≈ 49 MB, which makes the face slow to load and can get it killed.
   Aim for ≤ 15 frames and ≤ 64 colours.
3. Bump `glucoface.versionCode` in `gradle.properties`, reinstall the phone app, press
   **Install / update watch face**, and pick *Background → Animated* in the builder.

### Changing the layout
Everything visual lives in `watchface/src/main/res/raw/watchface.xml`, on a 450×450 canvas
that the system scales to the real screen (438×438 on the Watch8 Classic, other sizes on other
watches).

That XML is **generated** by `watchface/tools/generate_watchface.py`, because the colour and
style branches are repetitive. Edit the script, then regenerate from the project root:

```
python3 watchface/tools/generate_watchface.py watchface/src/main/res/raw/watchface.xml
```

Everything style-dependent is drawn **inside** the glucose complication (slot 0, full screen,
bottom of the Scene), because only there can the face read the style the builder sent. Its
`BoundingBox` must be the full screen too: the watch clips a slot's drawing to it (with a box
around the number alone, only that box showed). Options
are combined with flat `Condition` expressions on the decoded fields, e.g. "seconds on and
digital clock". Rules the layout relies on:
- `ComplicationSlot`s must sit **outside** `Condition`s, at most 8 in total;
- every supported complication type needs its own `<Complication>` block;
- field order and radixes in the script's `CODE1` / `CODE2` must match `shared/FaceStyle.kt`.

## Checking the watch face XML

Every phone or watch app build runs Google's **Watch Face Push validator** on the face
(`./gradlew :watchface:packageWatchFacePush` runs only that step). It checks the XML against
the Watch Face Format schema, the package name and the APK contents. A failure stops the build
and lists each problem. The standalone WFF validator is also available at
<https://github.com/google/watchface>.

## Releases and signing

**Versions.** `gradle.properties` holds the one version for all three APKs
(`glucoface.versionCode`, `glucoface.versionName`). Bump both for every change that ships.

**Keys.** Updates only install over an APK signed with the same key, so all official builds use
one release keystore with two keys: `glucoface` (phone and watch app, which must share a key)
and `watchface` (the face; Watch Face Push wants a different key). Create it once on Windows:

```powershell
.\tools\new-release-key.ps1
```

It writes `%USERPROFILE%\.android\glucoface-release.jks` and `keystore.properties` (git-ignored),
so Android Studio and `gradlew` sign with it, debug builds included. Back up the `.jks` and its
password: lose them and installed apps can't be updated any more. Without a keystore, builds use
the Android Studio debug key and a personal face key in `~/.android`, which is fine for a fork
or for trying things out, but those builds can't update official releases (and vice versa).

**Publishing a release.** Add two repository secrets on GitHub (Settings → Secrets and
variables → Actions): `GLUCOFACE_KEYSTORE_BASE64` (the script puts it on the clipboard) and
`GLUCOFACE_KEYSTORE_PASSWORD`. Then, after the version bump is merged into `Main`:

```powershell
git checkout Main; git pull
git tag v2.4; git push origin v2.4
```

`.github/workflows/release.yml` checks the tag matches `versionName`, runs the tests, builds and
signs, and publishes `GlucoFace-<ver>-phone.apk`, `GlucoFace-<ver>-watch.apk` and
`SHA256SUMS.txt`. Every pull request is also built and tested by `.github/workflows/build.yml`.

## Troubleshooting

- **"Watch face failed Watch Face Push validation"** while building: the list under it names
  each problem in `watchface.xml`. Fix it in the generator and regenerate. Needs internet the
  first time, to download the validator from Google Maven and one helper from JitPack.
  Since 2.9 the build runs the validator with its own XML schema checker (Xerces, XSD 1.1), the
  same one the phone app runs when it builds the face with your photo. Before, the build used
  the JDK's checker, which let through a face the phone then rejected: on 2.8.6–2.8.7 "My photo"
  never reached the watch. To see the exact line, validate the XML against the schema in the
  validator's `watch_face_format_validation/docs.zip` (version 4) with Xerces' XSD 1.1 factory.
- **"My photo" closes the phone app / the photo never arrives** (2.8.6–2.8.7): fixed in 2.9.
  The face failed the phone's validator (see above), and an Error thrown while building it was
  not caught. Now every failure is reported with its step ("Building the face with your photo
  failed while validating: …"); use **Force update watch face** to see the whole story.
- **"No watch with the GlucoFace watch app is connected"** although the watch app is installed
  (2.9): fixed in 2.9.1. AGP 9's resource shrinker removed the watch app's
  `android_wear_capabilities`, the tag the phone looks for, from release builds. The watch app
  now keeps it via `wear/src/main/res/raw/glucoface_keep.xml`, and the phone build fails if the
  bundled watch app lacks it. Install 2.9.1 on the phone, then the watch app (Face page →
  Install the watch app), once.
- **The photo build** runs in the background since 2.9.1: you can leave the app, and the watch
  keeps the current face until the new one is installed.
- **The watch shows a system face instead of GlucoFace**: run **Force update watch face** on the
  phone's Face page; its report says whether the face is installed and active on the watch. If
  it is installed but not active, long-press the watch face → GlucoFace. For a log, connect the
  watch over Wireless debugging and run
  `adb logcat -d -b crash,main | Select-String "GlucoFace|WatchFace|wff"` (PowerShell).
- **"Watch face install failed: …"**: the message names the exception and error code. The
  watch logs details under the tag `GlucoFaceFacePush`:
  `adb logcat -s GlucoFaceFacePush`. If the face was installed earlier with a different key,
  remove it first: `adb uninstall com.g3rww.glucoface.watchfacepush.glucoface`.
- **Install fails with `INSTALL_FAILED_TEST_ONLY`** (watch logcat): Android Studio marks APKs
  built with Run as test-only, and Watch Face Push refuses those. `gradle.properties` turns this
  off (`android.injected.testOnly=false`), and the build stops with an explanation if a test-only
  face slips through. If it does, run `gradlew :watchface:packageWatchFacePush` once from a terminal.
- **"No watch with the GlucoFace watch app is connected"**: install the `wear` app on the
  watch and keep the watch connected to the phone.
- **"This watch needs Wear OS 6"**: Watch Face Push only exists on Wear OS 6+. On older
  watches install the face directly: `./gradlew :watchface:installRelease`.

- **Editor changes show in the preview but not on the face.** Wear OS caches a face's
  options and slot bindings per installed instance. After reinstalling a changed
  `watchface.xml`, long-press the face, swipe it up to remove it from your favourites,
  add GlucoFace again with **+**, and only then customise it. On the emulator, a
  cold boot (Device Manager → ⋮ → Cold Boot) also clears stale state.
- **The editor won't re-apply a slot's default after reinstalling.** A slot that already has a data
  source keeps it. Tap the slot in the editor and pick the source you want.

- **Builder changes don't show on the watch.** The look arrives through the glucose
  complication, so the glucose slot must be *Glucose (GlucoFace)* and the watch app must be
  1.7 or newer (the phone app updates it). It redraws with the next reading at the latest; the
  watch also has to be reachable (Bluetooth or Wi-Fi). A plain digital face with a white number
  means another source is in the glucose slot.
- **The glucose slot is empty or shows "---".** Long-press → Customise → tap the glucose
  slot → choose **Glucose (GlucoFace)**. Wear OS may ask once for permission to show its data.
- **No data on the watch.** Open GlucoFace on the watch. If it says "No reading yet", check the
  phone app's status line. If the phone has a value but the watch doesn't, make sure both apps
  came from the same build/keystore.
- **xDrip+ values don't arrive.** Re-check *Identify receiver* (`com.g3rww.glucoface`), and that
  battery optimisation on the phone isn't restricting GlucoFace.
- **Nightscout values arrive late.** Phone Doze can delay inexact alarms by several minutes
  when the phone has been idle for a long time. xDrip+ broadcast mode has no such delay.
