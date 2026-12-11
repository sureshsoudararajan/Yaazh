package com.sureshsoudararajan.yaazh.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
    val manualSearchResults: List<LyricsSearchCandidate> = emptyList(),
    val isManualSearching: Boolean = false,
    val manualSearchError: String? = null,
    val metadataDraft: MetadataEditRequest? = null,
    val statusMessage: String? = null,
    val pendingOnlineLyricsAction: PendingOnlineLyricsAction? = null,
)

sealed interface PendingOnlineLyricsAction {
    data class FetchOnline(val customQuery: String?) : PendingOnlineLyricsAction
    data class ManualSearch(val titleQuery: String, val artistQuery: String) : PendingOnlineLyricsAction
}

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
    private val manualSearchResultsFlow = MutableStateFlow<List<LyricsSearchCandidate>>(emptyList())
    private val isManualSearchingFlow = MutableStateFlow(false)
    private val manualSearchErrorFlow = MutableStateFlow<String?>(null)
    private val metadataDraftFlow = MutableStateFlow<MetadataEditRequest?>(null)
    val metadataDraft: StateFlow<MetadataEditRequest?> = metadataDraftFlow.asStateFlow()
    private val statusMessageFlow = MutableStateFlow<String?>(null)
    private val pendingOnlineLyricsActionFlow = MutableStateFlow<PendingOnlineLyricsAction?>(null)

    init {
        viewModelScope.launch {
            playbackRepository.playbackState
                .map { it.currentSong }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collectLatest { song ->
                    manualSearchResultsFlow.value = emptyList()
                    manualSearchErrorFlow.value = null
                    if (song == null) {
                        lyricsFlow.value = null
                        isFetchingLyricsFlow.value = false
                        return@collectLatest
                    }
                    isFetchingLyricsFlow.value = true
                    try {
                        delay(200L) // Debounce rapid next/prev skipping
                        lyricsFlow.value = lyricsRepository.loadLyricsForSong(song)
                    } finally {
                        isFetchingLyricsFlow.value = false
                    }
                    // Prefetch at most the next track in queue
                    val curState = playbackRepository.playbackState.first()
                    val nextSong = curState.queue.getOrNull(curState.currentIndex + 1)
                    if (nextSong != null && nextSong.id != song.id) {
                        launch { runCatching { lyricsRepository.prefetchForSong(nextSong) } }
                    }
                }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val liveCurrentSongFlow = playbackRepository.playbackState
        .map { it.currentSong?.id }
        .distinctUntilChanged()
        .flatMapLatest { songId ->
            if (songId == null || songId <= 0L) {
                flowOf(null)
            } else {
                libraryRepository.observeSongById(songId)
            }
        }
        .flowOn(Dispatchers.Default)

    private val livePlaybackState = combine(
        playbackRepository.playbackState,
        liveCurrentSongFlow,
    ) { pbState, liveSong ->
        val cur = pbState.currentSong
        if (cur != null && liveSong != null && liveSong.id == cur.id && liveSong != cur) {
            pbState.copy(currentSong = liveSong)
        } else {
            pbState
        }
    }.flowOn(Dispatchers.Default)

    private val manualSearchFlow = combine(
        manualSearchResultsFlow,
        isManualSearchingFlow,
        manualSearchErrorFlow,
    ) { results, searching, err ->
        Triple(results, searching, err)
    }

    private val lyricsAndFlagsFlow = combine(
        lyricsFlow,
        isFetchingLyricsFlow,
        manualSearchFlow,
        metadataDraftFlow,
        statusMessageFlow,
    ) { lyrics, fetching, manual, draft, msg ->
        LyricsPanelState(lyrics, fetching, manual, draft, msg)
    }

    val uiState: StateFlow<PlayerUiState> = combine(
        livePlaybackState,
        preferencesRepository.appearancePreferences,
        preferencesRepository.playbackPreferences,
        lyricsAndFlagsFlow,
        pendingOnlineLyricsActionFlow,
    ) { pb, appearance, pbPrefs, panel, pendingOnlineAction ->
        PlayerUiState(
            playbackState = pb,
            appearance = appearance,
            playbackPrefs = pbPrefs,
            lyrics = panel.lyrics,
            isFetchingLyrics = panel.isFetchingLyrics,
            manualSearchResults = panel.manualSearch.first,
            isManualSearching = panel.manualSearch.second,
            manualSearchError = panel.manualSearch.third,
            metadataDraft = panel.metadataDraft,
            statusMessage = panel.statusMessage,
            pendingOnlineLyricsAction = pendingOnlineAction,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(),
    )

    private data class LyricsPanelState(
        val lyrics: LyricsData?,
        val isFetchingLyrics: Boolean,
        val manualSearch: Triple<List<LyricsSearchCandidate>, Boolean, String?>,
        val metadataDraft: MetadataEditRequest?,
        val statusMessage: String?,
    )

    val lyricsPositionFlow: Flow<Long> = playbackRepository.observeAccuratePosition()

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
            if (!preferencesRepository.playbackPreferences.first().fetchLyricsOnline) {
                pendingOnlineLyricsActionFlow.value = PendingOnlineLyricsAction.FetchOnline(customQuery)
                return@launch
            }
            executeFetchOnlineLyrics(song, customQuery)
        }
    }

    private suspend fun executeFetchOnlineLyrics(song: Song, customQuery: String?) {
        if (isFetchingLyricsFlow.value) return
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

    fun refreshCurrentLyrics() {
        val song = uiState.value.playbackState.currentSong ?: return
        if (isFetchingLyricsFlow.value) return
        viewModelScope.launch {
            isFetchingLyricsFlow.value = true
            var askOnlineOptIn = false
            try {
                when (val res = lyricsRepository.refreshLyricsForSong(song)) {
                    is AppResult.Success -> {
                        lyricsFlow.value = res.data
                        statusMessageFlow.value = "Lyrics refreshed"
                    }
                    is AppResult.Error -> {
                        val onlineEnabled = preferencesRepository.playbackPreferences.first().fetchLyricsOnline
                        if (!onlineEnabled) {
                            askOnlineOptIn = true
                        } else {
                            statusMessageFlow.value = res.message
                        }
                    }
                }
            } finally {
                isFetchingLyricsFlow.value = false
            }
            if (askOnlineOptIn) {
                pendingOnlineLyricsActionFlow.value = PendingOnlineLyricsAction.FetchOnline(customQuery = null)
            }
        }
    }

    fun searchLyricsManually(titleQuery: String, artistQuery: String) {
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch {
            if (!preferencesRepository.playbackPreferences.first().fetchLyricsOnline) {
                pendingOnlineLyricsActionFlow.value = PendingOnlineLyricsAction.ManualSearch(titleQuery, artistQuery)
                return@launch
            }
            executeManualSearch(song, titleQuery, artistQuery)
        }
    }

    private suspend fun executeManualSearch(song: Song, titleQuery: String, artistQuery: String) {
        isManualSearchingFlow.value = true
        manualSearchErrorFlow.value = null
        try {
            when (val res = lyricsRepository.searchOnlineLyrics(song, titleQuery, artistQuery)) {
                is AppResult.Success -> {
                    manualSearchResultsFlow.value = res.data
                    if (res.data.isEmpty()) {
                        manualSearchErrorFlow.value = "No matching records returned by LRCLIB."
                    }
                }
                is AppResult.Error -> {
                    manualSearchErrorFlow.value = res.message
                }
            }
        } finally {
            isManualSearchingFlow.value = false
        }
    }

    fun confirmPendingOnlineLyrics(alwaysEnable: Boolean) {
        val action = pendingOnlineLyricsActionFlow.value ?: return
        pendingOnlineLyricsActionFlow.value = null
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch {
            if (alwaysEnable) {
                preferencesRepository.updatePlaybackPreferences { it.copy(fetchLyricsOnline = true) }
            }
            when (action) {
                is PendingOnlineLyricsAction.FetchOnline -> executeFetchOnlineLyrics(song, action.customQuery)
                is PendingOnlineLyricsAction.ManualSearch -> executeManualSearch(song, action.titleQuery, action.artistQuery)
            }
        }
    }

    fun dismissPendingOnlineLyrics() {
        pendingOnlineLyricsActionFlow.value = null
    }

    fun selectManualCandidate(candidate: LyricsSearchCandidate) {
        val song = uiState.value.playbackState.currentSong ?: return
        viewModelScope.launch {
            when (val res = lyricsRepository.saveManualCandidate(song, candidate)) {
                is AppResult.Success -> {
                    lyricsFlow.value = res.data
                    manualSearchResultsFlow.value = emptyList()
                    manualSearchErrorFlow.value = null
                    statusMessageFlow.value = "Saved manual selection"
                }
                is AppResult.Error -> statusMessageFlow.value = res.message
            }
        }
    }

    fun clearManualSearch() {
        manualSearchResultsFlow.value = emptyList()
        manualSearchErrorFlow.value = null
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
