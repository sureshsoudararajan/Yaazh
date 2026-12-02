package com.sureshsoudararajan.yaazh.core.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.YaazhFfmpegMediaSource
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.model.AudioEnginePreference
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.DecoderTier

/**
 * Selects Media3 native extractors/decoders or the FFmpeg libavformat/libavcodec
 * pipeline without performing blocking disk I/O on the Main thread.
 */
@OptIn(UnstableApi::class)
class YaazhMediaSourceFactory(
    context: Context,
    private val dispatchers: DispatcherProvider,
    private val enginePreferenceProvider: () -> AudioEnginePreference,
) : MediaSource.Factory {

    private val dataSourceFactory: DataSource.Factory = DefaultDataSource.Factory(context)
    private val defaultFactory = DefaultMediaSourceFactory(dataSourceFactory)

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        defaultFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        defaultFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = intArrayOf(C.CONTENT_TYPE_OTHER)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        val mimeType = mediaItem.localConfiguration?.mimeType
        val preference = enginePreferenceProvider()

        val formatHint = mediaItem.mediaMetadata.extras?.getString("yaazh_audio_format")
            ?.let { name -> AudioFormat.entries.firstOrNull { it.name == name } }
        val format = formatHint?.takeIf { it != AudioFormat.UNKNOWN }
            ?: AudioFormat.fromMimeType(mimeType).takeIf { it != AudioFormat.UNKNOWN }
            ?: uri?.let { AudioFormat.fromExtension(PathValidator.extractExtension(it.lastPathSegment ?: it.toString())) }
            ?: AudioFormat.UNKNOWN

        val useFfmpeg = FfmpegNativeBridge.isLibraryLoaded && when (preference) {
            AudioEnginePreference.MEDIA3_NATIVE -> false
            AudioEnginePreference.FFMPEG_PREFERRED -> true
            AudioEnginePreference.AUTO -> format.decoderTier == DecoderTier.FFMPEG_EXTENSION
        }

        return if (useFfmpeg) {
            YaazhFfmpegMediaSource(
                mediaItem = mediaItem,
                dataSourceFactory = dataSourceFactory,
                dispatchers = dispatchers,
                preferFloatPcm = true,
            )
        } else {
            defaultFactory.createMediaSource(mediaItem)
        }
    }
}
