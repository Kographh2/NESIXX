package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.LyricsAlignment
import com.example.domain.LyricsData
import com.example.domain.LyricsDisplaySettings
import com.example.domain.PlaybackSnapshot
import com.example.domain.Track
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.QualityBadge
import com.example.ui.components.YouTubeEmbedPlayer

@Composable
fun LyricsScreen(
    playback: PlaybackSnapshot,
    lyrics: LyricsData?,
    isLoading: Boolean,
    settings: LyricsDisplaySettings,
    onDismiss: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onUpdateSettings: (LyricsDisplaySettings) -> Unit,
    onImportLrc: () -> Unit,
    onOpenManualSearch: () -> Unit,
    metadataTrack: Track? = null
) {
    BackHandler(onBack = onDismiss)
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var showCustomize by remember { mutableStateOf(false) }
    val displayTrack = metadataTrack ?: playback.currentTrack

    val textAlign = when (settings.alignment) {
        LyricsAlignment.LEFT -> TextAlign.Start
        LyricsAlignment.CENTER -> TextAlign.Center
        LyricsAlignment.RIGHT -> TextAlign.End
    }

    LaunchedEffect(playback.currentLyricIndex) {
        if (playback.currentLyricIndex >= 0 && lyrics != null && playback.currentLyricIndex in lyrics.lines.indices) {
            listState.animateScrollToItem((playback.currentLyricIndex - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = stringResource(R.string.cd_back), modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayTrack?.title ?: stringResource(R.string.player_lyrics),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = displayTrack?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (lyrics != null) {
                        Spacer(Modifier.width(8.dp))
                        QualityBadge(
                            label = if (lyrics.synced) stringResource(R.string.lyrics_synced_badge)
                            else stringResource(R.string.lyrics_plain_badge)
                        )
                    }
                }
            }
            if (metadataTrack != null && com.example.domain.model.isYtMusicMetadataSource(metadataTrack.sourceProvider)) {
                IconButton(
                    onClick = {
                        val intent = Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://music.youtube.com/watch?v=${metadataTrack.id}")
                        )
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) { }
                    }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = "Buka di YouTube Music"
                    )
                }
            }
            IconButton(onClick = onImportLrc) {
                Icon(Icons.Outlined.FileOpen, contentDescription = stringResource(R.string.lyrics_import_lrc))
            }
            IconButton(onClick = { showCustomize = true }) {
                Icon(Icons.Outlined.Tune, contentDescription = "Customize")
            }
        }

        if (metadataTrack != null && com.example.domain.model.isYtMusicMetadataSource(metadataTrack.sourceProvider)) {
            YouTubeEmbedPlayer(
                videoId = metadataTrack.id,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                onOpenExternal = {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://music.youtube.com/watch?v=${metadataTrack.id}")
                    )
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) { }
                }
            )
        }

        // Main Karaoke Lyrics Content
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                lyrics == null || lyrics.lines.isEmpty() -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        EmptyStatePanel(
                            icon = Icons.Outlined.Lyrics,
                            message = stringResource(R.string.lyrics_not_available),
                            actionLabel = stringResource(R.string.lyrics_search_manual),
                            onAction = onOpenManualSearch
                        )
                        OutlinedButton(onClick = onImportLrc, shape = RoundedCornerShape(50)) {
                            Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.lyrics_import_lrc))
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (!lyrics.synced) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Plain lyrics — timestamps not provided. Import a .LRC file to enable karaoke sync.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                        itemsIndexed(lyrics.lines) { idx, line ->
                            val isActive = lyrics.synced && idx == playback.currentLyricIndex
                            val isPast = lyrics.synced && idx < playback.currentLyricIndex
                            val targetColor = when {
                                !lyrics.synced -> MaterialTheme.colorScheme.onBackground
                                isActive -> MaterialTheme.colorScheme.onBackground
                                isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            }
                            val color by animateColorAsState(targetColor, label = "lyric_color")
                            val scale by animateFloatAsState(
                                targetValue = if (isActive && settings.karaokeMode) 1.04f else 1.0f,
                                animationSpec = spring(dampingRatio = 0.8f),
                                label = "lyric_scale"
                            )

                            Text(
                                text = line.text,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = settings.fontSizeSp.sp,
                                    lineHeight = (settings.fontSizeSp * 1.32f).sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = color,
                                textAlign = textAlign,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .scale(scale)
                                    .clickable(enabled = lyrics.synced) {
                                        onSeekToMs((line.timestampMs - settings.offsetMs).coerceAtLeast(0L))
                                    }
                            )
                        }
                    }
                }
            }
        }

        // Bottom Sync Offset & Manual Controls Strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline),
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${stringResource(R.string.lyrics_offset)}: ${settings.offsetMs}ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(onClick = { onUpdateSettings(settings.copy(offsetMs = (settings.offsetMs - 250L).coerceAtLeast(-5000L))) }) {
                        Icon(Icons.Outlined.Remove, contentDescription = "-250ms")
                    }
                    IconButton(onClick = { onUpdateSettings(settings.copy(offsetMs = (settings.offsetMs + 250L).coerceAtMost(5000L))) }) {
                        Icon(Icons.Outlined.Add, contentDescription = "+250ms")
                    }
                }
                IconButton(onClick = onOpenManualSearch) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.lyrics_search_manual))
                }
            }
        }
    }

    if (showCustomize) {
        AlertDialog(
            onDismissRequest = { showCustomize = false },
            title = { Text("Lyrics Display") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Font Size: ${settings.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = settings.fontSizeSp,
                        onValueChange = { onUpdateSettings(settings.copy(fontSizeSp = it)) },
                        valueRange = 18f..34f
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LyricsAlignment.entries.forEach { a ->
                            FilterChip(
                                selected = settings.alignment == a,
                                onClick = { onUpdateSettings(settings.copy(alignment = a)) },
                                label = { Text(a.name.lowercase().replaceFirstChar(Char::uppercase)) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.lyrics_karaoke_mode))
                        Switch(
                            checked = settings.karaokeMode,
                            onCheckedChange = { onUpdateSettings(settings.copy(karaokeMode = it)) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCustomize = false }) { Text("Done") }
            }
        )
    }
}
