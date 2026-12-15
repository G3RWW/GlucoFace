package com.g3rww.glucoface.complication

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.g3rww.glucoface.data.FaceCatchUp
import com.g3rww.glucoface.data.FacePhoto
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.FaceStyle
import com.g3rww.glucoface.shared.PrefsStore

/**
 * The background photo picked in the phone app, for the GlucoFace face's hidden background slot.
 * WFF only lets a face read an image from SMALL_IMAGE / LONG_TEXT / PHOTO_IMAGE complications,
 * not from the RANGED_VALUE glucose one, so the photo travels here. Empty unless "My photo" is
 * the background. Updated only when the photo or style changes (no update period).
 */
class PhotoComplicationService : SuspendingComplicationDataSourceService() {

    /**
     * Wear OS calls these when a face slot starts / stops using this source. The phone shows
     * whether the photo slot is connected (WatchInfo.photoSlot): a face update can leave the new
     * slot empty, and then the photo is on the watch but the face can't draw it.
     */
    override fun onComplicationActivated(complicationInstanceId: Int, type: ComplicationType) {
        WatchInfo.setPhotoSlot(this, complicationInstanceId, true)
    }

    override fun onComplicationDeactivated(complicationInstanceId: Int) {
        WatchInfo.setPhotoSlot(this, complicationInstanceId, false)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.PHOTO_IMAGE) photo() else null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.PHOTO_IMAGE) return NoDataComplicationData()
        WatchInfo.setPhotoSlot(this, request.complicationInstanceId, true)
        val store = PrefsStore(this)
        if (store.faceStyle().background != FaceStyle.BACKGROUND_PHOTO) return NoDataComplicationData()
        if (!FacePhoto.has(this)) {
            FaceCatchUp.runOnceInBackground(this)
            return NoDataComplicationData()
        }
        return photo() ?: NoDataComplicationData()
    }

    private fun photo(): ComplicationData? = FacePhoto.icon(this)?.let {
        PhotoImageComplicationData.Builder(it, PlainComplicationText.Builder("GlucoFace photo").build()).build()
    }
}
