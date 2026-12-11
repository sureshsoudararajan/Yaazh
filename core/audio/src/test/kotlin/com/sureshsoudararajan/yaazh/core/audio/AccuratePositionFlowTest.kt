package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccuratePositionFlowTest {
    @Test
    fun `emits faster position ticks only while playing and preserves app-wide state`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val appState = MutableStateFlow(PlaybackState(isPlaying = false, positionMs = 1_000L))
        var playerPos = 1_000L
        val collected = mutableListOf<Long>()

        val job = launch {
            observeAccuratePositionFlow(
                playbackState = appState,
                sampleIntervalMs = 35L,
                pollDispatcher = dispatcher,
                readPlayerPosition = { playerPos },
            ).take(6).toList(collected)
        }
        runCurrent()
        assertEquals(listOf(1_000L), collected)

        // While paused, advancing virtual time must not wake the fast poller
        playerPos = 9_999L
        advanceTimeBy(500L)
        runCurrent()
        assertEquals(listOf(1_000L), collected)
        assertEquals(1_000L, appState.value.positionMs)

        // Start playback -> accurate position updates roughly every 35 ms
        playerPos = 2_000L
        appState.value = PlaybackState(isPlaying = true, positionMs = 2_000L)
        runCurrent()
        repeat(4) { step ->
            playerPos = 2_000L + (step + 1) * 35L
            advanceTimeBy(35L)
            runCurrent()
        }

        assertTrue(collected.containsAll(listOf(1_000L, 2_000L, 2_035L, 2_070L, 2_105L, 2_140L)))
        // App-wide PlaybackState stays untouched by the fast lyrics ticker
        assertEquals(2_000L, appState.value.positionMs)
        job.cancel()
    }
}
