package com.sureshsoudararajan.yaazh.feature.settings

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.ArtworkShape
import com.sureshsoudararajan.yaazh.core.model.AudioEnginePreference
import com.sureshsoudararajan.yaazh.core.model.AudioFocusBehavior
import com.sureshsoudararajan.yaazh.core.model.DEFAULT_LRCLIB_BASE_URL
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.HeadsetBehavior
import com.sureshsoudararajan.yaazh.core.model.HomeSection
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.ListDensity
import com.sureshsoudararajan.yaazh.core.model.LyricsBatchProgress
import com.sureshsoudararajan.yaazh.core.model.NowPlayingLayout
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackStats
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import com.sureshsoudararajan.yaazh.core.model.parseNormalizedHttpBaseUrlOrNull
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SettingsUiState(
    val appearance: AppearancePreferences = AppearancePreferences(),
    val playback: PlaybackPreferences = PlaybackPreferences(),
    val diagnostics: DecoderDiagnostics? = null,
    val stats: PlaybackStats = PlaybackStats(),
    val cacheSizeBytes: Long = 0L,
    val lyricsBatchProgress: LyricsBatchProgress = LyricsBatchProgress(),
    val statusMessage: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    playbackRepository: PlaybackRepository,
    private val libraryRepository: LibraryRepository,
    private val lyricsRepository: LyricsRepository,
    private val dispatchers: DispatcherProvider,
) : ViewModel() {

    private val cacheSizeFlow = MutableStateFlow(0L)
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private val metaFlow = combine(
        cacheSizeFlow,
        statusMessageFlow,
        lyricsRepository.observeBatchProgress(),
    ) { cache, msg, batch -> Triple(cache, msg, batch) }

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.appearancePreferences,
        preferencesRepository.playbackPreferences,
        playbackRepository.decoderDiagnostics,
        libraryRepository.observePlaybackStats(),
        metaFlow,
    ) { appearance, playback, diagnostics, stats, (cacheBytes, msg, batch) ->
        SettingsUiState(
            appearance = appearance,
            playback = playback,
            diagnostics = diagnostics,
            stats = stats,
            cacheSizeBytes = cacheBytes,
            lyricsBatchProgress = batch,
            statusMessage = msg,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = withContext(dispatchers.io) {
                computeTotalCacheBytes()
            }
            cacheSizeFlow.value = size
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val remaining = withContext(dispatchers.io) {
                deleteDirContents(context.cacheDir)
                deleteDirContents(context.externalCacheDir)
                computeTotalCacheBytes()
            }
            cacheSizeFlow.value = remaining
            statusMessageFlow.value = "Cache cleared"
        }
    }

    private fun computeTotalCacheBytes(): Long {
        return calculateDirSize(context.cacheDir) + calculateDirSize(context.externalCacheDir)
    }

    private fun deleteDirContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(themeMode = mode) }
        }
    }

    internal var supportsDynamicColor: () -> Boolean = {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance {
                applyThemePresetSelection(it, preset)
            }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance {
                applyDynamicColorChange(it, enabled, supportsDynamicColor())
            }
        }
    }

    fun setNowPlayingLayout(layout: NowPlayingLayout) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(nowPlayingLayout = layout) }
        }
    }

    fun setArtworkShape(shape: ArtworkShape) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(artworkShape = shape) }
        }
    }

    fun setMiniPlayerCompact(compact: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(miniPlayerCompact = compact) }
        }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(animationsEnabled = enabled) }
        }
    }

    fun setBlurEffectsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(blurEffectsEnabled = enabled) }
        }
    }

    fun setGridColumns(columns: Int) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(gridColumns = columns.coerceIn(2, 4)) }
        }
    }

    fun setListDensity(density: ListDensity) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(listDensity = density) }
        }
    }

    fun setArtworkPlayerStyle(style: ArtworkPlayerStyle) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(artworkPlayerStyle = style) }
        }
    }

    fun setProgressBarStyle(style: ProgressBarStyle) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(progressBarStyle = style) }
        }
    }

    fun setWidgetThemeStyle(style: WidgetThemeStyle) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(widgetThemeStyle = style) }
            broadcastWidgetRefresh()
        }
    }

    fun setWidgetShowAlbum(show: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(widgetShowAlbum = show) }
            broadcastWidgetRefresh()
        }
    }

    fun setWidgetShowPreviousButton(show: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(widgetShowPreviousButton = show) }
            broadcastWidgetRefresh()
        }
    }

    fun setWidgetCornerRadiusDp(radiusDp: Int) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(widgetCornerRadiusDp = radiusDp.coerceIn(0, 32)) }
            broadcastWidgetRefresh()
        }
    }

    fun setWidgetTransparencyPercent(percent: Int) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { it.copy(widgetTransparencyPercent = percent.coerceIn(1, 100)) }
            broadcastWidgetRefresh()
        }
    }

    fun refreshWidgets() {
        broadcastWidgetRefresh()
        statusMessageFlow.value = "Home widgets refreshed"
    }

    private fun broadcastWidgetRefresh() {
        runCatching {
            val intent = Intent("com.sureshsoudararajan.yaazh.ACTION_REFRESH_WIDGETS").apply {
                setPackage(context.packageName)
            }
            context.sendBroadcast(intent)
        }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(gaplessPlayback = enabled) }
        }
    }

    fun setAudioEngine(engine: AudioEnginePreference) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(audioEngine = engine) }
        }
    }

    fun setAudioFocusBehavior(behavior: AudioFocusBehavior) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(audioFocusBehavior = behavior) }
        }
    }

    fun setHeadsetBehavior(behavior: HeadsetBehavior) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(headsetBehavior = behavior) }
        }
    }

    fun setShakeToSkip(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(shakeToSkipEnabled = enabled) }
        }
    }

    fun setAutoScanOnStartup(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(autoScanOnStartup = enabled) }
        }
    }

    fun setLargeFileThresholdMb(mb: Int) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(largeFileThresholdMb = mb.coerceIn(5, 500)) }
        }
    }

    fun toggleHomeSection(section: HomeSection) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { prev ->
                val updated = if (section in prev.visibleHomeSections) {
                    (prev.visibleHomeSections - section).ifEmpty { listOf(section) }
                } else {
                    prev.visibleHomeSections + section
                }
                prev.copy(visibleHomeSections = updated)
            }
        }
    }

    fun toggleHiddenLibraryCategory(category: LibraryCategory) {
        viewModelScope.launch {
            preferencesRepository.updateAppearance { prev ->
                val updated = if (category in prev.hiddenLibraryCategories) {
                    prev.hiddenLibraryCategories - category
                } else {
                    prev.hiddenLibraryCategories + category
                }
                prev.copy(hiddenLibraryCategories = updated)
            }
        }
    }

    fun rebuildLibraryDatabase() {
        statusMessageFlow.value = "Library database scan started"
        viewModelScope.launch {
            libraryRepository.scanLibrary(forceRebuild = true)
            statusMessageFlow.value = "Library database scan completed"
        }
    }

    fun setRememberLastPosition(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(rememberLastPosition = enabled) }
        }
    }

    fun resetPreferences() {
        viewModelScope.launch {
            preferencesRepository.resetAllPreferences()
            statusMessageFlow.value = "Preferences reset to defaults"
        }
    }

    fun clearStatusMessage() {
        statusMessageFlow.value = null
    }

    fun setFetchLyricsOnline(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(fetchLyricsOnline = enabled) }
        }
    }

    fun setLrclibBaseUrl(rawUrl: String): Boolean {
        val normalized = parseNormalizedHttpBaseUrlOrNull(rawUrl) ?: return false
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(lrclibBaseUrl = normalized) }
            statusMessageFlow.value = "Updated LRCLIB server URL"
        }
        return true
    }

    fun resetLrclibBaseUrl() {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(lrclibBaseUrl = DEFAULT_LRCLIB_BASE_URL) }
            statusMessageFlow.value = "Reset LRCLIB server to default"
        }
    }

    fun setPreferSyncedLyrics(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlaybackPreferences { it.copy(preferSyncedLyrics = enabled) }
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            val cleared = lyricsRepository.clearLyricsCache()
            statusMessageFlow.value = "Lyrics cache cleared ($cleared entries)"
        }
    }

    fun startBatchLyricsFetch() = lyricsRepository.startBatchFetch()
    fun pauseBatchLyricsFetch() = lyricsRepository.pauseBatchFetch()
    fun resumeBatchLyricsFetch() = lyricsRepository.resumeBatchFetch()
    fun cancelBatchLyricsFetch() = lyricsRepository.cancelBatchFetch()

    private fun calculateDirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.listFiles()?.sumOf { calculateDirSize(it) } ?: 0L
    }
}

internal fun applyThemePresetSelection(
    current: AppearancePreferences,
    preset: ThemePreset,
): AppearancePreferences = current.copy(
    themePreset = preset,
    customAccentArgb = null,
    dynamicColorEnabled = false,
)

internal fun applyDynamicColorChange(
    current: AppearancePreferences,
    enabled: Boolean,
    supportsDynamicColor: Boolean,
): AppearancePreferences {
    if (!supportsDynamicColor) {
        return current.copy(dynamicColorEnabled = false)
    }
    return if (enabled) {
        current.copy(
            dynamicColorEnabled = true,
            themePreset = ThemePreset.MATERIAL_YOU,
            customAccentArgb = null,
        )
    } else {
        current.copy(dynamicColorEnabled = false)
    }
}
