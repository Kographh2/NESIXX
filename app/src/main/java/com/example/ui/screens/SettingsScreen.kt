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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.BiometricHelper
import com.example.data.prefs.AppPreferences
import com.example.domain.AudioQuality
import com.example.domain.LanguageMode
import com.example.domain.LyricsDisplaySettings
import com.example.domain.NavbarSettings
import com.example.domain.ThemeMode

@Composable
fun SettingsScreen(
    prefs: AppPreferences,
    onBack: () -> Unit,
    onSetTheme: (ThemeMode) -> Unit,
    onSetLanguage: (LanguageMode) -> Unit,
    onUpdateNavbar: (NavbarSettings) -> Unit,
    onSetCrossfade: (Int) -> Unit,
    onSetAudioQuality: (AudioQuality) -> Unit,
    onUpdateLyrics: (LyricsDisplaySettings) -> Unit,
    onSetBiometric: (Boolean) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    var showPinDialog by remember { mutableStateOf(false) }
    var showLegalDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                }
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
            }
        }

        // Appearance: Theme & Language
        item {
            SettingsSectionTitle(stringResource(R.string.settings_appearance))
            SettingsCard {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.SYSTEM to R.string.settings_theme_system,
                        ThemeMode.DARK to R.string.settings_theme_dark,
                        ThemeMode.LIGHT to R.string.settings_theme_light
                    ).forEach { (mode, res) ->
                        FilterChip(selected = prefs.themeMode == mode, onClick = { onSetTheme(mode) }, label = { Text(stringResource(res)) })
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(
                        listOf(
                            LanguageMode.SYSTEM to R.string.settings_lang_system,
                            LanguageMode.EN to R.string.settings_lang_en,
                            LanguageMode.ID to R.string.settings_lang_id
                        )
                    ) { (mode, res) ->
                        FilterChip(selected = prefs.languageMode == mode, onClick = { onSetLanguage(mode) }, label = { Text(stringResource(res)) })
                    }
                }
            }
        }

        // Pill Liquid Glass Navbar Customization
        item {
            SettingsSectionTitle(stringResource(R.string.settings_navbar))
            SettingsCard {
                SettingsToggleRow(stringResource(R.string.settings_navbar_floating), prefs.navbar.floating) {
                    onUpdateNavbar(prefs.navbar.copy(floating = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_navbar_compact), prefs.navbar.compact) {
                    onUpdateNavbar(prefs.navbar.copy(compact = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_navbar_labels), prefs.navbar.showLabels) {
                    onUpdateNavbar(prefs.navbar.copy(showLabels = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_navbar_haptics), prefs.navbar.haptics) {
                    onUpdateNavbar(prefs.navbar.copy(haptics = it))
                }
            }
        }

        // Audio & Crossfade
        item {
            SettingsSectionTitle(stringResource(R.string.settings_audio))
            SettingsCard {
                Text("${stringResource(R.string.settings_crossfade)}: ${if (prefs.crossfadeSeconds == 0) "Off" else "${prefs.crossfadeSeconds}s"}", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0, 2, 4, 6, 8, 10)) { sec ->
                        FilterChip(
                            selected = prefs.crossfadeSeconds == sec,
                            onClick = { onSetCrossfade(sec) },
                            label = { Text(if (sec == 0) "Off" else "${sec}s") }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(stringResource(R.string.settings_audio_quality), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AudioQuality.entries) { q ->
                        FilterChip(selected = prefs.audioQuality == q, onClick = { onSetAudioQuality(q) }, label = { Text(q.label) })
                    }
                }
            }
        }

        // Automatic Lockscreen Lyrics
        item {
            SettingsSectionTitle(stringResource(R.string.settings_lockscreen_lyrics))
            SettingsCard {
                SettingsToggleRow(stringResource(R.string.settings_ls_enable), prefs.lyrics.lockscreenEnabled) {
                    onUpdateLyrics(prefs.lyrics.copy(lockscreenEnabled = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_ls_current), prefs.lyrics.showCurrentLine) {
                    onUpdateLyrics(prefs.lyrics.copy(showCurrentLine = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_ls_next), prefs.lyrics.showNextLine) {
                    onUpdateLyrics(prefs.lyrics.copy(showNextLine = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_ls_track_info), prefs.lyrics.showTrackInfo) {
                    onUpdateLyrics(prefs.lyrics.copy(showTrackInfo = it))
                }
                SettingsToggleRow(stringResource(R.string.settings_ls_hide_privacy), prefs.lyrics.hideOnSecureLockscreen) {
                    onUpdateLyrics(prefs.lyrics.copy(hideOnSecureLockscreen = it))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.settings_ls_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Biometric Security & Legal
        item {
            SettingsSectionTitle(stringResource(R.string.settings_security))
            SettingsCard {
                SettingsToggleRow(stringResource(R.string.settings_biometric_lock), prefs.biometricLockEnabled) {
                    onSetBiometric(it)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { showPinDialog = true }, shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_set_pin))
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { showLegalDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_legal))
                }
            }
        }
    }

    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text(stringResource(R.string.settings_set_pin)) },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
                    label = { Text(stringResource(R.string.auth_enter_pin)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pin.length >= 4) BiometricHelper.savePin(context, pin)
                        showPinDialog = false
                    },
                    enabled = pin.length >= 4,
                    shape = RoundedCornerShape(50)
                ) { Text(stringResource(R.string.playlist_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text(stringResource(R.string.playlist_cancel)) }
            }
        )
    }

    if (showLegalDialog) {
        AlertDialog(
            onDismissRequest = { showLegalDialog = false },
            title = { Text(stringResource(R.string.settings_legal)) },
            text = {
                Text("NESIX Privacy & Terms\n\n• Private profile, playlists, history, and feedback are isolated strictly to your authenticated Google account via Cloud Firestore Security Rules.\n• NESIX does not connect to or import Spotify/YouTube Music playlists.\n• Offline downloads apply only to authorized direct audio streams or your own local files.\n• Telegram bot credentials never ship inside the Android APK.")
            },
            confirmButton = {
                Button(onClick = { showLegalDialog = false }, shape = RoundedCornerShape(50)) { Text("Close") }
            }
        )
    }
}

@Composable
private fun SettingsSectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
