package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.Player
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceTaskRemovalPolicyTest {
    @Test
    fun `keeps service alive when actively playing or buffering with queue`() {
        assertFalse(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = true,
                playWhenReady = true,
                mediaItemCount = 3,
                playbackState = Player.STATE_READY,
            ),
        )
        assertFalse(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = false,
                playWhenReady = true,
                mediaItemCount = 3,
                playbackState = Player.STATE_BUFFERING,
            ),
        )
    }

    @Test
    fun `stops service when paused, idle, ended, or queue empty`() {
        assertTrue(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = false,
                playWhenReady = false,
                mediaItemCount = 3,
                playbackState = Player.STATE_READY,
            ),
        )
        assertTrue(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = false,
                playWhenReady = true,
                mediaItemCount = 3,
                playbackState = Player.STATE_ENDED,
            ),
        )
        assertTrue(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = false,
                playWhenReady = true,
                mediaItemCount = 3,
                playbackState = Player.STATE_IDLE,
            ),
        )
        assertTrue(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = true,
                isPlaying = true,
                playWhenReady = true,
                mediaItemCount = 0,
                playbackState = Player.STATE_READY,
            ),
        )
        assertTrue(
            shouldStopServiceOnTaskRemoved(
                hasPlayer = false,
                isPlaying = false,
                playWhenReady = false,
                mediaItemCount = 0,
                playbackState = Player.STATE_IDLE,
            ),
        )
    }
}
