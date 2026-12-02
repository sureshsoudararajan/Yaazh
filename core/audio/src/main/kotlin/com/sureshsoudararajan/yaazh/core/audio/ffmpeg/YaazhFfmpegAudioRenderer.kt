package com.sureshsoudararajan.yaazh.core.audio.ffmpeg

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.RendererCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer

const val MIME_YAAZH_FFMPEG_PCM = "audio/yaazh-ffmpeg-pcm"

@OptIn(UnstableApi::class)
class FfmpegDecoderException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/**
 * Media3 SimpleDecoder receiving decoded PCM frames streamed by YaazhFfmpegMediaSource
 * and handing them directly to DecoderAudioRenderer -> DefaultAudioSink.
 */
@OptIn(UnstableApi::class)
class FfmpegPcmDecoder(
    private val inputFormat: Format,
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, FfmpegDecoderException>(
    Array(8) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT) },
    Array(8) { SimpleDecoderOutputBuffer { /* released by owner */ } },
) {
    init {
        setInitialInputBufferSize(32 * 1024)
    }

    override fun getName(): String = "YaazhFfmpegDecoder"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { buffer -> releaseOutputBuffer(buffer) }

    override fun createUnexpectedDecodeException(error: Throwable): FfmpegDecoderException =
        FfmpegDecoderException("FFmpeg PCM decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean,
    ): FfmpegDecoderException? {
        val data = inputBuffer.data ?: return null
        val size = data.remaining()
        val out = outputBuffer.init(inputBuffer.timeUs, size)
        out.put(data)
        out.flip()
        return null
    }

    fun buildOutputFormat(): Format = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setChannelCount(inputFormat.channelCount)
        .setSampleRate(inputFormat.sampleRate)
        .setPcmEncoding(inputFormat.pcmEncoding)
        .build()
}

@OptIn(UnstableApi::class)
class YaazhFfmpegAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
) : DecoderAudioRenderer<FfmpegPcmDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "YaazhFfmpegAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (format.sampleMimeType != MIME_YAAZH_FFMPEG_PCM) {
            return RendererCapabilities.create(C.FORMAT_UNSUPPORTED_TYPE)
        }
        val rawFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(format.channelCount)
            .setSampleRate(format.sampleRate)
            .setPcmEncoding(format.pcmEncoding)
            .build()
        return if (sinkSupportsFormat(rawFormat)) {
            RendererCapabilities.create(C.FORMAT_HANDLED)
        } else {
            RendererCapabilities.create(C.FORMAT_UNSUPPORTED_SUBTYPE)
        }
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): FfmpegPcmDecoder =
        FfmpegPcmDecoder(format)

    override fun getOutputFormat(decoder: FfmpegPcmDecoder): Format = decoder.buildOutputFormat()
}
