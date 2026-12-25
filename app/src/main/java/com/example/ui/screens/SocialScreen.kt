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
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.ListeningRoomDoc
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.QualityBadge
import com.example.ui.components.SectionHeader

@Composable
fun SocialScreen(
    rooms: List<ListeningRoomDoc>,
    currentUserId: String,
    onCreateRoom: (String, String) -> Unit,
    onJoinRoom: (String) -> Unit,
    onOpenRoom: (String) -> Unit,
    bottomPadding: Dp
) {
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 12.dp, bottom = bottomPadding)
    ) {
        item {
            Text(
                text = stringResource(R.string.social_title),
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            )
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showCreate = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("social_create_room")
                ) {
                    Icon(Icons.Outlined.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.social_create_room))
                }
                OutlinedButton(
                    onClick = { showJoin = true },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("social_join_room")
                ) {
                    Icon(Icons.Outlined.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.social_join_room))
                }
            }
            Spacer(Modifier.height(20.dp))
            SectionHeader(title = stringResource(R.string.social_active_rooms))
        }

        if (rooms.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.Groups,
                    message = stringResource(R.string.social_no_rooms)
                )
            }
        } else {
            items(rooms, key = { it.roomCode.ifBlank { it.id } }) { room ->
                val isHost = room.hostId == currentUserId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp)
                        .clickable { onOpenRoom(room.roomCode.ifBlank { room.id }) },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = room.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            QualityBadge(
                                label = if (room.status == "closed") "CLOSED"
                                else if (isHost) stringResource(R.string.social_host_badge)
                                else stringResource(R.string.social_guest_badge)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Code: ${room.roomCode} · ${room.memberUids.size} listeners",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (room.currentTrackTitle.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Now: ${room.currentTrackTitle} — ${room.currentTrackArtist}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var privacy by remember { mutableStateOf("open") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(stringResource(R.string.social_create_room)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 80) name = it },
                        label = { Text(stringResource(R.string.social_room_name)) },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = privacy == "open", onClick = { privacy = "open" }, label = { Text("Open") })
                        FilterChip(selected = privacy == "invite", onClick = { privacy = "invite" }, label = { Text("Invite Only") })
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateRoom(name.ifBlank { "NESIX Session" }, privacy)
                        showCreate = false
                    },
                    shape = RoundedCornerShape(50)
                ) { Text(stringResource(R.string.playlist_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) { Text(stringResource(R.string.playlist_cancel)) }
            }
        )
    }

    if (showJoin) {
        var code by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showJoin = false },
            title = { Text(stringResource(R.string.social_join_room)) },
            text = {
                OutlinedTextField(
                    value = code,
                    onValueChange = { if (it.length <= 12) code = it.uppercase() },
                    label = { Text(stringResource(R.string.social_room_code)) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onJoinRoom(code.trim())
                        showJoin = false
                    },
                    enabled = code.trim().length >= 4,
                    shape = RoundedCornerShape(50)
                ) { Text(stringResource(R.string.social_join_room)) }
            },
            dismissButton = {
                TextButton(onClick = { showJoin = false }) { Text(stringResource(R.string.playlist_cancel)) }
            }
        )
    }
}
