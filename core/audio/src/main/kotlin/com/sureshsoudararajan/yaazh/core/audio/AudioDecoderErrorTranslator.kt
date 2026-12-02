package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.PlaybackException
import com.sureshsoudararajan.yaazh.core.model.AudioFormat

/**
 * Translates low-level Media3 and FFmpeg decoder/IO exceptions into clear user-facing diagnostics.
 */
object AudioDecoderErrorTranslator {
    fun translate(error: PlaybackException, format: AudioFormat? = null): String {
        val rootMsg = generateSequence(error as Throwable) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" | ")
        return translateCode(
            errorCode = error.errorCode,
            errorCodeName = error.errorCodeName,
            rootCauseMessage = rootMsg,
            localizedMessage = error.localizedMessage,
            format = format,
        )
    }

    fun translateCode(
        errorCode: Int,
        errorCodeName: String,
        rootCauseMessage: String?,
        localizedMessage: String? = null,
        format: AudioFormat? = null,
    ): String {
        val rootMsg = rootCauseMessage.orEmpty().lowercase()
        val formatLabel = format?.takeIf { it != AudioFormat.UNKNOWN }?.displayName ?: "this audio file"

        return when {
            errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
                "enoent" in rootMsg || "no such file" in rootMsg ->
                "Audio file could not be found. It may have been moved or deleted."

            errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION ||
                "permission" in rootMsg || "eacces" in rootMsg ->
                "Permission denied while accessing $formatLabel. Re-grant folder or media access."

            errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                "unsupported" in rootMsg ->
                "No compatible decoder available for $formatLabel on this device."

            errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                "corrupted" in rootMsg || "malformed" in rootMsg ->
                "Failed to decode $formatLabel: the file appears corrupted or incomplete."

            else -> localizedMessage ?: "Playback error ($errorCodeName) for $formatLabel"
        }
    }
}
