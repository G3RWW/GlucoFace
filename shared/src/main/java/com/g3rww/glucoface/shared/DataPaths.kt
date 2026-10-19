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

    /** Version of the face transfer stream format. */
    const val FACE_STREAM_FORMAT = 1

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
}
