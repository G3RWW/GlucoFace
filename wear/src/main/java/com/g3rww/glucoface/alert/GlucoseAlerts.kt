package com.g3rww.glucoface.alert

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import com.g3rww.glucoface.R
import com.g3rww.glucoface.shared.AlertEntry
import com.g3rww.glucoface.shared.AlertLog
import com.g3rww.glucoface.shared.Buzz
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.shared.VibrationPattern
import com.g3rww.glucoface.tile.Tiles
import com.g3rww.glucoface.ui.AlertActivity
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable

/**
 * Low / high / no-data alerts on the watch itself: the vibration pattern chosen on the phone,
 * a full-screen alert (snooze with the bezel) and a notification. Checked when a reading
 * arrives, so it costs no extra wakeups; only the no-data alert needs one alarm, and that
 * alarm is pushed back by every new reading.
 *
 * Repeats while the value stays out of range: urgent low (below 3.1 mmol/L) every 5 min and
 * even while snoozed, low every 15 min, high every 60 min.
 */
object GlucoseAlerts {

    enum class Kind { URGENT_LOW, LOW, HIGH, NO_DATA }

    private const val CHANNEL = "glucose_alerts_v2"
    private const val NOTIFICATION_ID = 42
    private const val HINT_ID = 43
    const val URGENT_LOW_MGDL = 55.0 // 3.1 mmol/L

    private const val KEY_SNOOZE_UNTIL = "alertSnoozeUntil"
    private const val KEY_LAST_KIND = "alertLastKind"
    private const val KEY_LAST_AT = "alertLastAt"

    fun onReading(context: Context, reading: GlucoseReading, settings: GlucoseSettings) {
        scheduleNoData(context, reading, settings)
        if (!settings.alertsEnabled || reading.isStale()) return
        val kind = kindFor(reading, settings)
        if (kind == null) {
            clear(context)
            return
        }
        val text = GlucoseFormat.value(reading.mgdl, settings.unit) + GlucoseFormat.arrow(reading.direction) +
            " " + GlucoseFormat.unitLabel(settings.unit)
        maybeFire(context, kind, text, reading.mgdl)
    }

    /** Which alert a reading calls for (null = in range). The alert screen uses it too. */
    fun kindFor(reading: GlucoseReading, settings: GlucoseSettings): Kind? = when {
        reading.mgdl < URGENT_LOW_MGDL -> Kind.URGENT_LOW
        reading.mgdl < settings.alertLowMgdl -> Kind.LOW
        reading.mgdl > settings.alertHighMgdl -> Kind.HIGH
        else -> null
    }

    /** Called by the no-data alarm. */
    fun onNoDataAlarm(context: Context) {
        val store = PrefsStore(context)
        val settings = store.settings()
        if (!settings.alertsEnabled || settings.alertNoDataMin <= 0) return
        val latest = store.latestReading()
        val limit = settings.alertNoDataMin * 60_000L
        val age = latest?.ageMillis() ?: Long.MAX_VALUE
        if (age < limit) return
        val minutes = if (latest == null) settings.alertNoDataMin.toLong() else age / 60_000L
        maybeFire(context, Kind.NO_DATA, context.getString(R.string.alert_no_data_text, minutes), 0.0)
        // Remind again in an hour if data is still missing.
        setNoDataAlarm(context, System.currentTimeMillis() + 60 * 60_000L)
    }

    /** Snoozes all alerts but urgent low; 0 ends a snooze. */
    fun snooze(context: Context, minutes: Int) {
        val store = PrefsStore(context)
        store.putLong(KEY_SNOOZE_UNTIL, com.g3rww.glucoface.shared.Snooze.until(System.currentTimeMillis(), minutes))
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        if (minutes > 0 && store.getString(KEY_LAST_KIND).isNotEmpty()) setOutcome(context, "snoozed:$minutes")
        else publishLog(context)
        Tiles.refresh(context)
    }

    /** "OK" on the alert screen. */
    fun dismiss(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        setOutcome(context, "dismissed")
        Tiles.refresh(context)
    }

