package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.datastore.LastPlaybackSession
import com.sureshsoudararajan.yaazh.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RestoreQueueTest {
    private fun song(id: Long) = Song(
        id = id,
        title = "Track $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        contentUri = "content://media/$id",
    )

    @Test
    fun `restores saved custom queue and index rather than full library`() {
        val library = listOf(song(1), song(2), song(3), song(4), song(5))
        val session = LastPlaybackSession(
            songId = 4L,
            positionMs = 45_000L,
            queueIds = listOf(4L, 2L, 5L),
        )

        val restored = reconstructRestoredQueue(session, library)
        assertNotNull(restored)
        assertEquals(listOf(4L, 2L, 5L), restored!!.first.map { it.id })
        assertEquals(0, restored.second)

        val midIndexSession = session.copy(songId = 2L)
        val restoredMid = reconstructRestoredQueue(midIndexSession, library)
        assertEquals(1, restoredMid!!.second)
    }

    @Test
    fun `returns null when nothing was played before`() {
        val library = listOf(song(1), song(2))
        val session = LastPlaybackSession(songId = 0L, positionMs = 0L, queueIds = emptyList())
        assertNull(reconstructRestoredQueue(session, library))
    }

    @Test
    fun `falls back to full library when legacy queueIds are empty and strips deleted items`() {
        val library = listOf(song(1), song(3))
        val legacy = LastPlaybackSession(songId = 3L, positionMs = 12_000L, queueIds = emptyList())
        val restoredLegacy = reconstructRestoredQueue(legacy, library)
        assertEquals(listOf(1L, 3L), restoredLegacy!!.first.map { it.id })
        assertEquals(1, restoredLegacy.second)

        val partialDeleted = LastPlaybackSession(songId = 3L, positionMs = 12_000L, queueIds = listOf(99L, 3L, 1L))
        val restoredPartial = reconstructRestoredQueue(partialDeleted, library)
        assertEquals(listOf(3L, 1L), restoredPartial!!.first.map { it.id })
        assertEquals(0, restoredPartial.second)
    }
}
