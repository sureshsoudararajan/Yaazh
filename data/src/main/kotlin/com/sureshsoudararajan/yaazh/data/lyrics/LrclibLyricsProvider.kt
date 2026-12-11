package com.sureshsoudararajan.yaazh.data.lyrics

import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.DEFAULT_LRCLIB_BASE_URL
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.normalizeLrclibBaseUrl
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProvider
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProviderResult
import com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

data class LyricsHttpResponse(
    val statusCode: Int,
    val body: String,
)

interface LyricsHttpClient {
    suspend fun get(url: String, headers: Map<String, String>): LyricsHttpResponse
}

@Singleton
class HttpUrlConnectionLyricsHttpClient @Inject constructor() : LyricsHttpClient {
    override suspend fun get(url: String, headers: Map<String, String>): LyricsHttpResponse {
        var lastError: IOException? = null
        val backoffsMs = longArrayOf(500L, 1000L)
        for (attempt in 0..2) {
            try {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val response = try {
                    val code = conn.responseCode
                    val isOk = code in 200..299
                    val stream = if (isOk) conn.inputStream else conn.errorStream
                    val body = readStreamBoundedUtf8(
                        stream = stream,
                        maxBytes = if (isOk) MAX_HTTP_BODY_BYTES else MAX_ERROR_BODY_BYTES,
                        throwOnOverflow = isOk,
                    )
                    LyricsHttpResponse(statusCode = code, body = body)
                } finally {
                    conn.disconnect()
                }
                // 404 is expected ("not found") and must NOT be retried.
                if (response.statusCode == 404 || response.statusCode in 200..499) {
                    return response
                }
                // Retry on 5xx
                lastError = IOException("LRCLIB HTTP ${response.statusCode}")
            } catch (ioe: IOException) {
                lastError = ioe
            }
            if (attempt < backoffsMs.size) {
                delay(backoffsMs[attempt])
            }
        }
        throw lastError ?: IOException("Network failure")
    }

    internal companion object {
        const val TIMEOUT_MS = 10_000
        const val MAX_HTTP_BODY_BYTES = 1024 * 1024
        const val MAX_ERROR_BODY_BYTES = 64 * 1024

        internal fun readStreamBoundedUtf8(
            stream: java.io.InputStream?,
            maxBytes: Int,
            throwOnOverflow: Boolean,
        ): String {
            if (stream == null) return ""
            stream.use { input ->
                val buf = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val remaining = maxBytes - total
                    val toRead = if (throwOnOverflow) buf.size else minOf(buf.size, remaining.coerceAtLeast(0))
                    if (!throwOnOverflow && toRead == 0) break
                    val read = input.read(buf, 0, toRead)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        if (throwOnOverflow) {
                            throw IOException("LRCLIB response exceeds $maxBytes byte limit")
                        }
                        break
                    }
                    out.write(buf, 0, read)
                }
                return out.toString(Charsets.UTF_8.name())
            }
        }
    }
}

