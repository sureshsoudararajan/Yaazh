package com.sureshsoudararajan.yaazh.core.audio.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class YaazhAudioProcessorTest {

    @Test
    fun `softLimit prevents clipping beyond 1_0`() {
        val hot = YaazhAudioProcessor.softLimit(2.5f)
        assertTrue("Expected soft-limited value <= 1.0, was $hot", hot <= 1.0f && hot > 0.92f)
        assertEquals(0.5f, YaazhAudioProcessor.softLimit(0.5f), 0.0001f)
    }

    @Test
    fun `mono downmix averages left and right channels`() {
        val processor = YaazhAudioProcessor().apply {
            monoEnabled = true
        }
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        input.putShort(20000)
        input.putShort(0)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.nativeOrder())
        val left = output.getShort()
        val right = output.getShort()
        assertEquals(left, right)
        assertTrue("Expected mono average near 10000, got $left", left in 9900..10100)
    }

    @Test
    fun `balance right mutes left channel`() {
        val processor = YaazhAudioProcessor().apply {
            balance = 1.0f
        }
        val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)

        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        input.putShort(12000)
        input.putShort(12000)
        input.flip()

        processor.queueInput(input)
        val output = processor.output.order(ByteOrder.nativeOrder())
        val left = output.getShort()
        val right = output.getShort()
        assertEquals(0.toShort(), left)
        assertTrue("Expected right channel preserved near 12000, got $right", right in 11900..12100)
    }
}
