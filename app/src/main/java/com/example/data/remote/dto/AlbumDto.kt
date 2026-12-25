package com.example.data.remote.dto

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class AlbumResponseDto(
    val browseId: String = "",
    val title: String = "",
    val artist: String = "",
    val artists: List<ArtistRefDto> = emptyList(),
    val thumbnail: String = "",
    val year: String? = null,
    val type: String? = null,
    val description: String? = null,
    val trackCount: Int = 0,
    val duration: String? = null,
    val tracks: List<SongDto> = emptyList(),
    val source: String = "ytmusic-api"
)
