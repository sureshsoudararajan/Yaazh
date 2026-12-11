package com.sureshsoudararajan.yaazh.data.repository

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.DistributionCapabilities
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.database.dao.PlaybackHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongStatsDao
import com.sureshsoudararajan.yaazh.core.database.entity.PlaybackHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.datastore.LastPlaybackSession
import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.FolderItem
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.PlaybackStats
import com.sureshsoudararajan.yaazh.core.model.ScanProgress
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.data.scanner.MusicLibraryScanner
import com.sureshsoudararajan.yaazh.domain.repository.DeleteSongsResult
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val songStatsDao: SongStatsDao,
    private val playbackHistoryDao: PlaybackHistoryDao,
    private val scanner: MusicLibraryScanner,
    private val preferencesDataSource: YaazhPreferencesDataSource,
    private val dispatchers: DispatcherProvider,
    private val playbackController: PlaybackController,
    private val distributionCapabilities: DistributionCapabilities,
) : LibraryRepository {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val _scanProgress = MutableStateFlow(ScanProgress())
    private val restoreMutex = Mutex()
    private val pendingAutoPlayOverride = AtomicBoolean(false)
    private val scanningFlag = AtomicBoolean(false)
    private sealed interface PlaybackSessionEvent {
        data class Save(val songId: Long, val posMs: Long, val queueIds: List<Long>?) : PlaybackSessionEvent
        data object Clear : PlaybackSessionEvent
    }

    private val historyEvents = Channel<PlaybackHistoryEvent>(Channel.UNLIMITED)
    private val sessionEvents = Channel<PlaybackSessionEvent>(Channel.UNLIMITED)
    private val historyTracker = PlaybackHistorySessionTracker(
        songExists = { id -> songDao.getById(id) != null },
        incrementPlayCount = { songId, now -> songStatsDao.incrementPlayCount(songId, now) },
        insertHistory = { songId, playedAtMs, listenedMs ->
            playbackHistoryDao.insert(
                PlaybackHistoryEntity(
                    songId = songId,
                    playedAtMs = playedAtMs,
                    durationListenedMs = listenedMs,
                ),
            )
        },
        addRowListeningTime = { rowId, deltaMs ->
            playbackHistoryDao.addListeningTime(rowId, deltaMs)
        },
    )

    init {
        scope.launch {
            for (event in historyEvents) {
                try {
                    when (event) {
                        is PlaybackHistoryEvent.Record ->
                            historyTracker.recordPlayback(event.songId, event.listenedMs, event.timestampMs)
                        is PlaybackHistoryEvent.AddTime ->
                            historyTracker.addListeningTime(event.songId, event.deltaMs, event.timestampMs)
                    }
                } finally {
                    when (event) {
                        is PlaybackHistoryEvent.Record -> event.ack?.complete(Unit)
                        is PlaybackHistoryEvent.AddTime -> event.ack?.complete(Unit)
                    }
                }
            }
        }
        scope.launch {
            for (event in sessionEvents) {
                when (event) {
                    is PlaybackSessionEvent.Save ->
                        preferencesDataSource.saveLastPlaybackPosition(event.songId, event.posMs, event.queueIds)
                    PlaybackSessionEvent.Clear ->
                        preferencesDataSource.clearLastPlaybackPosition()
                }
            }
        }
        playbackController.setPlaybackCallbacks(
            onRecorded = { song, listenedMs ->
                if (song.id > 0L) {
                    historyEvents.trySend(
                        PlaybackHistoryEvent.Record(
                            songId = song.id,
                            listenedMs = listenedMs,
                            timestampMs = System.currentTimeMillis(),
                        ),
                    )
                }
            },
            onPositionSave = { songId, posMs, queueIds ->
                if (songId > 0L) {
                    sessionEvents.trySend(PlaybackSessionEvent.Save(songId, posMs, queueIds))
                }
            },
            onSessionCleared = {
                sessionEvents.trySend(PlaybackSessionEvent.Clear)
            },
            onListeningTime = { songId, deltaMs ->
                if (songId > 0L && deltaMs > 0L) {
                    historyEvents.trySend(
                        PlaybackHistoryEvent.AddTime(
                            songId = songId,
                            deltaMs = deltaMs,
                            timestampMs = System.currentTimeMillis(),
                        ),
                    )
                }
            },
        )
    }

    override fun observeSongs(sortOrder: SortOrder): Flow<List<Song>> {
        val source = when (sortOrder) {
            SortOrder.TITLE_ASC -> songDao.observeAllByTitleAsc()
            SortOrder.TITLE_DESC -> songDao.observeAllByTitleDesc()
            SortOrder.ARTIST_ASC -> songDao.observeAllByArtistAsc()
            SortOrder.ALBUM_ASC -> songDao.observeAllByAlbumAsc()
            SortOrder.DURATION_DESC -> songDao.observeAllByDurationDesc()
            SortOrder.DATE_ADDED_DESC -> songDao.observeAllByDateAddedDesc()
            SortOrder.PLAY_COUNT_DESC -> songDao.observeAllByPlayCountDesc()
            SortOrder.YEAR_DESC -> songDao.observeAllByYearDesc()
            SortOrder.SIZE_DESC -> songDao.observeAllBySizeDesc()
        }
        return source.map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)
    }

    override fun observeAlbums(): Flow<List<Album>> =
        songDao.observeAlbums().map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeArtists(): Flow<List<Artist>> =
        songDao.observeArtists().map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeGenres(): Flow<List<Genre>> =
        songDao.observeGenres().map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeFolders(): Flow<List<FolderItem>> =
        songDao.observeAllByTitleAsc().map { rows ->
            rows.groupBy { row ->
                extractFolderKey(row.song)
            }.map { (folderPath, items) ->
                val isSaf = !folderPath.startsWith("/")
                val displayName = if (isSaf) {
                    folderPath.substringAfterLast('/').substringAfterLast(':').ifBlank { folderPath }
                } else {
                    folderPath.substringAfterLast('/').ifBlank { "/" }
                }
                FolderItem(
                    path = folderPath,
                    displayName = displayName,
                    songCount = items.size,
                    totalSizeBytes = items.sumOf { it.song.fileSizeBytes },
                    isSafUri = isSaf,
                )
            }.sortedBy { it.displayName.lowercase() }
        }.flowOn(dispatchers.default)

    override fun observeRecentlyAdded(limit: Int): Flow<List<Song>> =
        songDao.observeRecentlyAdded(limit).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeRecentlyPlayed(limit: Int): Flow<List<Song>> =
        songDao.observeRecentlyPlayed(limit).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeMostPlayed(limit: Int): Flow<List<Song>> =
        songDao.observeMostPlayed(limit).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeFavorites(): Flow<List<Song>> =
        songDao.observeFavorites().map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeDownloads(): Flow<List<Song>> =
        songDao.observeDownloads().map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeLargeFiles(minSizeBytes: Long): Flow<List<Song>> =
        songDao.observeLargeFiles(minSizeBytes).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeSongsByAlbum(albumId: Long): Flow<List<Song>> =
        songDao.observeSongsByAlbum(albumId).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeSongsByArtist(artistId: Long): Flow<List<Song>> =
        songDao.observeSongsByArtist(artistId).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeAlbumsByArtist(artistId: Long): Flow<List<Album>> =
        songDao.observeAlbumsByArtist(artistId).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeSongsByGenre(genre: String): Flow<List<Song>> =
        songDao.observeSongsByGenre(genre).map { list -> list.map { it.toDomain() } }.flowOn(dispatchers.default)

    override fun observeSongsByFolder(folderPath: String): Flow<List<Song>> =
        if (folderPath.startsWith("/")) {
            val normalized = if (folderPath == "/") "" else folderPath.trimEnd('/')
            val escaped = escapeSqlLike(normalized)
            songDao.observeSongsByFolderPrefix(escaped)
                .map { list -> list.map { it.toDomain() } }
                .flowOn(dispatchers.default)
        } else {
            songDao.observeAllByTitleAsc()
                .map { rows ->
                    rows.filter { !it.song.filePath.startsWith("/") && extractFolderKey(it.song) == folderPath }
                        .map { it.toDomain() }
                }
                .flowOn(dispatchers.default)
        }

    private fun extractFolderKey(entity: SongEntity): String {
        val p = entity.filePath
        if (p.startsWith("/")) {
            return p.substringBeforeLast('/', "/").ifBlank { "/" }
        }
        val decodedUri = Uri.decode(entity.contentUri)
        return decodedUri.substringBeforeLast('/', decodedUri)
    }

    private fun escapeSqlLike(value: String): String =
        value
            .replace("!", "!!")
            .replace("%", "!%")
            .replace("_", "!_")

    override fun observeScanProgress(): Flow<ScanProgress> = _scanProgress.asStateFlow()

    override fun observePlaybackStats(): Flow<PlaybackStats> = combine(
        playbackHistoryDao.observeTotalPlays(),
        playbackHistoryDao.observeTotalListeningTimeMs(),
        songDao.observeSongCount(),
        songDao.observeTotalStorageBytes(),
        songDao.observeMostPlayed(10),
    ) { plays, listenMs, totalSongs, totalBytes, topSongsEntities ->
        val topSongs = topSongsEntities.map { it.toDomain() }
        val topArtists = topSongs.groupBy { it.artist }.map { (name, songs) ->
            Artist(
                id = songs.first().artistId,
                name = name,
                albumCount = songs.map { it.albumId }.distinct().size,
                songCount = songs.sumOf { it.playCount },
                artworkUri = songs.firstOrNull { it.artworkUri != null }?.artworkUri,
            )
        }.sortedByDescending { it.songCount }
        val topAlbums = topSongs.groupBy { it.albumId }.map { (albumId, songs) ->
            Album(
                id = albumId,
                name = songs.first().album,
                artist = songs.first().artist,
                artistId = songs.first().artistId,
                songCount = songs.sumOf { it.playCount },
                artworkUri = songs.firstOrNull { it.artworkUri != null }?.artworkUri,
            )
        }.sortedByDescending { it.songCount }

        PlaybackStats(
            totalSongsPlayed = plays,
            totalListeningTimeMs = listenMs,
            totalSongsInLibrary = totalSongs,
            totalStorageBytes = totalBytes,
            topArtists = topArtists,
            topAlbums = topAlbums,
            topSongs = topSongs,
        )
    }.flowOn(dispatchers.default)

    override fun observeSongById(songId: Long): Flow<Song?> =
        songDao.observeById(songId).map { it?.toDomain() }.flowOn(dispatchers.default)

    override fun observeSongCount(): Flow<Int> = songDao.observeSongCount()

    override suspend fun getSongById(songId: Long): Song? = withContext(dispatchers.io) {
        val entity = songDao.getById(songId) ?: return@withContext null
        val stats = songStatsDao.getBySongId(songId)
        entity.toDomain(
            playCount = stats?.playCount ?: 0,
            lastPlayedMs = stats?.lastPlayedMs ?: 0L,
        )
    }

    override suspend fun restoreLastPlayback(autoPlayOverride: Boolean?): Boolean = withContext(dispatchers.io) {
        if (autoPlayOverride == true) {
            pendingAutoPlayOverride.set(true)
        }
        restoreMutex.withLock {
            val prefs = preferencesDataSource.playbackPreferences.first()
            val forcePlay = (autoPlayOverride == true) || pendingAutoPlayOverride.getAndSet(false)
            val effectiveAutoPlay = forcePlay || (autoPlayOverride ?: prefs.resumeOnStartup)
            if (!forcePlay && !prefs.rememberLastPosition && !prefs.resumeOnStartup) {
                return@withLock false
            }
            if (playbackController.playbackState.value.queue.isNotEmpty()) {
                if (effectiveAutoPlay) {
                    playbackController.play()
                }
                return@withLock true
            }
            val session = preferencesDataSource.getLastPlaybackSession()
            val songs = songDao.observeAllByTitleAsc().first().map { it.toDomain() }
            val (restoredQueue, startIdx) = reconstructRestoredQueue(session, songs) ?: return@withLock false
            val clampedPos = if (forcePlay || prefs.rememberLastPosition) {
                val maxDur = restoredQueue[startIdx].durationMs
                if (maxDur > 0L) session.positionMs.coerceIn(0L, maxDur) else session.positionMs.coerceAtLeast(0L)
            } else {
                0L
            }
            playbackController.restoreSessionQueue(
                songs = restoredQueue,
                startIndex = startIdx,
                positionMs = clampedPos,
                autoPlay = effectiveAutoPlay,
            )
            true
        }
    }

    override suspend fun scanLibrary(forceRebuild: Boolean) {
        withContext(dispatchers.io) {
            executeSingleFlightScan(
                lock = scanningFlag,
                onStart = { _scanProgress.value = ScanProgress(isScanning = true) },
                onCancelled = { _scanProgress.value = ScanProgress(isScanning = false) },
                onError = { err ->
                    _scanProgress.value = ScanProgress(
                        isScanning = false,
                        errorMessage = err.localizedMessage ?: "Library scan failed",
                    )
                },
            ) {
                val excluded = preferencesDataSource.excludedFolders.first()
                val safUris = preferencesDataSource.safTreeUris.first()
                // Always snapshot existing rows so even forceRebuild updates in-place instead of
                // clearing the table and cascading-deleting playlists, lyrics, stats, and history.
                val existingByUri = songDao.getAllSnapshot().associateBy { it.contentUri }

                val mediaCandidates = scanner.queryMediaStoreCandidates(excluded)
                val safCandidates = scanner.querySafCandidates(safUris, excluded)
                val combined = (mediaCandidates + safCandidates).distinctBy { it.contentUri }

                val total = combined.size
                val pendingInserts = mutableListOf<SongEntity>()
                val pendingUpdates = mutableListOf<SongEntity>()

                combined.forEachIndexed { idx, candidate ->
                    val existing = existingByUri[candidate.contentUri]
                    val unchanged = existing != null &&
                        !forceRebuild &&
                        existing.dateModifiedSec == candidate.dateModifiedSec &&
                        existing.fileSizeBytes == candidate.fileSizeBytes

                    if (!unchanged) {
                        val enriched = scanner.enrichCandidate(candidate, existing)
                        if (existing != null) {
                            pendingUpdates += enriched
                        } else {
                            pendingInserts += enriched
                        }
                        if (pendingInserts.size + pendingUpdates.size >= SCAN_BATCH_SIZE) {
                            songDao.applyScanBatch(pendingInserts.toList(), pendingUpdates.toList())
                            pendingInserts.clear()
                            pendingUpdates.clear()
                        }
                    } else if (existing != null &&
                        existing.artworkUri?.startsWith("content://media/external/audio/albumart/") == true &&
                        existing.artworkUri != candidate.artworkUri
                    ) {
                        // Clear stale MediaStore albumart URIs from prior scans once verified missing/invalid.
                        pendingUpdates += existing.copy(artworkUri = candidate.artworkUri)
                        if (pendingInserts.size + pendingUpdates.size >= SCAN_BATCH_SIZE) {
                            songDao.applyScanBatch(pendingInserts.toList(), pendingUpdates.toList())
                            pendingInserts.clear()
                            pendingUpdates.clear()
                        }
                    }

                    if (idx % 10 == 0 || idx == total - 1) {
                        _scanProgress.value = _scanProgress.value.copy(
                            scannedCount = idx + 1,
                            totalCount = total,
                            currentFile = candidate.displayName,
                        )
                    }
                }

                if (pendingInserts.isNotEmpty() || pendingUpdates.isNotEmpty()) {
                    songDao.applyScanBatch(pendingInserts.toList(), pendingUpdates.toList())
                    pendingInserts.clear()
                    pendingUpdates.clear()
                }

                val removed = if (combined.isEmpty()) {
                    // Guard against wiping the library when MediaStore/SAF returns empty
                    // (e.g., revoked audio permission or temporarily unmounted storage).
                    0
                } else {
                    val validSet = combined.mapTo(HashSet(combined.size)) { it.contentUri }
                    val missingIds = existingByUri.values
                        .filter { it.contentUri !in validSet }
                        .map { it.id }
                    if (missingIds.isNotEmpty()) {
                        missingIds.chunked(500).sumOf { songDao.deleteByIds(it) }
                    } else {
                        0
                    }
                }
                val duplicates = findDuplicates().size
                _scanProgress.value = ScanProgress(
                    isScanning = false,
                    scannedCount = total,
                    totalCount = total,
                    duplicatesFound = duplicates,
                    missingRemoved = removed,
                )
            }
        }
    }

    override suspend fun toggleFavorite(songId: Long) = withContext(dispatchers.io) {
        songDao.toggleFavorite(songId)
        songDao.getById(songId)?.toDomain()?.let { playbackController.updateSongInQueue(it) }
        Unit
    }

    override suspend fun setFavorite(songIds: List<Long>, favorite: Boolean) = withContext(dispatchers.io) {
        if (songIds.isNotEmpty()) {
            songIds.chunked(500).forEach { songDao.setFavorite(it, favorite) }
            songIds.forEach { id ->
                songDao.getById(id)?.toDomain()?.let { playbackController.updateSongInQueue(it) }
            }
        }
    }

    override suspend fun setRating(songId: Long, rating: Int) = withContext(dispatchers.io) {
        songDao.setRating(songId, rating.coerceIn(0, 5))
    }

    override suspend fun recordPlayback(songId: Long, listenedMs: Long) = withContext(dispatchers.io) {
        if (songId <= 0L) return@withContext
        val ack = CompletableDeferred<Unit>()
        historyEvents.send(PlaybackHistoryEvent.Record(songId, listenedMs, System.currentTimeMillis(), ack))
        ack.await()
    }

    override suspend fun addListeningTime(songId: Long, deltaMs: Long) = withContext(dispatchers.io) {
        if (songId <= 0L || deltaMs <= 0L) return@withContext
        val ack = CompletableDeferred<Unit>()
        historyEvents.send(PlaybackHistoryEvent.AddTime(songId, deltaMs, System.currentTimeMillis(), ack))
        ack.await()
    }

    override suspend fun renameSongFile(songId: Long, newFileName: String): AppResult<Song> =
        withContext(dispatchers.io) {
            val entity = songDao.getById(songId) ?: return@withContext AppResult.Error("Song not found")
            val sanitized = PathValidator.sanitizeFileName(newFileName)
            val uri = entity.contentUri.toUri()
            val isSafDoc = uri.authority == "com.android.externalstorage.documents"

            if (isSafDoc) {
                val doc = DocumentFile.fromSingleUri(context, uri)
                val oldName = doc?.name ?: ""
                val ext = PathValidator.extractExtension(oldName)
                val targetName = buildRenamedTargetName(sanitized, ext)
                val suspension = playbackController.suspendIfPlayingSong(entity.id)
                var renamedSong: Song? = null
                try {
                    if (doc != null && doc.renameTo(targetName)) {
                        val updated = entity.copy(
                            title = deriveTitleFromRename(targetName, ext),
                            contentUri = doc.uri.toString(),
                            filePath = doc.uri.toString(),
                        )
                        songDao.update(updated)
                        val domainSong = updated.toDomain()
                        renamedSong = domainSong
                        playbackController.resumeAfterFileMutation(domainSong, suspension)
                        return@withContext AppResult.Success(domainSong)
                    }
                } finally {
                    if (renamedSong == null && suspension != null) {
                        playbackController.resumeAfterFileMutation(entity.toDomain(), suspension)
                    }
                }
            }

            if (entity.filePath.startsWith("/") && PathValidator.isSafeLocalFile(entity.filePath)) {
                val oldFile = File(entity.filePath)
                val ext = PathValidator.extractExtension(oldFile.name)
                val targetName = buildRenamedTargetName(sanitized, ext)
                val newFile = File(oldFile.parentFile, targetName)
                if (oldFile.exists()) {
                    val suspension = playbackController.suspendIfPlayingSong(entity.id)
                    var renamedSong: Song? = null
                    try {
                        if (oldFile.renameTo(newFile)) {
                            runCatching {
                                val values = ContentValues().apply {
                                    put(MediaStore.MediaColumns.DISPLAY_NAME, targetName)
                                }
                                context.contentResolver.update(uri, values, null, null)
                            }
                            MediaScannerConnection.scanFile(
                                context,
                                arrayOf(oldFile.absolutePath, newFile.absolutePath),
                                null,
                                null,
                            )
                            val updated = entity.copy(
                                filePath = newFile.absolutePath,
                                title = deriveTitleFromRename(targetName, ext),
                            )
                            songDao.update(updated)
                            val domainSong = updated.toDomain()
                            renamedSong = domainSong
                            playbackController.resumeAfterFileMutation(domainSong, suspension)
                            return@withContext AppResult.Success(domainSong)
                        }
                    } finally {
                        if (renamedSong == null && suspension != null) {
                            playbackController.resumeAfterFileMutation(entity.toDomain(), suspension)
                        }
                    }
                }
            }

            // Fallback: MediaStore DISPLAY_NAME update on Android 10+ when app owns or has access
            val fallbackExt = PathValidator.extractExtension(entity.filePath.ifBlank { entity.title })
            val fallbackTargetName = buildRenamedTargetName(sanitized, fallbackExt)
            val suspension = playbackController.suspendIfPlayingSong(entity.id)
            var fallbackRenamedSong: Song? = null
            try {
                val mediastoreRenamed = runCatching {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fallbackTargetName)
                    }
                    context.contentResolver.update(uri, values, null, null) > 0
                }.getOrDefault(false)

                if (mediastoreRenamed) {
                    val updatedFilePath = if (entity.filePath.startsWith("/")) {
                        val parent = File(entity.filePath).parentFile
                        if (parent != null) File(parent, fallbackTargetName).absolutePath else entity.filePath
                    } else {
                        entity.filePath
                    }
                    val updated = entity.copy(
                        filePath = updatedFilePath,
                        title = deriveTitleFromRename(fallbackTargetName, fallbackExt),
                    )
                    songDao.upsert(updated)
                    val domainSong = updated.toDomain()
                    fallbackRenamedSong = domainSong
                    playbackController.resumeAfterFileMutation(domainSong, suspension)
                    return@withContext AppResult.Success(domainSong)
                }
            } finally {
                if (fallbackRenamedSong == null && suspension != null) {
                    playbackController.resumeAfterFileMutation(entity.toDomain(), suspension)
                }
            }

            AppResult.Error(
                if (distributionCapabilities.supportsAllFilesAccess) {
                    "Allow All Files Access or SAF folder write permission to rename this file."
                } else {
                    "Grant SAF folder write permission in Library to rename this file."
                },
            )
        }

    override suspend fun deleteSongs(songIds: List<Long>): DeleteSongsResult = withContext(dispatchers.io) {
        if (songIds.isEmpty()) return@withContext DeleteSongsResult.Deleted(0)
        var deletedCount = 0
        val successfullyRemovedIds = mutableListOf<Long>()
        val pendingMediaStoreUris = mutableListOf<Uri>()
        val pendingMediaStoreIds = mutableListOf<Long>()
        var api29Sender: android.content.IntentSender? = null
        var api29SongId: Long? = null
        val deferredApi29Ids = mutableListOf<Long>()
        val hasAllFilesAccess = distributionCapabilities.supportsAllFilesAccess &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager()

        for (id in songIds) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && api29Sender != null) {
                deferredApi29Ids += id
                continue
            }
            val entity = songDao.getById(id) ?: continue
            val uri = entity.contentUri.toUri()
            val isSafDoc = uri.authority == "com.android.externalstorage.documents"

            var deletedDirect = false
            if (isSafDoc) {
                deletedDirect = runCatching {
                    DocumentFile.fromSingleUri(context, uri)?.delete() == true
                }.getOrDefault(false)
            } else if (hasAllFilesAccess && entity.filePath.startsWith("/") && PathValidator.isSafeLocalFile(entity.filePath)) {
                val f = File(entity.filePath)
                if (!f.exists() || f.delete()) {
                    deletedDirect = true
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    MediaScannerConnection.scanFile(context, arrayOf(entity.filePath), null, null)
                }
            } else {
                try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) {
                        deletedDirect = true
                    } else if (entity.filePath.startsWith("/") && PathValidator.isSafeLocalFile(entity.filePath)) {
                        deletedDirect = File(entity.filePath).delete()
                    }
                } catch (sec: SecurityException) {
                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException) {
                        api29Sender = sec.userAction.actionIntent.intentSender
                        api29SongId = id
                    }
                } catch (_: Throwable) {
                }
            }

            if (deletedDirect) {
                deletedCount++
                successfullyRemovedIds += id
            } else if (!isSafDoc && entity.contentUri.startsWith("content://media/")) {
                pendingMediaStoreUris += uri
                pendingMediaStoreIds += id
            }
        }

        if (successfullyRemovedIds.isNotEmpty()) {
            successfullyRemovedIds.chunked(500).forEach { chunk ->
                songDao.deleteByIds(chunk)
            }
            playbackController.removeSongIdsFromQueue(successfullyRemovedIds.toSet())
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && pendingMediaStoreUris.isNotEmpty()) {
            val sender = runCatching {
                MediaStore.createDeleteRequest(context.contentResolver, pendingMediaStoreUris).intentSender
            }.getOrNull()
            if (sender != null) {
                return@withContext DeleteSongsResult.RequiresConfirmation(
                    intentSender = sender,
                    pendingSongIds = pendingMediaStoreIds,
                )
            }
        } else if (api29Sender != null && api29SongId != null) {
            return@withContext DeleteSongsResult.RequiresConfirmation(
                intentSender = api29Sender!!,
                pendingSongIds = listOf(api29SongId!!),
                deferredSongIds = deferredApi29Ids,
            )
        }

        if (deletedCount == 0) {
            DeleteSongsResult.Error(
                "Could not delete the selected audio file(s). Grant write access for SAF folders or confirm deletion when prompted.",
            )
        } else {
            DeleteSongsResult.Deleted(deletedCount)
        }
    }

    override suspend fun confirmSongsDeleted(songIds: List<Long>): Int = withContext(dispatchers.io) {
        if (songIds.isEmpty()) return@withContext 0
        val confirmedIds = if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            // Android 10 RecoverableSecurityException grants consent for the URI; the app must execute delete().
            songIds.filter { id ->
                val entity = songDao.getById(id) ?: return@filter false
                runCatching {
                    context.contentResolver.delete(entity.contentUri.toUri(), null, null) > 0
                }.getOrDefault(false) || (
                    entity.filePath.startsWith("/") && !File(entity.filePath).exists()
                )
            }
        } else {
            songIds
        }
        if (confirmedIds.isEmpty()) return@withContext 0
        val removed = confirmedIds.chunked(500).sumOf { songDao.deleteByIds(it) }
        playbackController.removeSongIdsFromQueue(confirmedIds.toSet())
        removed
    }

    override suspend fun findDuplicates(): List<List<Song>> = withContext(dispatchers.io) {
        songDao.getAllSnapshot()
            .groupBy { it.fileHash }
            .values
            .filter { it.size > 1 }
            .map { group -> group.map { it.toDomain() } }
    }

    private sealed interface PlaybackHistoryEvent {
        data class Record(
            val songId: Long,
            val listenedMs: Long,
            val timestampMs: Long,
            val ack: CompletableDeferred<Unit>? = null,
        ) : PlaybackHistoryEvent

        data class AddTime(
            val songId: Long,
            val deltaMs: Long,
            val timestampMs: Long,
            val ack: CompletableDeferred<Unit>? = null,
        ) : PlaybackHistoryEvent
    }

    private companion object {
        const val SCAN_BATCH_SIZE = 250
    }
}

