package com.g3rww.glucoface.tile

import android.content.Context
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.degrees
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Arc
import androidx.wear.protolayout.LayoutElementBuilders.ArcLine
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
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseZone
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.ui.W
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Glucose tile: the reading in dot-matrix digits, delta and reading time, a 2-hour sparkline,
 * time in range as a ring around the edge, and Sync. While an alert is going on it turns into
 * the alert, with 30 min / 1 h snooze buttons that work without opening the app.
 */
class GlucoseTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        when (requestParams.currentState.lastClickableId) {
            ID_SNOOZE_30 -> GlucoseAlerts.snooze(this, 30)
            ID_SNOOZE_60 -> GlucoseAlerts.snooze(this, 60)
            ID_SYNC -> sync(this)
        }
        return Tiles.done(
            TileBuilders.Tile.Builder()
                .setResourcesVersion(Tiles.RESOURCES_VERSION)
                .setFreshnessIntervalMillis(0) // we push updates on change (Tiles.refresh)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(this)))
                .build(),
        )
    }

    override fun onTileResourcesRequest(requestParams: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        Tiles.done(Tiles.resources())

    private fun layout(context: Context): LayoutElement {
        val store = PrefsStore(context)
        val s = store.settings()
        W.apply(s.theme) // the tile can be drawn without the app ever being opened
        val r = store.latestReading()
        val alert = GlucoseAlerts.activeKind(context)?.takeIf { s.alertsEnabled && GlucoseAlerts.snoozedUntil(context) == 0L }

        val col = Column.Builder().setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        if (r == null) {
            col.addContent(Tiles.text("GLUCOFACE", 12f, W.MUTED, bold = true))
            col.addContent(Tiles.number("---", 40f, W.LINE))
            col.addContent(Tiles.text(tr("No reading yet"), 12f, W.MUTED))
            return frame(context, col.build(), s)
        }
        val zone = GlucoseZone.of(r, s)
        val color = when {
            zone > 3f -> W.LINE
            zone > 2f -> W.HIGH
            zone < 1f -> W.LOW
            else -> W.IN_RANGE
        }
        val value = GlucoseFormat.value(r.mgdl, s.unit)
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(r.timestamp))

        if (alert != null) {
            val title = when (alert) {
                GlucoseAlerts.Kind.URGENT_LOW -> tr("URGENT LOW")
                GlucoseAlerts.Kind.LOW -> tr("LOW")
                GlucoseAlerts.Kind.HIGH -> tr("HIGH")
                GlucoseAlerts.Kind.NO_DATA -> tr("NO DATA")
            }
            col.addContent(Tiles.text(title, 16f, color, bold = true))
            col.addContent(valueRow(if (alert == GlucoseAlerts.Kind.NO_DATA) "---" else value, r.direction, color, 46f))
            col.addContent(Tiles.text(if (alert == GlucoseAlerts.Kind.NO_DATA) tr("Last %1\$s at %2\$s", value, time) else "${GlucoseFormat.delta(r.deltaMgdl, s.unit)} · $time", 12f))
            col.addContent(Spacer.Builder().setHeight(dp(8f)).build())
            col.addContent(
                Row.Builder()
                    .addContent(Tiles.button(ID_SNOOZE_30, tr("30 min"), filled = true, width = 68f))
                    .addContent(Spacer.Builder().setWidth(dp(6f)).build())
                    .addContent(Tiles.button(ID_SNOOZE_60, tr("1 h"), width = 56f))
                    .build(),
            )
            return frame(context, col.build(), s)
        }

        col.addContent(Tiles.text("${r.source.uppercase()} · $time", 11f, W.MUTED))
        col.addContent(valueRow(value, if (zone > 3f) null else r.direction, color, 44f))
        col.addContent(Tiles.text("${GlucoseFormat.delta(r.deltaMgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}", 12f))
        col.addContent(Spacer.Builder().setHeight(dp(6f)).build())
        col.addContent(sparkline(store, s))
        col.addContent(Spacer.Builder().setHeight(dp(8f)).build())
        col.addContent(Tiles.button(ID_SYNC, tr("Sync"), width = 64f, height = 34f))
        return frame(context, col.build(), s)
    }

    private fun valueRow(value: String, direction: String?, color: Int, height: Float): LayoutElement {
        val row = Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .addContent(Tiles.number(value, height, color))
        if (direction != null) {
            row.addContent(Spacer.Builder().setWidth(dp(4f)).build())
            row.addContent(Tiles.text(GlucoseFormat.arrow(direction), height * 0.55f, color, bold = true))
        }
        return row.build()
    }

    /** Last 2 h as a row of dots, each at its height and in its zone colour. */
    private fun sparkline(store: PrefsStore, s: GlucoseSettings): LayoutElement {
        val start = System.currentTimeMillis() - 2 * 3_600_000L
        val pts = store.history().filter { it.timestamp >= start }.takeLast(24)
        val h = 22f
        val row = Row.Builder().setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP).setHeight(dp(h + 4f))
        val lo = 40.0
        val hi = 270.0
        for ((i, p) in pts.withIndex()) {
            if (i > 0) row.addContent(Spacer.Builder().setWidth(dp(2f)).build())
            val y = ((1 - (p.mgdl.coerceIn(lo, hi) - lo) / (hi - lo)) * h).toFloat()
            val dotColor = when {
                p.mgdl < s.lowMgdl -> W.LOW
                p.mgdl > s.highMgdl -> W.HIGH
                else -> W.IN_RANGE
            }
            row.addContent(
                Column.Builder()
                    .addContent(Spacer.Builder().setHeight(dp(y)).build())
                    .addContent(dot(dotColor))
                    .build(),
            )
        }
        if (pts.isEmpty()) row.addContent(Tiles.text(tr("no graph yet"), 11f, W.MUTED))
        return row.build()
    }

    private fun dot(color: Int): LayoutElement = Box.Builder()
        .setWidth(dp(4f)).setHeight(dp(4f))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argb(color))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(2f)).build())
                        .build(),
                )
                .build(),
        )
        .build()

    /** Full-screen box: time-in-range ring around the edge, content in the middle (tap opens the app). */
    private fun frame(context: Context, content: LayoutElement, s: GlucoseSettings): LayoutElement {
        val box = Box.Builder()
            .setWidth(expand()).setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(Tiles.clickable(ID_OPEN, Tiles.openApp(context)))
                    .build(),
            )
        ring(PrefsStore(context), s)?.let { box.addContent(it) }
        box.addContent(content)
        return box.build()
    }

    /** Low / in range / high shares of the last 24 h, as one 300 degree ring. */
    private fun ring(store: PrefsStore, s: GlucoseSettings): LayoutElement? {
        val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
        val pts = store.history().filter { it.timestamp >= dayAgo }
        if (pts.isEmpty()) return null
        val low = pts.count { it.mgdl < s.lowMgdl }.toFloat() / pts.size
        val high = pts.count { it.mgdl > s.highMgdl }.toFloat() / pts.size
        val total = 300f
        val arc = Arc.Builder()
            .setAnchorAngle(degrees(210f))
            .setAnchorType(LayoutElementBuilders.ARC_ANCHOR_START)
        for ((share, color) in listOf(low to W.LOW, (1 - low - high) to W.IN_RANGE, high to W.HIGH)) {
            if (share <= 0f) continue
            arc.addContent(
                ArcLine.Builder().setLength(degrees(share * total)).setThickness(dp(4f)).setColor(argb(color)).build(),
            )
        }
        return arc.build()
    }

    companion object {
        const val ID_SNOOZE_30 = "snooze30"
        const val ID_SNOOZE_60 = "snooze60"
        const val ID_SYNC = "sync"
        const val ID_OPEN = "open"

        /** Redraws everything; with Nightscout as the source, the watch also fetches it now. */
        fun sync(context: Context) {
            val app = context.applicationContext
            GlucoseUpdates.refreshComplications(app)
            val s = PrefsStore(app).settings()
            if (s.source != DataSource.NIGHTSCOUT || s.nightscoutUrl.isBlank()) return
            CoroutineScope(Dispatchers.IO).launch {
                runCatching { NightscoutClient.fetchLatest(s.nightscoutUrl, s.nightscoutToken) }
                    .getOrNull()
                    ?.let { GlucoseUpdates.onNewReading(app, it.copy(source = "Nightscout (watch)")) }
                Tiles.refresh(app)
            }
        }
    }
}
