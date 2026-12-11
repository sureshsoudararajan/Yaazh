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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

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
private class PcmChunk(
    val generation: Long,
    val data: ByteArray,
    val size: Int,
    val timeUs: Long,
    val isEndOfStream: Boolean = false,
    val error: IOException? = null,
)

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
    @Volatile
    private var callerHandler: Handler? = null
    @Volatile
    private var periodCallback: MediaPeriod.Callback? = null
    @Volatile
    private var prepareError: IOException? = null
    @Volatile
    private var prepared = false
    @Volatile
    private var bridge: FfmpegStreamBridge? = null
    @Volatile
    private var sessionHandle: Long = 0L
    @Volatile
    private var trackFormat: Format? = null
    @Volatile
    private var trackGroupArray: TrackGroupArray = TrackGroupArray.EMPTY
    @Volatile
    private var sampleStream: FfmpegSampleStream? = null
    @Volatile
    private var durationUs: Long = C.TIME_UNSET
    @Volatile
    private var bytesPerSecond: Long = 0L

    private val queueLock = Any()
    private val nativeSessionLock = Any()
    private val chunkQueue = ArrayDeque<PcmChunk>()
    private val wakeProducer = Channel<Unit>(Channel.CONFLATED)
    private var requestedGeneration: Long = 0L
    private var requestedSeekUs: Long = 0L
    private var bufferedUpToUs: Long = 0L
    @Volatile
    private var producerEofOrError: Boolean = false
    @Volatile
    private var released: Boolean = false
    @Volatile
    private var producerJob: Job? = null

    override fun prepare(callback: MediaPeriod.Callback, positionUs: Long) {
        val handler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        callerHandler = handler
        periodCallback = callback
        val uri = mediaItem.localConfiguration?.uri
        if (uri == null) {
            prepareError = IOException("Missing audio URI for FFmpeg decoder")
            callback.onPrepared(this)
            return
        }
        scope.launch {
            if (released) return@launch
            val streamBridge = FfmpegStreamBridge(dataSource, uri)
            val result = FfmpegNativeBridge.openSession(streamBridge, preferFloatPcm)
            if (released) {
                if (result.handle != 0L) {
                    FfmpegNativeBridge.closeSession(result.handle)
                }
                streamBridge.close()
                return@launch
            }
            if (result.handle == 0L) {
                streamBridge.close()
                prepareError = IOException(result.errorMessage.ifBlank { "Unsupported audio codec or corrupted file" })
                prepared = true
                handler.post {
                    if (!released) callback.onPrepared(this@FfmpegMediaPeriod)
                }
                return@launch
            }

            synchronized(nativeSessionLock) {
                if (released) {
                    FfmpegNativeBridge.closeSession(result.handle)
                    streamBridge.close()
                    return@launch
                }
                bridge = streamBridge
                sessionHandle = result.handle
            }
            durationUs = if (result.durationMs > 0L) result.durationMs * 1000L else C.TIME_UNSET
            val encoding = if (result.isFloatPcm) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT
            bytesPerSecond = result.sampleRateHz.toLong() *
                result.channelCount.toLong() *
                if (result.isFloatPcm) 4L else 2L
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
            val initialUs = positionUs.coerceAtLeast(0L)
            if (initialUs > 0L) {
                synchronized(nativeSessionLock) {
                    if (!released && sessionHandle != 0L) {
                        FfmpegNativeBridge.seek(sessionHandle, initialUs / 1000L)
                    }
                }
            }
            synchronized(queueLock) {
                requestedSeekUs = initialUs
                bufferedUpToUs = initialUs
            }
            prepared = true
            startProducerLoop(initialUs)
            handler.post {
                if (released) return@post
                if (durationUs != C.TIME_UNSET) {
                    onTimelineDurationKnown(durationUs)
                }
                callback.onPrepared(this@FfmpegMediaPeriod)
            }
        }
    }

    private fun startProducerLoop(startPositionUs: Long) {
        producerJob?.cancel()
        producerJob = scope.launch {
            val directBuffer = ByteBuffer.allocateDirect(CHUNK_SIZE).order(ByteOrder.nativeOrder())
            var localGen = 0L
            var localPosUs = startPositionUs
            var localEof = false
            var localHasError = false

            while (isActive && !released) {
                var pendingSeekTargetUs: Long? = null
                var shouldWait = false
                synchronized(queueLock) {
                    if (requestedGeneration != localGen) {
                        localGen = requestedGeneration
                        localPosUs = requestedSeekUs
                        localEof = false
                        localHasError = false
                        producerEofOrError = false
                        chunkQueue.clear()
                        pendingSeekTargetUs = localPosUs
                    } else if (localEof || localHasError || chunkQueue.size >= MAX_BUFFERED_CHUNKS) {
                        shouldWait = true
                    }
                }

                if (pendingSeekTargetUs != null) {
                    synchronized(nativeSessionLock) {
                        if (!released && sessionHandle != 0L) {
                            FfmpegNativeBridge.seek(sessionHandle, pendingSeekTargetUs!! / 1000L)
                        }
                    }
                    continue
                }
                if (shouldWait) {
                    if (wakeProducer.receiveCatching().isClosed) break
                    continue
                }

                directBuffer.clear()
                val bytesRead = synchronized(nativeSessionLock) {
                    if (released || sessionHandle == 0L) -1
                    else FfmpegNativeBridge.readPcm(sessionHandle, directBuffer, CHUNK_SIZE)
                }
                if (!isActive || released) break

                val shouldNotifyContinue: Boolean
                synchronized(queueLock) {
                    if (requestedGeneration != localGen) {
                        // Discard chunk read prior to an async seek request.
                        shouldNotifyContinue = false
                    } else {
                        val wasEmpty = chunkQueue.isEmpty()
                        when {
                            bytesRead == -1 -> {
                                localEof = true
                                producerEofOrError = true
                                chunkQueue.addLast(
                                    PcmChunk(
                                        generation = localGen,
                                        data = EMPTY_BYTES,
                                        size = 0,
                                        timeUs = localPosUs,
                                        isEndOfStream = true,
                                    ),
                                )
                                shouldNotifyContinue = wasEmpty
                            }
                            bytesRead < -1 -> {
                                localHasError = true
                                producerEofOrError = true
                                chunkQueue.addLast(
                                    PcmChunk(
                                        generation = localGen,
                                        data = EMPTY_BYTES,
                                        size = 0,
                                        timeUs = localPosUs,
                                        error = IOException("Corrupted or unreadable audio stream in FFmpeg decoder (code $bytesRead)"),
                                    ),
                                )
                                shouldNotifyContinue = wasEmpty
                            }
                            bytesRead > 0 -> {
                                val copy = ByteArray(bytesRead)
                                directBuffer.limit(bytesRead)
                                directBuffer.get(copy)
                                val chunkTimeUs = localPosUs
                                if (bytesPerSecond > 0L) {
                                    localPosUs += (bytesRead * 1_000_000L) / bytesPerSecond
                                }
                                bufferedUpToUs = localPosUs
                                chunkQueue.addLast(
                                    PcmChunk(
                                        generation = localGen,
                                        data = copy,
                                        size = bytesRead,
                                        timeUs = chunkTimeUs,
                                    ),
                                )
                                shouldNotifyContinue = wasEmpty
                            }
                            else -> shouldNotifyContinue = false
                        }
                    }
                }
                if (shouldNotifyContinue) {
                    callerHandler?.post {
                        if (!released) {
                            periodCallback?.onContinueLoadingRequested(this@FfmpegMediaPeriod)
                        }
                    }
                }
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
            val resolvedTrackFormat = trackFormat
            if (outStreams[i] == null && selections[i] != null && resolvedTrackFormat != null) {
                val stream = FfmpegSampleStream(
                    format = resolvedTrackFormat,
                    pollChunk = ::pollNextChunk,
                    hasReadyChunk = ::hasReadyChunk,
                )
                sampleStream = stream
                outStreams[i] = stream
                streamResetFlags[i] = true
            }
        }
        return positionUs
    }

    private fun hasReadyChunk(): Boolean = synchronized(queueLock) {
        chunkQueue.any { it.generation == requestedGeneration }
    }

    private fun pollNextChunk(): PcmChunk? = synchronized(queueLock) {
        while (chunkQueue.isNotEmpty()) {
            val head = chunkQueue.removeFirst()
            if (head.generation == requestedGeneration) {
                wakeProducer.trySend(Unit)
                return head
            }
        }
        wakeProducer.trySend(Unit)
        null
    }

    override fun discardBuffer(positionUs: Long, toKeyframe: Boolean) = Unit

    override fun readDiscontinuity(): Long = C.TIME_UNSET

    override fun seekToUs(positionUs: Long): Long {
        val clampedUs = positionUs.coerceAtLeast(0L)
        if (!released && sessionHandle != 0L) {
            synchronized(queueLock) {
                requestedGeneration++
                requestedSeekUs = clampedUs
                bufferedUpToUs = clampedUs
                producerEofOrError = false
                chunkQueue.clear()
            }
            sampleStream?.resetPosition()
            wakeProducer.trySend(Unit)
        }
        return clampedUs
    }

    override fun getAdjustedSeekPositionUs(positionUs: Long, seekParameters: SeekParameters): Long =
        positionUs.coerceAtLeast(0L)

    override fun getBufferedPositionUs(): Long = synchronized(queueLock) {
        when {
            !prepared -> 0L
            producerEofOrError && chunkQueue.isEmpty() -> C.TIME_END_OF_SOURCE
            else -> bufferedUpToUs
        }
    }

    override fun getNextLoadPositionUs(): Long =
        if (isLoading()) synchronized(queueLock) { bufferedUpToUs } else C.TIME_END_OF_SOURCE

    override fun continueLoading(loadingInfo: LoadingInfo): Boolean {
        if (!prepared || producerEofOrError) return false
        wakeProducer.trySend(Unit)
        return true
    }

    override fun isLoading(): Boolean = prepared && !producerEofOrError

    override fun reevaluateBuffer(positionUs: Long) = Unit

    fun release() {
        released = true
        producerJob?.cancel()
        wakeProducer.close()
        scope.cancel()
        CoroutineScope(SupervisorJob() + ioDispatchers.io).launch {
            synchronized(nativeSessionLock) {
                val handleToClose = sessionHandle
                val bridgeToClose = bridge
                sessionHandle = 0L
                bridge = null
                if (handleToClose != 0L) {
                    FfmpegNativeBridge.closeSession(handleToClose)
                }
                bridgeToClose?.close()
            }
        }
    }

    private companion object {
        const val CHUNK_SIZE = 16 * 1024
        const val MAX_BUFFERED_CHUNKS = 24
        val EMPTY_BYTES = ByteArray(0)
    }
}

@OptIn(UnstableApi::class)
private class FfmpegSampleStream(
    private val format: Format,
    private val pollChunk: () -> PcmChunk?,
    private val hasReadyChunk: () -> Boolean,
) : SampleStream {

    private var formatSent = false
    private var ended = false
    private var readError: IOException? = null

    fun resetPosition() {
        ended = false
        readError = null
    }

    override fun isReady(): Boolean = !formatSent || ended || readError != null || hasReadyChunk()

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

        val chunk = pollChunk() ?: return C.RESULT_NOTHING_READ
        chunk.error?.let { err ->
            readError = err
            return C.RESULT_NOTHING_READ
        }
        if (chunk.isEndOfStream) {
            ended = true
            buffer.addFlag(C.BUFFER_FLAG_END_OF_STREAM)
            return C.RESULT_BUFFER_READ
        }

        buffer.ensureSpaceForWrite(chunk.size)
        buffer.data?.put(chunk.data, 0, chunk.size)
        buffer.timeUs = chunk.timeUs
        buffer.addFlag(C.BUFFER_FLAG_KEY_FRAME)
        return C.RESULT_BUFFER_READ
    }

    override fun skipData(positionUs: Long): Int = 0
}
