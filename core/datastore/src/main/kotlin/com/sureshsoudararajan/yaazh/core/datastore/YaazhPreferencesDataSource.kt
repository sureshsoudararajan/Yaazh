package com.sureshsoudararajan.yaazh.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ArtworkPlayerStyle
import com.sureshsoudararajan.yaazh.core.model.ArtworkShape
import com.sureshsoudararajan.yaazh.core.model.AudioEnginePreference
import com.sureshsoudararajan.yaazh.core.model.AudioFocusBehavior
import com.sureshsoudararajan.yaazh.core.model.HeadsetBehavior
import com.sureshsoudararajan.yaazh.core.model.HomeSection
import com.sureshsoudararajan.yaazh.core.model.LibraryCategory
import com.sureshsoudararajan.yaazh.core.model.ListDensity
import com.sureshsoudararajan.yaazh.core.model.NowPlayingLayout
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.ProgressBarStyle
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import com.sureshsoudararajan.yaazh.core.model.normalizeLrclibBaseUrl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.yaazhDataStore: DataStore<Preferences> by preferencesDataStore(name = "yaazh_preferences")

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {
    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        context.yaazhDataStore
}

data class PersistedHardwareEffects(
    val equalizerEnabled: Boolean = false,
    val presetName: String = "Normal",
    val bandLevelsMb: List<Int> = emptyList(),
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 0,
    val virtualizerEnabled: Boolean = false,
    val virtualizerStrength: Int = 0,
    val loudnessEnabled: Boolean = false,
    val loudnessGainMb: Int = 0,
)

