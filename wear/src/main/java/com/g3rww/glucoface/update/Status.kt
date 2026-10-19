package com.g3rww.glucoface.update

import android.content.Context
import com.g3rww.glucoface.shared.DataPaths
import com.google.android.gms.wearable.Wearable

/** Sends a short status text to the phone app (shown as a toast there). Fire-and-forget. */
object Status {
    fun send(context: Context, message: String, nodeId: String? = null) {
        val messages = Wearable.getMessageClient(context)
        val bytes = message.toByteArray()
        if (nodeId != null) {
            messages.sendMessage(nodeId, DataPaths.FACE_RESULT, bytes)
        } else {
            Wearable.getNodeClient(context).connectedNodes.addOnSuccessListener { nodes ->
                nodes.forEach { messages.sendMessage(it.id, DataPaths.FACE_RESULT, bytes) }
            }
        }
    }
}
