package com.sureshsoudararajan.yaazh.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class LibraryScanConcurrencyTest {

    @Test
    fun `executeSingleFlightScan prevents concurrent overlapping scans and resets lock on cancel`() = runTest {
        val lock = AtomicBoolean(false)
        val executions = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()

        val jobs = (1..5).map {
            async {
                executeSingleFlightScan(
                    lock = lock,
                    onStart = {},
                    onCancelled = {},
                    onError = {},
                ) {
                    executions.incrementAndGet()
                    gate.await()
                }
            }
        }

        // Let coroutine 1 enter gate.await() and hold the single-flight lock while 2..5 attempt to run.
        testScheduler.advanceUntilIdle()
        gate.complete(Unit)
        val results = jobs.awaitAll()

        assertEquals(1, executions.get())
        assertEquals(1, results.count { it })
        assertFalse(lock.get())

        // Verify cancellation releases lock cleanly and propagates CancellationException
        var cancelledCallback = false
        val cancelGate = CompletableDeferred<Unit>()
        val cancelJob = launch {
            try {
                executeSingleFlightScan(
                    lock = lock,
                    onStart = {},
                    onCancelled = { cancelledCallback = true },
                    onError = {},
                ) {
                    cancelGate.await()
                }
            } catch (_: CancellationException) {
            }
        }
        testScheduler.advanceUntilIdle()
        cancelJob.cancel()
        cancelJob.join()

        assertTrue(cancelledCallback)
        assertFalse(lock.get())
    }
}
