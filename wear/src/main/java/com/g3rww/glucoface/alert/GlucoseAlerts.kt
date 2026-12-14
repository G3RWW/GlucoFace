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
import com.g3rww.glucoface.shared.GlucoseFormat
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.GlucoseSettings
import com.g3rww.glucoface.shared.PrefsStore
import com.g3rww.glucoface.ui.StatusActivity

/**
 * Low / high / no-data alerts on the watch itself: vibration plus a notification with snooze
 * buttons. Checked when a reading arrives, so it costs no extra wakeups; only the no-data
 * alert needs one alarm, and that alarm is pushed back by every new reading.
 *
 * Repeats while the value stays out of range: urgent low (below 3.1 mmol/L) every 5 min and
 * even while snoozed, low every 15 min, high every 60 min.
 */
object GlucoseAlerts {

    enum class Kind { URGENT_LOW, LOW, HIGH, NO_DATA }

    private const val CHANNEL = "glucose_alerts"
    private const val NOTIFICATION_ID = 42
    const val URGENT_LOW_MGDL = 55.0 // 3.1 mmol/L

    private const val KEY_SNOOZE_UNTIL = "alertSnoozeUntil"
    private const val KEY_LAST_KIND = "alertLastKind"
    private const val KEY_LAST_AT = "alertLastAt"

    fun onReading(context: Context, reading: GlucoseReading, settings: GlucoseSettings) {
        scheduleNoData(context, reading, settings)
        if (!settings.alertsEnabled || reading.isStale()) return
        val kind = when {
            reading.mgdl < URGENT_LOW_MGDL -> Kind.URGENT_LOW
            reading.mgdl < settings.alertLowMgdl -> Kind.LOW
            reading.mgdl > settings.alertHighMgdl -> Kind.HIGH
            else -> null
        }
        if (kind == null) {
            clear(context)
            return
        }
        val text = GlucoseFormat.value(reading.mgdl, settings.unit) + GlucoseFormat.arrow(reading.direction) +
            " " + GlucoseFormat.unitLabel(settings.unit)
        maybeFire(context, kind, text)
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
        maybeFire(context, Kind.NO_DATA, context.getString(R.string.alert_no_data_text, minutes))
        // Remind again in an hour if data is still missing.
        setNoDataAlarm(context, System.currentTimeMillis() + 60 * 60_000L)
    }

    fun snooze(context: Context, minutes: Int) {
        val store = PrefsStore(context)
        store.putLong(KEY_SNOOZE_UNTIL, System.currentTimeMillis() + minutes * 60_000L)
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    fun snoozedUntil(context: Context): Long =
        PrefsStore(context).getLong(KEY_SNOOZE_UNTIL).takeIf { it > System.currentTimeMillis() } ?: 0L

    /** Back in range: forget the last alert so the next excursion alerts right away. */
    private fun clear(context: Context) {
        val store = PrefsStore(context)
        if (store.getString(KEY_LAST_KIND).isNotEmpty()) {
            store.putString(KEY_LAST_KIND, "")
            store.putLong(KEY_SNOOZE_UNTIL, 0L)
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    private fun maybeFire(context: Context, kind: Kind, text: String) {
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
        vibrate(context, kind)
        notify(context, kind, text)
    }

    private fun vibrate(context: Context, kind: Kind) {
        // Distinct rhythms you can tell apart without looking: lows long, highs short.
        val pattern = when (kind) {
            Kind.URGENT_LOW -> longArrayOf(0, 900, 250, 900, 250, 900, 250, 900)
            Kind.LOW -> longArrayOf(0, 700, 300, 700, 300, 700)
            Kind.HIGH -> longArrayOf(0, 250, 200, 250)
            Kind.NO_DATA -> longArrayOf(0, 120, 150, 120, 150, 120)
        }
        val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return
        // Alarm usage: still vibrates in "bedtime"/do-not-disturb setups that let alarms through.
        vibrator.vibrate(
            VibrationEffect.createWaveform(pattern, -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private fun notify(context: Context, kind: Kind, text: String) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.alert_channel), NotificationManager.IMPORTANCE_HIGH).apply {
                    enableVibration(false) // we vibrate ourselves, with a pattern per alert type
                    setSound(null, null)
                }
            )
        }
        val title = context.getString(
            when (kind) {
                Kind.URGENT_LOW -> R.string.alert_urgent_low
                Kind.LOW -> R.string.alert_low
                Kind.HIGH -> R.string.alert_high
                Kind.NO_DATA -> R.string.alert_no_data
            }
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, StatusActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = android.app.Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_glucose)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(android.app.Notification.CATEGORY_ALARM)
            .setContentIntent(open)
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

    private fun snoozeIntent(context: Context, minutes: Int) = PendingIntent.getBroadcast(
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
