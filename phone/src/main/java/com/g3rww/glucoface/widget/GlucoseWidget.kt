package com.g3rww.glucoface.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseUnit
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.ui.HomePage
import com.g3rww.glucoface.ui.MainActivity
import com.g3rww.glucoface.ui.Pal
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Home-screen widget (3.0, design "Home-screen widget"): small 2×1, medium 2×2, wide 4×2, one
 * provider per size so each shows up in the launcher's list. Drawn as one picture in the app's
 * fonts, so it looks the same on every launcher, in the app theme's "window" colours.
 *
 * Battery: it redraws only when a reading arrives ([updateAll] from the reading pipeline). It
 * shows the reading's time (10:42) rather than "3 min ago", so nothing has to tick in between;
 * one non-waking alarm 15 min after the reading greys it out if no newer one came.
 */
open class GlucoseWidget(private val kind: Int) : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) draw(context, manager, id, kind)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        draw(context, manager, id, kind)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_STALE) updateAll(context) else super.onReceive(context, intent)
    }

    companion object {
        const val SMALL = 0
        const val MEDIUM = 1
        const val WIDE = 2
        private const val ACTION_STALE = "com.g3rww.glucoface.WIDGET_STALE"
        private val PROVIDERS = listOf(
            SMALL to GlucoseWidgetSmall::class.java,
            MEDIUM to GlucoseWidgetMedium::class.java,
            WIDE to GlucoseWidgetWide::class.java,
        )

        /** Redraws every placed widget (new reading, theme or unit change). Cheap when none are placed. */
        fun updateAll(context: Context) {
            val app = context.applicationContext
            val manager = AppWidgetManager.getInstance(app) ?: return
            var any = false
            for ((kind, cls) in PROVIDERS) {
                for (id in manager.getAppWidgetIds(ComponentName(app, cls))) {
                    any = true
                    runCatching { draw(app, manager, id, kind) }
                }
            }
            if (any) scheduleStale(app)
        }

        private fun scheduleStale(context: Context) {
            val r = PrefsStore(context).latestReading() ?: return
            val at = r.timestamp + HomePage.STALE_MIN * 60_000L
            if (at <= System.currentTimeMillis()) return
            val intent = Intent(context, GlucoseWidgetSmall::class.java).setAction(ACTION_STALE)
            val pi = PendingIntent.getBroadcast(context, 7, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            // RTC, not RTC_WAKEUP: if the phone sleeps, it greys out when the screen comes on.
            context.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, at, pi)
        }

        private fun draw(context: Context, manager: AppWidgetManager, id: Int, kind: Int) {
            val o = manager.getAppWidgetOptions(id)
            val portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val (defW, defH) = when (kind) { SMALL -> 140 to 70; MEDIUM -> 140 to 140; else -> 300 to 140 }
            val wDp = (if (portrait) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)).takeIf { it > 0 } ?: defW
            val hDp = (if (portrait) o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT) else o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)).takeIf { it > 0 } ?: defH
            val bitmap = render(context, kind, wDp, hDp)
            val views = RemoteViews(context.packageName, R.layout.widget_glucose)
            views.setImageViewBitmap(R.id.widget_image, bitmap)
            views.setContentDescription(R.id.widget_image, describe(context))
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            views.setOnClickPendingIntent(R.id.widget_image,
                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            manager.updateAppWidget(id, views)
        }

        private fun describe(context: Context): String {
            val store = PrefsStore(context)
            val r = store.latestReading() ?: return tr("NO READING YET")
            val s = store.settings()
            return "GlucoFace ${GlucoseFormat.value(r.mgdl, s.unit)} ${GlucoseFormat.unitLabel(s.unit)}"
        }

        /** The widget picture at [wDp] × [hDp] (capped so the bitmap stays small). */
        fun render(context: Context, kind: Int, wDp: Int, hDp: Int): Bitmap {
            val d = context.resources.displayMetrics.density
            val scale = min(d, 1200f / max(wDp, hDp)) // at most ~1200 px on the long side
            val w = (wDp * scale).roundToInt().coerceAtLeast(40)
            val h = (hDp * scale).roundToInt().coerceAtLeast(40)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Painter(context, Canvas(bmp), w.toFloat(), h.toFloat(), scale).paint(kind)
            return bmp
        }
    }

    /** Draws one widget. Sizes are in dp × [k]. */
    private class Painter(private val ctx: Context, private val c: Canvas, private val w: Float, private val h: Float, private val k: Float) {
        private val store = PrefsStore(ctx)
        private val s: GlucoseSettings = store.settings()
        private val r: GlucoseReading? = store.latestReading()
        private val theme = AppTheme.resolve(s.theme,
            (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) != Configuration.UI_MODE_NIGHT_NO)
        private val col = Pal.colorsOf(theme)
        private val simple = AppTheme.isSimple(theme)
        private val range = Pal.rangeOf(theme, s.zoneColors)
        private val win = col.win.toInt()
        private val wText = col.winText.toInt()
        private val wMuted = col.winMuted.toInt()
        private val wLine = col.winLine.toInt()
        // Frame: the main colour on Cosmic / Orrery black, the shadow colour on the light themes.
        // Simple: a quiet line colour, no shadow, no dot grid.
        private val frame = if (simple) wLine else if (AppTheme.isLight(theme)) col.shadow.toInt() else col.text.toInt()
        private val shadow = col.shadow.toInt()
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private fun font(id: Int) = ResourcesCompat.getFont(ctx, id) ?: Typeface.DEFAULT
        private val dots = font(if (simple) R.font.ui_sans_bold else R.font.ui_dots)
        private val mono = font(R.font.ui_mono)
        private val monoBold = font(R.font.ui_mono_bold)
        private val sansBold = font(R.font.ui_sans_bold)
        private val stale = r == null || System.currentTimeMillis() - r.timestamp >= HomePage.STALE_MIN * 60_000L
        private val color = when {
            r == null || stale -> Pal.staleOf(theme)
            r.mgdl < s.lowMgdl -> range.low
            r.mgdl > s.highMgdl -> range.high
            else -> range.inRange
        }

        fun paint(kind: Int) {
            // Card: hard shadow 4 dp down-right, dark window, 2 dp frame, 9 dp dot grid.
            val off = 4 * k
            val cw = w - off
            val ch = h - off
            p.color = shadow
            if (!simple) c.drawRect(off, off, w, h, p)
            p.color = win
            c.drawRect(0f, 0f, cw, ch, p)
            p.color = (wText and 0xFFFFFF) or 0x21000000
            var y = 4.5f * k
            while (!simple && y < ch) { var x = 4.5f * k; while (x < cw) { c.drawCircle(x, y, k, p); x += 9 * k }; y += 9 * k }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2 * k
            p.color = frame
            c.drawRect(k, k, cw - k, ch - k, p)
            p.style = Paint.Style.FILL
            val pad = 12 * k
            when (kind) {
                SMALL -> small(pad, cw, ch)
                MEDIUM -> medium(pad, cw, ch)
                else -> wide(pad, cw, ch)
            }
        }

        private fun time(): String = r?.let { DateFormat.getTimeFormat(ctx).format(it.timestamp) } ?: "—"
        private fun value(): String = r?.let { GlucoseFormat.value(it.mgdl, s.unit) } ?: "—"
        private fun arrow(): String = if (r == null || stale) "" else GlucoseFormat.arrow(r.direction)
        private fun delta(): String = if (r == null || stale) "" else GlucoseFormat.delta(r.deltaMgdl, s.unit)

        private fun text(t: String, x: Float, baseline: Float, size: Float, face: Typeface, color: Int, spacing: Float = 0f): Float {
            p.typeface = face
            p.textSize = size
            p.color = color
            p.letterSpacing = spacing
            c.drawText(t, x, baseline, p)
            return p.measureText(t)
        }

        /** Number and arrow, the number as big as fits [maxW] × [maxH]; returns the bottom. */
        private fun bigValue(x: Float, top: Float, maxW: Float, maxH: Float): Float {
            var size = maxH
            p.typeface = dots
            p.letterSpacing = -0.02f
            fun widthAt(sz: Float): Float {
                p.typeface = dots; p.textSize = sz; p.letterSpacing = -0.02f
                val v = p.measureText(value())
                p.typeface = sansBold; p.textSize = sz * 0.45f; p.letterSpacing = 0f
                return v + 6 * k + p.measureText(arrow())
            }
            while (size > 10 * k && widthAt(size) > maxW) size *= 0.92f
            p.typeface = dots; p.textSize = size
            val fm = p.fontMetrics
            val base = top - fm.top * 0.82f
            val vw = text(value(), x, base, size, dots, color, -0.02f)
            text(arrow(), x + vw + 6 * k, base, size * 0.45f, sansBold, color)
            return base + fm.bottom * 0.3f
        }

        private fun small(pad: Float, cw: Float, ch: Float) {
            val label = 10 * k
            val bottom = bigValue(pad, pad * 0.6f, cw - 2 * pad, ch - 2 * pad - label - 4 * k)
            val line = listOf(delta(), time()).filter { it.isNotEmpty() }.joinToString(" · ")
            text(if (stale && r != null) "${tr("OLD")} · $line" else line, pad, min(ch - pad * 0.7f, bottom + label + 4 * k), label, mono, wMuted)
        }

        private fun medium(pad: Float, cw: Float, ch: Float) {
            val label = 10 * k
            text(header(), pad, pad + label, label, mono, wMuted, 0.04f)
            val graphH = (ch * 0.26f)
            val bottom = bigValue(pad, pad + label + 6 * k, cw - 2 * pad, ch - 2 * pad - label - graphH - 30 * k)
            text("${delta()} ${GlucoseFormat.unitLabel(s.unit).uppercase()}".trim(), pad, bottom + 12 * k, 11 * k, mono, wText)
            graph(pad, ch - pad - graphH, cw - 2 * pad, graphH)
        }

        private fun wide(pad: Float, cw: Float, ch: Float) {
            val label = 10 * k
            val leftW = min(130 * k, cw * 0.42f)
            text(header(), pad, pad + label, label, mono, wMuted, 0.04f)
            val bottom = bigValue(pad, pad + label + 6 * k, leftW - pad, ch - 2 * pad - label - 44 * k)
            text(delta(), pad, bottom + 12 * k, 11 * k, mono, wText)
            // Range tag at the bottom left.
            val tag = when {
                r == null -> tr("NO READING YET")
                stale -> tr("STALE")
                r.mgdl < s.lowMgdl -> tr("LOW")
                r.mgdl > s.highMgdl -> tr("HIGH")
                else -> tr("IN RANGE")
            }
            p.typeface = monoBold; p.textSize = 10 * k; p.letterSpacing = 0f
            val tw = p.measureText(tag)
            p.color = color
            c.drawRect(pad, ch - pad - 18 * k, pad + tw + 14 * k, ch - pad, p)
            text(tag, pad + 7 * k, ch - pad - 5 * k, 10 * k, monoBold, range.on)
            // Right: last 3 h and time in range.
            val gx = pad + leftW + 8 * k
            val gw = cw - gx - pad
            val tir = tirText()
            text(tr("Last 3 h").uppercase() + (if (tir.isNotEmpty()) " · $tir" else ""), gx, pad + label, label, mono, wMuted, 0.04f)
            graph(gx, pad + label + 10 * k, gw, ch - 2 * pad - label - 10 * k)
        }

        private fun header(): String = if (r == null) tr("NO READING YET") else "${r.source.uppercase()} · ${time()}"

        private fun tirText(): String {
            val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
            val v = GlucoseHistory.timeInRange(store.history().filter { it.timestamp >= dayAgo }, s.lowMgdl, s.highMgdl) ?: return ""
            return tr("%1\$s%% in range", (v * 100).roundToInt()).uppercase()
        }

        /** Last 3 h: range band and a dotted line, each dot in its range colour. */
        private fun graph(x: Float, y: Float, gw: Float, gh: Float) {
            if (gw <= 0 || gh <= 0) return
            val now = System.currentTimeMillis()
            val from = now - 3 * 3_600_000L
            val pts = store.history().filter { it.timestamp >= from }
            val values = pts.map { it.mgdl }
            val lo = min(s.lowMgdl - 20, values.minOrNull() ?: s.lowMgdl) - 5
            val hi = max(s.highMgdl + 20, values.maxOrNull() ?: s.highMgdl) + 5
            fun yOf(v: Double) = y + gh - ((v - lo) / (hi - lo) * gh).toFloat()
            fun xOf(t: Long) = x + ((t - from).toFloat() / (now - from)) * gw
            p.color = (range.inRange and 0xFFFFFF) or 0x1A000000
            c.drawRect(x, yOf(s.highMgdl), x + gw, yOf(s.lowMgdl), p)
            if (pts.isEmpty()) return
            val dot = max(1.6f * k, min(2.4f * k, gh / 30))
            for (g in pts) {
                p.color = when { g.mgdl < s.lowMgdl -> range.low; g.mgdl > s.highMgdl -> range.high; else -> range.inRange }
                c.drawCircle(xOf(g.timestamp), yOf(g.mgdl), dot, p)
            }
            val last = pts.maxBy { it.timestamp }
            p.color = color
            c.drawCircle(xOf(last.timestamp), yOf(last.mgdl), dot * 1.8f, p)
        }
    }
}

class GlucoseWidgetSmall : GlucoseWidget(SMALL)
class GlucoseWidgetMedium : GlucoseWidget(MEDIUM)
class GlucoseWidgetWide : GlucoseWidget(WIDE)
