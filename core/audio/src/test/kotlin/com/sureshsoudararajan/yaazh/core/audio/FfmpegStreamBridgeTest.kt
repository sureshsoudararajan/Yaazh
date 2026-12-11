package com.sureshsoudararajan.yaazh.core.audio.ffmpeg

import org.junit.Assert.assertEquals
import org.junit.Test

class FfmpegStreamBridgeTest {

    @Test
    fun `resolveFfmpegSeekTarget supports AVSEEK_FORCE combined with SEEK_SET, SEEK_CUR, and SEEK_END`() {
        assertEquals(40L, resolveFfmpegSeekTarget(40L, 0 or 0x20000, position = 10L, totalLength = 100L))
        assertEquals(54L, resolveFfmpegSeekTarget(10L, 1 or 0x20000, position = 44L, totalLength = 100L))
        assertEquals(90L, resolveFfmpegSeekTarget(-10L, 2 or 0x20000, position = 0L, totalLength = 100L))
        assertEquals(-1L, resolveFfmpegSeekTarget(-5L, 0 or 0x20000, position = 0L, totalLength = 100L))
        assertEquals(-1L, resolveFfmpegSeekTarget(120L, 0 or 0x20000, position = 0L, totalLength = 100L))
        assertEquals(-1L, resolveFfmpegSeekTarget(0L, 99, position = 0L, totalLength = 100L))
    }
}
