package com.sureshsoudararajan.yaazh

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val playbackRepository: PlaybackRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    private var startupRestoreTriggered = false

    fun initializePlayback(forceAutoPlay: Boolean) {
        if (startupRestoreTriggered) {
            if (forceAutoPlay) playFromWidget()
            return
        }
        startupRestoreTriggered = true
        viewModelScope.launch {
            libraryRepository.restoreLastPlayback(
                autoPlayOverride = if (forceAutoPlay) true else null,
            )
        }
    }

    fun playFromWidget() {
        viewModelScope.launch {
            libraryRepository.restoreLastPlayback(autoPlayOverride = true)
        }
    }

    val appearancePreferences: StateFlow<AppearancePreferences> =
        preferencesRepository.appearancePreferences.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AppearancePreferences(),
        )

    val playbackState: StateFlow<PlaybackState> =
        playbackRepository.playbackState.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = PlaybackState(),
        )

    fun onStartupWithAudioPermission() {
        if (!startupScanTriggered.compareAndSet(false, true)) return
        viewModelScope.launch {
            if (preferencesRepository.playbackPreferences.first().autoScanOnStartup) {
                libraryRepository.scanLibrary(forceRebuild = false)
            }
        }
    }

    fun onAudioPermissionGranted() {
        startupScanTriggered.set(true)
        viewModelScope.launch {
            libraryRepository.scanLibrary(forceRebuild = false)
        }
    }

    private companion object {
        val startupScanTriggered = AtomicBoolean(false)
    }

    fun togglePlayPause() = playbackRepository.togglePlayPause()
    fun skipToNext() = playbackRepository.skipToNext()
    fun playExternalUri(uri: String, title: String? = null) = playbackRepository.playExternalUri(uri, title)
    fun clearPlaybackError() = playbackRepository.clearError()
}
