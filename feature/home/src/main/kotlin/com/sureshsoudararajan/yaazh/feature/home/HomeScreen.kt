package com.sureshsoudararajan.yaazh.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.HomeSection
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.SectionHeader
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeRoute(
    onOpenSearch: () -> Unit = {},
    onOpenLibrary: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenAlbum: (Album) -> Unit = {},
    onOpenArtist: (Artist) -> Unit = {},
    onOpenPlaylist: (Playlist) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Late night listening"
    }

    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text(text = greeting)
                        Text(
                            text = if (state.totalSongCount > 0) {
                                "${state.totalSongCount} offline tracks ready"
                            } else {
                                "Yaazh Offline Music"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    AssistChip(
                        onClick = viewModel::fetchLibraryLyrics,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = "Fetch Lyrics",
                                modifier = Modifier.size(18.dp),
                            )
                        },
                        label = {
                            val batch = state.lyricsBatchProgress
                            Text(
                                if (batch.isRunning) {
                                    "${batch.processed}/${batch.total}"
                                } else {
                                    "Fetch Lyrics"
                                },
                            )
                        },
                    )
                    IconButton(onClick = viewModel::scanLibrary) {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Scan library")
                    }
                    IconButton(onClick = onOpenEqualizer) {
                        Icon(imageVector = Icons.Rounded.Tune, contentDescription = "Equalizer")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Surface(
                    onClick = onOpenSearch,
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Search songs, artists, albums, genres…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (state.scanProgress.isScanning) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                        LinearProgressIndicator(
                            progress = {
                                if (state.scanProgress.totalCount > 0) {
                                    state.scanProgress.scannedCount.toFloat() / state.scanProgress.totalCount
                                } else {
                                    0f
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Scanning ${state.scanProgress.scannedCount}/${state.scanProgress.totalCount}: ${state.scanProgress.currentFile}",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (state.lyricsBatchProgress.isRunning) {
                item {
                    val batch = state.lyricsBatchProgress
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LinearProgressIndicator(
                                progress = {
                                    if (batch.total > 0) batch.processed.toFloat() / batch.total else 0f
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "Fetching lyrics ${batch.processed}/${batch.total} (${batch.found} found): ${batch.currentTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (batch.isPaused) {
                                            viewModel.resumeBatchLyricsFetch()
                                        } else {
                                            viewModel.pauseBatchLyricsFetch()
                                        }
                                    },
                                ) {
                                    Text(if (batch.isPaused) "Resume" else "Pause")
                                }
                                TextButton(onClick = viewModel::cancelBatchLyricsFetch) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "Ready to Listen",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = "${state.totalSongCount} tracks • ${state.albums.size} albums • ${state.artists.size} artists",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = viewModel::shuffleAll) {
                                Icon(imageVector = Icons.Rounded.Shuffle, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle")
                            }
                            OutlinedButton(onClick = onOpenLibrary) {
                                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Library")
                            }
                            OutlinedButton(onClick = onOpenEqualizer) {
                                Icon(imageVector = Icons.Rounded.Tune, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("EQ")
                            }
                        }
                    }
                }
            }

            if (state.totalSongCount == 0) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.LibraryMusic,
                        title = "Your offline library is empty",
                        subtitle = "Open Library to grant audio access or add music folders via Storage Access Framework, then scan your device.",
                        actionLabel = "Scan Now",
                        onActionClick = viewModel::scanLibrary,
                    )
                }
            } else {
                state.visibleSections.forEach { section ->
                    when (section) {
                        HomeSection.RECENTLY_PLAYED -> if (state.recentlyPlayed.isNotEmpty()) {
                            item(key = section.name) {
                                SongCarouselSection("Recently Played", state.recentlyPlayed, viewModel::playSongs)
                            }
                        }
                        HomeSection.RECENTLY_ADDED -> if (state.recentlyAdded.isNotEmpty()) {
                            item(key = section.name) {
                                SongCarouselSection("Recently Added", state.recentlyAdded, viewModel::playSongs)
                            }
                        }
                        HomeSection.MOST_PLAYED -> if (state.mostPlayed.isNotEmpty()) {
                            item(key = section.name) {
                                SongCarouselSection("Frequently Played", state.mostPlayed, viewModel::playSongs)
                            }
                        }
                        HomeSection.FAVORITES -> if (state.favorites.isNotEmpty()) {
                            item(key = section.name) {
                                SongCarouselSection("Favorite Songs", state.favorites, viewModel::playSongs)
                            }
                        }
                        HomeSection.RECENT_PLAYLISTS -> if (state.recentPlaylists.isNotEmpty()) {
                            item(key = section.name) {
                                PlaylistCarouselSection("Playlists", state.recentPlaylists, onOpenPlaylist)
                            }
                        }
                        HomeSection.ALBUMS -> if (state.albums.isNotEmpty()) {
                            item(key = section.name) {
                                AlbumCarouselSection("Albums", state.albums, onOpenAlbum)
                            }
                        }
                        HomeSection.ARTISTS -> if (state.artists.isNotEmpty()) {
                            item(key = section.name) {
                                ArtistCarouselSection("Artists", state.artists, onOpenArtist)
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.showOnlineLyricsPrompt) {
        AlertDialog(
            onDismissRequest = viewModel::dismissOnlineLyricsPrompt,
            title = { Text("Enable Online Lyrics?") },
            text = {
                Text(
                    "Online lyrics lookup is currently disabled. Allow Yaazh to contact LRCLIB to fetch missing lyrics for your library? You can change this anytime in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmOnlineLyricsFetch) {
                    Text("Allow & Fetch")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissOnlineLyricsPrompt) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SongCarouselSection(
    title: String,
    songs: List<Song>,
    onPlay: (List<Song>, Int) -> Unit,
) {
    Column {
        SectionHeader(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                Card(
                    modifier = Modifier
                        .width(136.dp)
                        .clickable { onPlay(songs, index) },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        YaazhArtwork(
                            artworkUri = song.artworkUri,
                            contentDescription = song.album,
                            size = 116.dp,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistCarouselSection(
    title: String,
    playlists: List<Playlist>,
    onClick: (Playlist) -> Unit,
) {
    Column {
        SectionHeader(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Card(
                    modifier = Modifier
                        .width(148.dp)
                        .clickable { onClick(playlist) },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        YaazhArtwork(
                            artworkUri = playlist.artworkUri,
                            contentDescription = playlist.name,
                            size = 124.dp,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${playlist.songCount} songs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumCarouselSection(title: String, albums: List<Album>, onClick: (Album) -> Unit) {
    Column {
        SectionHeader(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(albums, key = { "${it.id}_${it.name}" }) { album ->
                Column(
                    modifier = Modifier
                        .width(124.dp)
                        .clickable { onClick(album) },
                ) {
                    YaazhArtwork(artworkUri = album.artworkUri, contentDescription = album.name, size = 124.dp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(album.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ArtistCarouselSection(title: String, artists: List<Artist>, onClick: (Artist) -> Unit) {
    Column {
        SectionHeader(title = title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(artists, key = { "${it.id}_${it.name}" }) { artist ->
                Card(
                    modifier = Modifier
                        .width(114.dp)
                        .clickable { onClick(artist) },
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        YaazhArtwork(
                            artworkUri = artist.artworkUri,
                            contentDescription = artist.name,
                            size = 90.dp,
                            cornerRadius = 45.dp,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(artist.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${artist.songCount} tracks", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
