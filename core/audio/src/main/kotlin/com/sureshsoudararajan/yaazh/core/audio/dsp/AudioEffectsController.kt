package com.sureshsoudararajan.yaazh.core.audio.dsp

import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import com.sureshsoudararajan.yaazh.core.model.AudioEffectsState
import com.sureshsoudararajan.yaazh.core.model.DefaultEqualizerPresets
import com.sureshsoudararajan.yaazh.core.model.EqualizerBandInfo
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages hardware/framework Android AudioEffects (Equalizer, BassBoost, Virtualizer,
 * LoudnessEnhancer) bound to ExoPlayer's active audio session ID, plus DSP controls
 * handled by YaazhAudioProcessor. Never claims hardware effects that the device rejects.
 */
@Singleton
class AudioEffectsController @Inject constructor() {

    private var currentSessionId: Int = 0
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var userModifiedEffects: Boolean = false

    private val _state = MutableStateFlow(AudioEffectsState())
    val state: StateFlow<AudioEffectsState> = _state.asStateFlow()

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == currentSessionId) return
        releaseEffects()
        currentSessionId = sessionId

        val descriptors = runCatching { AudioEffect.queryEffects()?.toList().orEmpty() }.getOrDefault(emptyList())
        val eqSupported = descriptors.any { it.type == AudioEffect.EFFECT_TYPE_EQUALIZER }
        val bassSupported = descriptors.any { it.type == AudioEffect.EFFECT_TYPE_BASS_BOOST }
        val virtSupported = descriptors.any { it.type == AudioEffect.EFFECT_TYPE_VIRTUALIZER }
        val loudSupported = descriptors.any { it.type == LOUDNESS_ENHANCER_TYPE_UUID }

        _state.update { prev ->
            val initialBands = if (prev.bands.isNotEmpty()) prev.bands else defaultEqualizerBands()
            prev.copy(
                bandCount = initialBands.size.coerceAtLeast(5),
                bands = initialBands,
                equalizerSupported = eqSupported,
                bassBoostSupported = bassSupported,
                virtualizerSupported = virtSupported,
                loudnessSupported = loudSupported,
            )
        }
        reapplyAllEffects()
    }

    @Synchronized
    fun restorePersistedState(
        equalizerEnabled: Boolean,
        presetName: String,
        bandLevelsMb: List<Int>,
        bassBoostEnabled: Boolean,
        bassBoostStrength: Int,
        virtualizerEnabled: Boolean,
        virtualizerStrength: Int,
        loudnessEnabled: Boolean,
        loudnessGainMb: Int,
    ) {
        if (userModifiedEffects) return
        _state.update { prev ->
            val baseBands = if (prev.bands.isNotEmpty()) prev.bands else defaultEqualizerBands()
            val updatedBands = if (bandLevelsMb.isNotEmpty()) {
                val resampled = DefaultEqualizerPresets.resampleBands(bandLevelsMb, baseBands.size)
                baseBands.mapIndexed { idx, band ->
                    val target = (resampled.getOrNull(idx) ?: band.levelMb)
                        .coerceIn(band.minLevelMb, band.maxLevelMb)
                    band.copy(levelMb = target)
                }
            } else {
                baseBands
            }
            prev.copy(
                equalizerEnabled = equalizerEnabled,
                bandCount = updatedBands.size.coerceAtLeast(5),
                bands = updatedBands,
                activePresetName = presetName.ifBlank { prev.activePresetName },
                bassBoostEnabled = bassBoostEnabled,
                bassBoostStrength = bassBoostStrength.coerceIn(0, 1000),
                virtualizerEnabled = virtualizerEnabled,
                virtualizerStrength = virtualizerStrength.coerceIn(0, 1000),
                loudnessEnabled = loudnessEnabled,
                loudnessGainMb = loudnessGainMb.coerceIn(0, 1500),
            )
        }
        if (currentSessionId > 0) {
            reapplyAllEffects()
        }
    }

    @Synchronized
    fun setEqualizerEnabled(enabled: Boolean) {
        userModifiedEffects = true
        _state.update { it.copy(equalizerEnabled = enabled) }
        if (enabled) {
            ensureEqualizerAttached()
        } else {
            releaseEqualizer()
        }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        userModifiedEffects = true
        val currentBands = _state.value.bands.toMutableList()
        if (bandIndex in currentBands.indices) {
            val band = currentBands[bandIndex]
            val clamped = levelMb.coerceIn(band.minLevelMb, band.maxLevelMb)
            if (_state.value.equalizerEnabled) {
                runCatching { equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort()) }
            }
            currentBands[bandIndex] = band.copy(levelMb = clamped)
            _state.update { it.copy(bands = currentBands, activePresetName = "Custom") }
        }
    }

    @Synchronized
    fun applyPreset(preset: EqualizerPreset) {
        userModifiedEffects = true
        val currentBands = _state.value.bands
        if (currentBands.isNotEmpty()) {
            val resampled = DefaultEqualizerPresets.resampleBands(preset.bandLevelsMb, currentBands.size)
            val updated = currentBands.mapIndexed { idx, band ->
                val target = (resampled.getOrNull(idx) ?: 0).coerceIn(band.minLevelMb, band.maxLevelMb)
                if (_state.value.equalizerEnabled) {
                    runCatching { equalizer?.setBandLevel(idx.toShort(), target.toShort()) }
                }
                band.copy(levelMb = target)
            }
            _state.update { it.copy(bands = updated, activePresetName = preset.name) }
        } else {
            _state.update { it.copy(activePresetName = preset.name) }
        }
    }

    @Synchronized
    fun setBassBoost(enabled: Boolean, strength: Int) {
        userModifiedEffects = true
        val clamped = strength.coerceIn(0, 1000)
        _state.update { it.copy(bassBoostEnabled = enabled, bassBoostStrength = clamped) }
        if (enabled) {
            ensureBassBoostAttached(clamped)
        } else {
            releaseBassBoost()
        }
    }

    @Synchronized
    fun setVirtualizer(enabled: Boolean, strength: Int) {
        userModifiedEffects = true
        val clamped = strength.coerceIn(0, 1000)
        _state.update { it.copy(virtualizerEnabled = enabled, virtualizerStrength = clamped) }
        if (enabled) {
            ensureVirtualizerAttached(clamped)
        } else {
            releaseVirtualizer()
        }
    }

    @Synchronized
    fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int) {
        userModifiedEffects = true
        val clamped = gainMb.coerceIn(0, 1500)
        _state.update { it.copy(loudnessEnabled = enabled, loudnessGainMb = clamped) }
        if (enabled) {
            ensureLoudnessAttached(clamped)
        } else {
            releaseLoudness()
        }
    }

    fun updateDspState(
        balance: Float? = null,
        monoEnabled: Boolean? = null,
        replayGainMode: ReplayGainMode? = null,
        volumeBoostDb: Float? = null,
    ) {
        _state.update { prev ->
            prev.copy(
                balance = balance?.coerceIn(-1f, 1f) ?: prev.balance,
                monoEnabled = monoEnabled ?: prev.monoEnabled,
                replayGainMode = replayGainMode ?: prev.replayGainMode,
                volumeBoostDb = volumeBoostDb?.coerceIn(0f, 6f) ?: prev.volumeBoostDb,
            )
        }
    }

    private fun reapplyAllEffects() {
        val s = _state.value
        if (s.equalizerEnabled) ensureEqualizerAttached()
        if (s.bassBoostEnabled) ensureBassBoostAttached(s.bassBoostStrength)
        if (s.virtualizerEnabled) ensureVirtualizerAttached(s.virtualizerStrength)
        if (s.loudnessEnabled) ensureLoudnessAttached(s.loudnessGainMb)
    }

    private fun ensureEqualizerAttached() {
        val sessionId = currentSessionId
        if (sessionId <= 0) return
        val existing = equalizer ?: runCatching {
            Equalizer(0, sessionId).also { equalizer = it }
        }.getOrNull() ?: return

        runCatching {
            val count = existing.numberOfBands.toInt().coerceAtLeast(0)
            val range = existing.bandLevelRange
            val minMb = if (range.size >= 2) range[0].toInt() else -1500
            val maxMb = if (range.size >= 2) range[1].toInt() else 1500
            val prevBands = _state.value.bands
            val desiredLevels = if (prevBands.isNotEmpty()) {
                DefaultEqualizerPresets.resampleBands(prevBands.map { it.levelMb }, count)
            } else {
                List(count) { 0 }
            }
            val syncedBands = (0 until count).map { idx ->
                val centerHz = (existing.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(20)
                val target = (desiredLevels.getOrNull(idx) ?: 0).coerceIn(minMb, maxMb)
                existing.setBandLevel(idx.toShort(), target.toShort())
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = centerHz,
                    levelMb = target,
                    minLevelMb = minMb,
                    maxLevelMb = maxMb,
                )
            }
            existing.enabled = true
            _state.update {
                it.copy(
                    bandCount = syncedBands.size.coerceAtLeast(5),
                    bands = if (syncedBands.isNotEmpty()) syncedBands else it.bands,
                    equalizerSupported = count > 0,
                )
            }
        }
    }

    private fun ensureBassBoostAttached(strength: Int) {
        val sessionId = currentSessionId
        if (sessionId <= 0) return
        val bb = bassBoost ?: runCatching {
            BassBoost(0, sessionId).also { created ->
                if (created.strengthSupported) {
                    bassBoost = created
                } else {
                    created.release()
                    _state.update { it.copy(bassBoostSupported = false, bassBoostEnabled = false) }
                    return
                }
            }
        }.getOrNull() ?: return
        runCatching {
            bb.setStrength(strength.toShort())
            bb.enabled = true
        }
    }

    private fun ensureVirtualizerAttached(strength: Int) {
        val sessionId = currentSessionId
        if (sessionId <= 0) return
        val virt = virtualizer ?: runCatching {
            Virtualizer(0, sessionId).also { created ->
                if (created.strengthSupported) {
                    virtualizer = created
                } else {
                    created.release()
                    _state.update { it.copy(virtualizerSupported = false, virtualizerEnabled = false) }
                    return
                }
            }
        }.getOrNull() ?: return
        runCatching {
            virt.setStrength(strength.toShort())
            virt.enabled = true
        }
    }

    private fun ensureLoudnessAttached(gainMb: Int) {
        val sessionId = currentSessionId
        if (sessionId <= 0) return
        val le = loudnessEnhancer ?: runCatching {
            LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
        }.getOrNull() ?: return
        runCatching {
            le.setTargetGain(gainMb)
            le.enabled = true
        }
    }

    private fun releaseEqualizer() {
        runCatching { equalizer?.enabled = false }
        runCatching { equalizer?.release() }
        equalizer = null
    }

    private fun releaseBassBoost() {
        runCatching { bassBoost?.enabled = false }
        runCatching { bassBoost?.release() }
        bassBoost = null
    }

    private fun releaseVirtualizer() {
        runCatching { virtualizer?.enabled = false }
        runCatching { virtualizer?.release() }
        virtualizer = null
    }

    private fun releaseLoudness() {
        runCatching { loudnessEnhancer?.enabled = false }
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
    }

    @Synchronized
    fun releaseEffects() {
        releaseEqualizer()
        releaseBassBoost()
        releaseVirtualizer()
        releaseLoudness()
        currentSessionId = 0
    }

    private companion object {
        val LOUDNESS_ENHANCER_TYPE_UUID: UUID = UUID.fromString("fe3199be-aed0-413f-87bb-11260eb63cf1")

        fun defaultEqualizerBands(): List<EqualizerBandInfo> = listOf(60, 230, 910, 3600, 14000)
            .mapIndexed { idx, freq ->
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = freq,
                    levelMb = 0,
                    minLevelMb = -1500,
                    maxLevelMb = 1500,
                )
            }
    }
}
