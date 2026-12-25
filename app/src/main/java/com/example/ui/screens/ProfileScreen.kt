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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.UserProfile
import com.example.ui.components.TrackArtwork

@Composable
fun ProfileScreen(
    profile: UserProfile?,
    fallbackEmail: String,
    playlistCount: Int,
    likedCount: Int,
    onEditProfile: (String, String, String, Boolean) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenLyrics: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    bottomPadding: Dp
) {
    var showEdit by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding)
    ) {
        item {
            Text(
                text = stringResource(R.string.profile_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
            Spacer(Modifier.height(10.dp))

            // Profile Identity Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArtwork(
                            artworkUrl = profile?.photoUrl.orEmpty(),
                            contentDescription = profile?.displayName ?: "Avatar",
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = profile?.displayName?.ifBlank { "NESIX Listener" } ?: "NESIX Listener",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "@${profile?.username?.ifBlank { "listener" } ?: "listener"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = profile?.email?.ifBlank { fallbackEmail } ?: fallbackEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                        IconButton(onClick = { showEdit = true }) {
                            Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.profile_edit))
                        }
                    }
                    if (!profile?.bio.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = profile!!.bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column {
                            Text("$playlistCount", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                            Text("Playlists", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column {
                            Text("$likedCount", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                            Text("Liked", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // Listening Status Privacy Toggle
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.profile_share_status),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Switch(
                        checked = profile?.shareListeningStatus ?: true,
                        onCheckedChange = { checked ->
                            onEditProfile(
                                profile?.displayName ?: "NESIX Listener",
                                profile?.username ?: "listener",
                                profile?.bio.orEmpty(),
                                checked
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        // Settings & Tools Menu
        item {
            ProfileMenuRow(Icons.Outlined.Equalizer, stringResource(R.string.player_equalizer), onOpenEqualizer, "profile_eq")
            ProfileMenuRow(Icons.Outlined.Lyrics, stringResource(R.string.player_lockscreen_lyrics), onOpenSettings, "profile_lockscreen_lyrics")
            ProfileMenuRow(Icons.Outlined.DownloadDone, stringResource(R.string.library_downloads), onOpenDownloads, "profile_downloads")
            ProfileMenuRow(Icons.Outlined.Settings, stringResource(R.string.settings_title), onOpenSettings, "profile_settings")
            ProfileMenuRow(Icons.Outlined.Feedback, stringResource(R.string.feedback_title), onOpenFeedback, "profile_feedback")
            ProfileMenuRow(Icons.Outlined.Info, stringResource(R.string.settings_about), { showAbout = true }, "profile_about")
            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.auth_sign_out))
                }
                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .height(48.dp)
                ) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.auth_delete_account), modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    if (showEdit) {
        var name by remember { mutableStateOf(profile?.displayName.orEmpty()) }
        var user by remember { mutableStateOf(profile?.username.orEmpty()) }
        var bio by remember { mutableStateOf(profile?.bio.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEdit = false },
            title = { Text(stringResource(R.string.profile_edit)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { if (it.length <= 80) name = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(value = user, onValueChange = { if (it.length <= 40) user = it }, label = { Text("Username") }, singleLine = true)
                    OutlinedTextField(value = bio, onValueChange = { if (it.length <= 240) bio = it }, label = { Text("Bio") }, maxLines = 3)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditProfile(name, user, bio, profile?.shareListeningStatus ?: true)
                        showEdit = false
                    },
                    shape = RoundedCornerShape(50)
                ) { Text(stringResource(R.string.playlist_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showEdit = false }) { Text(stringResource(R.string.playlist_cancel)) }
            }
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("NESIX v1.0") },
            text = {
                Text("Music, in your own rhythm.\n\nA minimalist monochrome music platform built natively with Kotlin, Jetpack Compose, Media3 ExoPlayer, real-time synchronized LRCLIB lyrics, hardware AudioEffect DSP, and Cloud Firestore.")
            },
            confirmButton = {
                Button(onClick = { showAbout = false }, shape = RoundedCornerShape(50)) { Text("OK") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.auth_delete_account)) },
            text = { Text("This deletes your NESIX profile and signs you out. Continue?") },
            confirmButton = {
                Button(onClick = { showDeleteConfirm = false; onDeleteAccount() }, shape = RoundedCornerShape(50)) {
                    Text(stringResource(R.string.auth_delete_account))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.playlist_cancel)) }
            }
        )
    }
}

@Composable
private fun ProfileMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
