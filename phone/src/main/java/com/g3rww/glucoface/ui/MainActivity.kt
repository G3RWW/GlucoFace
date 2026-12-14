package com.g3rww.glucoface.ui

import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.DateUtils
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.databinding.ActivityMainBinding
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.BatteryLog
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseHistory
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseUnit
import com.g3rww.glucoface.shared.NightscoutClient
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.source.NightscoutPoller
import com.g3rww.glucoface.source.ReadingPipeline
import com.g3rww.glucoface.source.XDripWebService
import com.g3rww.glucoface.sync.AutoUpdater
import com.g3rww.glucoface.sync.WatchAppSender
import com.g3rww.glucoface.sync.WatchFaceSender
import com.g3rww.glucoface.sync.WearSync
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: PrefsStore

    /** Unit the threshold fields are currently shown in, so a unit switch converts them. */
    private var shownUnit = GlucoseUnit.MMOL

    /** Graph span, cycled by tapping the graph. */
    private var graphHours = 3

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { exportTo(it) }
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importFrom(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        store = PrefsStore(this)

        load(store.settings())

        binding.sourceGroup.setOnCheckedChangeListener { _, _ -> updateVisibility() }
        binding.unitGroup.setOnCheckedChangeListener { _, _ -> convertThresholds() }
        binding.save.setOnClickListener { save() }
        binding.syncNow.setOnClickListener { syncNow() }
        binding.updateFace.setOnClickListener { updateWatchFace() }
        binding.faceBuilder.setOnClickListener { startActivity(android.content.Intent(this, FaceBuilderActivity::class.java)) }
        binding.alertsEnabled.setOnCheckedChangeListener { _, _ -> updateVisibility() }
        binding.graph.setOnClickListener {
            graphHours = when (graphHours) { 3 -> 6; 6 -> 12; 12 -> 24; else -> 3 }
            renderGraph()
            binding.graph.animateIn(600L)
        }
        binding.exportSettings.setOnClickListener { exportLauncher.launch("glucoface-settings.json") }
        binding.importSettings.setOnClickListener { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }

        // Motion: stars move with scrolling, sections slide in, the fox floats, buttons give.
        binding.scroll.setOnScrollChangeListener { _, _, y, _, _ -> binding.starfield.scrollOffset = y.toFloat() }
        if (savedInstanceState == null) Motion.staggerIn(binding.content)
        Motion.float(binding.logo)
        Motion.pressable(binding.save, binding.syncNow, binding.faceBuilder, binding.updateFace, binding.exportSettings, binding.importSettings)
        binding.graph.animateIn()
        binding.batteryGraph.animateIn()
        lifecycleScope.launch {
            val app = WatchAppSender.bundledVersion(applicationContext)
            val face = WatchFaceSender.bundledVersion(applicationContext)
            binding.faceStatus.text =
                if (app != null || face != null) getString(R.string.face_bundled, app ?: 0, face ?: 0)
                else getString(R.string.face_none)
            binding.updateFace.isEnabled = app != null || face != null
        }
    }

    /** The watch reports the outcome of a watch face install/update. */
    private val faceResultListener = MessageClient.OnMessageReceivedListener { event ->
        if (event.path == DataPaths.FACE_RESULT) {
            val text = event.data.decodeToString()
            runOnUiThread {
                Toast.makeText(this, text, Toast.LENGTH_LONG).show()
                renderAbout()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        renderStatus()
        renderAbout()
        renderBattery()
        Wearable.getMessageClient(this).addListener(faceResultListener)
    }

    override fun onPause() {
        Wearable.getMessageClient(this).removeListener(faceResultListener)
        super.onPause()
    }

    /** Sends whatever is older on the watch (watch app first, then the face). */
    private fun updateWatchFace() {
        binding.updateFace.isEnabled = false
        lifecycleScope.launch {
            val message = try {
                AutoUpdater.check(applicationContext, manual = true).joinToString("\n")
            } catch (e: Exception) {
                getString(R.string.face_send_failed, e.message ?: e.javaClass.simpleName)
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
            binding.updateFace.isEnabled = true
            renderAbout()
        }
    }

    private fun load(s: GlucoseSettings) {
        binding.sourceGroup.check(if (s.source == DataSource.XDRIP) R.id.sourceXdrip else R.id.sourceNightscout)
        shownUnit = s.unit
        binding.unitGroup.check(if (s.unit == GlucoseUnit.MMOL) R.id.unitMmol else R.id.unitMgdl)
        binding.low.setText(formatThreshold(s.lowMgdl, s.unit))
        binding.high.setText(formatThreshold(s.highMgdl, s.unit))
        binding.nsUrl.setText(s.nightscoutUrl)
        binding.nsToken.setText(s.nightscoutToken)
        binding.watchFallback.isChecked = s.watchStandaloneFallback
        binding.alertsEnabled.isChecked = s.alertsEnabled
        binding.alertLow.setText(formatThreshold(s.alertLowMgdl, s.unit))
        binding.alertHigh.setText(formatThreshold(s.alertHighMgdl, s.unit))
        binding.alertNoData.setText(s.alertNoDataMin.toString())
        updateVisibility()
    }

    private fun selectedUnit() =
        if (binding.unitGroup.checkedRadioButtonId == R.id.unitMgdl) GlucoseUnit.MGDL else GlucoseUnit.MMOL

    private fun selectedSource() =
        if (binding.sourceGroup.checkedRadioButtonId == R.id.sourceNightscout) DataSource.NIGHTSCOUT else DataSource.XDRIP

    private fun updateVisibility() {
        val ns = selectedSource() == DataSource.NIGHTSCOUT
        binding.nightscoutSection.visibility = if (ns) android.view.View.VISIBLE else android.view.View.GONE
        binding.xdripHelp.visibility = if (ns) android.view.View.GONE else android.view.View.VISIBLE
        binding.alertSection.visibility = if (binding.alertsEnabled.isChecked) View.VISIBLE else View.GONE
    }

    private fun convertThresholds() {
        val newUnit = selectedUnit()
        if (newUnit == shownUnit) return
        fun convert(text: String) = text.replace(',', '.').toDoubleOrNull()
            ?.let { formatThreshold(GlucoseFormat.fromUnit(it, shownUnit), newUnit) } ?: text
        binding.low.setText(convert(binding.low.text.toString()))
        binding.high.setText(convert(binding.high.text.toString()))
        binding.alertLow.setText(convert(binding.alertLow.text.toString()))
        binding.alertHigh.setText(convert(binding.alertHigh.text.toString()))
        shownUnit = newUnit
    }

    private fun formatThreshold(mgdl: Double, unit: GlucoseUnit) =
        if (unit == GlucoseUnit.MMOL) String.format(Locale.US, "%.1f", mgdl / GlucoseFormat.MGDL_PER_MMOL)
        else String.format(Locale.US, "%.0f", mgdl)

    private fun save() {
        val unit = selectedUnit()
        val low = binding.low.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        val high = binding.high.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        if (low == null || high == null || low < 40 || high > 400 || low >= high) {
            Toast.makeText(this, R.string.invalid_thresholds, Toast.LENGTH_LONG).show()
            return
        }
        val alertLow = binding.alertLow.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        val alertHigh = binding.alertHigh.text.toString().replace(',', '.').toDoubleOrNull()?.let { GlucoseFormat.fromUnit(it, unit) }
        val alertNoData = binding.alertNoData.text.toString().trim().toIntOrNull()?.coerceIn(0, 240) ?: 0
        if (alertLow == null || alertHigh == null || alertLow < 40 || alertHigh > 400 || alertLow >= alertHigh) {
            Toast.makeText(this, R.string.invalid_alerts, Toast.LENGTH_LONG).show()
            return
        }
        val settings = GlucoseSettings(
            source = selectedSource(),
            unit = unit,
            lowMgdl = low,
            highMgdl = high,
            nightscoutUrl = binding.nsUrl.text.toString().trim(),
            nightscoutToken = binding.nsToken.text.toString().trim(),
            watchStandaloneFallback = binding.watchFallback.isChecked,
            alertsEnabled = binding.alertsEnabled.isChecked,
            alertLowMgdl = alertLow,
            alertHighMgdl = alertHigh,
            alertNoDataMin = alertNoData,
        )
        applySettings(settings, R.string.saved)
    }

    /** Stores settings, restarts polling if needed and sends them to the watch. */
    private fun applySettings(settings: GlucoseSettings, savedMessage: Int) {
        store.saveSettings(settings)

        lifecycleScope.launch {
            if (settings.source == DataSource.NIGHTSCOUT) NightscoutPoller.pollNow(applicationContext)
            else NightscoutPoller.cancel(applicationContext)
            val sent = runCatching { WearSync.sendSettings(applicationContext, settings) }.isSuccess
            Toast.makeText(
                this@MainActivity,
                if (sent) savedMessage else R.string.saved_watch_offline,
                Toast.LENGTH_SHORT,
            ).show()
            renderStatus()
        }
    }

    /**
     * Pulls the latest reading from the selected source right now, then pushes settings and
     * the latest reading to the watch (even if unchanged, e.g. after reinstalling the watch app).
     */
    private fun syncNow() {
        binding.syncNow.isEnabled = false
        Motion.spin(binding.logo)
        lifecycleScope.launch {
            val settings = store.settings()
            val sourcePart = try {
                val fresh = when (settings.source) {
                    DataSource.XDRIP -> XDripWebService.fetchLatest()
                        ?.let { ReadingPipeline.publish(applicationContext, it) } ?: false
                    DataSource.NIGHTSCOUT -> NightscoutPoller.pollNow(applicationContext)
                }
                getString(if (fresh) R.string.sync_new_reading else R.string.sync_no_new_reading)
            } catch (e: IOException) {
                if (settings.source == DataSource.XDRIP) getString(R.string.sync_xdrip_unreachable)
                else getString(R.string.sync_source_failed, e.message ?: e.javaClass.simpleName)
            } catch (e: Exception) {
                getString(R.string.sync_source_failed, e.message ?: e.javaClass.simpleName)
            }
            // Fill the graph (last 24 h) from the source; best effort.
            runCatching {
                val recent = when (settings.source) {
                    DataSource.XDRIP -> XDripWebService.fetchRecent()
                    DataSource.NIGHTSCOUT ->
                        if (settings.nightscoutUrl.isBlank()) emptyList()
                        else NightscoutClient.fetchRecent(settings.nightscoutUrl, settings.nightscoutToken)
                }
                store.saveHistory(GlucoseHistory.merge(store.history(), recent))
            }
            val watchPart = try {
                runCatching { WearSync.sendHistory(applicationContext, store.history()) }
                val watches = WearSync.syncNow(applicationContext, settings, store.latestReading())
                if (watches.isEmpty()) getString(R.string.sync_no_watch)
                else getString(R.string.sync_sent, watches.joinToString())
            } catch (e: Exception) {
                getString(R.string.sync_watch_failed, e.message ?: e.javaClass.simpleName)
            }
            Toast.makeText(this@MainActivity, "$sourcePart, $watchPart", Toast.LENGTH_LONG).show()
            renderStatus()
            binding.graph.animateIn()
            renderAbout()
            binding.syncNow.isEnabled = true
        }
    }

    /** Phone app, bundled face, and what each watch reports (app + installed face). */
    private fun renderAbout() {
        lifecycleScope.launch {
            val (phoneName, phoneCode) = VersionInfo.phoneVersion(applicationContext)
            val lines = mutableListOf(getString(R.string.about_phone, phoneName, phoneCode))
            WatchFaceSender.bundledVersion(applicationContext)?.let { lines += getString(R.string.about_face_bundled, it) }
            val watches = runCatching { VersionInfo.watches(applicationContext) }.getOrDefault(emptyList())
            if (watches.isEmpty()) lines += getString(R.string.about_watch_unknown)
            for (w in watches) {
                lines += getString(R.string.about_watch, w.appVersionName, w.appVersionCode)
                lines += w.faceVersion?.let { getString(R.string.about_face_on_watch, it) }
                    ?: getString(R.string.about_face_not_on_watch)
            }
            binding.about.text = lines.joinToString("\n")
        }
    }

    private fun renderGraph() {
        val settings = store.settings()
        val history = store.history()
        binding.graph.hours = graphHours
        binding.graph.setData(history, settings)
        val dayAgo = System.currentTimeMillis() - GlucoseHistory.KEEP_MS
        val tir = GlucoseHistory.timeInRange(history.filter { it.timestamp >= dayAgo }, settings.lowMgdl, settings.highMgdl)
        val info = if (tir == null) getString(R.string.graph_info, graphHours)
        else getString(R.string.graph_info_tir, graphHours, (tir * 100).roundToInt())
        Motion.setTextFading(binding.graphInfo, info)
    }

    /** Battery log shared by the watch app (no extra watch wakeups: it rides along with readings). */
    private fun renderBattery() {
        lifecycleScope.launch {
            val report = runCatching { WatchBattery.read(applicationContext) }.getOrNull()
            val summary = report?.let { BatteryLog.summarize(it.samples) }
            binding.batteryGraph.setData(report?.samples ?: emptyList())
            if (report == null || summary == null) {
                binding.watchBattery.text = getString(R.string.battery_none)
                return@launch
            }
            val lines = mutableListOf(
                if (summary.charging) getString(R.string.battery_charging, summary.level)
                else getString(R.string.battery_level, summary.level)
            )
            val sinceCharge = summary.hoursSinceCharge
            val rate = summary.drainSinceCharge
            if (sinceCharge != null && rate != null) {
                lines += getString(R.string.battery_since_charge, formatHours(sinceCharge), rate)
            }
            summary.drainLastHour?.let { lines += getString(R.string.battery_last_hour, it) }
            summary.hoursLeft?.let { lines += getString(R.string.battery_left, formatHours(it)) }
            lines += getString(R.string.battery_wakes, report.wakes24h)
            binding.watchBattery.text = lines.joinToString("\n")
        }
    }

    private fun formatHours(h: Double): String = when {
        h >= 48 -> String.format(Locale.US, "%.1f days", h / 24)
        h >= 1 -> "${h.roundToInt()} h"
        else -> "${(h * 60).roundToInt()} min"
    }

    private fun exportTo(uri: Uri) {
        lifecycleScope.launch {
            val message = try {
                val json = SettingsBackup.toJson(store.settings(), store.faceStyle())
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
                }
                getString(R.string.exported)
            } catch (e: Exception) {
                getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    private fun importFrom(uri: Uri) {
        lifecycleScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                }
                val settings = SettingsBackup.fromJson(text)
                SettingsBackup.faceStyleFrom(text)?.let {
                    store.saveFaceStyle(it)
                    runCatching { WearSync.sendFaceStyle(this@MainActivity, it) }
                }
                load(settings)
                applySettings(settings, R.string.imported)
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    private fun renderStatus() {
        renderGraph()
        val settings = store.settings()
        val r = store.latestReading()
        val text = if (r == null) {
            getString(R.string.status_none)
        } else {
            val ago = DateUtils.getRelativeTimeSpanString(r.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            getString(
                R.string.status_line,
                GlucoseFormat.value(r.mgdl, settings.unit),
                GlucoseFormat.unitLabel(settings.unit),
                GlucoseFormat.arrow(r.direction),
                GlucoseFormat.delta(r.deltaMgdl, settings.unit),
                ago,
                r.source,
            )
        }
        Motion.setTextFading(binding.status, text)
    }
}
