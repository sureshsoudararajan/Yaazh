package com.sureshsoudararajan.yaazh.core.datastore

import org.junit.Assert.assertEquals
import org.junit.Test

class LastPlaybackSessionTest {
    @Test
    fun `encode and decode preserve queue order and filter invalid ids`() {
        val encoded = encodeQueueIds(listOf(42L, 0L, -5L, 7L, 99L, 42L))
        assertEquals("42,7,99,42", encoded)
        assertEquals(listOf(42L, 7L, 99L, 42L), decodeQueueIds(encoded))
    }

    @Test
    fun `decode handles blank or malformed values safely`() {
        assertEquals(emptyList<Long>(), decodeQueueIds(null))
        assertEquals(emptyList<Long>(), decodeQueueIds(""))
        assertEquals(listOf(15L, 8L), decodeQueueIds("15, abc, 0, -1, 8"))
    }
}
