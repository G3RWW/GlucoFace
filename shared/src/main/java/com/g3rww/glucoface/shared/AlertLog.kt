package com.g3rww.glucoface.shared

/** One alert that fired on the watch, and what the wearer did with it. */
data class AlertEntry(
    val timestamp: Long,
    /** URGENT_LOW, LOW, HIGH or NO_DATA. */
    val kind: String,
    /** Glucose at the time, mg/dL; 0 for no-data alerts. */
    val mgdl: Double,
    /** "", "snoozed:<min>", "dismissed". */
    val outcome: String = "",
)

/** Last alerts, kept small: the watch publishes them for the phone's Alerts screen. */
object AlertLog {
    const val KEEP = 20

    fun encode(entries: List<AlertEntry>): String =
        entries.joinToString(";") { "${it.timestamp},${it.kind},${it.mgdl},${it.outcome}" }

    fun decode(text: String): List<AlertEntry> =
        text.split(';').mapNotNull { part ->
            val f = part.split(',')
            if (f.size != 4) return@mapNotNull null
            AlertEntry(
                timestamp = f[0].toLongOrNull() ?: return@mapNotNull null,
                kind = f[1],
                mgdl = f[2].toDoubleOrNull() ?: 0.0,
                outcome = f[3],
            )
        }

    fun add(entries: List<AlertEntry>, e: AlertEntry): List<AlertEntry> = (entries + e).takeLast(KEEP)

    /** Sets the outcome of the most recent alert (snooze / dismiss buttons). */
    fun setLastOutcome(entries: List<AlertEntry>, outcome: String): List<AlertEntry> {
        if (entries.isEmpty()) return entries
        return entries.dropLast(1) + entries.last().copy(outcome = outcome)
    }
}
