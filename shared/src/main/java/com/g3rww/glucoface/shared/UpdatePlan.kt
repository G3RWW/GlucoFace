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

    /**
     * What a watch reported, or null if it never did. [facePhoto]: stamp of the photo built into
     * its face (0 = stock face), null if the watch app is too old to take a photo face.
     */
    data class WatchVersions(val app: Long, val face: Long?, val facePhoto: Long? = null)

    /**
     * @param photo stamp of the photo the face should show (0 = none). A face with another photo
     *   is sent again, once the watch app can take photo faces.
     */
    fun next(bundledApp: Long?, bundledFace: Long?, watch: WatchVersions?, photo: Long = 0): Step = when {
        bundledApp != null && (watch == null || watch.app < bundledApp) -> Step.SEND_APP
        watch == null -> Step.WAIT_FOR_REPORT
        bundledFace != null && (watch.face ?: -1L) < bundledFace -> Step.SEND_FACE
        bundledFace != null && photo != 0L && watch.facePhoto != null && watch.facePhoto != photo -> Step.SEND_FACE
        bundledApp == null -> Step.NO_APP_BUNDLED
        else -> Step.UP_TO_DATE
    }
}
