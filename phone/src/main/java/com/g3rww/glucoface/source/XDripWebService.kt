package com.g3rww.glucoface.source

import com.g3rww.glucoface.shared.GlucosePoint
import com.g3rww.glucoface.shared.GlucoseReading
import com.g3rww.glucoface.shared.NightscoutClient

/**
 * On-demand read from xDrip+'s local web service (xDrip+ > Settings > Inter-app settings >
 * xDrip Web Service). It serves the Nightscout API on 127.0.0.1:17580, and requests from the
 * phone itself need no API secret. Used only for the manual "Sync now" button; normal updates
 * still arrive as xDrip+ broadcasts with no polling.
 */
object XDripWebService {
    private const val BASE_URL = "http://127.0.0.1:17580"

    /** @throws java.io.IOException when the web service is off or xDrip+ is not running. */
    suspend fun fetchLatest(): GlucoseReading? =
        NightscoutClient.fetchLatest(BASE_URL, token = "")?.copy(source = "xDrip+")

    /** Last 24 h for the graph. */
    suspend fun fetchRecent(): List<GlucosePoint> = NightscoutClient.fetchRecent(BASE_URL, token = "")
}
