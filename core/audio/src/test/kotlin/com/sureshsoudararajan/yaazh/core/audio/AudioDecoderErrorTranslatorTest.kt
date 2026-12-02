package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.PlaybackException
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDecoderErrorTranslatorTest {
    @Test
    fun `translates unsupported format and corrupted stream errors clearly`() {
        val msg1 = AudioDecoderErrorTranslator.translateCode(
            errorCode = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            errorCodeName = "ERROR_CODE_DECODING_FORMAT_UNSUPPORTED",
            rootCauseMessage = "decoder error",
            format = AudioFormat.APE,
        )
        assertTrue(msg1.contains("Monkey's Audio", ignoreCase = true))

        val msg2 = AudioDecoderErrorTranslator.translateCode(
            errorCode = PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            errorCodeName = "ERROR_CODE_PARSING_CONTAINER_MALFORMED",
            rootCauseMessage = "bad header",
            format = AudioFormat.FLAC,
        )
        assertTrue(msg2.contains("corrupted", ignoreCase = true))

        val msg3 = AudioDecoderErrorTranslator.translateCode(
            errorCode = PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            errorCodeName = "ERROR_CODE_IO_NO_PERMISSION",
            rootCauseMessage = "EACCES",
            format = AudioFormat.WAV,
        )
        assertTrue(msg3.contains("Permission denied", ignoreCase = true))
    }
}
