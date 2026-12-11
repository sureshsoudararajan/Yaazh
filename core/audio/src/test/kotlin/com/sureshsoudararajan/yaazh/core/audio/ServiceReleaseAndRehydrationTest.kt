package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServiceReleaseAndRehydrationTest {

    @Test
    fun `snapshotResumeStateBeforeRelease captures active index position and modes`() {
        val snapshot = snapshotResumeStateBeforeRelease(
            logicalIndex = 3,
            queueSize = 10,
            currentPositionMs = 45_200L,
            repeatMode = Player.REPEAT_MODE_ALL,
            shuffleModeEnabled = true,
        )

        assertEquals(
            PendingPlayerResumeState(
                logicalIndex = 3,
                positionMs = 45_200L,
                repeatMode = Player.REPEAT_MODE_ALL,
                shuffleModeEnabled = true,
            ),
            snapshot,
        )
    }

    @Test
    fun `snapshotResumeStateBeforeRelease returns null when queue empty or index invalid`() {
        assertNull(
            snapshotResumeStateBeforeRelease(
                logicalIndex = -1,
                queueSize = 5,
                currentPositionMs = 1_000L,
                repeatMode = Player.REPEAT_MODE_OFF,
                shuffleModeEnabled = false,
            ),
        )
        assertNull(
            snapshotResumeStateBeforeRelease(
                logicalIndex = 0,
                queueSize = 0,
                currentPositionMs = 1_000L,
                repeatMode = Player.REPEAT_MODE_OFF,
                shuffleModeEnabled = false,
            ),
        )
    }

    @Test
    fun `releasePlaybackResources tears down listening session jobs hardware and player in order`() {
        val steps = mutableListOf<String>()

        releasePlaybackResources(
            flushListening = { steps.add("flushListening") },
            snapshotResumeAndSaveSession = { steps.add("snapshotAndSave") },
            cancelJobsAndResetGain = { steps.add("cancelJobs") },
            unregisterHardware = { steps.add("unregisterHardware") },
            releasePlayerInstance = { steps.add("releasePlayer") },
        )

        assertEquals(
            listOf("flushListening", "snapshotAndSave", "cancelJobs", "unregisterHardware", "releasePlayer"),
            steps,
        )
    }
}
