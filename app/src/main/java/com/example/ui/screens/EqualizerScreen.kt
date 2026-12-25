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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.EqualizerSettings
import com.example.service.EqualizerHardwareState

@Composable
fun EqualizerScreen(
    settings: EqualizerSettings,
    hardware: EqualizerHardwareState,
    presets: List<String>,
    onBack: () -> Unit,
    onUpdateSettings: (EqualizerSettings) -> Unit,
    onSelectPreset: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                    Text(stringResource(R.string.eq_title), style = MaterialTheme.typography.headlineMedium)
                }
                TextButton(onClick = { onSelectPreset("Flat") }) {
                    Text(stringResource(R.string.eq_reset))
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(0.7.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.eq_enabled), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (hardware.supported) hardware.statusMessage else stringResource(R.string.eq_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.enabled,
                        onCheckedChange = { onUpdateSettings(settings.copy(enabled = it)) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(presets) { name ->
                    FilterChip(
                        selected = settings.presetName == name,
                        onClick = { onSelectPreset(name) },
                        label = { Text(name) }
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
        }

        // Hardware Equalizer Bands
        if (hardware.supported && hardware.bands.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    hardware.bands.forEach { band ->
                        val freqLabel = if (band.centerFreqHz >= 1000) "${band.centerFreqHz / 1000} kHz" else "${band.centerFreqHz} Hz"
                        val currentMb = settings.bandLevelsMb.getOrNull(band.index) ?: band.currentMb
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(freqLabel, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Text("${currentMb / 100} dB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Slider(
                            value = currentMb.toFloat(),
                            onValueChange = { value ->
                                val mutable = (0 until hardware.bands.size).map { idx ->
                                    if (idx == band.index) value.toInt()
                                    else settings.bandLevelsMb.getOrNull(idx) ?: hardware.bands[idx].currentMb
                                }
                                onUpdateSettings(settings.copy(presetName = "Custom", bandLevelsMb = mutable))
                            },
                            valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                            enabled = settings.enabled
                        )
                    }
                }
            }
        }

        // Bass Boost & Virtualizer
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(
                    text = "${stringResource(R.string.eq_bass_boost)}: ${settings.bassBoostStrength / 10}%",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.bassBoostStrength.toFloat(),
                    onValueChange = { onUpdateSettings(settings.copy(bassBoostStrength = it.toInt())) },
                    valueRange = 0f..1000f,
                    enabled = settings.enabled
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "${stringResource(R.string.eq_virtualizer)}: ${settings.virtualizerStrength / 10}%",
                    style = MaterialTheme.typography.titleSmall
                )
                Slider(
                    value = settings.virtualizerStrength.toFloat(),
                    onValueChange = { onUpdateSettings(settings.copy(virtualizerStrength = it.toInt())) },
                    valueRange = 0f..1000f,
                    enabled = settings.enabled
                )
            }
        }
    }
}
