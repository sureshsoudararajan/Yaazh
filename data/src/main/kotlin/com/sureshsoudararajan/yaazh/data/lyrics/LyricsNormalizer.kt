package com.sureshsoudararajan.yaazh.data.lyrics

import java.text.Normalizer
import java.util.Locale

data class ParsedFilename(
    val artist: String?,
    val title: String,
    val featuredArtists: List<String> = emptyList(),
)

object LyricsNormalizer {

    private val audioExtensionRegex = Regex(
        "\\.(mp3|flac|m4a|aac|ogg|opus|wav|wma|aiff|alac|amr|ape|wv|tta|ac3|eac3|dts|dsf|dff|mka|caf|wavpack)$",
        RegexOption.IGNORE_CASE,
    )
    private val leadingTrackPrefixRegex = Regex("^(?:\\d{1,3}\\s*(?:[-._])\\s*|0\\d{1,2}\\s+)")
    private val urlRegex = Regex("(?:https?://)?(?:www\\.)?[a-z0-9-]+\\.(?:com|net|org|in|info|cc|co|io|me|fm|xyz)(?:/\\S*)?", RegexOption.IGNORE_CASE)
    private val bracketedSectionRegex = Regex("[\\[\\(\\{]([^\\]\\)\\}]*)[\\]\\)\\}]")
    private val noiseKeywordRegex = Regex(
        "\\b(?:official\\s+(?:music\\s+)?video|official\\s+audio|lyric(?:s)?\\s+video|lyrics|audio|video|hd|hq|uhd|4k|320\\s*kbps|256\\s*kbps|192\\s*kbps|128\\s*kbps|remastered|mv|full\\s+song|mp3|flac)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val featuredBracketRegex = Regex(
        "[\\[\\(\\{]\\s*(?:feat\\.?|ft\\.?|featuring)\\s+([^\\]\\)\\}]+)[\\]\\)\\}]",
        RegexOption.IGNORE_CASE,
    )
    private val featuredBareRegex = Regex(
        "\\b(?:feat\\.?|ft\\.?|featuring)\\s+(.+)$",
        RegexOption.IGNORE_CASE,
    )
    private val genericNameRegex = Regex(
        "^(?:new\\s+recording(?:\\s+\\d+)?|recording(?:\\s+\\d+)?|track(?:\\s+\\d+)?|audio[\\s_-]*\\d*|voice[\\s_-]*\\d*|aud[-_\\s]*\\d+|ptt[-_\\s]*\\d+|song[\\s_-]*\\d*|unknown(?:\\s+track)?|untitled|\\d+)$",
        RegexOption.IGNORE_CASE,
    )
    private val separatorSplitRegex = Regex("\\s+[-\\u2013\\u2014]\\s+")
    private val promoWatermarkRegex = Regex(
        "(?:https?://|www\\.|[a-z0-9-]+\\.(?:com|net|org|in|info|cc|co|io|me|fm|xyz)|\\b(?:download|320\\s*kbps|256\\s*kbps|192\\s*kbps|128\\s*kbps|latest\\s+songs|free\\s+download|masstamilan|starmusiq|isaimini|tamilrockers|jiosaavn|gaana)\\b)",
        RegexOption.IGNORE_CASE,
    )
    private val lrcTimestampPrefixRegex = Regex("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\]")

    // Trailing release/remaster edition tokens stripped during match normalization (not live/remix!)
    private val trailingEditionParenRegex = Regex(
        "\\s*[\\(\\[](?:[^\\)\\]]*(?:remaster(?:ed)?|single\\s+version|album\\s+version|radio\\s+edit|deluxe(?:\\s+edition)?|explicit|clean|bonus\\s+track|anniversary|mono|stereo)[^\\)\\]]*|from\\s+\"[^\"]+\")[\\)\\]]",
        RegexOption.IGNORE_CASE,
    )
    private val trailingEditionDashRegex = Regex(
        "\\s+[-\\u2013\\u2014]\\s+(?:remaster(?:ed)?(?:\\s+\\d{4})?|single\\s+version|album\\s+version|radio\\s+edit|deluxe(?:\\s+edition)?).*$",
        RegexOption.IGNORE_CASE,
    )
    private val punctuationOrSymbolRegex = Regex("[\\p{P}\\p{S}]")
    private val combiningMarksRegex = Regex("\\p{Mn}+")
    private val multiSpaceRegex = Regex("\\s+")

