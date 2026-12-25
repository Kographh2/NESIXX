package com.example.data.providers

import com.example.domain.MusicSourceProvider
import com.example.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Official Audius Public Discovery REST API provider.
 * Zero API key required, legal licensed direct MP3 streaming playback URLs.
 */
class AudiusSourceProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) : MusicSourceProvider {

    override val providerId: String = "audius"
    override val displayName: String = "Audius"
    override val supportsOfflineDownload: Boolean = true

    @Volatile
    private var cachedHost: String? = null

    private fun resolveHost(): String {
        cachedHost?.let { return it }
        return try {
            val req = Request.Builder()
                .url("https://api.audius.co")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val arr = JSONObject(body).optJSONArray("data")
                val host = if (arr != null && arr.length() > 0) arr.optString(0) else null
                (host ?: "https://discoveryprovider.audius.co").also { cachedHost = it }
            }
        } catch (_: Exception) {
            "https://discoveryprovider.audius.co"
        }
    }

    override suspend fun getTrending(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        try {
            val host = resolveHost()
            val url = "$host/v1/tracks/trending?app_name=NESIX&limit=$limit"
            fetchTracks(host, url)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun search(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            val host = resolveHost()
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "$host/v1/tracks/search?query=$encoded&app_name=NESIX&limit=$limit"
            fetchTracks(host, url)
        } catch (_: Exception) {
            emptyList()
        }
    }

    override suspend fun getArtistTracks(artistId: String, artistName: String): List<Track> =
        withContext(Dispatchers.IO) {
            search(artistName, limit = 15)
        }

    private fun fetchTracks(host: String, url: String): List<Track> {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "NESIX-Android/1.0")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val raw = resp.body?.string().orEmpty()
            val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
            val list = mutableListOf<Track>()
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val title = obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                val userObj = obj.optJSONObject("user")
                val artist = userObj?.optString("name")?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
                val artworkObj = obj.optJSONObject("artwork")
                val art = artworkObj?.optString("480x480")
                    ?.ifBlank { artworkObj.optString("1000x1000") }
                    ?.ifBlank { artworkObj.optString("150x150") }
                    .orEmpty()
                val durationSec = obj.optLong("duration", 0L)
                val genre = obj.optString("genre", "")
                val playCount = obj.optLong("play_count", 0L)
                val releaseDate = obj.optString("release_date", "")
                val streamUrl = "$host/v1/tracks/$id/stream?app_name=NESIX"
                list.add(
                    Track(
                        id = "audius_$id",
                        title = title,
                        artist = artist,
                        album = obj.optString("album", "").ifBlank { genre.ifBlank { "Single" } },
                        artworkUrl = art,
                        audioUrl = streamUrl,
                        durationMs = durationSec * 1000L,
                        sourceProvider = providerId,
                        format = "MP3",
                        sampleRateHz = 44100,
                        bitrateKbps = 320,
                        genre = genre,
                        playCount = playCount,
                        releaseDate = releaseDate
                    )
                )
            }
            return list
        }
    }
}
