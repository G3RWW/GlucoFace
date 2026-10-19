package com.g3rww.glucoface.ui

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.g3rww.glucoface.R
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.data.WatchInfo
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseZone
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.update.AppUpdater
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.max

/** Tiny status screen, opened from the app list or by tapping the glucose complication. */
class StatusActivity : Activity() {

    private val scope = MainScope()
    private lateinit var store: PrefsStore
    private lateinit var scroll: ScrollView
    private lateinit var value: TextView
    private lateinit var detail: TextView
    private lateinit var refresh: TextView
    private lateinit var about: TextView
    private lateinit var installUpdate: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)
        store = PrefsStore(this)
        scroll = findViewById(R.id.scroll)
        value = findViewById(R.id.value)
        detail = findViewById(R.id.detail)
        refresh = findViewById(R.id.refresh)
        about = findViewById(R.id.about)
        installUpdate = findViewById(R.id.installUpdate)
        installUpdate.setOnClickListener {
            installUpdate.isEnabled = false
            // In the foreground, so Android can show its "allow" / "install" prompts.
            runCatching { AppUpdater.install(this) }
        }
        refresh.setOnClickListener { refresh() }
        value.setOnClickListener { refresh() }
        fitToScreen()
    }

    override fun onResume() {
        super.onResume()
        // Focus lets the rotating bezel scroll the screen.
        scroll.requestFocus()
        render()
        renderUpdate()
        renderAbout()
    }

    private fun renderUpdate() {
        val pending = AppUpdater.pendingVersion(this)
        installUpdate.visibility = if (pending != null) android.view.View.VISIBLE else android.view.View.GONE
        installUpdate.isEnabled = true
        if (pending != null) installUpdate.text = getString(R.string.install_update, pending)
    }

    private fun renderAbout() {
        val info = WatchInfo.read(this)
        about.text = getString(
            R.string.about_line,
            info.appVersionName,
            info.appVersionCode,
            info.faceVersion?.let { getString(R.string.about_face_version, it) } ?: getString(R.string.about_face_none),
        )
        runCatching { WatchInfo.publish(this) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Scales everything from the real display size instead of fixed dp, so text and the
     * button stay inside the round screen on any watch (Galaxy Watch8 Classic: 438 px).
     */
    private fun fitToScreen() {
        val metrics = resources.displayMetrics
        val size = minOf(metrics.widthPixels, metrics.heightPixels).toFloat()
        // On a round screen the largest centred square has side d/√2: ~14.6% inset per edge.
        val inset = if (resources.configuration.isScreenRound) (size * 0.146f).toInt() else (size * 0.06f).toInt()
        findViewById<LinearLayout>(R.id.content).setPadding(inset, inset, inset, inset)

        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.19f)
        detail.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.062f)
        refresh.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.07f)
        about.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.05f)

        // Touch target: at least 48 dp tall (Wear guideline), roughly half the screen wide.
        val minTouch = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, metrics).toInt()
        val hPad = (size * 0.09f).toInt()
        refresh.minHeight = max(minTouch, (size * 0.15f).toInt())
        refresh.minWidth = (size * 0.5f).toInt()
        refresh.setPadding(hPad, 0, hPad, 0)
        installUpdate.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.06f)
        installUpdate.minHeight = max(minTouch, (size * 0.15f).toInt())
        installUpdate.setPadding(hPad, 0, hPad, 0)
        (installUpdate.layoutParams as ViewGroup.MarginLayoutParams).topMargin = (size * 0.04f).toInt()
        (refresh.layoutParams as ViewGroup.MarginLayoutParams).topMargin = (size * 0.04f).toInt()
        (about.layoutParams as ViewGroup.MarginLayoutParams).topMargin = (size * 0.04f).toInt()
    }

    private fun render() {
        val settings = store.settings()
        val reading = store.latestReading()
        if (reading == null) {
            value.text = "---"
            value.setTextColor(Color.WHITE)
            detail.text = getString(R.string.status_no_data)
            return
        }
        value.text = GlucoseFormat.value(reading.mgdl, settings.unit) + GlucoseFormat.arrow(reading.direction)
        value.setTextColor(zoneColor(GlucoseZone.of(reading, settings)))
        val ago = DateUtils.getRelativeTimeSpanString(reading.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        detail.text = getString(
            R.string.status_detail,
            GlucoseFormat.delta(reading.deltaMgdl, settings.unit),
            GlucoseFormat.unitLabel(settings.unit),
            ago,
            reading.source,
        )
    }

    /** Same colours as the watch face. */
    private fun zoneColor(zone: Float): Int = when {
        zone > 3f -> 0xFF8C8C8C.toInt()
        zone > 2f -> 0xFFFFC14D.toInt()
        zone < 1f -> 0xFFFF5C5C.toInt()
        else -> 0xFF6EF0A0.toInt()
    }

    /** Manual refresh: re-renders, and fetches Nightscout directly if that is configured. */
    private fun refresh() {
        val settings = store.settings()
        if (settings.source != DataSource.NIGHTSCOUT || settings.nightscoutUrl.isBlank()) {
            GlucoseUpdates.refreshComplications(this)
            render()
            return
        }
        refresh.isEnabled = false
        scope.launch {
            runCatching { NightscoutClient.fetchLatest(settings.nightscoutUrl, settings.nightscoutToken) }
                .getOrNull()
                ?.let { GlucoseUpdates.onNewReading(this@StatusActivity, it.copy(source = "Nightscout (watch)")) }
            render()
            refresh.isEnabled = true
        }
    }
}
