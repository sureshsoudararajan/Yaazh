package com.sureshsoudararajan.yaazh.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.MetadataEditRequest
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.MetadataRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlayerUiState(
    val playbackState: PlaybackState = PlaybackState(),
    val appearance: AppearancePreferences = AppearancePreferences(),
    val playbackPrefs: PlaybackPreferences = PlaybackPreferences(),
    val lyrics: LyricsData? = null,
    val isFetchingLyrics: Boolean = false,
    val metadataDraft: MetadataEditRequest? = null,
    val statusMessage: String? = null,
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playbackRepository: PlaybackRepository,
    private val libraryRepository: LibraryRepository,
    private val playlistRepository: PlaylistRepository,
    private val preferencesRepository: PreferencesRepository,
    private val lyricsRepository: LyricsRepository,
    private val metadataRepository: MetadataRepository,
) : ViewModel() {

    private val lyricsFlow = MutableStateFlow<LyricsData?>(null)
    private val isFetchingLyricsFlow = MutableStateFlow(false)
    private val metadataDraftFlow = MutableStateFlow<MetadataEditRequest?>(null)
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            playbackRepository.playbackState
                .map { it.currentSong }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { song ->
                    lyricsFlow.value = song?.let { lyricsRepository.loadLyricsForSong(it) }
                }
        }
    }

    private val songsByIdFlow = libraryRepository.observeSongs()
        .map { songs -> songs.associateBy { it.id } }
        .flowOn(Dispatchers.Default)

    private val livePlaybackState = combine(
        playbackRepository.playbackState,
        songsByIdFlow,
    ) { pbState, byId ->
        val curId = pbState.currentSong?.id
        val liveCurrent = if (curId != null) byId[curId] ?: pbState.currentSong else null
        if (liveCurrent == pbState.currentSong) {
            pbState
        } else {
            pbState.copy(currentSong = liveCurrent)
        }
    }.flowOn(Dispatchers.Default)

    private val lyricsAndFlagsFlow = combine(
        lyricsFlow,
        isFetchingLyricsFlow,
        metadataDraftFlow,
        statusMessageFlow,
    ) { lyrics, fetching, draft, msg ->
        LyricsPanelState(lyrics, fetching, draft, msg)
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        livePlaybackState,
        preferencesRepository.appearancePreferences,
        preferencesRepository.playbackPreferences,
        lyricsAndFlagsFlow,
    ) { pb, appearance, pbPrefs, panel ->
        PlayerUiState(
            playbackState = pb,
            appearance = appearance,
            playbackPrefs = pbPrefs,
            lyrics = panel.lyrics,
            isFetchingLyrics = panel.isFetchingLyrics,
            metadataDraft = panel.metadataDraft,
            statusMessage = panel.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(),
    )

    private data class LyricsPanelState(
        val lyrics: LyricsData?,
        val isFetchingLyrics: Boolean,
        val metadataDraft: MetadataEditRequest?,
        val statusMessage: String?,
    )

    fun togglePlayPause() = playbackRepository.togglePlayPause()
    fun skipToNext() = playbackRepository.skipToNext()
    fun skipToPrevious() = playbackRepository.skipToPrevious()
    fun seekTo(positionMs: Long) = playbackRepository.seekTo(positionMs)
    fun toggleShuffle() = playbackRepository.toggleShuffle()
    fun cycleRepeatMode() = playbackRepository.cycleRepeatMode()
    fun skipToQueueIndex(index: Int) = playbackRepository.skipToQueueIndex(index)
    fun removeFromQueue(index: Int) = playbackRepository.removeFromQueue(index)
    fun moveQueueItem(from: Int, to: Int) = playbackRepository.moveQueueItem(from, to)
    fun clearQueue() = playbackRepository.clearQueue()

    fun setPlaybackSpeed(speed: Float) {
        playbackRepository.setPlaybackSpeed(speed)
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(playbackSpeed = speed.coerceIn(0.5f, 3.0f)) }
        }
    }

    fun setPitch(pitch: Float) {
        playbackRepository.setPitch(pitch)
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(pitch = pitch.coerceIn(0.5f, 2.0f)) }
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        playbackRepository.setSleepTimer(minutes?.let { it * 60_000L })
    }

    fun toggleFavorite() {
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch { libraryRepository.toggleFavorite(song.id) }
    }

    fun saveQueueAsPlaylist(name: String) {
        val ids = uiState.value.playbackState.queue.map { it.id }.filter { it > 0L }
        if (ids.isEmpty()) {
            statusMessageFlow.value = "Queue has no library songs to save"
            return
        }
        viewModelScope.launch {
            when (val res = playlistRepository.createPlaylist(name, ids)) {
                is AppResult.Success -> statusMessageFlow.value = "Saved queue as \"$name\""
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun importLrcFile(uriString: String) {
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch {
            when (val res = lyricsRepository.importLrcFile(song.id, uriString)) {
                is AppResult.Success -> {
                    lyricsFlow.value = res.data
                    statusMessageFlow.value = "Imported lyrics"
                }
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun saveManualLyrics(rawText: String) {
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch {
            when (val res = lyricsRepository.saveManualLyrics(song.id, rawText)) {
                is AppResult.Success -> {
                    lyricsFlow.value = res.data
                    statusMessageFlow.value = "Lyrics saved"
                }
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun fetchOnlineLyrics(customQuery: String? = null) {
        val song = uiState.value.playbackState.currentSong ?: return
        if (isFetchingLyricsFlow.value) return
        viewModelScope.launch {
            isFetchingLyricsFlow.value = true
            try {
                when (val res = lyricsRepository.fetchOnlineLyrics(song, customQuery)) {
                    is AppResult.Success -> {
                        lyricsFlow.value = res.data
                        statusMessageFlow.value = "Lyrics fetched & saved offline"
                    }
                    is AppResult.Error -> statusMessageFlow.value = res.message
                }
            } finally {
                isFetchingLyricsFlow.value = false
            }
        }
    }

    fun setLyricFontSize(sp: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(lyricFontSizeSp = sp.coerceIn(12, 32)) }
        }
    }

    fun setArtworkPlayerStyle(style: ArtworkPlayerStyle) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(artworkPlayerStyle = style) }
        }
    }

    fun setProgressBarStyle(style: ProgressBarStyle) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(progressBarStyle = style) }
        }
    }

    fun openMetadataEditor(song: Song) {
        viewModelScope.launch {
            when (val res = metadataRepository.readFullMetadata(song)) {
                is AppResult.Success -> metadataDraftFlow.value = res.data
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun dismissMetadataEditor() {
        metadataDraftFlow.value = null
    }

    fun commitMetadataEdit(request: MetadataEditRequest) {
        viewModelScope.launch {
            when (val res = metadataRepository.writeMetadata(request)) {
                is AppResult.Success -> {
                    metadataDraftFlow.value = null
                    statusMessageFlow.value = "Metadata updated for ${res.data.title}"
                    lyricsFlow.value = lyricsRepository.loadLyricsForSong(res.data)
                }
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }
}
