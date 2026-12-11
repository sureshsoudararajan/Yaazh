package com.sureshsoudararajan.yaazh.feature.playlist

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistType
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistRoute(
    modifier: Modifier = Modifier,
    viewModel: PlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showSmartDialog by rememberSaveable { mutableStateOf(false) }
    var showAddSongsDialog by rememberSaveable { mutableStateOf(false) }
    var renameTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    var smartType by rememberSaveable { mutableStateOf(SmartPlaylistType.RECENTLY_ADDED) }
    var smartFilter by rememberSaveable { mutableStateOf("") }

    val renameTarget = remember(renameTargetId, state.playlists, state.selectedPlaylist) {
        renameTargetId?.let { id ->
            state.selectedPlaylist?.takeIf { it.id == id }
                ?: state.playlists.firstOrNull { it.id == id }
        }
    }
    val deleteTarget = remember(deleteTargetId, state.playlists, state.selectedPlaylist) {
        deleteTargetId?.let { id ->
            state.selectedPlaylist?.takeIf { it.id == id }
                ?: state.playlists.firstOrNull { it.id == id }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val baseName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Imported Playlist"
            viewModel.importM3u(uri.toString(), baseName)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
    ) { uri: Uri? ->
        val pl = state.selectedPlaylist
        if (uri != null && pl != null) {
            viewModel.exportM3u(pl.id, uri.toString())
        }
    }

    val selected = state.selectedPlaylist

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (selected != null) {
                TopAppBar(
                    title = { Text(selected.name) },
                    navigationIcon = {
                        IconButton(onClick = viewModel::closePlaylist) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (state.selectedPlaylistSongs.isNotEmpty()) {
                            IconButton(onClick = { viewModel.playSongs(state.selectedPlaylistSongs, 0) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play all")
                            }
                        }
                        if (!selected.isSmart) {
                            IconButton(onClick = { showAddSongsDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add songs")
                            }
                            IconButton(
                                onClick = {
                                    nameInput = selected.name
                                    renameTargetId = selected.id
                                },
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Rename playlist")
                            }
                        }
                        IconButton(onClick = { exportLauncher.launch("${selected.name}.m3u8") }) {
                            Icon(Icons.Rounded.FileUpload, contentDescription = "Export M3U8")
                        }
                        IconButton(onClick = { deleteTargetId = selected.id }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = { Text("Playlists") },
                    actions = {
                        IconButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Rounded.FileDownload, contentDescription = "Import M3U/M3U8")
                        }
                        IconButton(
                            onClick = {
                                nameInput = ""
                                smartFilter = ""
                                showSmartDialog = true
                            },
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = "Create smart playlist")
                        }
                        IconButton(
                            onClick = {
                                nameInput = ""
                                showCreateDialog = true
                            },
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Create playlist")
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        if (selected != null) {
            if (state.selectedPlaylistSongs.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    title = "Playlist is empty",
                    subtitle = if (selected.isSmart) "No library songs currently match this smart rule." else "Tap + to add songs to this playlist.",
                    modifier = Modifier.padding(innerPadding),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    itemsIndexed(state.selectedPlaylistSongs, key = { _, s -> s.id }) { idx, song ->
                        ListItem(
                            modifier = Modifier.clickable { viewModel.playSongs(state.selectedPlaylistSongs, idx) },
                            leadingContent = { YaazhArtwork(song.artworkUri, song.album, size = 46.dp) },
                            headlineContent = { Text(song.title) },
                            supportingContent = { Text("${song.artist} • ${Formatters.formatDuration(song.durationMs)}") },
                            trailingContent = {
                                if (!selected.isSmart) {
                                    Row {
                                        if (idx > 0) {
                                            IconButton(onClick = { viewModel.moveSong(selected.id, idx, idx - 1) }) {
                                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                            }
                                        }
                                        if (idx < state.selectedPlaylistSongs.lastIndex) {
                                            IconButton(onClick = { viewModel.moveSong(selected.id, idx, idx + 1) }) {
                                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                            }
                                        }
                                        IconButton(onClick = { viewModel.removeSong(selected.id, song.id) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (state.playlists.isEmpty()) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                title = "No playlists yet",
                subtitle = "Create a playlist, build a rule-based Smart Playlist, or import M3U/M3U8 files.",
                actionLabel = "Create Playlist",
                onActionClick = {
                    nameInput = ""
                    showCreateDialog = true
                },
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilledTonalButton(
                                onClick = {
                                    nameInput = ""
                                    showCreateDialog = true
                                },
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("New Playlist")
                            }
                        }
                        item {
                            OutlinedButton(
                                onClick = {
                                    nameInput = ""
                                    smartFilter = ""
                                    showSmartDialog = true
                                },
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Smart Rule")
                            }
                        }
                        item {
                            OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Import M3U")
                            }
                        }
                    }
                }
                items(state.playlists, key = { it.id }) { pl ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.openPlaylist(pl.id) },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            YaazhArtwork(pl.artworkUri, pl.name, size = 56.dp, cornerRadius = 14.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (pl.isSmart) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "SMART",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${pl.songCount} songs • ${Formatters.formatDuration(pl.totalDurationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Open playlist",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(nameInput)
                        showCreateDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showSmartDialog) {
        AlertDialog(
            onDismissRequest = { showSmartDialog = false },
            title = { Text("New Smart Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Name") },
                        singleLine = true,
                    )
                    Text("Rule Type", style = MaterialTheme.typography.labelMedium)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SmartPlaylistType.entries.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                pair.forEach { t ->
                                    FilterChip(
                                        selected = smartType == t,
                                        onClick = { smartType = t },
                                        label = { Text(t.name.replace('_', ' ')) },
                                    )
                                }
                            }
                        }
                    }
                    if (smartType in setOf(SmartPlaylistType.BY_ARTIST, SmartPlaylistType.BY_GENRE, SmartPlaylistType.BY_YEAR)) {
                        OutlinedTextField(
                            value = smartFilter,
                            onValueChange = { smartFilter = it },
                            label = { Text("Filter value (artist / genre / year)") },
                            singleLine = true,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val finalName = nameInput.ifBlank { smartType.name.replace('_', ' ') }
                        viewModel.createSmartPlaylist(finalName, smartType, smartFilter)
                        showSmartDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showSmartDialog = false }) { Text("Cancel") }
            },
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTargetId = null },
            title = { Text("Rename Playlist") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("New name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renamePlaylist(target.id, nameInput)
                        renameTargetId = null
                    },
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetId = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetId = null },
            title = { Text("Delete Playlist") },
            text = {
                Text("Delete \"${target.name}\"? Your audio files on device will not be removed.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePlaylist(target.id)
                        deleteTargetId = null
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetId = null }) { Text("Cancel") }
            },
        )
    }

    if (showAddSongsDialog && selected != null) {
        var checkedIdsArray by rememberSaveable { mutableStateOf(longArrayOf()) }
        val checkedIds = remember(checkedIdsArray) { checkedIdsArray.toSet() }
        AlertDialog(
            onDismissRequest = { showAddSongsDialog = false },
            title = { Text("Add Songs to ${selected.name}") },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(state.allLibrarySongs, key = { it.id }) { song ->
                        val checked = song.id in checkedIds
                        ListItem(
                            modifier = Modifier.clickable {
                                checkedIdsArray = (if (checked) checkedIds - song.id else checkedIds + song.id).toLongArray()
                            },
                            leadingContent = {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        checkedIdsArray = (if (checked) checkedIds - song.id else checkedIds + song.id).toLongArray()
                                    },
                                )
                            },
                            headlineContent = { Text(song.title) },
                            supportingContent = { Text(song.artist) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addSongs(selected.id, checkedIdsArray.toList())
                        showAddSongsDialog = false
                    },
                ) { Text("Add (${checkedIds.size})") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSongsDialog = false }) { Text("Cancel") }
            },
        )
    }
}
