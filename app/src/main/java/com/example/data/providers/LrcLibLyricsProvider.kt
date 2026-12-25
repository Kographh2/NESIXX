package com.example.data.providers

import com.example.domain.LyricLine
import com.example.domain.LyricWord
import com.example.domain.LyricsData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Official LRCLIB open lyrics API + LRC timestamp parser (supports enhanced word-level timestamps).
 * Zero API key required. Never fabricates fake lyrics when unavailable.
 */
object LrcLibLyricsProvider {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val LINE_TS_REGEX = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val WORD_TS_REGEX = Regex("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>([^<]+)")

    suspend fun fetchLyrics(trackId: String, title: String, artist: String, durationMs: Long): LyricsData? =
        withContext(Dispatchers.IO) {
            try {
                val encTitle = URLEncoder.encode(title.trim(), "UTF-8")
                val encArtist = URLEncoder.encode(artist.trim(), "UTF-8")
                val durationSec = (durationMs / 1000L).coerceAtLeast(0L)
                val getUrl = "https://lrclib.net/api/get?track_name=$encTitle&artist_name=$encArtist" +
                    if (durationSec > 0) "&duration=$durationSec" else ""
                val exact = requestSingle(getUrl, trackId)
                if (exact != null) return@withContext exact

                val searchUrl = "https://lrclib.net/api/search?q=${URLEncoder.encode("$title $artist".trim(), "UTF-8")}"
                searchLyrics(searchUrl).firstOrNull()?.copy(trackId = trackId)
            } catch (_: Exception) {
                null
            }
        }

    suspend fun searchByQuery(query: String): List<LyricsData> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            val enc = URLEncoder.encode(query.trim(), "UTF-8")
            searchLyrics("https://lrclib.net/api/search?q=$enc")
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun requestSingle(url: String, trackId: String): LyricsData? {
        val req = Request.Builder().url(url).header("User-Agent", "NESIX-Android/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val obj = JSONObject(resp.body?.string().orEmpty())
            return parseLyricsJson(obj, trackId)
        }
    }

    private fun searchLyrics(url: String): List<LyricsData> {
        val req = Request.Builder().url(url).header("User-Agent", "NESIX-Android/1.0").build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val arr = JSONArray(resp.body?.string().orEmpty())
            val out = mutableListOf<LyricsData>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseLyricsJson(obj, "lrclib_${obj.optLong("id", i.toLong())}")?.let { out.add(it) }
            }
            return out
        }
    }

    private fun parseLyricsJson(obj: JSONObject, trackId: String): LyricsData? {
        val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        val plainRaw = obj.optString("plainLyrics", "").takeIf { it.isNotBlank() && it != "null" }
        if (syncedRaw == null && plainRaw == null) return null

        val lines = if (syncedRaw != null) parseLrc(syncedRaw) else {
            plainRaw!!.lines().filter { it.isNotBlank() }.map { s ->
                LyricLine(timestampMs = -1L, text = s.trim())
            }
        }
        return LyricsData(
            trackId = trackId,
            title = obj.optString("trackName", ""),
            artist = obj.optString("artistName", ""),
            synced = syncedRaw != null && lines.isNotEmpty(),
            plainText = syncedRaw ?: plainRaw.orEmpty(),
            lines = lines,
            source = "LRCLIB"
        )
    }

    fun parseLrc(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (line in raw.lines()) {
            val matches = LINE_TS_REGEX.findAll(line).toList()
            if (matches.isEmpty()) continue
            val contentPart = line.substring(matches.last().range.last + 1).trim()
            val words = WORD_TS_REGEX.findAll(contentPart).map { wm ->
                LyricWord(
                    startMs = toMillis(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3]),
                    text = wm.groupValues[4].trim()
                )
            }.toList()
            val cleanText = WORD_TS_REGEX.replace(contentPart) { it.groupValues[4] }.trim()
            if (cleanText.isBlank()) continue
            for (m in matches) {
                val ts = toMillis(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                result.add(LyricLine(timestampMs = ts, text = cleanText, words = words))
            }
        }
        return result.sortedBy { it.timestampMs }
    }

    private fun toMillis(minStr: String, secStr: String, fracStr: String): Long {
        val mins = minStr.toLongOrNull() ?: 0L
        val secs = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return mins * 60_000L + secs * 1000L + ms
    }
}
