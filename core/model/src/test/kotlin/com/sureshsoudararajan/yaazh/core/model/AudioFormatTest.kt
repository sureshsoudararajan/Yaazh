package com.sureshsoudararajan.yaazh.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatTest {
    @Test
    fun `fromExtension resolves standard and advanced formats`() {
        assertEquals(AudioFormat.MP3, AudioFormat.fromExtension("mp3"))
        assertEquals(AudioFormat.FLAC, AudioFormat.fromExtension(".FLAC"))
        assertEquals(AudioFormat.OPUS, AudioFormat.fromExtension("opus"))
        assertEquals(AudioFormat.APE, AudioFormat.fromExtension("ape"))
        assertEquals(AudioFormat.WAVPACK, AudioFormat.fromExtension("wv"))
        assertEquals(AudioFormat.DSF, AudioFormat.fromExtension("dsf"))
        assertEquals(AudioFormat.DFF, AudioFormat.fromExtension("dff"))
        assertEquals(AudioFormat.UNKNOWN, AudioFormat.fromExtension("xyz"))
    }

    @Test
    fun `fromMimeType strips parameters and matches format`() {
        assertEquals(AudioFormat.FLAC, AudioFormat.fromMimeType("audio/flac"))
        assertEquals(AudioFormat.OGG, AudioFormat.fromMimeType("audio/ogg; codecs=vorbis"))
        assertEquals(AudioFormat.UNKNOWN, AudioFormat.fromMimeType(null))
    }

    @Test
    fun `lossless and decoder tier classifications are accurate`() {
        assertTrue(AudioFormat.FLAC.isLossless)
        assertTrue(AudioFormat.WAVPACK.isLossless)
        assertFalse(AudioFormat.MP3.isLossless)
        assertEquals(DecoderTier.MEDIA3_PLATFORM, AudioFormat.FLAC.decoderTier)
        assertEquals(DecoderTier.FFMPEG_EXTENSION, AudioFormat.APE.decoderTier)
    }
}
