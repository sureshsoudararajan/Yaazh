package com.sureshsoudararajan.yaazh.feature.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.AudioEffectsState
import com.sureshsoudararajan.yaazh.core.model.DefaultEqualizerPresets
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.domain.repository.EqualizerRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EqualizerUiState(
    val effects: AudioEffectsState = AudioEffectsState(),
    val presets: List<EqualizerPreset> = DefaultEqualizerPresets.builtInPresets,
    val playbackPrefs: PlaybackPreferences = PlaybackPreferences(),
    val message: String? = null,
)

@HiltViewModel
class EqualizerViewModel @Inject constructor(
    private val equalizerRepository: EqualizerRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val messageFlow = MutableStateFlow<String?>(null)

    val uiState: StateFlow<EqualizerUiState> = combine(
        equalizerRepository.audioEffectsState,
        equalizerRepository.observePresets(),
        preferencesRepository.playbackPreferences,
        messageFlow,
    ) { effects, presets, prefs, msg ->
        EqualizerUiState(
            effects = effects,
            presets = presets.ifEmpty { DefaultEqualizerPresets.builtInPresets },
            playbackPrefs = prefs,
            message = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = EqualizerUiState(),
    )

    fun setEqualizerEnabled(enabled: Boolean) {
        viewModelScope.launch { equalizerRepository.setEqualizerEnabled(enabled) }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        viewModelScope.launch { equalizerRepository.setBandLevel(bandIndex, levelMb) }
    }

    fun applyPreset(preset: EqualizerPreset) {
        viewModelScope.launch { equalizerRepository.applyPreset(preset) }
    }

    fun saveCustomPreset(name: String) {
        val levels = uiState.value.effects.bands.map { it.levelMb }.ifEmpty { listOf(0, 0, 0, 0, 0) }
        viewModelScope.launch {
            when (val res = equalizerRepository.saveCustomPreset(name, levels)) {
                is AppResult.Success -> messageFlow.value = "Saved preset \"${res.data.name}\""
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun renamePreset(presetId: Long, newName: String) {
        viewModelScope.launch {
            when (val res = equalizerRepository.renamePreset(presetId, newName)) {
                is AppResult.Success -> messageFlow.value = "Preset renamed"
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun deletePreset(presetId: Long) {
        viewModelScope.launch {
            when (val res = equalizerRepository.deletePreset(presetId)) {
                is AppResult.Success -> messageFlow.value = "Preset deleted"
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun setBassBoost(enabled: Boolean, strength: Int) {
        viewModelScope.launch { equalizerRepository.setBassBoost(enabled, strength) }
    }

    fun setVirtualizer(enabled: Boolean, strength: Int) {
        viewModelScope.launch { equalizerRepository.setVirtualizer(enabled, strength) }
    }

    fun setLoudness(enabled: Boolean, gainMb: Int) {
        viewModelScope.launch { equalizerRepository.setLoudnessEnhancer(enabled, gainMb) }
    }

    fun setBalance(balance: Float) {
        viewModelScope.launch { equalizerRepository.setBalance(balance) }
    }

    fun setMono(enabled: Boolean) {
        viewModelScope.launch { equalizerRepository.setMonoEnabled(enabled) }
    }

    fun setVolumeBoostDb(db: Float) {
        viewModelScope.launch { equalizerRepository.setVolumeBoostDb(db) }
    }

    fun setReplayGainMode(mode: ReplayGainMode) {
        viewModelScope.launch { equalizerRepository.setReplayGainMode(mode) }
    }

    fun setCrossfadeSec(sec: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(crossfadeDurationSec = sec.coerceIn(0, 12)) }
        }
    }

    fun setSkipSilence(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(skipSilence = enabled) }
        }
    }

    fun clearMessage() {
        messageFlow.value = null
    }
}
