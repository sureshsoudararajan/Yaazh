package com.sureshsoudararajan.yaazh.core.audio

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.sureshsoudararajan.yaazh.core.audio.dsp.YaazhAudioProcessor
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.YaazhFfmpegAudioRenderer

/**
 * Custom RenderersFactory combining Media3's MediaCodecAudioRenderer with YaazhFfmpegAudioRenderer,
 * both sharing the same DefaultAudioSink and YaazhAudioProcessor DSP chain.
 */
@OptIn(UnstableApi::class)
class YaazhRenderersFactory(
    context: Context,
    private val yaazhAudioProcessor: YaazhAudioProcessor,
) : DefaultRenderersFactory(context) {

    init {
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_ON)
        setEnableAudioFloatOutput(true)
        setEnableAudioTrackPlaybackParams(true)
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setAudioCapabilities(AudioCapabilities.getCapabilities(context, androidx.media3.common.AudioAttributes.DEFAULT, null))
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf(yaazhAudioProcessor))
            .build()
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        out.add(YaazhFfmpegAudioRenderer(eventHandler, eventListener, audioSink))
    }
}
