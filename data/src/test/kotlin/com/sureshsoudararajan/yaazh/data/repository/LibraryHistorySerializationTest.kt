package com.sureshsoudararajan.yaazh.data.repository

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryHistorySerializationTest {

    @Test
    fun `queued playback and listening events execute in strict FIFO order without duplicate rows`() = runTest {
        data class Row(val id: Long, val songId: Long, var listenedMs: Long)

        val rows = mutableListOf<Row>()
        val tracker = PlaybackHistorySessionTracker(
            songExists = { true },
            incrementPlayCount = { _, _ -> },
            insertHistory = { songId, _, listenedMs ->
                val newId = (rows.size + 1).toLong()
                rows += Row(newId, songId, listenedMs)
                newId
            },
            addRowListeningTime = { rowId, delta ->
                rows.first { it.id == rowId }.listenedMs += delta
            },
        )

        val consumer = Channel<suspend () -> Unit>(Channel.UNLIMITED)
        val job = launch {
            for (action in consumer) action()
        }

        // Simulate A plays -> flush listening time on A -> immediately transition to B -> tick listening time on B
        consumer.trySend { tracker.recordPlayback(1L, 0L, 100L) }
        consumer.trySend { tracker.addListeningTime(1L, 5_000L, 200L) }
        consumer.trySend { tracker.recordPlayback(2L, 0L, 300L) }
        consumer.trySend { tracker.addListeningTime(2L, 10_000L, 400L) }
        consumer.close()
        job.join()

        assertEquals(2, rows.size)
        assertEquals(1L, rows[0].songId)
        assertEquals(5_000L, rows[0].listenedMs)
        assertEquals(2L, rows[1].songId)
        assertEquals(10_000L, rows[1].listenedMs)
    }
}
