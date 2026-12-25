package com.example.domain.repository

import com.example.domain.model.AlbumDetail
import com.example.domain.model.BackendHealth
import com.example.domain.model.CatalogTrack
import com.example.domain.model.ChartsFeed
import com.example.domain.model.HomeFeed
import com.example.domain.model.UnifiedLyrics

sealed interface ApiResult<out T> {
    data class Success<T>(val data: T, val fromCache: Boolean = false) : ApiResult<T>
    data class Error(val code: String, val message: String) : ApiResult<Nothing>
}

interface MusicRepository {
    val isConfigured: Boolean
    val baseUrl: String

    fun updateBaseUrl(newBaseUrl: String)
    suspend fun checkHealth(): ApiResult<BackendHealth>
    suspend fun searchSongs(query: String, limit: Int = 12): ApiResult<List<CatalogTrack>>
    suspend fun getHomeFeed(forceRefresh: Boolean = false): ApiResult<HomeFeed>
    suspend fun getCharts(country: String? = null): ApiResult<ChartsFeed>
    suspend fun getLyricsByVideoId(videoId: String, title: String = "", artist: String = ""): ApiResult<UnifiedLyrics>
    suspend fun getAlbum(browseId: String): ApiResult<AlbumDetail>
}