@Singleton
class LrclibLyricsProvider internal constructor(
    private val httpClient: LyricsHttpClient,
    private val baseUrlProvider: suspend () -> String,
) : LyricsProvider {

    @Inject
    constructor(
        httpClient: LyricsHttpClient,
        preferencesDataSource: YaazhPreferencesDataSource,
    ) : this(
        httpClient = httpClient,
        baseUrlProvider = { preferencesDataSource.playbackPreferences.first().lrclibBaseUrl },
    )

    constructor(httpClient: LyricsHttpClient) : this(
        httpClient = httpClient,
        baseUrlProvider = { DEFAULT_LRCLIB_BASE_URL },
    )

    override val providerId: String = "lrclib"
    internal var logger: (String) -> Unit = { msg -> runCatching { android.util.Log.d("YaazhLyrics", msg) } }

    override suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult {
        val baseUrl = normalizeLrclibBaseUrl(baseUrlProvider())
        val headers = defaultHeaders()
        val hasTitle = query.title.isNotBlank()
        val hasArtist = query.artist.isNotBlank()

        // Pass 1: Search with Title + Artist (and optional /api/get when duration is known)
        if (hasTitle && hasArtist) {
            if (query.durationSec in 1..3600) {
                if (query.album.isNotBlank()) {
                    when (val exactWithAlbum = tryGetEndpoint(baseUrl, query, includeAlbum = true, headers = headers)) {
                        is LyricsProviderResult.Found -> return exactWithAlbum
                        is LyricsProviderResult.NetworkError -> return exactWithAlbum
                        is LyricsProviderResult.NotFound -> Unit
                    }
                }
                when (val exactNoAlbum = tryGetEndpoint(baseUrl, query, includeAlbum = false, headers = headers)) {
                    is LyricsProviderResult.Found -> return exactNoAlbum
                    is LyricsProviderResult.NetworkError -> return exactNoAlbum
                    is LyricsProviderResult.NotFound -> Unit
                }
            }

            val withArtistCandidates = try {
                searchInternal(baseUrl, query, headers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return LyricsProviderResult.NetworkError("Unable to reach LRCLIB", e)
            }
            pickBestCandidate(withArtistCandidates, query, "lrclib_search")?.let {
                return LyricsProviderResult.Found(it)
            }
        }

        // Pass 2: Automatically search by Title alone when Title+Artist returned nothing (or artist missing)
        if (hasTitle) {
            val titleOnlyQuery = query.copy(artist = "", album = "", freeTextFallbackQuery = query.title)
            val titleOnlyCandidates = try {
                searchByFreeText(baseUrl, query.title, headers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return LyricsProviderResult.NetworkError("Unable to reach LRCLIB", e)
            }
            // Prefer artist agreement as tie-breaker if original query carried an artist
            val scoredTitleOnly = titleOnlyCandidates.mapNotNull { candidate ->
                val breakdown = LyricsMatchScorer.score(titleOnlyQuery, candidate)
                if (breakdown.rejectedReason != null) {
                    null
                } else {
                    val artistBonus = if (hasArtist &&
                        LyricsMatchScorer.blendedTextSimilarity(
                            LyricsNormalizer.normalizeForMatch(query.artist, dropVersionTokens = false),
                            LyricsNormalizer.normalizeForMatch(candidate.artistName, dropVersionTokens = false),
                        ) >= 0.70
                    ) 0.03 else 0.0
                    candidate.copy(matchScore = (breakdown.totalScore + artistBonus).coerceAtMost(1.0))
                }
            }
            scoredTitleOnly.maxWithOrNull(
                compareBy<LyricsSearchCandidate> { it.matchScore }
                    .thenBy { if (!it.syncedLyrics.isNullOrBlank()) 1 else 0 },
            )?.let { best ->
                logger("Accepted candidate id=${best.id} source=lrclib_title_only score=${"%.3f".format(best.matchScore)}")
                return LyricsProviderResult.Found(best)
            }

            // Pass 3: Automatically search using first two normalized words of the title
            val titleWords = LyricsNormalizer.cleanTagMetadata(query.title)
                .split(Regex("[\\s\\p{P}\\p{S}]+"))
                .filter { it.isNotBlank() }
            if (titleWords.size > 2) {
                val twoWords = titleWords.take(2).joinToString(" ")
                val twoWordCandidates = try {
                    searchByFreeText(baseUrl, twoWords, headers)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    return LyricsProviderResult.NetworkError("Unable to reach LRCLIB", e)
                }
                val bestTwoWord = twoWordCandidates.mapNotNull { candidate ->
                    val breakdown = LyricsMatchScorer.scoreFirstTwoWordsMatch(
                        fullTitle = query.title,
                        twoWords = twoWords,
                        query = query,
                        candidate = candidate,
                    )
                    if (breakdown.rejectedReason != null) null else candidate.copy(matchScore = breakdown.totalScore)
                }.maxWithOrNull(
                    compareBy<LyricsSearchCandidate> { it.matchScore }
                        .thenBy { if (!it.syncedLyrics.isNullOrBlank()) 1 else 0 },
                )
                if (bestTwoWord != null) {
                    logger("Accepted candidate id=${bestTwoWord.id} source=lrclib_two_words score=${"%.3f".format(bestTwoWord.matchScore)}")
                    return LyricsProviderResult.Found(bestTwoWord)
                }
            }
        } else if (query.freeTextFallbackQuery.isNotBlank()) {
            val freeCandidates = try {
                searchByFreeText(baseUrl, query.freeTextFallbackQuery, headers)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return LyricsProviderResult.NetworkError("Unable to reach LRCLIB", e)
            }
            pickBestCandidate(freeCandidates, query, "lrclib_freetext")?.let {
                return LyricsProviderResult.Found(it)
            }
        }

        return LyricsProviderResult.NotFound
    }

    private fun pickBestCandidate(
        candidates: List<LyricsSearchCandidate>,
        query: LyricsQuery,
        sourceTag: String,
    ): LyricsSearchCandidate? {
        val scored = candidates.mapNotNull { candidate ->
            val breakdown = LyricsMatchScorer.score(query, candidate)
            if (breakdown.rejectedReason != null) null else candidate.copy(matchScore = breakdown.totalScore)
        }
        return scored.maxWithOrNull(
            compareBy<LyricsSearchCandidate> { it.matchScore }
                .thenBy { if (!it.syncedLyrics.isNullOrBlank()) 1 else 0 },
        )?.also { best ->
            logger("Accepted candidate id=${best.id} source=$sourceTag score=${"%.3f".format(best.matchScore)}")
        }
    }

    override suspend fun search(query: LyricsQuery): List<LyricsSearchCandidate> {
        val baseUrl = normalizeLrclibBaseUrl(baseUrlProvider())
        val headers = defaultHeaders()
        val raw = searchInternal(baseUrl, query, headers)
        return raw.map { candidate ->
            val breakdown = LyricsMatchScorer.score(query, candidate)
            candidate.copy(matchScore = breakdown.totalScore)
        }.sortedWith(
            compareByDescending<LyricsSearchCandidate> { it.matchScore }
                .thenByDescending { it.isSynced },
        )
    }

    private suspend fun tryGetEndpoint(
        baseUrl: String,
        query: LyricsQuery,
        includeAlbum: Boolean,
        headers: Map<String, String>,
    ): LyricsProviderResult {
        val params = buildString {
            append("track_name=").append(urlEncode(query.title))
            append("&artist_name=").append(urlEncode(query.artist))
            if (includeAlbum && query.album.isNotBlank()) {
                append("&album_name=").append(urlEncode(query.album))
            }
            if (query.durationSec in 1..3600) {
                append("&duration=").append(query.durationSec)
            }
        }
        val url = "$baseUrl/api/get?$params"
        val resp = try {
            httpClient.get(url, headers)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return LyricsProviderResult.NetworkError("LRCLIB timeout or network error", e)
        }

        if (resp.statusCode == 404) return LyricsProviderResult.NotFound
        if (resp.statusCode !in 200..299 || resp.body.isBlank()) {
            return LyricsProviderResult.NetworkError("LRCLIB HTTP ${resp.statusCode}")
        }

        val record = runCatching { json.decodeFromString<LrclibApiRecord>(resp.body) }.getOrNull()
            ?: return LyricsProviderResult.NotFound
        val candidate = record.toCandidate()
        if (!hasUsablePayload(candidate)) return LyricsProviderResult.NotFound

        val score = LyricsMatchScorer.score(query, candidate)
        if (score.rejectedReason != null) {
            logger("Rejected /api/get candidate id=${candidate.id} reason=${score.rejectedReason} score=${"%.3f".format(score.totalScore)}")
            return LyricsProviderResult.NotFound
        }
        logger("Accepted /api/get candidate id=${candidate.id} source=lrclib_get score=${"%.3f".format(score.totalScore)}")
        return LyricsProviderResult.Found(candidate.copy(matchScore = score.totalScore))
    }

    private suspend fun searchInternal(
        baseUrl: String,
        query: LyricsQuery,
        headers: Map<String, String>,
    ): List<LyricsSearchCandidate> {
        val url = when {
            query.title.isNotBlank() && query.artist.isNotBlank() -> {
                "$baseUrl/api/search?track_name=${urlEncode(query.title)}&artist_name=${urlEncode(query.artist)}"
            }
            query.freeTextFallbackQuery.isNotBlank() -> {
                "$baseUrl/api/search?q=${urlEncode(query.freeTextFallbackQuery)}"
            }
            query.title.isNotBlank() -> {
                "$baseUrl/api/search?q=${urlEncode(query.title)}"
            }
            else -> return emptyList()
        }
        return executeSearchUrl(url, headers)
    }

    private suspend fun searchByFreeText(
        baseUrl: String,
        freeQuery: String,
        headers: Map<String, String>,
    ): List<LyricsSearchCandidate> {
        if (freeQuery.isBlank()) return emptyList()
        return executeSearchUrl("$baseUrl/api/search?q=${urlEncode(freeQuery)}", headers)
    }

    private suspend fun executeSearchUrl(
        url: String,
        headers: Map<String, String>,
    ): List<LyricsSearchCandidate> {
        val resp = httpClient.get(url, headers)
        if (resp.statusCode == 404) return emptyList()
        if (resp.statusCode !in 200..299 || resp.body.isBlank()) {
            throw IOException("LRCLIB search HTTP ${resp.statusCode}")
        }
        val list = runCatching { json.decodeFromString<List<LrclibApiRecord>>(resp.body) }
            .getOrDefault(emptyList())
        return list.map { it.toCandidate() }.filter(::hasUsablePayload)
    }

    private fun hasUsablePayload(candidate: LyricsSearchCandidate): Boolean =
        candidate.isInstrumental ||
            !candidate.syncedLyrics.isNullOrBlank() ||
            !candidate.plainLyrics.isNullOrBlank()

    private fun LrclibApiRecord.toCandidate() = LyricsSearchCandidate(
        id = id,
        trackName = trackName.orEmpty(),
        artistName = artistName.orEmpty(),
        albumName = albumName.orEmpty(),
        durationSec = duration ?: 0.0,
        isSynced = !syncedLyrics.isNullOrBlank(),
        isInstrumental = instrumental,
        plainLyrics = plainLyrics?.takeIf { it.isNotBlank() },
        syncedLyrics = syncedLyrics?.takeIf { it.isNotBlank() },
    )

    private fun urlEncode(value: String): String = URLEncoder.encode(value.trim(), "UTF-8")

    private fun defaultHeaders(): Map<String, String> = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "application/json",
    )

    @Serializable
    internal data class LrclibApiRecord(
        val id: Long = 0L,
        val trackName: String? = null,
        val artistName: String? = null,
        val albumName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    companion object {
        private const val USER_AGENT = "Yaazh/1.0 (https://github.com/sureshsoudararajan/Yaazh)"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
