package com.g3rww.glucoface.tile

import android.content.Context
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.TileService
import com.g3rww.glucoface.R
import com.g3rww.glucoface.ui.StatusActivity
import com.g3rww.glucoface.ui.W
import com.google.common.util.concurrent.ListenableFuture

/**
 * Shared pieces of the two tiles. Tiles are drawn by the system from a layout we hand over, so
 * they cost nothing while shown; we only send a new layout when something changes (a reading,
 * settings, an alert, a snooze), via [refresh]. Tile buttons use LoadAction: the system asks us
 * for a new layout with the button's id, and we act on it right there, in the background,
 * without opening the app.
 */
object Tiles {

    /** Bump when the images change. */
    const val RESOURCES_VERSION = "1"

    fun refresh(context: Context) {
        runCatching {
            val updater = TileService.getUpdater(context)
            updater.requestUpdate(GlucoseTileService::class.java)
            updater.requestUpdate(ActionsTileService::class.java)
        }
    }

    fun <T> done(value: T): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { it.set(value) }

    // ---- digits as images (tiles can't load the Doto font) ----

    private val GLYPHS = mapOf(
        '0' to R.drawable.tile_d0, '1' to R.drawable.tile_d1, '2' to R.drawable.tile_d2, '3' to R.drawable.tile_d3,
        '4' to R.drawable.tile_d4, '5' to R.drawable.tile_d5, '6' to R.drawable.tile_d6, '7' to R.drawable.tile_d7,
        '8' to R.drawable.tile_d8, '9' to R.drawable.tile_d9, '.' to R.drawable.tile_ddot, '-' to R.drawable.tile_ddash,
    )

    private fun glyphId(c: Char) = "g" + when (c) { '.' -> "dot"; '-' -> "dash"; else -> c.toString() }

    fun resources(): ResourceBuilders.Resources {
        val b = ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION)
        for ((c, res) in GLYPHS) {
            b.addIdToImageMapping(
                glyphId(c),
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(ResourceBuilders.AndroidImageResourceByResId.Builder().setResourceId(res).build())
                    .build(),
            )
        }
        return b.build()
    }

    /** "7.4" drawn with the dot-matrix digit images, tinted [color]; [height] in dp. */
    fun number(value: String, height: Float, color: Int): LayoutElement {
        val row = Row.Builder()
        for (c in value) {
            if (c !in GLYPHS) continue
            val w = height * (if (c == '.') 51f else 74f) / 96f
            row.addContent(
                Image.Builder()
                    .setResourceId(glyphId(c))
                    .setWidth(dp(w))
                    .setHeight(dp(height))
                    .setColorFilter(LayoutElementBuilders.ColorFilter.Builder().setTint(argb(color)).build())
                    .build(),
            )
        }
        return row.build()
    }

    fun text(s: String, size: Float, color: Int = W.TEXT, bold: Boolean = false): LayoutElement =
        Text.Builder()
            .setText(s)
            .setMaxLines(2)
            .setFontStyle(
                FontStyle.Builder()
                    .setSize(sp(size))
                    .setColor(argb(color))
                    .setWeight(if (bold) LayoutElementBuilders.FONT_WEIGHT_BOLD else LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                    .build(),
            )
            .build()

    /** Square white-outlined (or filled) button that runs in the background (LoadAction). */
    fun button(id: String, label: String, filled: Boolean = false, width: Float = 72f, height: Float = 40f): LayoutElement =
        LayoutElementBuilders.Box.Builder()
            .setWidth(dp(width))
            .setHeight(dp(height))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(clickable(id, ActionBuilders.LoadAction.Builder().build()))
                    .setBackground(
                        ModifiersBuilders.Background.Builder().setColor(argb(if (filled) W.TEXT else 0)).build(),
                    )
                    .setBorder(ModifiersBuilders.Border.Builder().setWidth(dp(2f)).setColor(argb(W.TEXT)).build())
                    .setSemantics(ModifiersBuilders.Semantics.Builder().setContentDescription(label).build())
                    .build(),
            )
            .addContent(text(label.uppercase(), 13f, if (filled) W.BG else W.TEXT, bold = true))
            .build()

    fun clickable(id: String, action: ActionBuilders.Action): ModifiersBuilders.Clickable =
        ModifiersBuilders.Clickable.Builder().setId(id).setOnClick(action).build()

    /** Opens the watch app. */
    fun openApp(context: Context): ActionBuilders.Action = openActivity(context, StatusActivity::class.java.name)

    fun openActivity(context: Context, className: String): ActionBuilders.Action =
        ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder().setPackageName(context.packageName).setClassName(className).build(),
            )
            .build()
}