internal class PlaybackHistorySessionTracker(
    private val songExists: suspend (Long) -> Boolean,
    private val incrementPlayCount: suspend (Long, Long) -> Unit,
    private val insertHistory: suspend (songId: Long, playedAtMs: Long, listenedMs: Long) -> Long,
    private val addRowListeningTime: suspend (rowId: Long, deltaMs: Long) -> Unit,
) {
    private var lastHistorySongId: Long = 0L
    private var lastHistoryRowId: Long = 0L

    suspend fun recordPlayback(songId: Long, listenedMs: Long, timestampMs: Long) {
        if (songId <= 0L || !songExists(songId)) return
        incrementPlayCount(songId, timestampMs)
        val rowId = insertHistory(songId, timestampMs, listenedMs.coerceAtLeast(0L))
        lastHistorySongId = songId
        lastHistoryRowId = rowId
    }

    suspend fun addListeningTime(songId: Long, deltaMs: Long, timestampMs: Long) {
        if (songId <= 0L || deltaMs <= 0L || !songExists(songId)) return
        if (lastHistoryRowId > 0L && lastHistorySongId == songId) {
            addRowListeningTime(lastHistoryRowId, deltaMs)
        } else {
            val rowId = insertHistory(songId, timestampMs, deltaMs)
            lastHistorySongId = songId
            lastHistoryRowId = rowId
        }
    }
}

