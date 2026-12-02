package com.sureshsoudararajan.yaazh.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersAndValidatorTest {
    @Test
    fun `formatDuration handles minutes and hours`() {
        assertEquals("0:00", Formatters.formatDuration(0L))
        assertEquals("3:05", Formatters.formatDuration(185_000L))
        assertEquals("1:02:03", Formatters.formatDuration(3_723_000L))
    }

    @Test
    fun `formatAudioSpecs formats complete metadata cleanly`() {
        assertEquals(
            "FLAC • 24-bit • 96 kHz • 2304 kbps",
            Formatters.formatAudioSpecs("FLAC", 24, 96000, 2304),
        )
    }

    @Test
    fun `pathValidator rejects traversal and sanitizes filenames`() {
        assertFalse(PathValidator.isSafeLocalFile(""))
        assertFalse(PathValidator.isSafeLocalFile("relative/song.mp3"))
        assertTrue(PathValidator.isSafeLocalFile("/storage/emulated/0/Music/song.mp3"))
        assertFalse(PathValidator.isWithinAllowedRoot("/etc/passwd", "/storage/emulated/0/Music"))
        assertEquals("My_Track_01", PathValidator.sanitizeFileName("My/Track:01"))
        assertEquals("flac", PathValidator.extractExtension("/music/Album/Track.FLAC"))
    }
}
