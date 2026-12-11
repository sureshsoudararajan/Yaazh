package com.sureshsoudararajan.yaazh.feature.player

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.palette.graphics.Palette
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.LyricLine
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.NowPlayingLayout
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.ui.components.EmptyStateCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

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
    val scope = rememberCoroutineScope()

    fun showTransientMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    // Extract dynamic accent background and optional frosted backdrop from album artwork
    val fallbackBg = MaterialTheme.colorScheme.surface
    val blurEnabled = state.appearance.blurEffectsEnabled
    var artworkAccentColor by remember { mutableStateOf<Color?>(null) }
    var artworkBackdrop by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(song?.artworkUri, blurEnabled) {
        val uri = song?.artworkUri
        if (uri.isNullOrBlank()) {
            artworkAccentColor = null
            artworkBackdrop = null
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
                val accent = swatch?.rgb?.let(::Color)
                val backdrop = if (blurEnabled) {
                    val safeBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        bmp.copy(Bitmap.Config.ARGB_8888, false)
                    } else {
                        Bitmap.createScaledBitmap(bmp, 24, 24, true)
                    }
                    safeBmp.asImageBitmap()
                } else {
                    null
                }
                accent to backdrop
            }.getOrNull()
        }
        artworkAccentColor = extracted?.first
        artworkBackdrop = extracted?.second
    }

    val animatedTint by animateColorAsState(
        targetValue = (artworkAccentColor ?: MaterialTheme.colorScheme.primaryContainer).copy(alpha = 0.35f),
        label = "now_playing_bg",
    )

    var showQueueSheet by rememberSaveable { mutableStateOf(false) }
    var showLyricsSheet by rememberSaveable { mutableStateOf(false) }
    var fullScreenLyrics by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var showSpeedPitchDialog by rememberSaveable { mutableStateOf(false) }
    var showVisualStyleSheet by rememberSaveable { mutableStateOf(false) }
    var showMoreMenu by rememberSaveable { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(fallbackBg),
    ) {
        val backdrop = artworkBackdrop
        if (blurEnabled && backdrop != null) {
            Image(
                bitmap = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                alpha = 0.42f,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Modifier.blur(48.dp)
                        } else {
                            Modifier
                        },
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                animatedTint,
                                fallbackBg.copy(alpha = 0.88f),
                            ),
                        ),
                    ),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(animatedTint, fallbackBg))),
            )
        }
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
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
                    song = song,
                    lyrics = state.lyrics,
                    isFetchingOnline = state.isFetchingLyrics,
                    manualResults = state.manualSearchResults,
                    isManualSearching = state.isManualSearching,
                    manualSearchError = state.manualSearchError,
                    positionMs = playback.positionMs,
                    accuratePositionFlow = viewModel.lyricsPositionFlow,
                    fontSizeSp = state.playbackPrefs.lyricFontSizeSp,
                    isFullScreen = true,
                    onToggleFullScreen = { fullScreenLyrics = false },
                    onFontSizeChange = viewModel::setLyricFontSize,
                    onImportLrc = viewModel::importLrcFile,
                    onSaveManual = viewModel::saveManualLyrics,
                    onRefreshLyrics = viewModel::refreshCurrentLyrics,
                    onManualSearch = viewModel::searchLyricsManually,
                    onSelectCandidate = viewModel::selectManualCandidate,
                    onClearManualSearch = viewModel::clearManualSearch,
                    onSeekTo = viewModel::seekTo,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
                val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
                val isSheetCovering = showQueueSheet || showLyricsSheet || fullScreenLyrics
                NowPlayingBody(
                    song = song,
                    layout = state.appearance.nowPlayingLayout,
                    artworkStyle = state.appearance.artworkPlayerStyle,
                    progressBarStyle = state.appearance.progressBarStyle,
                    animationsEnabled = state.appearance.animationsEnabled && isResumed && !isSheetCovering,
                    positionMs = playback.positionMs,
                    durationMs = playback.durationMs,
                    isPlaying = playback.isPlaying,
                    shuffleEnabled = playback.shuffleEnabled,
                    repeatMode = playback.repeatMode,
                    canSkipPrevious = playback.canSkipPrevious,
                    canSkipNext = playback.canSkipNext,
                    sleepTimerRemainingMs = playback.sleepTimerRemainingMs,
                    onSeekTo = viewModel::seekTo,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onPrevious = viewModel::skipToPrevious,
                    onNext = viewModel::skipToNext,
                    onDisabledPrevious = { showTransientMessage("No previous song") },
                    onDisabledNext = { showTransientMessage("No next song") },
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
                song = song,
                lyrics = state.lyrics,
                isFetchingOnline = state.isFetchingLyrics,
                manualResults = state.manualSearchResults,
                isManualSearching = state.isManualSearching,
                manualSearchError = state.manualSearchError,
                positionMs = playback.positionMs,
                accuratePositionFlow = viewModel.lyricsPositionFlow,
                fontSizeSp = state.playbackPrefs.lyricFontSizeSp,
                isFullScreen = false,
                onToggleFullScreen = {
                    showLyricsSheet = false
                    fullScreenLyrics = true
                },
                onFontSizeChange = viewModel::setLyricFontSize,
                onImportLrc = viewModel::importLrcFile,
                onSaveManual = viewModel::saveManualLyrics,
                onRefreshLyrics = viewModel::refreshCurrentLyrics,
                onManualSearch = viewModel::searchLyricsManually,
                onSelectCandidate = viewModel::selectManualCandidate,
                onClearManualSearch = viewModel::clearManualSearch,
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

    if (state.pendingOnlineLyricsAction != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingOnlineLyrics,
            title = { Text("Fetch Online Lyrics?") },
            text = {
                Text(
                    "Online lyrics lookup is off. Connect to ${state.playbackPrefs.lrclibBaseUrl} using this track's title, artist, album, and duration?",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.confirmPendingOnlineLyrics(alwaysEnable = false) }) {
                        Text("Allow Once")
                    }
                    TextButton(onClick = { viewModel.confirmPendingOnlineLyrics(alwaysEnable = true) }) {
                        Text("Always Allow")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPendingOnlineLyrics) {
                    Text("Cancel")
                }
            },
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
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
    sleepTimerRemainingMs: Long?,
    onSeekTo: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDisabledPrevious: () -> Unit,
    onDisabledNext: () -> Unit,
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
                .clickable(
                    onClickLabel = "Customize player theme and artwork",
                    onClick = onOpenStyleSheet,
                ),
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
                        color = MaterialTheme.colorScheme.onBackground,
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
                Text(
                    text = Formatters.formatDuration(displayPos),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = Formatters.formatDuration(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Transport Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onToggleShuffle,
                modifier = Modifier.semantics {
                    stateDescription = if (shuffleEnabled) "On" else "Off"
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = {
                    if (canSkipPrevious) onPrevious() else onDisabledPrevious()
                },
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = if (canSkipPrevious) "Previous" else "Previous (disabled)",
                    tint = if (canSkipPrevious) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(34.dp),
                )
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
            IconButton(
                onClick = {
                    if (canSkipNext) onNext() else onDisabledNext()
                },
                modifier = Modifier.size(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = if (canSkipNext) "Next" else "Next (disabled)",
                    tint = if (canSkipNext) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    },
                    modifier = Modifier.size(34.dp),
                )
            }
            IconButton(
                onClick = onCycleRepeat,
                modifier = Modifier.semantics {
                    stateDescription = when (repeatMode) {
                        RepeatMode.OFF -> "Off"
                        RepeatMode.ALL -> "Repeat all"
                        RepeatMode.ONE -> "Repeat one"
                    }
                },
            ) {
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
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = "Lyrics",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                IconButton(onClick = onOpenEqualizer) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = "Equalizer",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                IconButton(onClick = onOpenSleepTimer) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = "Sleep Timer",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = "Queue",
                        tint = MaterialTheme.colorScheme.onBackground,
                    )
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
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var playlistName by rememberSaveable { mutableStateOf("") }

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
private fun LyricLineRow(
    text: String,
    active: Boolean,
    synced: Boolean,
    fontSizeSp: Int,
    onClick: () -> Unit,
) {
    val containerColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "lyricContainerColor",
    )
    val contentColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "lyricContentColor",
    )
    val scale by animateFloatAsState(
        targetValue = if (active) 1.03f else 0.97f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "lyricScale",
    )
    val textAlpha by animateFloatAsState(
        targetValue = if (!synced || active) 1f else 0.72f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "lyricAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(containerColor)
            .clickable(enabled = synced, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 8).sp,
                textDirection = TextDirection.Content,
            ),
            fontWeight = FontWeight.Medium,
            color = contentColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = textAlpha
            },
        )
    }
}

