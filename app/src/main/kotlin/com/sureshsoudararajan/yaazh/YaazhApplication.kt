package com.sureshsoudararajan.yaazh

import android.app.Application
import android.os.StrictMode
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import com.sureshsoudararajan.yaazh.widget.YaazhWidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class YaazhApplication : Application() {

    @Inject
    lateinit var playbackRepository: PlaybackRepository

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build(),
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectAll()
                    .penaltyLog()
                    .build(),
            )
        }
        @OptIn(FlowPreview::class)
        appScope.launch {
            combine(
                playbackRepository.playbackState.distinctUntilChanged { old, new ->
                    old.currentSong?.id == new.currentSong?.id &&
                        old.currentSong?.title == new.currentSong?.title &&
                        old.currentSong?.artist == new.currentSong?.artist &&
                        old.currentSong?.album == new.currentSong?.album &&
                        old.currentSong?.audioFormat == new.currentSong?.audioFormat &&
                        old.currentSong?.artworkUri == new.currentSong?.artworkUri &&
                        old.isPlaying == new.isPlaying &&
                        old.canSkipPrevious == new.canSkipPrevious &&
                        old.canSkipNext == new.canSkipNext
                },
                preferencesRepository.appearancePreferences.distinctUntilChanged { old, new ->
                    old.widgetThemeStyle == new.widgetThemeStyle &&
                        old.widgetShowAlbum == new.widgetShowAlbum &&
                        old.widgetShowPreviousButton == new.widgetShowPreviousButton &&
                        old.widgetCornerRadiusDp == new.widgetCornerRadiusDp &&
                        old.widgetTransparencyPercent == new.widgetTransparencyPercent &&
                        old.themePreset == new.themePreset &&
                        old.themeMode == new.themeMode &&
                        old.customAccentArgb == new.customAccentArgb
                },
                playbackRepository.isServiceActive.distinctUntilChanged(),
            ) { state, appearance, serviceActive ->
                Triple(state, appearance, serviceActive)
            }
                .debounce(60L)
                .collect { (state, appearance, serviceActive) ->
                runCatching {
                    YaazhWidgetUpdater.updateAllNow(
                        context = this@YaazhApplication,
                        state = state,
                        appearance = appearance,
                        isServiceActive = serviceActive,
                    )
                }
            }
        }
    }
}
