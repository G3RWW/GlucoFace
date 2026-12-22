package com.g3rww.glucoface.shared

/** Snoozing alerts, shared by the phone (start / end) and the watch (keeps the time). */
object Snooze {
    /** Minutes asked for when "snooze:" comes without a number. */
    const val DEFAULT_MINUTES = 30

    /** Phone → watch command; 0 ends a snooze. */
    fun command(minutes: Int): String = DataPaths.CMD_SNOOZE + minutes.coerceAtLeast(0)

    /** Minutes in a "snooze:<minutes>" command: 0 ends the snooze. */
    fun minutesOf(command: String): Int =
        command.removePrefix(DataPaths.CMD_SNOOZE).toIntOrNull()?.coerceAtLeast(0) ?: DEFAULT_MINUTES

    /** When a snooze of [minutes] started at [now] ends; 0 means not snoozed. */
    fun until(now: Long, minutes: Int): Long = if (minutes <= 0) 0L else now + minutes * 60_000L

    /** Whole minutes left (rounded up), 0 once it has ended. */
    fun minutesLeft(until: Long, now: Long): Int =
        if (until <= now) 0 else ((until - now + 59_999L) / 60_000L).toInt()
}
