package com.example

import com.example.data.remote.ApiClientFactory
import com.example.data.repository.MusicRepositoryImpl
import com.example.domain.model.LyricsFormat
import com.example.domain.repository.ApiResult
import com.example.presentation.lyrics.LyricsFormatter
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger

class MusicRepositoryIntegrationTest {

    private val jsonMediaType = "application/json".toMediaType()
    private val testBaseUrl = "https://nesix-api.example.test/"

    private fun stubClient(
        handler: (Interceptor.Chain) -> Response
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(Interceptor(handler))
        .build()

    private fun jsonResponse(
        chain: Interceptor.Chain,
        code: Int,
        body: String
    ): Response = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message(if (code in 200..299) "OK" else "ERROR")
        .body(body.toResponseBody(jsonMediaType))
        .build()

    @Test
    fun searchSongs_parsesEnvelope_enforcesMetadataOnly_andCachesWithTtl() = runBlocking {
        val hitCount = AtomicInteger(0)
        var fakeNow = 1_000_000L

        val client = stubClient { chain ->
            hitCount.incrementAndGet()
            assertEquals("/api/v1/search", chain.request().url.encodedPath)
            assertEquals("sepanjang hidup", chain.request().url.queryParameter("q"))
            assertEquals("5", chain.request().url.queryParameter("limit"))
            assertEquals("ID", chain.request().url.queryParameter("gl"))
            assertEquals("id", chain.request().url.queryParameter("hl"))
            jsonResponse(
                chain,
                200,
                """
                {
                  "status": "success",
                  "data": {
                    "query": "sepanjang hidup",
                    "limit": 5,
                    "region": "ID",
                    "language": "id",
                    "items": [
                      {
                        "videoId": "vid_123",
                        "title": "Sepanjang Hidup",
                        "artist": "Maher Zain",
                        "artists": [{"name": "Maher Zain", "id": "art_1"}],
                        "album": {"name": "Forgive Me", "id": "alb_1"},
                        "thumbnail": "https://img.example.test/cover.jpg",
                        "duration": "3:36",
                        "durationSeconds": 216,
                        "browseId": "alb_1",
                        "source": "ytmusic-api"
                      },
                      {
                        "videoId": null,
                        "title": "Invalid Entry Without Id"
                      }
                    ]
                  },
                  "meta": {"provider": "ytmusic-api", "cached": false}
                }
                """.trimIndent()
            )
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) },
            timeMsProvider = { fakeNow },
            regionProvider = { "ID" },
            langProvider = { "id" }
        )

        val first = repo.searchSongs("sepanjang hidup", limit = 5)
        assertTrue(first is ApiResult.Success)
        val tracks = (first as ApiResult.Success).data
        assertEquals(1, tracks.size)
        assertEquals("vid_123", tracks[0].videoId)
        assertEquals("Sepanjang Hidup", tracks[0].title)
        assertEquals("Maher Zain", tracks[0].artist)
        assertEquals("Forgive Me", tracks[0].albumName)
        assertEquals(216, tracks[0].durationSeconds)
        assertFalse(first.fromCache)

        // Ensure strict separation: videoId is NEVER treated as an ExoPlayer audio URL.
        val metadataTrack = tracks[0].toMetadataTrack()
        assertEquals("", metadataTrack.audioUrl)
        assertEquals("", metadataTrack.format)
        assertEquals("vid_123", metadataTrack.id)
        assertTrue(com.example.domain.model.isYtMusicMetadataSource(metadataTrack.sourceProvider))
        assertTrue(com.example.domain.model.isYtMusicMetadataSource("ytmusic_api_unofficial"))
        assertTrue(com.example.domain.model.isYtMusicMetadataSource("ytmusicapi"))
        assertFalse(com.example.domain.model.isYtMusicMetadataSource("audius"))

        // Immediate repeat returns cached entry without network hit.
        val second = repo.searchSongs("sepanjang hidup", limit = 5)
        assertTrue(second is ApiResult.Success)
        assertTrue((second as ApiResult.Success).fromCache)
        assertEquals(1, hitCount.get())

