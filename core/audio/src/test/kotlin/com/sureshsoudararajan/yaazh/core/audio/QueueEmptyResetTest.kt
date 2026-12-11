package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import com.sureshsoudararajan.yaazh.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueEmptyResetTest {

    @Test
    fun `resets indices stops player and clears persisted session in order when queue becomes empty`() {
        val callOrder = mutableListOf<String>()
        var capturedReset: EmptyQueueResetValues? = null

        val ran = applyEmptyQueueTransition(
            remainingCount = 0,
            resetIndicesAndFlags = { reset ->
                capturedReset = reset
                callOrder.add("reset")
            },
            stopPlayerAndClearItems = { callOrder.add("stop") },
            clearPersistedSession = { callOrder.add("clearSession") },
            syncState = { callOrder.add("sync") },
        )

        assertTrue(ran)
        assertEquals(listOf("reset", "stop", "clearSession", "sync"), callOrder)
        assertEquals(
            EmptyQueueResetValues(
                logicalShuffleEnabled = false,
                windowStartIndex = 0,
                windowEndExclusive = 0,
                lastLogicalIndex = -1,
                crossfadeTriggeredForIndex = -1,
            ),
            capturedReset,
        )
    }

    @Test
    fun `skips empty teardown when queue still has tracks`() {
        var stopped = false
        var cleared = false

        val ran = applyEmptyQueueTransition(
            remainingCount = 1,
            resetIndicesAndFlags = { stopped = true },
            stopPlayerAndClearItems = { stopped = true },
            clearPersistedSession = { cleared = true },
            syncState = {},
        )

        assertFalse(ran)
        assertFalse(stopped)
        assertFalse(cleared)
    }

    @Test
    fun `clearPlaybackStateMetadata strips active track and skip flags while keeping repeat mode`() {
        val activeSong = Song(
            id = 42L,
            title = "Track",
            artist = "Artist",
            album = "Album",
            filePath = "/music/42.mp3",
            contentUri = "content://media/42",
        )
        val cleared = clearPlaybackStateMetadata(
            PlaybackState(
                currentSong = activeSong,
                queue = listOf(activeSong),
                currentIndex = 0,
                isPlaying = true,
                positionMs = 12_345L,
                durationMs = 180_000L,
                shuffleEnabled = true,
                repeatMode = RepeatMode.ALL,
                canSkipPrevious = true,
                canSkipNext = true,
            ),
        )

        assertNull(cleared.currentSong)
        assertEquals(emptyList<Song>(), cleared.queue)
        assertEquals(-1, cleared.currentIndex)
        assertFalse(cleared.isPlaying)
        assertEquals(0L, cleared.positionMs)
        assertEquals(0L, cleared.durationMs)
        assertFalse(cleared.shuffleEnabled)
        assertFalse(cleared.canSkipPrevious)
        assertFalse(cleared.canSkipNext)
        assertEquals(RepeatMode.ALL, cleared.repeatMode)
    }
}
