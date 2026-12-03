package com.sureshsoudararajan.yaazh.core.audio.ffmpeg

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.LoadingInfo
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.BaseMediaSource
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streaming MediaSource powered by FFmpeg libavformat + libavcodec + libswresample.
 * Streams decoded PCM chunks on demand without loading entire files into RAM.
 */
@OptIn(UnstableApi::class)
class YaazhFfmpegMediaSource(
    private val mediaItem: MediaItem,
    private val dataSourceFactory: DataSource.Factory,
    private val dispatchers: DispatcherProvider,
    private val preferFloatPcm: Boolean = true,
) : BaseMediaSource() {

    private var transferListener: TransferListener? = null

    override fun getMediaItem(): MediaItem = mediaItem

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        transferListener = mediaTransferListener
        // Emit an initial unknown-duration timeline until period prepares header metadata
        val timeline: Timeline = SinglePeriodTimeline(
            C.TIME_UNSET,
            /* isSeekable = */ true,
            /* isDynamic = */ false,
            /* useDynamicConfiguration = */ false,
            /* manifest = */ null,
            mediaItem,
        )
        refreshSourceInfo(timeline)
    }

    override fun maybeThrowSourceInfoRefreshError() = Unit

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod {
        val dataSource = dataSourceFactory.createDataSource()
        transferListener?.let { dataSource.addTransferListener(it) }
        return FfmpegMediaPeriod(
            mediaItem = mediaItem,
            dataSource = dataSource,
            dispatchers = dispatchers,
            preferFloatPcm = preferFloatPcm,
            onTimelineDurationKnown = { durationUs ->
                refreshSourceInfo(
                    SinglePeriodTimeline(
                        durationUs,
                        /* isSeekable = */ true,
                        /* isDynamic = */ false,
                        /* useDynamicConfiguration = */ false,
                        /* manifest = */ null,
                        mediaItem,
                    ),
                )
            },
        )
    }

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        (mediaPeriod as? FfmpegMediaPeriod)?.release()
    }

    override fun releaseSourceInternal() = Unit
}

