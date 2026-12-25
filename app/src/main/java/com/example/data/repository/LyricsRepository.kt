package com.example.data.repository

import android.content.Context
import android.net.Uri
import com.example.data.local.CachedLyricsEntity
import com.example.data.local.NesixDao
import com.example.data.providers.LrcLibLyricsProvider
import com.example.domain.LyricLine
import com.example.domain.LyricsData
import com.example.domain.Track
import com.example.domain.repository.ApiResult
import com.example.domain.repository.MusicRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LyricsRepository(
    private val dao: NesixDao,
    private val musicRepository: MusicRepository? = null,
    private val directYtm: com.example.data.providers.YouTubeMusicMetadataProvider = com.example.data.providers.YouTubeMusicMetadataProvider()
) {

    suspend fun getLyricsForTrack(track: Track, online: Boolean): LyricsData? {
        // Check offline Room cache first
        val cached = dao.getCachedLyrics(track.id)
        if (cached != null) {
            return entityToModel(cached)
        }
        if (!online) return null

        // Try direct YouTube Music lyrics lookup (no deployed backend or region required)
        if (com.example.domain.model.isYtMusicMetadataSource(track.sourceProvider)) {
            val direct = directYtm.getLyrics(track.id, track.title, track.artist)
            if (direct != null) {
                saveSelectedLyrics(track, direct)
                return direct
            }
            val repo = musicRepository
            if (repo != null && repo.isConfigured) {
                val remote = repo.getLyricsByVideoId(track.id, track.title, track.artist)
                if (remote is ApiResult.Success) {
                    val mapped = remote.data.toLyricsData(track.title, track.artist)
                    saveSelectedLyrics(track, mapped)
                    return mapped
                }
            }
        }

        val fetched = LrcLibLyricsProvider.fetchLyrics(
            trackId = track.id,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs
        ) ?: return null

        dao.upsertLyrics(
            CachedLyricsEntity(
                trackId = track.id,
                title = fetched.title.ifBlank { track.title },
                artist = fetched.artist.ifBlank { track.artist },
                language = fetched.language,
                synced = fetched.synced,
                lrcOrPlainContent = fetched.plainText,
                source = fetched.source,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return fetched
    }

    suspend fun searchLyrics(query: String): List<LyricsData> =
        LrcLibLyricsProvider.searchByQuery(query)

    suspend fun saveSelectedLyrics(track: Track, lyrics: LyricsData): LyricsData {
        val mapped = lyrics.copy(trackId = track.id)
        dao.upsertLyrics(
            CachedLyricsEntity(
                trackId = track.id,
                title = mapped.title.ifBlank { track.title },
                artist = mapped.artist.ifBlank { track.artist },
                language = mapped.language,
                synced = mapped.synced,
                lrcOrPlainContent = mapped.plainText,
                source = mapped.source,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return mapped
    }

    suspend fun importLocalLrc(context: Context, track: Track, uri: Uri): LyricsData? =
        withContext(Dispatchers.IO) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: return@withContext null
                val lines = LrcLibLyricsProvider.parseLrc(raw)
                val synced = lines.isNotEmpty()
                val finalLines = if (synced) lines else raw.lines().filter { it.isNotBlank() }.map { s ->
                    LyricLine(-1L, s.trim())
                }
                val data = LyricsData(
                    trackId = track.id,
                    title = track.title,
                    artist = track.artist,
                    synced = synced,
                    plainText = raw,
                    lines = finalLines,
                    source = "Local .LRC"
                )
                saveSelectedLyrics(track, data)
            } catch (_: Exception) {
                null
            }
        }

    private fun entityToModel(entity: CachedLyricsEntity): LyricsData {
        val lines = if (entity.synced) {
            LrcLibLyricsProvider.parseLrc(entity.lrcOrPlainContent)
        } else {
            entity.lrcOrPlainContent.lines().filter { it.isNotBlank() }.map { s ->
                LyricLine(-1L, s.trim())
            }
        }
        return LyricsData(
            trackId = entity.trackId,
            title = entity.title,
            artist = entity.artist,
            language = entity.language,
            synced = entity.synced && lines.isNotEmpty(),
            plainText = entity.lrcOrPlainContent,
            lines = lines,
            source = entity.source
        )
    }
}