        // Advance past SEARCH_TTL_MS -> triggers fresh network call.
        fakeNow += MusicRepositoryImpl.SEARCH_TTL_MS + 1L
        val third = repo.searchSongs("sepanjang hidup", limit = 5)
        assertTrue(third is ApiResult.Success)
        assertFalse((third as ApiResult.Success).fromCache)
        assertEquals(2, hitCount.get())
    }

    @Test
    fun getHomeFeed_parsesAllEightCategories_persistsJson_andFallsBackOffline() = runBlocking {
        var persistedJson: String? = null
        var shouldFailNetwork = false

        fun songJson(id: String, title: String) =
            """{"videoId":"$id","title":"$title","artist":"Artist $id","source":"ytmusic-api"}"""

        val client = stubClient { chain ->
            if (shouldFailNetwork) {
                throw IOException("Network unreachable")
            }
            jsonResponse(
                chain,
                200,
                """
                {
                  "status": "success",
                  "data": {
                    "region": "ID",
                    "language": "id",
                    "categories": [
                      {"key": "recent", "label": "Viral Indonesia", "count": 1}
                    ],
                    "recent": [${songJson("r1", "Recent 1")}],
                    "anyar": [${songJson("a1", "Anyar 1")}],
                    "gembira": [${songJson("g1", "Gembira 1")}],
                    "charts": [${songJson("c1", "Chart 1")}],
                    "galau": [${songJson("l1", "Galau 1")}],
                    "baru": [${songJson("b1", "Baru 1")}],
                    "tiktok": [${songJson("t1", "Viral 1")}],
                    "artists": [${songJson("p1", "Artist Song 1")}]
                  },
                  "meta": {"provider": "ytmusic-api", "cached": false, "ttlSeconds": 1800}
                }
                """.trimIndent()
            )
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) },
            readCachedHomeJson = { persistedJson },
            writeCachedHomeJson = { persistedJson = it },
            regionProvider = { "ID" },
            langProvider = { "id" }
        )

        val live = repo.getHomeFeed(forceRefresh = true)
        assertTrue(live is ApiResult.Success)
        val feed = (live as ApiResult.Success).data
        assertEquals("ID", feed.region)
        assertEquals("Viral Indonesia", feed.categoryLabels["recent"])
        assertEquals(1, feed.recent.size)
        assertEquals(1, feed.anyar.size)
        assertEquals(1, feed.gembira.size)
        assertEquals(1, feed.charts.size)
        assertEquals(1, feed.galau.size)
        assertEquals(1, feed.baru.size)
        assertEquals(1, feed.tiktok.size)
        assertEquals(1, feed.artists.size)
        assertTrue(!persistedJson.isNullOrBlank())

        // Simulate offline failure on a fresh repository instance sharing persisted JSON.
        shouldFailNetwork = true
        val offlineRepo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) },
            readCachedHomeJson = { persistedJson },
            writeCachedHomeJson = { persistedJson = it }
        )
        val fallback = offlineRepo.getHomeFeed(forceRefresh = true)
        assertTrue(fallback is ApiResult.Success)
        val cachedFeed = (fallback as ApiResult.Success).data
        assertTrue(fallback.fromCache)
        assertTrue(cachedFeed.cached)
        assertEquals("r1", cachedFeed.recent.first().videoId)
        assertEquals("p1", cachedFeed.artists.first().videoId)
    }

    @Test
    fun getLyrics_plainTextNeverFabricatesTimestamps() = runBlocking {
        val client = stubClient { chain ->
            assertEquals("/api/v1/lyrics/abc123", chain.request().url.encodedPath)
            jsonResponse(
                chain,
                200,
                """
                {
                  "status": "success",
                  "data": {
                    "videoId": "abc123",
                    "lyricsId": "MPRE_lyrics",
                    "source": "ytmusic-api",
                    "format": "plain",
                    "hasTimestamps": false,
                    "lyrics": "Baris pertama\nBaris kedua\nBaris ketiga",
                    "lines": [
                      {"timestampMs": null, "text": "Baris pertama", "words": []},
                      {"timestampMs": null, "text": "Baris kedua", "words": []},
                      {"timestampMs": null, "text": "Baris ketiga", "words": []}
                    ],
                    "attribution": "Source: Musixmatch"
                  },
                  "meta": {"provider": "ytmusic-api", "cached": false}
                }
                """.trimIndent()
            )
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) }
        )

        val result = repo.getLyricsByVideoId("abc123", title = "Test", artist = "Tester")
        assertTrue(result is ApiResult.Success)
        val lyrics = (result as ApiResult.Success).data
        assertEquals(LyricsFormat.PLAIN, lyrics.format)
        assertFalse(lyrics.hasTimestamps)
        assertEquals(3, lyrics.lines.size)
        assertTrue(lyrics.lines.all { it.timestampMs == null && it.words.isEmpty() })

        val uiLyrics = lyrics.toLyricsData(title = "Test", artist = "Tester")
        assertFalse(uiLyrics.synced)
        assertTrue(uiLyrics.lines.all { it.timestampMs == -1L })
        assertTrue(uiLyrics.source.contains("Musixmatch"))
    }

    @Test
    fun getLyrics_404NotFound_returnsNormalizedError() = runBlocking {
        val client = stubClient { chain ->
            jsonResponse(
                chain,
                404,
                """
                {
                  "status": "error",
                  "data": null,
                  "error": {
                    "code": "LYRICS_NOT_FOUND",
                    "message": "Lyrics are not available for this track."
                  },
                  "meta": {"provider": "ytmusic-api", "cached": false}
                }
                """.trimIndent()
            )
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) }
        )

        val result = repo.getLyricsByVideoId("missing_id")
        assertTrue(result is ApiResult.Error)
        val err = result as ApiResult.Error
        assertEquals("LYRICS_NOT_FOUND", err.code)
        assertEquals("Lyrics are not available for this track.", err.message)
    }

    @Test
    fun getAlbum_andCharts_parseNormalizedPayloads() = runBlocking {
        val client = stubClient { chain ->
            when (chain.request().url.encodedPath) {
                "/api/v1/album/MPREb_123" -> jsonResponse(
                    chain,
                    200,
                    """
                    {
                      "status": "success",
                      "data": {
                        "browseId": "MPREb_123",
                        "title": "Album Demo",
                        "artist": "Band Demo",
                        "artists": [{"name": "Band Demo"}],
                        "thumbnail": "https://img.example.test/album.jpg",
                        "year": "2026",
                        "trackCount": 1,
                        "tracks": [
                          {
                            "videoId": "trk_1",
                            "title": "Track Satu",
                            "artist": "Band Demo",
                            "duration": "4:02",
                            "durationSeconds": 242,
                            "source": "ytmusic-api"
                          }
                        ],
                        "source": "ytmusic-api"
                      },
                      "meta": {"provider": "ytmusic-api", "cached": false}
                    }
                    """.trimIndent()
                )
                "/api/v1/charts" -> jsonResponse(
                    chain,
                    200,
                    """
                    {
                      "status": "success",
                      "data": {
                        "categories": [
                          {"key": "empty", "items": []},
                          {
                            "key": "songs",
                            "items": [
                              {"videoId": "ch_1", "title": "Chart Top", "artist": "Singer", "source": "ytmusic-api"}
                            ]
                          }
                        ]
                      },
                      "meta": {"provider": "ytmusic-api", "cached": false}
                    }
                    """.trimIndent()
                )
                else -> jsonResponse(chain, 404, """{"status":"error","error":{"code":"NOT_FOUND","message":"Unknown"}}""")
            }
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) }
        )

        val albumRes = repo.getAlbum("MPREb_123")
        assertTrue(albumRes is ApiResult.Success)
        val album = (albumRes as ApiResult.Success).data
        assertEquals("Album Demo", album.title)
        assertEquals("2026", album.year)
        assertEquals(1, album.tracks.size)
        assertEquals("trk_1", album.tracks.first().videoId)

        val chartsRes = repo.getCharts("ID")
        assertTrue(chartsRes is ApiResult.Success)
        val charts = (chartsRes as ApiResult.Success).data
        assertEquals(1, charts.categories.size)
        assertEquals("songs", charts.categories.first().key)
    }

    @Test
    fun errors_504Timeout_andSocketTimeout_andHealthCheck() = runBlocking {
        var mode = "504"
        val client = stubClient { chain ->
            when (mode) {
                "504" -> jsonResponse(
                    chain,
                    504,
                    """
                    {
                      "status": "error",
                      "error": {"code": "PROVIDER_TIMEOUT", "message": "Provider timed out."},
                      "meta": {"provider": "ytmusic-api", "cached": false}
                    }
                    """.trimIndent()
                )
                "socket" -> throw SocketTimeoutException("read timed out")
                else -> jsonResponse(
                    chain,
                    200,
                    """
                    {
                      "status": "success",
                      "data": {
                        "api": "ok",
                        "version": "1.0.0",
                        "provider": {"provider": "ytmusic-api", "initialized": true, "status": "ok"},
                        "cache": {"backend": "memory", "entries": 4}
                      },
                      "meta": {"provider": "ytmusic-api", "cached": false}
                    }
                    """.trimIndent()
                )
            }
        }

        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) }
        )

        val err504 = repo.searchSongs("test")
        assertTrue(err504 is ApiResult.Error)
        assertEquals("PROVIDER_TIMEOUT", (err504 as ApiResult.Error).code)

        mode = "socket"
        val errTimeout = repo.searchSongs("test2")
        assertTrue(errTimeout is ApiResult.Error)
        assertEquals("TIMEOUT", (errTimeout as ApiResult.Error).code)

        mode = "health"
        val healthRes = repo.checkHealth()
        assertTrue(healthRes is ApiResult.Success)
        val health = (healthRes as ApiResult.Success).data
        assertEquals("ok", health.apiStatus)
        assertEquals("1.0.0", health.version)
        assertEquals("ok", health.providerStatus)
        assertEquals("memory", health.cacheBackend)
    }

    @Test
    fun updateBaseUrl_clearsCachedEntries() = runBlocking {
        val calls = AtomicInteger(0)
        val client = stubClient { chain ->
            calls.incrementAndGet()
            jsonResponse(
                chain,
                200,
                """{"status":"success","data":{"query":"q","limit":12,"items":[]},"meta":{"provider":"ytmusic-api","cached":false}}"""
            )
        }
        val repo = MusicRepositoryImpl(
            initialBaseUrl = testBaseUrl,
            apiProvider = { url -> ApiClientFactory.createMusicApi(url, client) }
        )
        repo.searchSongs("q")
        assertEquals(1, calls.get())
        repo.updateBaseUrl("https://other-api.example.test")
        repo.searchSongs("q")
        assertEquals(2, calls.get())
    }

    @Test
    fun lyricsFormatter_detectsPlain_lineTimed_andWordTimed() {
        val plain = "Baris satu\n\nBaris dua"
        assertEquals(LyricsFormat.PLAIN, LyricsFormatter.detectFormat(plain))
        val plainLines = LyricsFormatter.parseLines(plain)
        assertEquals(2, plainLines.size)
        assertNull(plainLines[0].timestampMs)
        assertNull(plainLines[1].timestampMs)

        val lineTimed = "[00:12.50]Halo dunia\n[00:16.000]Selamat malam"
        assertEquals(LyricsFormat.LINE_TIMED, LyricsFormatter.detectFormat(lineTimed))
        val lineParsed = LyricsFormatter.parseLines(lineTimed)
        assertEquals(2, lineParsed.size)
        assertEquals(12_500L, lineParsed[0].timestampMs)
        assertEquals("Halo dunia", lineParsed[0].text)
        assertEquals(16_000L, lineParsed[1].timestampMs)
        assertTrue(lineParsed[0].words.isEmpty())

        val wordTimed = "[00:01.00]<00:01.00>Aku <00:01.50>kamu"
        assertEquals(LyricsFormat.WORD_TIMED, LyricsFormatter.detectFormat(wordTimed))
        val wordParsed = LyricsFormatter.parseLines(wordTimed)
        assertEquals(1, wordParsed.size)
        assertEquals("Aku kamu", wordParsed[0].text)
        assertEquals(2, wordParsed[0].words.size)
        assertEquals(1_000L, wordParsed[0].words[0].startMs)
        assertEquals("Aku", wordParsed[0].words[0].text)
        assertEquals(1_500L, wordParsed[0].words[1].startMs)
        assertEquals("kamu", wordParsed[0].words[1].text)
    }
}
