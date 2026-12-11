package com.sureshsoudararajan.yaazh.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchRoute(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenAlbum: (Album) -> Unit = {},
    onOpenArtist: (Artist) -> Unit = {},
    onOpenPlaylist: (Playlist) -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Keep TextFieldValue synchronously in Compose UI state so fast typing never races async StateFlow updates.
    var localQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(state.query, TextRange(state.query.length)))
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Search") },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                value = localQuery,
                onValueChange = { updated ->
                    localQuery = updated
                    viewModel.setQuery(updated.text)
                },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Songs, artists, albums, genres, filenames") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = "Search") },
                trailingIcon = {
                    if (localQuery.text.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                localQuery = TextFieldValue("")
                                viewModel.setQuery("")
                            },
                        ) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.submitQuery(localQuery.text) }),
                singleLine = true,
            )

            if (localQuery.text.isBlank()) {
                if (state.recentSearches.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = "Search local music",
                        subtitle = "Instant FTS4 search across titles, artists, albums, genres, filenames, and playlists.",
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Recent Searches", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = viewModel::clearSearchHistory) { Text("Clear all") }
                    }
                    LazyColumn {
                        items(state.recentSearches, key = { it }) { item ->
                            ListItem(
                                modifier = Modifier.clickable {
                                    localQuery = TextFieldValue(item, TextRange(item.length))
                                    viewModel.submitQuery(item)
                                },
                                leadingContent = { Icon(Icons.Rounded.History, contentDescription = null) },
                                headlineContent = { Text(item) },
                                trailingContent = {
                                    IconButton(onClick = { viewModel.deleteSearchHistoryItem(item) }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                    }
                                },
                            )
                        }
                    }
                }
            } else {
                val availableFormats = state.results.songs.map { it.audioFormat.displayName }.distinct()
                if (availableFormats.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = state.formatFilter == null,
                                onClick = { viewModel.setFormatFilter(null) },
                                label = { Text("All Formats") },
                            )
                        }
                        items(availableFormats) { fmt ->
                            FilterChip(
                                selected = state.formatFilter == fmt,
                                onClick = { viewModel.setFormatFilter(fmt) },
                                label = { Text(fmt) },
                            )
                        }
                    }
                }

                val hasAny = state.results.songs.isNotEmpty() ||
                    state.results.albums.isNotEmpty() ||
                    state.results.artists.isNotEmpty() ||
                    state.results.playlists.isNotEmpty()

                if (!hasAny) {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = "No results for \"${state.query}\"",
                        subtitle = "Try a different song title, artist, album, genre, or filename.",
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (state.results.songs.isNotEmpty()) {
                            item {
                                Text(
                                    "Songs (${state.results.songs.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            itemsIndexed(state.results.songs, key = { _, s -> "song_${s.id}" }) { idx, song ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.submitQuery(state.query)
                                        viewModel.playSongs(state.results.songs, idx)
                                    },
                                    leadingContent = { YaazhArtwork(song.artworkUri, song.album, size = 44.dp) },
                                    headlineContent = { Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = {
                                        Text("${song.artist} • ${song.audioFormat.displayName} • ${Formatters.formatDuration(song.durationMs)}")
                                    },
                                )
                            }
                        }

                        if (state.results.albums.isNotEmpty()) {
                            item {
                                Text(
                                    "Albums (${state.results.albums.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(state.results.albums, key = { "album_${it.id}" }) { album ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.submitQuery(state.query)
                                        onOpenAlbum(album)
                                    },
                                    leadingContent = { YaazhArtwork(album.artworkUri, album.name, size = 44.dp) },
                                    headlineContent = { Text(album.name) },
                                    supportingContent = { Text("${album.artist} • ${album.songCount} songs") },
                                )
                            }
                        }

                        if (state.results.artists.isNotEmpty()) {
                            item {
                                Text(
                                    "Artists (${state.results.artists.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(state.results.artists, key = { "artist_${it.id}" }) { artist ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.submitQuery(state.query)
                                        onOpenArtist(artist)
                                    },
                                    leadingContent = { YaazhArtwork(artist.artworkUri, artist.name, size = 44.dp) },
                                    headlineContent = { Text(artist.name) },
                                    supportingContent = { Text("${artist.songCount} songs") },
                                )
                            }
                        }

                        if (state.results.playlists.isNotEmpty()) {
                            item {
                                Text(
                                    "Playlists (${state.results.playlists.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(state.results.playlists, key = { "pl_${it.id}" }) { pl ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        viewModel.submitQuery(state.query)
                                        onOpenPlaylist(pl)
                                    },
                                    headlineContent = { Text(pl.name) },
                                    supportingContent = { Text("${pl.songCount} songs") },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
