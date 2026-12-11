package com.sureshsoudararajan.yaazh.core.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet
import javax.inject.Inject

/**
 * Background Media3 MediaLibraryService providing:
 * - Persistent playback notification in control center & notification shade
 * - Lock screen and Bluetooth/wired headset media button handling
 * - Android Auto browse tree root
 */
@AndroidEntryPoint
@OptIn(UnstableApi::class)
class YaazhMediaSessionService : MediaLibraryService() {

    @Inject
    lateinit var playbackController: PlaybackController

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var sessionPlayer: YaazhSessionPlayer? = null
    private var serviceScope: CoroutineScope? = null

    override fun onCreate() {
        super.onCreate()
        playbackController.onServiceCreated()
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setNotificationId(NOTIFICATION_ID)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.yaazh_playback_channel)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_music_notification)
            }
        setMediaNotificationProvider(notificationProvider)
        setShowNotificationForIdlePlayer(SHOW_NOTIFICATION_FOR_IDLE_PLAYER_ALWAYS)

        val rawPlayer = playbackController.getOrCreatePlayer()
        val wrappedPlayer = YaazhSessionPlayer(rawPlayer)
        sessionPlayer = wrappedPlayer
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val builder = MediaLibrarySession.Builder(this, wrappedPlayer, LibrarySessionCallback())
        if (sessionActivityPendingIntent != null) {
            builder.setSessionActivity(sessionActivityPendingIntent)
        }
        val session = builder.build()
        session.setSessionExtras(
            Bundle().apply {
                putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_PREV, true)
                putBoolean(MediaConstants.EXTRAS_KEY_SLOT_RESERVATION_SEEK_TO_NEXT, true)
            },
        )
        mediaLibrarySession = session
        addSession(session)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        serviceScope = scope
        scope.launch {
            playbackController.playbackState
                .map { it.canSkipPrevious to it.canSkipNext }
                .distinctUntilChanged()
                .collect {
                    wrappedPlayer.notifyCommandsUpdated()
                    triggerNotificationUpdate()
                }
        }
        triggerNotificationUpdate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        val player = mediaLibrarySession?.player
        val needsEarlyForeground = intent?.action == ACTION_START_FOREGROUND_PLAYBACK ||
            (player != null && player.playWhenReady && player.mediaItemCount > 0)
        if (needsEarlyForeground && !isPlaybackOngoing) {
            promoteInitialForegroundNotification(player)
            triggerNotificationUpdate()
        }
        return result
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaLibrarySession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaLibrarySession?.player
        val shouldStop = shouldStopServiceOnTaskRemoved(
            hasPlayer = player != null,
            isPlaying = player?.isPlaying == true,
            playWhenReady = player?.playWhenReady == true,
            mediaItemCount = player?.mediaItemCount ?: 0,
            playbackState = player?.playbackState ?: Player.STATE_IDLE,
        )
        playbackController.flushSessionNow()
        if (shouldStop) {
            pauseAllPlayersAndStopSelf()
        } else {
            triggerNotificationUpdate()
        }
    }

    private fun promoteInitialForegroundNotification(player: Player?) {
        ensurePlaybackChannel()
        val song = playbackController.playbackState.value.currentSong
        val title = song?.title?.ifBlank { null }
            ?: player?.currentMediaItem?.mediaMetadata?.title?.toString()?.ifBlank { null }
            ?: "Yaazh Music"
        val subtitle = song?.artist?.ifBlank { null }
            ?: player?.currentMediaItem?.mediaMetadata?.artist?.toString()?.ifBlank { null }
            ?: "Playing in background"
        val contentIntent = packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            launch.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            PendingIntent.getActivity(
                this,
                0,
                launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_music_notification)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(true)
            .setOngoing(true)
            .apply {
                if (contentIntent != null) setContentIntent(contentIntent)
            }
            .build()
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        }
    }

    private fun ensurePlaybackChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.yaazh_playback_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope?.cancel()
        serviceScope = null
        mediaLibrarySession?.let { session ->
            removeSession(session)
            session.release()
        }
        mediaLibrarySession = null
        sessionPlayer = null
        playbackController.onServiceDestroyed()
        super.onDestroy()
    }

    private inner class YaazhSessionPlayer(
        wrappedPlayer: Player,
    ) : ForwardingPlayer(wrappedPlayer) {
        private val sessionListeners = CopyOnWriteArraySet<Player.Listener>()
        private val commandsCache = SessionValueCache<Player.Commands, Player.Commands> { base, canPrev, canNext ->
            Player.Commands.Builder()
                .addAll(base)
                .apply {
                    if (canPrev) {
                        add(COMMAND_SEEK_TO_PREVIOUS)
                        add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    } else {
                        remove(COMMAND_SEEK_TO_PREVIOUS)
                        remove(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    }
                    if (canNext) {
                        add(COMMAND_SEEK_TO_NEXT)
                        add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    } else {
                        remove(COMMAND_SEEK_TO_NEXT)
                        remove(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    }
                }
                .build()
        }

        override fun addListener(listener: Player.Listener) {
            sessionListeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            sessionListeners.remove(listener)
            super.removeListener(listener)
        }

        override fun getAvailableCommands(): Player.Commands {
            val state = playbackController.playbackState.value
            return commandsCache.resolve(
                base = super.getAvailableCommands(),
                canSkipPrevious = state.canSkipPrevious,
                canSkipNext = state.canSkipNext,
            )
        }

        override fun isCommandAvailable(command: Int): Boolean = when (command) {
            COMMAND_SEEK_TO_PREVIOUS,
            COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> playbackController.playbackState.value.canSkipPrevious
            COMMAND_SEEK_TO_NEXT,
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> playbackController.playbackState.value.canSkipNext
            else -> super.isCommandAvailable(command)
        }

        override fun hasPreviousMediaItem(): Boolean =
            playbackController.playbackState.value.canSkipPrevious

        override fun hasNextMediaItem(): Boolean =
            playbackController.playbackState.value.canSkipNext

        override fun seekToPrevious() {
            if (playbackController.playbackState.value.canSkipPrevious) {
                playbackController.skipToPrevious()
            }
        }

        override fun seekToPreviousMediaItem() {
            if (playbackController.playbackState.value.canSkipPrevious) {
                playbackController.skipToPrevious()
            }
        }

        override fun seekToNext() {
            if (playbackController.playbackState.value.canSkipNext) {
                playbackController.skipToNext()
            }
        }

        override fun seekToNextMediaItem() {
            if (playbackController.playbackState.value.canSkipNext) {
                playbackController.skipToNext()
            }
        }

        fun notifyCommandsUpdated() {
            val updated = availableCommands
            sessionListeners.forEach { listener ->
                listener.onAvailableCommandsChanged(updated)
            }
        }
    }

    private inner class LibrarySessionCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId("yaazh_root")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Yaazh Music")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build(),
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val pageItems = playbackController.getQueueChildrenPage(page, pageSize)
            return Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.copyOf(pageItems), params),
            )
        }
    }

    companion object {
        internal const val ACTION_START_FOREGROUND_PLAYBACK =
            "com.sureshsoudararajan.yaazh.core.audio.ACTION_START_FOREGROUND_PLAYBACK"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "yaazh_playback_channel"
    }
}

