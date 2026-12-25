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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Nightlight
import androidx.compose.material.icons.outlined.Radio
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.SavedTrack
import com.example.domain.Track
import com.example.domain.UiState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.SkeletonTrackList
import com.example.ui.components.TrackRowItem
import kotlinx.coroutines.delay

private data class BrowseCategory(
    val title: String,
    val query: String,
    val icon: ImageVector,
    val startShade: Color,
    val endShade: Color
)

/**
 * Spotify-inspired music-only search screen styled in NESIX's signature monochrome palette.
 * Contains no Lyrics tab, no provider filter chips, and no 30-second preview options.
 */
@Composable
fun SearchScreen(
    searchResults: UiState<List<Track>>,
    recentSearches: List<String>,
    likedSongs: List<SavedTrack>,
    currentTrackId: String?,
    onSearchMusic: (String) -> Unit,
    onClearRecent: () -> Unit,
    onPlayTrack: (Track, List<Track>?) -> Unit,
    onToggleLike: (Track) -> Unit,
    onTrackMore: (Track) -> Unit,
    bottomPadding: Dp
) {
    var query by remember { mutableStateOf("") }
    val likedIds = remember(likedSongs) {
        likedSongs.map { it.trackId.ifBlank { it.id } }.toSet()
    }

    val browseCategories = remember {
        listOf(
            BrowseCategory("Viral Hits", "viral hits", Icons.AutoMirrored.Outlined.TrendingUp, Color(0xFF2B2B2B), Color(0xFF161616)),
            BrowseCategory("Pop", "pop hits", Icons.Outlined.MusicNote, Color(0xFF333333), Color(0xFF191919)),
            BrowseCategory("Hip-Hop", "hip hop", Icons.Outlined.GraphicEq, Color(0xFF262626), Color(0xFF141414)),
            BrowseCategory("Electronic", "electronic", Icons.Outlined.Bolt, Color(0xFF383838), Color(0xFF1C1C1C)),
            BrowseCategory("Chill & Lo-Fi", "lofi chill", Icons.Outlined.Headphones, Color(0xFF2D2D2D), Color(0xFF151515)),
            BrowseCategory("Indie", "indie music", Icons.Outlined.Album, Color(0xFF303030), Color(0xFF171717)),
            BrowseCategory("Late Night", "late night vibe", Icons.Outlined.Nightlight, Color(0xFF242424), Color(0xFF111111)),
            BrowseCategory("R&B & Soul", "rnb soul", Icons.Outlined.Radio, Color(0xFF353535), Color(0xFF1A1A1A)),
            BrowseCategory("Rock", "rock music", Icons.Outlined.Equalizer, Color(0xFF292929), Color(0xFF141414)),
            BrowseCategory("Acoustic", "acoustic", Icons.Outlined.MusicNote, Color(0xFF323232), Color(0xFF181818))
        )
    }

    // Debounce keystrokes before querying music catalog
    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            onSearchMusic("")
            return@LaunchedEffect
        }
        if (trimmed.length < 2) return@LaunchedEffect
        delay(380L)
        onSearchMusic(trimmed)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = 18.dp)
    ) {
        Text(
            text = stringResource(R.string.search_title),
            style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(14.dp))

        // Prominent Spotify-style search bar
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    text = stringResource(R.string.search_placeholder),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = stringResource(R.string.search_title),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = {
                        query = ""
                        onSearchMusic("")
                    }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.search_clear),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedBorderColor = MaterialTheme.colorScheme.onBackground,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                if (query.isNotBlank()) onSearchMusic(query.trim())
            }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .testTag("search_input")
        )

        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomPadding)
        ) {
            if (query.isBlank()) {
                // Recent searches
                if (recentSearches.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.search_recent),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.search_clear),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clickable(onClick = onClearRecent)
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(recentSearches) { item ->
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.clickable {
                                        query = item
                                        onSearchMusic(item)
                                    }
                                ) {
                                    Text(
                                        text = item,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }

                // Spotify-style Browse All 2-column grid
                item {
                    Text(
                        text = stringResource(R.string.search_browse_all),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }

                val rows = browseCategories.chunked(2)
                items(rows) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { cat ->
                            BrowseCategoryTile(
                                category = cat,
                                onClick = {
                                    query = cat.title
                                    onSearchMusic(cat.query)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // Unified music-only search results
                when (searchResults) {
                    is UiState.Loading -> item { SkeletonTrackList(6) }
                    is UiState.Error -> item {
                        EmptyStatePanel(
                            icon = Icons.Outlined.MusicNote,
                            message = searchResults.message
                        )
                    }
                    is UiState.Success -> {
                        val list = searchResults.data
                        if (list.isEmpty()) {
                            item {
                                EmptyStatePanel(
                                    icon = Icons.Outlined.Search,
                                    message = stringResource(R.string.search_no_results)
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
            }
        }
    }
}

@Composable
private fun BrowseCategoryTile(
    category: BrowseCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("browse_cat_${category.query.replace(' ', '_')}"),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        color = Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(category.startShade, category.endShade)
                    )
                )
                .padding(14.dp)
        ) {
            Text(
                text = category.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(end = 28.dp)
            )
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier
                    .size(34.dp)
                    .align(Alignment.BottomEnd)
            )
        }
    }
}
