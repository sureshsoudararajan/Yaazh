package com.sureshsoudararajan.yaazh.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.ui.components.MiniPlayerBar
import com.sureshsoudararajan.yaazh.core.ui.theme.LocalAppearancePreferences
import com.sureshsoudararajan.yaazh.feature.equalizer.EqualizerRoute
import com.sureshsoudararajan.yaazh.feature.home.HomeRoute
import com.sureshsoudararajan.yaazh.feature.library.LibraryRoute
import com.sureshsoudararajan.yaazh.feature.library.LibraryViewModel
import com.sureshsoudararajan.yaazh.feature.player.MetadataEditorDialog
import com.sureshsoudararajan.yaazh.feature.player.NowPlayingRoute
import com.sureshsoudararajan.yaazh.feature.player.PlayerViewModel
import com.sureshsoudararajan.yaazh.feature.playlist.PlaylistRoute
import com.sureshsoudararajan.yaazh.feature.playlist.PlaylistViewModel
import com.sureshsoudararajan.yaazh.feature.search.SearchRoute
import com.sureshsoudararajan.yaazh.feature.settings.AboutRoute
import com.sureshsoudararajan.yaazh.feature.settings.AppearanceRoute
import com.sureshsoudararajan.yaazh.feature.settings.SettingsRoute
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed interface ShortcutDestination {
    data object SEARCH : ShortcutDestination
    data class LIBRARY_CATEGORY(val category: LibraryCategory) : ShortcutDestination
}

enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME("home", "Home", Icons.Rounded.Home),
    LIBRARY("library", "Library", Icons.Rounded.LibraryMusic),
    PLAYLISTS("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings),
}

object YaazhRoutes {
    const val SEARCH = "search"
    const val NOW_PLAYING = "now_playing"
    const val EQUALIZER = "equalizer"
    const val APPEARANCE = "appearance"
    const val ABOUT = "about"
}

