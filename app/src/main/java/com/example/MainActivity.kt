package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.LocaleManager
import com.example.data.prefs.AppPreferences
import com.example.domain.ArtistSummary
import com.example.domain.Track
import com.example.domain.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.BiometricLockOverlay
import com.example.ui.auth.signOutUser
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.LiquidGlassNavbar
import com.example.ui.components.MainTab
import com.example.ui.components.MiniPlayer
import com.example.ui.components.TrackOptionsDialog
import com.example.ui.screens.ArtistAlbumDetailScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.FeedbackScreen
import com.example.ui.screens.FullPlayerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.ListeningRoomScreen
import com.example.ui.screens.LyricsScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PlaylistEditorDialog
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.QueueScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SocialScreen
import com.example.ui.theme.NesixTheme
import com.example.ui.viewmodel.NesixViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

private sealed interface AppOverlay {
    data object None : AppOverlay
    data object FullPlayer : AppOverlay
    data object Lyrics : AppOverlay
    data object Queue : AppOverlay
    data object Equalizer : AppOverlay
    data object Settings : AppOverlay
    data object Downloads : AppOverlay
    data object Feedback : AppOverlay
    data class PlaylistDetail(val playlistId: String) : AppOverlay
    data class ListeningRoom(val roomCode: String) : AppOverlay
    data class ArtistDetail(val artist: ArtistSummary) : AppOverlay
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as NesixApplication
        setContent {
            val prefs by app.container.settingsDataStore.preferencesFlow
                .collectAsStateWithLifecycle(initialValue = AppPreferences())

            LaunchedEffect(prefs.languageMode) {
                LocaleManager.applyLanguage(prefs.languageMode)
            }

            var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
            DisposableEffect(Unit) {
                val listener = FirebaseAuth.AuthStateListener { auth ->
                    currentUser = auth.currentUser
                }
                Firebase.auth.addAuthStateListener(listener)
                onDispose { Firebase.auth.removeAuthStateListener(listener) }
            }

            NesixTheme(themeMode = prefs.themeMode) {
                val user = currentUser
                if (user == null) {
                    AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
                } else {
                    val uid = user.uid
                    key(uid) {
                        val vm: NesixViewModel = viewModel(
                            key = uid,
                            factory = viewModelFactory {
                                initializer { NesixViewModel(app.container, uid, user) }
                            }
                        )
                        NesixAuthenticatedApp(
                            app = app,
                            vm = vm,
                            user = user,
                            onSignedOut = { currentUser = Firebase.auth.currentUser }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NesixAuthenticatedApp(
    app: NesixApplication,
    vm: NesixViewModel,
    user: FirebaseUser,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val prefs by vm.preferences.collectAsStateWithLifecycle()
    val isOnline by vm.isOnline.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val activeLyrics by vm.activeLyrics.collectAsStateWithLifecycle()
    val lyricsLoading by vm.lyricsLoading.collectAsStateWithLifecycle()
    val eqHardware by vm.eqHardware.collectAsStateWithLifecycle()
    val activeDownloads by vm.activeDownloads.collectAsStateWithLifecycle()
    val savedDownloads by vm.savedDownloads.collectAsStateWithLifecycle()
    val localImports by vm.localImports.collectAsStateWithLifecycle()
    val profile by vm.profile.collectAsStateWithLifecycle()
    val likedSongs by vm.likedSongs.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val history by vm.history.collectAsStateWithLifecycle()
    val myRooms by vm.myRooms.collectAsStateWithLifecycle()
    val feedbackList by vm.feedbackList.collectAsStateWithLifecycle()
    val homeTrending by vm.homeTrending.collectAsStateWithLifecycle()
    val homeFeedState by vm.homeFeedState.collectAsStateWithLifecycle()
    val newReleases by vm.newReleases.collectAsStateWithLifecycle()
    val trendingArtists by vm.trendingArtists.collectAsStateWithLifecycle()
    val extraHomeShelves by vm.extraHomeShelves.collectAsStateWithLifecycle()
    val searchResults by vm.searchResults.collectAsStateWithLifecycle()
    val statusBanner by vm.statusBanner.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var overlay by remember { mutableStateOf<AppOverlay>(AppOverlay.None) }
    var lockUnlocked by remember { mutableStateOf(false) }
    var trackMoreTarget by remember { mutableStateOf<Track?>(null) }
    var addToPlaylistTarget by remember { mutableStateOf<Track?>(null) }
    var showCreatePlaylistModal by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val importAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.importLocalAudioUris(context, uris)
        }
    }

    val importLrcLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importLocalLrcFile(context, uri)
        }
    }

    LaunchedEffect(playback.currentTrack?.id) {
        if (playback.currentTrack != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(statusBanner) {
        val msg = statusBanner ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearBanner()
    }

    if (prefs.biometricLockEnabled && !lockUnlocked) {
        BiometricLockOverlay(onUnlocked = { lockUnlocked = true })
        return
    }

    val offlineTracks = remember(localImports, savedDownloads) {
        (savedDownloads.map { it.toTrack() } + localImports.map { it.toTrack() }).distinctBy { it.id }
    }
    val likedIds = remember(likedSongs) {
        likedSongs.map { it.trackId.ifBlank { it.id } }.toSet()
    }
    val bottomPadding = if (playback.currentTrack != null) {
        if (prefs.navbar.compact) 170.dp else 184.dp
    } else {
        if (prefs.navbar.compact) 96.dp else 110.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Main Tab Content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            when (currentTab) {
                MainTab.HOME -> HomeScreen(
                    displayName = profile?.displayName ?: user.displayName.orEmpty(),
                    isOnline = isOnline,
                    trendingState = homeTrending,
                    newReleases = newReleases,
                    artists = trendingArtists,
                    history = history,
                    likedSongs = likedSongs,
                    playlists = playlists,
                    offlineTracks = offlineTracks,
                    currentTrackId = playback.currentTrack?.id,
                    onRetry = { vm.loadHomeCatalog() },
                    onOpenSearch = { currentTab = MainTab.SEARCH },
                    onImportLocal = { importAudioLauncher.launch(arrayOf("audio/*")) },
                    onPlayTrack = { t, q ->
                        vm.playTrack(t, q, onOpenLyrics = { overlay = AppOverlay.Lyrics })
                    },
                    onToggleLike = { vm.toggleLike(it) },
                    onTrackMore = { trackMoreTarget = it },
                    onOpenPlaylist = { overlay = AppOverlay.PlaylistDetail(it.id) },
                    onOpenArtist = { overlay = AppOverlay.ArtistDetail(it) },
                    onOpenDownloads = { overlay = AppOverlay.Downloads },
                    bottomPadding = bottomPadding,
                    homeFeedState = homeFeedState,
                    extraShelves = extraHomeShelves,
                    onRefreshBackendHome = { vm.loadHomeCatalog() }
                )

                MainTab.SEARCH -> SearchScreen(
                    searchResults = searchResults,
                    recentSearches = prefs.recentSearches,
                    likedSongs = likedSongs,
                    currentTrackId = playback.currentTrack?.id,
                    onSearchMusic = { q -> vm.searchMusic(q) },
                    onClearRecent = { vm.clearRecentSearches() },
                    onPlayTrack = { t, q ->
                        vm.playTrack(t, q, onOpenLyrics = { overlay = AppOverlay.Lyrics })
                    },
                    onToggleLike = { vm.toggleLike(it) },
                    onTrackMore = { trackMoreTarget = it },
                    bottomPadding = bottomPadding
                )

                MainTab.LIBRARY -> LibraryScreen(
                    playlists = playlists,
                    likedSongs = likedSongs,
                    history = history,
                    localImports = localImports.map { it.toTrack() },
                    downloadsCount = savedDownloads.size,
                    currentTrackId = playback.currentTrack?.id,
                    onCreatePlaylist = { name, desc, vis -> vm.createPlaylist(name, desc, vis) },
                    onOpenPlaylist = { overlay = AppOverlay.PlaylistDetail(it.id) },
                    onOpenDownloads = { overlay = AppOverlay.Downloads },
                    onImportLocal = { importAudioLauncher.launch(arrayOf("audio/*")) },
                    onPlayTrack = { t, q -> vm.playTrack(t, q) },
                    onToggleLike = { vm.toggleLike(it) },
                    bottomPadding = bottomPadding
                )

                MainTab.SOCIAL -> SocialScreen(
                    rooms = myRooms,
                    currentUserId = vm.currentUserId,
                    onCreateRoom = { name, privacy ->
                        vm.createRoom(name, privacy) { code ->
                            overlay = AppOverlay.ListeningRoom(code)
                        }
                    },
                    onJoinRoom = { code ->
                        vm.joinRoom(code) { resolved ->
                            overlay = AppOverlay.ListeningRoom(resolved)
                        }
                    },
                    onOpenRoom = { code -> overlay = AppOverlay.ListeningRoom(code) },
                    bottomPadding = bottomPadding
                )

                MainTab.PROFILE -> ProfileScreen(
                    profile = profile,
                    fallbackEmail = user.email.orEmpty(),
                    playlistCount = playlists.size,
                    likedCount = likedSongs.size,
                    onEditProfile = { name, uname, bio, share ->
                        vm.updateProfile(name, uname, bio, share)
                    },
                    onOpenEqualizer = { overlay = AppOverlay.Equalizer },
                    onOpenDownloads = { overlay = AppOverlay.Downloads },
                    onOpenSettings = { overlay = AppOverlay.Settings },
                    onOpenFeedback = { overlay = AppOverlay.Feedback },
                    onOpenLyrics = { overlay = AppOverlay.Lyrics },
                    onSignOut = { signOutUser(credentialManager, scope, onSignedOut) },
                    onDeleteAccount = {
                        vm.deleteAccountData { signOutUser(credentialManager, scope, onSignedOut) }
                    },
                    bottomPadding = bottomPadding
                )
            }
        }

        // Persistent MiniPlayer + Signature Liquid Glass Navbar
        if (overlay == AppOverlay.None) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                if (playback.currentTrack != null) {
                    MiniPlayer(
                        state = playback,
                        onExpand = { overlay = AppOverlay.FullPlayer },
                        onTogglePlay = { vm.playerCtrl.togglePlayPause() },
                        onNext = { vm.playerCtrl.skipNext() }
                    )
                    Spacer(Modifier.height(if (prefs.navbar.floating) 8.dp else 4.dp))
                }
                LiquidGlassNavbar(
                    currentTab = currentTab,
                    settings = prefs.navbar,
                    onTabSelected = { currentTab = it }
                )
            }
        }

        // Overlay Screens
        AnimatedVisibility(
            visible = overlay != AppOverlay.None,
            enter = fadeIn() + slideInVertically { it / 8 },
            exit = fadeOut() + slideOutVertically { it / 8 }
        ) {
            when (val current = overlay) {
                AppOverlay.None -> Unit

                AppOverlay.FullPlayer -> FullPlayerScreen(
                    state = playback,
                    isLiked = playback.currentTrack?.let { likedIds.contains(it.id) } == true,
                    lockscreenLyricsEnabled = prefs.lyrics.lockscreenEnabled,
                    onDismiss = { overlay = AppOverlay.None },
                    onTogglePlay = { vm.playerCtrl.togglePlayPause() },
                    onNext = { vm.playerCtrl.skipNext() },
                    onPrevious = { vm.playerCtrl.skipPrevious() },
                    onSeek = { vm.playerCtrl.seekTo(it) },
                    onToggleShuffle = { vm.playerCtrl.toggleShuffle() },
                    onCycleRepeat = { vm.playerCtrl.cycleRepeatMode() },
                    onToggleLike = { vm.toggleLike(it) },
                    onSpeedChange = { vm.playerCtrl.setPlaybackSpeed(it) },
                    onSleepTimer = { vm.playerCtrl.startSleepTimer(it) },
                    onOpenLyrics = { overlay = AppOverlay.Lyrics },
                    onOpenQueue = { overlay = AppOverlay.Queue },
                    onOpenEqualizer = { overlay = AppOverlay.Equalizer },
                    onAddToPlaylist = { addToPlaylistTarget = it },
                    onDownload = { vm.downloadTrack(it) },
                    onToggleLockscreenLyrics = {
                        vm.updateLyrics(prefs.lyrics.copy(lockscreenEnabled = !prefs.lyrics.lockscreenEnabled))
                    }
                )

                AppOverlay.Lyrics -> {
                    val metaTrack by vm.selectedMetadataTrack.collectAsStateWithLifecycle()
                    LyricsScreen(
                        playback = playback,
                        lyrics = activeLyrics,
                        isLoading = lyricsLoading,
                        settings = prefs.lyrics,
                        metadataTrack = metaTrack,
                        onDismiss = {
                            vm.clearSelectedMetadataTrack()
                            overlay = if (playback.currentTrack != null && metaTrack == null) AppOverlay.FullPlayer else AppOverlay.None
                        },
                        onSeekToMs = { vm.playerCtrl.seekTo(it) },
                        onUpdateSettings = { vm.updateLyrics(it) },
                        onImportLrc = { importLrcLauncher.launch(arrayOf("*/*")) },
                        onOpenManualSearch = {
                            vm.clearSelectedMetadataTrack()
                            overlay = AppOverlay.None
                            currentTab = MainTab.SEARCH
                        }
                    )
                }

                AppOverlay.Queue -> QueueScreen(
                    playback = playback,
                    onDismiss = { overlay = AppOverlay.FullPlayer },
                    onPlayItem = { vm.playTrack(it, playback.queue) },
                    onMoveUp = { idx -> vm.playerCtrl.moveQueueItem(idx, (idx - 1).coerceAtLeast(0)) },
                    onMoveDown = { idx -> vm.playerCtrl.moveQueueItem(idx, (idx + 1).coerceAtMost(playback.queue.lastIndex)) },
                    onRemove = { vm.playerCtrl.removeFromQueue(it) },
                    onClearUpcoming = { vm.playerCtrl.clearUpcomingQueue() }
                )

                AppOverlay.Equalizer -> EqualizerScreen(
                    settings = prefs.equalizer,
                    hardware = eqHardware,
                    presets = vm.playerCtrl.audioEffects.presets.keys.toList(),
                    onBack = { overlay = AppOverlay.None },
                    onUpdateSettings = { vm.updateEqualizer(it) },
                    onSelectPreset = { vm.applyEqualizerPreset(it) }
                )

                AppOverlay.Settings -> SettingsScreen(
                    prefs = prefs,
                    onBack = { overlay = AppOverlay.None },
                    onSetTheme = { vm.setTheme(it) },
                    onSetLanguage = { vm.setLanguage(it) },
                    onUpdateNavbar = { vm.updateNavbar(it) },
                    onSetCrossfade = { vm.setCrossfade(it) },
                    onSetAudioQuality = { vm.setAudioQuality(it) },
                    onUpdateLyrics = { vm.updateLyrics(it) },
                    onSetBiometric = {
                        lockUnlocked = true
                        vm.setBiometricLock(it)
                    }
                )

                AppOverlay.Downloads -> DownloadsScreen(
                    activeDownloads = activeDownloads,
                    savedDownloads = savedDownloads,
                    totalBytes = vm.totalOfflineBytes(),
                    currentTrackId = playback.currentTrack?.id,
                    onBack = { overlay = AppOverlay.None },
                    onPlayTrack = { t, q -> vm.playTrack(t, q) },
                    onResumeDownload = { dl ->
                        savedDownloads.firstOrNull { it.trackId == dl.trackId }?.toTrack()?.let { vm.downloadTrack(it) }
                            ?: vm.postBanner("Open track options to restart download")
                    },
                    onPauseDownload = { vm.pauseDownload(it) },
                    onCancelDownload = { vm.cancelDownload(it) },
                    onDeleteDownload = { vm.removeDownload(it) }
                )

                AppOverlay.Feedback -> FeedbackScreen(
                    feedbackList = feedbackList,
                    onBack = { overlay = AppOverlay.None },
                    onSubmitFeedback = { cat, subj, desc, dev, done ->
                        vm.submitFeedback(cat, subj, desc, dev, done)
                    }
                )

                is AppOverlay.PlaylistDetail -> {
                    val pl = playlists.firstOrNull { it.id == current.playlistId }
                    if (pl == null) {
                        LaunchedEffect(current.playlistId) { overlay = AppOverlay.None }
                    } else {
                        val plTracks by vm.observePlaylistTracks(pl.id)
                            .collectAsStateWithLifecycle(initialValue = emptyList())
                        PlaylistDetailScreen(
                            playlist = pl,
                            tracks = plTracks,
                            currentTrackId = playback.currentTrack?.id,
                            onBack = { overlay = AppOverlay.None },
                            onPlayTrack = { t, q -> vm.playTrack(t, q) },
                            onShufflePlay = { list ->
                                val shuffled = list.shuffled()
                                shuffled.firstOrNull()?.let { vm.playTrack(it, shuffled) }
                            },
                            onUpdatePlaylist = { name, desc, vis, fav ->
                                vm.updatePlaylist(pl.id, name, desc, vis, fav)
                            },
                            onDuplicate = { vm.duplicatePlaylist(pl) },
                            onDelete = {
                                vm.deletePlaylist(pl.id)
                                overlay = AppOverlay.None
                            },
                            onRemoveTrack = { vm.removeTrackFromPlaylist(pl, it) },
                            onSwapTracks = { a, b -> vm.swapPlaylistTracks(pl.id, a, b) }
                        )
                    }
                }

                is AppOverlay.ListeningRoom -> {
                    val room by vm.observeRoom(current.roomCode)
                        .collectAsStateWithLifecycle(initialValue = null)
                    ListeningRoomScreen(
                        roomCode = current.roomCode,
                        room = room,
                        currentUserId = vm.currentUserId,
                        onBack = { overlay = AppOverlay.None },
                        onHostBroadcast = { vm.syncHostPlayback(current.roomCode) },
                        onSyncWithHost = { vm.followRoomPlayback(it) },
                        onSendReaction = { vm.sendReaction(current.roomCode, it) },
                        onLeaveOrClose = { isHost ->
                            vm.leaveOrCloseRoom(current.roomCode, isHost) {
                                overlay = AppOverlay.None
                            }
                        },
                        onNotify = { vm.postBanner(it) }
                    )
                }

                is AppOverlay.ArtistDetail -> {
                    val trendingTracks = (homeTrending as? UiState.Success)?.data.orEmpty()
                    val localPool = remember(trendingTracks, newReleases, offlineTracks, current.artist.name) {
                        (trendingTracks + newReleases + offlineTracks)
                            .filter { it.artist.contains(current.artist.name, ignoreCase = true) }
                            .distinctBy { it.id }
                    }
                    ArtistAlbumDetailScreen(
                        artist = current.artist,
                        localMatches = localPool,
                        likedSongs = likedSongs,
                        currentTrackId = playback.currentTrack?.id,
                        onBack = { overlay = AppOverlay.None },
                        onLoadArtistTracks = { name -> app.container.catalogRepository.getArtistTracks(name) },
                        onPlayTrack = { t, q ->
                            vm.playTrack(t, q, onOpenLyrics = { overlay = AppOverlay.Lyrics })
                        },
                        onToggleLike = { vm.toggleLike(it) },
                        onTrackMore = { trackMoreTarget = it }
                    )
                }
            }
        }

        // Global Snackbar positioned cleanly above floating navbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (overlay == AppOverlay.None) 104.dp else 24.dp, start = 16.dp, end = 16.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface
            )
        }
    }

    // Dialogs
    trackMoreTarget?.let { target ->
        TrackOptionsDialog(
            track = target,
            isLiked = likedIds.contains(target.id),
            onDismiss = { trackMoreTarget = null },
            onToggleLike = { vm.toggleLike(target) },
            onPlayNext = {
                vm.playerCtrl.addToQueueNext(target)
                vm.postBanner("Added to play next")
            },
            onPlayLater = {
                vm.playerCtrl.addToQueueLater(target)
                vm.postBanner("Added to queue")
            },
            onAddToPlaylist = { addToPlaylistTarget = target },
            onDownload = { vm.downloadTrack(target) }
        )
    }

    addToPlaylistTarget?.let { target ->
        AddToPlaylistDialog(
            track = target,
            playlists = playlists,
            onDismiss = { addToPlaylistTarget = null },
            onSelectPlaylist = { pl -> vm.addTrackToPlaylist(pl, target) },
            onCreateNew = { showCreatePlaylistModal = true }
        )
    }

    if (showCreatePlaylistModal) {
        PlaylistEditorDialog(
            title = stringResource(R.string.library_create_playlist),
            confirmText = stringResource(R.string.playlist_create),
            onDismiss = { showCreatePlaylistModal = false },
            onConfirm = { name, desc, vis ->
                vm.createPlaylist(name, desc, vis)
                showCreatePlaylistModal = false
            }
        )
    }
}
