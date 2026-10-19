package com.g3rww.glucoface.ui

import android.os.Bundle
import android.text.format.DateUtils
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.databinding.ActivityMainBinding
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.DataSource
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.GlucoseUnit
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
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: PrefsStore

    /** Unit the threshold fields are currently shown in, so a unit switch converts them. */
    private var shownUnit = GlucoseUnit.MMOL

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
    }

    private fun convertThresholds() {
        val newUnit = selectedUnit()
        if (newUnit == shownUnit) return
        fun convert(text: String) = text.replace(',', '.').toDoubleOrNull()
            ?.let { formatThreshold(GlucoseFormat.fromUnit(it, shownUnit), newUnit) } ?: text
        binding.low.setText(convert(binding.low.text.toString()))
        binding.high.setText(convert(binding.high.text.toString()))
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
        val settings = GlucoseSettings(
            source = selectedSource(),
            unit = unit,
            lowMgdl = low,
            highMgdl = high,
            nightscoutUrl = binding.nsUrl.text.toString().trim(),
            nightscoutToken = binding.nsToken.text.toString().trim(),
            watchStandaloneFallback = binding.watchFallback.isChecked,
        )
        store.saveSettings(settings)

        lifecycleScope.launch {
            if (settings.source == DataSource.NIGHTSCOUT) NightscoutPoller.pollNow(applicationContext)
            else NightscoutPoller.cancel(applicationContext)
            val sent = runCatching { WearSync.sendSettings(applicationContext, settings) }.isSuccess
            Toast.makeText(
                this@MainActivity,
                if (sent) R.string.saved else R.string.saved_watch_offline,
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
            val watchPart = try {
                val watches = WearSync.syncNow(applicationContext, settings, store.latestReading())
                if (watches.isEmpty()) getString(R.string.sync_no_watch)
                else getString(R.string.sync_sent, watches.joinToString())
            } catch (e: Exception) {
                getString(R.string.sync_watch_failed, e.message ?: e.javaClass.simpleName)
            }
            Toast.makeText(this@MainActivity, "$sourcePart, $watchPart", Toast.LENGTH_LONG).show()
            renderStatus()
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

    private fun renderStatus() {
        val settings = store.settings()
        val r = store.latestReading()
        binding.status.text = if (r == null) {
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
    }
}
