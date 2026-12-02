package com.sureshsoudararajan.yaazh.data.lyrics

import com.sureshsoudararajan.yaazh.core.model.LyricLine
import com.sureshsoudararajan.yaazh.core.model.LyricWordSpan
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsMetadata
import com.sureshsoudararajan.yaazh.core.model.LyricsSourceType
import java.nio.charset.Charset

object EnhancedLrcParser {

    private val lineTimestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.,:](\\d{1,3}))?\\]")
    private val wordTimestampRegex = Regex("<(\\d{1,3}):(\\d{2})(?:[.,:](\\d{1,3}))?>")
    private val headerTagRegex = Regex("^\\[([a-zA-Z]+):(.*)\\]$")
    private val bracketPrefixRegex = Regex("^\\[[^\\]]*\\].*")

    fun decodeBytes(bytes: ByteArray): String {
        val charset: Charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return bytes.toString(charset).removePrefix("\uFEFF")
    }

    fun parse(
        songId: Long,
        rawText: String,
        sourceLabel: String = "",
        sourceType: LyricsSourceType = LyricsSourceType.NONE,
        isInstrumental: Boolean = false,
        isFromCache: Boolean = false,
    ): LyricsData {
        if (rawText.isBlank()) {
            return LyricsData(
                songId = songId,
                isSynchronized = false,
                lines = emptyList(),
                rawText = rawText,
                sourceLabel = sourceLabel,
                sourceType = sourceType,
                isInstrumental = isInstrumental,
                isFromCache = isFromCache,
            )
        }

        var artist: String? = null
        var title: String? = null
        var album: String? = null
        var author: String? = null
        var length: String? = null
        var offsetMs = 0L
        var skippedBadLines = 0

        val timedEntries = mutableListOf<Triple<Long, String, List<LyricWordSpan>>>()
        val plainLines = mutableListOf<LyricLine>()

        for (rawLine in rawText.lines()) {
            val line = rawLine.removePrefix("\uFEFF").trim()
            if (line.isEmpty()) continue

            val timeMatches = lineTimestampRegex.findAll(line).toList()
            if (timeMatches.isNotEmpty()) {
                val rawBody = lineTimestampRegex.replace(line, "").trim()
                val (cleanBody, words) = extractWordSpans(rawBody, offsetMs)
                for (m in timeMatches) {
                    val baseMs = parseTimeGroupMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                    val sec = m.groupValues[2].toIntOrNull() ?: 99
                    if (sec >= 60) {
                        skippedBadLines++
                        continue
                    }
                    timedEntries += Triple(baseMs, cleanBody, words)
                }
            } else {
                val header = headerTagRegex.matchEntire(line)
                if (header != null) {
                    val key = header.groupValues[1].lowercase()
                    val value = header.groupValues[2].trim()
                    when (key) {
                        "ar" -> artist = value.takeIf { it.isNotEmpty() }
                        "ti" -> title = value.takeIf { it.isNotEmpty() }
                        "al" -> album = value.takeIf { it.isNotEmpty() }
                        "by" -> author = value.takeIf { it.isNotEmpty() }
                        "length" -> length = value.takeIf { it.isNotEmpty() }
                        "offset" -> offsetMs = value.toLongOrNull() ?: 0L
                        else -> Unit
                    }
                } else if (bracketPrefixRegex.matches(line) || line.startsWith("[")) {
                    // Malformed bracket line (e.g. "[bad:timestamp]" or "[99:aa]...")
                    skippedBadLines++
                } else {
                    val (cleanBody, words) = extractWordSpans(line, 0L)
                    plainLines += LyricLine(timestampMs = 0L, text = cleanBody, words = words)
                }
            }
        }

        val isSync = timedEntries.isNotEmpty()
        val finalLines = if (isSync) {
            timedEntries
                .map { (rawMs, text, words) ->
                    val shifted = (rawMs - offsetMs).coerceAtLeast(0L)
                    val shiftedWords = words.map { w -> w.copy(timestampMs = (w.timestampMs - offsetMs).coerceAtLeast(0L)) }
                    LyricLine(timestampMs = shifted, text = text, words = shiftedWords)
                }
                .sortedBy { it.timestampMs }
        } else {
            plainLines
        }

        return LyricsData(
            songId = songId,
            isSynchronized = isSync,
            lines = finalLines,
            rawText = rawText,
            sourceLabel = sourceLabel,
            sourceType = sourceType,
            isInstrumental = isInstrumental,
            isFromCache = isFromCache,
            metadata = LyricsMetadata(
                artist = artist,
                title = title,
                album = album,
                author = author,
                length = length,
                offsetMs = offsetMs,
            ),
            skippedBadLines = skippedBadLines,
        )
    }

    /**
     * Binary search for the last lyric line with timestampMs <= positionMs.
     * Returns -1 when before the first line or when lines is empty.
     */
    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timestampMs) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timestampMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    private fun extractWordSpans(body: String, @Suppress("UNUSED_PARAMETER") offsetMs: Long): Pair<String, List<LyricWordSpan>> {
        val matches = wordTimestampRegex.findAll(body).toList()
        if (matches.isEmpty()) return body to emptyList()

        val spans = mutableListOf<LyricWordSpan>()
        for (i in matches.indices) {
            val m = matches[i]
            val ts = parseTimeGroupMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val start = m.range.last + 1
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val wordText = body.substring(start, end)
            if (wordText.isNotEmpty()) {
                spans += LyricWordSpan(timestampMs = ts, text = wordText)
            }
        }
        val cleanText = wordTimestampRegex.replace(body, "").replace(Regex("\\s{2,}"), " ").trim()
        return cleanText to spans
    }

    private fun parseTimeGroupMs(minStr: String, secStr: String, fracStr: String): Long {
        val min = minStr.toLongOrNull() ?: 0L
        val sec = secStr.toLongOrNull() ?: 0L
        val msPart = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return min * 60_000L + sec * 1000L + msPart
    }
}
