package com.sureshsoudararajan.yaazh.data.lyrics

import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import java.io.EOFException
import java.io.InputStream
import java.nio.charset.Charset
import java.util.Locale

/**
 * Pure Kotlin embedded lyrics tag reader supporting:
 * - MP3 ID3v2 (v2.2 / v2.3 / v2.4): USLT (unsynced) and SYLT (synced -> [mm:ss.xx] LRC)
 * - FLAC / OGG / Opus Vorbis Comments: SYNCEDLYRICS, LYRICS, UNSYNCEDLYRICS
 * - MP4 / M4A atoms: moov -> udta -> meta -> ilst -> ©lyr
 */
object EmbeddedLyricsReader {

    private const val MAX_TAG_READ_BYTES = 2 * 1024 * 1024
    private const val MAX_MP4_META_BYTES = 4 * 1024 * 1024
    private val KNOWN_MP4_TOP_LEVEL_ATOMS = setOf(
        "ftyp", "mdat", "moov", "free", "skip", "wide", "pdin", "uuid", "meta", "moof",
    )

    fun readEmbeddedLyrics(
        streamProvider: () -> InputStream?,
        formatHint: AudioFormat = AudioFormat.UNKNOWN,
        fileNameHint: String = "",
    ): String? = runCatching {
        val ext = fileNameHint.substringAfterLast('.', "").lowercase(Locale.ROOT)
        streamProvider()?.use { raw ->
            val header = readUpTo(raw, 16)
            if (header.isEmpty()) return@use null

            val isId3 = header.size >= 3 && header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()
            val isFlac = header.size >= 4 && header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() && header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
            val isOgg = header.size >= 4 && header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() && header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte()
            val isMp4 = (header.size >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() && header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()) ||
                formatHint == AudioFormat.M4A || formatHint == AudioFormat.ALAC || formatHint == AudioFormat.AAC || ext == "m4a" || ext == "mp4"

            when {
                isId3 -> streamProvider()?.use { parseId3v2Lyrics(it) }
                isFlac -> streamProvider()?.use { parseFlacLyrics(it) }
                isOgg -> streamProvider()?.use { parseOggVorbisLyrics(it) }
                isMp4 -> streamProvider()?.use { parseMp4Lyrics(it) }
                formatHint == AudioFormat.MP3 || ext == "mp3" -> streamProvider()?.use { parseId3v2Lyrics(it) }
                else -> null
            }
        }
    }.getOrNull()?.takeIf { it.isNotBlank() }

    internal fun parseId3v2Lyrics(stream: InputStream): String? {
        val hdr = readExactlyOrNull(stream, 10) ?: return null
        if (hdr[0] != 'I'.code.toByte() || hdr[1] != 'D'.code.toByte() || hdr[2] != '3'.code.toByte()) return null
        val majorVersion = hdr[3].toInt() and 0xFF
        if (majorVersion !in 2..4) return null
        val flags = hdr[5].toInt() and 0xFF
        val tagSize = decodeSynchsafe(hdr, 6).coerceIn(0, MAX_TAG_READ_BYTES)
        if (tagSize <= 0) return null

        val body = readExactlyOrNull(stream, tagSize) ?: return null
        var offset = 0

        // Skip ID3v2.3/v2.4 extended header if present
        if ((flags and 0x40) != 0 && offset + 4 <= body.size) {
            val extSize = if (majorVersion >= 4) decodeSynchsafe(body, offset) else readIntBE(body, offset)
            val advance = if (majorVersion >= 4) extSize else (extSize + 4)
            offset += advance.coerceAtLeast(4)
        }

        var usltFallback: String? = null
        val frameHeaderLen = if (majorVersion == 2) 6 else 10

        while (offset + frameHeaderLen <= body.size) {
            if (body[offset] == 0.toByte()) break
            val frameId: String
            val frameSize: Int
            if (majorVersion == 2) {
                frameId = String(body, offset, 3, Charsets.US_ASCII)
                frameSize = ((body[offset + 3].toInt() and 0xFF) shl 16) or
                    ((body[offset + 4].toInt() and 0xFF) shl 8) or
                    (body[offset + 5].toInt() and 0xFF)
            } else {
                frameId = String(body, offset, 4, Charsets.US_ASCII)
                frameSize = if (majorVersion == 4) decodeSynchsafe(body, offset + 4) else readIntBE(body, offset + 4)
            }
            offset += frameHeaderLen
            if (frameSize <= 0 || offset + frameSize > body.size) break

            val frameData = body.copyOfRange(offset, offset + frameSize)
            when (frameId) {
                "SYLT", "SLT" -> {
                    val sylt = decodeId3SyltFrame(frameData)
                    if (!sylt.isNullOrBlank()) return sylt // Prefer synced SYLT
                }
                "USLT", "ULT" -> {
                    if (usltFallback.isNullOrBlank()) {
                        usltFallback = decodeId3UsltFrame(frameData)
                    }
                }
            }
            offset += frameSize
        }
        return usltFallback
    }

