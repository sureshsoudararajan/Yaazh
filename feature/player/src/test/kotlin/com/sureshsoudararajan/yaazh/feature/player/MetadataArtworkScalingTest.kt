package com.sureshsoudararajan.yaazh.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataArtworkScalingTest {

    @Test
    fun `calculateArtworkSampleSize chooses power-of-two subsampling for huge bitmaps`() {
        assertEquals(1, calculateArtworkSampleSize(800, 800, maxDim = 1024))
        assertEquals(1, calculateArtworkSampleSize(1500, 1500, maxDim = 1024))
        assertEquals(2, calculateArtworkSampleSize(3000, 2000, maxDim = 1024))
        assertEquals(4, calculateArtworkSampleSize(4096, 4096, maxDim = 1024))
        assertEquals(8, calculateArtworkSampleSize(10_000, 8000, maxDim = 1024))
    }

    @Test
    fun `computeScaledArtworkDimensions preserves aspect ratio and caps longest edge`() {
        assertEquals(640 to 480, computeScaledArtworkDimensions(640, 480, maxDim = 1024))

        val (w, h) = computeScaledArtworkDimensions(4000, 2000, maxDim = 1024)
        assertEquals(1024, w)
        assertEquals(512, h)

        val (portraitW, portraitH) = computeScaledArtworkDimensions(1000, 2500, maxDim = 1024)
        assertTrue(portraitW in 409..411)
        assertEquals(1024, portraitH)
    }
}
