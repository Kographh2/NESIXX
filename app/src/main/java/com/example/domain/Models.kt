package com.example.domain

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ThemeMode { SYSTEM, DARK, LIGHT }
enum class LanguageMode(val tag: String) { SYSTEM(""), EN("en"), ID("in") }
enum class RepeatMode { OFF, ALL, ONE }
enum class AudioQuality(val label: String) { AUTO("Auto"), STANDARD("Standard"), HIGH("High"), LOSSLESS("Lossless") }
enum class LyricsAlignment { LEFT, CENTER, RIGHT }
enum class LyricsAnimStyle { SUBTLE, KARAOKE, STATIC }

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String = "",
    val audioUrl: String = "",
    val durationMs: Long = 0L,
    val sourceProvider: String = "audius",
    val format: String = "MP3",
    val sampleRateHz: Int = 44100,
    val bitDepth: Int = 0,
    val bitrateKbps: Int = 0,
    val isLocal: Boolean = false,
    val genre: String = "",
    val playCount: Long = 0L,
    val releaseDate: String = ""
)

data class ArtistSummary(
    val id: String,
    val name: String,
    val avatarUrl: String = "",
    val trackCount: Int = 0,
    val sourceProvider: String = "audius"
)

data class LyricWord(
    val startMs: Long,
    val text: String
)

data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList()
)

data class LyricsData(
    val trackId: String,
    val title: String,
    val artist: String,
    val language: String = "",
    val synced: Boolean = false,
    val plainText: String = "",
    val lines: List<LyricLine> = emptyList(),
    val source: String = "LRCLIB"
)

data class LyricsDisplaySettings(
    val fontSizeSp: Float = 24f,
    val alignment: LyricsAlignment = LyricsAlignment.LEFT,
    val animStyle: LyricsAnimStyle = LyricsAnimStyle.KARAOKE,
    val karaokeMode: Boolean = true,
    val offsetMs: Long = 0L,
    val lockscreenEnabled: Boolean = true,
    val showCurrentLine: Boolean = true,
    val showNextLine: Boolean = true,
    val showTrackInfo: Boolean = true,
    val hideOnSecureLockscreen: Boolean = false
)

data class NavbarSettings(
    val floating: Boolean = true,
    val compact: Boolean = false,
    val showLabels: Boolean = true,
    val haptics: Boolean = true,
    val reducedMotion: Boolean = false
)

data class EqualizerSettings(
    val enabled: Boolean = false,
    val presetName: String = "Flat",
    val bandLevelsMb: List<Int> = emptyList(),
    val bassBoostStrength: Int = 0,
    val virtualizerStrength: Int = 0
)

data class EqualizerBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val minMb: Int,
    val maxMb: Int,
    val currentMb: Int
)

data class PlaybackSnapshot(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingSec: Int = 0,
    val audioSessionId: Int = 0,
    val currentLyricLine: String = "",
    val nextLyricLine: String = "",
    val currentLyricIndex: Int = -1,
    val errorMessage: String? = null
)

data class DownloadProgress(
    val trackId: String,
    val title: String,
    val artist: String,
    val format: String,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: String // "downloading", "paused", "completed", "failed", "cancelled"
)

// ---- Firestore Models (Strict @Keep, @IgnoreExtraProperties, @DocumentId, no `is`-prefixed Booleans) ----

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val username: String = "",
    val email: String = "",
    val photoUrl: String = "",
    val bio: String = "",
    val shareListeningStatus: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedTrack(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val audioUrl: String = "",
    val durationMs: Long = 0L,
    val sourceProvider: String = "audius",
    val format: String = "MP3",
    val sampleRateHz: Long = 44100L,
    val orderIndex: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toTrack(): Track = Track(
        id = trackId.ifBlank { id },
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        audioUrl = audioUrl,
        durationMs = durationMs,
        sourceProvider = sourceProvider,
        format = format,
        sampleRateHz = sampleRateHz.toInt(),
        isLocal = sourceProvider == "local"
    )
}

@Keep
@IgnoreExtraProperties
data class PlaylistDoc(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "",
    val description: String = "",
    val coverUrl: String = "",
    val visibility: String = "private",
    val favorite: Boolean = false,
    val trackCount: Long = 0L,
    val totalDurationMs: Long = 0L,
    val shareCode: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HistoryEntry(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val audioUrl: String = "",
    val durationMs: Long = 0L,
    val sourceProvider: String = "audius",
    val playedPositionMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    fun toTrack(): Track = Track(
        id = trackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        audioUrl = audioUrl,
        durationMs = durationMs,
        sourceProvider = sourceProvider,
        isLocal = sourceProvider == "local"
    )
}

@Keep
@IgnoreExtraProperties
data class ListeningRoomDoc(
    @DocumentId val id: String = "",
    val hostId: String = "",
    val roomCode: String = "",
    val name: String = "",
    val privacy: String = "open",
    val status: String = "active",
    val memberUids: List<String> = emptyList(),
    val currentTrackId: String = "",
    val currentTrackTitle: String = "",
    val currentTrackArtist: String = "",
    val currentTrackAudioUrl: String = "",
    val currentTrackArtworkUrl: String = "",
    val currentTrackDurationMs: Long = 0L,
    val playbackPlaying: Boolean = false,
    val playbackPositionMs: Long = 0L,
    val lastReaction: String = "",
    val lastReactionBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FeedbackDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val category: String = "other",
    val subject: String = "",
    val description: String = "",
    val appVersion: String = "1.0",
    val androidVersion: String = "",
    val deviceModel: String = "",
    val status: String = "submitted",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DownloadMetaDoc(
    @DocumentId val id: String = "",
    val trackId: String = "",
    val title: String = "",
    val artist: String = "",
    val format: String = "MP3",
    val fileSizeBytes: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null
)