internal fun buildRenamedTargetName(sanitizedName: String, originalExtension: String): String =
    if (originalExtension.isNotBlank() && !sanitizedName.endsWith(".$originalExtension", ignoreCase = true)) {
        "$sanitizedName.$originalExtension"
    } else {
        sanitizedName
    }

internal fun deriveTitleFromRename(targetName: String, originalExtension: String): String =
    if (originalExtension.isNotBlank() && targetName.endsWith(".$originalExtension", ignoreCase = true)) {
        targetName.dropLast(originalExtension.length + 1)
    } else {
        targetName
    }

internal suspend inline fun executeSingleFlightScan(
    lock: AtomicBoolean,
    onStart: () -> Unit,
    onCancelled: () -> Unit,
    onError: (Throwable) -> Unit,
    block: () -> Unit,
): Boolean {
    if (!lock.compareAndSet(false, true)) return false
    try {
        onStart()
        block()
    } catch (ce: CancellationException) {
        onCancelled()
        throw ce
    } catch (t: Throwable) {
        onError(t)
    } finally {
        lock.set(false)
    }
    return true
}

internal fun reconstructRestoredQueue(
    session: LastPlaybackSession,
    librarySongs: List<Song>,
): Pair<List<Song>, Int>? {
    if (session.songId <= 0L || librarySongs.isEmpty()) return null
    if (session.queueIds.isNotEmpty()) {
        val songsById = librarySongs.associateBy { it.id }
        val restoredQueue = session.queueIds.mapNotNull { songsById[it] }
        val idxInQueue = restoredQueue.indexOfFirst { it.id == session.songId }
        if (idxInQueue >= 0) {
            return restoredQueue to idxInQueue
        }
        val targetSong = songsById[session.songId]
        if (targetSong != null && restoredQueue.isNotEmpty()) {
            return (listOf(targetSong) + restoredQueue) to 0
        }
    }
    val fallbackIdx = librarySongs.indexOfFirst { it.id == session.songId }
    if (fallbackIdx < 0) return null
    return librarySongs to fallbackIdx
}