    private fun decodeId3UsltFrame(data: ByteArray): String? {
        if (data.size < 5) return null
        val encodingByte = data[0].toInt() and 0xFF
        val charset = id3Charset(encodingByte)
        val terminatorLen = if (encodingByte == 1 || encodingByte == 2) 2 else 1
        // data[1..3] = language
        val textStart = findNullTerminator(data, start = 4, terminatorLen = terminatorLen) ?: return null
        if (textStart >= data.size) return null
        return decodeId3Text(data, textStart, data.size - textStart, charset)
    }

    private fun decodeId3SyltFrame(data: ByteArray): String? {
        if (data.size < 7) return null
        val encodingByte = data[0].toInt() and 0xFF
        val charset = id3Charset(encodingByte)
        val terminatorLen = if (encodingByte == 1 || encodingByte == 2) 2 else 1
        val timestampFormat = data[4].toInt() and 0xFF
        // data[5] = contentType; descriptor starts at 6
        var pos = findNullTerminator(data, start = 6, terminatorLen = terminatorLen) ?: return null
        val sb = StringBuilder()
        while (pos < data.size) {
            val nextNull = findNullTerminatorRaw(data, pos, terminatorLen) ?: break
            val syllableText = decodeId3Text(data, pos, nextNull - pos, charset)
            val tsPos = nextNull + terminatorLen
            if (tsPos + 4 > data.size) break
            val rawTs = readIntBE(data, tsPos).toLong() and 0xFFFFFFFFL
            val tsMs = if (timestampFormat == 2) rawTs else rawTs * 24L
            val mm = tsMs / 60_000L
            val ss = (tsMs % 60_000L) / 1000L
            val cs = (tsMs % 1000L) / 10L
            val cleanLine = syllableText.replace("\r", "").replace("\n", " ").trim()
            sb.append(String.format(Locale.US, "[%02d:%02d.%02d]%s\n", mm, ss, cs, cleanLine))
            pos = tsPos + 4
        }
        return sb.toString().trim().takeIf { it.isNotBlank() }
    }

    internal fun parseFlacLyrics(stream: InputStream): String? {
        val magic = readExactlyOrNull(stream, 4) ?: return null
        if (String(magic, Charsets.US_ASCII) != "fLaC") return null

        while (true) {
            val blockHdr = readExactlyOrNull(stream, 4) ?: return null
            val b0 = blockHdr[0].toInt() and 0xFF
            val isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val length = ((blockHdr[1].toInt() and 0xFF) shl 16) or
                ((blockHdr[2].toInt() and 0xFF) shl 8) or
                (blockHdr[3].toInt() and 0xFF)

            if (blockType == 4 && length in 8..MAX_TAG_READ_BYTES) {
                val commentBytes = readExactlyOrNull(stream, length) ?: return null
                parseVorbisComments(commentBytes)?.let { return it }
            } else {
                skipFully(stream, length.toLong())
            }
            if (isLast) break
        }
        return null
    }

    internal fun parseOggVorbisLyrics(stream: InputStream): String? {
        // Scan initial comment packets (bounded to 512 KB for low memory usage)
        val buf = readUpTo(stream, 512 * 1024)
        if (buf.isEmpty()) return null
        val opusMarker = "OpusTags".toByteArray(Charsets.US_ASCII)
        val vorbisMarker = byteArrayOf(0x03) + "vorbis".toByteArray(Charsets.US_ASCII)

        val opusIdx = indexOfBytes(buf, opusMarker)
        if (opusIdx >= 0) {
            val start = opusIdx + opusMarker.size
            if (start < buf.size) {
                parseVorbisComments(buf.copyOfRange(start, buf.size))?.let { return it }
            }
        }
        val vorbisIdx = indexOfBytes(buf, vorbisMarker)
        if (vorbisIdx >= 0) {
            val start = vorbisIdx + vorbisMarker.size
            if (start < buf.size) {
                parseVorbisComments(buf.copyOfRange(start, buf.size))?.let { return it }
            }
        }
        return null
    }

