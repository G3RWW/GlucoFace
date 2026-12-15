package com.g3rww.glucoface.complication

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountUpTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.g3rww.glucoface.data.FaceCatchUp
import com.g3rww.glucoface.data.FacePhoto
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseZone
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.ui.StatusActivity
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Serves the latest stored reading. Does no I/O beyond reading SharedPreferences,
 * so each request is a few milliseconds of CPU.
 *
 * RANGED_VALUE (preferred by the GlucoFace watch face):
 *   value = GlucoseZone (0..4) -> face colours the number red / green / amber / grey
 *   text  = "7.4↗"
 *   title = "+0.2 3m"          (age counts up on its own, no wakeups needed)
 *   min / max = the face style picked in the phone app's builder (shared/FaceStyle.kt);
 *               the GlucoFace face decodes it, so the look needs no watch editor
 *   small image = the builder's background photo, when "My photo" is picked
 */
class GlucoseComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val now = System.currentTimeMillis()
        val sample = GlucoseReading(124.0, now - 2 * 60_000, "FortyFiveUp", 4.0, "preview")
        val store = PrefsStore(this)
        return build(type, sample, GlucoseSettings(), store.faceStyle(), now)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val store = PrefsStore(this)
        val reading = store.latestReading() ?: return NoDataComplicationData()
        return build(request.complicationType, reading, store.settings(), store.faceStyle(), System.currentTimeMillis())
    }

    private fun build(
        type: ComplicationType,
        reading: GlucoseReading,
        settings: GlucoseSettings,
        style: FaceStyle,
        now: Long,
    ): ComplicationData? {
        val stale = reading.isStale(now)
        val value = GlucoseFormat.value(reading.mgdl, settings.unit)
        val arrow = if (stale) "" else GlucoseFormat.arrow(reading.direction)
        val delta = if (stale) "" else GlucoseFormat.delta(reading.deltaMgdl, settings.unit)

        val main = plain("$value$arrow")
        val ageWithDelta = age(reading.timestamp, if (delta.isEmpty()) "^1" else "$delta ^1")
        val description = plain(
            tr("Glucose %1\$s %2\$s %3\$s", value, GlucoseFormat.unitLabel(settings.unit), reading.direction ?: "").trim()
        )

        return when (type) {
            ComplicationType.RANGED_VALUE ->
                RangedValueComplicationData.Builder(
                    GlucoseZone.of(reading, settings, now),
                    style.rangeMin(),
                    style.rangeMax(),
                    description,
                )
                    .setText(main)
                    .setTitle(ageWithDelta)
                    .setTapAction(openStatus())
                    .apply {
                        if (style.background == FaceStyle.BACKGROUND_PHOTO) {
                            if (!FacePhoto.has(this@GlucoseComplicationService)) FaceCatchUp.runOnceInBackground(this@GlucoseComplicationService)
                            FacePhoto.icon(this@GlucoseComplicationService)?.let {
                                setSmallImage(SmallImage.Builder(it, SmallImageType.PHOTO).build())
                            }
                        }
                    }
                    .build()

            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(main, description)
                    .setTitle(ageWithDelta)
                    .setTapAction(openStatus())
                    .build()

            ComplicationType.LONG_TEXT ->
                LongTextComplicationData.Builder(
                    age(reading.timestamp, "$value$arrow $delta  ^1".replace("  ", " ")),
                    description,
                )
                    .setTitle(plain(GlucoseFormat.unitLabel(settings.unit)))
                    .setTapAction(openStatus())
                    .build()

            else -> null
        }
    }

    private fun plain(text: String): ComplicationText = PlainComplicationText.Builder(text).build()

    /** "^1" is replaced by the system with the live age ("3m"), re-rendered without waking us. */
    private fun age(timestamp: Long, template: String): ComplicationText =
        TimeDifferenceComplicationText.Builder(
            TimeDifferenceStyle.SHORT_SINGLE_UNIT,
            CountUpTimeReference(Instant.ofEpochMilli(timestamp)),
        )
            .setText(template)
            .setMinimumTimeUnit(TimeUnit.MINUTES)
            .build()

    private fun openStatus(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, StatusActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
