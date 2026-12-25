package com.example.data.repository

import com.example.data.remote.ApiClientFactory
import com.example.data.remote.api.NesixMusicApi
import com.example.data.remote.dto.AlbumResponseDto
import com.example.data.remote.dto.ApiEnvelopeDto
import com.example.data.remote.dto.ChartsDataDto
import com.example.data.remote.dto.HomeDataDto
import com.example.data.remote.dto.LyricsResponseDto
import com.example.data.remote.dto.SongDto
import com.example.domain.model.AlbumDetail
import com.example.domain.model.BackendHealth
import com.example.domain.model.CatalogTrack
import com.example.domain.model.ChartCategory
import com.example.domain.model.ChartsFeed
import com.example.domain.model.HomeFeed
import com.example.domain.model.LyricsFormat
import com.example.domain.model.TimedWord
import com.example.domain.model.UnifiedLyricLine
import com.example.domain.model.UnifiedLyrics
import com.example.domain.repository.ApiResult
import com.example.domain.repository.MusicRepository
import com.example.presentation.lyrics.LyricsFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.squareup.moshi.Types
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Production implementation of [MusicRepository] backed by Retrofit + OkHttp + Moshi.
 *
 * Includes:
 * - In-memory TTL cache (30 min for home/charts/album, 5 min for search, 60 min for lyrics)
 * - Persistent optional home JSON cache callbacks for fast startup & offline fallback
 * - Timeout, network, and normalized error handling
 * - Proper coroutine CancellationException propagation
 */
