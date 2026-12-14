package com.g3rww.glucoface.shared

/**
 * What the phone should send a watch next, from the versions the phone carries and the ones
 * the watch reported. Pure, so every case is covered by UpdatePlanTest.
 *
 * Order matters: the watch app first (a new app may be needed to install a new face), the
 * face once the watch reports the new app. A watch that never reported still gets the app:
 * skipping it is how an old watch app once stayed old while the phone said "up to date".
 */
object UpdatePlan {

    enum class Step {
        /** Send the bundled watch app. */
        SEND_APP,
        /** Send the bundled watch face. */
        SEND_FACE,
        /** The watch hasn't reported and there is no app to send: ask it to report. */
        WAIT_FOR_REPORT,
        /** Face is current, but this phone build carries no watch app to compare with. */
        NO_APP_BUNDLED,
        UP_TO_DATE,
    }

    /** What a watch reported, or null if it never did. */
    data class WatchVersions(val app: Long, val face: Long?)

    fun next(bundledApp: Long?, bundledFace: Long?, watch: WatchVersions?): Step = when {
        bundledApp != null && (watch == null || watch.app < bundledApp) -> Step.SEND_APP
        watch == null -> Step.WAIT_FOR_REPORT
        bundledFace != null && (watch.face ?: -1L) < bundledFace -> Step.SEND_FACE
        bundledApp == null -> Step.NO_APP_BUNDLED
        else -> Step.UP_TO_DATE
    }
}
