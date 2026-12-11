package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackRepositoryImpl @Inject constructor(
    private val controller: PlaybackController,
    private val preferencesDataSource: YaazhPreferencesDataSource,
) : PlaybackRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        scope.launch {
            val savedEffects = preferencesDataSource.hardwareEffects.first()
            controller.audioEffectsController.restorePersistedState(
                equalizerEnabled = savedEffects.equalizerEnabled,
                presetName = savedEffects.presetName,
                bandLevelsMb = savedEffects.bandLevelsMb,
                bassBoostEnabled = savedEffects.bassBoostEnabled,
                bassBoostStrength = savedEffects.bassBoostStrength,
                virtualizerEnabled = savedEffects.virtualizerEnabled,
                virtualizerStrength = savedEffects.virtualizerStrength,
                loudnessEnabled = savedEffects.loudnessEnabled,
                loudnessGainMb = savedEffects.loudnessGainMb,
            )
        }
        scope.launch {
            combine(
                preferencesDataSource.playbackPreferences,
                preferencesDataSource.replayGainMode,
                preferencesDataSource.balance,
                preferencesDataSource.monoEnabled,
                preferencesDataSource.volumeBoostDb,
            ) { prefs, rg, bal, mono, boost ->
                listOf(prefs, rg, bal, mono, boost)
            }.distinctUntilChanged().collect { values ->
                val prefs = values[0] as com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
                val rg = values[1] as com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
                val bal = values[2] as Float
                val mono = values[3] as Boolean
                val boost = values[4] as Float
                controller.applyPreferences(prefs, rg, bal, mono, boost)
            }
        }
    }

    override val playbackState: Flow<PlaybackState> = controller.playbackState
    override val decoderDiagnostics: Flow<DecoderDiagnostics> = controller.diagnostics
    override val isServiceActive: Flow<Boolean> = controller.serviceActiveFlow
    override fun observeAccuratePosition(intervalMs: Long): Flow<Long> =
        controller.observeAccuratePosition(intervalMs)

    override fun playSongs(songs: List<Song>, startIndex: Int) = controller.playSongs(songs, startIndex)
    override fun playNext(songs: List<Song>) = controller.playNext(songs)
    override fun addToQueue(songs: List<Song>) = controller.addToQueue(songs)
    override fun removeFromQueue(index: Int) = controller.removeFromQueue(index)
    override fun moveQueueItem(fromIndex: Int, toIndex: Int) = controller.moveQueueItem(fromIndex, toIndex)
    override fun clearQueue() = controller.clearQueue()
    override fun togglePlayPause() = controller.togglePlayPause()
    override fun play() = controller.play()
    override fun pause() = controller.pause()
    override fun seekTo(positionMs: Long) = controller.seekTo(positionMs)
    override fun skipToNext() = controller.skipToNext()
    override fun skipToPrevious() = controller.skipToPrevious()
    override fun skipToQueueIndex(index: Int) = controller.skipToQueueIndex(index)
    override fun toggleShuffle() = controller.toggleShuffle()
    override fun cycleRepeatMode() = controller.cycleRepeatMode()
    override fun setRepeatMode(mode: RepeatMode) = controller.setRepeatMode(mode)
    override fun setPlaybackSpeed(speed: Float) = controller.setPlaybackSpeed(speed)
    override fun setPitch(pitch: Float) = controller.setPitch(pitch)
    override fun setSleepTimer(durationMs: Long?) = controller.setSleepTimer(durationMs)
    override fun playExternalUri(uriString: String, displayTitle: String?) = controller.playExternalUri(uriString, displayTitle)
    override fun clearError() = controller.clearError()
}