class MusicRepositoryImpl(
    initialBaseUrl: String,
    private val apiProvider: (String) -> NesixMusicApi = { url -> ApiClientFactory.createMusicApi(url) },
    private val readCachedHomeJson: (suspend () -> String?)? = null,
    private val writeCachedHomeJson: (suspend (String) -> Unit)? = null,
    private val timeMsProvider: () -> Long = { System.currentTimeMillis() },
    private val regionProvider: () -> String = { Locale.getDefault().country.uppercase(Locale.US).takeIf { it.length == 2 } ?: "ID" },
    private val langProvider: () -> String = { Locale.getDefault().language.lowercase(Locale.US).takeIf { it.length == 2 } ?: "id" }
) : MusicRepository {

    private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)

    @Volatile
    private var currentBaseUrl: String = ApiClientFactory.normalizeBaseUrl(initialBaseUrl)

    @Volatile
    private var cachedApi: NesixMusicApi? = null

    private val searchCache = ConcurrentHashMap<String, CacheEntry<List<CatalogTrack>>>()
    private val lyricsCache = ConcurrentHashMap<String, CacheEntry<UnifiedLyrics>>()
    private val albumCache = ConcurrentHashMap<String, CacheEntry<AlbumDetail>>()
    private val chartsCache = ConcurrentHashMap<String, CacheEntry<ChartsFeed>>()
    @Volatile
    private var homeCache: CacheEntry<HomeFeed>? = null

    override val baseUrl: String
        get() = currentBaseUrl

    override val isConfigured: Boolean
        get() = currentBaseUrl.startsWith("http://") || currentBaseUrl.startsWith("https://")

    override fun updateBaseUrl(newBaseUrl: String) {
        val normalized = ApiClientFactory.normalizeBaseUrl(newBaseUrl)
        if (normalized != currentBaseUrl) {
            currentBaseUrl = normalized
            cachedApi = null
            searchCache.clear()
            homeCache = null
            chartsCache.clear()
            albumCache.clear()
            lyricsCache.clear()
        }
    }

    private fun requireApi(): NesixMusicApi? {
        if (!isConfigured) return null
        return cachedApi ?: synchronized(this) {
            cachedApi ?: try {
                apiProvider(currentBaseUrl).also { cachedApi = it }
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun checkHealth(): ApiResult<BackendHealth> = withContext(Dispatchers.IO) {
        val api = requireApi() ?: return@withContext notConfiguredError()
        executeCall(
            call = { api.getHealth() },
            mapper = { dto ->
                BackendHealth(
                    apiStatus = dto.api,
                    version = dto.version,
                    providerStatus = dto.provider?.status ?: "unknown",
                    cacheBackend = dto.cache?.backend ?: "unknown"
                )
            }
        )
    }

    override suspend fun searchSongs(query: String, limit: Int): ApiResult<List<CatalogTrack>> =
        withContext(Dispatchers.IO) {
            val cleaned = query.trim()
            if (cleaned.isEmpty()) {
                return@withContext ApiResult.Success(emptyList())
            }
            val api = requireApi() ?: return@withContext notConfiguredError()
            val gl = regionProvider()
            val hl = langProvider()
            val effLimit = limit.coerceIn(1, 30)
            val cacheKey = "$gl:$hl:${cleaned.lowercase()}:$effLimit"
            val now = timeMsProvider()
            searchCache[cacheKey]?.takeIf { now < it.expiresAtMs }?.let {
                return@withContext ApiResult.Success(it.value, fromCache = true)
            }

            val res = executeCall(
                call = { api.searchSongs(cleaned, effLimit, gl, hl) },
                mapper = { dto -> dto.items.mapNotNull { it.toCatalogTrack() } }
            )
            if (res is ApiResult.Success) {
                searchCache[cacheKey] = CacheEntry(res.data, now + SEARCH_TTL_MS)
            }
            res
        }

    override suspend fun getHomeFeed(forceRefresh: Boolean): ApiResult<HomeFeed> =
        withContext(Dispatchers.IO) {
            val now = timeMsProvider()
            val gl = regionProvider()
            val hl = langProvider()
            if (!forceRefresh) {
                homeCache?.takeIf { now < it.expiresAtMs && it.value.region == gl }?.let {
                    return@withContext ApiResult.Success(it.value.copy(cached = true), fromCache = true)
                }
            }

            val api = requireApi()
            if (api == null) {
                val offline = readPersistedHome()
                return@withContext if (offline != null) {
                    ApiResult.Success(offline.copy(cached = true), fromCache = true)
                } else {
                    notConfiguredError()
                }
            }

            val res = executeCall(
                call = { api.getHome(refresh = forceRefresh, gl = gl, hl = hl) },
                mapper = { dto ->
                    persistHomeDto(dto)
                    dto.toHomeFeed(cached = false, fallbackRegion = gl)
                }
            )
            when (res) {
                is ApiResult.Success -> {
                    homeCache = CacheEntry(res.data, now + HOME_TTL_MS)
                    res
                }
                is ApiResult.Error -> {
                    val offline = readPersistedHome()
                    if (offline != null) ApiResult.Success(offline.copy(cached = true), fromCache = true)
                    else res
                }
            }
        }

    override suspend fun getCharts(country: String?): ApiResult<ChartsFeed> =
        withContext(Dispatchers.IO) {
            val api = requireApi() ?: return@withContext notConfiguredError()
            val gl = (country ?: regionProvider()).uppercase(Locale.US)
            val hl = langProvider()
            val key = "$gl:$hl"
            val now = timeMsProvider()
            chartsCache[key]?.takeIf { now < it.expiresAtMs }?.let {
                return@withContext ApiResult.Success(it.value.copy(cached = true), fromCache = true)
            }

            val res = executeCall(
                call = { api.getCharts(gl, hl) },
                mapper = { dto -> dto.toChartsFeed(cached = false, fallbackRegion = gl) }
            )
            if (res is ApiResult.Success) {
                chartsCache[key] = CacheEntry(res.data, now + CHARTS_TTL_MS)
            }
            res
        }

    override suspend fun getLyricsByVideoId(
        videoId: String,
        title: String,
        artist: String
    ): ApiResult<UnifiedLyrics> = withContext(Dispatchers.IO) {
        val cleaned = videoId.trim()
        if (cleaned.isEmpty()) {
            return@withContext ApiResult.Error("INVALID_INPUT", "Missing video ID.")
        }
        val api = requireApi() ?: return@withContext notConfiguredError()
        val now = timeMsProvider()
        lyricsCache[cleaned]?.takeIf { now < it.expiresAtMs }?.let {
            return@withContext ApiResult.Success(it.value, fromCache = true)
        }

        val res = executeCall(
            call = { api.getLyrics(cleaned, regionProvider(), langProvider()) },
            mapper = { dto -> dto.toUnifiedLyrics(cleaned) }
        )
        if (res is ApiResult.Success) {
            lyricsCache[cleaned] = CacheEntry(res.data, now + LYRICS_TTL_MS)
        }
        res
    }

    override suspend fun getAlbum(browseId: String): ApiResult<AlbumDetail> =
        withContext(Dispatchers.IO) {
            val cleaned = browseId.trim()
            if (cleaned.isEmpty()) {
                return@withContext ApiResult.Error("INVALID_INPUT", "Missing album browse ID.")
            }
            val api = requireApi() ?: return@withContext notConfiguredError()
            val now = timeMsProvider()
            albumCache[cleaned]?.takeIf { now < it.expiresAtMs }?.let {
                return@withContext ApiResult.Success(it.value, fromCache = true)
            }

            val res = executeCall(
                call = { api.getAlbum(cleaned, regionProvider(), langProvider()) },
                mapper = { dto -> dto.toAlbumDetail() }
            )
            if (res is ApiResult.Success) {
                albumCache[cleaned] = CacheEntry(res.data, now + ALBUM_TTL_MS)
            }
            res
        }

    private suspend fun <Dto, Domain> executeCall(
        call: suspend () -> Response<ApiEnvelopeDto<Dto>>,
        mapper: suspend (Dto) -> Domain
    ): ApiResult<Domain> {
        return try {
            val response = call()
            val body = response.body()
            if (response.isSuccessful && body != null && body.status == "success" && body.data != null) {
                ApiResult.Success(
                    data = mapper(body.data),
                    fromCache = body.meta?.cached == true
                )
            } else {
                val errBody = parseErrorBody(response.errorBody()?.string())
                val code = body?.error?.code ?: errBody?.first ?: "HTTP_${response.code()}"
                val msg = body?.error?.message ?: errBody?.second ?: "Request failed (${response.code()})"
                ApiResult.Error(code, msg)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocketTimeoutException) {
            ApiResult.Error("TIMEOUT", "Backend API request timed out.")
        } catch (_: IOException) {
            ApiResult.Error("NETWORK_ERROR", "Unable to reach NESIX backend API.")
        } catch (e: Exception) {
            ApiResult.Error("PARSE_ERROR", e.localizedMessage ?: "Invalid response from backend API.")
        }
    }

    private fun parseErrorBody(raw: String?): Pair<String, String>? {
        if (raw.isNullOrBlank()) return null
        return try {
            val type = Types.newParameterizedType(ApiEnvelopeDto::class.java, Any::class.java)
            val adapter = ApiClientFactory.moshi.adapter<ApiEnvelopeDto<Any>>(type)
            val err = adapter.fromJson(raw)?.error ?: return null
            err.code to err.message
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun persistHomeDto(dto: HomeDataDto) {
        val writer = writeCachedHomeJson ?: return
        try {
            val adapter = ApiClientFactory.moshi.adapter(HomeDataDto::class.java)
            writer(adapter.toJson(dto))
        } catch (_: Exception) { }
    }

    private suspend fun readPersistedHome(): HomeFeed? {
        val reader = readCachedHomeJson ?: return null
        return try {
            val raw = reader() ?: return null
            val adapter = ApiClientFactory.moshi.adapter(HomeDataDto::class.java)
            adapter.fromJson(raw)?.toHomeFeed(cached = true)
        } catch (_: Exception) {
            null
        }
    }

    private fun notConfiguredError() = ApiResult.Error(
        code = "BACKEND_NOT_CONFIGURED",
        message = "Configure the NESIX Backend API URL in Settings to enable YouTube Music metadata & lyrics."
    )

    companion object {
        const val HOME_TTL_MS = 30L * 60L * 1000L // 1800s (matches Source A)
        const val CHARTS_TTL_MS = 30L * 60L * 1000L
        const val ALBUM_TTL_MS = 30L * 60L * 1000L
        const val SEARCH_TTL_MS = 5L * 60L * 1000L
        const val LYRICS_TTL_MS = 60L * 60L * 1000L

        internal fun SongDto.toCatalogTrack(): CatalogTrack? {
            val vid = videoId?.takeIf { it.isNotBlank() } ?: return null
            return CatalogTrack(
                videoId = vid,
                title = title.ifBlank { "Unknown Title" },
                artist = artist.ifBlank { artists.firstOrNull()?.name ?: "Unknown Artist" },
                artists = artists.map { it.name }.filter { it.isNotBlank() },
                albumName = album?.name,
                albumId = album?.id,
                thumbnail = thumbnail,
                duration = duration,
                durationSeconds = durationSeconds,
                browseId = browseId ?: album?.id,
                source = source.ifBlank { "ytmusic-api" }
            )
        }

        internal fun HomeDataDto.toHomeFeed(cached: Boolean, fallbackRegion: String = "ID"): HomeFeed = HomeFeed(
            region = region?.takeIf { it.isNotBlank() } ?: fallbackRegion,
            categoryLabels = categories.associate { it.key to it.label }.filterValues { it.isNotBlank() },
            recent = recent.mapNotNull { it.toCatalogTrack() },
            anyar = anyar.mapNotNull { it.toCatalogTrack() },
            gembira = gembira.mapNotNull { it.toCatalogTrack() },
            charts = charts.mapNotNull { it.toCatalogTrack() },
            galau = galau.mapNotNull { it.toCatalogTrack() },
            baru = baru.mapNotNull { it.toCatalogTrack() },
            tiktok = tiktok.mapNotNull { it.toCatalogTrack() },
            artists = artists.mapNotNull { it.toCatalogTrack() },
            cached = cached
        )

        internal fun ChartsDataDto.toChartsFeed(cached: Boolean, fallbackRegion: String = "ID"): ChartsFeed = ChartsFeed(
            region = region?.takeIf { it.isNotBlank() } ?: fallbackRegion,
            categories = categories.mapNotNull { cat ->
                val items = cat.items.mapNotNull { it.toCatalogTrack() }
                if (items.isEmpty()) null else ChartCategory(key = cat.key, items = items)
            },
            cached = cached
        )

        internal fun LyricsResponseDto.toUnifiedLyrics(fallbackVideoId: String): UnifiedLyrics {
            val detected = if (hasTimestamps) {
                LyricsFormat.fromWire(format)
            } else {
                LyricsFormatter.detectFormat(lyrics)
            }
            val parsedLines = if (lines.isNotEmpty()) {
                lines.map { ln ->
                    UnifiedLyricLine(
                        timestampMs = if (hasTimestamps) ln.timestampMs else null,
                        endMs = if (hasTimestamps) ln.endMs else null,
                        text = ln.text,
                        words = if (hasTimestamps) ln.words.map { TimedWord(it.startMs, it.text) } else emptyList()
                    )
                }
            } else {
                LyricsFormatter.parseLines(lyrics, detected)
            }
            val realHasTimestamps = hasTimestamps && detected != LyricsFormat.PLAIN && parsedLines.any { it.timestampMs != null }
            return UnifiedLyrics(
                videoId = videoId.ifBlank { fallbackVideoId },
                lyricsId = lyricsId,
                source = source,
                format = if (realHasTimestamps) detected else LyricsFormat.PLAIN,
                hasTimestamps = realHasTimestamps,
                language = language,
                rawText = lyrics,
                lines = parsedLines,
                attribution = attribution
            )
        }

        internal fun AlbumResponseDto.toAlbumDetail(): AlbumDetail = AlbumDetail(
            browseId = browseId,
            title = title.ifBlank { "Unknown Album" },
            artist = artist.ifBlank { artists.firstOrNull()?.name ?: "Unknown Artist" },
            artists = artists.map { it.name }.filter { it.isNotBlank() },
            thumbnail = thumbnail,
            year = year,
            type = type,
            description = description,
            trackCount = if (trackCount > 0) trackCount else tracks.size,
            duration = duration,
            tracks = tracks.mapNotNull { it.toCatalogTrack() },
            source = source
        )
    }
}