@Singleton
class YaazhPreferencesDataSource @Inject constructor(
    @ApplicationContext context: Context,
    private val dataStore: DataStore<Preferences>,
) {
    private val positionPrefs by lazy {
        context.getSharedPreferences("yaazh_playback_position", Context.MODE_PRIVATE)
    }
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val CUSTOM_ACCENT = longPreferencesKey("custom_accent")
        val CUSTOM_BACKGROUND = longPreferencesKey("custom_background")
        val NOW_PLAYING_LAYOUT = stringPreferencesKey("now_playing_layout")
        val ARTWORK_SHAPE = stringPreferencesKey("artwork_shape")
        val ARTWORK_PLAYER_STYLE = stringPreferencesKey("artwork_player_style")
        val PROGRESS_BAR_STYLE = stringPreferencesKey("progress_bar_style")
        val WIDGET_THEME_STYLE = stringPreferencesKey("widget_theme_style")
        val WIDGET_SHOW_ALBUM = booleanPreferencesKey("widget_show_album")
        val WIDGET_SHOW_PREV = booleanPreferencesKey("widget_show_prev")
        val WIDGET_CORNER_RADIUS = intPreferencesKey("widget_corner_radius")
        val WIDGET_TRANSPARENCY = intPreferencesKey("widget_transparency")
        val MINI_PLAYER_COMPACT = booleanPreferencesKey("mini_player_compact")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val BLUR_EFFECTS_ENABLED = booleanPreferencesKey("blur_effects_enabled")
        val GRID_COLUMNS = intPreferencesKey("grid_columns")
        val LIST_DENSITY = stringPreferencesKey("list_density")
        val VISIBLE_HOME_SECTIONS = stringPreferencesKey("visible_home_sections")
        val HIDDEN_LIBRARY_CATEGORIES = stringSetPreferencesKey("hidden_library_categories")

        val AUDIO_ENGINE = stringPreferencesKey("audio_engine")
        val GAPLESS_PLAYBACK = booleanPreferencesKey("gapless_playback")
        val CROSSFADE_SEC = intPreferencesKey("crossfade_sec")
        val FADE_ON_PAUSE = booleanPreferencesKey("fade_on_pause")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PITCH = floatPreferencesKey("pitch")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val REMEMBER_LAST_POS = booleanPreferencesKey("remember_last_pos")
        val RESUME_ON_STARTUP = booleanPreferencesKey("resume_on_startup")
        val AUDIO_FOCUS_BEHAVIOR = stringPreferencesKey("audio_focus_behavior")
        val HEADSET_BEHAVIOR = stringPreferencesKey("headset_behavior")
        val SHAKE_TO_SKIP = booleanPreferencesKey("shake_to_skip")
        val LYRIC_FONT_SIZE_SP = intPreferencesKey("lyric_font_size_sp")
        val FETCH_LYRICS_ONLINE = booleanPreferencesKey("fetch_lyrics_online")
        val LRCLIB_BASE_URL = stringPreferencesKey("lrclib_base_url")
        val PREFER_SYNCED_LYRICS = booleanPreferencesKey("prefer_synced_lyrics")
        val AUTO_SCAN_ON_STARTUP = booleanPreferencesKey("auto_scan_on_startup")
        val LARGE_FILE_THRESHOLD_MB = intPreferencesKey("large_file_threshold_mb")

        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
        val SAF_TREE_URIS = stringSetPreferencesKey("saf_tree_uris")
        val SONG_SORT_ORDER = stringPreferencesKey("song_sort_order")
        val LAST_PLAYED_SONG_ID = longPreferencesKey("last_played_song_id")
        val LAST_PLAYED_POS_MS = longPreferencesKey("last_played_pos_ms")
        val REPLAY_GAIN_MODE = stringPreferencesKey("replay_gain_mode")
        val BALANCE = floatPreferencesKey("balance")
        val MONO_ENABLED = booleanPreferencesKey("mono_enabled")
        val VOLUME_BOOST_DB = floatPreferencesKey("volume_boost_db")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET_NAME = stringPreferencesKey("eq_preset_name")
        val EQ_BAND_LEVELS = stringPreferencesKey("eq_band_levels_mb")
        val BASS_BOOST_ENABLED = booleanPreferencesKey("bass_boost_enabled")
        val BASS_BOOST_STRENGTH = intPreferencesKey("bass_boost_strength")
        val VIRTUALIZER_ENABLED = booleanPreferencesKey("virtualizer_enabled")
        val VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        val LOUDNESS_ENABLED = booleanPreferencesKey("loudness_enabled")
        val LOUDNESS_GAIN_MB = intPreferencesKey("loudness_gain_mb")
    }

    val appearancePreferences: Flow<AppearancePreferences> = dataStore.data.map { prefs ->
        val visibleSectionsRaw = prefs[Keys.VISIBLE_HOME_SECTIONS]
        val visibleSections = if (visibleSectionsRaw.isNullOrBlank()) {
            HomeSection.entries
        } else {
            visibleSectionsRaw.split(',')
                .mapNotNull { name -> HomeSection.entries.firstOrNull { it.name == name } }
                .ifEmpty { HomeSection.entries }
        }
        val hiddenCategories = prefs[Keys.HIDDEN_LIBRARY_CATEGORIES].orEmpty()
            .mapNotNull { name -> LibraryCategory.entries.firstOrNull { it.name == name } }
            .toSet()

        AppearancePreferences(
            themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
            themePreset = enumOrDefault(prefs[Keys.THEME_PRESET], ThemePreset.MATERIAL_YOU),
            dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: true,
            customAccentArgb = prefs[Keys.CUSTOM_ACCENT],
            customBackgroundArgb = prefs[Keys.CUSTOM_BACKGROUND],
            nowPlayingLayout = enumOrDefault(prefs[Keys.NOW_PLAYING_LAYOUT], NowPlayingLayout.STANDARD),
            artworkShape = enumOrDefault(prefs[Keys.ARTWORK_SHAPE], ArtworkShape.ROUNDED),
            artworkPlayerStyle = enumOrDefault(prefs[Keys.ARTWORK_PLAYER_STYLE], ArtworkPlayerStyle.VINYL_ROTATING),
            progressBarStyle = enumOrDefault(prefs[Keys.PROGRESS_BAR_STYLE], ProgressBarStyle.WAVY_SQUIGGLE),
            widgetThemeStyle = resolveWidgetThemeStyle(prefs[Keys.WIDGET_THEME_STYLE]),
            widgetShowAlbum = prefs[Keys.WIDGET_SHOW_ALBUM] ?: true,
            widgetShowPreviousButton = prefs[Keys.WIDGET_SHOW_PREV] ?: true,
            widgetCornerRadiusDp = (prefs[Keys.WIDGET_CORNER_RADIUS] ?: 20).coerceIn(4, 28),
            widgetTransparencyPercent = (prefs[Keys.WIDGET_TRANSPARENCY] ?: 1).coerceIn(1, 100),
            miniPlayerCompact = prefs[Keys.MINI_PLAYER_COMPACT] ?: false,
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
            blurEffectsEnabled = prefs[Keys.BLUR_EFFECTS_ENABLED] ?: true,
            gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 2).coerceIn(2, 4),
            listDensity = enumOrDefault(prefs[Keys.LIST_DENSITY], ListDensity.STANDARD),
            visibleHomeSections = visibleSections,
            hiddenLibraryCategories = hiddenCategories,
        )
    }

    val playbackPreferences: Flow<PlaybackPreferences> = dataStore.data.map { prefs ->
        PlaybackPreferences(
            audioEngine = enumOrDefault(prefs[Keys.AUDIO_ENGINE], AudioEnginePreference.AUTO),
            gaplessPlayback = prefs[Keys.GAPLESS_PLAYBACK] ?: true,
            crossfadeDurationSec = (prefs[Keys.CROSSFADE_SEC] ?: 0).coerceIn(0, 12),
            fadeInOutOnPause = prefs[Keys.FADE_ON_PAUSE] ?: true,
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 3.0f),
            pitch = (prefs[Keys.PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
            rememberLastPosition = prefs[Keys.REMEMBER_LAST_POS] ?: true,
            resumeOnStartup = prefs[Keys.RESUME_ON_STARTUP] ?: false,
            audioFocusBehavior = enumOrDefault(prefs[Keys.AUDIO_FOCUS_BEHAVIOR], AudioFocusBehavior.DUCK_AND_PAUSE),
            headsetBehavior = enumOrDefault(prefs[Keys.HEADSET_BEHAVIOR], HeadsetBehavior.PAUSE_ON_UNPLUG),
            shakeToSkipEnabled = prefs[Keys.SHAKE_TO_SKIP] ?: false,
            lyricFontSizeSp = (prefs[Keys.LYRIC_FONT_SIZE_SP] ?: 18).coerceIn(12, 32),
            fetchLyricsOnline = prefs[Keys.FETCH_LYRICS_ONLINE] ?: false,
            lrclibBaseUrl = normalizeLrclibBaseUrl(prefs[Keys.LRCLIB_BASE_URL]),
            preferSyncedLyrics = prefs[Keys.PREFER_SYNCED_LYRICS] ?: true,
            autoScanOnStartup = prefs[Keys.AUTO_SCAN_ON_STARTUP] ?: true,
            largeFileThresholdMb = (prefs[Keys.LARGE_FILE_THRESHOLD_MB] ?: 25).coerceIn(5, 500),
        )
    }

    val excludedFolders: Flow<Set<String>> = dataStore.data.map { it[Keys.EXCLUDED_FOLDERS].orEmpty() }
    val safTreeUris: Flow<Set<String>> = dataStore.data.map { it[Keys.SAF_TREE_URIS].orEmpty() }
    val songSortOrder: Flow<SortOrder> = dataStore.data.map {
        enumOrDefault(it[Keys.SONG_SORT_ORDER], SortOrder.TITLE_ASC)
    }
    val replayGainMode: Flow<ReplayGainMode> = dataStore.data.map {
        enumOrDefault(it[Keys.REPLAY_GAIN_MODE], ReplayGainMode.OFF)
    }
    val balance: Flow<Float> = dataStore.data.map { (it[Keys.BALANCE] ?: 0f).coerceIn(-1f, 1f) }
    val monoEnabled: Flow<Boolean> = dataStore.data.map { it[Keys.MONO_ENABLED] ?: false }
    val volumeBoostDb: Flow<Float> = dataStore.data.map { (it[Keys.VOLUME_BOOST_DB] ?: 0f).coerceIn(0f, 6f) }

    val hardwareEffects: Flow<PersistedHardwareEffects> = dataStore.data.map { prefs ->
        val rawLevels = prefs[Keys.EQ_BAND_LEVELS].orEmpty()
        val parsedLevels = if (rawLevels.isBlank()) {
            emptyList()
        } else {
            rawLevels.split(',').mapNotNull { it.trim().toIntOrNull() }
        }
        PersistedHardwareEffects(
            equalizerEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            presetName = prefs[Keys.EQ_PRESET_NAME].orEmpty().ifBlank { "Normal" },
            bandLevelsMb = parsedLevels,
            bassBoostEnabled = prefs[Keys.BASS_BOOST_ENABLED] ?: false,
            bassBoostStrength = (prefs[Keys.BASS_BOOST_STRENGTH] ?: 0).coerceIn(0, 1000),
            virtualizerEnabled = prefs[Keys.VIRTUALIZER_ENABLED] ?: false,
            virtualizerStrength = (prefs[Keys.VIRTUALIZER_STRENGTH] ?: 0).coerceIn(0, 1000),
            loudnessEnabled = prefs[Keys.LOUDNESS_ENABLED] ?: false,
            loudnessGainMb = (prefs[Keys.LOUDNESS_GAIN_MB] ?: 0).coerceIn(0, 1500),
        )
    }

    suspend fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences) {
        dataStore.edit { prefs ->
            val current = AppearancePreferences(
                themeMode = enumOrDefault(prefs[Keys.THEME_MODE], ThemeMode.SYSTEM),
                themePreset = enumOrDefault(prefs[Keys.THEME_PRESET], ThemePreset.MATERIAL_YOU),
                dynamicColorEnabled = prefs[Keys.DYNAMIC_COLOR] ?: true,
                customAccentArgb = prefs[Keys.CUSTOM_ACCENT],
                customBackgroundArgb = prefs[Keys.CUSTOM_BACKGROUND],
                nowPlayingLayout = enumOrDefault(prefs[Keys.NOW_PLAYING_LAYOUT], NowPlayingLayout.STANDARD),
                artworkShape = enumOrDefault(prefs[Keys.ARTWORK_SHAPE], ArtworkShape.ROUNDED),
                artworkPlayerStyle = enumOrDefault(prefs[Keys.ARTWORK_PLAYER_STYLE], ArtworkPlayerStyle.VINYL_ROTATING),
                progressBarStyle = enumOrDefault(prefs[Keys.PROGRESS_BAR_STYLE], ProgressBarStyle.WAVY_SQUIGGLE),
                widgetThemeStyle = resolveWidgetThemeStyle(prefs[Keys.WIDGET_THEME_STYLE]),
                widgetShowAlbum = prefs[Keys.WIDGET_SHOW_ALBUM] ?: true,
                widgetShowPreviousButton = prefs[Keys.WIDGET_SHOW_PREV] ?: true,
                widgetCornerRadiusDp = (prefs[Keys.WIDGET_CORNER_RADIUS] ?: 20).coerceIn(4, 28),
                widgetTransparencyPercent = (prefs[Keys.WIDGET_TRANSPARENCY] ?: 1).coerceIn(1, 100),
                miniPlayerCompact = prefs[Keys.MINI_PLAYER_COMPACT] ?: false,
                animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: true,
                blurEffectsEnabled = prefs[Keys.BLUR_EFFECTS_ENABLED] ?: true,
                gridColumns = (prefs[Keys.GRID_COLUMNS] ?: 2).coerceIn(2, 4),
                listDensity = enumOrDefault(prefs[Keys.LIST_DENSITY], ListDensity.STANDARD),
                visibleHomeSections = prefs[Keys.VISIBLE_HOME_SECTIONS]
                    ?.split(',')
                    ?.mapNotNull { n -> HomeSection.entries.firstOrNull { it.name == n } }
                    ?.ifEmpty { HomeSection.entries }
                    ?: HomeSection.entries,
                hiddenLibraryCategories = prefs[Keys.HIDDEN_LIBRARY_CATEGORIES].orEmpty()
                    .mapNotNull { n -> LibraryCategory.entries.firstOrNull { it.name == n } }
                    .toSet(),
            )
            val updated = transform(current)
            prefs[Keys.THEME_MODE] = updated.themeMode.name
            prefs[Keys.THEME_PRESET] = updated.themePreset.name
            prefs[Keys.DYNAMIC_COLOR] = updated.dynamicColorEnabled
            val customAccent = updated.customAccentArgb
            if (customAccent != null) {
                prefs[Keys.CUSTOM_ACCENT] = customAccent
            } else {
                prefs.remove(Keys.CUSTOM_ACCENT)
            }
            val customBg = updated.customBackgroundArgb
            if (customBg != null) {
                prefs[Keys.CUSTOM_BACKGROUND] = customBg
            } else {
                prefs.remove(Keys.CUSTOM_BACKGROUND)
            }
            prefs[Keys.NOW_PLAYING_LAYOUT] = updated.nowPlayingLayout.name
            prefs[Keys.ARTWORK_SHAPE] = updated.artworkShape.name
            prefs[Keys.ARTWORK_PLAYER_STYLE] = updated.artworkPlayerStyle.name
            prefs[Keys.PROGRESS_BAR_STYLE] = updated.progressBarStyle.name
            prefs[Keys.WIDGET_THEME_STYLE] = updated.widgetThemeStyle.name
            prefs[Keys.WIDGET_SHOW_ALBUM] = updated.widgetShowAlbum
            prefs[Keys.WIDGET_SHOW_PREV] = updated.widgetShowPreviousButton
            prefs[Keys.WIDGET_CORNER_RADIUS] = updated.widgetCornerRadiusDp.coerceIn(4, 28)
            prefs[Keys.WIDGET_TRANSPARENCY] = updated.widgetTransparencyPercent.coerceIn(1, 100)
            prefs[Keys.MINI_PLAYER_COMPACT] = updated.miniPlayerCompact
            prefs[Keys.ANIMATIONS_ENABLED] = updated.animationsEnabled
            prefs[Keys.BLUR_EFFECTS_ENABLED] = updated.blurEffectsEnabled
            prefs[Keys.GRID_COLUMNS] = updated.gridColumns.coerceIn(2, 4)
            prefs[Keys.LIST_DENSITY] = updated.listDensity.name
            prefs[Keys.VISIBLE_HOME_SECTIONS] = updated.visibleHomeSections.joinToString(",") { it.name }
            prefs[Keys.HIDDEN_LIBRARY_CATEGORIES] = updated.hiddenLibraryCategories.map { it.name }.toSet()
        }
    }

    suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) {
        dataStore.edit { prefs ->
            val current = PlaybackPreferences(
                audioEngine = enumOrDefault(prefs[Keys.AUDIO_ENGINE], AudioEnginePreference.AUTO),
                gaplessPlayback = prefs[Keys.GAPLESS_PLAYBACK] ?: true,
                crossfadeDurationSec = prefs[Keys.CROSSFADE_SEC] ?: 0,
                fadeInOutOnPause = prefs[Keys.FADE_ON_PAUSE] ?: true,
                playbackSpeed = prefs[Keys.PLAYBACK_SPEED] ?: 1.0f,
                pitch = prefs[Keys.PITCH] ?: 1.0f,
                skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
                rememberLastPosition = prefs[Keys.REMEMBER_LAST_POS] ?: true,
                resumeOnStartup = prefs[Keys.RESUME_ON_STARTUP] ?: false,
                audioFocusBehavior = enumOrDefault(prefs[Keys.AUDIO_FOCUS_BEHAVIOR], AudioFocusBehavior.DUCK_AND_PAUSE),
                headsetBehavior = enumOrDefault(prefs[Keys.HEADSET_BEHAVIOR], HeadsetBehavior.PAUSE_ON_UNPLUG),
                shakeToSkipEnabled = prefs[Keys.SHAKE_TO_SKIP] ?: false,
                lyricFontSizeSp = prefs[Keys.LYRIC_FONT_SIZE_SP] ?: 18,
                fetchLyricsOnline = prefs[Keys.FETCH_LYRICS_ONLINE] ?: false,
                lrclibBaseUrl = normalizeLrclibBaseUrl(prefs[Keys.LRCLIB_BASE_URL]),
                preferSyncedLyrics = prefs[Keys.PREFER_SYNCED_LYRICS] ?: true,
                autoScanOnStartup = prefs[Keys.AUTO_SCAN_ON_STARTUP] ?: true,
                largeFileThresholdMb = prefs[Keys.LARGE_FILE_THRESHOLD_MB] ?: 25,
            )
            val updated = transform(current)
            prefs[Keys.AUDIO_ENGINE] = updated.audioEngine.name
            prefs[Keys.GAPLESS_PLAYBACK] = updated.gaplessPlayback
            prefs[Keys.CROSSFADE_SEC] = updated.crossfadeDurationSec.coerceIn(0, 12)
            prefs[Keys.FADE_ON_PAUSE] = updated.fadeInOutOnPause
            prefs[Keys.PLAYBACK_SPEED] = updated.playbackSpeed.coerceIn(0.5f, 3.0f)
            prefs[Keys.PITCH] = updated.pitch.coerceIn(0.5f, 2.0f)
            prefs[Keys.SKIP_SILENCE] = updated.skipSilence
            prefs[Keys.REMEMBER_LAST_POS] = updated.rememberLastPosition
            prefs[Keys.RESUME_ON_STARTUP] = updated.resumeOnStartup
            prefs[Keys.AUDIO_FOCUS_BEHAVIOR] = updated.audioFocusBehavior.name
            prefs[Keys.HEADSET_BEHAVIOR] = updated.headsetBehavior.name
            prefs[Keys.SHAKE_TO_SKIP] = updated.shakeToSkipEnabled
            prefs[Keys.LYRIC_FONT_SIZE_SP] = updated.lyricFontSizeSp.coerceIn(12, 32)
            prefs[Keys.FETCH_LYRICS_ONLINE] = updated.fetchLyricsOnline
            prefs[Keys.LRCLIB_BASE_URL] = normalizeLrclibBaseUrl(updated.lrclibBaseUrl)
            prefs[Keys.PREFER_SYNCED_LYRICS] = updated.preferSyncedLyrics
            prefs[Keys.AUTO_SCAN_ON_STARTUP] = updated.autoScanOnStartup
            prefs[Keys.LARGE_FILE_THRESHOLD_MB] = updated.largeFileThresholdMb.coerceIn(5, 500)
        }
    }

    suspend fun setExcludedFolders(folders: Set<String>) {
        dataStore.edit { it[Keys.EXCLUDED_FOLDERS] = folders }
    }

    suspend fun updateSafTreeUris(transform: (Set<String>) -> Set<String>) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.SAF_TREE_URIS].orEmpty()
            prefs[Keys.SAF_TREE_URIS] = transform(current)
        }
    }

    suspend fun setSongSortOrder(sortOrder: SortOrder) {
        dataStore.edit { it[Keys.SONG_SORT_ORDER] = sortOrder.name }
    }

    fun saveLastPlaybackPosition(
        songId: Long,
        positionMs: Long,
        queueIds: List<Long>? = null,
    ) {
        positionPrefs.edit().apply {
            putLong(PREF_LAST_PLAYED_SONG_ID, songId)
            putLong(PREF_LAST_PLAYED_POS_MS, positionMs.coerceAtLeast(0L))
            if (queueIds != null) {
                putString(PREF_LAST_PLAYED_QUEUE_IDS, encodeQueueIds(queueIds))
            }
            apply()
        }
    }

    fun clearLastPlaybackPosition() {
        positionPrefs.edit()
            .remove(PREF_LAST_PLAYED_SONG_ID)
            .remove(PREF_LAST_PLAYED_POS_MS)
            .remove(PREF_LAST_PLAYED_QUEUE_IDS)
            .apply()
    }

    fun getLastPlaybackPosition(): Pair<Long, Long> {
        val songId = positionPrefs.getLong(PREF_LAST_PLAYED_SONG_ID, 0L)
        val posMs = positionPrefs.getLong(PREF_LAST_PLAYED_POS_MS, 0L).coerceAtLeast(0L)
        return songId to posMs
    }

    fun getLastPlaybackSession(): LastPlaybackSession {
        val songId = positionPrefs.getLong(PREF_LAST_PLAYED_SONG_ID, 0L)
        val posMs = positionPrefs.getLong(PREF_LAST_PLAYED_POS_MS, 0L).coerceAtLeast(0L)
        val rawQueue = positionPrefs.getString(PREF_LAST_PLAYED_QUEUE_IDS, null)
        return LastPlaybackSession(
            songId = songId,
            positionMs = posMs,
            queueIds = decodeQueueIds(rawQueue),
        )
    }

    private companion object {
        const val PREF_LAST_PLAYED_SONG_ID = "last_played_song_id"
        const val PREF_LAST_PLAYED_POS_MS = "last_played_pos_ms"
        const val PREF_LAST_PLAYED_QUEUE_IDS = "last_played_queue_ids"
    }

    suspend fun setReplayGainMode(mode: ReplayGainMode) {
        dataStore.edit { it[Keys.REPLAY_GAIN_MODE] = mode.name }
    }

    suspend fun setBalance(balance: Float) {
        dataStore.edit { it[Keys.BALANCE] = balance.coerceIn(-1f, 1f) }
    }

    suspend fun setMonoEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.MONO_ENABLED] = enabled }
    }

    suspend fun setVolumeBoostDb(db: Float) {
        dataStore.edit { it[Keys.VOLUME_BOOST_DB] = db.coerceIn(0f, 6f) }
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.EQ_ENABLED] = enabled }
    }

    suspend fun setEqualizerBands(presetName: String, bandLevelsMb: List<Int>) {
        dataStore.edit { prefs ->
            prefs[Keys.EQ_PRESET_NAME] = presetName.ifBlank { "Custom" }
            prefs[Keys.EQ_BAND_LEVELS] = bandLevelsMb.joinToString(",")
        }
    }

    suspend fun setBassBoost(enabled: Boolean, strength: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.BASS_BOOST_ENABLED] = enabled
            prefs[Keys.BASS_BOOST_STRENGTH] = strength.coerceIn(0, 1000)
        }
    }

    suspend fun setVirtualizer(enabled: Boolean, strength: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.VIRTUALIZER_ENABLED] = enabled
            prefs[Keys.VIRTUALIZER_STRENGTH] = strength.coerceIn(0, 1000)
        }
    }

    suspend fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.LOUDNESS_ENABLED] = enabled
            prefs[Keys.LOUDNESS_GAIN_MB] = gainMb.coerceIn(0, 1500)
        }
    }

    suspend fun resetAll() {
        resetPreferencesAndPositionPrefs(
            clearDataStore = { dataStore.edit { it.clear() } },
            clearPositionPrefs = { clearLastPlaybackPosition() },
            ioDispatcher = Dispatchers.IO,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}

data class LastPlaybackSession(
    val songId: Long,
    val positionMs: Long,
    val queueIds: List<Long>,
)

internal fun encodeQueueIds(queueIds: List<Long>): String =
    queueIds.asSequence().filter { it > 0L }.joinToString(",")

internal fun resolveWidgetThemeStyle(raw: String?): WidgetThemeStyle {
    if (raw.isNullOrBlank()) return WidgetThemeStyle.PRIMARY_TINT
    return WidgetThemeStyle.entries.firstOrNull { it.name == raw } ?: WidgetThemeStyle.PRIMARY_TINT
}

internal fun decodeQueueIds(raw: String?): List<Long> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split(',')
        .mapNotNull { token -> token.trim().toLongOrNull()?.takeIf { it > 0L } }
}

internal suspend inline fun resetPreferencesAndPositionPrefs(
    crossinline clearDataStore: suspend () -> Unit,
    crossinline clearPositionPrefs: () -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    clearDataStore()
    withContext(ioDispatcher) {
        clearPositionPrefs()
    }
}
