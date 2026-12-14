package com.g3rww.glucoface.shared

import com.g3rww.glucoface.shared.UpdatePlan.Step
import com.g3rww.glucoface.shared.UpdatePlan.WatchVersions
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdatePlanTest {

    private fun next(app: Long?, face: Long?, watch: WatchVersions?) = UpdatePlan.next(app, face, watch)

    @Test fun watchThatNeverReportedGetsTheApp() =
        assertEquals(Step.SEND_APP, next(19, 19, null))

    @Test fun olderWatchAppGetsTheAppBeforeTheFace() =
        assertEquals(Step.SEND_APP, next(19, 19, WatchVersions(app = 9, face = 14)))

    @Test fun currentAppOlderFaceGetsTheFace() =
        assertEquals(Step.SEND_FACE, next(19, 19, WatchVersions(app = 19, face = 14)))

    @Test fun missingFaceGetsTheFace() =
        assertEquals(Step.SEND_FACE, next(19, 19, WatchVersions(app = 19, face = null)))

    @Test fun everythingCurrent() =
        assertEquals(Step.UP_TO_DATE, next(19, 19, WatchVersions(app = 19, face = 19)))

    @Test fun newerWatchIsLeftAlone() =
        assertEquals(Step.UP_TO_DATE, next(19, 19, WatchVersions(app = 20, face = 20)))

    @Test fun noBundledAppIsReportedNotHidden() =
        assertEquals(Step.NO_APP_BUNDLED, next(null, 19, WatchVersions(app = 9, face = 19)))

    @Test fun noBundledAppStillSendsAnOlderFace() =
        assertEquals(Step.SEND_FACE, next(null, 19, WatchVersions(app = 9, face = 14)))

    @Test fun silentWatchWithoutBundledAppIsAskedToReport() =
        assertEquals(Step.WAIT_FOR_REPORT, next(null, 19, null))
}