@OptIn(UnstableApi::class)
private class FfmpegMediaPeriod(
    private val mediaItem: MediaItem,
    private val dataSource: DataSource,
    dispatchers: DispatcherProvider,
    private val preferFloatPcm: Boolean,
    private val onTimelineDurationKnown: (Long) -> Unit,
) : MediaPeriod {

    private val ioDispatchers = dispatchers
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private var prepareError: IOException? = null
    private var prepared = false
    private var bridge: FfmpegStreamBridge? = null
    private var sessionHandle: Long = 0L
    private var trackFormat: Format? = null
    private var trackGroupArray: TrackGroupArray = TrackGroupArray.EMPTY
    private var sampleStream: FfmpegSampleStream? = null
    private var durationUs: Long = C.TIME_UNSET

    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        val callerHandler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        val uri = mediaItem.localConfiguration?.uri
        if (uri == null) {
            prepareError = IOException("Missing audio URI for FFmpeg decoder")
            callback.onPrepared(this)
            return
        }
        scope.launch {
            val streamBridge = FfmpegStreamBridge(dataSource, uri)
            val result = FfmpegNativeBridge.openSession(streamBridge, preferFloatPcm)
            if (result.handle == 0L) {
                streamBridge.close()
                prepareError = IOException(result.errorMessage.ifBlank { "Unsupported audio codec or corrupted file" })
                prepared = true
                callerHandler.post { callback.onPrepared(this@FfmpegMediaPeriod) }
                return@launch
            }

            bridge = streamBridge
            sessionHandle = result.handle
            durationUs = if (result.durationMs > 0L) result.durationMs * 1000L else C.TIME_UNSET
            val encoding = if (result.isFloatPcm) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
            val fmt = Format.Builder()
                .setId("ffmpeg-audio-0")
                .setSampleMimeType(MIME_YAAZH_FFMPEG_PCM)
                .setCodecs(result.codecName)
                .setChannelCount(result.channelCount)
                .setSampleRate(result.sampleRateHz)
                .setPcmEncoding(encoding)
                .setAverageBitrate(result.bitrateKbps * 1000)
                .build()
            trackFormat = fmt
            trackGroupArray = TrackGroupArray(androidx.media3.common.TrackGroup(fmt))
            prepared = true
            if (positionUs > 0L) {
                FfmpegNativeBridge.seek(sessionHandle, positionUs / 1000L)
            }
            callerHandler.post {
                if (durationUs != C.TIME_UNSET) {
                    onTimelineDurationKnown(durationUs)
                }
                callback.onPrepared(this@FfmpegMediaPeriod)
            }
        }
    }

    override fun maybeThrowPrepareError() {
        prepareError?.let { throw it }
    }

    override fun getTrackGroups(): TrackGroupArray = trackGroupArray

    override fun selectTracks(
        selections: Array<out ExoTrackSelection?>,
        mayRetainStreamFlags: BooleanArray,
        streams: Array<out SampleStream?>,
        streamResetFlags: BooleanArray,
        positionUs: Long,
    ): Long {
        @Suppress("UNCHECKED_CAST")
        val outStreams = streams as Array<SampleStream?>
        for (i in selections.indices) {
            if (outStreams[i] != null && (selections[i] == null || !mayRetainStreamFlags[i])) {
                outStreams[i] = null
            }
            if (outStreams[i] == null && selections[i] != null && trackFormat != null) {
                val stream = FfmpegSampleStream(
                    handle = sessionHandle,
                    format = trackFormat!!,
                    initialPositionUs = positionUs,
                )
                sampleStream = stream
                outStreams[i] = stream
                streamResetFlags[i] = true
            }
        }
        return positionUs
    }

    override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) = Unit

    override fun readDiscontinuity(): Long = C.TIME_UNSET

    override fun seekToUs(positionUs: Long): Long {
        val clampedUs = positionUs.coerceAtLeast(0L)
        if (sessionHandle != 0L) {
            FfmpegNativeBridge.seek(sessionHandle, clampedUs / 1000L)
            sampleStream?.resetPosition(clampedUs)
        }
        return clampedUs
    }

    override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long =
        positionUs.coerceAtLeast(0L)

    override fun getBufferedPositionUs(): Long = if (prepared) C.TIME_END_OF_SOURCE else 0L

    override fun getNextLoadPositionUs(): Long = C.TIME_END_OF_SOURCE

    override fun continueLoading(loadingInfo: LoadingInfo): Boolean = false

    override fun isLoading(): Boolean = false

    override fun reevaluateBuffer(positionUs: Long) = Unit

    fun release() {
        scope.cancel()
        val handleToClose = sessionHandle
        val bridgeToClose = bridge
        sessionHandle = 0L
        bridge = null
        if (handleToClose != 0L || bridgeToClose != null) {
            CoroutineScope(SupervisorJob() + ioDispatchers.io).launch {
                if (handleToClose != 0L) {
                    FfmpegNativeBridge.closeSession(handleToClose)
                }
                bridgeToClose?.close()
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class FfmpegSampleStream(
    private val handle: Long,
    private val format: Format,
    initialPositionUs: Long,
) : SampleStream {

    private val bytesPerSecond: Long =
        format.sampleRate.toLong() *
            format.channelCount.toLong() *
            if (format.pcmEncoding == C.ENCODING_PCM_FLOAT) 4L else 2L

    private val chunkSize = 16 * 1024
    private val directBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(chunkSize).order(ByteOrder.nativeOrder())

    private var formatSent = false
    private var ended = false
    private var currentPositionUs = initialPositionUs.coerceAtLeast(0L)
    private var readError: IOException? = null

    fun resetPosition(positionUs: Long) {
        currentPositionUs = positionUs.coerceAtLeast(0L)
        ended = false
        readError = null
    }

    override fun isReady(): Boolean = true

    override fun maybeThrowError() {
        readError?.let { throw it }
    }

    override fun readData(
        formatHolder: FormatHolder,
        buffer: DecoderInputBuffer,
        readFlags: Int,
    ): Int {
        if (!formatSent || (readFlags and SampleStream.FLAG_REQUIRE_FORMAT) != 0) {
            formatHolder.format = format
            formatSent = true
            return C.RESULT_FORMAT_READ
        }
        if (readError != null) {
            return C.RESULT_NOTHING_READ
        }
        if (ended) {
            buffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
            return C.RESULT_BUFFER_READ
        }
        if ((readFlags and SampleStream.FLAG_PEEK) != 0) {
            return C.RESULT_NOTHING_READ
        }

        directBuffer.clear()
        val bytesRead = FfmpegNativeBridge.readPcm(handle, directBuffer, chunkSize)
        if (bytesRead == -1) {
            ended = true
            buffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
            return C.RESULT_BUFFER_READ
        }
        if (bytesRead < -1) {
            readError = IOException("Corrupted or unreadable audio stream in FFmpeg decoder (code $bytesRead)")
            return C.RESULT_NOTHING_READ
        }
        if (bytesRead == 0) {
            return C.RESULT_NOTHING_READ
        }

        directBuffer.limit(bytesRead)
        buffer.ensureSpaceForWrite(bytesRead)
        buffer.data?.put(directBuffer)
        buffer.timeUs = currentPositionUs
        buffer.addFlag(C.BUFFER_FLAG_KEY_FRAME)

        if (bytesPerSecond > 0) {
            currentPositionUs += (bytesRead * 1_000_000L) / bytesPerSecond
        }
        return C.RESULT_BUFFER_READ
    }

    override fun skipData(positionUs: Long): Int = 0
}
