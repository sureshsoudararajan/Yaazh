package com.sureshsoudararajan.yaazh.core.audio.dsp

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.tanh

/**
 * Sample-accurate Media3 AudioProcessor handling:
 * - ReplayGain + safe soft-limited volume boost (prevents digital clipping)
 * - Left/right channel balance (-1.0..1.0)
 * - Mono downmix
 * - Smooth fade-in/fade-out gain multiplier
 */
@OptIn(UnstableApi::class)
class YaazhAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var replayGainDb: Float = 0f

    @Volatile
    var volumeBoostDb: Float = 0f

    @Volatile
    var balance: Float = 0f // -1.0 (left) .. 1.0 (right)

    @Volatile
    var monoEnabled: Boolean = false

    @Volatile
    var fadeMultiplier: Float = 1.0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        if (!supported || inputAudioFormat.channelCount <= 0) {
            return AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding

        val totalGainDb = replayGainDb.coerceIn(-18f, 12f) + volumeBoostDb.coerceIn(0f, 6f)
        val linearGain = (10.0.pow(totalGainDb / 20.0)).toFloat() * fadeMultiplier.coerceIn(0f, 1f)
        val bal = balance.coerceIn(-1f, 1f)
        val leftGain = linearGain * (if (bal > 0f) 1f - bal else 1f)
        val rightGain = linearGain * (if (bal < 0f) 1f + bal else 1f)

        val bypass = !monoEnabled &&
            kotlin.math.abs(leftGain - 1f) < 0.001f &&
            kotlin.math.abs(rightGain - 1f) < 0.001f

        val out = replaceOutputBuffer(remaining)
        if (bypass) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (encoding == C.ENCODING_PCM_16BIT) {
            processPcm16(inputBuffer, out, channels, leftGain, rightGain, linearGain)
        } else if (encoding == C.ENCODING_PCM_FLOAT) {
            processPcmFloat(inputBuffer, out, channels, leftGain, rightGain, linearGain)
        }
        out.flip()
    }

    private fun processPcm16(
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        leftGain: Float,
        rightGain: Float,
        monoGain: Float,
    ) {
        val frameBytes = channels * 2
        while (input.remaining() >= frameBytes) {
            if (monoEnabled && channels >= 2) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += input.getShort() / 32768f
                }
                val monoSample = softLimit((sum / channels) * monoGain)
                val pcm = (monoSample * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                for (c in 0 until channels) {
                    output.putShort(pcm)
                }
            } else {
                for (c in 0 until channels) {
                    val sample = input.getShort() / 32768f
                    val g = when {
                        channels == 1 -> monoGain
                        c % 2 == 0 -> leftGain
                        else -> rightGain
                    }
                    val limited = softLimit(sample * g)
                    val pcm = (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                    output.putShort(pcm)
                }
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    private fun processPcmFloat(
        input: ByteBuffer,
        output: ByteBuffer,
        channels: Int,
        leftGain: Float,
        rightGain: Float,
        monoGain: Float,
    ) {
        val frameBytes = channels * 4
        while (input.remaining() >= frameBytes) {
            if (monoEnabled && channels >= 2) {
                var sum = 0f
                for (c in 0 until channels) {
                    sum += input.getFloat()
                }
                val monoSample = softLimit((sum / channels) * monoGain)
                for (c in 0 until channels) {
                    output.putFloat(monoSample)
                }
            } else {
                for (c in 0 until channels) {
                    val sample = input.getFloat()
                    val g = when {
                        channels == 1 -> monoGain
                        c % 2 == 0 -> leftGain
                        else -> rightGain
                    }
                    output.putFloat(softLimit(sample * g))
                }
            }
        }
        while (input.hasRemaining()) {
            output.put(input.get())
        }
    }

    companion object {
        internal fun softLimit(x: Float): Float {
            return if (kotlin.math.abs(x) <= 0.92f) {
                x
            } else {
                val sign = if (x >= 0f) 1f else -1f
                val excess = kotlin.math.abs(x) - 0.92f
                sign * (0.92f + 0.08f * tanh(excess / 0.08f))
            }
        }
    }
}
