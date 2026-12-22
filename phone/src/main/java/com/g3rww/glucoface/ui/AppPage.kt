package com.g3rww.glucoface.ui

import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AppTheme
import com.g3rww.glucoface.shared.GlucoseColors
import com.g3rww.glucoface.shared.i18n.I18n
import com.g3rww.glucoface.shared.i18n.tr
import com.g3rww.glucoface.sync.WearSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.appcompat.app.AlertDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** App tab (3.3, split from Data): theme, glucose colours, language, backup, versions. */
class AppPage(host: MainActivity) : Page(host) {

    private val about = ui.text("", 13f, color = Pal.MUTED)

    private val exportLauncher = host.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { exportTo(it) }
    }
    private val importLauncher = host.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { importFrom(it) }
    }

    init {
        add(header(tr("App")))
        add(themePicker())
        add(glucoseColours())
        add(ui.column(10).apply {
            addView(ui.h2(tr("Language")))
            val current = AppCompatDelegate.getApplicationLocales()[0]?.language ?: ""
            // Language names in their own language, so anyone can find theirs.
            // Two per row: four in one row broke the names ("ENGLIS H") on normal phones.
            listOf("" to tr("Auto"), "en" to "English", "lt" to "Lietuvių", "ru" to "Русский").chunked(2).forEach { pair ->
                val row = ui.row(8)
                for ((tag, name) in pair) {
                    val chip = ui.chip(name) { setLanguage(tag) }.apply { isSingleLine = true }
                    ui.setChip(chip, tag == current)
                    row.addView(chip, ui.weight())
                }
                addView(row)
            }
        })
        add(ui.column(10).apply {
            addView(ui.h2(tr("Backup")))
            addView(backupContents())
            addView(ui.pair(
                ui.outline(tr("Export")) { exportLauncher.launch("glucoface-settings.json") },
                ui.outline(tr("Import")) { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
            ))
        })
        add(ui.column(8).apply {
            addView(ui.h2(tr("About")))
            addView(about)
            addView(ui.outline(tr("Check for updates"), "sync") { host.checkForUpdateNow() })
        })
    }

    override fun onShow() = renderAbout()

    /**
     * Two choices (3.2): the look (Simple, Cosmic, Orrery), each with a small picture, then
     * Auto / Dark / Light, which stays as it is when the look changes. The watch app and the
     * widgets follow.
     */
    private fun themePicker(): View = ui.column(10).apply {
        addView(ui.h2(tr("Theme")))
        val current = store.settings().theme
        val family = AppTheme.family(current)
        val mode = AppTheme.mode(current)
        val families = listOf(
            AppTheme.Family.SIMPLE to tr("Simple"),
            AppTheme.Family.COSMIC to tr("Cosmic"),
            AppTheme.Family.ORRERY to tr("Orrery"),
        )
        addView(ui.row(10).apply {
            gravity = Gravity.TOP
            for ((f, name) in families) addView(themeCell(AppTheme.of(f, mode), name, f == family), ui.weight())
        })
        val modes = listOf(
            AppTheme.Mode.AUTO to tr("Auto"),
            AppTheme.Mode.DARK to tr("Dark"),
            AppTheme.Mode.LIGHT to tr("Light"),
        )
        addView(ui.row(8).apply {
            for ((m, name) in modes) {
                val chip = ui.chip(name) { if (m != mode) chooseTheme(AppTheme.of(family, m)) }
                ui.setChip(chip, m == mode)
                addView(chip, ui.weight())
            }
        })
        addView(ui.switchRow(
            tr("App icon follows the theme"),
            tr("On some phones you may need to put the icon back on the home screen after it changes."),
            LauncherIcon.follows(host),
        ) { LauncherIcon.setFollows(host, it) }) // the icon changes when the app is left
        addView(ui.text(tr("Auto follows the phone's dark mode. The watch app and the home-screen widgets follow the theme; the watch always keeps a black background."), 13f, color = Pal.MUTED))
    }

    private fun themeCell(theme: Int, name: String, selected: Boolean): View = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        background = ui.box(if (selected) Pal.ACCENT else Pal.LINE, 0, 2f)
        setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2))
        addView(ThemeSwatch(host, theme), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ui.dp(64)))
        addView(cellName(name, selected), ui.matchWrap())
        pickable(name, selected) { chooseTheme(theme) }
    }

    private fun chooseTheme(theme: Int) {
        host.applySettings(store.settings().copy(theme = theme)) // saves, sends to the watch, redraws widgets
        host.recreate()
    }

    /** Four sets shown as the numbers they colour; the watch face keeps its own. */
    private fun glucoseColours(): View = ui.column(10).apply {
        addView(ui.h2(tr("Glucose colours")))
        GlucoseColors.ALL.chunked(2).forEach { pair ->
            addView(ui.row(10).apply { for (set in pair) addView(colourCell(set), ui.weight()) })
        }
        addView(ui.text(tr("In this app, its widgets and the watch app. The watch face keeps its own (Face → Glucose)."), 13f, color = Pal.MUTED))
    }

    private fun colourCell(set: Int): View = LinearLayout(host).apply {
        val selected = set == Pal.zones
        val name = tr(GlucoseColors.NAMES[set])
        val range = Pal.rangeOf(Pal.theme, set)
        val unit = store.settings().unit
        orientation = LinearLayout.VERTICAL
        background = ui.box(if (selected) Pal.ACCENT else Pal.LINE, Pal.CARD, 2f)
        setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2))
        addView(ui.row().apply {
            setPadding(ui.dp(8), ui.dp(14), ui.dp(8), ui.dp(14))
            listOf(61.0 to range.low, 122.0 to range.inRange, 256.0 to range.high).forEachIndexed { i, (mgdl, colour) ->
                if (i > 0) addView(ui.spacer())
                addView(ui.text(AlertsPage.fmt(mgdl, unit), 16f, ui.monoBold, colour).apply { isSingleLine = true })
            }
        }, ui.matchWrap())
        addView(cellName(name, selected), ui.matchWrap())
        pickable(name, selected) {
            host.applySettings(store.settings().copy(zoneColors = set)) // like a theme: watch and widgets too
            host.recreate()
        }
    }

    private fun cellName(name: String, selected: Boolean): View =
        ui.label(name, 11f, if (selected) Pal.ON_ACCENT else Pal.MUTED, bold = true).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            setPadding(0, ui.dp(8), 0, ui.dp(8))
            if (selected) setBackgroundColor(Pal.ACCENT)
        }

    private fun View.pickable(name: String, selected: Boolean, onPick: () -> Unit) {
        contentDescription = name
        isSelected = selected
        isClickable = true
        isFocusable = true
        Motion.pressable(this)
        setOnClickListener { if (!selected) onPick() }
    }

    /** Per-app language (AppCompat stores it and restarts the screen in the new language). */
    private fun setLanguage(tag: String) {
        I18n.override = tag.ifEmpty { null }
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag),
        )
    }

    private fun renderAbout() {
        host.lifecycleScope.launch {
            val (phoneName, phoneCode) = VersionInfo.phoneVersion(host)
            val lines = mutableListOf(tr("Phone app %1\$s (%2\$s)", phoneName, phoneCode))
            val watches = runCatching { VersionInfo.watches(host) }.getOrDefault(emptyList())
            if (watches.isEmpty()) lines += tr("Watch: not reported yet")
            for (w in watches) {
                lines += tr("Watch app %1\$s (%2\$s) · face ", w.appVersionName, w.appVersionCode) + (w.faceVersion?.toString() ?: tr("not installed"))
            }
            about.text = lines.joinToString("\n")
        }
    }

    /** Design 3.3 "Backup keeps your presets": what a backup holds. */
    private fun backupContents(): View = ui.card(gapDp = 8).apply {
        addView(ui.text(tr("What is saved"), 15f, ui.sansBold))
        for (line in listOf(tr("Settings and alerts"), tr("The look on your watch now"), tr("My presets, with their photos"))) {
            addView(ui.row(10).apply {
                addView(ui.text("✓", 15f, ui.sansBold, Pal.ACCENT))
                addView(ui.text(line, 14f), ui.weight())
            })
        }
    }

    private fun exportTo(uri: Uri) {
        host.lifecycleScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val json = SettingsBackup.toJson(store.settings(), store.faceStyle(), Presets.forBackup(host))
                    host.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
                }
                host.getString(R.string.exported)
            } catch (e: Exception) {
                host.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName)
            }
            host.toast(message)
        }
    }

    /** Reads the file, then asks first (design "After you pick a file"); nothing changes on Cancel. */
    private fun importFrom(uri: Uri) {
        host.lifecycleScope.launch {
            val backup = try {
                withContext(Dispatchers.IO) {
                    SettingsBackup.read(host.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() })
                }
            } catch (e: Exception) {
                host.toast(host.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName))
                return@launch
            }
            confirmImport(backup)
        }
    }

    private fun confirmImport(b: SettingsBackup.Backup) {
        val n = b.presets.size
        val date = b.exportedAt.takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(it)) }
        val sub = when {
            date == null -> null
            n == 0 -> tr("From %1\$s", date)
            n == 1 -> tr("From %1\$s · 1 preset", date)
            else -> tr("From %1\$s · %2\$s presets", date, n)
        }
        val body = tr("Settings and the current look are replaced.") + when (n) {
            0 -> ""
            1 -> " " + tr("The preset is added; the ones you have stay.")
            else -> " " + tr("The %1\$s presets are added; the ones you have stay.", n)
        }
        val view = ui.column(10).apply {
            setPadding(ui.dp(24), ui.dp(8), ui.dp(24), 0)
            if (sub != null) addView(ui.text(sub, 13f, color = Pal.MUTED))
            addView(ui.text(body, 15f))
        }
        AlertDialog.Builder(host)
            .setTitle(tr("Import this backup?"))
            .setView(view)
            .setNegativeButton(tr("Cancel"), null)
            .setPositiveButton(tr("Import")) { _, _ -> applyBackup(b) }
            .show()
    }

    private fun applyBackup(b: SettingsBackup.Backup) {
        host.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Presets.addAll(host, b.presets) }
                b.style?.let {
                    store.saveFaceStyle(it)
                    runCatching { WearSync.sendFaceStyle(host, it) }
                }
                host.applySettings(b.settings)
                host.toast(host.getString(R.string.imported))
                host.recreate() // every tab shows the imported settings, theme, colours and presets
            } catch (e: Exception) {
                host.toast(host.getString(R.string.backup_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }
}