    internal fun parseMp4Lyrics(stream: InputStream): String? {
        val firstHdr = readUpTo(stream, 8)
        if (firstHdr.size < 8) return null
        val firstType = String(firstHdr, 4, 4, Charsets.US_ASCII)
        if (firstType !in KNOWN_MP4_TOP_LEVEL_ATOMS) {
            // Bare atom fragment fallback (e.g., direct ilst/©lyr buffer in tests)
            val rest = readUpTo(stream, MAX_MP4_META_BYTES - firstHdr.size)
            return scanMp4BytesForLyrics(firstHdr + rest)
        }
        return walkMp4BoxesForLyrics(
            stream = stream,
            initialHdr = firstHdr,
            maxScopeBytes = Long.MAX_VALUE,
            depth = 0,
        )
    }

    private fun walkMp4BoxesForLyrics(
        stream: InputStream,
        initialHdr: ByteArray?,
        maxScopeBytes: Long,
        depth: Int,
    ): String? {
        var consumed = 0L
        var nextHdr = initialHdr
        while (consumed < maxScopeBytes) {
            val hdr = nextHdr ?: readExactlyOrNull(stream, 8) ?: break
            nextHdr = null
            if (hdr.size < 8) break
            var headerBytes = 8L
            val size32 = readIntBE(hdr, 0).toLong() and 0xFFFFFFFFL
            val type = String(hdr, 4, 4, Charsets.US_ASCII)
            val payloadSize: Long = when {
                size32 == 1L -> {
                    val ext = readExactlyOrNull(stream, 8) ?: break
                    headerBytes = 16L
                    val size64 = readLongBE(ext, 0)
                    if (size64 < 16L) break
                    size64 - 16L
                }
                size32 == 0L -> {
                    if (maxScopeBytes == Long.MAX_VALUE) -1L else (maxScopeBytes - consumed - headerBytes).coerceAtLeast(0L)
                }
                size32 < 8L -> break
                else -> size32 - 8L
            }
            consumed += headerBytes
            val boundedPayload = if (payloadSize < 0L) {
                -1L
            } else {
                minOf(payloadSize, (maxScopeBytes - consumed).coerceAtLeast(0L))
            }

            when (type) {
                "moov" -> {
                    if (depth < 2) {
                        val scope = if (boundedPayload < 0L) Long.MAX_VALUE else boundedPayload
                        walkMp4BoxesForLyrics(stream, null, scope, depth + 1)?.let { return it }
                        if (boundedPayload < 0L) break
                    } else if (boundedPayload > 0L) {
                        try {
                            skipFully(stream, boundedPayload)
                        } catch (_: EOFException) {
                            break
                        }
                    }
                }
                "udta", "meta", "ilst" -> {
                    val limit = if (boundedPayload in 0..MAX_MP4_META_BYTES.toLong()) {
                        boundedPayload.toInt()
                    } else {
                        MAX_MP4_META_BYTES
                    }
                    val bytes = readUpTo(stream, limit)
                    scanMp4BytesForLyrics(bytes)?.let { return it }
                    val leftover = if (boundedPayload > bytes.size) boundedPayload - bytes.size else 0L
                    if (leftover > 0L) {
                        try {
                            skipFully(stream, leftover)
                        } catch (_: EOFException) {
                            break
                        }
                    }
                    if (boundedPayload < 0L) break
                }
                else -> {
                    if (boundedPayload < 0L) break
                    if (boundedPayload > 0L) {
                        try {
                            skipFully(stream, boundedPayload)
                        } catch (_: EOFException) {
                            break
                        }
                    }
                }
            }
            if (boundedPayload < 0L) break
            consumed += boundedPayload
        }
        return null
    }