internal fun filterSessionCommandIds(
    baseCommands: Set<Int>,
    canSkipPrevious: Boolean,
    canSkipNext: Boolean,
): Set<Int> {
    val result = baseCommands.toMutableSet()
    if (canSkipPrevious) {
        result += Player.COMMAND_SEEK_TO_PREVIOUS
        result += Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
    } else {
        result -= Player.COMMAND_SEEK_TO_PREVIOUS
        result -= Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
    }
    if (canSkipNext) {
        result += Player.COMMAND_SEEK_TO_NEXT
        result += Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
    } else {
        result -= Player.COMMAND_SEEK_TO_NEXT
        result -= Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
    }
    return result
}

internal fun shouldStopServiceOnTaskRemoved(
    hasPlayer: Boolean,
    isPlaying: Boolean,
    playWhenReady: Boolean,
    mediaItemCount: Int,
    playbackState: Int,
): Boolean {
    if (!hasPlayer || mediaItemCount <= 0) return true
    if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
        return true
    }
    return !(isPlaying || playWhenReady)
}

internal class SessionValueCache<Base : Any, Result>(
    private val build: (base: Base, canSkipPrevious: Boolean, canSkipNext: Boolean) -> Result,
) {
    private var lastBase: Base? = null
    private var lastCanSkipPrev: Boolean = false
    private var lastCanSkipNext: Boolean = false
    private var cached: Result? = null

    fun resolve(
        base: Base,
        canSkipPrevious: Boolean,
        canSkipNext: Boolean,
    ): Result {
        val current = cached
        if (current != null &&
            lastCanSkipPrev == canSkipPrevious &&
            lastCanSkipNext == canSkipNext &&
            lastBase == base
        ) {
            return current
        }
        val built = build(base, canSkipPrevious, canSkipNext)
        lastBase = base
        lastCanSkipPrev = canSkipPrevious
        lastCanSkipNext = canSkipNext
        cached = built
        return built
    }
}
