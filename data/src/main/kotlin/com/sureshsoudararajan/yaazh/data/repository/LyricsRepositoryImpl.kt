package com.sureshsoudararajan.yaazh.data.repository

import android.content.Context
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegStreamBridge
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsCacheDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.LyricLine
import com.sureshsoudararajan.yaazh.core.model.LyricsBatchProgress
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.LyricsSourceType
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.data.lyrics.EmbeddedLyricsReader
import com.sureshsoudararajan.yaazh.data.lyrics.EnhancedLrcParser
import com.sureshsoudararajan.yaazh.data.lyrics.LyricsNormalizer
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProvider
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProviderResult
import com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction for local embedded/sidecar extraction and logging so the full resolution pipeline
 * is testable on pure JVM without Android framework dependencies.
 */
internal interface LyricsLocalSource {
    suspend fun readEmbeddedLyrics(song: Song): String?
    suspend fun readSidecarLyrics(song: Song): Pair<String, String>? // (rawText, filename)
    fun logDebug(message: String)
}

internal interface LyricsCacheStore {
    suspend fun getManualForSong(songId: Long): LyricsCacheEntity?
    suspend fun getByKey(cacheKey: String): LyricsCacheEntity?
    suspend fun getLegacyForSong(songId: Long): LyricsEntity?
    suspend fun upsert(entity: LyricsCacheEntity)
    suspend fun deleteNonManualForSong(songId: Long)
    suspend fun clearAll(): Int
}

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lyricsDao: LyricsDao,
    private val lyricsCacheDao: LyricsCacheDao,
    private val songDao: SongDao,
    private val preferencesDataSource: YaazhPreferencesDataSource,
    private val lyricsProvider: LyricsProvider,
    private val dispatchers: DispatcherProvider,
) : LyricsRepository {

    internal var nowMsProvider: () -> Long = { System.currentTimeMillis() }
    internal var prefsProvider: suspend () -> PlaybackPreferences = {
        preferencesDataSource.playbackPreferences.first()
    }
    internal var cacheStore: LyricsCacheStore = object : LyricsCacheStore {
        override suspend fun getManualForSong(songId: Long): LyricsCacheEntity? =
            lyricsCacheDao.getManualForSong(songId)

        override suspend fun getByKey(cacheKey: String): LyricsCacheEntity? =
            lyricsCacheDao.getByKey(cacheKey)

        override suspend fun getLegacyForSong(songId: Long): LyricsEntity? =
            lyricsDao.getForSong(songId)

        override suspend fun upsert(entity: LyricsCacheEntity) =
            lyricsCacheDao.upsert(entity)

        override suspend fun deleteNonManualForSong(songId: Long) =
            lyricsCacheDao.deleteNonManualForSong(songId)

        override suspend fun clearAll(): Int {
            lyricsDao.clearAll()
            return lyricsCacheDao.clearAll()
        }
    }

    internal var localSource: LyricsLocalSource = AndroidLyricsLocalSource(context, preferencesDataSource)

    private val repoScope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val batchProgressFlow = MutableStateFlow(LyricsBatchProgress())
    private var batchJob: Job? = null

    @Volatile
    private var batchPaused = false

    override suspend fun loadLyricsForSong(song: Song): LyricsData? = withContext(dispatchers.io) {
        resolveLyricsInternal(
            song = song,
            allowOnlineAutoFetch = true,
            bypassNonManualCache = false,
        )
    }

    override suspend fun refreshLyricsForSong(song: Song): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            cacheStore.deleteNonManualForSong(song.id)
            val resolved = resolveLyricsInternal(
                song = song,
                allowOnlineAutoFetch = true,
                bypassNonManualCache = true,
            )
            when {
                resolved == null || resolved.isNotFound -> {
                    if (resolved?.isOfflineBlocked == true) {
                        AppResult.Error("Offline or online fetching disabled.")
                    } else {
                        AppResult.Error("No confident lyrics match found.")
                    }
                }
                else -> AppResult.Success(resolved)
            }
        }

    override suspend fun prefetchForSong(song: Song) {
        withContext(dispatchers.io) {
            val prefs = prefsProvider()
            if (!prefs.fetchLyricsOnline) return@withContext
            resolveLyricsInternal(
                song = song,
                allowOnlineAutoFetch = true,
                bypassNonManualCache = false,
            )
        }
    }

    override suspend fun importLrcFile(songId: Long, uriString: String): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            runCatching {
                val uri = uriString.toUri()
                val fileName = resolveDisplayName(uri) ?: uri.lastPathSegment.orEmpty()
                if (!fileName.endsWith(".lrc", ignoreCase = true) && !fileName.endsWith(".txt", ignoreCase = true)) {
                    return@withContext AppResult.Error(
                        "Only .lrc or .txt lyrics files are supported (selected: ${fileName.ifBlank { "unknown" }})",
                    )
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    readStreamWithLimit(stream, MAX_LRC_IMPORT_BYTES)
                        ?: return@withContext AppResult.Error("Selected lyrics file is too large (max 1 MB)")
                } ?: return@withContext AppResult.Error("Unable to read selected file")
                val raw = EnhancedLrcParser.decodeBytes(bytes)
                val parsed = EnhancedLrcParser.parse(
                    songId = songId,
                    rawText = raw,
                    sourceLabel = fileName.ifBlank { "Imported LRC" },
                    sourceType = LyricsSourceType.MANUAL,
                )
                if (parsed.lines.isEmpty()) {
                    return@withContext AppResult.Error("Selected lyrics file is empty")
                }

                val now = nowMsProvider()
                val cacheKey = "manual_song_$songId"
                cacheStore.upsert(
                    LyricsCacheEntity(
                        cacheKey = cacheKey,
                        songId = songId,
                        fileUriOrPath = uriString,
                        source = SOURCE_MANUAL,
                        lrclibId = null,
                        synced = parsed.isSynchronized,
                        content = raw,
                        instrumental = false,
                        fetchedAt = now,
                        expiresAt = null,
                    ),
                )
                lyricsDao.upsert(
                    LyricsEntity(
                        songId = songId,
                        isSynchronized = parsed.isSynchronized,
                        rawText = raw,
                        sourceLabel = parsed.sourceLabel,
                        updatedAtMs = now,
                    ),
                )
                AppResult.Success(parsed)
            }.getOrElse { err ->
                if (err is CancellationException) throw err
                AppResult.Error(err.localizedMessage ?: "Failed to import lyrics file", err)
            }
        }

    override suspend fun saveManualLyrics(songId: Long, rawText: String): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            val now = nowMsProvider()
            val parsed = EnhancedLrcParser.parse(
                songId = songId,
                rawText = rawText,
                sourceLabel = "Manual edit",
                sourceType = LyricsSourceType.MANUAL,
            )
            cacheStore.upsert(
                LyricsCacheEntity(
                    cacheKey = "manual_song_$songId",
                    songId = songId,
                    fileUriOrPath = "",
                    source = SOURCE_MANUAL,
                    lrclibId = null,
                    synced = parsed.isSynchronized,
                    content = rawText,
                    instrumental = false,
                    fetchedAt = now,
                    expiresAt = null,
                ),
            )
            lyricsDao.upsert(
                LyricsEntity(
                    songId = songId,
                    isSynchronized = parsed.isSynchronized,
                    rawText = rawText,
                    sourceLabel = parsed.sourceLabel,
                    updatedAtMs = now,
                ),
            )
            AppResult.Success(parsed)
        }

    override suspend fun searchOnlineLyrics(
        song: Song,
        titleQuery: String,
        artistQuery: String,
    ): AppResult<List<LyricsSearchCandidate>> = withContext(dispatchers.io) {
        val t = titleQuery.trim()
        val a = artistQuery.trim()
        if (t.isBlank() && a.isBlank()) {
            return@withContext AppResult.Error("Enter a title or artist to search.")
        }
        val durSec = (song.durationMs / 1000L).toInt().coerceAtLeast(0)
        val query = LyricsQuery(
            title = t,
            artist = a,
            album = song.album.takeIf { it.isNotBlank() && !it.equals("Unknown Album", true) }.orEmpty(),
            durationSec = durSec,
            freeTextFallbackQuery = listOf(a, t).filter { it.isNotBlank() }.joinToString(" "),
        )
        runCatching {
            val results = lyricsProvider.search(query)
            AppResult.Success(results)
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            AppResult.Error("Unable to reach LRCLIB. Check your connection.", err)
        }
    }

    override suspend fun saveManualCandidate(song: Song, candidate: LyricsSearchCandidate): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            val prefs = prefsProvider()
            val content = selectContent(candidate, prefs.preferSyncedLyrics)
            val isSynced = !candidate.syncedLyrics.isNullOrBlank() && (prefs.preferSyncedLyrics || candidate.plainLyrics.isNullOrBlank())
            val now = nowMsProvider()
            val label = if (candidate.isInstrumental) {
                "LRCLIB • Instrumental (Manual)"
            } else {
                "Manual • ${candidate.trackName}"
            }

            cacheStore.upsert(
                LyricsCacheEntity(
                    cacheKey = "manual_song_${song.id}",
                    songId = song.id,
                    fileUriOrPath = song.contentUri.ifBlank { song.filePath },
                    source = SOURCE_MANUAL,
                    lrclibId = candidate.id,
                    synced = isSynced,
                    content = content,
                    instrumental = candidate.isInstrumental,
                    fetchedAt = now,
                    expiresAt = null,
                ),
            )
            val parsed = EnhancedLrcParser.parse(
                songId = song.id,
                rawText = content,
                sourceLabel = label,
                sourceType = LyricsSourceType.MANUAL,
                isInstrumental = candidate.isInstrumental,
            )
            AppResult.Success(parsed)
        }

    override suspend fun fetchOnlineLyrics(song: Song, customQuery: String?): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            val baseQuery = buildLyricsQuery(song)
            val effectiveQuery = if (!customQuery.isNullOrBlank()) {
                val parsedCustom = LyricsNormalizer.parseFilename(customQuery)
                LyricsQuery(
                    title = parsedCustom.title.ifBlank { customQuery.trim() },
                    artist = parsedCustom.artist.orEmpty(),
                    album = baseQuery.album,
                    durationSec = baseQuery.durationSec,
                    featuredArtists = parsedCustom.featuredArtists,
                    freeTextFallbackQuery = customQuery.trim(),
                )
            } else {
                baseQuery
            }

            when (val res = lyricsProvider.fetchByTags(effectiveQuery)) {
                is LyricsProviderResult.Found -> {
                    val prefs = prefsProvider()
                    val candidate = res.candidate
                    val content = selectContent(candidate, prefs.preferSyncedLyrics)
                    val synced = !candidate.syncedLyrics.isNullOrBlank() &&
                        (prefs.preferSyncedLyrics || candidate.plainLyrics.isNullOrBlank())
                    val now = nowMsProvider()
                    val cacheKey = buildCacheKey(song, effectiveQuery)
                    cacheStore.upsert(
                        LyricsCacheEntity(
                            cacheKey = cacheKey,
                            songId = song.id,
                            fileUriOrPath = song.contentUri.ifBlank { song.filePath },
                            source = SOURCE_LRCLIB,
                            lrclibId = candidate.id,
                            synced = synced,
                            content = content,
                            instrumental = candidate.isInstrumental,
                            fetchedAt = now,
                            expiresAt = null,
                        ),
                    )
                    val parsed = EnhancedLrcParser.parse(
                        songId = song.id,
                        rawText = content,
                        sourceLabel = if (candidate.isInstrumental) "LRCLIB • Instrumental" else "LRCLIB • ${candidate.trackName}",
                        sourceType = LyricsSourceType.LRCLIB,
                        isInstrumental = candidate.isInstrumental,
                    )
                    localSource.logDebug("songId=${song.id} source=lrclib lrclibId=${candidate.id} score=${"%.3f".format(candidate.matchScore)}")
                    AppResult.Success(parsed)
                }
                is LyricsProviderResult.NotFound -> {
                    AppResult.Error("No confident match found on LRCLIB. Try Search Manually.")
                }
                is LyricsProviderResult.NetworkError -> {
                    AppResult.Error(res.message, res.cause)
                }
            }
        }

    override suspend fun clearLyricsCache(): Int = withContext(dispatchers.io) {
        cacheStore.clearAll()
    }

    override fun observeSongIdsWithLyrics(): Flow<Set<Long>> =
        lyricsCacheDao.observeSongIdsWithLyrics()
            .map { it.toHashSet() }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)

    override fun observeBatchProgress(): Flow<LyricsBatchProgress> = batchProgressFlow.asStateFlow()

    override fun startBatchFetch() {
        if (batchJob?.isActive == true) return
        batchPaused = false
        batchJob = repoScope.launch {
            val allSongs = songDao.getAllSnapshot().map { it.toDomain() }
            if (allSongs.isEmpty()) {
                batchProgressFlow.value = LyricsBatchProgress()
                return@launch
            }
            var foundCount = 0
            var failedCount = 0
            batchProgressFlow.value = LyricsBatchProgress(
                isRunning = true,
                isPaused = false,
                processed = 0,
                total = allSongs.size,
                found = 0,
                failed = 0,
                currentTitle = allSongs.first().title,
            )

            allSongs.forEachIndexed { index, song ->
                while (batchPaused && isActive) {
                    batchProgressFlow.value = batchProgressFlow.value.copy(isPaused = true)
                    delay(250L)
                }
                if (!isActive) return@launch

                batchProgressFlow.value = batchProgressFlow.value.copy(
                    isPaused = false,
                    processed = index,
                    currentTitle = song.title,
                )
                val res = resolveLyricsInternal(
                    song = song,
                    allowOnlineAutoFetch = true,
                    bypassNonManualCache = false,
                )
                if (res != null && !res.isNotFound) {
                    foundCount++
                } else {
                    failedCount++
                }
                batchProgressFlow.value = batchProgressFlow.value.copy(
                    processed = index + 1,
                    found = foundCount,
                    failed = failedCount,
                )
                // Gentle rate limiting for batch requests
                delay(350L)
            }
            batchProgressFlow.value = batchProgressFlow.value.copy(isRunning = false, isPaused = false)
        }
    }

    override fun pauseBatchFetch() {
        batchPaused = true
        batchProgressFlow.value = batchProgressFlow.value.copy(isPaused = true)
    }

    override fun resumeBatchFetch() {
        batchPaused = false
        batchProgressFlow.value = batchProgressFlow.value.copy(isPaused = false)
    }

    override fun cancelBatchFetch() {
        batchJob?.cancel()
        batchJob = null
        batchPaused = false
        batchProgressFlow.value = LyricsBatchProgress()
    }

    internal suspend fun resolveLyricsInternal(
        song: Song,
        allowOnlineAutoFetch: Boolean,
        bypassNonManualCache: Boolean,
    ): LyricsData? {
        val now = nowMsProvider()
        val query = buildLyricsQuery(song)
        val cacheKey = buildCacheKey(song, query)
        val songFileRef = song.contentUri.ifBlank { song.filePath }

        // 1. Cache lookup (Manual always wins and never expires)
        cacheStore.getManualForSong(song.id)?.let { manual ->
            localSource.logDebug("songId=${song.id} source=cache_manual lrclibId=${manual.lrclibId}")
            return EnhancedLrcParser.parse(
                songId = song.id,
                rawText = manual.content,
                sourceLabel = if (manual.instrumental) "Instrumental (Manual)" else "Manual",
                sourceType = LyricsSourceType.MANUAL,
                isInstrumental = manual.instrumental,
                isFromCache = true,
            )
        }

        if (!bypassNonManualCache) {
            val legacyKey = computeCacheKey(query)
            val cached = cacheStore.getByKey(cacheKey)
                ?: cacheStore.getByKey(legacyKey)?.takeIf { it.songId == song.id }
            cached?.let { cachedEntry ->
                val sameFile = cachedEntry.fileUriOrPath.isBlank() || songFileRef.isBlank() || cachedEntry.fileUriOrPath == songFileRef
                val expiresAt = cachedEntry.expiresAt
                val validExpiry = expiresAt == null || expiresAt > now
                val staleWatermark = cachedEntry.source == SOURCE_EMBEDDED &&
                    LyricsNormalizer.isPromoOrWatermarkText(cachedEntry.content)
                if (sameFile && validExpiry && !staleWatermark) {
                    localSource.logDebug("songId=${song.id} source=cache(${cachedEntry.source}) lrclibId=${cachedEntry.lrclibId}")
                    return when (cachedEntry.source) {
                        SOURCE_NEGATIVE -> LyricsData(
                            songId = song.id,
                            isSynchronized = false,
                            lines = emptyList(),
                            rawText = "",
                            sourceLabel = "Not found (cached)",
                            isFromCache = true,
                            isNotFound = true,
                        )
                        else -> EnhancedLrcParser.parse(
                            songId = song.id,
                            rawText = cachedEntry.content,
                            sourceLabel = sourceDisplayLabel(cachedEntry.source, cachedEntry.instrumental),
                            sourceType = mapSourceType(cachedEntry.source),
                            isInstrumental = cachedEntry.instrumental,
                            isFromCache = true,
                        )
                    }
                }
            }

            // Legacy v1 imported lyrics compatibility check
            cacheStore.getLegacyForSong(song.id)?.let { legacy ->
                return EnhancedLrcParser.parse(
                    songId = song.id,
                    rawText = legacy.rawText,
                    sourceLabel = legacy.sourceLabel,
                    sourceType = LyricsSourceType.MANUAL,
                    isFromCache = true,
                )
            }
        }

        // 2. Embedded audio tags (USLT / SYLT / Vorbis LYRICS / UNSYNCEDLYRICS / MP4 ©lyr)
        // Skip promotional site blurbs (e.g. "MassTamilan.com - Download 320kbps...")
        val embeddedText = localSource.readEmbeddedLyrics(song)
            ?.takeUnless { LyricsNormalizer.isPromoOrWatermarkText(it) }
        if (!embeddedText.isNullOrBlank()) {
            val parsed = EnhancedLrcParser.parse(
                songId = song.id,
                rawText = embeddedText,
                sourceLabel = "Embedded tags",
                sourceType = LyricsSourceType.EMBEDDED,
            )
            cacheStore.upsert(
                LyricsCacheEntity(
                    cacheKey = cacheKey,
                    songId = song.id,
                    fileUriOrPath = songFileRef,
                    source = SOURCE_EMBEDDED,
                    lrclibId = null,
                    synced = parsed.isSynchronized,
                    content = embeddedText,
                    instrumental = false,
                    fetchedAt = now,
                    expiresAt = null,
                ),
            )
            localSource.logDebug("songId=${song.id} source=embedded synced=${parsed.isSynchronized} badLines=${parsed.skippedBadLines}")
            return parsed
        }

        // 3. Local sidecar (.lrc case-insensitive, then .txt)
        val sidecar = localSource.readSidecarLyrics(song)
        if (sidecar != null) {
            val (sidecarText, sidecarName) = sidecar
            val parsed = EnhancedLrcParser.parse(
                songId = song.id,
                rawText = sidecarText,
                sourceLabel = sidecarName,
                sourceType = LyricsSourceType.LOCAL_LRC,
            )
            cacheStore.upsert(
                LyricsCacheEntity(
                    cacheKey = cacheKey,
                    songId = song.id,
                    fileUriOrPath = songFileRef,
                    source = SOURCE_LRC,
                    lrclibId = null,
                    synced = parsed.isSynchronized,
                    content = sidecarText,
                    instrumental = false,
                    fetchedAt = now,
                    expiresAt = null,
                ),
            )
            localSource.logDebug("songId=${song.id} source=sidecar synced=${parsed.isSynchronized} badLines=${parsed.skippedBadLines}")
            return parsed
        }

        // 4 & 5. Online lookup via LRCLIB (/api/get then /api/search fallback) if enabled
        val prefs = prefsProvider()
        if (!allowOnlineAutoFetch || !prefs.fetchLyricsOnline) {
            localSource.logDebug("songId=${song.id} source=offline_disabled")
            return LyricsData(
                songId = song.id,
                isSynchronized = false,
                lines = emptyList(),
                rawText = "",
                isNotFound = true,
                isOfflineBlocked = true,
            )
        }

        if (query.title.isBlank() && query.freeTextFallbackQuery.isBlank()) {
            return storeNegativeCache(song, cacheKey, songFileRef, now)
        }

        return when (val result = lyricsProvider.fetchByTags(query)) {
            is LyricsProviderResult.Found -> {
                val candidate = result.candidate
                val chosenContent = selectContent(candidate, prefs.preferSyncedLyrics)
                val synced = !candidate.syncedLyrics.isNullOrBlank() &&
                    (prefs.preferSyncedLyrics || candidate.plainLyrics.isNullOrBlank())
                cacheStore.upsert(
                    LyricsCacheEntity(
                        cacheKey = cacheKey,
                        songId = song.id,
                        fileUriOrPath = songFileRef,
                        source = SOURCE_LRCLIB,
                        lrclibId = candidate.id,
                        synced = synced,
                        content = chosenContent,
                        instrumental = candidate.isInstrumental,
                        fetchedAt = now,
                        expiresAt = null,
                    ),
                )
                localSource.logDebug("songId=${song.id} source=lrclib lrclibId=${candidate.id} score=${"%.3f".format(candidate.matchScore)}")
                EnhancedLrcParser.parse(
                    songId = song.id,
                    rawText = chosenContent,
                    sourceLabel = if (candidate.isInstrumental) "LRCLIB • Instrumental" else "LRCLIB • ${candidate.trackName}",
                    sourceType = LyricsSourceType.LRCLIB,
                    isInstrumental = candidate.isInstrumental,
                )
            }
            is LyricsProviderResult.NotFound -> {
                localSource.logDebug("songId=${song.id} source=not_found")
                storeNegativeCache(song, cacheKey, songFileRef, now)
            }
            is LyricsProviderResult.NetworkError -> {
                localSource.logDebug("songId=${song.id} source=network_error")
                LyricsData(
                    songId = song.id,
                    isSynchronized = false,
                    lines = emptyList(),
                    rawText = "",
                    isNotFound = true,
                    isOfflineBlocked = true,
                )
            }
        }
    }

    private suspend fun storeNegativeCache(
        song: Song,
        cacheKey: String,
        songFileRef: String,
        now: Long,
    ): LyricsData {
        cacheStore.upsert(
            LyricsCacheEntity(
                cacheKey = cacheKey,
                songId = song.id,
                fileUriOrPath = songFileRef,
                source = SOURCE_NEGATIVE,
                lrclibId = null,
                synced = false,
                content = "",
                instrumental = false,
                fetchedAt = now,
                expiresAt = now + NEGATIVE_CACHE_TTL_MS,
            ),
        )
        return LyricsData(
            songId = song.id,
            isSynchronized = false,
            lines = emptyList(),
            rawText = "",
            isNotFound = true,
        )
    }

    internal fun buildLyricsQuery(song: Song): LyricsQuery {
        val rawTitle = LyricsNormalizer.cleanTagMetadata(song.title)
        val rawArtist = LyricsNormalizer.cleanTagMetadata(song.artist)
        val missingTitle = rawTitle.isBlank() ||
            rawTitle.equals("Unknown Title", ignoreCase = true) ||
            rawTitle.equals("Unknown Track", ignoreCase = true)
        val missingArtist = rawArtist.isBlank() ||
            rawArtist.equals("Unknown Artist", ignoreCase = true) ||
            rawArtist.equals("<unknown>", ignoreCase = true) ||
            rawArtist.equals("Various Artists", ignoreCase = true)

        val parsedFile = LyricsNormalizer.parseFilename(song.fileName)
        val effectiveTitle = if (!missingTitle) rawTitle else parsedFile.title
        val candidateArtist = if (!missingArtist) rawArtist else parsedFile.artist.orEmpty()

        // Avoid sending duplicate title text or website junk as artist metadata (e.g. both equal song title)
        val normTitle = LyricsNormalizer.normalizeForMatch(effectiveTitle)
        val normArtist = LyricsNormalizer.normalizeForMatch(candidateArtist, dropVersionTokens = false)
        val effectiveArtist = if (normArtist.isNotBlank() && normArtist == normTitle) "" else candidateArtist

        val cleanedAlbum = LyricsNormalizer.cleanTagMetadata(song.album)
        val effectiveAlbum = cleanedAlbum
            .takeIf {
                it.isNotBlank() &&
                    !it.equals("Unknown Album", ignoreCase = true) &&
                    LyricsNormalizer.normalizeForMatch(it) != normTitle
            }
            .orEmpty()
        val durSec = (song.durationMs / 1000L).toInt().coerceAtLeast(0)
        val fallbackQ = if (effectiveArtist.isBlank() && effectiveTitle.isNotBlank()) effectiveTitle else ""

        return LyricsQuery(
            title = effectiveTitle,
            artist = effectiveArtist,
            album = effectiveAlbum,
            durationSec = durSec,
            featuredArtists = parsedFile.featuredArtists,
            freeTextFallbackQuery = fallbackQ,
        )
    }

    internal fun computeCacheKey(query: LyricsQuery): String {
        val normTitle = LyricsNormalizer.normalizeForMatch(query.title)
        val normArtist = LyricsNormalizer.normalizeForMatch(query.artist, dropVersionTokens = false)
        val normAlbum = LyricsNormalizer.normalizeForMatch(query.album)
        val raw = "$normTitle|$normArtist|$normAlbum|${query.durationSec}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    internal fun buildCacheKey(song: Song, query: LyricsQuery): String {
        // Scope every lyrics_cache key by song.id so two files with matching/empty tags
        // never overwrite each other on the primary key.
        return "song_${song.id}_${computeCacheKey(query)}"
    }

    private fun selectContent(candidate: LyricsSearchCandidate, preferSynced: Boolean): String {
        if (candidate.isInstrumental) return ""
        return if (preferSynced) {
            candidate.syncedLyrics?.takeIf { it.isNotBlank() } ?: candidate.plainLyrics.orEmpty()
        } else {
            candidate.plainLyrics?.takeIf { it.isNotBlank() } ?: candidate.syncedLyrics.orEmpty()
        }
    }

    private fun sourceDisplayLabel(source: String, instrumental: Boolean): String = when {
        instrumental -> "Instrumental"
        source == SOURCE_EMBEDDED -> "Embedded tags"
        source == SOURCE_LRC -> "Local .lrc"
        source == SOURCE_LRCLIB -> "LRCLIB"
        source == SOURCE_MANUAL -> "Manual"
        else -> ""
    }

    private fun mapSourceType(source: String): LyricsSourceType = when (source) {
        SOURCE_EMBEDDED -> LyricsSourceType.EMBEDDED
        SOURCE_LRC -> LyricsSourceType.LOCAL_LRC
        SOURCE_LRCLIB -> LyricsSourceType.LRCLIB
        SOURCE_MANUAL -> LyricsSourceType.MANUAL
        else -> LyricsSourceType.NONE
    }

    private fun resolveDisplayName(uri: android.net.Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private class AndroidLyricsLocalSource(
        private val context: Context,
        private val preferencesDataSource: YaazhPreferencesDataSource,
    ) : LyricsLocalSource {

        @OptIn(UnstableApi::class)
        override suspend fun readEmbeddedLyrics(song: Song): String? {
            val streamFn: () -> java.io.InputStream? = {
                when {
                    song.filePath.startsWith("/") && PathValidator.isSafeLocalFile(song.filePath) -> {
                        File(song.filePath).takeIf { it.exists() && it.isFile }?.inputStream()
                    }
                    song.contentUri.isNotBlank() -> {
                        runCatching { context.contentResolver.openInputStream(song.contentUri.toUri()) }.getOrNull()
                    }
                    else -> null
                }
            }
            val direct = EmbeddedLyricsReader.readEmbeddedLyrics(
                streamProvider = streamFn,
                formatHint = song.audioFormat,
                fileNameHint = song.fileName,
            )
            if (!direct.isNullOrBlank()) return direct

            if (FfmpegNativeBridge.isLibraryLoaded && song.contentUri.isNotBlank()) {
                val uri = song.contentUri.toUri()
                val ds = DefaultDataSource.Factory(context).createDataSource()
                val probed = FfmpegStreamBridge(ds, uri).use { bridge ->
                    FfmpegNativeBridge.probeMetadata(bridge)
                }
                val embedded = probed?.lyrics?.takeIf { it.isNotBlank() }
                if (embedded != null) return embedded
            }
            return null
        }

        override suspend fun readSidecarLyrics(song: Song): Pair<String, String>? {
            if (song.filePath.startsWith("/") && PathValidator.isSafeLocalFile(song.filePath)) {
                val audioFile = File(song.filePath)
                val baseName = audioFile.nameWithoutExtension
                val parent = audioFile.parentFile
                if (parent != null && parent.isDirectory) {
                    val files = parent.listFiles()
                    if (files != null) {
                        val sidecar = files.firstOrNull { f ->
                            f.isFile && f.length() in 1..MAX_SIDECAR_BYTES &&
                                f.name.equals("$baseName.lrc", ignoreCase = true)
                        } ?: files.firstOrNull { f ->
                            f.isFile && f.length() in 1..MAX_SIDECAR_BYTES &&
                                f.name.equals("$baseName.txt", ignoreCase = true)
                        }
                        if (sidecar != null) {
                            val bytes = runCatching { sidecar.readBytes() }.getOrNull()
                            if (bytes != null) {
                                val decoded = EnhancedLrcParser.decodeBytes(bytes)
                                decoded.takeIf { it.isNotBlank() }?.let { return it to sidecar.name }
                            }
                        }
                    }
                }
            }
            return readSafSidecarLyrics(song)
        }

        private suspend fun readSafSidecarLyrics(song: Song): Pair<String, String>? {
            val contentUriStr = song.contentUri.ifBlank { song.filePath }
            if (!contentUriStr.startsWith("content://")) return null
            val songUri = runCatching { contentUriStr.toUri() }.getOrNull() ?: return null
            val displayName = song.fileName.ifBlank {
                runCatching {
                    context.contentResolver.query(songUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }.getOrNull().orEmpty()
            }
            val baseName = displayName.substringBeforeLast('.', displayName)
            if (baseName.isBlank()) return null

            val safTreeUris = runCatching {
                preferencesDataSource.safTreeUris.first()
            }.getOrDefault(emptySet())
            val songDocId = runCatching { DocumentsContract.getDocumentId(songUri) }.getOrNull()

            for (treeStr in safTreeUris) {
                val treeUri = runCatching { treeStr.toUri() }.getOrNull() ?: continue
                val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: continue
                val parentDoc = resolveSafParentDir(
                    rootDoc = rootDoc,
                    treeUri = treeUri,
                    songUri = songUri,
                    songDocId = songDocId,
                ) ?: continue
                val children = parentDoc.listFiles()
                val match = selectSidecarDocument(children, baseName) ?: continue
                val bytes = runCatching {
                    context.contentResolver.openInputStream(match.uri)?.use { stream ->
                        readStreamWithLimit(stream, MAX_SIDECAR_BYTES)
                    }
                }.getOrNull() ?: continue
                val decoded = EnhancedLrcParser.decodeBytes(bytes)
                if (decoded.isNotBlank()) {
                    return decoded to (match.name ?: "$baseName.lrc")
                }
            }
            return null
        }

        private fun resolveSafParentDir(
            rootDoc: DocumentFile,
            treeUri: android.net.Uri,
            songUri: android.net.Uri,
            songDocId: String?,
        ): DocumentFile? {
            if (songDocId != null) {
                val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                if (treeDocId != null) {
                    val relSegments = extractSafParentSegments(treeDocId, songDocId)
                    if (relSegments != null) {
                        var current: DocumentFile = rootDoc
                        var walked = true
                        for (seg in relSegments) {
                            val next = current.findFile(seg)
                            if (next != null && next.isDirectory) {
                                current = next
                            } else {
                                walked = false
                                break
                            }
                        }
                        if (walked) return current
                    }
                }
            }
            val songTreePrefix = songUri.toString().substringBefore("/document/", "")
            val treePrefix = treeUri.toString().substringBefore("/document/", "")
            if (songTreePrefix.isNotBlank() && songTreePrefix == treePrefix) {
                return findParentDocumentBounded(rootDoc, songUri.toString(), maxDepth = 3)
            }
            return null
        }

        private fun findParentDocumentBounded(
            dir: DocumentFile,
            targetUri: String,
            maxDepth: Int,
        ): DocumentFile? {
            if (maxDepth < 0) return null
            for (child in dir.listFiles()) {
                if (child.isFile && child.uri.toString() == targetUri) {
                    return dir
                }
            }
            if (maxDepth == 0) return null
            for (child in dir.listFiles()) {
                if (child.isDirectory) {
                    findParentDocumentBounded(child, targetUri, maxDepth - 1)?.let { return it }
                }
            }
            return null
        }

        private fun selectSidecarDocument(children: Array<DocumentFile>, baseName: String): DocumentFile? {
            var txtFallback: DocumentFile? = null
            for (doc in children) {
                if (!doc.isFile) continue
                val name = doc.name ?: continue
                if (doc.length() !in 1..MAX_SIDECAR_BYTES) continue
                if (name.equals("$baseName.lrc", ignoreCase = true)) return doc
                if (txtFallback == null && name.equals("$baseName.txt", ignoreCase = true)) {
                    txtFallback = doc
                }
            }
            return txtFallback
        }

        override fun logDebug(message: String) {
            runCatching { android.util.Log.d("YaazhLyrics", message) }
        }
    }

    companion object {
        const val SOURCE_EMBEDDED = "embedded"
        const val SOURCE_LRC = "lrc"
        const val SOURCE_LRCLIB = "lrclib"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_NEGATIVE = "negative"
        const val NEGATIVE_CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        const val MAX_LRC_IMPORT_BYTES = 1024 * 1024
        const val MAX_SIDECAR_BYTES = 512_000

        internal fun extractSafParentSegments(treeDocId: String, fileDocId: String): List<String>? {
            val relative = when {
                treeDocId.endsWith(":") && fileDocId.startsWith(treeDocId) ->
                    fileDocId.removePrefix(treeDocId)
                fileDocId.startsWith("$treeDocId/") ->
                    fileDocId.removePrefix("$treeDocId/")
                else -> return null
            }.trim('/')
            val parts = relative.split('/').filter { it.isNotEmpty() }
            return if (parts.isEmpty()) null else parts.dropLast(1)
        }

        internal fun readStreamWithLimit(
            stream: java.io.InputStream,
            maxBytes: Int = MAX_LRC_IMPORT_BYTES,
        ): ByteArray? {
            val buf = ByteArray(8192)
            val out = java.io.ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }
}

object LrcParser {
    fun parse(songId: Long, rawText: String, sourceLabel: String = ""): LyricsData =
        EnhancedLrcParser.parse(songId, rawText, sourceLabel)

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int =
        EnhancedLrcParser.findActiveLineIndex(lines, positionMs)
}

object LrcQueryBuilder {
    fun cleanFileNameQuery(rawName: String): String {
        val parsed = LyricsNormalizer.parseFilename(rawName)
        return listOfNotNull(parsed.artist, parsed.title.takeIf { it.isNotBlank() })
            .joinToString(" - ")
    }
}
