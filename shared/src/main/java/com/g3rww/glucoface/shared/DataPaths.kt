package com.g3rww.glucoface.shared

/** Wearable Data Layer paths and keys shared by the phone and watch apps. */
object DataPaths {
    const val PREFIX = "/glucoface"
    const val READING = "$PREFIX/reading"
    const val SETTINGS = "$PREFIX/settings"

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