@Composable
fun YaazhAppShell(
    appVersionName: String,
    appVersionCode: Int,
    playbackStateFlow: StateFlow<PlaybackState>,
    pendingShortcut: ShortcutDestination? = null,
    onShortcutConsumed: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onNextTrack: () -> Unit = {},
    onDismissError: () -> Unit = {},
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val topLevelRoutes = remember { TopLevelDestination.entries.map { it.route }.toSet() }
    val showBottomChrome = currentDestination?.route in topLevelRoutes

    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val playlistViewModel: PlaylistViewModel = hiltViewModel()
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val animationsEnabled = LocalAppearancePreferences.current.animationsEnabled

    var bottomChromeHeightPx by remember { mutableIntStateOf(0) }
    val bottomChromeHeightDp = with(LocalDensity.current) { bottomChromeHeightPx.toDp() }

    fun navigateTopLevel(dest: TopLevelDestination) {
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateSingleTop(route: String) {
        navController.navigate(route) { launchSingleTop = true }
    }

    fun openAlbum(album: Album) {
        libraryViewModel.openAlbumFromHome(album)
        navigateTopLevel(TopLevelDestination.LIBRARY)
    }

    fun openArtist(artist: Artist) {
        libraryViewModel.openArtistFromHome(artist)
        navigateTopLevel(TopLevelDestination.LIBRARY)
    }

    fun openPlaylist(playlist: Playlist) {
        playlistViewModel.openPlaylist(playlist.id)
        navigateTopLevel(TopLevelDestination.PLAYLISTS)
    }

    LaunchedEffect(pendingShortcut) {
        when (pendingShortcut) {
            ShortcutDestination.SEARCH -> {
                navigateSingleTop(YaazhRoutes.SEARCH)
                onShortcutConsumed()
            }
            is ShortcutDestination.LIBRARY_CATEGORY -> {
                libraryViewModel.selectCategory(pendingShortcut.category)
                navigateTopLevel(TopLevelDestination.LIBRARY)
                onShortcutConsumed()
            }
            null -> Unit
        }
    }

    LaunchedEffect(playbackStateFlow) {
        playbackStateFlow
            .map { it.errorMessage }
            .distinctUntilChanged()
            .collect { msg ->
                if (msg != null) {
                    snackbarHostState.showSnackbar(msg)
                    onDismissError()
                }
            }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.HOME.route,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                if (!animationsEnabled) EnterTransition.None
                else fadeIn(animationSpec = tween(110, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                if (!animationsEnabled) ExitTransition.None
                else fadeOut(animationSpec = tween(90, easing = FastOutSlowInEasing))
            },
            popEnterTransition = {
                if (!animationsEnabled) EnterTransition.None
                else fadeIn(animationSpec = tween(100, easing = FastOutSlowInEasing))
            },
            popExitTransition = {
                if (!animationsEnabled) ExitTransition.None
                else fadeOut(animationSpec = tween(80, easing = FastOutSlowInEasing))
            },
        ) {
            composable(TopLevelDestination.HOME.route) {
                HomeRoute(
                    modifier = Modifier.padding(bottom = bottomChromeHeightDp),
                    onOpenSearch = { navigateSingleTop(YaazhRoutes.SEARCH) },
                    onOpenLibrary = { navigateTopLevel(TopLevelDestination.LIBRARY) },
                    onOpenEqualizer = { navigateSingleTop(YaazhRoutes.EQUALIZER) },
                    onOpenAlbum = ::openAlbum,
                    onOpenArtist = ::openArtist,
                    onOpenPlaylist = ::openPlaylist,
                )
            }
            composable(TopLevelDestination.LIBRARY.route) {
                LibraryRoute(
                    modifier = Modifier.padding(bottom = bottomChromeHeightDp),
                    viewModel = libraryViewModel,
                    onOpenMetadataEditor = { song -> playerViewModel.openMetadataEditor(song) },
                    onOpenPlaylist = { playlist ->
                        playlistViewModel.openPlaylist(playlist.id)
                        navigateTopLevel(TopLevelDestination.PLAYLISTS)
                    },
                )
            }
            composable(YaazhRoutes.SEARCH) {
                SearchRoute(
                    onBack = { navController.popBackStack() },
                    onOpenAlbum = ::openAlbum,
                    onOpenArtist = ::openArtist,
                    onOpenPlaylist = ::openPlaylist,
                )
            }
            composable(TopLevelDestination.PLAYLISTS.route) {
                PlaylistRoute(
                    modifier = Modifier.padding(bottom = bottomChromeHeightDp),
                    viewModel = playlistViewModel,
                )
            }
            composable(TopLevelDestination.SETTINGS.route) {
                SettingsRoute(
                    modifier = Modifier.padding(bottom = bottomChromeHeightDp),
                    onOpenEqualizer = { navigateSingleTop(YaazhRoutes.EQUALIZER) },
                    onOpenAppearance = { navigateSingleTop(YaazhRoutes.APPEARANCE) },
                    onOpenAbout = { navigateSingleTop(YaazhRoutes.ABOUT) },
                    appVersionName = appVersionName,
                    appVersionCode = appVersionCode,
                )
            }
            composable(YaazhRoutes.APPEARANCE) {
                AppearanceRoute(onBack = { navController.popBackStack() })
            }
            composable(YaazhRoutes.ABOUT) {
                AboutRoute(onBack = { navController.popBackStack() })
            }
            composable(YaazhRoutes.NOW_PLAYING) {
                NowPlayingRoute(
                    onBack = { navController.popBackStack() },
                    onOpenEqualizer = { navigateSingleTop(YaazhRoutes.EQUALIZER) },
                    viewModel = playerViewModel,
                )
            }
            composable(YaazhRoutes.EQUALIZER) {
                EqualizerRoute(onBack = { navController.popBackStack() })
            }
        }

        // Overlay bottom chrome so NavHost never resizes mid-back-gesture
        AnimatedVisibility(
            visible = showBottomChrome,
            enter = if (animationsEnabled) fadeIn(tween(100)) else EnterTransition.None,
            exit = if (animationsEnabled) fadeOut(tween(80)) else ExitTransition.None,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { bottomChromeHeightPx = it.height },
        ) {
            Column {
                MiniPlayerOverlay(
                    playbackStateFlow = playbackStateFlow,
                    onTogglePlayPause = onTogglePlayPause,
                    onNextTrack = onNextTrack,
                    onDisabledNext = {
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            snackbarHostState.showSnackbar("No next song")
                        }
                    },
                    onClick = { navigateSingleTop(YaazhRoutes.NOW_PLAYING) },
                )
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == destination.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateTopLevel(destination) },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.label,
                                )
                            },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showBottomChrome) bottomChromeHeightDp + 8.dp else 12.dp),
        )
        }
    }

    MetadataEditorOverlay(playerViewModel = playerViewModel)
}

@Composable
private fun MetadataEditorOverlay(
    playerViewModel: PlayerViewModel,
) {
    val metadataDraft by playerViewModel.metadataDraft.collectAsStateWithLifecycle()
    metadataDraft?.let { draft ->
        MetadataEditorDialog(
            initial = draft,
            onDismiss = playerViewModel::dismissMetadataEditor,
            onConfirmSave = playerViewModel::commitMetadataEdit,
        )
    }
}

@Composable
private fun MiniPlayerOverlay(
    playbackStateFlow: StateFlow<PlaybackState>,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onDisabledNext: () -> Unit,
    onClick: () -> Unit,
) {
    val playbackState by playbackStateFlow.collectAsStateWithLifecycle()
    if (playbackState.currentSong != null) {
        MiniPlayerBar(
            playbackState = playbackState,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNextTrack,
            onDisabledNext = onDisabledNext,
            onClick = onClick,
        )
    }
}
