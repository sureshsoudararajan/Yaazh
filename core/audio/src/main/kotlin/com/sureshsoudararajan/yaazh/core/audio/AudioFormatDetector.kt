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
        // Only fall back to MP3 for bare/truncated ID3 headers once no container or hint matched.
        if (headerBytes != null && headerBytes.size >= 3 && headerBytes.matchesAscii(0, "ID3")) {
            return AudioFormat.MP3
        }
        return AudioFormat.UNKNOWN
    }

    fun detectFromStream(
        inputStream: InputStream,
        mimeType: String? = null,
        fileNameOrPath: String? = null,
    ): AudioFormat {
        val initial = readUpTo(inputStream, 128)
        if (initial.size >= 10 && initial.matchesAscii(0, "ID3")) {
            val payloadOffset = id3v2PayloadOffset(initial)
            if (payloadOffset in 10 until initial.size) {
                val slice = initial.copyOfRange(payloadOffset, initial.size)
                detectFromMagicBytes(slice, allowId3Skip = false)?.let { return it }
            } else if (payloadOffset in initial.size..MAX_ID3_STREAM_SKIP_BYTES) {
                val toSkip = (payloadOffset - initial.size).toLong()
                if (skipAtMost(inputStream, toSkip) == toSkip) {
                    val afterId3 = readUpTo(inputStream, 128)
                    detectFromMagicBytes(afterId3, allowId3Skip = false)?.let { return it }
                }
            }
        }
        return detect(initial.takeIf { it.isNotEmpty() }, mimeType, fileNameOrPath)
    }

    internal fun detectFromMagicBytes(bytes: ByteArray, allowId3Skip: Boolean = true): AudioFormat? {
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
            if (allowId3Skip && bytes.size >= 10) {
                val payloadStart = id3v2PayloadOffset(bytes)
                if (payloadStart in 10 until bytes.size) {
                    val inner = bytes.copyOfRange(payloadStart, bytes.size)
                    detectFromMagicBytes(inner, allowId3Skip = false)?.let { return it }
                }
            }
            return null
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

    private fun id3v2PayloadOffset(bytes: ByteArray): Int {
        if (bytes.size < 10) return -1
        val b6 = bytes[6].toInt()
        val b7 = bytes[7].toInt()
        val b8 = bytes[8].toInt()
        val b9 = bytes[9].toInt()
        if ((b6 or b7 or b8 or b9) and 0x80 != 0) return -1
        val tagSize = ((b6 and 0x7F) shl 21) or
            ((b7 and 0x7F) shl 14) or
            ((b8 and 0x7F) shl 7) or
            (b9 and 0x7F)
        val hasFooter = (bytes[5].toInt() and 0x10) != 0
        return 10 + tagSize + if (hasFooter) 10 else 0
    }

    private fun readUpTo(inputStream: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val n = inputStream.read(buf, total, maxBytes - total)
            if (n <= 0) break
            total += n
        }
        return if (total == buf.size) buf else buf.copyOf(total)
    }

    private fun skipAtMost(inputStream: InputStream, bytes: Long): Long {
        var remaining = bytes
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val skipped = inputStream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val n = inputStream.read(scratch, 0, minOf(remaining, scratch.size.toLong()).toInt())
                if (n <= 0) break
                remaining -= n
            }
        }
        return bytes - remaining
    }

    private const val MAX_ID3_STREAM_SKIP_BYTES = 16 * 1024 * 1024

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
