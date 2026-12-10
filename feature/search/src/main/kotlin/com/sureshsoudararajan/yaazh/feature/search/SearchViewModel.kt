package com.sureshsoudararajan.yaazh.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchResults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val sortOrder: SortOrder = SortOrder.TITLE_ASC,
    val formatFilter: String? = null,
    val results: SearchResults = SearchResults(),
    val recentSearches: List<String> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val playbackRepository: PlaybackRepository,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val sortOrderFlow = MutableStateFlow(SortOrder.TITLE_ASC)
    private val formatFilterFlow = MutableStateFlow<String?>(null)

    private val rawResultsFlow = queryFlow
        .debounce(120L)
        .flatMapLatest { q -> searchRepository.search(q) }

    val uiState: StateFlow<SearchUiState> = combine(
        queryFlow,
        sortOrderFlow,
        formatFilterFlow,
        rawResultsFlow,
        searchRepository.observeRecentSearches(),
    ) { query, sort, formatFilter, results, recent ->
        val filteredSongs = results.songs
            .let { list ->
                if (formatFilter == null) list else list.filter { it.audioFormat.displayName == formatFilter }
            }
            .let { list ->
                when (sort) {
                    SortOrder.TITLE_ASC -> list.sortedBy { it.title.lowercase() }
                    SortOrder.TITLE_DESC -> list.sortedByDescending { it.title.lowercase() }
                    SortOrder.ARTIST_ASC -> list.sortedBy { it.artist.lowercase() }
                    SortOrder.ALBUM_ASC -> list.sortedBy { it.album.lowercase() }
                    SortOrder.DURATION_DESC -> list.sortedByDescending { it.durationMs }
                    SortOrder.DATE_ADDED_DESC -> list.sortedByDescending { it.dateAddedSec }
                    SortOrder.PLAY_COUNT_DESC -> list.sortedByDescending { it.playCount }
                    SortOrder.YEAR_DESC -> list.sortedByDescending { it.year }
                    SortOrder.SIZE_DESC -> list.sortedByDescending { it.fileSizeBytes }
                }
            }
        SearchUiState(
            query = query,
            sortOrder = sort,
            formatFilter = formatFilter,
            results = results.copy(songs = filteredSongs),
            recentSearches = recent,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState(),
    )

    fun setQuery(q: String) {
        queryFlow.value = q
    }

    fun submitQuery(q: String) {
        queryFlow.value = q
        if (q.isNotBlank()) {
            viewModelScope.launch { searchRepository.saveSearchQuery(q) }
        }
    }

    fun setSortOrder(order: SortOrder) {
        sortOrderFlow.value = order
    }

    fun setFormatFilter(formatName: String?) {
        formatFilterFlow.value = formatName
    }

    fun deleteSearchHistoryItem(q: String) {
        viewModelScope.launch { searchRepository.deleteSearchQuery(q) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { searchRepository.clearSearchHistory() }
    }

    fun playSongs(songs: List<Song>, index: Int) = playbackRepository.playSongs(songs, index)
}
