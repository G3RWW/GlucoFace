package com.g3rww.glucoface.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.Wearable
import java.io.File

/**
 * Background photo picked in the phone app's face builder. The face shows it through the
 * glucose complication's small image, so it is kept small (the complication data, photo
 * included, crosses a binder call on every update).
 */
object FacePhoto {

    private const val FILE = "face_photo.jpg"
    private const val SIZE = 256

    @Volatile private var cached: Pair<Long, Icon>? = null

    fun has(context: Context): Boolean = File(context.filesDir, FILE).let { it.exists() && it.length() > 0 }

    /** Runs on the listener's background thread. */
    fun receive(context: Context, asset: Asset?) {
        val file = File(context.filesDir, FILE)
        if (asset == null) {
            file.delete()
        } else {
            // Write to a temp file first so a failed transfer never leaves half a photo.
            val tmp = File(context.filesDir, "$FILE.part")
            val response = Tasks.await(Wearable.getDataClient(context).getFdForAsset(asset))
            response.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            check(tmp.length() > 0) { "empty photo" }
            tmp.renameTo(file)
        }
        cached = null
    }

    /** The photo as an Icon, decoded once per change (RGB_565: half the bytes, no alpha needed). */
    fun icon(context: Context): Icon? {
        val file = File(context.filesDir, FILE)
        if (!file.exists()) return null
        val stamp = file.lastModified()
        cached?.let { (time, icon) -> if (time == stamp) return icon }
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        val bitmap = if (decoded.width > SIZE || decoded.height > SIZE) {
            Bitmap.createScaledBitmap(decoded, SIZE, SIZE, true)
        } else decoded
        return Icon.createWithBitmap(bitmap).also { cached = stamp to it }
    }
}
