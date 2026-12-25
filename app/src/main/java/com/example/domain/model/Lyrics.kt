package com.example.domain.model

import com.example.domain.LyricLine
import com.example.domain.LyricWord
import com.example.domain.LyricsData

enum class LyricsFormat {
    PLAIN,
    LINE_TIMED,
    WORD_TIMED;

    companion object {
        fun fromWire(raw: String?): LyricsFormat = when (raw?.lowercase()) {
            "word_timed" -> WORD_TIMED
            "line_timed" -> LINE_TIMED
            else -> PLAIN
        }
    }
}

data class TimedWord(
    val startMs: Long,
    val text: String
)

data class UnifiedLyricLine(
    val timestampMs: Long?,
    val endMs: Long? = null,
    val text: String,
    val words: List<TimedWord> = emptyList()
)

/**
 * Normalized lyrics payload. When [hasTimestamps] is false, UI must render plain lyrics
 * without fabricating timestamps or claiming karaoke synchronization is active.
 */
data class UnifiedLyrics(
    val videoId: String,
    val lyricsId: String? = null,
    val source: String = "ytmusic-api",
    val format: LyricsFormat = LyricsFormat.PLAIN,
    val hasTimestamps: Boolean = false,
    val language: String? = null,
    val rawText: String = "",
    val lines: List<UnifiedLyricLine> = emptyList(),
    val attribution: String? = null
) {
    fun toLyricsData(title: String = "", artist: String = ""): LyricsData {
        val synced = hasTimestamps && format != LyricsFormat.PLAIN && lines.any { it.timestampMs != null }
        val convertedLines = lines.map { line ->
            LyricLine(
                timestampMs = if (synced) (line.timestampMs ?: 0L) else -1L,
                text = line.text,
                words = line.words.map { LyricWord(startMs = it.startMs, text = it.text) }
            )
        }
        return LyricsData(
            trackId = videoId,
            title = title,
            artist = artist,
            language = language.orEmpty(),
            synced = synced,
            plainText = rawText,
            lines = convertedLines,
            source = attribution?.takeIf { it.isNotBlank() }?.let { "$source · $it" } ?: source
        )
    }
}
