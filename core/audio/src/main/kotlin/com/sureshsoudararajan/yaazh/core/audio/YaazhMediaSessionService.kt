package com.sureshsoudararajan.yaazh.core.audio

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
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

        val player = playbackController.getOrCreatePlayer()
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

        val builder = MediaLibrarySession.Builder(this, player, LibrarySessionCallback())
        if (sessionActivityPendingIntent != null) {
            builder.setSessionActivity(sessionActivityPendingIntent)
        }
        val session = builder.build()
        mediaLibrarySession = session
        addSession(session)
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
        mediaLibrarySession?.let { session ->
            removeSession(session)
            session.release()
        }
        mediaLibrarySession = null
        playbackController.onServiceDestroyed()
        super.onDestroy()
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
