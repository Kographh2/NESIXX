package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.timeGreeting
import com.example.domain.ArtistSummary
import com.example.domain.HistoryEntry
import com.example.domain.PlaylistDoc
import com.example.domain.SavedTrack
import com.example.domain.Track
import com.example.domain.UiState
import com.example.presentation.home.HomeFeedState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SkeletonTrackList
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem

@Composable
fun HomeScreen(
    displayName: String,
    isOnline: Boolean,
    trendingState: UiState<List<Track>>,
    newReleases: List<Track>,
    artists: List<ArtistSummary>,
    history: List<HistoryEntry>,
    likedSongs: List<SavedTrack>,
    playlists: List<PlaylistDoc>,
    offlineTracks: List<Track>,
    currentTrackId: String?,
    onRetry: () -> Unit,
    onOpenSearch: () -> Unit,
    onImportLocal: () -> Unit,
    onPlayTrack: (Track, List<Track>?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    onOpenPlaylist: (PlaylistDoc) -> Unit,
    onOpenArtist: (ArtistSummary) -> Unit,
    onOpenDownloads: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
    homeFeedState: HomeFeedState = HomeFeedState(),
    extraShelves: List<Pair<String, List<Track>>> = emptyList(),
    onRefreshBackendHome: () -> Unit = {}
) {
    val context = LocalContext.current
    val greeting = timeGreeting(context)
    val likedIds = likedSongs.map { it.trackId.ifBlank { it.id } }.toSet()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 20.dp, bottom = bottomPadding)
    ) {
        // Header + Search Bar Trigger
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayName.ifBlank { stringResource(R.string.app_name) },
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onImportLocal, modifier = Modifier.testTag("home_import_local_btn")) {
                    Icon(
                        imageVector = Icons.Outlined.FileOpen,
                        contentDescription = stringResource(R.string.home_import_local),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                IconButton(onClick = onRetry, modifier = Modifier.testTag("home_refresh_btn")) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.home_retry),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clickable(onClick = onOpenSearch)
                    .testTag("home_search_bar"),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.home_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // Offline Indicator Banner
        if (!isOnline) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .clickable(onClick = onOpenDownloads),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.home_offline_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        // Editorial Monochrome Hero Banner
        item {
            val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_hero_editorial) else null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onImportLocal)
            ) {
                AsyncImage(
                    model = R.drawable.img_hero_editorial,
                    contentDescription = stringResource(R.string.home_hero_title),
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x22000000), Color(0xCC000000))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_hero_label),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
                        color = Color(0xFFD0D0D0)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_hero_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.home_hero_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC8C8C8),
                        maxLines = 2
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        // Recently Played / Continue Listening
        if (history.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.home_recently_played))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val tracks = history.distinctBy { it.trackId }.take(10).map { it.toTrack() }
                    items(tracks, key = { "hist_${it.id}" }) { track ->
                        SquareTrackCard(
                            track = track,
                            onClick = { onPlayTrack(track, tracks) }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        // Your Playlists
        if (playlists.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.home_your_playlists))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        Surface(
                            modifier = Modifier
                                .width(156.dp)
                                .clickable { onOpenPlaylist(pl) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LibraryMusic,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${pl.trackCount} tracks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        // Offline Collection
        if (offlineTracks.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(R.string.home_offline_collection),
                    actionLabel = stringResource(R.string.library_downloads),
                    onAction = onOpenDownloads
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(offlineTracks.take(10), key = { "off_${it.id}" }) { track ->
                        SquareTrackCard(track = track, onClick = { onPlayTrack(track, offlineTracks) })
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        // Trending Artists
        if (artists.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.home_trending_artists))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(artists, key = { it.id }) { artist ->
                        Column(
                            modifier = Modifier
                                .width(78.dp)
                                .clickable { onOpenArtist(artist) },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            TrackArtwork(
                                artworkUrl = artist.avatarUrl,
                                contentDescription = artist.name,
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = artist.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Curated YouTube Music Spotify-style Discovery Shelves
        extraShelves.forEach { (shelfTitle, shelfTracks) ->
            if (shelfTracks.isNotEmpty()) {
                item(key = "ytm_shelf_$shelfTitle") {
                    SectionHeader(title = shelfTitle)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(shelfTracks, key = { "sh_${shelfTitle}_${it.id}" }) { track ->
                            SquareTrackCard(track = track, onClick = { onPlayTrack(track, shelfTracks) })
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                }
            }
        }

        // New Releases
        if (newReleases.isNotEmpty()) {
            item {
                SectionHeader(title = stringResource(R.string.home_new_releases))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(newReleases, key = { "new_${it.id}" }) { track ->
                        SquareTrackCard(track = track, onClick = { onPlayTrack(track, newReleases) })
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Popular & Trending Track List
        item {
            SectionHeader(title = stringResource(R.string.home_trending))
        }

        when (trendingState) {
            is UiState.Loading -> {
                item { SkeletonTrackList(6) }
            }
            is UiState.Error -> {
                item {
                    EmptyStatePanel(
                        icon = Icons.Outlined.MusicNote,
                        message = trendingState.message,
                        actionLabel = stringResource(R.string.home_retry),
                        onAction = onRetry
                    )
                }
            }
            is UiState.Success -> {
                val list = trendingState.data
                if (list.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            icon = Icons.Outlined.MusicNote,
                            message = stringResource(R.string.home_empty_catalog),
                            actionLabel = stringResource(R.string.home_import_local),
                            onAction = onImportLocal
                        )
                    }
                } else {
                    items(list, key = { it.id }) { track ->
                        TrackRowItem(
                            track = track,
                            isPlaying = track.id == currentTrackId,
                            isLiked = track.id in likedIds,
                            onClick = { onPlayTrack(track, list) },
                            onToggleLike = { onToggleLike(track) },
                            onMoreClick = { onTrackMore(track) }
                        )
                    }
                }
            }
        }

        // Your Favorites Preview
        if (likedSongs.isNotEmpty()) {
            item {
                Spacer(Modifier.height(20.dp))
                SectionHeader(title = stringResource(R.string.home_favorites))
            }
            val favTracks = likedSongs.take(5).map { it.toTrack() }
            items(favTracks, key = { "fav_${it.id}" }) { track ->
                TrackRowItem(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    isLiked = true,
                    onClick = { onPlayTrack(track, favTracks) },
                    onToggleLike = { onToggleLike(track) },
                    onMoreClick = { onTrackMore(track) }
                )
            }
        }
    }
}

@Composable
private fun SquareTrackCard(track: Track, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
    ) {
        TrackArtwork(
            artworkUrl = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier
                .size(136.dp)
                .clip(RoundedCornerShape(16.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = track.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
