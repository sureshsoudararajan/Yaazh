package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CrossfadePolicyTest {

    @Test
    fun `disables crossfade in repeat one even when player reports next media item`() {
        val gain = computeCrossfadeMultiplier(
            crossfadeMs = 5_000L,
            durationMs = 180_000L,
            positionMs = 177_500L,
            repeatMode = Player.REPEAT_MODE_ONE,
            hasNextMediaItem = true,
        )
        assertNull(gain)
    }

    @Test
    fun `applies ramp near end of track in repeat off or repeat all when next item exists`() {
        val repeatOffGain = computeCrossfadeMultiplier(
            crossfadeMs = 4_000L,
            durationMs = 120_000L,
            positionMs = 118_000L,
            repeatMode = Player.REPEAT_MODE_OFF,
            hasNextMediaItem = true,
        )
        assertNotNull(repeatOffGain)
        assertEquals(0.5f, repeatOffGain!!, 0.001f)

        val repeatAllGain = computeCrossfadeMultiplier(
            crossfadeMs = 4_000L,
            durationMs = 120_000L,
            positionMs = 119_000L,
            repeatMode = Player.REPEAT_MODE_ALL,
            hasNextMediaItem = true,
        )
        assertNotNull(repeatAllGain)
        assertEquals(0.25f, repeatAllGain!!, 0.001f)
    }

    @Test
    fun `returns null when no next item exists or outside crossfade window`() {
        assertNull(
            computeCrossfadeMultiplier(
                crossfadeMs = 5_000L,
                durationMs = 120_000L,
                positionMs = 118_000L,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextMediaItem = false,
            ),
        )
        assertNull(
            computeCrossfadeMultiplier(
                crossfadeMs = 5_000L,
                durationMs = 120_000L,
                positionMs = 90_000L,
                repeatMode = Player.REPEAT_MODE_OFF,
                hasNextMediaItem = true,
            ),
        )
    }
}
