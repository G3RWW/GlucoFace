package com.g3rww.glucoface.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.g3rww.glucoface.alert.GlucoseAlerts
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.ui.FeelActivity
import com.g3rww.glucoface.ui.W
import com.google.common.util.concurrent.ListenableFuture
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quick actions tile: Snooze (30 min, or end the snooze), Sync, Vibrate (try the alert
 * patterns) and watch Battery. Snooze and Sync run in the background.
 */
class ActionsTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        when (requestParams.currentState.lastClickableId) {
            ID_SNOOZE -> GlucoseAlerts.snooze(this, 30)
            ID_UNSNOOZE -> GlucoseAlerts.snooze(this, 0)
            ID_SYNC -> GlucoseTileService.sync(this)
        }
        return Tiles.done(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(Tiles.RESOURCES_VERSION)
                .setFreshnessIntervalMillis(0)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(this)))
                .build(),
        )
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Tiles.done(Tiles.resources())

    private fun layout(context: Context): LayoutElement {
        W.apply(PrefsStore(context).settings().theme)
        val until = GlucoseAlerts.snoozedUntil(context)
        val snooze = if (until > 0) {
            cell(ID_UNSNOOZE, "Snoozed", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(until)), null)
        } else {
            cell(ID_SNOOZE, tr("Snooze"), tr("30 min"), null)
        }
        val level = BatteryLog.summarize(PrefsStore(context).batterySamples())?.level
        val battery = cell("battery", tr("Battery"), level?.let { "$it%" } ?: "—", Tiles.openApp(context))
        val vibrate = cell("vibrate", tr("Vibrate"), tr("try alerts"), Tiles.openActivity(context, FeelActivity::class.java.name))
        val sync = cell(ID_SYNC, tr("Sync"), "now", null)

        return Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(
                Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(Tiles.text("GLUCOFACE", 12f, W.MUTED, bold = true))
                    .addContent(Spacer.Builder().setHeight(dp(8f)).build())
                    .addContent(Row.Builder().addContent(snooze).addContent(gap()).addContent(sync).build())
                    .addContent(Spacer.Builder().setHeight(dp(6f)).build())
                    .addContent(Row.Builder().addContent(vibrate).addContent(gap()).addContent(battery).build())
                    .build(),
            )
            .build()
    }

    private fun gap() = Spacer.Builder().setWidth(dp(6f)).build()

    /** Square button with a label and a small value line. [launch] null = background LoadAction. */
    private fun cell(id: String, label: String, sub: String, launch: androidx.wear.protolayout.ActionBuilders.Action?): LayoutElement =
        Box.Builder()
            .setWidth(dp(70f)).setHeight(dp(52f))
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(Tiles.clickable(id, launch ?: androidx.wear.protolayout.ActionBuilders.LoadAction.Builder().build()))
                    .setBorder(ModifiersBuilders.Border.Builder().setWidth(dp(2f)).setColor(argb(W.TEXT)).build())
                    .setSemantics(ModifiersBuilders.Semantics.Builder().setContentDescription("$label, $sub").build())
                    .build(),
            )
            .addContent(
                Column.Builder()
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .addContent(Tiles.text(label.uppercase(), 12f, W.TEXT, bold = true))
                    .addContent(Tiles.text(sub, 10f, W.MUTED))
                    .build(),
            )
            .build()

    companion object {
        const val ID_SNOOZE = "snooze"
        const val ID_UNSNOOZE = "unsnooze"
        const val ID_SYNC = "sync"
    }
}
