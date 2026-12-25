package com.example.domain.model

import com.example.domain.Track

/**
 * Metadata track returned by the unified NESIX backend (/api/v1 endpoints via ytmusic-api).
 * IMPORTANT: [videoId] is strictly a YouTube Music ID — NEVER a raw ExoPlayer audio URL.
 */
fun isYtMusicMetadataSource(source: String?): Boolean {
    val s = source?.trim()?.lowercase().orEmpty()
    return s == "ytmusic-api" || s == "ytmusic_api_unofficial" || s == "ytmusicapi"
}

data class CatalogTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val artists: List<String> = emptyList(),
    val albumName: String? = null,
    val albumId: String? = null,
    val thumbnail: String = "",
    val duration: String? = null,
    val durationSeconds: Int? = null,
    val browseId: String? = null,
    val source: String = "ytmusic-api"
) {
    /**
     * Converts metadata into the shared [Track] UI model with empty [Track.audioUrl]
     * so playback engines never mistake a YouTube Music videoId for an ExoPlayer stream.
     */
    fun toMetadataTrack(): Track = Track(
        id = videoId,
        title = title,
        artist = artist,
        album = albumName.orEmpty(),
        artworkUrl = thumbnail,
        audioUrl = "",
        durationMs = (durationSeconds ?: 0) * 1000L,
        sourceProvider = source,
        format = "",
        isLocal = false
    )
}

data class HomeFeed(
    val region: String = "ID",
    val categoryLabels: Map<String, String> = emptyMap(),
    val recent: List<CatalogTrack> = emptyList(),
    val anyar: List<CatalogTrack> = emptyList(),
    val gembira: List<CatalogTrack> = emptyList(),
    val charts: List<CatalogTrack> = emptyList(),
    val galau: List<CatalogTrack> = emptyList(),
    val baru: List<CatalogTrack> = emptyList(),
    val tiktok: List<CatalogTrack> = emptyList(),
    val artists: List<CatalogTrack> = emptyList(),
    val cached: Boolean = false
)

data class ChartCategory(
    val key: String,
    val items: List<CatalogTrack>
)

data class ChartsFeed(
    val region: String = "ID",
    val categories: List<ChartCategory> = emptyList(),
    val cached: Boolean = false
)

data class AlbumDetail(
    val browseId: String,
    val title: String,
    val artist: String,
    val artists: List<String> = emptyList(),
    val thumbnail: String = "",
    val year: String? = null,
    val type: String? = null,
    val description: String? = null,
    val trackCount: Int = 0,
    val duration: String? = null,
    val tracks: List<CatalogTrack> = emptyList(),
    val source: String = "ytmusic-api"
)

data class BackendHealth(
    val apiStatus: String,
    val version: String,
    val providerStatus: String,
    val cacheBackend: String
)
