package com.g3rww.glucoface.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.g3rww.glucoface.shared.AppTheme

/**
 * "App icon follows the theme" (App tab, off at first). Android can't change an app's icon, so the
 * manifest has one home-screen entry (activity-alias) per look and exactly one is enabled. There is one
 * icon per look, not per dark / light: it must not change every evening.
 *
 * Kept on this phone only: launchers differ, so it is neither synced nor in the backup.
 */
object LauncherIcon {

    private const val PREFS = "launcher_icon"
    private const val KEY_FOLLOW = "follow"

    /** Cosmic is the default entry and keeps the name shortcuts have pointed to since 1.0. */
    private val ENTRIES = mapOf(
        AppTheme.Family.COSMIC to "com.g3rww.glucoface.ui.MainActivity",
        AppTheme.Family.SIMPLE to "com.g3rww.glucoface.ui.SimpleIcon",
        AppTheme.Family.ORRERY to "com.g3rww.glucoface.ui.OrreryIcon",
    )

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun follows(context: Context): Boolean = prefs(context).getBoolean(KEY_FOLLOW, false)

    fun setFollows(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_FOLLOW, on).apply()

    /**
     * Enables the entry for [theme]. Called when the app leaves the screen: the open app
     * belongs to the old entry and must close. Returns true if the entry changed, false when the
     * right one was already on.
     */
    fun apply(context: Context, theme: Int): Boolean {
        val wanted = if (follows(context)) AppTheme.family(theme) else AppTheme.Family.COSMIC
        // The new entry on first, so there is never a moment without any.
        return ENTRIES.keys.sortedByDescending { it == wanted }.map { set(context, it, it == wanted) }.any { it }
    }

    private fun set(context: Context, family: AppTheme.Family, on: Boolean): Boolean {
        val name = ComponentName(context.packageName, ENTRIES.getValue(family))
        val state = when {
            on == (family == AppTheme.Family.COSMIC) -> PackageManager.COMPONENT_ENABLED_STATE_DEFAULT // as in the manifest
            on -> PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else -> PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }
        val pm = context.packageManager
        if (pm.getComponentEnabledSetting(name) == state) return false
        pm.setComponentEnabledSetting(name, state, PackageManager.DONT_KILL_APP)
        return true
    }
}
