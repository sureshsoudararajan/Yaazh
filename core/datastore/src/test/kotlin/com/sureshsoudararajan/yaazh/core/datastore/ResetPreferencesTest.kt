package com.sureshsoudararajan.yaazh.core.datastore

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
class ResetPreferencesTest {

    @Test
    fun `resetAll clears both DataStore preferences and position SharedPreferences via IO dispatcher`() = runTest {
        var clearedDataStore = false
        var clearedPositionPrefs = false
        var usedIoDispatcher = false

        val recordingIoDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                usedIoDispatcher = true
                block.run()
            }
        }

        resetPreferencesAndPositionPrefs(
            clearDataStore = { clearedDataStore = true },
            clearPositionPrefs = { clearedPositionPrefs = true },
            ioDispatcher = recordingIoDispatcher,
        )

        assertTrue(clearedDataStore)
        assertTrue(clearedPositionPrefs)
        assertTrue(usedIoDispatcher)
    }
}
