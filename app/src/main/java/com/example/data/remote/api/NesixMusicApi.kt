package com.example.data.remote.api

import com.example.data.remote.dto.AlbumResponseDto
import com.example.data.remote.dto.ApiEnvelopeDto
import com.example.data.remote.dto.ChartsDataDto
import com.example.data.remote.dto.HealthDataDto
import com.example.data.remote.dto.HomeDataDto
import com.example.data.remote.dto.LyricsResponseDto
import com.example.data.remote.dto.SearchDataDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit contract for the unified NESIX Node.js ytmusic-api backend (/api/v1 endpoints).
 * Supports global default results (optional gl/hl overrides).
 * Note: Provides metadata, home recommendations, charts, albums, and lyrics ONLY — not raw audio stream URLs.
 */
interface NesixMusicApi {

    @GET("api/v1/health")
    suspend fun getHealth(): Response<ApiEnvelopeDto<HealthDataDto>>

    @GET("api/v1/search")
    suspend fun searchSongs(
        @Query("q") query: String,
        @Query("limit") limit: Int = 12,
        @Query("gl") gl: String? = null,
        @Query("hl") hl: String? = null
    ): Response<ApiEnvelopeDto<SearchDataDto>>

    @GET("api/v1/home")
    suspend fun getHome(
        @Query("refresh") refresh: Boolean = false,
        @Query("gl") gl: String? = null,
        @Query("hl") hl: String? = null
    ): Response<ApiEnvelopeDto<HomeDataDto>>

    @GET("api/v1/charts")
    suspend fun getCharts(
        @Query("country") country: String? = null,
        @Query("hl") hl: String? = null
    ): Response<ApiEnvelopeDto<ChartsDataDto>>

    @GET("api/v1/lyrics/{video_id}")
    suspend fun getLyrics(
        @Path("video_id") videoId: String,
        @Query("gl") gl: String? = null,
        @Query("hl") hl: String? = null
    ): Response<ApiEnvelopeDto<LyricsResponseDto>>

    @GET("api/v1/album/{browse_id}")
    suspend fun getAlbum(
        @Path("browse_id") browseId: String,
        @Query("gl") gl: String? = null,
        @Query("hl") hl: String? = null
    ): Response<ApiEnvelopeDto<AlbumResponseDto>>
}
