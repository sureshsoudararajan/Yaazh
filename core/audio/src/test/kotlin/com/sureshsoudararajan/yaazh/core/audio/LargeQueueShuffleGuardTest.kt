package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.model.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LargeQueueShuffleGuardTest {

    private fun fakeSongs(prefix: String, count: Int): List<Song> =
        List(count) { idx ->
            Song(
                id = idx + 1L,
                title = "$prefix $idx",
                artist = "Artist",
                album = "Album",
                filePath = "/music/$prefix/$idx.mp3",
                contentUri = "content://media/external/audio/media/${idx + 1}",
            )
        }

    @Test
    fun `rejects stale shuffle result when queue is replaced with same size playlist`() = runTest {
        val pendingBgWork = ArrayDeque<Runnable>()
        val manualBgDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                pendingBgWork.addLast(block)
            }
        }
        var generation = 1L
        val originalQueue = fakeSongs("Old", 120)

        val deferred = async {
            shuffleQueueSnapshotIfUnchanged(
                baseSnapshot = originalQueue,
                currentIndex = 10,
                startGeneration = generation,
                currentGeneration = { generation },
                defaultDispatcher = manualBgDispatcher,
            )
        }

        // Advance Main until the background shuffle is queued, then replace the queue with 120 new songs.
        runCurrent()
        assertEquals(1, pendingBgWork.size)
        generation++
        pendingBgWork.removeFirst().run()
        advanceUntilIdle()

        assertNull(deferred.await())
    }

    @Test
    fun `keeps active song first when queue generation is unchanged`() = runTest {
        val defaultDispatcher = StandardTestDispatcher(testScheduler)
        val generation = 7L
        val originalQueue = fakeSongs("Track", 120)

        val result = shuffleQueueSnapshotIfUnchanged(
            baseSnapshot = originalQueue,
            currentIndex = 42,
            startGeneration = generation,
            currentGeneration = { generation },
            defaultDispatcher = defaultDispatcher,
        )

        assertNotNull(result)
        val shuffled = result!!
        assertEquals(originalQueue.size, shuffled.size)
        assertEquals(originalQueue[42], shuffled.first())
        assertEquals(originalQueue.map { it.filePath }.toSet(), shuffled.map { it.filePath }.toSet())
    }
}
