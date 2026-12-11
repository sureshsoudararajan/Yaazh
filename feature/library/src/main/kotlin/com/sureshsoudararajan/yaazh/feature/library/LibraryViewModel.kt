package com.sureshsoudararajan.yaazh.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.FolderItem
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DistributionCapabilities
import com.sureshsoudararajan.yaazh.domain.repository.DeleteSongsResult
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface LibraryDrillDown {
    data object None : LibraryDrillDown
    data class AlbumSongs(val album: Album) : LibraryDrillDown
    data class ArtistDetail(val artist: Artist) : LibraryDrillDown
    data class GenreSongs(val genre: Genre) : LibraryDrillDown
    data class FolderSongs(val folder: FolderItem) : LibraryDrillDown
}

data class PendingDeleteRequest(
    val intentSender: Any,
    val songIds: List<Long>,
)

data class LibraryUiState(
    val selectedCategory: LibraryCategory = LibraryCategory.ALL_SONGS,
    val sortOrder: SortOrder = SortOrder.TITLE_ASC,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val folders: List<FolderItem> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val drillDown: LibraryDrillDown = LibraryDrillDown.None,
    val drillDownSongs: List<Song> = emptyList(),
    val drillDownAlbums: List<Album> = emptyList(),
    val scanProgress: ScanProgress = ScanProgress(),
    val selectedSongIds: Set<Long> = emptySet(),
    val duplicateGroups: List<List<Song>> = emptyList(),
    val actionMessage: String? = null,
    val pendingDeleteRequest: PendingDeleteRequest? = null,
    val safTreeUris: Set<String> = emptySet(),
    val excludedFolders: Set<String> = emptySet(),
    val songIdsWithLyrics: Set<Long> = emptySet(),
    val onlyWithLyrics: Boolean = false,
    val supportsAllFilesAccess: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val lyricsRepository: LyricsRepository,
    private val playbackRepository: PlaybackRepository,
    private val playlistRepository: PlaylistRepository,
    private val preferencesRepository: PreferencesRepository,
    private val distributionCapabilities: DistributionCapabilities,
) : ViewModel() {

    private val selectedCategory = MutableStateFlow(LibraryCategory.ALL_SONGS)
    private val drillDown = MutableStateFlow<LibraryDrillDown>(LibraryDrillDown.None)
    private val selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val duplicateGroups = MutableStateFlow<List<List<Song>>>(emptyList())
    private val actionMessage = MutableStateFlow<String?>(null)
    private val pendingDeleteRequest = MutableStateFlow<PendingDeleteRequest?>(null)
    private var deferredDeleteSongIds: List<Long> = emptyList()
    private val onlyWithLyrics = MutableStateFlow(false)

    private val songsForSelectedCategory = combine(
        selectedCategory,
        preferencesRepository.songSortOrder,
        preferencesRepository.playbackPreferences,
    ) { category, sort, prefs ->
        Triple(category, sort, prefs.largeFileThresholdMb)
    }.flatMapLatest { (category, sort, largeMb) ->
        when (category) {
            LibraryCategory.ALL_SONGS -> libraryRepository.observeSongs(sort)
            LibraryCategory.RECENTLY_ADDED -> libraryRepository.observeRecentlyAdded(100)
            LibraryCategory.RECENTLY_PLAYED -> libraryRepository.observeRecentlyPlayed(100)
            LibraryCategory.MOST_PLAYED -> libraryRepository.observeMostPlayed(100)
            LibraryCategory.FAVORITES -> libraryRepository.observeFavorites()
            LibraryCategory.DOWNLOADS -> libraryRepository.observeDownloads()
            LibraryCategory.LARGE_FILES -> libraryRepository.observeLargeFiles(largeMb.toLong() * 1024L * 1024L)
            else -> libraryRepository.observeSongs(sort)
        }
    }

    private val drillDownSongsFlow = drillDown.flatMapLatest { d ->
        when (d) {
            is LibraryDrillDown.AlbumSongs -> libraryRepository.observeSongsByAlbum(d.album.id)
            is LibraryDrillDown.ArtistDetail -> libraryRepository.observeSongsByArtist(d.artist.id)
            is LibraryDrillDown.GenreSongs -> libraryRepository.observeSongsByGenre(d.genre.name)
            is LibraryDrillDown.FolderSongs -> libraryRepository.observeSongsByFolder(d.folder.path)
            LibraryDrillDown.None -> kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }

    private val drillDownAlbumsFlow = drillDown.flatMapLatest { d ->
        when (d) {
            is LibraryDrillDown.ArtistDetail -> libraryRepository.observeAlbumsByArtist(d.artist.id)
            else -> kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }

    private val collectionsSnapshot = combine(
        libraryRepository.observeAlbums(),
        libraryRepository.observeArtists(),
        libraryRepository.observeGenres(),
        libraryRepository.observeFolders(),
        playlistRepository.observePlaylists(),
    ) { albums, artists, genres, folders, playlists ->
        CollectionsData(albums, artists, genres, folders, playlists)
    }

    private val uiControlSnapshot = combine(
        selectedCategory,
        preferencesRepository.songSortOrder,
        drillDown,
        selectedIds,
        duplicateGroups,
    ) { category, sort, drill, ids, dupes ->
        ControlData(category, sort, drill, ids, dupes)
    }

    private val extrasSnapshot = combine(
        preferencesRepository.safTreeUris,
        preferencesRepository.excludedFolders,
        actionMessage,
        pendingDeleteRequest,
        combine(lyricsRepository.observeSongIdsWithLyrics(), onlyWithLyrics) { ids, filter -> ids to filter },
    ) { saf, excluded, msg, pendingDel, (lyricsIds, filterLyrics) ->
        ExtrasData(saf, excluded, msg, pendingDel, lyricsIds, filterLyrics)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        uiControlSnapshot,
        songsForSelectedCategory,
        collectionsSnapshot,
        drillDownSongsFlow,
        drillDownAlbumsFlow,
        libraryRepository.observeScanProgress(),
        extrasSnapshot,
    ) { values ->
        val ctrl = values[0] as ControlData
        @Suppress("UNCHECKED_CAST")
        val songs = values[1] as List<Song>
        val col = values[2] as CollectionsData
        @Suppress("UNCHECKED_CAST")
        val drillSongs = values[3] as List<Song>
        @Suppress("UNCHECKED_CAST")
        val drillAlbums = values[4] as List<Album>
        val scan = values[5] as ScanProgress
        val extras = values[6] as ExtrasData

        LibraryUiState(
            selectedCategory = ctrl.category,
            sortOrder = ctrl.sort,
            songs = songs,
            albums = col.albums,
            artists = col.artists,
            genres = col.genres,
            folders = col.folders,
            playlists = col.playlists,
            drillDown = ctrl.drill,
            drillDownSongs = drillSongs,
            drillDownAlbums = drillAlbums,
            scanProgress = scan,
            selectedSongIds = ctrl.selectedIds,
            duplicateGroups = ctrl.dupes,
            actionMessage = extras.message,
            pendingDeleteRequest = extras.pendingDelete,
            safTreeUris = extras.saf,
            excludedFolders = extras.excluded,
            songIdsWithLyrics = extras.songIdsWithLyrics,
            onlyWithLyrics = extras.onlyWithLyrics,
            supportsAllFilesAccess = distributionCapabilities.supportsAllFilesAccess,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun selectCategory(category: LibraryCategory) {
        selectedCategory.value = category
        drillDown.value = LibraryDrillDown.None
        selectedIds.value = emptySet()
    }

    fun openAlbumFromHome(album: Album) {
        selectedCategory.value = LibraryCategory.ALBUMS
        drillDown.value = LibraryDrillDown.AlbumSongs(album)
        selectedIds.value = emptySet()
    }

    fun openArtistFromHome(artist: Artist) {
        selectedCategory.value = LibraryCategory.ARTISTS
        drillDown.value = LibraryDrillDown.ArtistDetail(artist)
        selectedIds.value = emptySet()
    }

    fun openDrillDown(target: LibraryDrillDown) {
        drillDown.value = target
        selectedIds.value = emptySet()
    }

    fun closeDrillDown() {
        drillDown.value = LibraryDrillDown.None
        selectedIds.value = emptySet()
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { preferencesRepository.setSongSortOrder(order) }
    }

    fun scanLibrary(forceRebuild: Boolean = false) {
        viewModelScope.launch { libraryRepository.scanLibrary(forceRebuild) }
    }

    fun addSafFolder(uriString: String) {
        viewModelScope.launch {
            preferencesRepository.addSafTreeUri(uriString)
            libraryRepository.scanLibrary(forceRebuild = false)
        }
    }

    fun removeSafFolder(uriString: String) {
        viewModelScope.launch {
            preferencesRepository.removeSafTreeUri(uriString)
            libraryRepository.scanLibrary(forceRebuild = false)
        }
    }

    fun excludeFolder(path: String) {
        viewModelScope.launch {
            val current = uiState.value.excludedFolders
            preferencesRepository.setExcludedFolders(current + path)
            libraryRepository.scanLibrary(forceRebuild = false)
        }
    }

    fun playSongs(songs: List<Song>, index: Int) = playbackRepository.playSongs(songs, index)
    fun playNext(songs: List<Song>) = playbackRepository.playNext(songs)
    fun addToQueue(songs: List<Song>) = playbackRepository.addToQueue(songs)

    fun toggleFavorite(songId: Long) {
        viewModelScope.launch { libraryRepository.toggleFavorite(songId) }
    }

    fun toggleSelection(songId: Long) {
        selectedIds.update { current ->
            if (songId in current) current - songId else current + songId
        }
    }

    fun clearSelection() {
        selectedIds.value = emptySet()
    }

    fun favoriteSelected(favorite: Boolean) {
        val ids = selectedIds.value.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            libraryRepository.setFavorite(ids, favorite)
            selectedIds.value = emptySet()
        }
    }

    fun deleteSongs(songIds: List<Long>) {
        viewModelScope.launch {
            deferredDeleteSongIds = emptyList()
            when (val res = libraryRepository.deleteSongs(songIds)) {
                is DeleteSongsResult.Deleted -> {
                    actionMessage.value = "Deleted ${res.count} file(s)"
                    selectedIds.value = emptySet()
                }
                is DeleteSongsResult.RequiresConfirmation -> {
                    deferredDeleteSongIds = res.deferredSongIds
                    pendingDeleteRequest.value = PendingDeleteRequest(
                        intentSender = res.intentSender,
                        songIds = res.pendingSongIds,
                    )
                }
                is DeleteSongsResult.Error -> {
                    actionMessage.value = res.message
                }
            }
        }
    }

    fun onSystemDeleteConfirmed(songIds: List<Long>, approved: Boolean) {
        pendingDeleteRequest.value = null
        val remaining = deferredDeleteSongIds
        deferredDeleteSongIds = emptyList()
        if (!approved) {
            actionMessage.value = "Deletion cancelled"
            return
        }
        viewModelScope.launch {
            val removed = libraryRepository.confirmSongsDeleted(songIds)
            if (remaining.isNotEmpty()) {
                deleteSongs(remaining)
            } else {
                selectedIds.value = emptySet()
                actionMessage.value = "Deleted $removed audio file(s)"
            }
        }
    }

    fun renameSong(songId: Long, newFileName: String) {
        val trimmed = newFileName.trim()
        if (trimmed.isEmpty()) {
            actionMessage.value = "Enter a valid file name"
            return
        }
        viewModelScope.launch {
            when (val res = libraryRepository.renameSongFile(songId, trimmed)) {
                is AppResult.Success -> {
                    actionMessage.value = "Renamed to ${res.data.fileName}"
                }
                is AppResult.Error -> {
                    actionMessage.value = res.message
                }
            }
        }
    }

    fun loadDuplicates() {
        viewModelScope.launch {
            duplicateGroups.value = libraryRepository.findDuplicates()
        }
    }

    fun clearDuplicates() {
        duplicateGroups.value = emptyList()
    }

    fun toggleOnlyWithLyricsFilter() {
        onlyWithLyrics.update { !it }
    }

    fun consumePendingDeleteRequest() {
        pendingDeleteRequest.value = null
    }

    fun reportMessage(message: String) {
        actionMessage.value = message
    }

    fun clearActionMessage() {
        actionMessage.value = null
    }

    private data class CollectionsData(
        val albums: List<Album>,
        val artists: List<Artist>,
        val genres: List<Genre>,
        val folders: List<FolderItem>,
        val playlists: List<Playlist>,
    )

    private data class ControlData(
        val category: LibraryCategory,
        val sort: SortOrder,
        val drill: LibraryDrillDown,
        val selectedIds: Set<Long>,
        val dupes: List<List<Song>>,
    )

    private data class ExtrasData(
        val saf: Set<String>,
        val excluded: Set<String>,
        val message: String?,
        val pendingDelete: PendingDeleteRequest?,
        val songIdsWithLyrics: Set<Long>,
        val onlyWithLyrics: Boolean,
    )
}
