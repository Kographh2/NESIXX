package com.example.data.providers

import com.example.domain.ArtistSummary
import com.example.domain.LyricLine
import com.example.domain.LyricsData
import com.example.domain.MusicSourceProvider
import com.example.domain.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class YtmHomeDiscovery(
    val trending: List<Track>,
    val newReleases: List<Track>,
    val artists: List<ArtistSummary>,
    val extraShelves: List<Pair<String, List<Track>>>
)

/**
 * Direct YouTube Music InnerTube metadata, artist, chart, and lyrics provider.
 *
 * Uses global default YouTube Music (no region lock) so Indonesian bands (e.g., Alkateri,
 * Hindia, .Feast) and international artists are always searchable immediately without
 * requiring a separate deployed backend or region configuration.
 *
 * Strictly fetches metadata, artwork, artist profiles, and lyrics ONLY.
 * Never calls player/cipher/download endpoints or extracts copyrighted audio streams.
 */
class YouTubeMusicMetadataProvider(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
) : MusicSourceProvider {

    override val providerId: String = "ytmusic-api"
    override val displayName: String = "YouTube Music"
    override val supportsOfflineDownload: Boolean = false

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val baseUrl = "https://music.youtube.com/youtubei/v1"

    private fun buildContext(): JSONObject = JSONObject().apply {
        put(
            "client",
            JSONObject().apply {
                put("clientName", "WEB_REMIX")
                put("clientVersion", "1.20250101.01.00")
                put("hl", "en")
            }
        )
    }

    private fun postJson(endpoint: String, body: JSONObject): JSONObject? {
        return try {
            val payload = JSONObject(body.toString()).apply {
                put("context", buildContext())
            }
            val req = Request.Builder()
                .url("$baseUrl/$endpoint?prettyPrint=false")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Accept", "application/json")
                .header("User-Agent", "Mozilla/5.0")
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) null else JSONObject(raw)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun upgradeThumbnail(url: String?): String {
        val raw = url?.trim().orEmpty()
        if (raw.isBlank()) return ""
        return raw
            .replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
            .replace(Regex("=s\\d+"), "=s544")
    }

    private fun pickBestThumbnail(thumbnails: JSONArray?): String {
        if (thumbnails == null || thumbnails.length() == 0) return ""
        var bestUrl = ""
        var bestArea = -1
        for (i in 0 until thumbnails.length()) {
            val t = thumbnails.optJSONObject(i) ?: continue
            val url = t.optString("url").trim()
            if (url.isBlank()) continue
            val area = t.optInt("width", 0) * t.optInt("height", 0)
            if (area >= bestArea) {
                bestArea = area
                bestUrl = url
            }
        }
        return upgradeThumbnail(bestUrl)
    }

    private fun joinRuns(runs: JSONArray?): String {
        if (runs == null) return ""
        val sb = StringBuilder()
        for (i in 0 until runs.length()) {
            sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
        }
        return sb.toString().trim()
    }

    private fun parseDurationMs(raw: String): Long {
        val clean = raw.trim()
        if (!clean.matches(Regex("^\\d{1,2}(:\\d{2}){1,2}$"))) return 0L
        val parts = clean.split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1000L
            3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun parseSongItems(json: JSONObject?, limit: Int): List<Track> {
        val sections = json
            ?.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()

        val tracks = mutableListOf<Track>()
        val seen = mutableSetOf<String>()

        for (s in 0 until sections.length()) {
            val shelf = sections.optJSONObject(s)?.optJSONObject("musicShelfRenderer") ?: continue
            val contents = shelf.optJSONArray("contents") ?: continue
            for (i in 0 until contents.length()) {
                val renderer = contents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")?.trim().orEmpty()
                if (videoId.isBlank() || !seen.add(videoId)) continue

                val flex = renderer.optJSONArray("flexColumns") ?: continue
                val title = joinRuns(
                    flex.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                )
                if (title.isBlank()) continue

                val subtitle = joinRuns(
                    flex.optJSONObject(1)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                )
                val metaParts = subtitle.split(" • ").map { it.trim() }.filter { it.isNotBlank() }
                val filteredMeta = metaParts.filterNot {
                    it.equals("Song", ignoreCase = true) ||
                        it.equals("Video", ignoreCase = true) ||
                        it.equals("Single", ignoreCase = true)
                }

                var durationMs = 0L
                val nonDurationParts = mutableListOf<String>()
                for (part in filteredMeta) {
                    val parsed = parseDurationMs(part)
                    if (parsed > 0L) durationMs = parsed else nonDurationParts.add(part)
                }

                val artist = nonDurationParts.getOrNull(0).orEmpty().ifBlank { "Unknown Artist" }
                val album = nonDurationParts.getOrNull(1).orEmpty()
                val artwork = pickBestThumbnail(
                    renderer.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                )

                tracks.add(
                    Track(
                        id = videoId,
                        title = title,
                        artist = artist,
                        album = album,
                        artworkUrl = artwork,
                        audioUrl = "",
                        durationMs = durationMs,
                        sourceProvider = providerId,
                        format = "",
                        isLocal = false
                    )
                )
                if (tracks.size >= limit) return tracks
            }
        }
        return tracks
    }

    private fun parseArtistSearchItems(json: JSONObject?, limit: Int): List<ArtistSummary> {
        val sections = json
            ?.optJSONObject("contents")
            ?.optJSONObject("tabbedSearchResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()

        val list = mutableListOf<ArtistSummary>()
        val seen = mutableSetOf<String>()
        for (s in 0 until sections.length()) {
            val shelf = sections.optJSONObject(s)?.optJSONObject("musicShelfRenderer") ?: continue
            val contents = shelf.optJSONArray("contents") ?: continue
            for (i in 0 until contents.length()) {
                val renderer = contents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val browseId = renderer.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?.trim()
                    .orEmpty()
                val flex = renderer.optJSONArray("flexColumns") ?: continue
                val name = joinRuns(
                    flex.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                )
                if (name.isBlank() || !seen.add(name.lowercase())) continue
                val avatar = pickBestThumbnail(
                    renderer.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                )
                list.add(
                    ArtistSummary(
                        id = browseId.ifBlank { "ytm_art_${name.hashCode()}" },
                        name = name,
                        avatarUrl = avatar,
                        trackCount = 0,
                        sourceProvider = providerId
                    )
                )
                if (list.size >= limit) return list
            }
        }
        return list
    }

    private fun parseChartArtists(json: JSONObject?, limit: Int = 12): List<ArtistSummary> {
        val sections = json
            ?.optJSONObject("contents")
            ?.optJSONObject("singleColumnBrowseResultsRenderer")
            ?.optJSONArray("tabs")
            ?.optJSONObject(0)
            ?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents") ?: return emptyList()

        val artists = mutableListOf<ArtistSummary>()
        val seen = mutableSetOf<String>()
        for (s in 0 until sections.length()) {
            val carousel = sections.optJSONObject(s)?.optJSONObject("musicCarouselShelfRenderer") ?: continue
            val title = joinRuns(
                carousel.optJSONObject("header")
                    ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                    ?.optJSONObject("title")
                    ?.optJSONArray("runs")
            )
            if (!title.contains("artist", ignoreCase = true)) continue
            val contents = carousel.optJSONArray("contents") ?: continue
            for (i in 0 until contents.length()) {
                val item = contents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                val browseId = item.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optString("browseId")
                    ?.trim()
                    .orEmpty()
                val name = joinRuns(
                    item.optJSONArray("flexColumns")
                        ?.optJSONObject(0)
                        ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        ?.optJSONObject("text")
                        ?.optJSONArray("runs")
                )
                if (name.isBlank() || !seen.add(name.lowercase())) continue
                val avatar = pickBestThumbnail(
                    item.optJSONObject("thumbnail")
                        ?.optJSONObject("musicThumbnailRenderer")
                        ?.optJSONObject("thumbnail")
                        ?.optJSONArray("thumbnails")
                )
                artists.add(
                    ArtistSummary(
                        id = browseId.ifBlank { "ytm_chart_art_${name.hashCode()}" },
                        name = name,
                        avatarUrl = avatar,
                        trackCount = 0,
                        sourceProvider = providerId
                    )
                )
                if (artists.size >= limit) return artists
            }
        }
        return artists
    }

    override suspend fun search(query: String, limit: Int): List<Track> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = JSONObject().apply {
            put("query", trimmed)
            put("params", SONG_SEARCH_PARAMS)
        }
        val primary = parseSongItems(postJson("search", body), limit)
        if (primary.isNotEmpty()) return@withContext primary
        // Fallback without filter params in case an artist/song appears only in mixed results
        val fallbackBody = JSONObject().apply {
            put("query", trimmed)
        }
        parseSongItems(postJson("search", fallbackBody), limit)
    }

    suspend fun searchArtists(query: String, limit: Int = 8): List<ArtistSummary> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return@withContext emptyList()
        val body = JSONObject().apply {
            put("query", trimmed)
            put("params", ARTIST_SEARCH_PARAMS)
        }
        parseArtistSearchItems(postJson("search", body), limit)
    }

    override suspend fun getTrending(limit: Int): List<Track> = withContext(Dispatchers.IO) {
        search("top hits songs", limit)
    }

    suspend fun loadHomeDiscovery(): YtmHomeDiscovery = coroutineScope {
        val chartsDeferred = async(Dispatchers.IO) {
            parseChartArtists(postJson("browse", JSONObject().put("browseId", "FEmusic_charts")), 12)
        }
        val trendingDeferred = async(Dispatchers.IO) { search("top hits viral songs", 16) }
        val newReleasesDeferred = async(Dispatchers.IO) { search("new music releases", 12) }
        val indoIndieDeferred = async(Dispatchers.IO) { search("indonesian indie pop hits", 12) }
        val chillDeferred = async(Dispatchers.IO) { search("chill late night songs", 12) }

        val artists = chartsDeferred.await().ifEmpty {
            searchArtists("popular artists", 10)
        }
        val trending = trendingDeferred.await()
        val newReleases = newReleasesDeferred.await()
        val indoIndie = indoIndieDeferred.await()
        val chill = chillDeferred.await()

        val shelves = buildList {
            if (indoIndie.isNotEmpty()) add("Indie & Pop Picks" to indoIndie)
            if (chill.isNotEmpty()) add("Late Night & Chill" to chill)
        }

        YtmHomeDiscovery(
            trending = trending,
            newReleases = newReleases,
            artists = artists,
            extraShelves = shelves
        )
    }

    override suspend fun getArtistTracks(artistId: String, artistName: String): List<Track> =
        withContext(Dispatchers.IO) {
            search(artistName, limit = 20)
        }

    suspend fun getLyrics(videoId: String, title: String, artist: String): LyricsData? = withContext(Dispatchers.IO) {
        val next = postJson("next", JSONObject().put("videoId", videoId)) ?: return@withContext null
        val tabs = next
            .optJSONObject("contents")
            ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
            ?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs") ?: return@withContext null

        var lyricsBrowseId = ""
        for (i in 0 until tabs.length()) {
            val tab = tabs.optJSONObject(i)?.optJSONObject("tabRenderer") ?: continue
            val tabTitle = tab.optString("title", "")
            val bid = tab.optJSONObject("endpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optString("browseId")
                ?.trim()
                .orEmpty()
            if (bid.startsWith("MPLYt") || tabTitle.equals("Lyrics", ignoreCase = true)) {
                lyricsBrowseId = bid
                break
            }
        }
        if (lyricsBrowseId.isBlank()) return@withContext null

        val browse = postJson("browse", JSONObject().put("browseId", lyricsBrowseId)) ?: return@withContext null
        val shelf = browse
            .optJSONObject("contents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?.optJSONObject(0)
            ?.optJSONObject("musicDescriptionShelfRenderer") ?: return@withContext null

        val text = joinRuns(shelf.optJSONObject("description")?.optJSONArray("runs")).replace("\r\n", "\n").trim()
        if (text.isBlank()) return@withContext null

        val footer = joinRuns(shelf.optJSONObject("footer")?.optJSONArray("runs"))
            .removePrefix("Source:")
            .trim()
        val lines = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { LyricLine(timestampMs = -1L, text = it) }

        LyricsData(
            trackId = videoId,
            title = title,
            artist = artist,
            synced = false,
            plainText = text,
            lines = lines,
            source = if (footer.isNotBlank()) "YouTube Music · $footer" else "YouTube Music"
        )
    }

    companion object {
        // Standard YouTube Music filter params (no region lock)
        private const val SONG_SEARCH_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
        private const val ARTIST_SEARCH_PARAMS = "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D"
    }
}
