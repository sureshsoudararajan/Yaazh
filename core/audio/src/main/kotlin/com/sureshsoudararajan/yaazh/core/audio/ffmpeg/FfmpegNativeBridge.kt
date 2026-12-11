package com.sureshsoudararajan.yaazh.core.audio.ffmpeg

import android.net.Uri
import androidx.annotation.Keep
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.Closeable
import java.nio.ByteBuffer

private const val AVSEEK_SIZE = 0x10000
private const val AVSEEK_FORCE = 0x20000
private const val SEEK_SET = 0
private const val SEEK_CUR = 1
private const val SEEK_END = 2

@Keep
data class FfmpegOpenResult(
    val handle: Long,
    val sampleRateHz: Int,
    val channelCount: Int,
    val bitsPerSample: Int,
    val durationMs: Long,
    val bitrateKbps: Int,
    val codecName: String,
    val isFloatPcm: Boolean,
    val errorMessage: String,
)

@Keep
data class FfmpegProbeInfo(
    val codecName: String,
    val sampleRateHz: Int,
    val bitsPerSample: Int,
    val channelCount: Int,
    val bitrateKbps: Int,
    val durationMs: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val genre: String,
    val date: String,
    val track: String,
    val disc: String,
    val composer: String,
    val lyrics: String,
    val replayGainTrackGain: String,
    val artworkBytes: ByteArray?,
)

/**
 * Random-access bridge invoked by FFmpeg's custom AVIOContext over any Media3 DataSource
 * (file://, content:// MediaStore/SAF, asset://, etc.).
 */
@Keep
@OptIn(UnstableApi::class)
class FfmpegStreamBridge(
    private val dataSource: DataSource,
    private val uri: Uri,
) : Closeable {
    private var position: Long = 0L
    private var totalLength: Long = C.LENGTH_UNSET.toLong()
    private var opened = false

    fun ensureOpen(): Boolean {
        if (opened) return true
        return runCatching {
            val len = dataSource.open(DataSpec(uri, position, C.LENGTH_UNSET.toLong()))
            if (len != C.LENGTH_UNSET.toLong()) {
                totalLength = position + len
            }
            opened = true
            true
        }.getOrDefault(false)
    }

    @Keep
    fun readBytes(outBuffer: ByteArray, length: Int): Int {
        if (!ensureOpen()) return -2
        val toRead = length.coerceIn(0, outBuffer.size)
        if (toRead == 0) return 0
        return try {
            val read = dataSource.read(outBuffer, 0, toRead)
            if (read > 0) {
                position += read
                read
            } else {
                -1
            }
        } catch (_: Throwable) {
            -2
        }
    }

    @Keep
    fun seekTo(offset: Long, whence: Int): Long {
        if (!ensureOpen()) return -1L
        if ((whence and AVSEEK_SIZE) != 0) {
            return totalLength
        }
        val target = resolveFfmpegSeekTarget(offset, whence, position, totalLength)
        if (target < 0L) return -1L
        if (target == position) return position

        return runCatching {
            dataSource.close()
            opened = false
            position = target
            val remaining = dataSource.open(DataSpec(uri, position, C.LENGTH_UNSET.toLong()))
            if (totalLength <= 0L && remaining != C.LENGTH_UNSET.toLong()) {
                totalLength = position + remaining
            }
            opened = true
            position
        }.getOrDefault(-1L)
    }

    override fun close() {
        if (opened) {
            runCatching { dataSource.close() }
            opened = false
        }
    }
}

internal fun resolveFfmpegSeekTarget(
    offset: Long,
    whence: Int,
    position: Long,
    totalLength: Long,
): Long {
    val baseWhence = whence and AVSEEK_FORCE.inv()
    val target = when (baseWhence) {
        SEEK_SET -> offset
        SEEK_CUR -> position + offset
        SEEK_END -> if (totalLength > 0) totalLength + offset else return -1L
        else -> return -1L
    }
    if (target < 0L) return -1L
    if (totalLength > 0L && target > totalLength) return -1L
    return target
}

object FfmpegNativeBridge {
    val isLibraryLoaded: Boolean by lazy {
        runCatching {
            System.loadLibrary("avutil")
            System.loadLibrary("swresample")
            System.loadLibrary("avcodec")
            System.loadLibrary("avformat")
            System.loadLibrary("yaazh_ffmpeg")
            nativeIsFfmpegCompiled()
        }.getOrDefault(false)
    }

    fun getVersion(): String =
        if (isLibraryLoaded) runCatching { nativeGetVersion() }.getOrDefault("unavailable") else "unavailable"

    fun getSupportedDecoders(): List<String> =
        if (isLibraryLoaded) runCatching { nativeGetSupportedDecoders().toList() }.getOrDefault(emptyList()) else emptyList()

    fun openSession(bridge: FfmpegStreamBridge, preferFloatPcm: Boolean): FfmpegOpenResult {
        if (!isLibraryLoaded) {
            return FfmpegOpenResult(0L, 0, 0, 0, 0L, 0, "", false, "FFmpeg native library not loaded")
        }
        return nativeOpenSession(bridge, preferFloatPcm)
    }

    fun readPcm(handle: Long, directBuffer: ByteBuffer, maxBytes: Int): Int {
        if (!isLibraryLoaded || handle == 0L) return -2
        return nativeReadPcm(handle, directBuffer, maxBytes)
    }

    fun seek(handle: Long, positionMs: Long): Boolean {
        if (!isLibraryLoaded || handle == 0L) return false
        return nativeSeek(handle, positionMs)
    }

    fun probeMetadata(bridge: FfmpegStreamBridge): FfmpegProbeInfo? {
        if (!isLibraryLoaded) return null
        return runCatching { nativeProbeMetadata(bridge) }.getOrNull()
    }

    fun closeSession(handle: Long) {
        if (isLibraryLoaded && handle != 0L) {
            nativeCloseSession(handle)
        }
    }

    private external fun nativeIsFfmpegCompiled(): Boolean
    private external fun nativeGetVersion(): String
    private external fun nativeGetSupportedDecoders(): Array<String>
    private external fun nativeOpenSession(bridge: FfmpegStreamBridge, preferFloatPcm: Boolean): FfmpegOpenResult
    private external fun nativeReadPcm(handle: Long, directOutBuffer: ByteBuffer, maxBytes: Int): Int
    private external fun nativeSeek(handle: Long, positionMs: Long): Boolean
    private external fun nativeProbeMetadata(bridge: FfmpegStreamBridge): FfmpegProbeInfo?
    private external fun nativeCloseSession(handle: Long)
}
