package com.example.presentation.lyrics

import com.example.domain.model.LyricsFormat
import com.example.domain.model.TimedWord
import com.example.domain.model.UnifiedLyricLine

/**
 * Strict lyrics format detector & parser shared across Android remote DTOs and local LRC imports.
 * Never fabricates timestamps for plain text lyrics.
 */
object LyricsFormatter {
    private val LINE_TS_REGEX = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val WORD_TS_REGEX = Regex("<(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?>([^<]+)")

    fun detectFormat(rawText: String): LyricsFormat {
        if (rawText.isBlank()) return LyricsFormat.PLAIN
        val hasLine = LINE_TS_REGEX.containsMatchIn(rawText)
        val hasWord = WORD_TS_REGEX.containsMatchIn(rawText)
        return when {
            hasLine && hasWord -> LyricsFormat.WORD_TIMED
            hasLine -> LyricsFormat.LINE_TIMED
            else -> LyricsFormat.PLAIN
        }
    }

    fun parseLines(rawText: String, format: LyricsFormat = detectFormat(rawText)): List<UnifiedLyricLine> {
        if (rawText.isBlank()) return emptyList()
        if (format == LyricsFormat.PLAIN) {
            return rawText.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { UnifiedLyricLine(timestampMs = null, text = it) }
        }
        val result = mutableListOf<UnifiedLyricLine>()
        for (line in rawText.lines()) {
            val matches = LINE_TS_REGEX.findAll(line).toList()
            if (matches.isEmpty()) continue
            val contentPart = line.substring(matches.last().range.last + 1).trim()
            val words = WORD_TS_REGEX.findAll(contentPart).mapNotNull { wm ->
                val text = wm.groupValues[4].trim()
                if (text.isEmpty()) null else TimedWord(
                    startMs = toMillis(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3]),
                    text = text
                )
            }.toList()
            val cleanText = WORD_TS_REGEX.replace(contentPart) { it.groupValues[4] }.trim()
            if (cleanText.isEmpty()) continue
            for (m in matches) {
                val ts = toMillis(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                result.add(UnifiedLyricLine(timestampMs = ts, text = cleanText, words = words))
            }
        }
        return result.sortedBy { it.timestampMs ?: Long.MAX_VALUE }
    }

    private fun toMillis(minStr: String, secStr: String, fracStr: String): Long {
        val mins = minStr.toLongOrNull() ?: 0L
        val secs = secStr.toLongOrNull() ?: 0L
        val ms = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return mins * 60_000L + secs * 1000L + ms
    }
}
