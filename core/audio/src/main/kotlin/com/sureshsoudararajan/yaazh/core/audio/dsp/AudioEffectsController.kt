package com.sureshsoudararajan.yaazh.core.audio.dsp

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

    private val _state = MutableStateFlow(AudioEffectsState())
    val state: StateFlow<AudioEffectsState> = _state.asStateFlow()

    @Synchronized
    fun attachToAudioSession(sessionId: Int) {
        if (sessionId <= 0 || sessionId == currentSessionId) return
        releaseEffects()
        currentSessionId = sessionId

        var eqSupported = false
        var bands = emptyList<EqualizerBandInfo>()
        runCatching {
            val eq = Equalizer(0, sessionId)
            val count = eq.numberOfBands.toInt().coerceAtLeast(0)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            bands = (0 until count).map { idx ->
                val centerHz = (eq.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(20)
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = centerHz,
                    levelMb = eq.getBandLevel(idx.toShort()).toInt(),
                    minLevelMb = minMb,
                    maxLevelMb = maxMb,
                )
            }
            equalizer = eq
            eqSupported = count > 0
        }

        var bassSupported = false
        runCatching {
            val bb = BassBoost(0, sessionId)
            if (bb.strengthSupported) {
                bassBoost = bb
                bassSupported = true
            } else {
                bb.release()
            }
        }

        var virtSupported = false
        runCatching {
            val virt = Virtualizer(0, sessionId)
            if (virt.strengthSupported) {
                virtualizer = virt
                virtSupported = true
            } else {
                virt.release()
            }
        }

        var loudSupported = false
        runCatching {
            val le = LoudnessEnhancer(sessionId)
            loudnessEnhancer = le
            loudSupported = true
        }

        _state.update { prev ->
            prev.copy(
                bandCount = bands.size.coerceAtLeast(5),
                bands = if (bands.isNotEmpty()) bands else prev.bands,
                equalizerSupported = eqSupported,
                bassBoostSupported = bassSupported,
                virtualizerSupported = virtSupported,
                loudnessSupported = loudSupported,
            )
        }
        reapplyAllEffects()
    }

    @Synchronized
    fun setEqualizerEnabled(enabled: Boolean) {
        runCatching { equalizer?.enabled = enabled }
        _state.update { it.copy(equalizerEnabled = enabled) }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val currentBands = _state.value.bands.toMutableList()
        if (bandIndex in currentBands.indices) {
            val band = currentBands[bandIndex]
            val clamped = levelMb.coerceIn(band.minLevelMb, band.maxLevelMb)
            runCatching { equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort()) }
            currentBands[bandIndex] = band.copy(levelMb = clamped)
            _state.update { it.copy(bands = currentBands, activePresetName = "Custom") }
        }
    }

    @Synchronized
    fun applyPreset(preset: EqualizerPreset) {
        val currentBands = _state.value.bands
        if (currentBands.isNotEmpty()) {
            val resampled = DefaultEqualizerPresets.resampleBands(preset.bandLevelsMb, currentBands.size)
            val updated = currentBands.mapIndexed { idx, band ->
                val target = (resampled.getOrNull(idx) ?: 0).coerceIn(band.minLevelMb, band.maxLevelMb)
                runCatching { equalizer?.setBandLevel(idx.toShort(), target.toShort()) }
                band.copy(levelMb = target)
            }
            _state.update { it.copy(bands = updated, activePresetName = preset.name) }
        } else {
            _state.update { it.copy(activePresetName = preset.name) }
        }
    }

    @Synchronized
    fun setBassBoost(enabled: Boolean, strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        runCatching {
            bassBoost?.enabled = enabled
            bassBoost?.setStrength(clamped.toShort())
        }
        _state.update { it.copy(bassBoostEnabled = enabled, bassBoostStrength = clamped) }
    }

    @Synchronized
    fun setVirtualizer(enabled: Boolean, strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        runCatching {
            virtualizer?.enabled = enabled
            virtualizer?.setStrength(clamped.toShort())
        }
        _state.update { it.copy(virtualizerEnabled = enabled, virtualizerStrength = clamped) }
    }

    @Synchronized
    fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int) {
        val clamped = gainMb.coerceIn(0, 1500)
        runCatching {
            loudnessEnhancer?.enabled = enabled
            loudnessEnhancer?.setTargetGain(clamped)
        }
        _state.update { it.copy(loudnessEnabled = enabled, loudnessGainMb = clamped) }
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
        runCatching {
            equalizer?.enabled = s.equalizerEnabled
            s.bands.forEachIndexed { idx, band ->
                equalizer?.setBandLevel(idx.toShort(), band.levelMb.toShort())
            }
        }
        runCatching {
            bassBoost?.enabled = s.bassBoostEnabled
            bassBoost?.setStrength(s.bassBoostStrength.toShort())
        }
        runCatching {
            virtualizer?.enabled = s.virtualizerEnabled
            virtualizer?.setStrength(s.virtualizerStrength.toShort())
        }
        runCatching {
            loudnessEnhancer?.enabled = s.loudnessEnabled
            loudnessEnhancer?.setTargetGain(s.loudnessGainMb)
        }
    }

    @Synchronized
    fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
        currentSessionId = 0
    }
}
