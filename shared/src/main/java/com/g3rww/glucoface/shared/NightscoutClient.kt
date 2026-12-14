package com.g3rww.glucoface.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Minimal Nightscout client: one small GET for the last two SGV entries.
 * Uses HttpURLConnection + org.json so no extra libraries end up on the watch.
 */
object NightscoutClient {

    suspend fun fetchLatest(baseUrl: String, token: String): GlucoseReading? = withContext(Dispatchers.IO) {
        val url = buildUrl(baseUrl, token)
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            // Older sites protect reads with API_SECRET (sent as SHA-1), newer ones with tokens.
            if (token.isNotBlank() && !looksLikeAccessToken(token)) {
                setRequestProperty("API-SECRET", sha1(token))
            }
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            parse(body)
        } finally {
            conn.disconnect()
        }
    }

    /** Last [count] readings (newest last), to fill the graph after a reinstall or a gap. */
    suspend fun fetchRecent(baseUrl: String, token: String, count: Int = 288): List<GlucosePoint> = withContext(Dispatchers.IO) {
        val conn = (URL(buildUrl(baseUrl, token, count)).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            if (token.isNotBlank() && !looksLikeAccessToken(token)) setRequestProperty("API-SECRET", sha1(token))
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return@withContext emptyList()
            val arr = JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val sgv = o.optDouble("sgv", Double.NaN)
                val ts = o.optLong("date", 0L)
                if (sgv.isNaN() || ts == 0L) null else GlucosePoint(ts, sgv)
            }.sortedBy { it.timestamp }
        } finally {
            conn.disconnect()
        }
    }

    internal fun buildUrl(baseUrl: String, token: String, count: Int = 2): String {
        val base = baseUrl.trim().trimEnd('/')
        val sb = StringBuilder(base).append("/api/v1/entries/sgv.json?count=").append(count)
        if (token.isNotBlank() && looksLikeAccessToken(token)) {
            sb.append("&token=").append(URLEncoder.encode(token.trim(), "UTF-8"))
        }
        return sb.toString()
    }

    internal fun parse(json: String): GlucoseReading? {
        val arr = JSONArray(json)
        if (arr.length() == 0) return null
        val latest = arr.getJSONObject(0)
        val sgv = latest.optDouble("sgv", Double.NaN)
        if (sgv.isNaN()) return null
        val ts = latest.optLong("date", 0L)
        var direction: String? = latest.optString("direction", "").ifBlank { null }

        var delta: Double? = null
        if (arr.length() > 1) {
            val prev = arr.getJSONObject(1)
            val prevSgv = prev.optDouble("sgv", Double.NaN)
            val prevTs = prev.optLong("date", 0L)
            val gapMin = (ts - prevTs) / 60_000.0
            if (!prevSgv.isNaN() && gapMin in 2.0..12.0) {
                // Normalise to a 5-minute delta even if a reading was skipped.
                delta = (sgv - prevSgv) * 5.0 / gapMin
                if (direction == null || direction == "NONE") {
                    direction = GlucoseFormat.directionFromSlope((sgv - prevSgv) / gapMin)
                }
            }
        }
        return GlucoseReading(sgv, ts, direction, delta, source = "Nightscout")
    }

    /** Nightscout access tokens look like "name-0123456789abcdef". */
    private fun looksLikeAccessToken(token: String): Boolean =
        Regex("^[a-z0-9_]+-[0-9a-f]{16}$", RegexOption.IGNORE_CASE).matches(token.trim())

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.trim().toByteArray())
            .joinToString("") { "%02x".format(it) }
}