private fun binarySearchLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty() || positionMs < lines.first().timestampMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timestampMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

@Composable
private fun LyricsPanel(
    song: Song,
    lyrics: LyricsData?,
    isFetchingOnline: Boolean,
    manualResults: List<LyricsSearchCandidate>,
    isManualSearching: Boolean,
    manualSearchError: String?,
    positionMs: Long,
    accuratePositionFlow: Flow<Long>,
    fontSizeSp: Int,
    isFullScreen: Boolean,
    onToggleFullScreen: () -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onImportLrc: (String) -> Unit,
    onSaveManual: (String) -> Unit,
    onRefreshLyrics: () -> Unit,
    onManualSearch: (String, String) -> Unit,
    onSelectCandidate: (LyricsSearchCandidate) -> Unit,
    onClearManualSearch: () -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var showManualSearchDialog by rememberSaveable { mutableStateOf(false) }
    var showLyricsActionsMenu by remember { mutableStateOf(false) }
    var searchTitleInput by rememberSaveable(song.id) {
        mutableStateOf(
            song.title.takeIf { it.isNotBlank() && !it.equals("Unknown Title", true) }
                ?: song.fileName.substringBeforeLast('.').replace('_', ' ').trim(),
        )
    }
    var searchArtistInput by rememberSaveable(song.id) {
        mutableStateOf(
            song.artist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", true) }.orEmpty(),
        )
    }
    var editedText by rememberSaveable(lyrics?.songId, lyrics?.rawText) { mutableStateOf(lyrics?.rawText.orEmpty()) }
    val lrcPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onImportLrc(uri.toString())
    }

    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var autoScrollPaused by rememberSaveable(song.id, lyrics?.rawText) { mutableStateOf(false) }

    LaunchedEffect(isDragged) {
        if (isDragged) {
            autoScrollPaused = true
        }
    }
    LaunchedEffect(autoScrollPaused, isDragged) {
        if (autoScrollPaused && !isDragged) {
            delay(4_000L)
            autoScrollPaused = false
        }
    }

    val isSynced = lyrics?.isSynchronized == true
    val syncedPositionState = if (isSynced) {
        accuratePositionFlow.collectAsStateWithLifecycle(
            initialValue = positionMs,
            minActiveState = Lifecycle.State.STARTED,
        )
    } else {
        rememberUpdatedState(positionMs)
    }

    val activeIndex by remember(lyrics) {
        derivedStateOf {
            if (lyrics != null && lyrics.isSynchronized) {
                binarySearchLyricIndex(lyrics.lines, syncedPositionState.value)
            } else {
                -1
            }
        }
    }

    LaunchedEffect(activeIndex, autoScrollPaused, lyrics?.songId) {
        if (activeIndex >= 0 && !autoScrollPaused) {
            val viewportHeight = snapshotFlow { listState.layoutInfo.viewportSize.height }
                .first { it > 0 }
            val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }
            if (visibleItem != null) {
                val desiredTop = (viewportHeight - visibleItem.size) / 2
                val delta = visibleItem.offset - desiredTop
                if (abs(delta) > 2) {
                    runCatching {
                        listState.animateScrollBy(
                            value = delta.toFloat(),
                            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
                        )
                    }
                }
            } else {
                val centerOffset = -(viewportHeight / 3)
                runCatching {
                    listState.animateScrollToItem(activeIndex, scrollOffset = centerOffset)
                }
            }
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
                    onClick = onRefreshLyrics,
                    enabled = !isFetchingOnline,
                ) {
                    if (isFetchingOnline) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh lyrics")
                    }
                }
                Box {
                    IconButton(onClick = { showLyricsActionsMenu = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Lyrics options")
                    }
                    DropdownMenu(
                        expanded = showLyricsActionsMenu,
                        onDismissRequest = { showLyricsActionsMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Search lyrics manually") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            onClick = {
                                showLyricsActionsMenu = false
                                showManualSearchDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Import .LRC file") },
                            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                            onClick = {
                                showLyricsActionsMenu = false
                                lrcPicker.launch(arrayOf("*/*"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Edit lyrics") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                showLyricsActionsMenu = false
                                showEditDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Decrease text size ($fontSizeSp sp)") },
                            leadingIcon = { Icon(Icons.Rounded.Remove, contentDescription = null) },
                            enabled = fontSizeSp > 12,
                            onClick = {
                                showLyricsActionsMenu = false
                                onFontSizeChange(fontSizeSp - 2)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Increase text size ($fontSizeSp sp)") },
                            leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                            enabled = fontSizeSp < 30,
                            onClick = {
                                showLyricsActionsMenu = false
                                onFontSizeChange(fontSizeSp + 2)
                            },
                        )
                    }
                }
                IconButton(onClick = onToggleFullScreen) {
                    Icon(
                        imageVector = if (isFullScreen) Icons.Rounded.Close else Icons.Rounded.Fullscreen,
                        contentDescription = if (isFullScreen) "Exit full screen" else "Full screen lyrics",
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        if (lyrics != null && !lyrics.isNotFound && lyrics.lines.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AssistChip(
                    onClick = onRefreshLyrics,
                    enabled = !isFetchingOnline,
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(if (isFetchingOnline) "Searching…" else "Get Lyrics") },
                )
                AssistChip(
                    onClick = { lrcPicker.launch(arrayOf("*/*")) },
                    label = { Text("Add .LRC") },
                )
                AssistChip(
                    onClick = { showEditDialog = true },
                    label = { Text("Paste Lyric") },
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        when {
            isFetchingOnline && (lyrics == null || lyrics.lines.isEmpty()) -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Finding lyrics…", style = MaterialTheme.typography.bodyMedium)
                }
            }

            lyrics?.isInstrumental == true -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Instrumental", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Marked as instrumental on LRCLIB.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(onClick = { showManualSearchDialog = true }) {
                        Text("Search manually")
                    }
                }
            }

            lyrics == null || lyrics.isNotFound || lyrics.lines.isEmpty() -> {
                val offlineMsg = lyrics?.isOfflineBlocked == true
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (offlineMsg) {
                            "Offline or online lyrics disabled."
                        } else {
                            "No lyrics found for this track."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRefreshLyrics,
                            enabled = !isFetchingOnline,
                        ) {
                            Text(if (isFetchingOnline) "Searching…" else "Get Lyrics")
                        }
                        FilledTonalButton(onClick = { lrcPicker.launch(arrayOf("*/*")) }) {
                            Text("Add .LRC")
                        }
                        OutlinedButton(onClick = { showEditDialog = true }) {
                            Text("Paste Lyric")
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = { showManualSearchDialog = true }) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Search manually")
                    }
                }
            }

            else -> {
                if (autoScrollPaused && lyrics.isSynchronized) {
                    AssistChip(
                        onClick = { autoScrollPaused = false },
                        label = { Text("Sync paused — tap to center") },
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    itemsIndexed(
                        items = lyrics.lines,
                        key = { idx, line -> "${idx}_${line.timestampMs}" },
                    ) { idx, line ->
                        val active = lyrics.isSynchronized && idx == activeIndex
                        LyricLineRow(
                            text = line.text.ifBlank { "♪" },
                            active = active,
                            synced = lyrics.isSynchronized,
                            fontSizeSp = fontSizeSp,
                            onClick = {
                                autoScrollPaused = false
                                onSeekTo(line.timestampMs)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showManualSearchDialog) {
        AlertDialog(
            onDismissRequest = {
                showManualSearchDialog = false
                onClearManualSearch()
            },
            title = { Text("Search Lyrics Manually") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = searchTitleInput,
                        onValueChange = { searchTitleInput = it },
                        label = { Text("Track title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = searchArtistInput,
                        onValueChange = { searchArtistInput = it },
                        label = { Text("Artist") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTonalButton(
                        onClick = { onManualSearch(searchTitleInput, searchArtistInput) },
                        enabled = !isManualSearching,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isManualSearching) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Searching LRCLIB…")
                        } else {
                            Text("Search LRCLIB")
                        }
                    }
                    manualSearchError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (manualResults.isNotEmpty()) {
                        LazyColumn(modifier = Modifier.height(220.dp)) {
                            itemsIndexed(manualResults) { _, cand ->
                                ListItem(
                                    modifier = Modifier.clickable {
                                        onSelectCandidate(cand)
                                        showManualSearchDialog = false
                                    },
                                    headlineContent = {
                                        Text(cand.trackName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    },
                                    supportingContent = {
                                        val durText = Formatters.formatDuration((cand.durationSec * 1000).toLong())
                                        val albumPart = cand.albumName.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                                        Text("${cand.artistName}$albumPart • $durText", maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    },
                                    trailingContent = {
                                        val badge = when {
                                            cand.isInstrumental -> "Instrumental"
                                            cand.isSynced -> "Synced"
                                            else -> "Plain"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (cand.isSynced) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                text = badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showManualSearchDialog = false
                        onClearManualSearch()
                    },
                ) {
                    Text("Close")
                }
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
    var s by rememberSaveable(speed) { mutableFloatStateOf(speed) }
    var p by rememberSaveable(pitch) { mutableFloatStateOf(pitch) }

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
