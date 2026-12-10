package com.sureshsoudararajan.yaazh.core.audio

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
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
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private var serviceStarted = false
    private var queueSongs: MutableList<Song> = mutableListOf()
    private var positionTickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var fadeJob: Job? = null

    private var onPlaybackRecorded: ((Song, Long) -> Unit)? = null
    private var onPositionSaved: ((Long, Long) -> Unit)? = null
    private var onListeningTimeAdded: ((Long, Long) -> Unit)? = null
    private var listeningStartElapsedMs: Long = 0L
    private var activeListeningSongId: Long = 0L

    fun setPlaybackCallbacks(
        onRecorded: (Song, Long) -> Unit,
        onPositionSave: (Long, Long) -> Unit,
        onListeningTime: ((Long, Long) -> Unit)? = null,
    ) {
        onPlaybackRecorded = onRecorded
        onPositionSaved = onPositionSave
        onListeningTimeAdded = onListeningTime
    }

    @Synchronized
    fun getOrCreatePlayer(): ExoPlayer {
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
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        val prefs = playbackPreferences
        val targetSpeed = prefs.playbackSpeed.coerceIn(0.5f, 3.0f)
        val targetPitch = prefs.pitch.coerceIn(0.5f, 2.0f)
        exo.skipSilenceEnabled = prefs.skipSilence
        exo.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
        lastAppliedAudioFocus = prefs.audioFocusBehavior
        lastAppliedSkipSilence = prefs.skipSilence
        lastAppliedSpeed = targetSpeed
        lastAppliedPitch = targetPitch

        exo.addListener(playerListener)
        player = exo
        attachAudioEffectsAsync(exo.audioSessionId)
        return exo
    }

    private fun attachAudioEffectsAsync(sessionId: Int) {
        if (sessionId <= 0) return
        backgroundScope.launch {
            audioEffectsController.attachToAudioSession(sessionId)
            _diagnostics.value = buildDiagnostics(sessionId)
        }
    }

    private var lastAppliedAudioFocus: AudioFocusBehavior? = null
    private var lastAppliedSkipSilence: Boolean? = null
    private var lastAppliedSpeed: Float? = null
    private var lastAppliedPitch: Float? = null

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
                if (lastAppliedSkipSilence != prefs.skipSilence) {
                    lastAppliedSkipSilence = prefs.skipSilence
                    p.skipSilenceEnabled = prefs.skipSilence
                }
                val targetSpeed = prefs.playbackSpeed.coerceIn(0.5f, 3.0f)
                val targetPitch = prefs.pitch.coerceIn(0.5f, 2.0f)
                if (lastAppliedSpeed != targetSpeed || lastAppliedPitch != targetPitch) {
                    lastAppliedSpeed = targetSpeed
                    lastAppliedPitch = targetPitch
                    p.playbackParameters = PlaybackParameters(targetSpeed, targetPitch)
                }
                applyReplayGainForCurrentSong()
            }
        }
    }

    fun playSongs(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, songs.lastIndex)
        val snapshot = songs.toList()
        scope.launch {
            ensureServiceStarted()
            val mediaItems = withContext(dispatchers.default) {
                snapshot.map { it.toMediaItem() }
            }
            val p = getOrCreatePlayer()
            queueSongs = snapshot.toMutableList()
            p.setMediaItems(mediaItems, safeIndex, 0L)
            p.prepare()
            fadeInAndPlay(p)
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
            val insertAt = (p.currentMediaItemIndex + 1).coerceIn(0, queueSongs.size)
            queueSongs.addAll(insertAt, songs)
            p.addMediaItems(insertAt, songs.map { it.toMediaItem() })
            syncStateFromPlayer(p)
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
            queueSongs.addAll(songs)
            p.addMediaItems(songs.map { it.toMediaItem() })
            syncStateFromPlayer(p)
        }
    }

    fun removeFromQueue(index: Int) {
        scope.launch {
            val p = player ?: return@launch
            if (index in queueSongs.indices) {
                queueSongs.removeAt(index)
                p.removeMediaItem(index)
                syncStateFromPlayer(p)
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        scope.launch {
            val p = player ?: return@launch
            if (fromIndex in queueSongs.indices && toIndex in queueSongs.indices && fromIndex != toIndex) {
                val moved = queueSongs.removeAt(fromIndex)
                queueSongs.add(toIndex, moved)
                p.moveMediaItem(fromIndex, toIndex)
                syncStateFromPlayer(p)
            }
        }
    }

    fun clearQueue() {
        scope.launch {
            val p = player ?: return@launch
            queueSongs.clear()
            p.clearMediaItems()
            p.stop()
            _playbackState.update {
                it.copy(
                    currentSong = null,
                    queue = emptyList(),
                    currentIndex = -1,
                    isPlaying = false,
                    positionMs = 0L,
                    durationMs = 0L,
                )
            }
        }
    }

    fun togglePlayPause() {
        scope.launch {
            val p = getOrCreatePlayer()
            if (p.isPlaying) {
                fadeOutAndPause(p)
            } else {
                ensureServiceStarted()
                if (p.playbackState == Player.STATE_IDLE && p.mediaItemCount > 0) {
                    p.prepare()
                }
                fadeInAndPlay(p)
            }
        }
    }

    fun play() {
        scope.launch {
            ensureServiceStarted()
            val p = getOrCreatePlayer()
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
            player?.let { p ->
                val target = positionMs.coerceAtLeast(0L)
                p.seekTo(target)
                _playbackState.update { it.copy(positionMs = target) }
            }
        }
    }

    fun skipToNext() {
        scope.launch {
            player?.let { p ->
                if (p.hasNextMediaItem()) {
                    p.seekToNextMediaItem()
                    if (!p.isPlaying) fadeInAndPlay(p)
                }
            }
        }
    }

    fun skipToPrevious() {
        scope.launch {
            player?.let { p ->
                if (p.currentPosition > 3_000L || !p.hasPreviousMediaItem()) {
                    p.seekTo(0L)
                } else {
                    p.seekToPreviousMediaItem()
                }
                if (!p.isPlaying) fadeInAndPlay(p)
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        scope.launch {
            player?.let { p ->
                if (index in 0 until p.mediaItemCount) {
                    p.seekTo(index, 0L)
                    fadeInAndPlay(p)
                }
            }
        }
    }

    fun toggleShuffle() {
        scope.launch {
            val p = getOrCreatePlayer()
            p.shuffleModeEnabled = !p.shuffleModeEnabled
            syncStateFromPlayer(p)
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
        val format = AudioFormatDetector.detect(headerBytes = null, mimeType = null, fileNameOrPath = uriString)
        val song = Song(
            id = -uriString.hashCode().toLong(),
            title = displayTitle ?: uri.lastPathSegment ?: "Audio Track",
            artist = "External File",
            album = "",
            filePath = uriString,
            contentUri = uriString,
            audioFormat = format,
        )
        playSongs(listOf(song), 0)
    }

    fun clearError() {
        _playbackState.update { it.copy(errorMessage = null) }
    }

    fun updateSongInQueue(updatedSong: Song) {
        scope.launch {
            var changed = false
            queueSongs.forEachIndexed { idx, existing ->
                if (existing.id == updatedSong.id) {
                    queueSongs[idx] = updatedSong
                    changed = true
                }
            }
            if (changed) {
                _playbackState.update { state ->
                    val newCurrent = if (state.currentSong?.id == updatedSong.id) updatedSong else state.currentSong
                    state.copy(currentSong = newCurrent, queue = queueSongs.toList())
                }
            }
        }
    }

    fun release() {
        flushListeningTime(stillPlaying = false)
        positionTickerJob?.cancel()
        sleepTimerJob?.cancel()
        fadeJob?.cancel()
        serviceStarted = false
        audioEffectsController.releaseEffects()
        player?.removeListener(playerListener)
        player?.release()
        player = null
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
            val currentId = queueSongs.getOrNull(player?.currentMediaItemIndex ?: -1)?.id ?: 0L
            activeListeningSongId = currentId
            listeningStartElapsedMs = if (currentId > 0L) now else 0L
        } else {
            listeningStartElapsedMs = 0L
        }
    }

    private fun fadeInAndPlay(p: ExoPlayer) {
        fadeJob?.cancel()
        yaazhAudioProcessor.fadeMultiplier = 1.0f
        p.play()
    }

    private fun fadeOutAndPause(p: ExoPlayer) {
        fadeJob?.cancel()
        p.pause()
        yaazhAudioProcessor.fadeMultiplier = 1.0f
        if (playbackPreferences.rememberLastPosition) {
            queueSongs.getOrNull(p.currentMediaItemIndex)?.let { current ->
                onPositionSaved?.invoke(current.id, p.currentPosition.coerceAtLeast(0L))
            }
        }
    }

    fun onServiceCreated() {
        serviceStarted = true
    }

    fun onServiceDestroyed() {
        serviceStarted = false
    }

    private fun ensureServiceStarted() {
        if (serviceStarted) return
        val intent = Intent(context, YaazhMediaSessionService::class.java)
        val started = runCatching {
            context.startService(intent)
            true
        }.getOrElse {
            runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }
        serviceStarted = started
    }

    private fun applyReplayGainForCurrentSong() {
        val idx = player?.currentMediaItemIndex ?: -1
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
            var crossfadeTriggeredForIndex = -1
            var lastPositionSavedAtMs = 0L
            var lastListeningFlushAtMs = SystemClock.elapsedRealtime()
            while (isActive) {
                val p = player ?: break
                if (!p.isPlaying) break
                val pos = p.currentPosition.coerceAtLeast(0L)
                val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L }
                    ?: queueSongs.getOrNull(p.currentMediaItemIndex)?.durationMs
                    ?: 0L

                _playbackState.update { it.copy(positionMs = pos, durationMs = dur) }

                val crossfadeMs = playbackPreferences.crossfadeDurationSec * 1000L
                val idx = p.currentMediaItemIndex
                if (crossfadeMs > 0L && dur > crossfadeMs && p.hasNextMediaItem()) {
                    val remaining = dur - pos
                    if (remaining in 1..crossfadeMs) {
                        yaazhAudioProcessor.fadeMultiplier = (remaining.toFloat() / crossfadeMs).coerceIn(0.08f, 1f)
                        crossfadeTriggeredForIndex = idx
                    } else if (crossfadeTriggeredForIndex != idx) {
                        yaazhAudioProcessor.fadeMultiplier = 1f
                    }
                }

                val now = System.currentTimeMillis()
                if (playbackPreferences.rememberLastPosition && now - lastPositionSavedAtMs >= 10_000L) {
                    lastPositionSavedAtMs = now
                    queueSongs.getOrNull(idx)?.let { current ->
                        onPositionSaved?.invoke(current.id, pos)
                    }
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

    private fun syncStateFromPlayer(p: ExoPlayer) {
        val idx = p.currentMediaItemIndex
        val currentSong = queueSongs.getOrNull(idx)
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: currentSong?.durationMs ?: 0L
        val decoderName = if (currentSong?.audioFormat?.decoderTier?.name == "FFMPEG_EXTENSION" ||
            enginePreference == AudioEnginePreference.FFMPEG_PREFERRED
        ) {
            "FFmpeg (${currentSong?.codec?.ifBlank { currentSong.audioFormat.displayName } ?: "libavcodec"})"
        } else {
            "Media3 ExoPlayer"
        }
        _playbackState.update {
            it.copy(
                currentSong = currentSong,
                queue = queueSongs.toList(),
                currentIndex = idx,
                isPlaying = p.isPlaying,
                positionMs = p.currentPosition.coerceAtLeast(0L),
                durationMs = dur,
                shuffleEnabled = p.shuffleModeEnabled,
                repeatMode = when (p.repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    else -> RepeatMode.OFF
                },
                playbackSpeed = p.playbackParameters.speed,
                pitch = p.playbackParameters.pitch,
                activeDecoderName = decoderName,
            )
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            flushListeningTime(stillPlaying = isPlaying)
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
            yaazhAudioProcessor.fadeMultiplier = 1f
            applyReplayGainForCurrentSong()
            player?.let { p ->
                syncStateFromPlayer(p)
                queueSongs.getOrNull(p.currentMediaItemIndex)?.let { song ->
                    onPlaybackRecorded?.invoke(song, 0L)
                }
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            player?.let { syncStateFromPlayer(it) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            attachAudioEffectsAsync(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) {
            val currentSong = queueSongs.getOrNull(player?.currentMediaItemIndex ?: -1)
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
}
