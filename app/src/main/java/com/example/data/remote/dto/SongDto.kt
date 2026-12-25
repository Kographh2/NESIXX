package com.example.data.remote.dto

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ApiMetaDto(
    val provider: String = "ytmusic-api",
    val cached: Boolean = false,
    val ttlSeconds: Int? = null
)

@JsonClass(generateAdapter = true)
data class ApiErrorDetailDto(
    val code: String = "UNKNOWN",
    val message: String = "Request failed"
)

@JsonClass(generateAdapter = true)
data class ApiEnvelopeDto<T>(
    val status: String = "error",
    val data: T? = null,
    val error: ApiErrorDetailDto? = null,
    val meta: ApiMetaDto? = null
)

@JsonClass(generateAdapter = true)
data class ArtistRefDto(
    val name: String = "",
    val id: String? = null
)

@JsonClass(generateAdapter = true)
data class AlbumRefDto(
    val name: String? = null,
    val id: String? = null
)

@JsonClass(generateAdapter = true)
data class SongDto(
    val videoId: String? = null,
    val title: String = "",
    val artist: String = "",
    val artists: List<ArtistRefDto> = emptyList(),
    val album: AlbumRefDto? = null,
    val thumbnail: String = "",
    val duration: String? = null,
    val durationSeconds: Int? = null,
    val browseId: String? = null,
    val rank: String? = null,
    val trend: String? = null,
    val trackNumber: Int? = null,
    val source: String = "ytmusic-api"
)

@JsonClass(generateAdapter = true)
data class SearchDataDto(
    val query: String = "",
    val limit: Int = 12,
    val region: String? = null,
    val language: String? = null,
    val items: List<SongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class HomeCategoryMetaDto(
    val key: String = "",
    val label: String = "",
    val count: Int = 0
)

@JsonClass(generateAdapter = true)
data class HomeDataDto(
    val region: String? = null,
    val language: String? = null,
    val categories: List<HomeCategoryMetaDto> = emptyList(),
    val recent: List<SongDto> = emptyList(),
    val anyar: List<SongDto> = emptyList(),
    val gembira: List<SongDto> = emptyList(),
    val charts: List<SongDto> = emptyList(),
    val galau: List<SongDto> = emptyList(),
    val baru: List<SongDto> = emptyList(),
    val tiktok: List<SongDto> = emptyList(),
    val artists: List<SongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ChartCategoryDto(
    val key: String = "",
    val items: List<SongDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ChartsDataDto(
    val region: String? = null,
    val language: String? = null,
    val categories: List<ChartCategoryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ProviderHealthDto(
    val provider: String = "ytmusic-api",
    val initialized: Boolean = false,
    val status: String = "unknown"
)

@JsonClass(generateAdapter = true)
data class CacheHealthDto(
    val backend: String = "memory",
    val entries: Int? = null,
    val healthy: Boolean? = null,
    val hits: Int = 0,
    val misses: Int = 0
)

@JsonClass(generateAdapter = true)
data class HealthDataDto(
    val api: String = "ok",
    val version: String = "",
    val environment: String = "",
    val domain: String? = null,
    val defaultRegion: String? = null,
    val provider: ProviderHealthDto? = null,
    val cache: CacheHealthDto? = null
)
