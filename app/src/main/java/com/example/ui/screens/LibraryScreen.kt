package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.formatDurationMs
import com.example.domain.HistoryEntry
import com.example.domain.PlaylistDoc
import com.example.domain.SavedTrack
import com.example.domain.Track
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.TrackRowItem

@Composable
fun LibraryScreen(
    playlists: List<PlaylistDoc>,
    likedSongs: List<SavedTrack>,
    history: List<HistoryEntry>,
    localImports: List<Track>,
    downloadsCount: Int,
    currentTrackId: String?,
    onCreatePlaylist: (String, String, String) -> Unit,
    onOpenPlaylist: (PlaylistDoc) -> Unit,
    onOpenDownloads: () -> Unit,
    onImportLocal: () -> Unit,
    onPlayTrack: (Track, List<Track>?) -> Unit,
    onToggleLike: (Track) -> Unit,
    bottomPadding: Dp
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var searchFilter by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf("recent") }

    val filteredPlaylists = remember(playlists, searchFilter, sortMode) {
        val base = if (searchFilter.isBlank()) playlists
        else playlists.filter { it.name.contains(searchFilter, ignoreCase = true) }
        when (sortMode) {
            "name" -> base.sortedBy { it.name.lowercase() }
            "favorites" -> base.sortedByDescending { it.favorite }
            else -> base
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.library_title),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row {
                    IconButton(onClick = onImportLocal, modifier = Modifier.testTag("lib_import_local")) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = stringResource(R.string.library_local_files))
                    }
                    IconButton(onClick = { showCreateDialog = true }, modifier = Modifier.testTag("lib_new_playlist")) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.library_create_playlist))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        // Quick Library Cards
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LibraryStatCard(
                    icon = Icons.Filled.Favorite,
                    title = stringResource(R.string.library_liked_songs),
                    subtitle = "${likedSongs.size} tracks",
                    onClick = {
                        val tracks = likedSongs.map { it.toTrack() }
                        tracks.firstOrNull()?.let { onPlayTrack(it, tracks) }
                    },
                    modifier = Modifier.weight(1f)
                )
                LibraryStatCard(
                    icon = Icons.Outlined.DownloadDone,
                    title = stringResource(R.string.library_downloads),
                    subtitle = "$downloadsCount offline",
                    onClick = onOpenDownloads,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // Local Imported Audio Files
        if (localImports.isNotEmpty()) {
            item {
                SectionHeader(
                    title = stringResource(R.string.library_local_files),
                    actionLabel = "+ Add",
                    onAction = onImportLocal
                )
            }
            items(localImports.take(5), key = { "loc_${it.id}" }) { track ->
                TrackRowItem(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    isLiked = likedSongs.any { it.trackId == track.id },
                    onClick = { onPlayTrack(track, localImports) },
                    onToggleLike = { onToggleLike(track) }
                )
            }
            item { Spacer(Modifier.height(16.dp)) }
        }

        // Independent NESIX Playlists
        item {
            SectionHeader(
                title = stringResource(R.string.library_playlists),
                actionLabel = stringResource(R.string.library_create_playlist),
                onAction = { showCreateDialog = true }
            )
            OutlinedTextField(
                value = searchFilter,
                onValueChange = { searchFilter = it },
                placeholder = { Text("Filter playlists…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            )
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("recent" to "Recent", "name" to "A–Z", "favorites" to "Starred").forEach { (key, label) ->
                    FilterChip(
                        selected = sortMode == key,
                        onClick = { sortMode = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        if (filteredPlaylists.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.QueueMusic,
                    message = stringResource(R.string.library_empty_playlists),
                    actionLabel = stringResource(R.string.library_create_playlist),
                    onAction = { showCreateDialog = true }
                )
            }
        } else {
            items(filteredPlaylists, key = { it.id }) { pl ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 5.dp)
                        .clickable { onOpenPlaylist(pl) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LibraryMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pl.trackCount} tracks · ${formatDurationMs(pl.totalDurationMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        QualityBadge(label = pl.visibility)
                    }
                }
            }
        }

        // Play History Preview
        if (history.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                SectionHeader(title = stringResource(R.string.library_history))
            }
            val histTracks = history.take(6).map { it.toTrack() }
            items(histTracks, key = { "libh_${it.id}_${it.hashCode()}" }) { track ->
                TrackRowItem(
                    track = track,
                    isPlaying = track.id == currentTrackId,
                    isLiked = likedSongs.any { it.trackId == track.id },
                    onClick = { onPlayTrack(track, histTracks) },
                    onToggleLike = { onToggleLike(track) }
                )
            }
        }
    }

    if (showCreateDialog) {
        PlaylistEditorDialog(
            title = stringResource(R.string.library_create_playlist),
            confirmText = stringResource(R.string.playlist_create),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, desc, vis ->
                onCreatePlaylist(name, desc, vis)
                showCreateDialog = false
            }
        )
    }
}

@Composable
private fun LibraryStatCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PlaylistEditorDialog(
    title: String,
    confirmText: String,
    initialName: String = "",
    initialDesc: String = "",
    initialVisibility: String = "private",
    onDismiss: () -> Unit,
    onConfirm: (String, String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var desc by remember { mutableStateOf(initialDesc) }
    var visibility by remember { mutableStateOf(initialVisibility) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 100) name = it },
                    label = { Text(stringResource(R.string.playlist_name)) },
                    singleLine = true
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { if (it.length <= 500) desc = it },
                    label = { Text(stringResource(R.string.playlist_description)) },
                    maxLines = 3
                )
                Text(
                    text = stringResource(R.string.playlist_visibility),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "private" to R.string.playlist_private,
                        "public" to R.string.playlist_public,
                        "collaborative" to R.string.playlist_collaborative
                    ).forEach { (key, res) ->
                        FilterChip(
                            selected = visibility == key,
                            onClick = { visibility = key },
                            label = { Text(stringResource(res)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.ifBlank { "Untitled Playlist" }, desc, visibility) },
                shape = RoundedCornerShape(50)
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.playlist_cancel))
            }
        }
    )
}
