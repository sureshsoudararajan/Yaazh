package com.sureshsoudararajan.yaazh.feature.playlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistType
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistUiState(
    val playlists: List<Playlist> = emptyList(),
    val selectedPlaylist: Playlist? = null,
    val selectedPlaylistSongs: List<Song> = emptyList(),
    val allLibrarySongs: List<Song> = emptyList(),
    val message: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    libraryRepository: LibraryRepository,
    private val playbackRepository: PlaybackRepository,
) : ViewModel() {

    private val selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val messageFlow = MutableStateFlow<String?>(null)

    private val selectedSongsFlow = selectedPlaylistId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else playlistRepository.observePlaylistSongs(id)
    }

    val uiState: StateFlow<PlaylistUiState> = combine(
        playlistRepository.observePlaylists(),
        selectedPlaylistId,
        selectedSongsFlow,
        libraryRepository.observeSongs(),
        messageFlow,
    ) { playlists, selectedId, plSongs, allSongs, msg ->
        PlaylistUiState(
            playlists = playlists,
            selectedPlaylist = playlists.firstOrNull { it.id == selectedId },
            selectedPlaylistSongs = plSongs,
            allLibrarySongs = allSongs,
            message = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlaylistUiState(),
    )

    fun openPlaylist(playlistId: Long) {
        selectedPlaylistId.value = playlistId
    }

    fun closePlaylist() {
        selectedPlaylistId.value = null
    }

    fun createPlaylist(name: String, songIds: List<Long> = emptyList()) {
        viewModelScope.launch {
            when (val res = playlistRepository.createPlaylist(name, songIds)) {
                is AppResult.Success -> messageFlow.value = "Created playlist \"$name\""
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun createSmartPlaylist(name: String, type: SmartPlaylistType, filterValue: String = "") {
        viewModelScope.launch {
            when (val res = playlistRepository.createSmartPlaylist(name, SmartPlaylistRule(type, filterValue))) {
                is AppResult.Success -> messageFlow.value = "Created smart playlist \"$name\""
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.renamePlaylist(playlistId, newName)) {
                is AppResult.Success -> messageFlow.value = "Playlist renamed"
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
            if (selectedPlaylistId.value == playlistId) selectedPlaylistId.value = null
            messageFlow.value = "Playlist deleted"
        }
    }

    fun addSongs(playlistId: Long, songIds: List<Long>) {
        viewModelScope.launch {
            playlistRepository.addSongsToPlaylist(playlistId, songIds)
            messageFlow.value = "Added ${songIds.size} song(s)"
        }
    }

    fun removeSong(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            playlistRepository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun moveSong(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val current = uiState.value.selectedPlaylistSongs.map { it.id }.toMutableList()
        if (fromIndex in current.indices && toIndex in current.indices && fromIndex != toIndex) {
            val moved = current.removeAt(fromIndex)
            current.add(toIndex, moved)
            viewModelScope.launch { playlistRepository.reorderPlaylistSongs(playlistId, current) }
        }
    }

    fun importM3u(uriString: String, name: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.importM3uPlaylist(uriString, name)) {
                is AppResult.Success -> messageFlow.value = "Imported playlist \"$name\""
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun exportM3u(playlistId: Long, destinationUri: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.exportM3uPlaylist(playlistId, destinationUri)) {
                is AppResult.Success -> messageFlow.value = "Exported ${res.data} songs to M3U8"
                is AppResult.Error -> messageFlow.value = res.message
            }
        }
    }

    fun playSongs(songs: List<Song>, index: Int = 0) = playbackRepository.playSongs(songs, index)

    fun clearMessage() {
        messageFlow.value = null
    }
}
