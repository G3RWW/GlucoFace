package com.g3rww.glucoface.sync

import android.content.Context
import android.net.Uri
import com.g3rww.glucoface.shared.AlertEntry
import com.g3rww.glucoface.shared.AlertLog
import com.g3rww.glucoface.shared.Buzz
import com.g3rww.glucoface.shared.DataPaths
import com.g3rww.glucoface.shared.VibrationPattern
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.tasks.await

/** One-off commands to the watch app (messages) and the alert log it shares back. */
object WatchCommands {

    data class AlertState(val log: List<AlertEntry>, val snoozedUntil: Long)

    /** Sends to every reachable watch with the GlucoFace app. Returns how many got it. */
    suspend fun send(context: Context, command: String): Int {
        val nodes = Wearable.getCapabilityClient(context)
            .getCapability(DataPaths.WATCH_APP_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes
        val messages = Wearable.getMessageClient(context)
        var sent = 0
        for (node in nodes) {
            if (runCatching { messages.sendMessage(node.id, DataPaths.COMMAND, command.encodeToByteArray()).await() }.isSuccess) sent++
        }
        return sent
    }

    /** 0 ends the snooze. Returns how many watches got it. */
    suspend fun snooze(context: Context, minutes: Int) = send(context, com.g3rww.glucoface.shared.Snooze.command(minutes))

    suspend fun vibrate(context: Context, buzzes: List<Buzz>) =
        send(context, DataPaths.CMD_VIBRATE + VibrationPattern.encode(buzzes))

    /** Latest alert log among connected watches; null before any watch has published one. */
    suspend fun alertState(context: Context): AlertState? {
        val uri = Uri.Builder().scheme("wear").authority("*").path(DataPaths.ALERT_LOG).build()
        val buffer = Wearable.getDataClient(context).getDataItems(uri).await()
        try {
            return buffer.map { item ->
                val map = DataMapItem.fromDataItem(item).dataMap
                AlertState(AlertLog.decode(map.getString(DataPaths.KEY_LOG, "")), map.getLong(DataPaths.KEY_SNOOZED_UNTIL, 0L))
            }.maxByOrNull { it.log.lastOrNull()?.timestamp ?: 0L }
        } finally {
            buffer.release()
        }
    }

    /** Name of a connected watch, or null if none is connected now. */
    suspend fun connectedWatch(context: Context): String? =
        Wearable.getNodeClient(context).connectedNodes.await().firstOrNull()?.displayName
}
