package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import java.io.InputStream

/**
 * Inspects container magic headers first and falls back to MIME type / file extension
 * so misnamed or extensionless local files are routed to the right decoder.
 */
object AudioFormatDetector {

    fun detect(
        headerBytes: ByteArray?,
        mimeType: String? = null,
        fileNameOrPath: String? = null,
    ): AudioFormat {
        if (headerBytes != null && headerBytes.isNotEmpty()) {
            detectFromMagicBytes(headerBytes)?.let { return it }
        }
        val byMime = AudioFormat.fromMimeType(mimeType)
        if (byMime != AudioFormat.UNKNOWN) return byMime

        if (!fileNameOrPath.isNullOrBlank()) {
            val ext = PathValidator.extractExtension(fileNameOrPath)
            val byExt = AudioFormat.fromExtension(ext)
            if (byExt != AudioFormat.UNKNOWN) return byExt
        }
        return AudioFormat.UNKNOWN
    }

    fun detectFromStream(
        inputStream: InputStream,
        mimeType: String? = null,
        fileNameOrPath: String? = null,
    ): AudioFormat {
        val buffer = ByteArray(128)
        val read = inputStream.read(buffer)
        val slice = if (read > 0) buffer.copyOf(read) else null
        return detect(slice, mimeType, fileNameOrPath)
    }

    internal fun detectFromMagicBytes(bytes: ByteArray): AudioFormat? {
        if (bytes.size >= 4) {
            if (bytes.matchesAscii(0, "fLaC")) return AudioFormat.FLAC
            if (bytes.matchesAscii(0, "MAC ")) return AudioFormat.APE
            if (bytes.matchesAscii(0, "wvpk")) return AudioFormat.WAVPACK
            if (bytes.matchesAscii(0, "TTA1")) return AudioFormat.TTA
            if (bytes.matchesAscii(0, "DSD ")) return AudioFormat.DSF
            if (bytes.matchesAscii(0, "caff")) return AudioFormat.CAF

            if (bytes.matchesAscii(0, "OggS")) {
                return if (bytes.containsAscii("OpusHead")) AudioFormat.OPUS else AudioFormat.OGG
            }

            if (bytes.size >= 12 && bytes.matchesAscii(0, "RIFF") && bytes.matchesAscii(8, "WAVE")) {
                return AudioFormat.WAV
            }

            if (bytes.size >= 12 && bytes.matchesAscii(0, "FORM") &&
                (bytes.matchesAscii(8, "AIFF") || bytes.matchesAscii(8, "AIFC"))
            ) {
                return AudioFormat.AIFF
            }

            if (bytes.size >= 12 && bytes.matchesAscii(0, "FRM8") && bytes.matchesAscii(8, "DSD ")) {
                return AudioFormat.DFF
            }

            // ASF/WMA GUID: 30 26 B2 75 8E 66 CF 11
            if (bytes.size >= 8 &&
                bytes[0] == 0x30.toByte() &&
                bytes[1] == 0x26.toByte() &&
                bytes[2] == 0xB2.toByte() &&
                bytes[3] == 0x75.toByte() &&
                bytes[4] == 0x8E.toByte() &&
                bytes[5] == 0x66.toByte() &&
                bytes[6] == 0xCF.toByte() &&
                bytes[7] == 0x11.toByte()
            ) {
                return AudioFormat.WMA
            }

            // EBML / Matroska (MKA)
            if (bytes[0] == 0x1A.toByte() &&
                bytes[1] == 0x45.toByte() &&
                bytes[2] == 0xDF.toByte() &&
                bytes[3] == 0xA3.toByte()
            ) {
                return AudioFormat.MKA
            }

            // DTS sync word: 7F FE 80 01
            if (bytes[0] == 0x7F.toByte() &&
                bytes[1] == 0xFE.toByte() &&
                bytes[2] == 0x80.toByte() &&
                bytes[3] == 0x01.toByte()
            ) {
                return AudioFormat.DTS
            }

            // MP4 / M4A / ALAC ISO BMFF ftyp box
            if (bytes.size >= 8 && bytes.matchesAscii(4, "ftyp")) {
                return if (bytes.containsAscii("alac")) AudioFormat.ALAC else AudioFormat.M4A
            }
        }

        if (bytes.size >= 5 && bytes.matchesAscii(0, "#!AMR")) {
            return AudioFormat.AMR
        }

        if (bytes.size >= 3 && bytes.matchesAscii(0, "ID3")) {
            return AudioFormat.MP3
        }

        // AC-3 / E-AC-3 sync word 0x0B 0x77
        if (bytes.size >= 6 && bytes[0] == 0x0B.toByte() && bytes[1] == 0x77.toByte()) {
            val bsid = (bytes[5].toInt() and 0xF8) ushr 3
            return if (bsid > 10) AudioFormat.EAC3 else AudioFormat.AC3
        }

        // ADTS AAC vs MP3 frame sync (check ADTS layer == 00 first)
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFF && (b1 and 0xF0) == 0xF0) {
                val layer = (b1 ushr 1) and 0x03
                return if (layer == 0) AudioFormat.AAC else AudioFormat.MP3
            }
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                return AudioFormat.MP3
            }
        }

        return null
    }

    private fun ByteArray.matchesAscii(offset: Int, ascii: String): Boolean {
        if (offset < 0 || offset + ascii.length > size) return false
        for (i in ascii.indices) {
            if (this[offset + i] != ascii[i].code.toByte()) return false
        }
        return true
    }

    private fun ByteArray.containsAscii(ascii: String): Boolean {
        if (ascii.isEmpty() || size < ascii.length) return false
        for (i in 0..(size - ascii.length)) {
            if (matchesAscii(i, ascii)) return true
        }
        return false
    }
}
