package com.sureshsoudararajan.yaazh.core.audio

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.OpenableColumns
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.sureshsoudararajan.yaazh.core.audio.dsp.AudioEffectsController
import com.sureshsoudararajan.yaazh.core.audio.dsp.YaazhAudioProcessor
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.model.AudioEnginePreference
import com.sureshsoudararajan.yaazh.core.model.AudioFocusBehavior
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.DecoderDiagnostics
import com.sureshsoudararajan.yaazh.core.model.HeadsetBehavior
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.sqrt
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(UnstableApi::class)
class PlaybackController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
    val audioEffectsController: AudioEffectsController,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.main)
    private val backgroundScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    val yaazhAudioProcessor = YaazhAudioProcessor()

    @Volatile
    private var enginePreference: AudioEnginePreference = AudioEnginePreference.AUTO

    @Volatile
    private var playbackPreferences: PlaybackPreferences = PlaybackPreferences()

    @Volatile
    private var replayGainMode: ReplayGainMode = ReplayGainMode.OFF

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _diagnostics = MutableStateFlow(buildInitialDiagnostics())
    val diagnostics: StateFlow<DecoderDiagnostics> = _diagnostics.asStateFlow()

    init {
        // Populate FFmpeg native diagnostics off the main thread so startup never loads .so libraries synchronously.
        backgroundScope.launch {
            _diagnostics.value = buildDiagnostics(0)
        }
    }

    private var player: ExoPlayer? = null
    @Volatile
    private var playerInstanceGeneration: Long = 0L
    private var pendingResumePositionMs: Long = 0L
    private var pendingResumeRepeatMode: Int = Player.REPEAT_MODE_OFF
    private var pendingResumeShuffleEnabled: Boolean = false
    @Volatile
    private var serviceStarted = false
    private val _serviceActive = MutableStateFlow(false)
    val serviceActiveFlow: StateFlow<Boolean> = _serviceActive.asStateFlow()
    val isServiceActive: Boolean
        get() = serviceStarted
    private var restoringSession = false
    private var queueSongs: MutableList<Song> = mutableListOf()
    private var unshuffledQueue: MutableList<Song>? = null
    private var queueGeneration: Long = 0L
    private var logicalShuffleEnabled = false
    private var windowStartIndex = 0
    private var windowEndExclusive = 0
    private var lastLogicalIndex = -1
    private var crossfadeTriggeredForIndex = -1
    private var playSongsJob: Job? = null
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var fadeJob: Job? = null

    private var onPlaybackRecorded: ((Song, Long) -> Unit)? = null
    private var onPositionSaved: ((Long, Long, List<Long>?) -> Unit)? = null
    private var onSessionCleared: (() -> Unit)? = null
    private var onListeningTimeAdded: ((Long, Long) -> Unit)? = null
    private var listeningStartElapsedMs: Long = 0L
    private var activeListeningSongId: Long = 0L

    fun setPlaybackCallbacks(
        onRecorded: (Song, Long) -> Unit,
        onPositionSave: (Long, Long, List<Long>?) -> Unit,
        onListeningTime: ((Long, Long) -> Unit)? = null,
        onSessionCleared: (() -> Unit)? = null,
    ) {
        onPlaybackRecorded = onRecorded
        onPositionSaved = onPositionSave
        onListeningTimeAdded = onListeningTime
        this.onSessionCleared = onSessionCleared
    }

    @JvmOverloads
    @Synchronized
    fun getOrCreatePlayer(rehydratePendingQueue: Boolean = true): ExoPlayer {
        player?.let { return it }

        val renderersFactory = YaazhRenderersFactory(context, yaazhAudioProcessor)
        val mediaSourceFactory = YaazhMediaSourceFactory(
            context = context,
            dispatchers = dispatchers,
            enginePreferenceProvider = { enginePreference },
        )

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 2_500,
                /* maxBufferMs = */ 8_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .build()

        val exo = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ playbackPreferences.audioFocusBehavior != AudioFocusBehavior.IGNORE,
            )
            .setHandleAudioBecomingNoisy(shouldPauseOnUnplug(playbackPreferences.headsetBehavior))
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val prefs = playbackPreferences
        val targetSpeed = prefs.playbackSpeed.coerceIn(0.5f, 3.0f)
        val targetPitch = prefs.pitch.coerceIn(0.5f, 2.0f)
        exo.pauseAtEndOfMediaItems = !prefs.gaplessPlayback
        exo.skipSilenceEnabled = prefs.skipSilence
        exo.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
        lastAppliedAudioFocus = prefs.audioFocusBehavior
        lastAppliedGaplessPlayback = prefs.gaplessPlayback
        lastAppliedHeadsetBehavior = prefs.headsetBehavior
        lastAppliedSkipSilence = prefs.skipSilence
        lastAppliedSpeed = targetSpeed
        lastAppliedPitch = targetPitch

        exo.addListener(playerListener)
        player = exo
        val gen = ++playerInstanceGeneration
        updateHeadsetDeviceCallback(prefs.headsetBehavior)
        attachAudioEffectsAsync(exo.audioSessionId, gen)
        if (rehydratePendingQueue && queueSongs.isNotEmpty()) {
            rehydratePendingQueueIntoPlayer(exo)
        }
        return exo
    }

    private fun rehydratePendingQueueIntoPlayer(exo: ExoPlayer) {
        val restoreIdx = lastLogicalIndex.takeIf { it in queueSongs.indices } ?: 0
        val start = (restoreIdx - WINDOW_RADIUS).coerceAtLeast(0)
        val end = (restoreIdx + WINDOW_RADIUS + 1).coerceAtMost(queueSongs.size)
        val items = queueSongs.subList(start, end).map { it.toMediaItem() }
        val resumePos = pendingResumePositionMs.coerceAtLeast(0L)
        pendingResumePositionMs = 0L
        windowStartIndex = start
        windowEndExclusive = end
        lastLogicalIndex = restoreIdx
        restoringSession = true
        try {
            exo.repeatMode = pendingResumeRepeatMode
            exo.shuffleModeEnabled = !isWindowedQueue() && pendingResumeShuffleEnabled
            exo.setMediaItems(items, restoreIdx - start, resumePos)
            exo.prepare()
        } finally {
            restoringSession = false
        }
    }

    private fun attachAudioEffectsAsync(sessionId: Int, generation: Long = playerInstanceGeneration) {
        if (sessionId <= 0) return
        backgroundScope.launch {
            if (generation != playerInstanceGeneration) return@launch
            audioEffectsController.attachToAudioSession(sessionId)
            _diagnostics.value = buildDiagnostics(sessionId)
        }
    }

    private var lastAppliedAudioFocus: AudioFocusBehavior? = null
    private var lastAppliedGaplessPlayback: Boolean? = null
    private var lastAppliedHeadsetBehavior: HeadsetBehavior? = null
    private var lastAppliedSkipSilence: Boolean? = null
    private var lastAppliedSpeed: Float? = null
    private var lastAppliedPitch: Float? = null
    private var headsetDeviceCallback: AudioDeviceCallback? = null
    private val knownHeadsetDeviceIds = mutableSetOf<Int>()
    private var shakeSensorRegistered = false
    private var lastShakeTriggeredElapsedMs = 0L

    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!playbackPreferences.shakeToSkipEnabled) return
            val p = player ?: return
            if (!p.isPlaying) return
            val gx = event.values[0] / SensorManager.GRAVITY_EARTH
            val gy = event.values[1] / SensorManager.GRAVITY_EARTH
            val gz = event.values[2] / SensorManager.GRAVITY_EARTH
            val gForce = sqrt(gx * gx + gy * gy + gz * gz)
            if (gForce > SHAKE_G_THRESHOLD) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastShakeTriggeredElapsedMs >= SHAKE_COOLDOWN_MS) {
                    lastShakeTriggeredElapsedMs = now
                    skipToNext()
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun applyPreferences(prefs: PlaybackPreferences, rgMode: ReplayGainMode, balance: Float, mono: Boolean, boostDb: Float) {
        playbackPreferences = prefs
        enginePreference = prefs.audioEngine
        replayGainMode = rgMode

        yaazhAudioProcessor.balance = balance
        yaazhAudioProcessor.monoEnabled = mono
        yaazhAudioProcessor.volumeBoostDb = boostDb
        audioEffectsController.updateDspState(
            balance = balance,
            monoEnabled = mono,
            replayGainMode = rgMode,
            volumeBoostDb = boostDb,
        )

        scope.launch {
            player?.let { p ->
                if (lastAppliedAudioFocus != prefs.audioFocusBehavior) {
                    lastAppliedAudioFocus = prefs.audioFocusBehavior
                    p.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                            .setUsage(C.USAGE_MEDIA)
                            .build(),
                        prefs.audioFocusBehavior != AudioFocusBehavior.IGNORE,
                    )
                }
                if (lastAppliedGaplessPlayback != prefs.gaplessPlayback) {
                    lastAppliedGaplessPlayback = prefs.gaplessPlayback
                    p.pauseAtEndOfMediaItems = !prefs.gaplessPlayback
                }
                if (lastAppliedHeadsetBehavior != prefs.headsetBehavior) {
                    lastAppliedHeadsetBehavior = prefs.headsetBehavior
                    p.setHandleAudioBecomingNoisy(shouldPauseOnUnplug(prefs.headsetBehavior))
                    updateHeadsetDeviceCallback(prefs.headsetBehavior)
                }
                if (lastAppliedSkipSilence != prefs.skipSilence) {
                    lastAppliedSkipSilence = prefs.skipSilence
                    p.skipSilenceEnabled = prefs.skipSilence
                }
                val targetSpeed = prefs.playbackSpeed.coerceIn(0.5f, 3.0f)
                val targetPitch = prefs.pitch.coerceIn(0.5f, 2.0f)
                if (lastAppliedPitch != targetPitch || lastAppliedSpeed != targetSpeed) {
                    lastAppliedSpeed = targetSpeed
                    lastAppliedPitch = targetPitch
                    p.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
                }
                updateShakeSensorState(p.isPlaying)
                applyReplayGainForCurrentSong()
            }
        }
    }

    /**
     * Restores the previously played queue and playback offset at startup without forcing
     * playback unless [autoPlay] (`resumeOnStartup`) is enabled.
     */
    fun restoreSessionQueue(
        songs: List<Song>,
        startIndex: Int,
        positionMs: Long,
        autoPlay: Boolean,
    ) {
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val safePos = positionMs.coerceAtLeast(0L)
        val snapshot = songs.toList()
        scope.launch {
            if (queueSongs.isNotEmpty() || playSongsJob != null) return@launch
            val start = (safeIndex - WINDOW_RADIUS).coerceAtLeast(0)
            val end = (safeIndex + WINDOW_RADIUS + 1).coerceAtMost(snapshot.size)
            val mediaItems = withContext(dispatchers.default) {
                snapshot.subList(start, end).map { it.toMediaItem() }
            }
            if (queueSongs.isNotEmpty() || playSongsJob != null) return@launch
            val p = getOrCreatePlayer(rehydratePendingQueue = false)
            pendingResumePositionMs = 0L
            pendingResumeShuffleEnabled = false
            queueSongs = snapshot.toMutableList()
            queueGeneration++
            windowStartIndex = start
            windowEndExclusive = end
            lastLogicalIndex = safeIndex
            restoringSession = true
            try {
                p.shuffleModeEnabled = false
                p.setMediaItems(mediaItems, safeIndex - start, safePos)
                p.prepare()
            } finally {
                restoringSession = false
            }
            val canStart = if (autoPlay) ensureServiceStarted() else true
            if (autoPlay && canStart) {
                fadeInAndPlay(p)
            }
            syncStateFromPlayer(p, explicitPositionMs = safePos)
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val snapshot = songs.toList()
        playSongsJob?.cancel()
        queueGeneration++
        unshuffledQueue = null
        logicalShuffleEnabled = false
        playSongsJob = scope.launch {
            val start = (safeIndex - WINDOW_RADIUS).coerceAtLeast(0)
            val end = (safeIndex + WINDOW_RADIUS + 1).coerceAtMost(snapshot.size)
            val mediaItems = withContext(dispatchers.default) {
                snapshot.subList(start, end).map { it.toMediaItem() }
            }
            if (!ensureServiceStarted()) return@launch
            val p = getOrCreatePlayer(rehydratePendingQueue = false)
            pendingResumePositionMs = 0L
            pendingResumeShuffleEnabled = false
            queueSongs = snapshot.toMutableList()
            queueGeneration++
            windowStartIndex = start
            windowEndExclusive = end
            lastLogicalIndex = safeIndex
            p.shuffleModeEnabled = false
            p.setMediaItems(mediaItems, safeIndex - start, 0L)
            p.prepare()
            fadeInAndPlay(p)
            persistSession(p, includeQueue = true, explicitPosMs = 0L)
            syncStateFromPlayer(p)
        }
    }

    fun playNext(songs: List<Song>) {
        if (songs.isEmpty()) return
        scope.launch {
            val p = getOrCreatePlayer()
            if (queueSongs.isEmpty()) {
                playSongs(songs, 0)
                return@launch
            }
            val curLogical = logicalIndex(p).let { if (it >= 0) it else 0 }
            val insertAt = (curLogical + 1).coerceIn(0, queueSongs.size)
            queueSongs.addAll(insertAt, songs)
            queueGeneration++
            unshuffledQueue?.addAll(songs)
            if (insertAt in windowStartIndex..windowEndExclusive) {
                val localInsert = (insertAt - windowStartIndex).coerceIn(0, p.mediaItemCount)
                p.addMediaItems(localInsert, songs.map { it.toMediaItem() })
                windowEndExclusive += songs.size
            } else if (insertAt < windowStartIndex) {
                windowStartIndex += songs.size
                windowEndExclusive += songs.size
            }
            syncStateFromPlayer(p)
            persistSession(p, includeQueue = true)
        }
    }

    fun addToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        scope.launch {
            val p = getOrCreatePlayer()
            if (queueSongs.isEmpty()) {
                playSongs(songs, 0)
                return@launch
            }
            val oldSize = queueSongs.size
            queueSongs.addAll(songs)
            queueGeneration++
            unshuffledQueue?.addAll(songs)
            if (windowEndExclusive == oldSize) {
                val capacityLeft = (windowStartIndex + MAX_WINDOW_ITEMS - oldSize).coerceAtLeast(0)
                if (capacityLeft > 0) {
                    val toAppend = songs.take(capacityLeft)
                    p.addMediaItems(toAppend.map { it.toMediaItem() })
                    windowEndExclusive += toAppend.size
                }
            }
            syncStateFromPlayer(p)
            persistSession(p, includeQueue = true)
        }
    }

    fun removeFromQueue(index: Int) {
        scope.launch {
            val p = player ?: return@launch
            if (index in queueSongs.indices) {
                val removed = queueSongs.removeAt(index)
                queueGeneration++
                unshuffledQueue?.remove(removed)
                if (index in windowStartIndex until windowEndExclusive) {
                    val localIdx = index - windowStartIndex
                    if (localIdx in 0 until p.mediaItemCount) {
                        p.removeMediaItem(localIdx)
                    }
                    windowEndExclusive = (windowEndExclusive - 1).coerceAtLeast(windowStartIndex)
                    if (queueSongs.isNotEmpty()) {
                        maybeExtendWindow(p)
                    }
                } else if (index < windowStartIndex) {
                    windowStartIndex = (windowStartIndex - 1).coerceAtLeast(0)
                    windowEndExclusive = (windowEndExclusive - 1).coerceAtLeast(windowStartIndex)
                }
                if (queueSongs.isEmpty()) {
                    resetEmptyQueueState(p)
                } else {
                    lastLogicalIndex = logicalIndex(p)
                    syncStateFromPlayer(p)
                    persistSession(p, includeQueue = true)
                }
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        scope.launch {
            val p = player ?: return@launch
            if (fromIndex in queueSongs.indices && toIndex in queueSongs.indices && fromIndex != toIndex) {
                val curLogical = logicalIndex(p)
                val moved = queueSongs.removeAt(fromIndex)
                queueSongs.add(toIndex, moved)
                queueGeneration++
                val newCurLogical = when {
                    curLogical < 0 -> -1
                    fromIndex == curLogical -> toIndex
                    fromIndex < curLogical && toIndex >= curLogical -> curLogical - 1
                    fromIndex > curLogical && toIndex <= curLogical -> curLogical + 1
                    else -> curLogical
                }
                if (fromIndex in windowStartIndex until windowEndExclusive &&
                    toIndex in windowStartIndex until windowEndExclusive
                ) {
                    p.moveMediaItem(fromIndex - windowStartIndex, toIndex - windowStartIndex)
                } else if (newCurLogical in queueSongs.indices) {
                    reanchorWindowAroundCurrentItem(p, newCurLogical)
                }
                lastLogicalIndex = logicalIndex(p)
                syncStateFromPlayer(p)
                persistSession(p, includeQueue = true)
            }
        }
    }

    fun removeSongIdsFromQueue(songIds: Set<Long>) {
        if (songIds.isEmpty()) return
        scope.launch {
            val p = player
            var changed = false
            for (idx in queueSongs.indices.reversed()) {
                if (queueSongs[idx].id !in songIds) continue
                val removed = queueSongs.removeAt(idx)
                unshuffledQueue?.remove(removed)
                changed = true
                if (idx in windowStartIndex until windowEndExclusive) {
                    val localIdx = idx - windowStartIndex
                    if (p != null && localIdx in 0 until p.mediaItemCount) {
                        p.removeMediaItem(localIdx)
                    }
                    windowEndExclusive = (windowEndExclusive - 1).coerceAtLeast(windowStartIndex)
                } else if (idx < windowStartIndex) {
                    windowStartIndex = (windowStartIndex - 1).coerceAtLeast(0)
                    windowEndExclusive = (windowEndExclusive - 1).coerceAtLeast(windowStartIndex)
                }
            }
            if (!changed) return@launch
            queueGeneration++
            if (queueSongs.isEmpty()) {
                resetEmptyQueueState(p)
            } else if (p != null) {
                if (p.mediaItemCount == 0) {
                    reanchorWindowAroundCurrentItem(p, windowStartIndex.coerceIn(0, queueSongs.lastIndex))
                } else {
                    maybeExtendWindow(p)
                }
                lastLogicalIndex = logicalIndex(p)
                syncStateFromPlayer(p)
                persistSession(p, includeQueue = true)
            } else {
                _playbackState.update { it.copy(queue = queueSongs.toList()) }
            }
        }
    }

    fun clearQueue() {
        scope.launch {
            playSongsJob?.cancel()
            queueSongs.clear()
            queueGeneration++
            resetEmptyQueueState(player)
        }
    }

    private fun resetEmptyQueueState(p: ExoPlayer?) {
        applyEmptyQueueTransition(
            remainingCount = queueSongs.size,
            resetIndicesAndFlags = { reset ->
                unshuffledQueue = null
                logicalShuffleEnabled = reset.logicalShuffleEnabled
                windowStartIndex = reset.windowStartIndex
                windowEndExclusive = reset.windowEndExclusive
                lastLogicalIndex = reset.lastLogicalIndex
                crossfadeTriggeredForIndex = reset.crossfadeTriggeredForIndex
            },
            stopPlayerAndClearItems = {
                fadeJob?.cancel()
                yaazhAudioProcessor.fadeMultiplier = 1f
                p?.playWhenReady = false
                p?.stop()
                p?.clearMediaItems()
                p?.shuffleModeEnabled = false
            },
            clearPersistedSession = { onSessionCleared?.invoke() },
            syncState = {
                if (p != null) {
                    syncStateFromPlayer(p, explicitPositionMs = 0L)
                } else {
                    _playbackState.update { clearPlaybackStateMetadata(it) }
                }
            },
        )
    }

    fun togglePlayPause() {
        scope.launch {
            val p = getOrCreatePlayer()
            if (p.isPlaying) {
                fadeOutAndPause(p)
            } else {
                if (p.mediaItemCount == 0 && queueSongs.isEmpty()) return@launch
                if (!ensureServiceStarted()) return@launch
                if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                    p.prepare()
                }
                fadeInAndPlay(p)
            }
        }
    }

    fun play() {
        scope.launch {
            val p = getOrCreatePlayer()
            if (p.mediaItemCount == 0 && queueSongs.isEmpty()) return@launch
            if (!ensureServiceStarted()) return@launch
            if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                p.prepare()
            }
            fadeInAndPlay(p)
        }
    }

    fun pause() {
        scope.launch {
            player?.let { fadeOutAndPause(it) }
        }
    }

    fun seekTo(positionMs: Long) {
        scope.launch {
            val target = positionMs.coerceAtLeast(0L)
            val p = player
            if (p != null) {
                crossfadeTriggeredForIndex = -1
                if (fadeJob?.isActive != true) {
                    yaazhAudioProcessor.fadeMultiplier = 1f
                }
                p.seekTo(target)
                _playbackState.update { it.copy(positionMs = target) }
                persistSession(p, includeQueue = false, explicitPosMs = target)
            } else if (queueSongs.isNotEmpty()) {
                pendingResumePositionMs = target
                _playbackState.update { it.copy(positionMs = target) }
                val idx = lastLogicalIndex.takeIf { it in queueSongs.indices } ?: 0
                val current = queueSongs.getOrNull(idx)
                if (current != null && current.id > 0L) {
                    val posToSave = if (playbackPreferences.rememberLastPosition) target else 0L
                    onPositionSaved?.invoke(current.id, posToSave, null)
                }
            }
        }
    }

    fun skipToNext() {
        scope.launch {
            val p = player ?: if (queueSongs.isNotEmpty() && ensureServiceStarted()) {
                getOrCreatePlayer()
            } else {
                return@launch
            }
            val curLogical = logicalIndex(p)
            val bounds = currentSkipBounds(p)
            if (!bounds.canSkipNext) return@launch
            when (
                val step = chooseNextStep(
                    queueSize = queueSongs.size,
                    logicalIndex = curLogical,
                    windowEndExclusive = windowEndExclusive,
                    repeatMode = toDomainRepeatMode(p.repeatMode),
                    isWindowed = isWindowedQueue(),
                    hasNextInTimeline = p.hasNextMediaItem(),
                )
            ) {
                SkipStep.PlayerTimeline -> {
                    p.seekToNextMediaItem()
                    if (!p.isPlaying) fadeInAndPlay(p)
                }
                is SkipStep.JumpLogical -> jumpToLogicalIndex(p, step.targetIndex, startPlayback = true)
                SkipStep.None -> Unit
            }
        }
    }

    fun skipToPrevious() {
        scope.launch {
            val p = player ?: if (queueSongs.isNotEmpty() && ensureServiceStarted()) {
                getOrCreatePlayer()
            } else {
                return@launch
            }
            val curLogical = logicalIndex(p)
            val bounds = currentSkipBounds(p)
            if (!bounds.canSkipPrevious) return@launch
            if (p.currentPosition > 3_000L) {
                crossfadeTriggeredForIndex = -1
                if (fadeJob?.isActive != true) {
                    yaazhAudioProcessor.fadeMultiplier = 1f
                }
                p.seekTo(0L)
                if (!p.isPlaying) fadeInAndPlay(p)
            } else {
                when (
                    val step = choosePreviousStep(
                        queueSize = queueSongs.size,
                        logicalIndex = curLogical,
                        windowStartIndex = windowStartIndex,
                        repeatMode = toDomainRepeatMode(p.repeatMode),
                        isWindowed = isWindowedQueue(),
                        hasPreviousInTimeline = p.hasPreviousMediaItem(),
                    )
                ) {
                    SkipStep.PlayerTimeline -> {
                        p.seekToPreviousMediaItem()
                        if (!p.isPlaying) fadeInAndPlay(p)
                    }
                    is SkipStep.JumpLogical -> jumpToLogicalIndex(p, step.targetIndex, startPlayback = true)
                    SkipStep.None -> Unit
                }
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        scope.launch {
            val p = player ?: if (queueSongs.isNotEmpty() && ensureServiceStarted()) {
                getOrCreatePlayer()
            } else {
                return@launch
            }
            if (index in queueSongs.indices) {
                jumpToLogicalIndex(p, index, startPlayback = true)
            }
        }
    }

    fun toggleShuffle() {
        scope.launch {
            val p = getOrCreatePlayer()
            if (queueSongs.size <= MAX_UNWINDOWED_QUEUE_SIZE) {
                unshuffledQueue = null
                logicalShuffleEnabled = false
                p.shuffleModeEnabled = !p.shuffleModeEnabled
                syncStateFromPlayer(p)
                return@launch
            }
            val newShuffle = !logicalShuffleEnabled
            val curIdx = logicalIndex(p)
            val currentSong = queueSongs.getOrNull(curIdx)
            if (newShuffle) {
                val baseSnapshot = queueSongs.toList()
                val startGen = queueGeneration
                val shuffled = shuffleQueueSnapshotIfUnchanged(
                    baseSnapshot = baseSnapshot,
                    currentIndex = curIdx,
                    startGeneration = startGen,
                    currentGeneration = { queueGeneration },
                    defaultDispatcher = dispatchers.default,
                ) ?: return@launch
                unshuffledQueue = baseSnapshot.toMutableList()
                logicalShuffleEnabled = true
                p.shuffleModeEnabled = false
                queueSongs = shuffled
                queueGeneration++
                val anchorIdx = if (currentSong != null) 0 else -1
                reanchorWindowAroundCurrentItem(p, anchorIdx)
            } else {
                logicalShuffleEnabled = false
                p.shuffleModeEnabled = false
                val original = unshuffledQueue?.toMutableList()
                unshuffledQueue = null
                if (original != null) {
                    queueSongs = original
                    queueGeneration++
                    val restoredIdx = currentSong?.let { cur ->
                        queueSongs.indexOfFirst { it.id == cur.id && it.filePath == cur.filePath }
                    } ?: -1
                    reanchorWindowAroundCurrentItem(p, restoredIdx)
                }
            }
            lastLogicalIndex = logicalIndex(p)
            syncStateFromPlayer(p)
            persistSession(p, includeQueue = true)
        }
    }

    fun cycleRepeatMode() {
        val next = when (_playbackState.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(next)
    }

    fun setRepeatMode(mode: RepeatMode) {
        scope.launch {
            val p = getOrCreatePlayer()
            p.repeatMode = when (mode) {
                RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            }
            syncStateFromPlayer(p)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        scope.launch {
            val p = getOrCreatePlayer()
            p.playbackParameters = PlaybackParameters(clamped, p.playbackParameters.pitch)
            _playbackState.update { it.copy(playbackSpeed = clamped) }
        }
    }

    fun setPitch(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        scope.launch {
            val p = getOrCreatePlayer()
            p.playbackParameters = PlaybackParameters(p.playbackParameters.speed, clamped)
            _playbackState.update { it.copy(pitch = clamped) }
        }
    }

    fun setSleepTimer(durationMs: Long?) {
        sleepTimerJob?.cancel()
        if (durationMs == null || durationMs <= 0L) {
            _playbackState.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        sleepTimerJob = scope.launch {
            var remaining = durationMs
            while (remaining > 0L && isActive) {
                _playbackState.update { it.copy(sleepTimerRemainingMs = remaining) }
                val step = minOf(1_000L, remaining)
                delay(step)
                remaining -= step
            }
            _playbackState.update { it.copy(sleepTimerRemainingMs = null) }
            player?.let { fadeOutAndPause(it) }
        }
    }

    fun playExternalUri(uriString: String, displayTitle: String? = null) {
        val uri = uriString.toUri()
        scope.launch {
            val resolved = withContext(dispatchers.io) {
                resolveExternalAudioMetadata(
                    uriString = uriString,
                    explicitDisplayTitle = displayTitle,
                    fallbackLastPathSegment = uri.lastPathSegment,
                    queryDisplayName = {
                        runCatching {
                            context.contentResolver.query(
                                uri,
                                arrayOf(OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )?.use { cursor ->
                                val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (col >= 0 && cursor.moveToFirst()) cursor.getString(col) else null
                            }
                        }.getOrNull()
                    },
                    resolveMimeType = {
                        runCatching { context.contentResolver.getType(uri) }.getOrNull()
                    },
                    detectFromHeader = { mime, fileNameHint ->
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                AudioFormatDetector.detectFromStream(
                                    inputStream = stream,
                                    mimeType = mime,
                                    fileNameOrPath = fileNameHint ?: uriString,
                                )
                            }
                        }.getOrNull()
                    },
                )
            }
            val syntheticId = -((uriString.hashCode().toLong() and 0x7FFF_FFFFL).coerceAtLeast(1L))
            val song = Song(
                id = syntheticId,
                title = resolved.title,
                artist = "External File",
                album = "",
                filePath = uriString,
                contentUri = uriString,
                mimeType = resolved.mimeType,
                audioFormat = resolved.audioFormat,
            )
            playSongs(listOf(song), 0)
        }
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    data class ActiveSongSuspension(
        val songId: Long,
        val positionMs: Long,
        val wasPlaying: Boolean,
    )

    suspend fun suspendIfPlayingSong(songId: Long): ActiveSongSuspension? = withContext(dispatchers.main) {
        val p = player ?: return@withContext null
        val cur = queueSongs.getOrNull(logicalIndex(p)) ?: return@withContext null
        if (cur.id != songId) return@withContext null
        val snapshot = ActiveSongSuspension(
            songId = songId,
            positionMs = p.currentPosition.coerceAtLeast(0L),
            wasPlaying = p.isPlaying || p.playWhenReady,
        )
        if (p.playbackState != Player.STATE_IDLE) {
            p.stop()
        }
        snapshot
    }

    suspend fun resumeAfterFileMutation(updatedSong: Song, suspension: ActiveSongSuspension?) {
        withContext(dispatchers.main) {
            val p = player
            applySongUpdateToQueue(p, updatedSong)
            if (p != null && suspension != null) {
                val curIdx = logicalIndex(p)
                if (queueSongs.getOrNull(curIdx)?.id == suspension.songId) {
                    val localIdx = curIdx - windowStartIndex
                    if (localIdx in 0 until p.mediaItemCount) {
                        p.seekTo(localIdx, suspension.positionMs)
                        p.prepare()
                        if (suspension.wasPlaying) {
                            fadeInAndPlay(p)
                        }
                    }
                    syncStateFromPlayer(p, explicitPositionMs = suspension.positionMs)
                }
            }
        }
    }

    fun updateSongInQueue(updatedSong: Song) {
        scope.launch {
            applySongUpdateToQueue(player, updatedSong)
        }
    }

    private fun applySongUpdateToQueue(p: ExoPlayer?, updatedSong: Song) {
        var changed = false
        val newMediaItem by lazy { updatedSong.toMediaItem() }
        queueSongs.forEachIndexed { idx, existing ->
            if (existing.id == updatedSong.id) {
                queueSongs[idx] = updatedSong
                changed = true
                if (p != null && idx in windowStartIndex until windowEndExclusive) {
                    val localIdx = idx - windowStartIndex
                    if (localIdx in 0 until p.mediaItemCount) {
                        p.replaceMediaItem(localIdx, newMediaItem)
                    }
                }
            }
        }
        unshuffledQueue?.forEachIndexed { idx, existing ->
            if (existing.id == updatedSong.id) {
                unshuffledQueue?.set(idx, updatedSong)
            }
        }
        if (changed) {
            queueGeneration++
            _playbackState.update { state ->
                val newCurrent = if (state.currentSong?.id == updatedSong.id) updatedSong else state.currentSong
                state.copy(currentSong = newCurrent, queue = queueSongs.toList())
            }
        }
    }

    @Synchronized
    fun release() {
        val p = player
        playerInstanceGeneration++
        releasePlaybackResources(
            flushListening = { flushListeningTime(stillPlaying = false) },
            snapshotResumeAndSaveSession = {
                if (p != null) {
                    snapshotResumeStateBeforeRelease(
                        logicalIndex = logicalIndex(p),
                        queueSize = queueSongs.size,
                        currentPositionMs = p.currentPosition,
                        repeatMode = p.repeatMode,
                        shuffleModeEnabled = p.shuffleModeEnabled,
                    )?.let { resume ->
                        lastLogicalIndex = resume.logicalIndex
                        pendingResumePositionMs = resume.positionMs
                        pendingResumeRepeatMode = resume.repeatMode
                        pendingResumeShuffleEnabled = resume.shuffleModeEnabled
                    }
                    saveCurrentPositionIfEnabled(p)
                }
            },
            cancelJobsAndResetGain = {
                positionTickerJob?.cancel()
                positionTickerJob = null
                sleepTimerJob?.cancel()
                sleepTimerJob = null
                fadeJob?.cancel()
                fadeJob = null
                yaazhAudioProcessor.fadeMultiplier = 1f
            },
            unregisterHardware = {
                unregisterHeadsetDeviceCallback()
                updateShakeSensorState(isPlaying = false)
                serviceStarted = false
                _serviceActive.value = false
                audioEffectsController.releaseEffects()
            },
            releasePlayerInstance = {
                p?.removeListener(playerListener)
                p?.release()
                player = null
                _playbackState.update {
                    it.copy(
                        isPlaying = false,
                        sleepTimerRemainingMs = null,
                        activeDecoderName = "Media3 ExoPlayer",
                    )
                }
            },
        )
    }

    private fun flushListeningTime(stillPlaying: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val start = listeningStartElapsedMs
        val songId = activeListeningSongId
        if (start > 0L && songId > 0L) {
            val delta = (now - start).coerceIn(0L, 3_600_000L)
            if (delta > 0L) {
                onListeningTimeAdded?.invoke(songId, delta)
            }
        }
        if (stillPlaying) {
            val currentId = player?.let { p -> queueSongs.getOrNull(logicalIndex(p)) }?.id ?: 0L
            activeListeningSongId = currentId
            listeningStartElapsedMs = if (currentId > 0L) now else 0L
        } else {
            listeningStartElapsedMs = 0L
        }
    }

    private fun fadeInAndPlay(p: ExoPlayer) {
        fadeJob?.cancel()
        if (playbackPreferences.fadeInOutOnPause) {
            yaazhAudioProcessor.fadeMultiplier = 0.05f
            p.play()
            fadeJob = scope.launch {
                val steps = 10
                for (step in 1..steps) {
                    delay(20L)
                    yaazhAudioProcessor.fadeMultiplier = (step.toFloat() / steps).coerceIn(0.05f, 1.0f)
                }
                yaazhAudioProcessor.fadeMultiplier = 1.0f
            }
        } else {
            yaazhAudioProcessor.fadeMultiplier = 1.0f
            p.play()
        }
    }

    private fun fadeOutAndPause(p: ExoPlayer) {
        val fadingInOrIdle = fadeJob?.isActive == true
        fadeJob?.cancel()
        if (playbackPreferences.fadeInOutOnPause && p.isPlaying && !fadingInOrIdle) {
            val startGain = yaazhAudioProcessor.fadeMultiplier.coerceIn(0.1f, 1.0f)
            fadeJob = scope.launch {
                val steps = 8
                for (step in (steps - 1) downTo 1) {
                    yaazhAudioProcessor.fadeMultiplier = (startGain * step / steps).coerceIn(0.05f, 1.0f)
                    delay(20L)
                }
                p.pause()
                yaazhAudioProcessor.fadeMultiplier = 1.0f
                saveCurrentPositionIfEnabled(p)
            }
        } else {
            p.pause()
            yaazhAudioProcessor.fadeMultiplier = 1.0f
            saveCurrentPositionIfEnabled(p)
        }
    }

    private fun saveCurrentPositionIfEnabled(p: ExoPlayer) {
        persistSession(p, includeQueue = true)
    }

    private fun persistSession(
        p: ExoPlayer,
        includeQueue: Boolean,
        explicitPosMs: Long? = null,
    ) {
        if (restoringSession) return
        val current = queueSongs.getOrNull(logicalIndex(p)) ?: return
        if (current.id <= 0L) return
        val rawPos = (explicitPosMs ?: p.currentPosition).coerceAtLeast(0L)
        val posToSave = if (playbackPreferences.rememberLastPosition) rawPos else 0L
        val queueIds = if (includeQueue) queueSongs.map { it.id }.filter { it > 0L } else null
        onPositionSaved?.invoke(current.id, posToSave, queueIds)
    }

    private fun shouldPauseOnUnplug(behavior: HeadsetBehavior): Boolean =
        behavior == HeadsetBehavior.PAUSE_ON_UNPLUG || behavior == HeadsetBehavior.PAUSE_AND_RESUME

    private fun isExternalHeadsetDevice(info: AudioDeviceInfo): Boolean = when (info.type) {
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_USB_HEADSET -> true
        else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            info.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }

    private fun updateHeadsetDeviceCallback(behavior: HeadsetBehavior) {
        if (!shouldResumeOnPlug(behavior)) {
            unregisterHeadsetDeviceCallback()
            return
        }
        if (headsetDeviceCallback != null) return
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        knownHeadsetDeviceIds.clear()
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter(::isExternalHeadsetDevice)
            .forEach { knownHeadsetDeviceIds.add(it.id) }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                val newlyConnected = addedDevices.any { dev ->
                    isExternalHeadsetDevice(dev) && knownHeadsetDeviceIds.add(dev.id)
                }
                if (newlyConnected) {
                    val p = player ?: return
                    if (canAutoResumeOnHeadsetPlug(
                            queueNotEmpty = queueSongs.isNotEmpty(),
                            isPlaying = p.isPlaying,
                            behavior = playbackPreferences.headsetBehavior,
                            ensureService = ::ensureServiceStarted,
                        )
                    ) {
                        if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                            p.prepare()
                        }
                        fadeInAndPlay(p)
                    }
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                removedDevices.forEach { knownHeadsetDeviceIds.remove(it.id) }
            }
        }
        headsetDeviceCallback = callback
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    private fun unregisterHeadsetDeviceCallback() {
        val cb = headsetDeviceCallback ?: return
        headsetDeviceCallback = null
        knownHeadsetDeviceIds.clear()
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.unregisterAudioDeviceCallback(cb)
    }

    private fun updateShakeSensorState(isPlaying: Boolean) {
        val shouldListen = isPlaying && playbackPreferences.shakeToSkipEnabled
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        if (shouldListen && !shakeSensorRegistered) {
            val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            shakeSensorRegistered = sm.registerListener(shakeListener, accel, SensorManager.SENSOR_DELAY_UI)
        } else if (!shouldListen && shakeSensorRegistered) {
            sm.unregisterListener(shakeListener)
            shakeSensorRegistered = false
        }
    }

    fun onServiceCreated() {
        serviceStarted = true
        _serviceActive.value = true
    }

    fun onServiceDestroyed() {
        release()
    }

    fun flushSessionNow() {
        player?.let { persistSession(it, includeQueue = true) }
    }

    private fun ensureServiceStarted(): Boolean {
        if (serviceStarted) return true
        val intent = Intent(context, YaazhMediaSessionService::class.java).apply {
            action = YaazhMediaSessionService.ACTION_START_FOREGROUND_PLAYBACK
        }
        val started = try {
            ContextCompat.startForegroundService(context, intent)
            true
        } catch (t: Throwable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                t is android.app.ForegroundServiceStartNotAllowedException
            ) {
                Log.w("PlaybackController", "Foreground service start blocked by Android 12+ limits", t)
            } else {
                Log.w("PlaybackController", "Unable to start YaazhMediaSessionService: ${t.message}", t)
            }
            false
        }
        serviceStarted = started
        _serviceActive.value = started
        return started
    }

    private fun applyReplayGainForCurrentSong() {
        val idx = player?.let { logicalIndex(it) } ?: -1
        val song = queueSongs.getOrNull(idx)
        val db = when (replayGainMode) {
            ReplayGainMode.OFF -> 0f
            ReplayGainMode.TRACK -> song?.replayGainTrackDb ?: 0f
            ReplayGainMode.ALBUM -> song?.replayGainAlbumDb ?: song?.replayGainTrackDb ?: 0f
        }
        yaazhAudioProcessor.replayGainDb = db
    }

    private fun startPositionTicker() {
        if (positionTickerJob?.isActive == true) return
        positionTickerJob = scope.launch {
            var lastPositionSavedAtMs = 0L
            var lastListeningFlushAtMs = SystemClock.elapsedRealtime()
            while (isActive) {
                val p = player ?: break
                if (!p.isPlaying) break
                val pos = p.currentPosition.coerceAtLeast(0L)
                val idx = logicalIndex(p)
                val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: queueSongs.getOrNull(idx)?.durationMs
                    ?: 0L

                _playbackState.update { it.copy(positionMs = pos, durationMs = dur) }

                val crossfadeGain = computeCrossfadeMultiplier(
                    crossfadeMs = playbackPreferences.crossfadeDurationSec * 1000L,
                    durationMs = dur,
                    positionMs = pos,
                    repeatMode = p.repeatMode,
                    hasNextMediaItem = p.hasNextMediaItem(),
                )
                if (crossfadeGain != null) {
                    yaazhAudioProcessor.fadeMultiplier = crossfadeGain
                    crossfadeTriggeredForIndex = idx
                } else {
                    crossfadeTriggeredForIndex = -1
                    if (fadeJob?.isActive != true) {
                        yaazhAudioProcessor.fadeMultiplier = 1f
                    }
                }

                val now = System.currentTimeMillis()
                if (now - lastPositionSavedAtMs >= 10_000L) {
                    lastPositionSavedAtMs = now
                    persistSession(p, includeQueue = false, explicitPosMs = pos)
                }
                val elapsedNow = SystemClock.elapsedRealtime()
                if (elapsedNow - lastListeningFlushAtMs >= 10_000L) {
                    lastListeningFlushAtMs = elapsedNow
                    flushListeningTime(stillPlaying = true)
                }
                delay(450L)
            }
        }
    }

    /**
     * High-frequency player position stream intended strictly for active synced lyrics UI.
     * Leaves the app-wide 450 ms [playbackState] ticker untouched.
     */
    fun observeAccuratePosition(intervalMs: Long = 35L): Flow<Long> = observeAccuratePositionFlow(
        playbackState = playbackState,
        sampleIntervalMs = intervalMs,
        pollDispatcher = dispatchers.main,
        readPlayerPosition = { player?.currentPosition },
    )

    fun getQueueChildrenPage(page: Int, pageSize: Int): List<MediaItem> {
        val snapshot = _playbackState.value.queue
        val count = snapshot.size
        val safeSize = pageSize.coerceIn(1, 100)
        val from = (page.coerceAtLeast(0) * safeSize).coerceAtMost(count)
        val to = (from + safeSize).coerceAtMost(count)
        return snapshot.subList(from, to).map { it.toMediaItem() }
    }

    private fun logicalIndex(p: ExoPlayer): Int {
        if (queueSongs.isEmpty()) return -1
        val local = p.currentMediaItemIndex
        if (local == C.INDEX_UNSET || local < 0) return -1
        val candidate = windowStartIndex + local
        return if (candidate in queueSongs.indices) candidate else -1
    }

    private fun jumpToLogicalIndex(p: ExoPlayer, index: Int, startPlayback: Boolean) {
        if (index in windowStartIndex until windowEndExclusive) {
            val localIdx = index - windowStartIndex
            if (localIdx in 0 until p.mediaItemCount) {
                p.seekTo(localIdx, 0L)
                if (startPlayback) fadeInAndPlay(p)
                maybeExtendWindow(p)
                syncStateFromPlayer(p)
                return
            }
        }
        val start = (index - WINDOW_RADIUS).coerceAtLeast(0)
        val end = (index + WINDOW_RADIUS + 1).coerceAtMost(queueSongs.size)
        val items = queueSongs.subList(start, end).map { it.toMediaItem() }
        windowStartIndex = start
        windowEndExclusive = end
        lastLogicalIndex = index
        p.setMediaItems(items, index - start, 0L)
        p.prepare()
        if (startPlayback) fadeInAndPlay(p)
        syncStateFromPlayer(p)
    }

    /**
     * Re-centers the loaded ExoPlayer window around [anchorLogicalIndex] while keeping the
     * currently playing [MediaItem] in place so active audio output does not glitch.
     */
    private fun reanchorWindowAroundCurrentItem(p: ExoPlayer, anchorLogicalIndex: Int) {
        if (anchorLogicalIndex !in queueSongs.indices || p.mediaItemCount == 0) {
            val safe = anchorLogicalIndex.coerceIn(0, queueSongs.lastIndex.coerceAtLeast(0))
            if (queueSongs.isEmpty()) {
                windowStartIndex = 0
                windowEndExclusive = 0
                p.clearMediaItems()
            } else {
                jumpToLogicalIndex(p, safe, startPlayback = p.playWhenReady)
            }
            return
        }
        val curLocal = p.currentMediaItemIndex
        if (curLocal !in 0 until p.mediaItemCount) {
            jumpToLogicalIndex(p, anchorLogicalIndex, startPlayback = p.playWhenReady)
            return
        }
        if (curLocal > 0) {
            p.removeMediaItems(0, curLocal)
        }
        if (p.mediaItemCount > 1) {
            p.removeMediaItems(1, p.mediaItemCount)
        }
        val newStart = (anchorLogicalIndex - WINDOW_RADIUS).coerceAtLeast(0)
        val newEnd = (anchorLogicalIndex + WINDOW_RADIUS + 1).coerceAtMost(queueSongs.size)
        if (newStart < anchorLogicalIndex) {
            val beforeItems = queueSongs.subList(newStart, anchorLogicalIndex).map { it.toMediaItem() }
            p.addMediaItems(0, beforeItems)
        }
        if (anchorLogicalIndex + 1 < newEnd) {
            val afterItems = queueSongs.subList(anchorLogicalIndex + 1, newEnd).map { it.toMediaItem() }
            p.addMediaItems(afterItems)
        }
        windowStartIndex = newStart
        windowEndExclusive = newEnd
    }

    private fun maybeExtendWindow(p: ExoPlayer) {
        if (queueSongs.isEmpty()) return
        val localIdx = p.currentMediaItemIndex
        if (localIdx !in 0 until p.mediaItemCount) return
        val logicalIdx = windowStartIndex + localIdx
        if (logicalIdx !in queueSongs.indices) return

        val remainingAhead = (windowEndExclusive - 1) - logicalIdx
        if (remainingAhead < WINDOW_PREFETCH_MARGIN && windowEndExclusive < queueSongs.size) {
            val newEnd = (windowEndExclusive + WINDOW_RADIUS).coerceAtMost(queueSongs.size)
            val tailItems = queueSongs.subList(windowEndExclusive, newEnd).map { it.toMediaItem() }
            p.addMediaItems(tailItems)
            windowEndExclusive = newEnd
            val curLocalAfterAdd = p.currentMediaItemIndex
            val excessHead = curLocalAfterAdd - WINDOW_RADIUS
            if (excessHead > WINDOW_PREFETCH_MARGIN && p.mediaItemCount > MAX_WINDOW_ITEMS) {
                val trim = excessHead.coerceAtMost(curLocalAfterAdd - WINDOW_PREFETCH_MARGIN)
                if (trim > 0) {
                    p.removeMediaItems(0, trim)
                    windowStartIndex += trim
                }
            }
        }

        val currentLocal = p.currentMediaItemIndex
        if (currentLocal < WINDOW_PREFETCH_MARGIN && windowStartIndex > 0) {
            val newStart = (windowStartIndex - WINDOW_RADIUS).coerceAtLeast(0)
            val headItems = queueSongs.subList(newStart, windowStartIndex).map { it.toMediaItem() }
            p.addMediaItems(0, headItems)
            windowStartIndex = newStart
            val updatedLocal = p.currentMediaItemIndex
            val desiredMaxEndLocal = updatedLocal + WINDOW_RADIUS + 1
            if (p.mediaItemCount > MAX_WINDOW_ITEMS && p.mediaItemCount > desiredMaxEndLocal) {
                val trimCount = p.mediaItemCount - desiredMaxEndLocal
                p.removeMediaItems(desiredMaxEndLocal, p.mediaItemCount)
                windowEndExclusive -= trimCount
            }
        }
    }

    private fun isWindowedQueue(): Boolean = queueSongs.size > MAX_UNWINDOWED_QUEUE_SIZE

    private fun toDomainRepeatMode(playerRepeatMode: Int): RepeatMode = when (playerRepeatMode) {
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        else -> RepeatMode.OFF
    }

    private fun currentSkipBounds(p: ExoPlayer): SkipBounds {
        val idx = logicalIndex(p)
        val repeat = toDomainRepeatMode(p.repeatMode)
        val isWindowed = isWindowedQueue()
        val effectiveShuffle = if (isWindowed) logicalShuffleEnabled else p.shuffleModeEnabled
        val timeline = p.currentTimeline
        val localIdx = p.currentMediaItemIndex
        val validLocal = !timeline.isEmpty && localIdx in 0 until timeline.windowCount
        val timelinePrev = validLocal &&
            timeline.getPreviousWindowIndex(localIdx, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled) != C.INDEX_UNSET
        val timelineNext = validLocal &&
            timeline.getNextWindowIndex(localIdx, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled) != C.INDEX_UNSET
        return computeSkipBounds(
            queueSize = queueSongs.size,
            logicalIndex = idx,
            repeatMode = repeat,
            shuffleEnabled = effectiveShuffle,
            isWindowed = isWindowed,
            hasPreviousInTimeline = if (validLocal) timelinePrev else idx > 0,
            hasNextInTimeline = if (validLocal) timelineNext else idx in 0 until queueSongs.lastIndex,
        )
    }

    private fun syncStateFromPlayer(p: ExoPlayer, explicitPositionMs: Long? = null) {
        val idx = logicalIndex(p)
        val currentSong = queueSongs.getOrNull(idx)
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: currentSong?.durationMs ?: 0L
        val decoderName = if (currentSong?.audioFormat?.decoderTier?.name == "FFMPEG_EXTENSION" ||
            enginePreference == AudioEnginePreference.FFMPEG_PREFERRED
        ) {
            "FFmpeg (${currentSong?.codec?.ifBlank { currentSong.audioFormat.displayName } ?: "libavcodec"})"
        } else {
            "Media3 ExoPlayer"
        }
        val effectiveShuffle = if (isWindowedQueue()) {
            logicalShuffleEnabled
        } else {
            p.shuffleModeEnabled
        }
        val skipBounds = currentSkipBounds(p)
        _playbackState.update {
            it.copy(
                currentSong = currentSong,
                queue = queueSongs.toList(),
                currentIndex = idx,
                isPlaying = p.isPlaying,
                positionMs = explicitPositionMs ?: p.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                shuffleEnabled = effectiveShuffle,
                repeatMode = toDomainRepeatMode(p.repeatMode),
                canSkipPrevious = skipBounds.canSkipPrevious,
                canSkipNext = skipBounds.canSkipNext,
                playbackSpeed = p.playbackParameters.speed,
                pitch = p.playbackParameters.pitch,
                activeDecoderName = decoderName,
            )
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            flushListeningTime(stillPlaying = isPlaying)
            updateShakeSensorState(isPlaying)
            player?.let { syncStateFromPlayer(it) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                positionTickerJob?.cancel()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val isCurrentlyPlaying = player?.isPlaying == true
            flushListeningTime(stillPlaying = isCurrentlyPlaying)
            crossfadeTriggeredForIndex = -1
            yaazhAudioProcessor.fadeMultiplier = 1f
            player?.let { p ->
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    p.repeatMode == Player.REPEAT_MODE_ALL &&
                    windowStartIndex > 0 &&
                    lastLogicalIndex == queueSongs.lastIndex &&
                    p.currentMediaItemIndex == 0
                ) {
                    jumpToLogicalIndex(p, 0, startPlayback = true)
                    return
                }
                maybeExtendWindow(p)
                lastLogicalIndex = logicalIndex(p)
                applyReplayGainForCurrentSong()
                syncStateFromPlayer(p)
                if (!restoringSession) {
                    persistSession(p, includeQueue = false)
                }
                queueSongs.getOrNull(logicalIndex(p))?.let { song ->
                    onPlaybackRecorded?.invoke(song, 0L)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            player?.let { syncStateFromPlayer(it) }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            player?.let { syncStateFromPlayer(it) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            player?.let { syncStateFromPlayer(it) }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            player?.let { syncStateFromPlayer(it) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            attachAudioEffectsAsync(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) {
            val currentSong = player?.let { queueSongs.getOrNull(logicalIndex(it)) }
            val friendlyMessage = AudioDecoderErrorTranslator.translate(error, currentSong?.audioFormat)
            _playbackState.update { it.copy(isPlaying = false, errorMessage = friendlyMessage) }
        }
    }

    private fun buildInitialDiagnostics(): DecoderDiagnostics {
        val effects = audioEffectsController.state.value
        val supported = AudioFormat.entries.filter {
            it != AudioFormat.UNKNOWN && it.decoderTier.name == "MEDIA3_PLATFORM"
        }
        return DecoderDiagnostics(
            media3Version = "1.11.1",
            ffmpegAvailable = false,
            ffmpegVersion = "loading…",
            supportedFormats = supported,
            activeAudioSessionId = 0,
            outputSampleRateHz = 48000,
            deviceSupportsEqualizer = effects.equalizerSupported,
            deviceEqualizerBands = effects.bandCount,
            deviceSupportsBassBoost = effects.bassBoostSupported,
            deviceSupportsVirtualizer = effects.virtualizerSupported,
            deviceSupportsLoudnessEnhancer = effects.loudnessSupported,
        )
    }

    private fun buildDiagnostics(sessionId: Int): DecoderDiagnostics {
        val effects = audioEffectsController.state.value
        val ffmpegOk = FfmpegNativeBridge.isLibraryLoaded
        val supported = AudioFormat.entries.filter {
            it != AudioFormat.UNKNOWN && (it.decoderTier.name == "MEDIA3_PLATFORM" || ffmpegOk)
        }
        return DecoderDiagnostics(
            media3Version = "1.11.1",
            ffmpegAvailable = ffmpegOk,
            ffmpegVersion = FfmpegNativeBridge.getVersion(),
            supportedFormats = supported,
            activeAudioSessionId = sessionId,
            outputSampleRateHz = 48000,
            deviceSupportsEqualizer = effects.equalizerSupported,
            deviceEqualizerBands = effects.bandCount,
            deviceSupportsBassBoost = effects.bassBoostSupported,
            deviceSupportsVirtualizer = effects.virtualizerSupported,
            deviceSupportsLoudnessEnhancer = effects.loudnessSupported,
        )
    }

    private fun Song.toMediaItem(): MediaItem {
        val uriStr = contentUri.ifBlank {
            if (filePath.startsWith("/")) "file://$filePath" else filePath
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist.ifBlank { artist })
            .setArtworkUri(artworkUri?.takeIf { it.isNotBlank() }?.let(Uri::parse))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(
                Bundle().apply {
                    putLong("yaazh_song_id", id)
                    putString("yaazh_audio_format", audioFormat.name)
                },
            )
            .build()

        return MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(uriStr)
            .setMimeType(mimeType.ifBlank { null })
            .setMediaMetadata(metadata)
            .build()
    }

    private companion object {
        const val WINDOW_RADIUS = 50
        const val WINDOW_PREFETCH_MARGIN = 15
        const val MAX_UNWINDOWED_QUEUE_SIZE = WINDOW_RADIUS * 2 + 1
        const val MAX_WINDOW_ITEMS = WINDOW_RADIUS * 3
        const val SHAKE_G_THRESHOLD = 2.7f
        const val SHAKE_COOLDOWN_MS = 1_500L
    }
}

internal fun observeAccuratePositionFlow(
    playbackState: Flow<PlaybackState>,
    sampleIntervalMs: Long = 35L,
    pollDispatcher: CoroutineDispatcher,
    readPlayerPosition: () -> Long?,
): Flow<Long> = channelFlow {
    val safeInterval = sampleIntervalMs.coerceIn(16L, 250L)
    launch {
        playbackState
            .map { it.positionMs }
            .distinctUntilChanged()
            .collect { send(it) }
    }
    launch(pollDispatcher) {
        playbackState
            .map { it.isPlaying }
            .distinctUntilChanged()
            .collectLatest { playing ->
                if (!playing) return@collectLatest
                while (isActive) {
                    readPlayerPosition()?.let { send(it.coerceAtLeast(0L)) }
                    delay(safeInterval)
                }
            }
    }
}.distinctUntilChanged()

internal data class SkipBounds(
    val canSkipPrevious: Boolean,
    val canSkipNext: Boolean,
)

internal fun computeSkipBounds(
    queueSize: Int,
    logicalIndex: Int,
    repeatMode: RepeatMode,
    shuffleEnabled: Boolean,
    isWindowed: Boolean,
    hasPreviousInTimeline: Boolean,
    hasNextInTimeline: Boolean,
): SkipBounds {
    if (queueSize <= 0 || logicalIndex !in 0 until queueSize) {
        return SkipBounds(canSkipPrevious = false, canSkipNext = false)
    }
    if (repeatMode == RepeatMode.ALL) {
        return SkipBounds(canSkipPrevious = true, canSkipNext = true)
    }
    if (queueSize == 1) {
        return SkipBounds(canSkipPrevious = false, canSkipNext = false)
    }
    return if (!isWindowed && shuffleEnabled) {
        SkipBounds(
            canSkipPrevious = hasPreviousInTimeline,
            canSkipNext = hasNextInTimeline,
        )
    } else {
        SkipBounds(
            canSkipPrevious = logicalIndex > 0,
            canSkipNext = logicalIndex < queueSize - 1,
        )
    }
}

internal fun shouldResumeOnPlug(behavior: HeadsetBehavior): Boolean =
    behavior == HeadsetBehavior.RESUME_ON_PLUG || behavior == HeadsetBehavior.PAUSE_AND_RESUME

internal fun canAutoResumeOnHeadsetPlug(
    queueNotEmpty: Boolean,
    isPlaying: Boolean,
    behavior: HeadsetBehavior,
    ensureService: () -> Boolean,
): Boolean {
    if (!queueNotEmpty || isPlaying || !shouldResumeOnPlug(behavior)) return false
    return ensureService()
}

internal sealed interface SkipStep {
    data object PlayerTimeline : SkipStep
    data class JumpLogical(val targetIndex: Int) : SkipStep
    data object None : SkipStep
}

internal fun chooseNextStep(
    queueSize: Int,
    logicalIndex: Int,
    windowEndExclusive: Int,
    repeatMode: RepeatMode,
    isWindowed: Boolean,
    hasNextInTimeline: Boolean,
): SkipStep {
    if (queueSize <= 0 || logicalIndex !in 0 until queueSize) return SkipStep.None
    if (!isWindowed) {
        return if (hasNextInTimeline) SkipStep.PlayerTimeline else SkipStep.None
    }
    return when {
        logicalIndex == queueSize - 1 && repeatMode == RepeatMode.ALL -> SkipStep.JumpLogical(0)
        logicalIndex + 1 < windowEndExclusive -> SkipStep.PlayerTimeline
        logicalIndex < queueSize - 1 -> SkipStep.JumpLogical(logicalIndex + 1)
        else -> SkipStep.None
    }
}

internal fun choosePreviousStep(
    queueSize: Int,
    logicalIndex: Int,
    windowStartIndex: Int,
    repeatMode: RepeatMode,
    isWindowed: Boolean,
    hasPreviousInTimeline: Boolean,
): SkipStep {
    if (queueSize <= 0 || logicalIndex !in 0 until queueSize) return SkipStep.None
    if (!isWindowed) {
        return if (hasPreviousInTimeline) SkipStep.PlayerTimeline else SkipStep.None
    }
    return when {
        logicalIndex == 0 && repeatMode == RepeatMode.ALL -> SkipStep.JumpLogical(queueSize - 1)
        logicalIndex > windowStartIndex && logicalIndex > 0 -> SkipStep.PlayerTimeline
        logicalIndex > 0 -> SkipStep.JumpLogical(logicalIndex - 1)
        else -> SkipStep.None
    }
}

/**
 * Computes a shuffled queue snapshot on [defaultDispatcher] keeping the current song at index 0,
 * returning `null` if the queue generation changed while shuffling so a replacement queue
 * (even of identical length) is never overwritten by stale tracks.
 */
internal suspend fun shuffleQueueSnapshotIfUnchanged(
    baseSnapshot: List<Song>,
    currentIndex: Int,
    startGeneration: Long,
    currentGeneration: () -> Long,
    defaultDispatcher: CoroutineDispatcher,
): MutableList<Song>? {
    val currentSong = baseSnapshot.getOrNull(currentIndex)
    val shuffled = withContext(defaultDispatcher) {
        if (currentSong != null) {
            val rest = baseSnapshot.filterIndexed { i, _ -> i != currentIndex }.shuffled()
            mutableListOf(currentSong).apply { addAll(rest) }
        } else {
            baseSnapshot.shuffled().toMutableList()
        }
    }
    return if (startGeneration == currentGeneration()) shuffled else null
}

internal data class EmptyQueueResetValues(
    val logicalShuffleEnabled: Boolean = false,
    val windowStartIndex: Int = 0,
    val windowEndExclusive: Int = 0,
    val lastLogicalIndex: Int = -1,
    val crossfadeTriggeredForIndex: Int = -1,
)

internal fun clearPlaybackStateMetadata(state: PlaybackState): PlaybackState =
    state.copy(
        currentSong = null,
        queue = emptyList(),
        currentIndex = -1,
        isPlaying = false,
        positionMs = 0L,
        durationMs = 0L,
        shuffleEnabled = false,
        canSkipPrevious = false,
        canSkipNext = false,
    )

internal inline fun applyEmptyQueueTransition(
    remainingCount: Int,
    resetIndicesAndFlags: (EmptyQueueResetValues) -> Unit,
    stopPlayerAndClearItems: () -> Unit,
    clearPersistedSession: () -> Unit,
    syncState: () -> Unit,
): Boolean {
    if (remainingCount > 0) return false
    resetIndicesAndFlags(EmptyQueueResetValues())
    stopPlayerAndClearItems()
    clearPersistedSession()
    syncState()
    return true
}

internal fun computeCrossfadeMultiplier(
    crossfadeMs: Long,
    durationMs: Long,
    positionMs: Long,
    repeatMode: Int,
    hasNextMediaItem: Boolean,
): Float? {
    if (crossfadeMs <= 0L || durationMs <= crossfadeMs) return null
    if (repeatMode == Player.REPEAT_MODE_ONE || !hasNextMediaItem) return null
    val remaining = durationMs - positionMs
    return if (remaining in 1..crossfadeMs) {
        (remaining.toFloat() / crossfadeMs).coerceIn(0.08f, 1f)
    } else {
        null
    }
}

internal data class PendingPlayerResumeState(
    val logicalIndex: Int,
    val positionMs: Long,
    val repeatMode: Int,
    val shuffleModeEnabled: Boolean,
)

internal fun snapshotResumeStateBeforeRelease(
    logicalIndex: Int,
    queueSize: Int,
    currentPositionMs: Long,
    repeatMode: Int,
    shuffleModeEnabled: Boolean,
): PendingPlayerResumeState? {
    if (queueSize <= 0 || logicalIndex !in 0 until queueSize) return null
    return PendingPlayerResumeState(
        logicalIndex = logicalIndex,
        positionMs = currentPositionMs.coerceAtLeast(0L),
        repeatMode = repeatMode,
        shuffleModeEnabled = shuffleModeEnabled,
    )
}

internal inline fun releasePlaybackResources(
    flushListening: () -> Unit,
    snapshotResumeAndSaveSession: () -> Unit,
    cancelJobsAndResetGain: () -> Unit,
    unregisterHardware: () -> Unit,
    releasePlayerInstance: () -> Unit,
) {
    flushListening()
    snapshotResumeAndSaveSession()
    cancelJobsAndResetGain()
    unregisterHardware()
    releasePlayerInstance()
}

internal data class ResolvedExternalAudioMetadata(
    val title: String,
    val mimeType: String,
    val audioFormat: AudioFormat,
)

internal fun resolveExternalAudioMetadata(
    uriString: String,
    explicitDisplayTitle: String?,
    fallbackLastPathSegment: String?,
    queryDisplayName: () -> String?,
    resolveMimeType: () -> String?,
    detectFromHeader: (mimeType: String?, fileNameHint: String?) -> AudioFormat?,
): ResolvedExternalAudioMetadata {
    val openableName = queryDisplayName()?.trim()?.ifBlank { null }
    val contentMime = resolveMimeType()?.trim()?.takeIf { it.isNotBlank() && it != "*/*" }
    val nameForDetection = openableName ?: fallbackLastPathSegment?.takeIf { it.isNotBlank() } ?: uriString
    val detectedFormat = detectFromHeader(contentMime, nameForDetection)
        ?.takeIf { it != AudioFormat.UNKNOWN }
        ?: AudioFormatDetector.detect(
            headerBytes = null,
            mimeType = contentMime,
            fileNameOrPath = nameForDetection,
        )
    val rawTitle = explicitDisplayTitle?.trim()?.ifBlank { null }
        ?: openableName
        ?: fallbackLastPathSegment?.substringAfterLast('/')?.trim()?.ifBlank { null }
        ?: "Audio Track"
    val dot = rawTitle.lastIndexOf('.')
    val title = if (dot > 0 && AudioFormat.fromExtension(rawTitle.substring(dot + 1)) != AudioFormat.UNKNOWN) {
        rawTitle.substring(0, dot)
    } else {
        rawTitle
    }
    val effectiveMime = contentMime?.takeIf { AudioFormat.fromMimeType(it) != AudioFormat.UNKNOWN }
        ?: detectedFormat.mimeTypes.firstOrNull()
        ?: contentMime
        ?: ""
    return ResolvedExternalAudioMetadata(
        title = title,
        mimeType = effectiveMime,
        audioFormat = detectedFormat,
    )
}
