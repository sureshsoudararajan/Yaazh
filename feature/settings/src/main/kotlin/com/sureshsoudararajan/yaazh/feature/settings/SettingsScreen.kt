package com.sureshsoudararajan.yaazh.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sureshsoudararajan.yaazh.core.common.Formatters
import com.sureshsoudararajan.yaazh.core.model.AudioEnginePreference
import com.sureshsoudararajan.yaazh.core.model.AudioFocusBehavior
import com.sureshsoudararajan.yaazh.core.model.DEFAULT_LRCLIB_BASE_URL
import com.sureshsoudararajan.yaazh.core.model.HeadsetBehavior
import com.sureshsoudararajan.yaazh.core.model.parseNormalizedHttpBaseUrlOrNull
import com.sureshsoudararajan.yaazh.core.ui.ProjectMetadata
import com.sureshsoudararajan.yaazh.core.ui.components.SupportDeveloperCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhCollapsibleSectionCard
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhDivider
import com.sureshsoudararajan.yaazh.core.ui.components.YaazhSettingsOptionGroup
import com.sureshsoudararajan.yaazh.core.ui.theme.isDynamicColorActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onOpenEqualizer: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    appVersionName: String,
    appVersionCode: Int,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun readIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }
    var ignoringBatteryOptimizations by remember { mutableStateOf(readIgnoringBatteryOptimizations()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ignoringBatteryOptimizations = readIgnoringBatteryOptimizations()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showResetDialog by rememberSaveable { mutableStateOf(false) }
    var showDecoderDialog by rememberSaveable { mutableStateOf(false) }
    var showStatsDialog by rememberSaveable { mutableStateOf(false) }
    var showLrclibUrlDialog by rememberSaveable { mutableStateOf(false) }
    var lrclibUrlInput by rememberSaveable { mutableStateOf("") }
    var lrclibUrlError by rememberSaveable { mutableStateOf<String?>(null) }
    var playbackExpanded by rememberSaveable {
        mutableStateOf(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.PLAYBACK_ENGINE))
    }
    var lyricsExpanded by rememberSaveable {
        mutableStateOf(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.LYRICS_LRCLIB))
    }
    var libraryExpanded by rememberSaveable {
        mutableStateOf(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.LIBRARY_STORAGE))
    }
    var supportExpanded by rememberSaveable {
        mutableStateOf(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.SUPPORT_DEVELOPER))
    }
    var diagnosticsExpanded by rememberSaveable {
        mutableStateOf(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.DIAGNOSTICS_RESET_ABOUT))
    }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize()
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(title = { Text("Settings") })
        },
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // 1. Appearance Navigation Card (Nizhal style)
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenAppearance),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Appearance & Theme", style = MaterialTheme.typography.titleMedium)
                            val activeThemeLabel = if (isDynamicColorActive(state.appearance)) {
                                "Dynamic Color"
                            } else {
                                state.appearance.themePreset.displayName
                            }
                            Text(
                                text = "${state.appearance.themeMode.displayName} • $activeThemeLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            // 2. Equalizer Shortcut Card
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenEqualizer),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Equalizer & Audio Effects", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "5/10-band EQ, Bass Boost, Virtualizer, Loudness, ReplayGain",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            // 3. Playback & Audio Engine Card
            item {
                YaazhCollapsibleSectionCard(
                    title = "Playback & Audio Engine",
                    expanded = playbackExpanded,
                    onToggleExpanded = { playbackExpanded = !playbackExpanded },
                    icon = Icons.Rounded.PlayCircle,
                ) {
                    YaazhSettingsOptionGroup(title = "Audio Engine") {
                        Text("Decoder Engine", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AudioEnginePreference.entries.forEach { engine ->
                                val label = when (engine) {
                                    AudioEnginePreference.AUTO -> "Auto (Media3 + FFmpeg)"
                                    AudioEnginePreference.MEDIA3_NATIVE -> "Media3 Native"
                                    AudioEnginePreference.FFMPEG_PREFERRED -> "FFmpeg Preferred"
                                }
                                FilterChip(
                                    selected = state.playback.audioEngine == engine,
                                    onClick = { viewModel.setAudioEngine(engine) },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }

                    YaazhSettingsOptionGroup(title = "Playback Behavior", contentSpacing = 8.dp) {
                        SettingSwitchRow(
                            title = "Gapless Playback",
                            checked = state.playback.gaplessPlayback,
                            onCheckedChange = viewModel::setGaplessPlayback,
                        )
                        YaazhDivider()
                        SettingSwitchRow(
                            title = "Remember Last Playback Position",
                            checked = state.playback.rememberLastPosition,
                            onCheckedChange = viewModel::setRememberLastPosition,
                        )
                        YaazhDivider()
                        SettingSwitchRow(
                            title = "Shake to Skip Track",
                            checked = state.playback.shakeToSkipEnabled,
                            onCheckedChange = viewModel::setShakeToSkip,
                        )
                    }

                    YaazhSettingsOptionGroup(title = "Focus & Headset", contentSpacing = 8.dp) {
                        Text("Audio Focus Behavior", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AudioFocusBehavior.entries.forEach { behavior ->
                                FilterChip(
                                    selected = state.playback.audioFocusBehavior == behavior,
                                    onClick = { viewModel.setAudioFocusBehavior(behavior) },
                                    label = { Text(behavior.name.replace('_', ' ')) },
                                )
                            }
                        }
                        YaazhDivider()
                        Text("Headset Plug/Unplug Behavior", style = MaterialTheme.typography.bodyMedium)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HeadsetBehavior.entries.forEach { behavior ->
                                FilterChip(
                                    selected = state.playback.headsetBehavior == behavior,
                                    onClick = { viewModel.setHeadsetBehavior(behavior) },
                                    label = { Text(behavior.name.replace('_', ' ')) },
                                )
                            }
                        }
                    }
                }
            }

            // 3b. Lyrics Card (LRCLIB online toggle, prefer synced, cache clear, batch job)
            item {
                YaazhCollapsibleSectionCard(
                    title = "Lyrics & LRCLIB",
                    expanded = lyricsExpanded,
                    onToggleExpanded = { lyricsExpanded = !lyricsExpanded },
                    icon = Icons.Rounded.Lyrics,
                ) {
                    YaazhSettingsOptionGroup(title = "Online Lookup & Format", contentSpacing = 8.dp) {
                        SettingSwitchRow(
                            title = "Fetch Lyrics Online (LRCLIB)",
                            checked = state.playback.fetchLyricsOnline,
                            onCheckedChange = viewModel::setFetchLyricsOnline,
                        )
                        Text(
                            text = "Off by default. When enabled or manually confirmed, title, artist, album, and duration are sent only to your configured LRCLIB server when no embedded tag or local .lrc file exists.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        YaazhDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    lrclibUrlInput = state.playback.lrclibBaseUrl
                                    lrclibUrlError = null
                                    showLrclibUrlDialog = true
                                }
                                .padding(vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("LRCLIB Server URL", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = state.playback.lrclibBaseUrl,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Configure LRCLIB server URL",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        YaazhDivider()
                        SettingSwitchRow(
                            title = "Prefer Synced Lyrics (.LRC)",
                            checked = state.playback.preferSyncedLyrics,
                            onCheckedChange = viewModel::setPreferSyncedLyrics,
                        )
                    }

                    YaazhSettingsOptionGroup(title = "Cache & Library Batch") {
                        val batch = state.lyricsBatchProgress
                        if (batch.isRunning) {
                            LinearProgressIndicator(
                                progress = { if (batch.total > 0) batch.processed.toFloat() / batch.total else 0f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "${batch.processed}/${batch.total} (${batch.found} found): ${batch.currentTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = {
                                        if (batch.isPaused) viewModel.resumeBatchLyricsFetch() else viewModel.pauseBatchLyricsFetch()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (batch.isPaused) "Resume" else "Pause")
                                }
                                OutlinedButton(
                                    onClick = viewModel::cancelBatchLyricsFetch,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Cancel")
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = viewModel::clearLyricsCache,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text("Clear Lyrics Cache")
                                }
                                if (state.playback.fetchLyricsOnline) {
                                    OutlinedButton(
                                        onClick = viewModel::startBatchLyricsFetch,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("Fetch Library Lyrics")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Library, Storage & Cache Management Card
            item {
                YaazhCollapsibleSectionCard(
                    title = "Library & Storage",
                    expanded = libraryExpanded,
                    onToggleExpanded = { libraryExpanded = !libraryExpanded },
                    icon = Icons.Rounded.LibraryMusic,
                ) {
                    YaazhSettingsOptionGroup(title = "Scanning & Library") {
                        SettingSwitchRow(
                            title = "Auto-scan Library on Startup",
                            checked = state.playback.autoScanOnStartup,
                            onCheckedChange = viewModel::setAutoScanOnStartup,
                        )
                        YaazhDivider()
                        Text(
                            text = "Large Audio File Threshold: ${state.playback.largeFileThresholdMb} MB",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = state.playback.largeFileThresholdMb.toFloat(),
                            onValueChange = { viewModel.setLargeFileThresholdMb(it.toInt()) },
                            valueRange = 5f..200f,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = viewModel::rebuildLibraryDatabase,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("Rebuild Database")
                            }
                            OutlinedButton(
                                onClick = { showStatsDialog = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.BarChart, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stats")
                            }
                        }
                    }

                    YaazhSettingsOptionGroup(title = "Storage Cache") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Cache Management", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = Formatters.formatFileSize(state.cacheSizeBytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = viewModel::clearCache) {
                                Text("Clear Cache")
                            }
                        }
                    }
                }
            }

            // 5. Support the Developer (UPI QR + GitHub Sponsors, matching Nizhal)
            item {
                SupportDeveloperCard(
                    expanded = supportExpanded,
                    onToggleExpanded = { supportExpanded = !supportExpanded },
                    onStatusMessage = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    },
                )
            }

            // 6. Diagnostics, Reset & About Card (matching Nizhal)
            item {
                YaazhCollapsibleSectionCard(
                    title = "Diagnostics, Reset & About",
                    expanded = diagnosticsExpanded,
                    onToggleExpanded = { diagnosticsExpanded = !diagnosticsExpanded },
                    icon = Icons.Rounded.Tune,
                    contentSpacing = 10.dp,
                ) {
                    YaazhSettingsOptionGroup(title = "System & Diagnostics", contentSpacing = 0.dp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDecoderDialog = true }
                                .padding(vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Audio Decoder Diagnostics", style = MaterialTheme.typography.titleSmall)
                                val d = state.diagnostics
                                Text(
                                    text = if (d != null) {
                                        "Media3 ${d.media3Version} • FFmpeg ${if (d.ffmpegAvailable) d.ffmpegVersion else "Unavailable"}"
                                    } else {
                                        "Inspect active audio codecs & hardware effect support"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                        YaazhDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val batterySettings = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    val appDetails = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"),
                                    )
                                    runCatching { context.startActivity(batterySettings) }
                                        .onFailure { runCatching { context.startActivity(appDetails) } }
                                }
                                .padding(vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Background Battery Usage", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (ignoringBatteryOptimizations) {
                                        "Unrestricted (keeps music playing when swiped from recents)"
                                    } else {
                                        "Optimized — set to Unrestricted if music stops on swipe (Motorola/OEM)"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }

                    YaazhSettingsOptionGroup(title = "Preferences & App", contentSpacing = 0.dp) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showResetDialog = true }
                                .padding(vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reset Preferences", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Restore default theme and playback settings",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        YaazhDivider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenAbout)
                                .padding(vertical = 8.dp),
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("About Yaazh", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${ProjectMetadata.DEVELOPER_NAME} • v$appVersionName ($appVersionCode)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset preferences?") },
            text = { Text("All appearance and playback preferences will be restored to defaults.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.resetPreferences()
                        showResetDialog = false
                    },
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showDecoderDialog) {
        val d = state.diagnostics
        AlertDialog(
            onDismissRequest = { showDecoderDialog = false },
            title = { Text("Audio Decoder Diagnostics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (d == null) {
                        Text("Initializing audio diagnostics...")
                    } else {
                        Text("Media3 ExoPlayer: ${d.media3Version}")
                        Text("FFmpeg Native: ${if (d.ffmpegAvailable) "Loaded (${d.ffmpegVersion})" else "Not loaded"}")
                        Text("Supported Formats (${d.supportedFormats.size}): ${d.supportedFormats.joinToString { it.displayName }}")
                        Text("Audio Session ID: ${d.activeAudioSessionId}")
                        Text("Hardware EQ: ${if (d.deviceSupportsEqualizer) "${d.deviceEqualizerBands} bands" else "Not reported"}")
                        Text("Bass Boost: ${if (d.deviceSupportsBassBoost) "Supported" else "Unsupported"}")
                        Text("Virtualizer: ${if (d.deviceSupportsVirtualizer) "Supported" else "Unsupported"}")
                        Text("Loudness Enhancer: ${if (d.deviceSupportsLoudnessEnhancer) "Supported" else "Unsupported"}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDecoderDialog = false }) { Text("Close") }
            },
        )
    }

    if (showStatsDialog) {
        val s = state.stats
        AlertDialog(
            onDismissRequest = { showStatsDialog = false },
            title = { Text("Playback & Storage Statistics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Songs in Library: ${s.totalSongsInLibrary}")
                    Text("Total Audio Storage: ${Formatters.formatFileSize(s.totalStorageBytes)}")
                    Text("Total Plays Recorded: ${s.totalSongsPlayed}")
                    Text("Total Listening Time: ${Formatters.formatDuration(s.totalListeningTimeMs)}")
                    if (s.topSongs.isNotEmpty()) {
                        Text("Most Played Song: ${s.topSongs.first().title} (${s.topSongs.first().playCount} plays)")
                    }
                    if (s.topArtists.isNotEmpty()) {
                        Text("Top Artist: ${s.topArtists.first().name}")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStatsDialog = false }) { Text("Close") }
            },
        )
    }

    if (showLrclibUrlDialog) {
        AlertDialog(
            onDismissRequest = { showLrclibUrlDialog = false },
            title = { Text("LRCLIB Server URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Use the default LRCLIB service or point to any compatible self-hosted LRCLIB instance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = lrclibUrlInput,
                        onValueChange = {
                            lrclibUrlInput = it
                            lrclibUrlError = null
                        },
                        label = { Text("Base URL (e.g. $DEFAULT_LRCLIB_BASE_URL)") },
                        singleLine = true,
                        isError = lrclibUrlError != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    lrclibUrlError?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (parseNormalizedHttpBaseUrlOrNull(lrclibUrlInput) != null &&
                            viewModel.setLrclibBaseUrl(lrclibUrlInput)
                        ) {
                            showLrclibUrlDialog = false
                        } else {
                            lrclibUrlError = "Enter a valid http:// or https:// server URL"
                        }
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            viewModel.resetLrclibBaseUrl()
                            showLrclibUrlDialog = false
                        },
                    ) { Text("Reset Default") }
                    TextButton(onClick = { showLrclibUrlDialog = false }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
