package com.g3rww.glucoface.ui

import android.app.Activity
import android.os.Bundle
import android.text.format.DateUtils
import android.widget.Button
import android.widget.TextView
import com.g3rww.glucoface.R
import com.g3rww.glucoface.data.GlucoseUpdates
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Tiny status screen, opened from the app list or by tapping the glucose complication. */
class StatusActivity : Activity() {

    private val scope = MainScope()
    private lateinit var store: PrefsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_status)
        store = PrefsStore(this)
        findViewById<Button>(R.id.refresh).setOnClickListener { refresh() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun render() {
        val settings = store.settings()
        val reading = store.latestReading()
        val value = findViewById<TextView>(R.id.value)
        val detail = findViewById<TextView>(R.id.detail)
        if (reading == null) {
            value.text = "---"
            detail.text = getString(R.string.status_no_data)
            return
        }
        value.text = GlucoseFormat.value(reading.mgdl, settings.unit) + GlucoseFormat.arrow(reading.direction)
        val ago = DateUtils.getRelativeTimeSpanString(reading.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        detail.text = getString(
            R.string.status_detail,
            GlucoseFormat.delta(reading.deltaMgdl, settings.unit),
            GlucoseFormat.unitLabel(settings.unit),
            ago,
            reading.source,
        )
    }

    /** Manual refresh: re-renders, and fetches Nightscout directly if that is configured. */
    private fun refresh() {
        val settings = store.settings()
        if (settings.source != DataSource.NIGHTSCOUT || settings.nightscoutUrl.isBlank()) {
            GlucoseUpdates.refreshComplications(this)
            render()
            return
        }
        scope.launch {
            runCatching { NightscoutClient.fetchLatest(settings.nightscoutUrl, settings.nightscoutToken) }
                .getOrNull()
                ?.let { GlucoseUpdates.onNewReading(this@StatusActivity, it.copy(source = "Nightscout (watch)")) }
            render()
        }
    }
}
