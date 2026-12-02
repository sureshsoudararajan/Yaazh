package com.sureshsoudararajan.yaazh.feature.player

import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.NowPlayingLayout
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingRoute(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val playback = state.playbackState
    val song = playback.currentSong
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    // Extract dynamic accent background from album artwork
    val fallbackBg = MaterialTheme.colorScheme.surface
    var artworkAccentColor by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(song?.artworkUri) {
        val uri = song?.artworkUri
        if (uri.isNullOrBlank()) {
            artworkAccentColor = null
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val loader = context.imageLoader
                val req = ImageRequest.Builder(context)
                    .data(uri)
                    .size(128)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req) as? SuccessResult
                val bmp = (res?.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val palette = Palette.from(bmp).generate()
                val swatch = palette.darkVibrantSwatch ?: palette.vibrantSwatch ?: palette.mutedSwatch
                swatch?.rgb?.let(::Color)
            }.getOrNull()
        }
        artworkAccentColor = extracted
    }

    val animatedTint by animateColorAsState(
        targetValue = (artworkAccentColor ?: MaterialTheme.colorScheme.primaryContainer).copy(alpha = 0.35f),
        label = "now_playing_bg",
    )

    var showQueueSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var fullScreenLyrics by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showSpeedPitchDialog by remember { mutableStateOf(false) }
    var showVisualStyleSheet by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Column {
                        Text("Now Playing", style = MaterialTheme.typography.titleMedium)
                        if (playback.activeDecoderName.isNotBlank()) {
                            Text(
                                text = playback.activeDecoderName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Minimize player")
                    }
                },
                actions = {
                    if (song != null) {
                        IconButton(onClick = { showVisualStyleSheet = true }) {
                            Icon(Icons.Rounded.Style, contentDescription = "Player Visual Styles")
                        }
                        Box {
                            IconButton(onClick = { showMoreMenu = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = showMoreMenu, onDismissRequest = { showMoreMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Artwork & Wave Styles") },
                                    leadingIcon = { Icon(Icons.Rounded.Style, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showVisualStyleSheet = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Edit Metadata & Artwork") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.openMetadataEditor(song)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Speed & Pitch (${String.format(Locale.US, "%.2fx", playback.playbackSpeed)})") },
                                    leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showSpeedPitchDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        val rem = playback.sleepTimerRemainingMs
                                        Text(if (rem != null) "Sleep Timer (${Formatters.formatDuration(rem)})" else "Sleep Timer")
                                    },
                                    leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
                                    onClick = {
                                        showMoreMenu = false
                                        showSleepTimerDialog = true
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(animatedTint, fallbackBg)))
                .padding(innerPadding),
        ) {
            if (song == null) {
                EmptyStateCard(
                    icon = Icons.Rounded.Album,
                    title = "Nothing playing",
                    subtitle = "Choose a song from Home or Library to start playback.",
                )
            } else if (fullScreenLyrics) {
                LyricsPanel(
                    songFileName = song.fileName,
                    lyrics = state.lyrics,
                    isFetchingOnline = state.isFetchingLyrics,
                    positionMs = playback.positionMs,
                    fontSizeSp = state.playbackPrefs.lyricFontSizeSp,
                    isFullScreen = true,
                    onToggleFullScreen = { fullScreenLyrics = false },
                    onFontSizeChange = viewModel::setLyricFontSize,
                    onImportLrc = viewModel::importLrcFile,
                    onSaveManual = viewModel::saveManualLyrics,
                    onFetchOnline = viewModel::fetchOnlineLyrics,
                    onSeekTo = viewModel::seekTo,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                NowPlayingBody(
                    song = song,
                    layout = state.appearance.nowPlayingLayout,
                    artworkStyle = state.appearance.artworkPlayerStyle,
                    progressBarStyle = state.appearance.progressBarStyle,
                    animationsEnabled = state.appearance.animationsEnabled,
                    positionMs = playback.positionMs,
                    durationMs = playback.durationMs,
                    isPlaying = playback.isPlaying,
                    shuffleEnabled = playback.shuffleEnabled,
                    repeatMode = playback.repeatMode,
                    sleepTimerRemainingMs = playback.sleepTimerRemainingMs,
                    onSeekTo = viewModel::seekTo,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipToPrevious,
                    onNext = viewModel::skipToNext,
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onOpenQueue = { showQueueSheet = true },
                    onOpenLyrics = { showLyricsSheet = true },
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenSleepTimer = { showSleepTimerDialog = true },
                    onOpenStyleSheet = { showVisualStyleSheet = true },
                )
            }
        }
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            queue = playback.queue,
            currentIndex = playback.currentIndex,
            onDismiss = { showQueueSheet = false },
            onSelectIndex = viewModel::skipToQueueIndex,
            onMoveItem = viewModel::moveQueueItem,
            onRemoveItem = viewModel::removeFromQueue,
            onClearQueue = viewModel::clearQueue,
            onSaveAsPlaylist = viewModel::saveQueueAsPlaylist,
        )
    }

    if (showLyricsSheet && song != null) {
        ModalBottomSheet(onDismissRequest = { showLyricsSheet = false }) {
            LyricsPanel(
                songFileName = song.fileName,
                lyrics = state.lyrics,
                isFetchingOnline = state.isFetchingLyrics,
                positionMs = playback.positionMs,
                fontSizeSp = state.playbackPrefs.lyricFontSizeSp,
                isFullScreen = false,
                onToggleFullScreen = {
                    showLyricsSheet = false
                    fullScreenLyrics = true
                },
                onFontSizeChange = viewModel::setLyricFontSize,
                onImportLrc = viewModel::importLrcFile,
                onSaveManual = viewModel::saveManualLyrics,
                onFetchOnline = viewModel::fetchOnlineLyrics,
                onSeekTo = viewModel::seekTo,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(500.dp),
            )
        }
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            remainingMs = playback.sleepTimerRemainingMs,
            onSelectMinutes = { mins ->
                viewModel.setSleepTimerMinutes(mins)
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false },
        )
    }

    if (showSpeedPitchDialog) {
        SpeedPitchDialog(
            speed = playback.playbackSpeed,
            pitch = playback.pitch,
            onApply = { s, p ->
                viewModel.setPlaybackSpeed(s)
                viewModel.setPitch(p)
                showSpeedPitchDialog = false
            },
            onDismiss = { showSpeedPitchDialog = false },
        )
    }

    if (showVisualStyleSheet) {
        PlayerStyleSheet(
            currentArtworkStyle = state.appearance.artworkPlayerStyle,
            currentProgressStyle = state.appearance.progressBarStyle,
            onSelectArtworkStyle = viewModel::setArtworkPlayerStyle,
            onSelectProgressStyle = viewModel::setProgressBarStyle,
            onDismiss = { showVisualStyleSheet = false },
        )
    }

    state.metadataDraft?.let { draft ->
        MetadataEditorDialog(
            initial = draft,
            onDismiss = viewModel::dismissMetadataEditor,
            onConfirmSave = viewModel::commitMetadataEdit,
        )
    }
}

@Composable
private fun NowPlayingBody(
    song: Song,
    layout: NowPlayingLayout,
    artworkStyle: ArtworkPlayerStyle,
    progressBarStyle: ProgressBarStyle,
    animationsEnabled: Boolean,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    sleepTimerRemainingMs: Long?,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenStyleSheet: () -> Unit,
) {
    var dragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableFloatStateOf(0f) }
    val displayPos = if (dragging) dragPositionMs.toLong() else positionMs

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Artwork stage with 12 switchable animation styles
        PlayerArtworkStage(
            song = song,
            style = artworkStyle,
            isPlaying = isPlaying,
            animationsEnabled = animationsEnabled,
            modifier = Modifier
                .fillMaxWidth(if (layout == NowPlayingLayout.STANDARD) 0.82f else 0.88f)
                .clickable(onClick = onOpenStyleSheet),
        )

        // Track title & specs
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (layout == NowPlayingLayout.MINIMAL) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${song.artist}${if (song.album.isNotBlank()) " • ${song.album}" else ""}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (song.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (song.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (layout == NowPlayingLayout.STANDARD) {
                val specs = Formatters.formatAudioSpecs(
                    song.audioFormat.displayName,
                    song.bitDepth,
                    song.sampleRateHz,
                    song.bitrateKbps,
                )
                if (specs.isNotBlank() || sleepTimerRemainingMs != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (specs.isNotBlank()) {
                            AssistChip(
                                onClick = {},
                                label = { Text(specs, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                        if (sleepTimerRemainingMs != null) {
                            AssistChip(
                                onClick = onOpenSleepTimer,
                                leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(Formatters.formatDuration(sleepTimerRemainingMs)) },
                            )
                        }
                    }
                }
            }
        }

        // Seekbar / Waveform Progress Bar (6 switchable styles)
        Column(modifier = Modifier.fillMaxWidth()) {
            PlayerProgressBar(
                songId = song.id,
                style = progressBarStyle,
                positionMs = displayPos,
                durationMs = durationMs,
                isPlaying = isPlaying,
                animationsEnabled = animationsEnabled,
                onDragStartOrChange = { newPos ->
                    dragging = true
                    dragPositionMs = newPos
                },
                onDragFinished = {
                    onSeekTo(dragPositionMs.toLong())
                    dragging = false
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(Formatters.formatDuration(displayPos), style = MaterialTheme.typography.labelMedium)
                Text(Formatters.formatDuration(durationMs), style = MaterialTheme.typography.labelMedium)
            }
        }

        // Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onPrevious, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            FilledIconButton(
                onClick = onTogglePlayPause,
                shape = CircleShape,
                modifier = Modifier.size(68.dp),
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(36.dp),
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                val icon = if (repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                Icon(
                    imageVector = icon,
                    contentDescription = "Repeat",
                    tint = if (repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Bottom Utility Bar
        if (layout == NowPlayingLayout.STANDARD) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = onOpenLyrics) {
                    Icon(Icons.Rounded.Lyrics, contentDescription = "Lyrics")
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer")
                }
                IconButton(onClick = onOpenSleepTimer) {
                    Icon(Icons.Rounded.Bedtime, contentDescription = "Sleep Timer")
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Queue")
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueBottomSheet(
    queue: List<Song>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSaveAsPlaylist: (String) -> Unit,
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var playlistName by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Queue (${queue.size})", style = MaterialTheme.typography.titleLarge)
                Row {
                    IconButton(onClick = { showSaveDialog = true }) {
                        Icon(Icons.Rounded.Save, contentDescription = "Save queue as playlist")
                    }
                    IconButton(onClick = onClearQueue) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear queue")
                    }
                }
            }

            LazyColumn(modifier = Modifier.height(360.dp)) {
                itemsIndexed(queue, key = { idx, s -> "${s.id}_$idx" }) { index, song ->
                    val active = index == currentIndex
                    ListItem(
                        modifier = Modifier.clickable { onSelectIndex(index) },
                        tonalElevation = if (active) 4.dp else 0.dp,
                        leadingContent = { YaazhArtwork(song.artworkUri, song.album, size = 44.dp) },
                        headlineContent = {
                            Text(
                                text = song.title,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = { Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            Row {
                                if (index > 0) {
                                    IconButton(onClick = { onMoveItem(index, index - 1) }) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                    }
                                }
                                if (index < queue.lastIndex) {
                                    IconButton(onClick = { onMoveItem(index, index + 1) }) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                    }
                                }
                                IconButton(onClick = { onRemoveItem(index) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove")
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Queue as Playlist") },
            text = {
                OutlinedTextField(
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text("Playlist name") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveAsPlaylist(playlistName)
                        playlistName = ""
                        showSaveDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun LyricsPanel(
    songFileName: String,
    lyrics: LyricsData?,
    isFetchingOnline: Boolean,
    positionMs: Long,
    fontSizeSp: Int,
    isFullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onImportLrc: (String) -> Unit,
    onSaveManual: (String) -> Unit,
    onFetchOnline: (String?) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showEditDialog by remember { mutableStateOf(false) }
    var showOnlineSearchDialog by remember { mutableStateOf(false) }
    var onlineQueryInput by remember(songFileName) {
        mutableStateOf(
            songFileName
                .substringBeforeLast('/')
                .substringBeforeLast('.')
                .replace('_', ' ')
                .trim(),
        )
    }
    var editedText by remember(lyrics) { mutableStateOf(lyrics?.rawText.orEmpty()) }
    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onImportLrc(uri.toString())
    }

    val listState = rememberLazyListState()
    val activeIndex = remember(lyrics, positionMs) {
        if (lyrics != null && lyrics.isSynchronized) {
            var active = -1
            for (i in lyrics.lines.indices) {
                if (lyrics.lines[i].timestampMs <= positionMs) active = i else break
            }
            active
        } else {
            -1
        }
    }

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            runCatching { listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0)) }
        }
    }

    Column(modifier = modifier.padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Lyrics",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                lyrics?.sourceLabel?.takeIf { it.isNotBlank() }?.let { src ->
                    Text(
                        text = src,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = { onFontSizeChange(fontSizeSp - 2) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease font size")
                }
                Text(
                    text = "${fontSizeSp}",
                    style = MaterialTheme.typography.labelMedium,
                )
                IconButton(
                    onClick = { onFontSizeChange(fontSizeSp + 2) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase font size")
                }
                IconButton(
                    onClick = { showOnlineSearchDialog = true },
                    enabled = !isFetchingOnline,
                    modifier = Modifier.size(36.dp),
                ) {
                    if (isFetchingOnline) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = "Get online lyrics")
                    }
                }
                IconButton(
                    onClick = { lrcPicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Import .LRC file")
                }
                IconButton(
                    onClick = { showEditDialog = true },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit lyrics")
                }
                IconButton(
                    onClick = onToggleFullScreen,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = if (isFullScreen) Icons.Rounded.Close else Icons.Rounded.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit full screen" else "Full screen lyrics",
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (lyrics == null || lyrics.lines.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No offline lyrics found for this track.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { onFetchOnline(null) },
                        enabled = !isFetchingOnline,
                    ) {
                        if (isFetchingOnline) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Searching…")
                        } else {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Get Lyrics")
                        }
                    }
                    OutlinedButton(onClick = { lrcPicker.launch(arrayOf("*/*")) }) {
                        Text("Import .LRC")
                    }
                    OutlinedButton(onClick = { showEditDialog = true }) {
                        Text("Add")
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(lyrics.lines) { idx, line ->
                    val active = idx == activeIndex
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = lyrics.isSynchronized) { onSeekTo(line.timestampMs) },
                    ) {
                        Text(
                            text = line.text,
                            fontSize = fontSizeSp.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }

    if (showOnlineSearchDialog) {
        AlertDialog(
            onDismissRequest = { showOnlineSearchDialog = false },
            title = { Text("Get Lyrics Online (LRCLIB)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Searches LRCLIB using your file name (saved offline after download):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = onlineQueryInput,
                        onValueChange = { onlineQueryInput = it },
                        label = { Text("Song / File name query") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onFetchOnline(onlineQueryInput)
                        showOnlineSearchDialog = false
                    },
                ) {
                    Text("Search & Fetch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOnlineSearchDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Lyrics") },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("Plain text or [mm:ss.xx] LRC") },
                    minLines = 6,
                    maxLines = 12,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveManual(editedText)
                        showEditDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SleepTimerDialog(
    remainingMs: Long?,
    onSelectMinutes: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep Timer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (remainingMs != null) {
                    Text("Remaining: ${Formatters.formatDuration(remainingMs)}")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 15, 30).forEach { mins ->
                        OutlinedButton(onClick = { onSelectMinutes(mins) }) { Text("${mins}m") }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(45, 60, 90).forEach { mins ->
                        OutlinedButton(onClick = { onSelectMinutes(mins) }) { Text("${mins}m") }
                    }
                }
            }
        },
        confirmButton = {
            if (remainingMs != null) {
                TextButton(onClick = { onSelectMinutes(null) }) { Text("Turn Off") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun SpeedPitchDialog(
    speed: Float,
    pitch: Float,
    onApply: (Float, Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var s by remember(speed) { mutableFloatStateOf(speed) }
    var p by remember(pitch) { mutableFloatStateOf(pitch) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Playback Speed & Pitch") },
        text = {
            Column {
                Text("Speed: ${String.format(Locale.US, "%.2fx", s)}")
                Slider(value = s, onValueChange = { s = it }, valueRange = 0.5f..3.0f)
                Spacer(modifier = Modifier.height(8.dp))
                Text("Pitch: ${String.format(Locale.US, "%.2fx", p)}")
                Slider(value = p, onValueChange = { p = it }, valueRange = 0.5f..2.0f)
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(s, p) }) { Text("Apply") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onApply(1.0f, 1.0f) }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
