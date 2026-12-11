package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFormatDetectorTest {

    private fun bytesOf(vararg ints: Int): ByteArray =
        ints.map { it.toByte() }.toByteArray()

    @Test
    fun `detects magic headers accurately even without extension`() {
        assertEquals(AudioFormat.FLAC, AudioFormatDetector.detect("fLaC\u0000\u0000\u0000\u0022".toByteArray()))
        assertEquals(AudioFormat.APE, AudioFormatDetector.detect("MAC \u0098\u000F".toByteArray()))
        assertEquals(AudioFormat.WAVPACK, AudioFormatDetector.detect("wvpk\u0000\u0010".toByteArray()))
        assertEquals(AudioFormat.TTA, AudioFormatDetector.detect("TTA1\u0001\u0000".toByteArray()))
        assertEquals(AudioFormat.DSF, AudioFormatDetector.detect("DSD \u001C\u0000".toByteArray()))
        assertEquals(AudioFormat.CAF, AudioFormatDetector.detect("caff\u0000\u0001".toByteArray()))
        assertEquals(AudioFormat.WAV, AudioFormatDetector.detect("RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray()))
        assertEquals(AudioFormat.AIFF, AudioFormatDetector.detect("FORM\u0000\u0000\u0000\u0000AIFFCOMM".toByteArray()))
        assertEquals(AudioFormat.DFF, AudioFormatDetector.detect("FRM8\u0000\u0000\u0000\u0000DSD FVER".toByteArray()))
        assertEquals(AudioFormat.OGG, AudioFormatDetector.detect("OggS\u0000\u0002\u0000\u0000vorbis".toByteArray()))
        assertEquals(AudioFormat.OPUS, AudioFormatDetector.detect("OggS\u0000\u0002\u0000\u0000OpusHead".toByteArray()))
        assertEquals(AudioFormat.MP3, AudioFormatDetector.detect("ID3\u0004\u0000".toByteArray()))
        assertEquals(AudioFormat.AMR, AudioFormatDetector.detect("#!AMR\n".toByteArray()))
        assertEquals(AudioFormat.WMA, AudioFormatDetector.detect(bytesOf(0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11)))
        assertEquals(AudioFormat.MKA, AudioFormatDetector.detect(bytesOf(0x1A, 0x45, 0xDF, 0xA3, 0x9F, 0x42)))
        assertEquals(AudioFormat.DTS, AudioFormatDetector.detect(bytesOf(0x7F, 0xFE, 0x80, 0x01, 0xFC)))
        assertEquals(AudioFormat.AC3, AudioFormatDetector.detect(bytesOf(0x0B, 0x77, 0x00, 0x00, 0x00, 0x40)))
        assertEquals(AudioFormat.EAC3, AudioFormatDetector.detect(bytesOf(0x0B, 0x77, 0x00, 0x00, 0x00, 0x80)))
        assertEquals(AudioFormat.AAC, AudioFormatDetector.detect(bytesOf(0xFF, 0xF1, 0x50, 0x80)))
        assertEquals(AudioFormat.M4A, AudioFormatDetector.detect("\u0000\u0000\u0000\u0018ftypM4A ".toByteArray()))
        assertEquals(AudioFormat.ALAC, AudioFormatDetector.detect("\u0000\u0000\u0000\u0018ftypM4A \u0000alac".toByteArray()))
    }

    @Test
    fun `magic header takes priority over misleading file extension`() {
        val flacInFakeMp3 = "fLaC\u0000\u0000\u0000\u0022".toByteArray()
        assertEquals(
            AudioFormat.FLAC,
            AudioFormatDetector.detect(flacInFakeMp3, mimeType = "audio/mpeg", fileNameOrPath = "renamed.mp3"),
        )
    }

    @Test
    fun `detects actual audio container following an ID3v2 header`() {
        val id3ThenFlac = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
            0, 0, 0, 4, // tagSize = 4
            'T'.code.toByte(), 'E'.code.toByte(), 'S'.code.toByte(), 'T'.code.toByte(),
            'f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(),
            0, 0, 0, 0x22,
        )
        assertEquals(AudioFormat.FLAC, AudioFormatDetector.detect(id3ThenFlac))

        val id3ThenAac = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0,
            0, 0, 0, 0,
            0xFF.toByte(), 0xF1.toByte(), 0x50, 0x80.toByte(),
        )
        assertEquals(AudioFormat.AAC, AudioFormatDetector.detect(id3ThenAac, fileNameOrPath = "track.mp3"))

        // Multi-KB ID3 tag followed by FLAC header inspected via detectFromStream
        val tagSize = 2048 // synchsafe: 0x00, 0x00, 0x10, 0x00
        val largeStreamBytes = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0,
            0, 0, 0x10, 0x00,
        ) + ByteArray(tagSize) { 0 } + "fLaC\u0000\u0000\u0000\u0022".toByteArray()
        assertEquals(
            AudioFormat.FLAC,
            AudioFormatDetector.detectFromStream(java.io.ByteArrayInputStream(largeStreamBytes)),
        )
    }
}