    /**
     * Pure filename fallback parser returning artist (when clearly separated), clean title,
     * and any featured artists stripped from the title. Generic names yield an empty title.
     */
    fun parseFilename(rawName: String): ParsedFilename {
        val base = rawName.trim().substringAfterLast('/').substringAfterLast('\\')
        if (base.isBlank()) return ParsedFilename(null, "", emptyList())

        var working = audioExtensionRegex.replace(base, "").trim()
        working = cleanTagNoise(working)
        working = leadingTrackPrefixRegex.replace(working, "").trim()
        working = working.replace('_', ' ').replace(multiSpaceRegex, " ").trim()
        working = leadingTrackPrefixRegex.replace(working, "").trim()

        // Extract featured artists inside brackets before general noise bracket cleanup
        val featured = mutableListOf<String>()
        working = featuredBracketRegex.replace(working) { match ->
            featured += splitArtistList(match.groupValues[1])
            " "
        }

        // Remove noise-only bracketed segments while preserving meaningful subtitles
        working = cleanNoiseBrackets(working)
        working = working.replace(multiSpaceRegex, " ").trim(' ', '-', '.', '|')

        if (working.isBlank() || genericNameRegex.matches(working)) {
            return ParsedFilename(null, "", emptyList())
        }

        val sepMatch = separatorSplitRegex.find(working)
        val rawArtist: String?
        var rawTitle: String
        if (sepMatch != null) {
            rawArtist = working.substring(0, sepMatch.range.first).trim()
            rawTitle = working.substring(sepMatch.range.last + 1).trim()
        } else {
            rawArtist = null
            rawTitle = working
        }

        // Also extract bare "feat. Artist" from title (or artist)
        val bareTitleFeat = featuredBareRegex.find(rawTitle)
        if (bareTitleFeat != null) {
            featured += splitArtistList(bareTitleFeat.groupValues[1])
            rawTitle = rawTitle.substring(0, bareTitleFeat.range.first).trim(' ', '-', ',')
        }
        var cleanArtist = rawArtist
        if (cleanArtist != null) {
            val bareArtistFeat = featuredBareRegex.find(cleanArtist)
            if (bareArtistFeat != null) {
                featured += splitArtistList(bareArtistFeat.groupValues[1])
                cleanArtist = cleanArtist.substring(0, bareArtistFeat.range.first).trim(' ', '-', ',')
            }
        }

        val finalTitle = rawTitle.trim(' ', '-', '.')
        val finalArtist = cleanArtist?.takeIf { it.isNotBlank() && !genericNameRegex.matches(it) }
        if (finalTitle.isBlank() || (finalArtist == null && genericNameRegex.matches(finalTitle))) {
            return ParsedFilename(null, "", emptyList())
        }

        return ParsedFilename(
            artist = finalArtist,
            title = finalTitle,
            featuredArtists = featured.distinct(),
        )
    }

    /**
     * Normalizes text for query/scoring: Unicode NFKC, drops edition tokens,
     * strips diacritics strictly for Latin script (preserving Tamil/Hindi/etc. vowel signs),
     * lowercases, strips punctuation, and collapses whitespace.
     */
    fun normalizeForMatch(input: String, dropVersionTokens: Boolean = true): String {
        if (input.isBlank()) return ""
        var text = Normalizer.normalize(input, Normalizer.Form.NFKC)
        if (dropVersionTokens) {
            text = trailingEditionParenRegex.replace(text, "")
            text = trailingEditionDashRegex.replace(text, "")
        }
        text = stripLatinDiacriticsOnly(text)
        text = text.lowercase(Locale.ROOT)
        text = punctuationOrSymbolRegex.replace(text, " ")
        return multiSpaceRegex.replace(text, " ").trim()
    }

    fun splitArtistList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(Regex("\\s*(?:,|&|\\band\\b|\\bx\\b|/|;)\\s*", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.equals("unknown artist", ignoreCase = true) }
    }

    /**
     * Strips URLs, file extensions, underscores, noise-only bracketed quality tags, and trailing
     * separators from ID3/MediaStore metadata strings (e.g. "Mannavane Mannavane - MassTamilan.com").
     */
    fun cleanTagMetadata(raw: String): String {
        if (raw.isBlank()) return ""
        var text = audioExtensionRegex.replace(raw.trim(), "")
        text = cleanTagNoise(text)
        text = text.replace('_', ' ')
        text = cleanNoiseBrackets(text)
        return text.replace(multiSpaceRegex, " ")
            .trim(' ', '-', '.', '|', '_', '\u2013', '\u2014')
    }

    private fun cleanTagNoise(input: String): String =
        urlRegex.replace(input, " ").trim()

    private fun cleanNoiseBrackets(input: String): String =
        bracketedSectionRegex.replace(input) { match ->
            val inner = match.groupValues[1].trim()
            val cleanedInner = urlRegex.replace(noiseKeywordRegex.replace(inner, ""), "").trim('-', ' ', ',', '|')
            if (cleanedInner.isEmpty() || cleanedInner.matches(Regex("\\d{3,4}\\s*k", RegexOption.IGNORE_CASE))) {
                " "
            } else {
                " ($cleanedInner) "
            }
        }

    /**
     * Detects promotional site watermarks inside embedded USLT/comment tags
     * (e.g. "MassTamilan.com - Download 320kbps, 128kbps latest songs for free")
     * so they are skipped in favor of real sidecar/LRCLIB lyrics.
     */
    fun isPromoOrWatermarkText(raw: String): Boolean {
        if (raw.isBlank()) return false
        val stripped = raw.lineSequence()
            .map { line -> lrcTimestampPrefixRegex.replace(line, "").trim() }
            .filter { it.isNotBlank() }
            .toList()
        if (stripped.isEmpty()) return false
        if (stripped.size <= 4) {
            val promoLines = stripped.count { promoWatermarkRegex.containsMatchIn(it) }
            if (promoLines > 0 && stripped.size - promoLines <= 1) return true
        }
        return false
    }

    private fun stripLatinDiacriticsOnly(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            val script = Character.UnicodeScript.of(cp)
            if (script == Character.UnicodeScript.LATIN) {
                val baseStr = String(Character.toChars(cp))
                val decomposed = Normalizer.normalize(baseStr, Normalizer.Form.NFD)
                val stripped = combiningMarksRegex.replace(decomposed, "")
                out.append(stripped)
            } else {
                out.appendCodePoint(cp)
            }
            i += charCount
        }
        return out.toString()
    }
}
