package com.example.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.domain.EqualizerSettings
import com.example.domain.LyricsData
import com.example.domain.LyricsDisplaySettings
import com.example.domain.PlaybackSnapshot
import com.example.domain.RepeatMode
import com.example.domain.Track
import com.example.widget.WidgetStateBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Single authoritative playback engine wrapping AndroidX Media3 ExoPlayer.
 * Drives UI mini/full player, real-time synchronized karaoke lyrics, Automatic Lockscreen Lyrics
 * via MediaSession metadata updates, crossfade volume envelopes, and Home Screen AppWidgets.
 */
class NesixPlaybackController(
    private val context: Context,
    val audioEffects: AudioEffectsController = AudioEffectsController()
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val player: ExoPlayer by lazy {
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        ExoPlayer.Builder(appContext)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { attachPlayerListener(it) }
    }

    private val _state = MutableStateFlow(PlaybackSnapshot())
    val state: StateFlow<PlaybackSnapshot> = _state.asStateFlow()

    private val _activeLyrics = MutableStateFlow<LyricsData?>(null)
    val activeLyrics: StateFlow<LyricsData?> = _activeLyrics.asStateFlow()

    private var currentEqSettings = EqualizerSettings()
    private var currentLyricsSettings = LyricsDisplaySettings()
    private var crossfadeSeconds: Int = 0
    private var positionJob: Job? = null
    private var sleepJob: Job? = null
    private var fadeJob: Job? = null
    private var lastLyricBroadcastLine: String = ""
    private var onTrackChangedCallback: ((Track) -> Unit)? = null
    private var onPlayHistoryCallback: ((Track, Long) -> Unit)? = null
    private var serviceStarted = false

    fun setCallbacks(
        onTrackChanged: (Track) -> Unit,
        onRecordHistory: (Track, Long) -> Unit
    ) {
        onTrackChangedCallback = onTrackChanged
        onPlayHistoryCallback = onRecordHistory
    }

    fun updateEqualizerSettings(settings: EqualizerSettings) {
        currentEqSettings = settings
        audioEffects.applySettings(settings)
    }

    fun updateLyricsSettings(settings: LyricsDisplaySettings) {
        currentLyricsSettings = settings
        syncLyricLineWithPosition(_state.value.positionMs, forceMetadataUpdate = true)
    }

    fun setCrossfadeSeconds(seconds: Int) {
        crossfadeSeconds = seconds.coerceIn(0, 12)
    }

    fun setActiveLyrics(lyrics: LyricsData?) {
        _activeLyrics.value = lyrics
        syncLyricLineWithPosition(_state.value.positionMs, forceMetadataUpdate = true)
    }

    fun markServiceStopped() {
        serviceStarted = false
    }

    private fun ensureServiceStarted() {
        if (serviceStarted) return
        serviceStarted = true
        try {
            val intent = Intent(appContext, NesixPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(appContext, intent)
            } else {
                appContext.startService(intent)
            }
        } catch (_: Exception) {
            serviceStarted = false
        }
    }

    private fun attachPlayerListener(p: ExoPlayer) {
        p.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId > 0) {
                    audioEffects.attachToSession(audioSessionId, currentEqSettings)
                    _state.update { it.copy(audioSessionId = audioSessionId) }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(playing = isPlaying, errorMessage = null) }
                if (isPlaying) {
                    startPositionTicker()
                    if (p.audioSessionId > 0) {
                        audioEffects.attachToSession(p.audioSessionId, currentEqSettings)
                    }
                } else {
                    stopPositionTicker()
                }
                pushWidgetSnapshot()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = p.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: _state.value.currentTrack?.durationMs ?: 0L
                _state.update { it.copy(buffering = buffering, durationMs = dur) }
                if (playbackState == Player.STATE_ENDED) {
                    handleTrackEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.update {
                    it.copy(
                        playing = false,
                        buffering = false,
                        errorMessage = error.localizedMessage ?: "Unable to play this audio source"
                    )
                }
                pushWidgetSnapshot()
            }
        })
    }

    fun playTrack(track: Track, newQueue: List<Track>? = null, resolvedUri: String = track.audioUrl) {
        if (resolvedUri.isBlank()) return
        ensureServiceStarted()
        val queue = newQueue?.takeIf { it.isNotEmpty() } ?: _state.value.queue.ifEmpty { listOf(track) }
        val index = queue.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: 0
        val updatedQueue = if (queue.none { it.id == track.id }) listOf(track) + queue else queue

        _state.update {
            it.copy(
                currentTrack = track,
                queue = updatedQueue,
                currentIndex = if (updatedQueue === queue) index else 0,
                positionMs = 0L,
                durationMs = track.durationMs,
                errorMessage = null,
                currentLyricLine = "",
                nextLyricLine = "",
                currentLyricIndex = -1
            )
        }
        _activeLyrics.value = null
        lastLyricBroadcastLine = ""

        val mediaItem = buildMediaItem(track, resolvedUri, lyricSubtitle = null)
        startWithCrossfade(mediaItem)
        onTrackChangedCallback?.invoke(track)
        onPlayHistoryCallback?.invoke(track, 0L)
        pushWidgetSnapshot()
    }

    private fun startWithCrossfade(mediaItem: MediaItem) {
        fadeJob?.cancel()
        if (crossfadeSeconds > 0 && player.isPlaying) {
            fadeJob = scope.launch {
                val halfMs = (crossfadeSeconds * 500L).coerceIn(300L, 2500L)
                val steps = 10
                for (i in steps downTo 1) {
                    player.volume = i.toFloat() / steps
                    delay(halfMs / steps)
                }
                player.setMediaItem(mediaItem)
                player.prepare()
                player.play()
                for (i in 1..steps) {
                    player.volume = i.toFloat() / steps
                    delay(halfMs / steps)
                }
                player.volume = 1f
            }
        } else {
            player.volume = 1f
            player.setMediaItem(mediaItem)
            player.prepare()
            player.play()
        }
    }

    fun togglePlayPause() {
        val current = _state.value.currentTrack ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            ensureServiceStarted()
            if (player.playbackState == Player.STATE_IDLE) {
                playTrack(current)
            } else {
                player.play()
            }
        }
    }

    fun pause() {
        player.pause()
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        syncLyricLineWithPosition(clamped, forceMetadataUpdate = true)
        pushWidgetSnapshot()
    }

    fun skipNext() {
        val q = _state.value.queue
        if (q.isEmpty()) return
        val nextIdx = if (_state.value.shuffleEnabled && q.size > 1) {
            (q.indices.filter { it != _state.value.currentIndex }).random()
        } else {
            (_state.value.currentIndex + 1) % q.size
        }
        playTrack(q[nextIdx], q)
    }

    fun skipPrevious() {
        val q = _state.value.queue
        if (q.isEmpty()) return
        if (_state.value.positionMs > 4000L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (_state.value.currentIndex - 1 < 0) q.lastIndex else _state.value.currentIndex - 1
        playTrack(q[prevIdx], q)
    }

    fun toggleShuffle() {
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        player.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _state.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        var remaining = minutes * 60
        _state.update { it.copy(sleepTimerRemainingSec = remaining) }
        sleepJob = scope.launch {
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _state.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            player.pause()
        }
    }

    fun addToQueueNext(track: Track) {
        _state.update { snap ->
            val list = snap.queue.toMutableList()
            val insertAt = (snap.currentIndex + 1).coerceIn(0, list.size)
            list.add(insertAt, track)
            snap.copy(queue = list)
        }
    }

    fun addToQueueLater(track: Track) {
        _state.update { snap ->
            snap.copy(queue = snap.queue + track)
        }
    }

    fun removeFromQueue(index: Int) {
        _state.update { snap ->
            if (index !in snap.queue.indices) return@update snap
            val list = snap.queue.toMutableList()
            list.removeAt(index)
            val newIdx = when {
                list.isEmpty() -> -1
                index < snap.currentIndex -> snap.currentIndex - 1
                index == snap.currentIndex -> snap.currentIndex.coerceAtMost(list.lastIndex)
                else -> snap.currentIndex
            }
            snap.copy(queue = list, currentIndex = newIdx)
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        _state.update { snap ->
            if (fromIndex !in snap.queue.indices || toIndex !in snap.queue.indices) return@update snap
            val list = snap.queue.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            val curId = snap.currentTrack?.id
            val newIdx = if (curId != null) list.indexOfFirst { it.id == curId } else snap.currentIndex
            snap.copy(queue = list, currentIndex = newIdx)
        }
    }

    fun clearUpcomingQueue() {
        _state.update { snap ->
            val current = snap.currentTrack ?: return@update snap.copy(queue = emptyList(), currentIndex = -1)
            snap.copy(queue = listOf(current), currentIndex = 0)
        }
    }

    private fun handleTrackEnded() {
        when (_state.value.repeatMode) {
            RepeatMode.ONE -> {
                seekTo(0L)
                player.play()
            }
            RepeatMode.ALL -> skipNext()
            RepeatMode.OFF -> {
                if (_state.value.currentIndex < _state.value.queue.lastIndex) {
                    skipNext()
                } else {
                    _state.update { it.copy(playing = false) }
                    pushWidgetSnapshot()
                }
            }
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (true) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: _state.value.durationMs
                _state.update { it.copy(positionMs = pos, durationMs = dur) }
                syncLyricLineWithPosition(pos, forceMetadataUpdate = false)

                // Automatic end-of-track crossfade trigger when configured
                if (crossfadeSeconds > 0 && dur > crossfadeSeconds * 1500L && _state.value.currentIndex < _state.value.queue.lastIndex) {
                    val remaining = dur - pos
                    if (remaining in 400L..(crossfadeSeconds * 1000L)) {
                        skipNext()
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun syncLyricLineWithPosition(posMs: Long, forceMetadataUpdate: Boolean) {
        val lyrics = _activeLyrics.value
        val lines = lyrics?.lines.orEmpty()
        if (lyrics == null || !lyrics.synced || lines.isEmpty()) {
            if (_state.value.currentLyricLine.isNotEmpty() || forceMetadataUpdate) {
                _state.update { it.copy(currentLyricLine = "", nextLyricLine = "", currentLyricIndex = -1) }
                pushWidgetSnapshot()
            }
            return
        }
        val adjustedPos = posMs + currentLyricsSettings.offsetMs
        var activeIdx = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= adjustedPos) {
                activeIdx = i
            } else {
                break
            }
        }
        val curText = lines.getOrNull(activeIdx)?.text.orEmpty()
        val nextText = lines.getOrNull(activeIdx + 1)?.text.orEmpty()

        if (curText != _state.value.currentLyricLine || nextText != _state.value.nextLyricLine || activeIdx != _state.value.currentLyricIndex) {
            _state.update {
                it.copy(
                    currentLyricLine = curText,
                    nextLyricLine = nextText,
                    currentLyricIndex = activeIdx
                )
            }
            pushWidgetSnapshot()
        }

        // Update MediaSession / Lockscreen Notification lyrics cleanly (official Android API)
        if (currentLyricsSettings.lockscreenEnabled &&
            !currentLyricsSettings.hideOnSecureLockscreen &&
            currentLyricsSettings.showCurrentLine &&
            (curText != lastLyricBroadcastLine || forceMetadataUpdate)
        ) {
            val track = _state.value.currentTrack ?: return
            lastLyricBroadcastLine = curText
            val subtitle = buildString {
                if (currentLyricsSettings.showTrackInfo) append(track.artist)
                if (curText.isNotBlank()) {
                    if (isNotEmpty()) append(" • ")
                    append(curText)
                }
                if (currentLyricsSettings.showNextLine && nextText.isNotBlank()) {
                    append("\n").append(nextText)
                }
            }.trim()
            try {
                val curItem = player.currentMediaItem ?: return
                val newMeta = curItem.mediaMetadata.buildUpon()
                    .setSubtitle(subtitle.ifBlank { track.artist })
                    .setArtist(if (curText.isNotBlank()) curText else track.artist)
                    .setDisplayTitle(track.title)
                    .build()
                player.replaceMediaItem(
                    player.currentMediaItemIndex,
                    curItem.buildUpon().setMediaMetadata(newMeta).build()
                )
            } catch (_: Exception) { }
        }
    }

    private fun buildMediaItem(track: Track, uri: String, lyricSubtitle: String?): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(track.title)
            .setDisplayTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setSubtitle(lyricSubtitle ?: track.artist)
            .apply {
                if (track.artworkUrl.isNotBlank()) {
                    setArtworkUri(Uri.parse(track.artworkUrl))
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(meta)
            .build()
    }

    private fun pushWidgetSnapshot() {
        val s = _state.value
        WidgetStateBridge.updateAndBroadcast(
            context = appContext,
            title = s.currentTrack?.title.orEmpty(),
            artist = s.currentTrack?.artist.orEmpty(),
            playing = s.playing,
            positionMs = s.positionMs,
            durationMs = s.durationMs,
            currentLyric = s.currentLyricLine,
            nextLyric = s.nextLyricLine
        )
    }

    fun release() {
        stopPositionTicker()
        sleepJob?.cancel()
        fadeJob?.cancel()
        audioEffects.release()
        player.release()
    }
}
