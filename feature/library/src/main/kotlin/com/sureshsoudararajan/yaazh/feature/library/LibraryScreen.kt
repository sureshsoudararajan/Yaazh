package com.sureshsoudararajan.yaazh.feature.library

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.ListDensity
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import java.io.File
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork
import com.sureshsoudararajan.yaazh.core.ui.theme.LocalAppearancePreferences

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryRoute(
    modifier: Modifier = Modifier,
    onOpenMetadataEditor: (Song) -> Unit = {},
    onOpenPlaylist: (Playlist) -> Unit = {},
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val appearance = LocalAppearancePreferences.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasAllFilesAccess by remember(state.supportsAllFilesAccess) {
        mutableStateOf(
            !state.supportsAllFilesAccess ||
                Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                Environment.isExternalStorageManager(),
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.supportsAllFilesAccess) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED
                hasAllFilesAccess = !state.supportsAllFilesAccess ||
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                    Environment.isExternalStorageManager()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        if (granted) viewModel.scanLibrary(forceRebuild = false)
    }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }.onFailure {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            viewModel.addSafFolder(uri.toString())
        }
    }

    var activeDeleteSongIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    val deleteConfirmationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val approved = result.resultCode == Activity.RESULT_OK
        viewModel.onSystemDeleteConfirmed(activeDeleteSongIds.toList(), approved)
        activeDeleteSongIds = longArrayOf()
    }

    LaunchedEffect(state.pendingDeleteRequest) {
        val pending = state.pendingDeleteRequest ?: return@LaunchedEffect
        val sender = pending.intentSender as? IntentSender ?: run {
            viewModel.consumePendingDeleteRequest()
            return@LaunchedEffect
        }
        activeDeleteSongIds = pending.songIds.toLongArray()
        viewModel.consumePendingDeleteRequest()
        runCatching {
            deleteConfirmationLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }.onFailure {
            activeDeleteSongIds = longArrayOf()
            viewModel.reportMessage("Could not launch system deletion prompt.")
        }
    }

    LaunchedEffect(state.actionMessage) {
        state.actionMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearActionMessage()
        }
    }

    val hidden = appearance.hiddenLibraryCategories
    val visibleCategories = LibraryCategory.entries.filterNot { it in hidden }
    var showSortMenu by rememberSaveable { mutableStateOf(false) }
    var showToolsMenu by rememberSaveable { mutableStateOf(false) }
    var songDetailsTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renameInput by rememberSaveable { mutableStateOf("") }
    var pendingDeleteSongIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    var showDuplicatesDialog by rememberSaveable { mutableStateOf(false) }

    val songDetailsTarget = remember(songDetailsTargetId, state.songs, state.drillDownSongs) {
        songDetailsTargetId?.let { id ->
            state.drillDownSongs.firstOrNull { it.id == id } ?: state.songs.firstOrNull { it.id == id }
        }
    }
    val renameTarget = remember(renameTargetId, state.songs, state.drillDownSongs) {
        renameTargetId?.let { id ->
            state.drillDownSongs.firstOrNull { it.id == id } ?: state.songs.firstOrNull { it.id == id }
        }
    }

    val inSelectionMode = state.selectedSongIds.isNotEmpty()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    title = { Text("${state.selectedSongIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = viewModel::clearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = { viewModel.favoriteSelected(true) }) {
                            Icon(Icons.Rounded.Favorite, contentDescription = "Favorite selected")
                        }
                        IconButton(
                            onClick = {
                                val songs = (if (state.drillDown is LibraryDrillDown.None) state.songs else state.drillDownSongs)
                                    .filter { it.id in state.selectedSongIds }
                                viewModel.addToQueue(songs)
                                viewModel.clearSelection()
                            },
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "Add to queue")
                        }
                        IconButton(
                            onClick = {
                                pendingDeleteSongIds = (if (state.drillDown is LibraryDrillDown.None) state.songs else state.drillDownSongs)
                                    .filter { it.id in state.selectedSongIds }
                                    .map { it.id }
                                    .toLongArray()
                            },
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete selected")
                        }
                    },
                )
            } else {
                val title = when (val d = state.drillDown) {
                    is LibraryDrillDown.AlbumSongs -> d.album.name
                    is LibraryDrillDown.ArtistDetail -> d.artist.name
                    is LibraryDrillDown.GenreSongs -> d.genre.name
                    is LibraryDrillDown.FolderSongs -> d.folder.displayName
                    LibraryDrillDown.None -> "Library"
                }
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (state.drillDown != LibraryDrillDown.None) {
                            IconButton(onClick = viewModel::closeDrillDown) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { safFolderLauncher.launch(null) }) {
                            Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Add SAF folder")
                        }
                        IconButton(onClick = { viewModel.scanLibrary(forceRebuild = false) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Scan library")
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                if (order == state.sortOrder) "✓ ${order.displayName}" else order.displayName,
                                            )
                                        },
                                        onClick = {
                                            viewModel.setSortOrder(order)
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { showToolsMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Library tools")
                            }
                            DropdownMenu(expanded = showToolsMenu, onDismissRequest = { showToolsMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Rebuild Music Database") },
                                    onClick = {
                                        showToolsMenu = false
                                        viewModel.scanLibrary(forceRebuild = true)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Find Duplicate Files") },
                                    onClick = {
                                        showToolsMenu = false
                                        viewModel.loadDuplicates()
                                        showDuplicatesDialog = true
                                    },
                                )
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!hasPermission) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Audio permission needed", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Allow local audio access to index MediaStore songs, or pick folders via SAF.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(onClick = { permissionLauncher.launch(audioPermission) }) {
                            Text("Grant")
                        }
                    }
                }
            } else if (state.supportsAllFilesAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccess) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable All Files Access", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Allows deleting and renaming audio files without repeated system confirmation popups.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                )
                                runCatching { context.startActivity(intent) }.onFailure {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                }
                            },
                        ) {
                            Text("Allow")
                        }
                    }
                }
            }

            if (state.scanProgress.isScanning) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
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
                    Text(
                        text = "Scanning ${state.scanProgress.scannedCount}/${state.scanProgress.totalCount}: ${state.scanProgress.currentFile}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (state.drillDown == LibraryDrillDown.None) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visibleCategories, key = { it.name }) { category ->
                        FilterChip(
                            selected = category == state.selectedCategory,
                            onClick = { viewModel.selectCategory(category) },
                            label = { Text(category.displayName) },
                        )
                    }
                }
            }

            when (state.drillDown) {
                is LibraryDrillDown.AlbumSongs,
                is LibraryDrillDown.GenreSongs,
                is LibraryDrillDown.FolderSongs,
                -> {
                    SongListContent(
                        songs = state.drillDownSongs,
                        selectedIds = state.selectedSongIds,
                        songIdsWithLyrics = state.songIdsWithLyrics,
                        onlyWithLyrics = state.onlyWithLyrics,
                        density = appearance.listDensity,
                        onToggleOnlyWithLyrics = viewModel::toggleOnlyWithLyricsFilter,
                        onPlay = viewModel::playSongs,
                        onLongPress = viewModel::toggleSelection,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onPlayNext = { viewModel.playNext(listOf(it)) },
                        onAddToQueue = { viewModel.addToQueue(listOf(it)) },
                        onShowDetails = { songDetailsTargetId = it.id },
                        onEditMetadata = onOpenMetadataEditor,
                        onRename = { song ->
                            renameTargetId = song.id
                            renameInput = song.fileName.ifBlank { song.title }
                        },
                        onDelete = { pendingDeleteSongIds = longArrayOf(it.id) },
                        onShare = { song -> shareSongFile(context, song, viewModel::reportMessage) },
                    )
                }

                is LibraryDrillDown.ArtistDetail -> {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        if (state.drillDownAlbums.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Albums",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    items(state.drillDownAlbums, key = { "${it.id}_${it.name}" }) { album ->
                                        Column(
                                            modifier = Modifier
                                                .width(120.dp)
                                                .clickable { viewModel.openDrillDown(LibraryDrillDown.AlbumSongs(album)) },
                                        ) {
                                            YaazhArtwork(album.artworkUri, album.name, size = 120.dp)
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${album.songCount} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Text(
                                text = "All Tracks",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        itemsIndexed(state.drillDownSongs, key = { _, s -> s.id }) { idx, song ->
                            SongRow(
                                song = song,
                                selected = song.id in state.selectedSongIds,
                                hasLyrics = song.id in state.songIdsWithLyrics,
                                density = appearance.listDensity,
                                onClick = {
                                    if (inSelectionMode) viewModel.toggleSelection(song.id)
                                    else viewModel.playSongs(state.drillDownSongs, idx)
                                },
                                onLongClick = { viewModel.toggleSelection(song.id) },
                                onToggleFavorite = { viewModel.toggleFavorite(song.id) },
                                onPlayNext = { viewModel.playNext(listOf(song)) },
                                onAddToQueue = { viewModel.addToQueue(listOf(song)) },
                                onShowDetails = { songDetailsTargetId = song.id },
                                onEditMetadata = { onOpenMetadataEditor(song) },
                                onRename = {
                                    renameTargetId = song.id
                                    renameInput = song.fileName.ifBlank { song.title }
                                },
                                onDelete = { pendingDeleteSongIds = longArrayOf(song.id) },
                                onShare = { shareSongFile(context, song, viewModel::reportMessage) },
                            )
                        }
                    }
                }

                LibraryDrillDown.None -> when (state.selectedCategory) {
                    LibraryCategory.ALBUMS, LibraryCategory.ALBUMS_BY_ARTIST -> {
                        if (state.albums.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Album,
                                title = "No albums found",
                                subtitle = "Scan your library to populate albums.",
                                actionLabel = "Scan",
                                onActionClick = { viewModel.scanLibrary(false) },
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(appearance.gridColumns),
                                contentPadding = PaddingValues(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(state.albums, key = { "${it.id}_${it.name}" }) { album ->
                                    Card(
                                        modifier = Modifier.clickable {
                                            viewModel.openDrillDown(LibraryDrillDown.AlbumSongs(album))
                                        },
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            YaazhArtwork(album.artworkUri, album.name, size = 140.dp)
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(album.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    LibraryCategory.ARTISTS -> {
                        if (state.artists.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Person,
                                title = "No artists found",
                                subtitle = "Scan your library to group tracks by artist.",
                            )
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(state.artists, key = { "${it.id}_${it.name}" }) { artist ->
                                    ListItem(
                                        headlineContent = { Text(artist.name) },
                                        supportingContent = { Text("${artist.albumCount} albums • ${artist.songCount} songs") },
                                        leadingContent = { YaazhArtwork(artist.artworkUri, artist.name, size = 48.dp) },
                                        modifier = Modifier.clickable {
                                            viewModel.openDrillDown(LibraryDrillDown.ArtistDetail(artist))
                                        },
                                    )
                                }
                            }
                        }
                    }

                    LibraryCategory.GENRES -> {
                        if (state.genres.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.FolderOpen,
                                title = "No genres found",
                                subtitle = "Tracks with genre metadata will appear here.",
                            )
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(state.genres, key = { it.name }) { genre ->
                                    ListItem(
                                        headlineContent = { Text(genre.name) },
                                        supportingContent = { Text("${genre.songCount} songs • ${Formatters.formatDuration(genre.totalDurationMs)}") },
                                        modifier = Modifier.clickable {
                                            viewModel.openDrillDown(LibraryDrillDown.GenreSongs(genre))
                                        },
                                    )
                                }
                            }
                        }
                    }

                    LibraryCategory.FOLDERS -> {
                        if (state.folders.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.Folder,
                                title = "No folders indexed",
                                subtitle = "Use the folder+ icon above to add directories via Storage Access Framework.",
                                actionLabel = "Add Folder",
                                onActionClick = { safFolderLauncher.launch(null) },
                            )
                        } else {
                            LazyColumn(modifier = Modifier.fillMaxSize()) {
                                items(state.folders, key = { it.path }) { folder ->
                                    ListItem(
                                        headlineContent = { Text(folder.displayName) },
                                        supportingContent = {
                                            Text("${folder.songCount} songs • ${Formatters.formatFileSize(folder.totalSizeBytes)}")
                                        },
                                        leadingContent = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                                        trailingContent = {
                                            TextButton(onClick = { viewModel.excludeFolder(folder.path) }) {
                                                Text("Exclude")
                                            }
                                        },
                                        modifier = Modifier.clickable {
                                            viewModel.openDrillDown(LibraryDrillDown.FolderSongs(folder))
                                        },
                                    )
                                }
                            }
                        }
                    }

                    LibraryCategory.PLAYLISTS -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(state.playlists, key = { it.id }) { pl ->
                                ListItem(
                                    headlineContent = { Text(pl.name) },
                                    supportingContent = { Text("${pl.songCount} songs") },
                                    leadingContent = { YaazhArtwork(pl.artworkUri, pl.name, size = 48.dp) },
                                    modifier = Modifier.clickable { onOpenPlaylist(pl) },
                                )
                            }
                        }
                    }

                    else -> {
                        if (state.songs.isEmpty()) {
                            EmptyStateCard(
                                icon = Icons.Rounded.FolderOpen,
                                title = "No songs in ${state.selectedCategory.displayName}",
                                subtitle = "Tap Scan to discover MP3, FLAC, Opus, WAV, APE, WavPack, DSD, ALAC, and other local audio files.",
                                actionLabel = "Scan Library",
                                onActionClick = { viewModel.scanLibrary(false) },
                            )
                        } else {
                            SongListContent(
                                songs = state.songs,
                                selectedIds = state.selectedSongIds,
                                songIdsWithLyrics = state.songIdsWithLyrics,
                                onlyWithLyrics = state.onlyWithLyrics,
                                density = appearance.listDensity,
                                onToggleOnlyWithLyrics = viewModel::toggleOnlyWithLyricsFilter,
                                onPlay = viewModel::playSongs,
                                onLongPress = viewModel::toggleSelection,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onPlayNext = { viewModel.playNext(listOf(it)) },
                                onAddToQueue = { viewModel.addToQueue(listOf(it)) },
                                onShowDetails = { songDetailsTargetId = it.id },
                                onEditMetadata = onOpenMetadataEditor,
                                onRename = { song ->
                                    renameTargetId = song.id
                                    renameInput = song.fileName.ifBlank { song.title }
                                },
                                onDelete = { pendingDeleteSongIds = longArrayOf(it.id) },
                                onShare = { song -> shareSongFile(context, song, viewModel::reportMessage) },
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { song ->
        AlertDialog(
            onDismissRequest = { renameTargetId = null },
            title = { Text("Rename Audio File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Original: ${song.fileName.ifBlank { song.title }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = { renameInput = it },
                        singleLine = true,
                        label = { Text("File name (keeps extension if omitted)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameSong(song.id, renameInput)
                        renameTargetId = null
                    },
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetId = null }) { Text("Cancel") }
            },
        )
    }

    songDetailsTarget?.let { song ->
        AlertDialog(
            onDismissRequest = { songDetailsTargetId = null },
            title = { Text(song.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Artist: ${song.artist}")
                    Text("Album: ${song.album}")
                    if (song.albumArtist.isNotBlank()) Text("Album Artist: ${song.albumArtist}")
                    if (song.genre.isNotBlank()) Text("Genre: ${song.genre}")
                    if (song.year > 0) Text("Year: ${song.year}")
                    if (song.trackNumber > 0) Text("Track: ${song.trackNumber}")
                    Text("Duration: ${Formatters.formatDuration(song.durationMs)}")
                    Text("Size: ${Formatters.formatFileSize(song.fileSizeBytes)}")
                    Text("Format: ${song.audioFormat.displayName} (${song.codec})")
                    if (song.bitrateKbps > 0) Text("Bitrate: ${song.bitrateKbps} kbps")
                    if (song.sampleRateHz > 0) Text("Sample Rate: ${Formatters.formatSampleRate(song.sampleRateHz)}")
                    song.bitDepth?.let { Text("Bit Depth: $it-bit") }
                    Text("Location: ${song.filePath.ifBlank { song.contentUri }}")
                }
            },
            confirmButton = {
                TextButton(onClick = { songDetailsTargetId = null }) { Text("Close") }
            },
        )
    }

    if (pendingDeleteSongIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDeleteSongIds = longArrayOf() },
            title = { Text("Delete ${pendingDeleteSongIds.size} audio file(s)?") },
            text = { Text("This permanently removes the selected local audio file(s) where storage permissions permit.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSongs(pendingDeleteSongIds.toList())
                        pendingDeleteSongIds = longArrayOf()
                    },
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSongIds = longArrayOf() }) { Text("Cancel") }
            },
        )
    }

    if (showDuplicatesDialog) {
        AlertDialog(
            onDismissRequest = {
                showDuplicatesDialog = false
                viewModel.clearDuplicates()
            },
            title = { Text("Duplicate Audio Files (${state.duplicateGroups.size} groups)") },
            text = {
                if (state.duplicateGroups.isEmpty()) {
                    Text("No duplicate tracks detected in your library.")
                } else {
                    LazyColumn(modifier = Modifier.height(260.dp)) {
                        items(state.duplicateGroups) { group ->
                            val first = group.first()
                            ListItem(
                                headlineContent = { Text("${first.title} (${group.size} copies)") },
                                supportingContent = { Text(group.joinToString("\n") { it.filePath.ifBlank { it.contentUri } }) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDuplicatesDialog = false
                        viewModel.clearDuplicates()
                    },
                ) { Text("Close") }
            },
        )
    }
}

@Composable
private fun SongListContent(
    songs: List<Song>,
    selectedIds: Set<Long>,
    songIdsWithLyrics: Set<Long>,
    onlyWithLyrics: Boolean,
    density: ListDensity,
    onToggleOnlyWithLyrics: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onLongPress: (Long) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onShowDetails: (Song) -> Unit,
    onEditMetadata: (Song) -> Unit,
    onRename: (Song) -> Unit,
    onDelete: (Song) -> Unit,
    onShare: (Song) -> Unit,
) {
    val lyricsCount = remember(songs, songIdsWithLyrics) {
        songs.count { it.id in songIdsWithLyrics }
    }
    val displayedSongs = remember(songs, songIdsWithLyrics, onlyWithLyrics) {
        if (onlyWithLyrics) songs.filter { it.id in songIdsWithLyrics } else songs
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        if (songs.isNotEmpty()) {
            item {
                val totalMs = remember(displayedSongs) { displayedSongs.sumOf { it.durationMs } }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${displayedSongs.size} tracks",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "${Formatters.formatDuration(totalMs)} • $lyricsCount with lyrics",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { if (displayedSongs.isNotEmpty()) onPlay(displayedSongs, 0) },
                                    enabled = displayedSongs.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Play")
                                }
                                OutlinedButton(
                                    onClick = { if (displayedSongs.isNotEmpty()) onPlay(displayedSongs.shuffled(), 0) },
                                    enabled = displayedSongs.isNotEmpty(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Icon(Icons.Rounded.Shuffle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Shuffle")
                                }
                            }
                        }
                        if (lyricsCount > 0 || onlyWithLyrics) {
                            FilterChip(
                                selected = onlyWithLyrics,
                                onClick = onToggleOnlyWithLyrics,
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                label = {
                                    Text(
                                        if (onlyWithLyrics) "Showing songs with lyrics ($lyricsCount)"
                                        else "Lyrics available ($lyricsCount)",
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        if (onlyWithLyrics && displayedSongs.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Rounded.Lyrics,
                    title = "No songs with lyrics yet",
                    subtitle = "Fetch lyrics from Now Playing or Home, or import .LRC files to see them here.",
                    actionLabel = "Show All",
                    onActionClick = onToggleOnlyWithLyrics,
                )
            }
        }
        itemsIndexed(displayedSongs, key = { _, song -> song.id }) { index, song ->
            SongRow(
                song = song,
                selected = song.id in selectedIds,
                hasLyrics = song.id in songIdsWithLyrics,
                density = density,
                onClick = {
                    if (selectedIds.isNotEmpty()) onLongPress(song.id) else onPlay(displayedSongs, index)
                },
                onLongClick = { onLongPress(song.id) },
                onToggleFavorite = { onToggleFavorite(song.id) },
                onPlayNext = { onPlayNext(song) },
                onAddToQueue = { onAddToQueue(song) },
                onShowDetails = { onShowDetails(song) },
                onEditMetadata = { onEditMetadata(song) },
                onRename = { onRename(song) },
                onDelete = { onDelete(song) },
                onShare = { onShare(song) },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongRow(
    song: Song,
    selected: Boolean,
    hasLyrics: Boolean = false,
    density: ListDensity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onShowDetails: () -> Unit,
    onEditMetadata: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val artSize = when (density) {
        ListDensity.COMPACT -> 40.dp
        ListDensity.STANDARD -> 48.dp
        ListDensity.COMFORTABLE -> 56.dp
    }
    val specs = Formatters.formatAudioSpecs(
        formatName = song.audioFormat.displayName,
        bitDepth = song.bitDepth,
        sampleRateHz = song.sampleRateHz,
        bitrateKbps = song.bitrateKbps,
    )

    ListItem(
        modifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
        ),
        tonalElevation = if (selected) 6.dp else 0.dp,
        leadingContent = {
            YaazhArtwork(
                artworkUri = song.artworkUri,
                contentDescription = song.album,
                size = artSize,
            )
        },
        headlineContent = {
            Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${song.artist} • ${song.album}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val showSpecs = density != ListDensity.COMPACT && specs.isNotBlank()
                if (showSpecs || hasLyrics) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showSpecs) {
                            Text(
                                text = "$specs • ${Formatters.formatDuration(song.durationMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (hasLyrics) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = "Lyrics available",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.semantics {
                        stateDescription = if (song.isFavorite) "Favorite" else "Not favorite"
                    },
                ) {
                    Icon(
                        imageVector = if (song.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Play Next") }, onClick = { menuExpanded = false; onPlayNext() })
                        DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuExpanded = false; onAddToQueue() })
                        DropdownMenuItem(text = { Text("Edit Metadata") }, onClick = { menuExpanded = false; onEditMetadata() })
                        DropdownMenuItem(
                            text = { Text("Rename File") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() },
                        )
                        DropdownMenuItem(text = { Text("File Details") }, onClick = { menuExpanded = false; onShowDetails() })
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = { menuExpanded = false; onShare() },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menuExpanded = false; onDelete() },
                        )
                    }
                }
            }
        },
    )
}

private fun shareSongFile(
    context: Context,
    song: Song,
    onError: (String) -> Unit,
) {
    val shareUri = when {
        song.contentUri.startsWith("content://") -> song.contentUri.toUri()
        else -> {
            val localPath = when {
                song.filePath.startsWith("/") -> song.filePath
                song.contentUri.startsWith("file://") -> Uri.parse(song.contentUri).path
                else -> null
            }
            val file = localPath?.let(::File)?.takeIf { it.exists() && it.isFile }
            if (file != null) {
                runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }.getOrNull()
            } else {
                null
            }
        }
    }
    if (shareUri == null) {
        onError("Cannot share this audio file")
        return
    }
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = song.mimeType.ifBlank { "audio/*" }
        putExtra(Intent.EXTRA_STREAM, shareUri)
        clipData = ClipData.newRawUri(song.title, shareUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching {
        context.startActivity(Intent.createChooser(shareIntent, "Share ${song.title}"))
    }.onFailure {
        onError("No app available to share this audio file")
    }
}
