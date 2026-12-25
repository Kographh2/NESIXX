package com.example.service

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import com.example.domain.EqualizerBandInfo
import com.example.domain.EqualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerHardwareState(
    val supported: Boolean = false,
    val audioSessionId: Int = 0,
    val bands: List<EqualizerBandInfo> = emptyList(),
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val statusMessage: String = ""
)

/**
 * Genuine Android AudioEffect controller attached to ExoPlayer's audioSessionId.
 * Every slider mutates real hardware DSP band levels, BassBoost, and Virtualizer.
 */
class AudioEffectsController {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var currentSessionId: Int = 0

    private val _hardwareState = MutableStateFlow(EqualizerHardwareState())
    val hardwareState: StateFlow<EqualizerHardwareState> = _hardwareState.asStateFlow()

    val presets: Map<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Acoustic" to listOf(0.3f, 0.2f, 0f, 0.3f, 0.4f),
        "Classical" to listOf(0.4f, 0.2f, -0.1f, 0.2f, 0.4f),
        "Jazz" to listOf(0.3f, 0.1f, 0.2f, 0.1f, 0.3f),
        "Pop" to listOf(-0.1f, 0.2f, 0.4f, 0.2f, -0.1f),
        "Rock" to listOf(0.4f, 0.2f, -0.1f, 0.3f, 0.4f),
        "Electronic" to listOf(0.5f, 0.3f, 0f, 0.2f, 0.5f),
        "Vocal" to listOf(-0.2f, 0.1f, 0.5f, 0.3f, 0f),
        "Bass Boost" to listOf(0.8f, 0.5f, 0.1f, 0f, 0f),
        "Custom" to listOf(0f, 0f, 0f, 0f, 0f)
    )

    fun attachToSession(sessionId: Int, settings: EqualizerSettings) {
        if (sessionId <= 0) return
        if (sessionId == currentSessionId && equalizer != null) {
            applySettings(settings)
            return
        }
        release()
        currentSessionId = sessionId
        try {
            val eq = Equalizer(0, sessionId)
            equalizer = eq
            bassBoost = try { BassBoost(0, sessionId) } catch (_: Exception) { null }
            virtualizer = try { Virtualizer(0, sessionId) } catch (_: Exception) { null }
            applySettings(settings)
            publishState(eq)
        } catch (e: Exception) {
            _hardwareState.value = EqualizerHardwareState(
                supported = false,
                audioSessionId = sessionId,
                statusMessage = e.localizedMessage ?: "Audio effects unavailable on this device"
            )
        }
    }

    fun applySettings(settings: EqualizerSettings) {
        val eq = equalizer ?: return
        try {
            eq.enabled = settings.enabled
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val bandCount = eq.numberOfBands.toInt()
            for (i in 0 until bandCount) {
                val target = settings.bandLevelsMb.getOrNull(i)?.coerceIn(minMb, maxMb) ?: 0
                eq.setBandLevel(i.toShort(), target.toShort())
            }
            bassBoost?.let { bb ->
                bb.enabled = settings.enabled && bb.strengthSupported
                if (bb.strengthSupported) {
                    bb.setStrength(settings.bassBoostStrength.coerceIn(0, 1000).toShort())
                }
            }
            virtualizer?.let { vz ->
                vz.enabled = settings.enabled && vz.strengthSupported
                if (vz.strengthSupported) {
                    vz.setStrength(settings.virtualizerStrength.coerceIn(0, 1000).toShort())
                }
            }
            publishState(eq)
        } catch (_: Exception) { }
    }

    fun computePresetBandLevels(presetName: String): List<Int> {
        val eq = equalizer ?: return emptyList()
        val range = eq.bandLevelRange
        val maxMb = range[1].toInt()
        val bandCount = eq.numberOfBands.toInt()
        val profile = presets[presetName] ?: listOf(0f, 0f, 0f, 0f, 0f)
        return (0 until bandCount).map { idx ->
            val ratio = profile.getOrElse(idx * profile.size / bandCount.coerceAtLeast(1)) { 0f }
            (ratio * maxMb).toInt()
        }
    }

    private fun publishState(eq: Equalizer) {
        val range = eq.bandLevelRange
        val minMb = range[0].toInt()
        val maxMb = range[1].toInt()
        val bands = (0 until eq.numberOfBands.toInt()).map { i ->
            EqualizerBandInfo(
                index = i,
                centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                minMb = minMb,
                maxMb = maxMb,
                currentMb = eq.getBandLevel(i.toShort()).toInt()
            )
        }
        _hardwareState.value = EqualizerHardwareState(
            supported = true,
            audioSessionId = currentSessionId,
            bands = bands,
            bassBoostSupported = bassBoost?.strengthSupported == true,
            virtualizerSupported = virtualizer?.strengthSupported == true,
            statusMessage = "Active (Session #$currentSessionId)"
        )
    }

    fun release() {
        try { equalizer?.release() } catch (_: Exception) { }
        try { bassBoost?.release() } catch (_: Exception) { }
        try { virtualizer?.release() } catch (_: Exception) { }
        equalizer = null
        bassBoost = null
        virtualizer = null
        currentSessionId = 0
    }
}
