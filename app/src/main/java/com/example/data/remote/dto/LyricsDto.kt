package com.example.data.remote.dto

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LyricWordDto(
    val startMs: Long = 0L,
    val text: String = ""
)

@JsonClass(generateAdapter = true)
data class LyricLineDto(
    val timestampMs: Long? = null,
    val endMs: Long? = null,
    val text: String = "",
    val words: List<LyricWordDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class LyricsResponseDto(
    val videoId: String = "",
    val lyricsId: String? = null,
    val source: String = "ytmusic-api",
    val format: String = "plain", // "plain", "line_timed", "word_timed"
    val hasTimestamps: Boolean = false,
    val language: String? = null,
    val lyrics: String = "",
    val lines: List<LyricLineDto> = emptyList(),
    val attribution: String? = null
)