    fun snoozedUntil(context: Context): Long =
        PrefsStore(context).getLong(KEY_SNOOZE_UNTIL).takeIf { it > System.currentTimeMillis() } ?: 0L

    /** The alert that is going on now (out of range and not yet back), or null. */
    fun activeKind(context: Context): Kind? =
        PrefsStore(context).getString(KEY_LAST_KIND).takeIf { it.isNotEmpty() }?.let { runCatching { Kind.valueOf(it) }.getOrNull() }

    /** Back in range: forget the last alert so the next excursion alerts right away. */
    private fun clear(context: Context) {
        val store = PrefsStore(context)
        if (store.getString(KEY_LAST_KIND).isNotEmpty()) {
            store.putString(KEY_LAST_KIND, "")
            store.putLong(KEY_SNOOZE_UNTIL, 0L)
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
            val log = store.alertLog()
            if (log.lastOrNull()?.outcome == "") store.saveAlertLog(AlertLog.setLastOutcome(log, "cleared"))
            publishLog(context)
            Tiles.refresh(context)
        }
    }

    private fun maybeFire(context: Context, kind: Kind, text: String, mgdl: Double) {
        val store = PrefsStore(context)
        val now = System.currentTimeMillis()
        if (kind != Kind.URGENT_LOW && store.getLong(KEY_SNOOZE_UNTIL) > now) return
        val repeatMs = when (kind) {
            Kind.URGENT_LOW -> 5 * 60_000L
            Kind.LOW -> 15 * 60_000L
            Kind.HIGH -> 60 * 60_000L
            Kind.NO_DATA -> 55 * 60_000L
        }
        val sameKind = store.getString(KEY_LAST_KIND) == kind.name
        if (sameKind && now - store.getLong(KEY_LAST_AT) < repeatMs) return
        store.putString(KEY_LAST_KIND, kind.name)
        store.putLong(KEY_LAST_AT, now)
        store.saveAlertLog(AlertLog.add(store.alertLog(), AlertEntry(now, kind.name, mgdl)))
        val s = store.settings()
        if (!quietNow(context, kind, s)) play(context, patternFor(kind, s))
        notify(context, kind, text)
        publishLog(context)
        Tiles.refresh(context)
    }

    /**
     * On the charger the watch stays still (the screen and notification still show, the phone
     * keeps alerting). Urgent low can be set to buzz anyway.
     */
    fun quietNow(context: Context, kind: Kind, s: GlucoseSettings): Boolean =
        s.quietCharging && isCharging(context) && !(kind == Kind.URGENT_LOW && s.urgentWhileCharging)

    fun isCharging(context: Context): Boolean =
        context.getSystemService(android.os.BatteryManager::class.java)?.isCharging == true

    /** The buzzes this alert plays (urgent low always at full strength). */
    fun patternFor(kind: Kind, s: GlucoseSettings): List<Buzz> {
        val v = when (kind) {
            Kind.URGENT_LOW -> s.vibUrgentLow
            Kind.LOW -> s.vibLow
            Kind.HIGH -> s.vibHigh
            Kind.NO_DATA -> s.vibNoData
        }
        val strength = if (kind == Kind.URGENT_LOW) 2 else v.strength
        val buzzes = VibrationPattern.buzzes(v.preset, strength, s.customPattern)
        return if (kind == Kind.URGENT_LOW) buzzes.map { it.copy(level = 2) } else buzzes
    }

    /** Plays a pattern with strengths when the motor supports it, else on/off only. */
    fun play(context: Context, buzzes: List<Buzz>) {
        if (buzzes.isEmpty()) return
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        val effect = if (vibrator.hasAmplitudeControl()) {
            val (timings, amps) = VibrationPattern.waveform(buzzes)
            VibrationEffect.createWaveform(timings, amps, -1)
        } else {
            VibrationEffect.createWaveform(VibrationPattern.timingsOnly(buzzes), -1)
        }
        // Alarm usage: still vibrates in "bedtime"/do-not-disturb setups that let alarms through.
        vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
    }

