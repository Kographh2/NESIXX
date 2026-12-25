package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ArtistSummary
import com.example.domain.SavedTrack
import com.example.domain.Track
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SectionHeader
import com.example.ui.components.SkeletonTrackList
import com.example.ui.components.TrackArtwork
import com.example.ui.components.TrackRowItem

@Composable
fun ArtistAlbumDetailScreen(
    artist: ArtistSummary,
    localMatches: List<Track>,
    likedSongs: List<SavedTrack>,
    currentTrackId: String?,
    onBack: () -> Unit,
    onLoadArtistTracks: suspend (String) -> List<Track>,
    onPlayTrack: (Track, List<Track>?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit
) {
    BackHandler(onBack = onBack)
    var remoteTracks by remember(artist.id) { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember(artist.id) { mutableStateOf(true) }

    LaunchedEffect(artist.name) {
        loading = true
        remoteTracks = try {
            onLoadArtistTracks(artist.name)
        } catch (_: Exception) {
            emptyList()
        }
        loading = false
    }

    val tracks = remember(localMatches, remoteTracks, artist.name) {
        (localMatches + remoteTracks)
            .filter { it.artist.contains(artist.name, ignoreCase = true) || remoteTracks.contains(it) }
            .distinctBy { it.id }
    }
    val likedIds = remember(likedSongs) { likedSongs.map { it.trackId.ifBlank { it.id } }.toSet() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("artist_back")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(124.dp)
                ) {
                    TrackArtwork(
                        artworkUrl = artist.avatarUrl,
                        contentDescription = artist.name,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Artist · ${tracks.size} tracks",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { tracks.firstOrNull()?.let { onPlayTrack(it, tracks) } },
                    enabled = tracks.isNotEmpty(),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth(0.7f)
                        .height(48.dp)
                        .testTag("artist_play_all")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Play All")
                }
                Spacer(Modifier.height(22.dp))
            }
            SectionHeader(title = "Tracks")
        }

        if (loading && tracks.isEmpty()) {
            item { SkeletonTrackList(count = 5) }
        } else if (tracks.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.MusicNote,
                    message = "No tracks found for ${artist.name}."
                )
            }
        } else {
            items(tracks, key = { "art_${it.id}" }) { track ->
                TrackRowItem(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    isLiked = likedIds.contains(track.id),
                    onClick = { onPlayTrack(track, tracks) },
                    onToggleLike = { onToggleLike(track) },
                    onMoreClick = { onTrackMore(track) }
                )
            }
        }
    }
}
