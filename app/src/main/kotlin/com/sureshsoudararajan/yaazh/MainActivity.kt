package com.sureshsoudararajan.yaazh

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.ui.theme.YaazhTheme
import com.sureshsoudararajan.yaazh.navigation.ShortcutDestination
import com.sureshsoudararajan.yaazh.navigation.YaazhAppShell
import com.sureshsoudararajan.yaazh.widget.WidgetActions
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val mainViewModel: MainViewModel by viewModels()
    private var pendingShortcut by mutableStateOf<ShortcutDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val launchFromWidgetPlay = savedInstanceState == null &&
            intent?.action == WidgetActions.ACTION_PLAY_FROM_WIDGET
        mainViewModel.initializePlayback(forceAutoPlay = launchFromWidgetPlay)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent, handleWidgetPlay = false)
        }

        setContent {
            val appearance by mainViewModel.appearancePreferences.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val isDark = when (appearance.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
                ThemeMode.SYSTEM -> systemDark
            }

            val ioScope = rememberCoroutineScope()
            val requiredPermissions = remember {
                buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        add(Manifest.permission.READ_MEDIA_AUDIO)
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        add(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        add(Manifest.permission.BLUETOOTH_CONNECT)
                        add(Manifest.permission.BLUETOOTH_SCAN)
                    }
                }
            }

            val missingAtStart = remember {
                requiredPermissions.filter { perm ->
                    ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
                }
            }
            val allFilesAccessSupported = BuildConfig.ENABLE_ALL_FILES_ACCESS
            var hasAllFilesAccess by remember {
                mutableStateOf(
                    !allFilesAccessSupported ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                        Environment.isExternalStorageManager(),
                )
            }
            var allFilesDismissed by remember { mutableStateOf(true) }
            var showPermissionsPopup by remember { mutableStateOf(missingAtStart.isNotEmpty()) }
            var showAllFilesPopup by remember { mutableStateOf(false) }

            fun canPromptAllFilesAccess(dismissed: Boolean): Boolean =
                allFilesAccessSupported &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    !Environment.isExternalStorageManager() &&
                    !dismissed

            fun dismissAllFilesPopup() {
                allFilesDismissed = true
                showAllFilesPopup = false
                ioScope.launch(Dispatchers.IO) {
                    applicationContext.getSharedPreferences("yaazh_permissions", MODE_PRIVATE)
                        .edit()
                        .putBoolean("all_files_prompt_dismissed", true)
                        .apply()
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        val granted = !allFilesAccessSupported ||
                            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                            Environment.isExternalStorageManager()
                        hasAllFilesAccess = granted
                        if (granted) showAllFilesPopup = false
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val permissionsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) { results ->
                showPermissionsPopup = false
                val audioPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_AUDIO
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                val audioGranted = results[audioPerm] == true ||
                    ContextCompat.checkSelfPermission(this, audioPerm) == PackageManager.PERMISSION_GRANTED
                if (audioGranted) {
                    mainViewModel.onAudioPermissionGranted()
                }
                if (canPromptAllFilesAccess(allFilesDismissed)) {
                    showAllFilesPopup = true
                }
            }

            LaunchedEffect(Unit) {
                if (allFilesAccessSupported) {
                    val dismissed = withContext(Dispatchers.IO) {
                        applicationContext.getSharedPreferences("yaazh_permissions", MODE_PRIVATE)
                            .getBoolean("all_files_prompt_dismissed", false)
                    }
                    allFilesDismissed = dismissed
                    if (missingAtStart.isEmpty() && !hasAllFilesAccess && !dismissed) {
                        showAllFilesPopup = true
                    }
                }
                val audioPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.READ_MEDIA_AUDIO
                } else {
                    Manifest.permission.READ_EXTERNAL_STORAGE
                }
                if (ContextCompat.checkSelfPermission(this@MainActivity, audioPerm) == PackageManager.PERMISSION_GRANTED) {
                    mainViewModel.onStartupWithAudioPermission()
                }
            }

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT,
                    ) { isDark },
                    navigationBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT,
                    ) { isDark },
                )
            }

            YaazhTheme(preferences = appearance) {
                YaazhAppShell(
                    appVersionName = BuildConfig.VERSION_NAME,
                    appVersionCode = BuildConfig.VERSION_CODE,
                    playbackStateFlow = mainViewModel.playbackState,
                    pendingShortcut = pendingShortcut,
                    onShortcutConsumed = { pendingShortcut = null },
                    onTogglePlayPause = mainViewModel::togglePlayPause,
                    onNextTrack = mainViewModel::skipToNext,
                    onDismissError = mainViewModel::clearPlaybackError,
                )

                if (showPermissionsPopup) {
                    val currentMissing = requiredPermissions.filter { perm ->
                        ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED
                    }
                    if (currentMissing.isNotEmpty()) {
                        AlertDialog(
                            onDismissRequest = { showPermissionsPopup = false },
                            title = { Text("Permissions Required") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "Yaazh requires local device permissions to discover your songs and show player controls:",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = "• Music & Audio: Scan and play local audio files on your device.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        Text(
                                            text = "• Notifications: Show playback controls in the notification shade and lock screen.",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        Text(
                                            text = "• Nearby Devices: Find and connect to Bluetooth headsets and speakers.",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        permissionsLauncher.launch(currentMissing.toTypedArray())
                                    },
                                ) {
                                    Text("Allow")
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = {
                                        showPermissionsPopup = false
                                        if (canPromptAllFilesAccess(allFilesDismissed)) {
                                            showAllFilesPopup = true
                                        }
                                    },
                                ) {
                                    Text("Not Now")
                                }
                            },
                        )
                    } else {
                        showPermissionsPopup = false
                    }
                } else if (allFilesAccessSupported &&
                    showAllFilesPopup &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    !hasAllFilesAccess
                ) {
                    AlertDialog(
                        onDismissRequest = ::dismissAllFilesPopup,
                        title = { Text("Allow All Files Access") },
                        text = {
                            Text(
                                text = "Grant All Files Access so Yaazh can delete, rename, and update metadata/lyrics on music files directly without repeated Android confirmation popups.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:$packageName"),
                                    )
                                    runCatching { startActivity(intent) }.onFailure {
                                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                    }
                                },
                            ) {
                                Text("Allow")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = ::dismissAllFilesPopup) {
                                Text("Not Now")
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent, handleWidgetPlay = true)
    }

    private fun handleIncomingIntent(
        intent: Intent?,
        handleWidgetPlay: Boolean,
    ) {
        when (intent?.action) {
            WidgetActions.ACTION_PLAY_FROM_WIDGET -> {
                if (handleWidgetPlay) {
                    mainViewModel.playFromWidget()
                }
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                mainViewModel.playExternalUri(uri.toString(), uri.lastPathSegment)
            }
            "com.sureshsoudararajan.yaazh.SHORTCUT_SEARCH" -> {
                pendingShortcut = ShortcutDestination.SEARCH
            }
            "com.sureshsoudararajan.yaazh.SHORTCUT_FAVORITES" -> {
                pendingShortcut = ShortcutDestination.LIBRARY_CATEGORY(LibraryCategory.FAVORITES)
            }
            "com.sureshsoudararajan.yaazh.SHORTCUT_RECENTLY_PLAYED" -> {
                pendingShortcut = ShortcutDestination.LIBRARY_CATEGORY(LibraryCategory.RECENTLY_PLAYED)
            }
        }
    }
}
