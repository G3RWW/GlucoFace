package com.g3rww.glucoface.shared

/** Wearable Data Layer paths and keys shared by the phone and watch apps. */
object DataPaths {
    const val PREFIX = "/glucoface"
    const val READING = "$PREFIX/reading"
    const val SETTINGS = "$PREFIX/settings"

    /** Watch Face Push: phone streams the face APK over a channel, watch replies with a message. */
    const val FACE_CHANNEL = "$PREFIX/face"
    /** Short status texts from the watch (face/app updates), shown as toasts on the phone. */
    const val FACE_RESULT = "$PREFIX/face-result"

    /** Watch app self-update: phone streams the wear APK (int format, long versionCode, APK bytes). */
    const val APP_CHANNEL = "$PREFIX/app"

    /** Capability the watch app advertises (wear/src/main/res/values/wear.xml). */
    const val WATCH_APP_CAPABILITY = "glucoface_watch_app"

    /** Package of the pushed watch face (must be "<watch app package>.watchfacepush.<name>"). */
    const val FACE_PACKAGE = "com.g3rww.glucoface.watchfacepush.glucoface"

    /** Watch app + installed face versions, published by the watch for the phone's About section. */
    const val WATCH_INFO = "$PREFIX/watch-info"
    const val KEY_APP_VERSION_NAME = "appVersionName"
    const val KEY_APP_VERSION_CODE = "appVersionCode"
    const val KEY_FACE_VERSION = "faceVersion" // -1 = face not installed
    const val KEY_FACE_PHOTO = "facePhoto"     // stamp of the photo in the face, 0 = stock face, missing = watch app < 2.8.6
    const val KEY_STYLE_LAYOUT = "layout"
    const val KEY_STYLE_COLORS = "colors"       // FaceStyle.colorsText: own accent / second / third colours

    /** Version of the face transfer stream format. */
    const val FACE_STREAM_FORMAT = 1
    /**
     * Format 2 (watch app 2.8.6+) adds a long photo stamp after versionCode: the face carries the
     * phone's photo (signed with the phone's key) when non-zero, else it is the stock face.
     */
    const val FACE_STREAM_FORMAT_PHOTO = 2
    /**
     * Format 3 (watch app 2.9+): the same fields as format 2, sent by "Force update watch face":
     * the watch installs it even when it already has this version (remove and add again), and
     * answers with what it found and did, step by step.
     */
    const val FACE_STREAM_FORMAT_FORCED = 3

    const val KEY_MGDL = "mgdl"
    const val KEY_TIMESTAMP = "ts"
    const val KEY_DIRECTION = "dir"
    const val KEY_DELTA = "delta"
    const val KEY_HAS_DELTA = "hasDelta"
    const val KEY_SOURCE = "src"

    /** Send time; makes a manual re-sync count as a change so the watch is notified. */
    const val KEY_SENT_AT = "sentAt"

    const val KEY_DATA_SOURCE = "dataSource"
    const val KEY_UNIT = "unit"
    const val KEY_LOW = "low"
    const val KEY_HIGH = "high"
    const val KEY_NS_URL = "nsUrl"
    const val KEY_NS_TOKEN = "nsToken"
    const val KEY_WATCH_FALLBACK = "watchFallback"
    const val KEY_ALERTS = "alerts"
    const val KEY_ALERT_LOW = "alertLow"
    const val KEY_ALERT_HIGH = "alertHigh"
    const val KEY_ALERT_NO_DATA = "alertNoData"
    const val KEY_VIB_URGENT_LOW = "vibUrgentLow"
    const val KEY_VIB_LOW = "vibLow"
    const val KEY_VIB_HIGH = "vibHigh"
    const val KEY_VIB_NO_DATA = "vibNoData"
    const val KEY_QUIET_CHARGING = "quietCharging"
    const val KEY_URGENT_CHARGING = "urgentCharging"
    const val KEY_ALERT_SCREEN_SEC = "alertScreenSec"
    const val KEY_THEME = "appTheme"
    const val KEY_ZONE_COLORS = "zoneColors"
    const val KEY_CUSTOM_PATTERN = "customPattern"

    /**
     * Commands from the phone to the watch app (message, UTF-8 payload):
     * "snooze:<minutes>" (0 = end the snooze), "vibrate:<pattern>" (VibrationPattern.encode),
     * "sync" (watch re-reads the latest data), "customise" (watch shows how to edit its slots).
     */
    const val COMMAND = "$PREFIX/command"
    const val CMD_SNOOZE = "snooze:"
    const val CMD_VIBRATE = "vibrate:"
    const val CMD_SYNC = "sync"
    const val CMD_CUSTOMISE = "customise"

    /** Recent alerts (AlertLog string) and snooze state, watch -> phone. */
    const val ALERT_LOG = "$PREFIX/alert-log"
    const val KEY_LOG = "log"
    const val KEY_SNOOZED_UNTIL = "snoozedUntil"

    /** Recent readings for the graph (GlucoseHistory string), phone -> watch on "Sync now". */
    const val HISTORY = "$PREFIX/history"
    const val KEY_POINTS = "points"

    /** Watch face look from the phone's face builder (FaceStyle codes). */
    const val FACE_STYLE = "$PREFIX/face-style"
    const val KEY_CODE1 = "code1"
    const val KEY_CODE2 = "code2"
    /** Old photo item (2.6 to 2.8.4); the phone deletes it, photos are now picked on the watch. */
    const val FACE_PHOTO = "$PREFIX/face-photo"

    /** Watch battery log (BatteryLog string) + GlucoFace wakeups, watch -> phone. */
    const val BATTERY = "$PREFIX/battery"
    const val KEY_SAMPLES = "samples"
    const val KEY_WAKES_24H = "wakes24h"
}
