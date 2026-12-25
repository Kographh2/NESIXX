package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.LocaleManager
import com.example.data.local.DownloadedTrackEntity
import com.example.data.local.LocalImportEntity
import com.example.data.prefs.AppPreferences
import com.example.data.providers.LocalAudioProvider
import com.example.domain.ArtistSummary
import com.example.domain.AudioQuality
import com.example.domain.DownloadProgress
import com.example.domain.EqualizerSettings
import com.example.domain.FeedbackDoc
import com.example.domain.HistoryEntry
import com.example.domain.LanguageMode
import com.example.domain.ListeningRoomDoc
import com.example.domain.LyricsData
import com.example.domain.LyricsDisplaySettings
import com.example.domain.NavbarSettings
import com.example.domain.PlaybackSnapshot
import com.example.domain.PlaylistDoc
import com.example.domain.SavedTrack
import com.example.domain.ThemeMode
import com.example.domain.Track
import com.example.domain.UiState
import com.example.BuildConfig
import com.example.domain.UserProfile
import com.example.domain.repository.ApiResult
import com.example.presentation.home.HomeFeedState
import com.example.service.EqualizerHardwareState
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NesixViewModel(
    private val container: AppContainer,
    val currentUserId: String,
    private val firebaseUser: FirebaseUser?
) : ViewModel() {

    private val firestore = container.firestoreRepository
    private val catalog = container.catalogRepository
    private val musicRepo = container.musicRepository
    private val lyricsRepo = container.lyricsRepository
    private val downloads = container.downloadRepository
    private val prefsStore = container.settingsDataStore
    val playerCtrl = container.playbackController

    private var searchJob: Job? = null

    val isOnline: StateFlow<Boolean> = container.networkMonitor.isOnline
    val playback: StateFlow<PlaybackSnapshot> = playerCtrl.state
    val activeLyrics: StateFlow<LyricsData?> = playerCtrl.activeLyrics
    val eqHardware: StateFlow<EqualizerHardwareState> = playerCtrl.audioEffects.hardwareState
    val activeDownloads: StateFlow<Map<String, DownloadProgress>> = downloads.activeDownloads

    val preferences: StateFlow<AppPreferences> = prefsStore.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = AppPreferences()
    )

    val profile: StateFlow<UserProfile?> = firestore.observeProfile(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "profile"); emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), null)

    val likedSongs: StateFlow<List<SavedTrack>> = firestore.observeLikedSongs(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "likedSongs"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val playlists: StateFlow<List<PlaylistDoc>> = firestore.observePlaylists(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "playlists"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val history: StateFlow<List<HistoryEntry>> = firestore.observeHistory(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "history"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val myRooms: StateFlow<List<ListeningRoomDoc>> = firestore.observeMyRooms(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "rooms"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val feedbackList: StateFlow<List<FeedbackDoc>> = firestore.observeFeedback(currentUserId)
        .catch { e -> unwrapOrRethrow(e, "feedback"); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val savedDownloads: StateFlow<List<DownloadedTrackEntity>> = downloads.savedDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val localImports: StateFlow<List<LocalImportEntity>> = container.database.nesixDao().observeLocalImports()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _homeTrending = MutableStateFlow<UiState<List<Track>>>(UiState.Loading)
    val homeTrending: StateFlow<UiState<List<Track>>> = _homeTrending.asStateFlow()

    private val _homeFeedState = MutableStateFlow(HomeFeedState(backendConfigured = musicRepo.isConfigured))
    val homeFeedState: StateFlow<HomeFeedState> = _homeFeedState.asStateFlow()

    private val _newReleases = MutableStateFlow<List<Track>>(emptyList())
    val newReleases: StateFlow<List<Track>> = _newReleases.asStateFlow()

    private val _trendingArtists = MutableStateFlow<List<ArtistSummary>>(emptyList())
    val trendingArtists: StateFlow<List<ArtistSummary>> = _trendingArtists.asStateFlow()

    private val _extraHomeShelves = MutableStateFlow<List<Pair<String, List<Track>>>>(emptyList())
    val extraHomeShelves: StateFlow<List<Pair<String, List<Track>>>> = _extraHomeShelves.asStateFlow()

    private val _searchResults = MutableStateFlow<UiState<List<Track>>>(UiState.Success(emptyList()))
    val searchResults: StateFlow<UiState<List<Track>>> = _searchResults.asStateFlow()

    private val _lyricsSearchResults = MutableStateFlow<UiState<List<LyricsData>>>(UiState.Success(emptyList()))
    val lyricsSearchResults: StateFlow<UiState<List<LyricsData>>> = _lyricsSearchResults.asStateFlow()

    private val _lyricsLoading = MutableStateFlow(false)
    val lyricsLoading: StateFlow<Boolean> = _lyricsLoading.asStateFlow()

    private val _selectedMetadataTrack = MutableStateFlow<Track?>(null)
    val selectedMetadataTrack: StateFlow<Track?> = _selectedMetadataTrack.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    init {
        viewModelScope.launch {
            firebaseUser?.let { firestore.ensureUserProfile(it) }
        }
        viewModelScope.launch {
            preferences.collectLatest { p ->
                playerCtrl.updateEqualizerSettings(p.equalizer)
                playerCtrl.updateLyricsSettings(p.lyrics)
                playerCtrl.setCrossfadeSeconds(p.crossfadeSeconds)
                val targetUrl = p.backendApiBaseUrl.ifBlank { BuildConfig.NESIX_API_BASE_URL }
                val prevUrl = musicRepo.baseUrl
                musicRepo.updateBaseUrl(targetUrl)
                if (prevUrl != musicRepo.baseUrl) {
                    _homeFeedState.value = _homeFeedState.value.copy(backendConfigured = musicRepo.isConfigured)
                    if (musicRepo.isConfigured) loadUnifiedHomeFeed(forceRefresh = false)
                }
            }
        }
        playerCtrl.setCallbacks(
            onTrackChanged = { track -> fetchLyricsForCurrentTrack(track) },
            onRecordHistory = { track, pos ->
                viewModelScope.launch { firestore.recordHistory(track, pos) }
            }
        )
        loadHomeCatalog()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun postBanner(msg: String) {
        _statusBanner.value = msg
    }

    fun loadHomeCatalog() {
        viewModelScope.launch {
            if (!isOnline.value) {
                val locals = localImports.value.map { it.toTrack() } + savedDownloads.value.map { it.toTrack() }
                _homeTrending.value = UiState.Success(locals)
                return@launch
            }
            _homeTrending.value = UiState.Loading
            try {
                val discovery = catalog.loadHomeDiscovery()
                _homeTrending.value = UiState.Success(discovery.trending)
                _newReleases.value = discovery.newReleases
                _trendingArtists.value = discovery.artists.ifEmpty {
                    catalog.extractTrendingArtists(discovery.trending)
                }
                _extraHomeShelves.value = discovery.extraShelves
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _homeTrending.value = UiState.Error(e.localizedMessage ?: "Failed to load catalog")
            }
        }
    }

    fun loadUnifiedHomeFeed(forceRefresh: Boolean = false) {
        if (!musicRepo.isConfigured) {
            _homeFeedState.value = HomeFeedState(backendConfigured = false)
            return
        }
        viewModelScope.launch {
            _homeFeedState.value = _homeFeedState.value.copy(
                isLoading = true,
                backendConfigured = true,
                errorMessage = null
            )
            when (val homeRes = musicRepo.getHomeFeed(forceRefresh)) {
                is ApiResult.Success -> {
                    val chartsRes = musicRepo.getCharts()
                    val chartsData = (chartsRes as? ApiResult.Success)?.data
                    _homeFeedState.value = HomeFeedState(
                        isLoading = false,
                        feed = homeRes.data,
                        charts = chartsData,
                        fromCache = homeRes.fromCache,
                        backendConfigured = true,
                        errorMessage = null
                    )
                }
                is ApiResult.Error -> {
                    _homeFeedState.value = _homeFeedState.value.copy(
                        isLoading = false,
                        backendConfigured = true,
                        errorMessage = homeRes.message
                    )
                }
            }
        }
    }

    fun searchMusic(query: String, @Suppress("UNUSED_PARAMETER") sourceFilter: String = "all") {
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _searchResults.value = UiState.Success(emptyList())
            return
        }
        searchJob = viewModelScope.launch {
            prefsStore.addRecentSearch(trimmed)
            val qLower = trimmed.lowercase()
            val localMatches = (localImports.value.map { it.toTrack() } + savedDownloads.value.map { it.toTrack() })
                .filter { it.title.lowercase().contains(qLower) || it.artist.lowercase().contains(qLower) }

            if (!isOnline.value) {
                _searchResults.value = UiState.Success(localMatches.distinctBy { it.id })
                return@launch
            }

            _searchResults.value = UiState.Loading
            try {
                // Direct global YouTube Music search (no region lock — finds Alkateri & any band immediately)
                val ytmResults = try {
                    catalog.search(trimmed, "all")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }

                val combined = (localMatches + ytmResults)
                    .distinctBy { it.id }

                _searchResults.value = UiState.Success(combined)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _searchResults.value = UiState.Error(e.localizedMessage ?: "Search failed")
            }
        }
    }

    fun clearSelectedMetadataTrack() {
        _selectedMetadataTrack.value = null
    }

    fun openCatalogMetadataTrack(track: Track, onOpenLyrics: () -> Unit) {
        viewModelScope.launch {
            playerCtrl.pause()
            _selectedMetadataTrack.value = track
            _lyricsLoading.value = true
            onOpenLyrics()
            try {
                val res = lyricsRepo.getLyricsForTrack(track, online = isOnline.value)
                playerCtrl.setActiveLyrics(res)
                if (res == null) {
                    postBanner("Lyrics are not available for this track.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                playerCtrl.setActiveLyrics(null)
            } finally {
                _lyricsLoading.value = false
            }
        }
    }

    fun searchLyrics(query: String) {
        if (query.isBlank()) {
            _lyricsSearchResults.value = UiState.Success(emptyList())
            return
        }
        viewModelScope.launch {
            _lyricsSearchResults.value = UiState.Loading
            try {
                _lyricsSearchResults.value = UiState.Success(lyricsRepo.searchLyrics(query))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _lyricsSearchResults.value = UiState.Error(e.localizedMessage ?: "Lyrics search failed")
            }
        }
    }

    fun playTrack(track: Track, queue: List<Track>? = null, onOpenLyrics: (() -> Unit)? = null) {
        if (com.example.domain.model.isYtMusicMetadataSource(track.sourceProvider) || (track.audioUrl.isBlank() && !track.isLocal)) {
            openCatalogMetadataTrack(track) { onOpenLyrics?.invoke() }
            return
        }
        _selectedMetadataTrack.value = null
        viewModelScope.launch {
            val resolvedUri = downloads.resolvePlayableUri(track)
            playerCtrl.playTrack(track, queue, resolvedUri)
        }
    }

    fun fetchLyricsForCurrentTrack(track: Track) {
        viewModelScope.launch {
            _lyricsLoading.value = true
            try {
                val res = lyricsRepo.getLyricsForTrack(track, online = isOnline.value)
                playerCtrl.setActiveLyrics(res)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                playerCtrl.setActiveLyrics(null)
            } finally {
                _lyricsLoading.value = false
            }
        }
    }

    fun applyManualLyrics(lyrics: LyricsData) {
        val current = playback.value.currentTrack ?: return
        viewModelScope.launch {
            val saved = lyricsRepo.saveSelectedLyrics(current, lyrics)
            playerCtrl.setActiveLyrics(saved)
            postBanner("Lyrics updated")
        }
    }

    fun importLocalAudioUris(context: Context, uris: List<Uri>) {
        viewModelScope.launch {
            var count = 0
            for (uri in uris) {
                val entity = LocalAudioProvider.extractMetadata(context, uri)
                if (entity != null) {
                    container.database.nesixDao().upsertLocalImport(entity)
                    count++
                }
            }
            if (count > 0) postBanner("Imported $count local audio file(s)")
            else postBanner("Could not read selected audio file(s)")
        }
    }

    fun importLocalLrcFile(context: Context, uri: Uri) {
        val current = playback.value.currentTrack ?: return
        viewModelScope.launch {
            val data = lyricsRepo.importLocalLrc(context, current, uri)
            if (data != null) {
                playerCtrl.setActiveLyrics(data)
                postBanner("Imported .LRC lyrics")
            } else {
                postBanner("Invalid .LRC file")
            }
        }
    }

    // ---- Likes & Playlists ----

    fun toggleLike(track: Track) {
        val liked = likedSongs.value.any { it.trackId == track.id || it.id == track.id }
        viewModelScope.launch {
            firestore.toggleLike(track, liked).onFailure {
                postBanner(it.localizedMessage ?: "Could not update favorite")
            }
        }
    }

    fun createPlaylist(name: String, description: String, visibility: String, coverUrl: String = "") {
        viewModelScope.launch {
            firestore.createPlaylist(name, description, visibility, coverUrl)
                .onSuccess { postBanner("Playlist created") }
                .onFailure { postBanner(it.localizedMessage ?: "Failed to create playlist") }
        }
    }

    fun updatePlaylist(playlistId: String, name: String, description: String, visibility: String, favorite: Boolean, coverUrl: String? = null) {
        viewModelScope.launch {
            firestore.updatePlaylist(playlistId, name, description, visibility, favorite, coverUrl)
                .onFailure { postBanner(it.localizedMessage ?: "Failed to update playlist") }
        }
    }

    fun deletePlaylist(playlistId: String) {
        viewModelScope.launch {
            firestore.deletePlaylist(playlistId)
                .onSuccess { postBanner("Playlist deleted") }
                .onFailure { postBanner(it.localizedMessage ?: "Failed to delete playlist") }
        }
    }

    fun duplicatePlaylist(pl: PlaylistDoc) {
        viewModelScope.launch {
            firestore.createPlaylist("${pl.name} (Copy)", pl.description, pl.visibility, pl.coverUrl)
                .onSuccess { postBanner("Playlist duplicated") }
        }
    }

    fun observePlaylistTracks(playlistId: String) =
        firestore.observePlaylistTracks(currentUserId, playlistId)
            .catch { e -> unwrapOrRethrow(e, "playlistTracks"); emit(emptyList()) }

    fun addTrackToPlaylist(pl: PlaylistDoc, track: Track) {
        viewModelScope.launch {
            firestore.addTrackToPlaylist(pl.id, track, pl.trackCount, pl.totalDurationMs)
                .onSuccess { postBanner("Added to ${pl.name}") }
                .onFailure { postBanner(it.localizedMessage ?: "Failed to add track") }
        }
    }

    fun removeTrackFromPlaylist(pl: PlaylistDoc, track: SavedTrack) {
        viewModelScope.launch {
            firestore.removeTrackFromPlaylist(
                pl.id,
                track.trackId.ifBlank { track.id },
                (pl.trackCount - 1L).coerceAtLeast(0L),
                (pl.totalDurationMs - track.durationMs).coerceAtLeast(0L)
            )
        }
    }

    fun swapPlaylistTracks(playlistId: String, a: SavedTrack, b: SavedTrack) {
        viewModelScope.launch { firestore.swapPlaylistTrackOrder(playlistId, a, b) }
    }

    // ---- Downloads ----

    fun downloadTrack(track: Track) {
        val started = downloads.startOrResume(track)
        if (started) postBanner("Downloading ${track.title}…")
        else postBanner("Offline download not available for this track")
    }

    fun pauseDownload(trackId: String) = downloads.pause(trackId)
    fun cancelDownload(trackId: String) = downloads.cancel(trackId)
    fun removeDownload(trackId: String) {
        viewModelScope.launch { downloads.removeDownloaded(trackId) }
    }
    fun totalOfflineBytes(): Long = downloads.totalStorageBytes()

    // ---- Listen Together Rooms ----

    fun createRoom(name: String, privacy: String, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            firestore.createListeningRoom(name, privacy, playback.value.currentTrack)
                .onSuccess { code -> onCreated(code) }
                .onFailure { postBanner(it.localizedMessage ?: "Could not create room") }
        }
    }

    fun joinRoom(code: String, onJoined: (String) -> Unit) {
        viewModelScope.launch {
            firestore.joinListeningRoom(code)
                .onSuccess { resolved -> onJoined(resolved) }
                .onFailure { postBanner(it.localizedMessage ?: "Room not found or private") }
        }
    }

    fun observeRoom(roomCode: String) =
        firestore.observeRoom(roomCode, currentUserId)
            .catch { e -> unwrapOrRethrow(e, "room"); emit(null) }

    fun syncHostPlayback(roomCode: String) {
        val s = playback.value
        viewModelScope.launch {
            firestore.syncRoomPlayback(roomCode, s.currentTrack, s.playing, s.positionMs)
        }
    }

    fun followRoomPlayback(room: ListeningRoomDoc) {
        if (room.currentTrackAudioUrl.isBlank()) return
        val current = playback.value.currentTrack
        val targetTrack = Track(
            id = room.currentTrackId.ifBlank { "room_track" },
            title = room.currentTrackTitle.ifBlank { "Shared Track" },
            artist = room.currentTrackArtist,
            artworkUrl = room.currentTrackArtworkUrl,
            audioUrl = room.currentTrackAudioUrl,
            durationMs = room.currentTrackDurationMs,
            sourceProvider = "audius"
        )
        if (current?.id != targetTrack.id) {
            playerCtrl.playTrack(targetTrack)
        }
        val drift = kotlin.math.abs(playback.value.positionMs - room.playbackPositionMs)
        if (drift > 2500L) {
            playerCtrl.seekTo(room.playbackPositionMs)
        }
        if (room.playbackPlaying && !playback.value.playing) {
            playerCtrl.player.play()
        } else if (!room.playbackPlaying && playback.value.playing) {
            playerCtrl.pause()
        }
    }

    fun sendReaction(roomCode: String, reaction: String) {
        val sender = profile.value?.displayName ?: firebaseUser?.displayName ?: "Listener"
        viewModelScope.launch {
            firestore.sendRoomReaction(roomCode, reaction, sender)
        }
    }

    fun leaveOrCloseRoom(roomCode: String, isHost: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            firestore.leaveOrCloseRoom(roomCode, isHost)
                .onSuccess { onDone() }
        }
    }

    // ---- Profile & Feedback ----

    fun updateProfile(displayName: String, username: String, bio: String, shareStatus: Boolean) {
        viewModelScope.launch {
            firestore.updateProfile(displayName, username, bio, shareStatus)
                .onSuccess { postBanner("Profile updated") }
                .onFailure { postBanner(it.localizedMessage ?: "Failed to update profile") }
        }
    }

    fun submitFeedback(category: String, subject: String, description: String, includeDevice: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            firestore.submitFeedback(category, subject, description, "1.0", includeDevice)
                .onSuccess {
                    postBanner("Feedback submitted")
                    onDone()
                }
                .onFailure { postBanner(it.localizedMessage ?: "Failed to submit feedback") }
        }
    }

    fun deleteAccountData(onComplete: () -> Unit) {
        viewModelScope.launch {
            firestore.deleteUserProfileDoc(currentUserId)
            try { firebaseUser?.delete() } catch (_: Exception) { }
            onComplete()
        }
    }

    // ---- Settings ----

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { prefsStore.setTheme(mode) }
    fun setLanguage(mode: LanguageMode) = viewModelScope.launch {
        prefsStore.setLanguage(mode)
        LocaleManager.applyLanguage(mode)
    }
    fun setCrossfade(sec: Int) = viewModelScope.launch { prefsStore.setCrossfadeSeconds(sec) }
    fun setAudioQuality(q: AudioQuality) = viewModelScope.launch { prefsStore.setAudioQuality(q) }
    fun setBiometricLock(enabled: Boolean) = viewModelScope.launch { prefsStore.setBiometricLock(enabled) }
    fun updateNavbar(s: NavbarSettings) = viewModelScope.launch { prefsStore.updateNavbar(s) }
    fun updateLyrics(s: LyricsDisplaySettings) = viewModelScope.launch { prefsStore.updateLyrics(s) }
    fun clearRecentSearches() = viewModelScope.launch { prefsStore.clearRecentSearches() }

    fun setBackendApiBaseUrl(url: String) = viewModelScope.launch {
        prefsStore.setBackendApiBaseUrl(url)
        val eff = url.trim().ifBlank { BuildConfig.NESIX_API_BASE_URL }
        musicRepo.updateBaseUrl(eff)
        _homeFeedState.value = _homeFeedState.value.copy(backendConfigured = musicRepo.isConfigured)
        if (musicRepo.isConfigured) {
            postBanner("Backend API URL updated")
            loadUnifiedHomeFeed(forceRefresh = true)
        } else {
            postBanner("Backend API cleared")
        }
    }

    fun checkBackendHealth() = viewModelScope.launch {
        when (val res = musicRepo.checkHealth()) {
            is ApiResult.Success -> {
                postBanner("API ${res.data.apiStatus.uppercase()} v${res.data.version} · cache: ${res.data.cacheBackend}")
            }
            is ApiResult.Error -> {
                postBanner(res.message)
            }
        }
    }

    fun updateEqualizer(s: EqualizerSettings) = viewModelScope.launch {
        prefsStore.updateEqualizer(s)
        playerCtrl.updateEqualizerSettings(s)
    }

    fun applyEqualizerPreset(presetName: String) {
        val levels = playerCtrl.audioEffects.computePresetBandLevels(presetName)
        val cur = preferences.value.equalizer
        updateEqualizer(cur.copy(presetName = presetName, bandLevelsMb = levels))
    }

    private fun unwrapOrRethrow(error: Throwable, tag: String) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        Log.w("NesixVM", "Firestore stream error ($tag): ${(fsError ?: error).message}")
    }
}