    private fun scanMp4BytesForLyrics(bytes: ByteArray): String? {
        if (bytes.size < 16) return null
        val marker = byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte())
        var searchFrom = 0
        while (searchFrom < bytes.size - 16) {
            val idx = indexOfBytes(bytes, marker, searchFrom)
            if (idx < 4) break
            val boxSize = readIntBE(bytes, idx - 4)
            if (boxSize in 16..bytes.size - (idx - 4)) {
                val end = (idx - 4) + boxSize
                val dataMarker = "data".toByteArray(Charsets.US_ASCII)
                val dataIdx = indexOfBytes(bytes, dataMarker, idx + 4, end)
                if (dataIdx >= 4) {
                    val dataSize = readIntBE(bytes, dataIdx - 4)
                    val payloadStart = dataIdx + 12 // 4("data") + 4(type) + 4(locale)
                    val payloadEnd = minOf(end, (dataIdx - 4) + dataSize)
                    if (payloadStart < payloadEnd) {
                        val text = String(bytes, payloadStart, payloadEnd - payloadStart, Charsets.UTF_8).trim()
                        if (text.isNotEmpty()) return text
                    }
                }
            }
            searchFrom = idx + 4
        }
        return null
    }

    private fun parseVorbisComments(bytes: ByteArray): String? {
        if (bytes.size < 8) return null
        var pos = 0
        val vendorLen = readIntLE(bytes, pos)
        pos += 4
        if (vendorLen < 0 || pos + vendorLen + 4 > bytes.size) return null
        pos += vendorLen
        val count = readIntLE(bytes, pos).coerceIn(0, 4096)
        pos += 4

        var fallback: String? = null
        for (i in 0 until count) {
            if (pos + 4 > bytes.size) break
            val len = readIntLE(bytes, pos)
            pos += 4
            if (len < 0 || pos + len > bytes.size) break
            val comment = String(bytes, pos, len, Charsets.UTF_8)
            pos += len
            val eqIdx = comment.indexOf('=')
            if (eqIdx > 0) {
                val key = comment.substring(0, eqIdx).uppercase(Locale.ROOT)
                val value = comment.substring(eqIdx + 1).trim()
                if (value.isNotEmpty()) {
                    when (key) {
                        "SYNCEDLYRICS" -> return value
                        "LYRICS" -> if (value.contains('[')) return value else if (fallback == null) fallback = value
                        "UNSYNCEDLYRICS" -> if (fallback == null) fallback = value
                    }
                }
            }
        }
        return fallback
    }

    private fun id3Charset(code: Int): Charset = when (code) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    private fun decodeId3Text(data: ByteArray, offset: Int, len: Int, charset: Charset): String {
        if (len <= 0) return ""
        return String(data, offset, len, charset)
            .removePrefix("\uFEFF")
            .trimEnd('\u0000')
            .trim()
    }

    private fun findNullTerminator(data: ByteArray, start: Int, terminatorLen: Int): Int? {
        val rawIdx = findNullTerminatorRaw(data, start, terminatorLen) ?: return null
        return rawIdx + terminatorLen
    }

    private fun findNullTerminatorRaw(data: ByteArray, start: Int, terminatorLen: Int): Int? {
        var i = start
        if (terminatorLen == 2) {
            while (i + 1 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i
                i += 2
            }
        } else {
            while (i < data.size) {
                if (data[i] == 0.toByte()) return i
                i++
            }
        }
        return null
    }

    private fun decodeSynchsafe(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0x7F) shl 21) or
            ((buf[offset + 1].toInt() and 0x7F) shl 14) or
            ((buf[offset + 2].toInt() and 0x7F) shl 7) or
            (buf[offset + 3].toInt() and 0x7F)

    private fun readIntBE(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)

    private fun readLongBE(buf: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = (v shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return v
    }

    private fun readIntLE(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun indexOfBytes(haystack: ByteArray, needle: ByteArray, from: Int = 0, until: Int = haystack.size): Int {
        val limit = until - needle.size
        if (limit < from) return -1
        for (i in from..limit) {
            var matched = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
        }
        return -1
    }

    private fun readUpTo(stream: InputStream, maxBytes: Int): ByteArray {
        val buf = ByteArray(minOf(maxBytes, 8192))
        val out = java.io.ByteArrayOutputStream()
        var total = 0
        while (total < maxBytes) {
            val toRead = minOf(buf.size, maxBytes - total)
            val n = stream.read(buf, 0, toRead)
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun readExactlyOrNull(stream: InputStream, count: Int): ByteArray? {
        val buf = ByteArray(count)
        var read = 0
        while (read < count) {
            val n = stream.read(buf, read, count - read)
            if (n <= 0) return null
            read += n
        }
        return buf
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var rem = bytes
        val trash = ByteArray(4096)
        while (rem > 0) {
            val skipped = stream.skip(rem)
            if (skipped > 0) {
                rem -= skipped
            } else {
                val n = stream.read(trash, 0, minOf(rem, trash.size.toLong()).toInt())
                if (n <= 0) throw EOFException()
                rem -= n
            }
        }
    }
}