    private fun setOutcome(context: Context, outcome: String) {
        val store = PrefsStore(context)
        store.saveAlertLog(AlertLog.setLastOutcome(store.alertLog(), outcome))
        publishLog(context)
    }

    /** Recent alerts + snooze state for the phone's Alerts screen. Rare: only when an alert changes. */
    fun publishLog(context: Context) {
        val store = PrefsStore(context)
        val request = PutDataMapRequest.create(DataPaths.ALERT_LOG).apply {
            dataMap.putString(DataPaths.KEY_LOG, AlertLog.encode(store.alertLog()))
            dataMap.putLong(DataPaths.KEY_SNOOZED_UNTIL, snoozedUntil(context))
        }.asPutDataRequest()
        runCatching { Wearable.getDataClient(context).putDataItem(request) }
    }

    private fun channel(context: Context): NotificationManager {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.deleteNotificationChannel("glucose_alerts") // old channel (before full-screen alerts)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(false) // we vibrate ourselves, with the pattern picked on the phone
                    setSound(null, null)
                }
            )
        }
        return nm
    }

    private fun notify(context: Context, kind: Kind, text: String) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = channel(context)
        val title = context.getString(
            when (kind) {
                Kind.URGENT_LOW -> R.string.alert_urgent_low
                Kind.LOW -> R.string.alert_low
                Kind.HIGH -> R.string.alert_high
                Kind.NO_DATA -> R.string.alert_no_data
            }
        )
        val screen = PendingIntent.getActivity(
            context, 0,
            Intent(context, AlertActivity::class.java)
                .putExtra(AlertActivity.EXTRA_KIND, kind.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_glucose)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(android.app.Notification.CATEGORY_ALARM)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true) // the big alert screen, even with the display off
            .setAutoCancel(true)
        for (minutes in intArrayOf(30, 60)) {
            builder.addAction(
                android.app.Notification.Action.Builder(
                    Icon.createWithResource(context, R.drawable.ic_glucose),
                    context.getString(R.string.alert_snooze, minutes),
                    snoozeIntent(context, minutes),
                ).build()
            )
        }
        nm.notify(NOTIFICATION_ID, builder.build())
    }

    /** "Edit complications on watch" on the phone: the watch face editor can only be opened by hand. */
    fun showCustomiseHint(context: Context) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = channel(context)
        nm.notify(
            HINT_ID,
            android.app.Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_glucose)
                .setContentTitle(context.getString(R.string.customise_title))
                .setContentText(context.getString(R.string.customise_text))
                .setStyle(android.app.Notification.BigTextStyle().bigText(context.getString(R.string.customise_text)))
                .setTimeoutAfter(5 * 60_000L)
                .setAutoCancel(true)
                .build(),
        )
    }

    fun snoozeIntent(context: Context, minutes: Int): PendingIntent = PendingIntent.getBroadcast(
        context, minutes,
        Intent(context, SnoozeReceiver::class.java).putExtra(SnoozeReceiver.EXTRA_MINUTES, minutes),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** One wakeup alarm at "last reading + N minutes"; every new reading moves it forward. */
    private fun scheduleNoData(context: Context, reading: GlucoseReading, settings: GlucoseSettings) {
        if (!settings.alertsEnabled || settings.alertNoDataMin <= 0) {
            context.getSystemService(AlarmManager::class.java).cancel(noDataIntent(context))
            return
        }
        setNoDataAlarm(context, reading.timestamp + settings.alertNoDataMin * 60_000L + 30_000L)
    }

    /** Settings changed on the phone: arm or disarm the no-data alarm. */
    fun onSettings(context: Context, settings: GlucoseSettings) {
        val latest = PrefsStore(context).latestReading()
        if (latest != null) scheduleNoData(context, latest, settings)
        else if (!settings.alertsEnabled) context.getSystemService(AlarmManager::class.java).cancel(noDataIntent(context))
        if (!settings.alertsEnabled) clear(context)
    }

    private fun setNoDataAlarm(context: Context, at: Long) {
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            at.coerceAtLeast(System.currentTimeMillis() + 60_000L),
            noDataIntent(context),
        )
    }

    private fun noDataIntent(context: Context) = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, NoDataReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
