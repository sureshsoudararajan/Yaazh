package com.sureshsoudararajan.yaazh.data.lyrics

import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object LyricsMatchScorer {

    const val ACCEPTANCE_THRESHOLD = 0.80
    private const val MAX_DURATION_DIFF_SEC = 3.0
    private val versionMismatchKeywords = setOf("live", "remix", "acoustic", "instrumental", "cover", "sped", "slowed", "reverb", "karaoke")

    data class MatchScoreBreakdown(
        val totalScore: Double,
        val titleScore: Double,
        val artistScore: Double,
        val albumScore: Double,
        val durationScore: Double,
        val rejectedReason: String? = null,
    )

    fun score(query: LyricsQuery, candidate: LyricsSearchCandidate): MatchScoreBreakdown {
        val trackDur = query.durationSec.toDouble()
        val candDur = candidate.durationSec
        if (trackDur > 0.0 && candDur > 0.0) {
            val diff = abs(candDur - trackDur)
            if (diff > MAX_DURATION_DIFF_SEC) {
                return MatchScoreBreakdown(
                    totalScore = 0.0,
                    titleScore = 0.0,
                    artistScore = 0.0,
                    albumScore = 0.0,
                    durationScore = 0.0,
                    rejectedReason = "duration_diff=${diff}s>3s",
                )
            }
        }

        val qTitleNorm = LyricsNormalizer.normalizeForMatch(query.title)
        val cTitleNorm = LyricsNormalizer.normalizeForMatch(candidate.trackName)
        if (qTitleNorm.isBlank() || cTitleNorm.isBlank()) {
            return MatchScoreBreakdown(0.0, 0.0, 0.0, 0.0, 0.0, "empty_title")
        }

        var titleScore = blendedTextSimilarity(qTitleNorm, cTitleNorm)
        val qTitleTokens = qTitleNorm.split(' ').filter { it.isNotBlank() }.toSet()
        val cTitleTokens = cTitleNorm.split(' ').filter { it.isNotBlank() }.toSet()
        val mismatchedVersionTokens = ((qTitleTokens - cTitleTokens) + (cTitleTokens - qTitleTokens))
            .intersect(versionMismatchKeywords)
        if (mismatchedVersionTokens.isNotEmpty()) {
            titleScore = (titleScore - 0.30).coerceAtLeast(0.0)
        }

        val qArtistParts = (LyricsNormalizer.splitArtistList(query.artist) + query.featuredArtists)
            .map { LyricsNormalizer.normalizeForMatch(it, dropVersionTokens = false) }
            .filter { it.isNotBlank() }
        val qArtistFull = LyricsNormalizer.normalizeForMatch(query.artist, dropVersionTokens = false)
        val cArtistFull = LyricsNormalizer.normalizeForMatch(candidate.artistName, dropVersionTokens = false)
        val cArtistParts = LyricsNormalizer.splitArtistList(candidate.artistName)
            .map { LyricsNormalizer.normalizeForMatch(it, dropVersionTokens = false) }
            .filter { it.isNotBlank() }

        val artistScore = when {
            qArtistFull.isBlank() && qArtistParts.isEmpty() -> 0.5
            cArtistFull.isBlank() -> 0.0
            else -> {
                var best = blendedTextSimilarity(qArtistFull, cArtistFull)
                for (qa in qArtistParts) {
                    best = max(best, blendedTextSimilarity(qa, cArtistFull))
                    for (ca in cArtistParts) {
                        best = max(best, blendedTextSimilarity(qa, ca))
                    }
                }
                best
            }
        }

        val durationScore = when {
            trackDur <= 0.0 || candDur <= 0.0 -> 0.7
            else -> {
                val diff = abs(candDur - trackDur)
                when {
                    diff <= 1.0 -> 1.0
                    diff <= MAX_DURATION_DIFF_SEC -> (MAX_DURATION_DIFF_SEC - diff) / 2.0
                    else -> 0.0
                }
            }
        }

        val qAlbumNorm = LyricsNormalizer.normalizeForMatch(query.album)
        val cAlbumNorm = LyricsNormalizer.normalizeForMatch(candidate.albumName)
        val hasBothAlbums = qAlbumNorm.isNotBlank() && cAlbumNorm.isNotBlank()
        val albumScore = if (hasBothAlbums) blendedTextSimilarity(qAlbumNorm, cAlbumNorm) else 0.0

        val rawWeighted = if (hasBothAlbums) {
            (titleScore * 0.4) + (artistScore * 0.3) + (albumScore * 0.1) + (durationScore * 0.2)
        } else {
            ((titleScore * 0.4) + (artistScore * 0.3) + (durationScore * 0.2)) / 0.9
        }

        // Guard against wrong-artist or version-mismatch (e.g. Studio vs Live/Remix)
        val afterVersionPenalty = if (mismatchedVersionTokens.isNotEmpty()) {
            (rawWeighted - 0.35).coerceAtLeast(0.0)
        } else {
            rawWeighted
        }
        val cappedScore = if (qArtistFull.isNotBlank() && artistScore < 0.45) {
            min(afterVersionPenalty, 0.55)
        } else {
            afterVersionPenalty
        }

        val rejectedReason = when {
            mismatchedVersionTokens.isNotEmpty() && cappedScore < ACCEPTANCE_THRESHOLD ->
                "version_mismatch=${mismatchedVersionTokens.joinToString()}"
            mismatchedVersionTokens.isNotEmpty() ->
                "version_mismatch=${mismatchedVersionTokens.joinToString()}"
            cappedScore < ACCEPTANCE_THRESHOLD -> "below_threshold"
            else -> null
        }

        return MatchScoreBreakdown(
            totalScore = if (mismatchedVersionTokens.isNotEmpty()) min(cappedScore, 0.65) else cappedScore.coerceIn(0.0, 1.0),
            titleScore = titleScore,
            artistScore = artistScore,
            albumScore = albumScore,
            durationScore = durationScore,
            rejectedReason = rejectedReason,
        )
    }

    internal fun blendedTextSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isBlank() || b.isBlank()) return 0.0
        val jw = jaroWinkler(a, b)
        val tokenDice = tokenDiceSimilarity(a, b)
        return (jw * 0.45) + (tokenDice * 0.55)
    }

    internal fun tokenDiceSimilarity(a: String, b: String): Double {
        val tokensA = a.split(' ').filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotBlank() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val intersection = tokensA.intersect(tokensB).size
        return (2.0 * intersection) / (tokensA.size + tokensB.size)
    }

    internal fun jaroWinkler(s1: String, s2: String): Double {
        if (s1 == s2) return 1.0
        val len1 = s1.length
        val len2 = s2.length
        if (len1 == 0 || len2 == 0) return 0.0

        val matchDist = max(0, max(len1, len2) / 2 - 1)
        val s1Matches = BooleanArray(len1)
        val s2Matches = BooleanArray(len2)
        var matches = 0

        for (i in 0 until len1) {
            val start = max(0, i - matchDist)
            val end = min(i + matchDist + 1, len2)
            for (j in start until end) {
                if (s2Matches[j] || s1[i] != s2[j]) continue
                s1Matches[i] = true
                s2Matches[j] = true
                matches++
                break
            }
        }
        if (matches == 0) return 0.0

        var transpositions = 0
        var k = 0
        for (i in 0 until len1) {
            if (!s1Matches[i]) continue
            while (!s2Matches[k]) k++
            if (s1[i] != s2[k]) transpositions++
            k++
        }

        val m = matches.toDouble()
        val jaro = ((m / len1) + (m / len2) + ((m - transpositions / 2.0) / m)) / 3.0
        var prefix = 0
        for (i in 0 until min(4, min(len1, len2))) {
            if (s1[i] == s2[i]) prefix++ else break
        }
        return jaro + prefix * 0.1 * (1.0 - jaro)
    }
}
