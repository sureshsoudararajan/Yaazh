package com.sureshsoudararajan.yaazh.data.repository

import android.content.Context
import androidx.core.net.toUri
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.database.dao.PlaylistDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongStatsDao
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistSongCrossRef
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistType
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val songStatsDao: SongStatsDao,
    private val dispatchers: DispatcherProvider,
) : PlaylistRepository {

    private val json = Json { ignoreUnknownKeys = true }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylistSummaries()
            .flatMapLatest { summaries ->
                val parsedSmartRules = summaries.associate { row ->
                    val entity = row.playlist
                    val rule = if (entity.isSmart) {
                        entity.smartRuleJson?.let {
                            runCatching { json.decodeFromString<SmartPlaylistRule>(it) }.getOrNull()
                        }
                    } else {
                        null
                    }
                    entity.id to rule
                }
                val hasSmart = parsedSmartRules.values.any { it != null }
                if (!hasSmart) {
                    flowOf(
                        summaries.map { row ->
                            row.playlist.toDomain().copy(
                                songCount = row.songCount,
                                totalDurationMs = row.totalDurationMs,
                                artworkUri = row.artworkUri,
                            )
                        },
                    )
                } else {
                    val needsStats = parsedSmartRules.values.any { rule ->
                        rule != null && rule.type in PLAY_STATS_SMART_TYPES
                    }
                    val statsFlow = if (needsStats) songStatsDao.observeAll() else flowOf(emptyList())
                    combine(songDao.observeAllByTitleAsc(), statsFlow) { allSongs, statsList ->
                        val statsBySongId = statsList.associateBy { it.songId }
                        val domainSongs = allSongs.map { song ->
                            val stats = statsBySongId[song.id]
                            song.toDomain(
                                playCount = stats?.playCount ?: 0,
                                lastPlayedMs = stats?.lastPlayedMs ?: 0L,
                            )
                        }
                        summaries.map { row ->
                            val entity = row.playlist
                            val rule = parsedSmartRules[entity.id]
                            val base = entity.toDomain()
                            if (base.isSmart && rule != null) {
                                val matched = evaluateSmartRule(rule, domainSongs)
                                base.copy(
                                    songCount = matched.size,
                                    totalDurationMs = matched.sumOf { it.durationMs },
                                    artworkUri = matched.firstOrNull { it.artworkUri != null }?.artworkUri,
                                )
                            } else {
                                base.copy(
                                    songCount = row.songCount,
                                    totalDurationMs = row.totalDurationMs,
                                    artworkUri = row.artworkUri,
                                )
                            }
                        }
                    }
                }
            }
            .flowOn(dispatchers.default)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observePlaylistSongs(playlistId: Long): Flow<List<Song>> =
        playlistDao.observePlaylistById(playlistId)
            .flatMapLatest { entity ->
                val rule = entity?.smartRuleJson?.let {
                    runCatching { json.decodeFromString<SmartPlaylistRule>(it) }.getOrNull()
                }
                if (entity?.isSmart == true && rule != null) {
                    if (rule.type in PLAY_STATS_SMART_TYPES) {
                        combine(
                            songDao.observeAllByTitleAsc(),
                            songStatsDao.observeAll(),
                        ) { songs, statsList ->
                            val statsBySongId = statsList.associateBy { it.songId }
                            val domainSongs = songs.map { song ->
                                val stats = statsBySongId[song.id]
                                song.toDomain(
                                    playCount = stats?.playCount ?: 0,
                                    lastPlayedMs = stats?.lastPlayedMs ?: 0L,
                                )
                            }
                            evaluateSmartRule(rule, domainSongs)
                        }
                    } else {
                        songDao.observeAllByTitleAsc().map { songs ->
                            evaluateSmartRule(rule, songs.map { it.toDomain() })
                        }
                    }
                } else {
                    playlistDao.observePlaylistSongs(playlistId).map { list -> list.map { it.toDomain() } }
                }
            }
            .flowOn(dispatchers.default)

    override suspend fun createPlaylist(name: String, songIds: List<Long>): AppResult<Long> =
        withContext(dispatchers.io) {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@withContext AppResult.Error("Playlist name cannot be empty")
            val now = System.currentTimeMillis()
            val id = playlistDao.insertPlaylist(
                PlaylistEntity(name = trimmed, isSmart = false, createdAtMs = now, updatedAtMs = now),
            )
            if (songIds.isNotEmpty()) {
                playlistDao.replacePlaylistOrder(id, songIds, now)
            }
            AppResult.Success(id)
        }

    override suspend fun createSmartPlaylist(name: String, rule: SmartPlaylistRule): AppResult<Long> =
        withContext(dispatchers.io) {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@withContext AppResult.Error("Playlist name cannot be empty")
            val now = System.currentTimeMillis()
            val id = playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = trimmed,
                    isSmart = true,
                    smartRuleJson = json.encodeToString(rule),
                    createdAtMs = now,
                    updatedAtMs = now,
                ),
            )
            AppResult.Success(id)
        }

    override suspend fun renamePlaylist(playlistId: Long, newName: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            val trimmed = newName.trim()
            if (trimmed.isBlank()) return@withContext AppResult.Error("Playlist name cannot be empty")
            playlistDao.renamePlaylist(playlistId, trimmed, System.currentTimeMillis())
            AppResult.Success(Unit)
        }

    override suspend fun deletePlaylist(playlistId: Long): AppResult<Unit> =
        withContext(dispatchers.io) {
            playlistDao.deletePlaylist(playlistId)
            AppResult.Success(Unit)
        }

    override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>): AppResult<Unit> =
        withContext(dispatchers.io) {
            val now = System.currentTimeMillis()
            var nextPos = playlistDao.getMaxPosition(playlistId) + 1
            val refs = songIds.distinct().map { songId ->
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = songId,
                    position = nextPos++,
                    addedAtMs = now,
                )
            }
            playlistDao.insertPlaylistSongs(refs)
            AppResult.Success(Unit)
        }

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long): AppResult<Unit> =
        withContext(dispatchers.io) {
            playlistDao.removeSongFromPlaylist(playlistId, songId)
            AppResult.Success(Unit)
        }

    override suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<Long>): AppResult<Unit> =
        withContext(dispatchers.io) {
            playlistDao.replacePlaylistOrder(playlistId, orderedSongIds, System.currentTimeMillis())
            AppResult.Success(Unit)
        }

    override suspend fun importM3uPlaylist(uriString: String, playlistName: String): AppResult<Long> =
        withContext(dispatchers.io) {
            runCatching {
                val uri = uriString.toUri()
                val lines = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readLines()
                } ?: return@withContext AppResult.Error("Unable to open playlist file")

                val entries = M3uParser.parseEntries(lines)
                val allSongs = songDao.getAllSnapshot()
                val byPath = allSongs.filter { it.filePath.isNotBlank() }.associateBy { it.filePath }
                val byUri = allSongs.associateBy { it.contentUri }
                val byFileName = allSongs.associateBy {
                    it.filePath.substringAfterLast('/').ifBlank { it.title }
                }

                val matchedIds = entries.mapNotNull { entry ->
                    byUri[entry.pathOrUri]?.id
                        ?: byPath[entry.pathOrUri]?.id
                        ?: byFileName[entry.pathOrUri.substringAfterLast('/')]?.id
                }
                if (matchedIds.isEmpty()) {
                    return@withContext AppResult.Error("No library songs matched entries in the selected M3U/M3U8 file")
                }
                createPlaylist(playlistName, matchedIds)
            }.getOrElse { err ->
                AppResult.Error(err.localizedMessage ?: "Failed to import M3U playlist", err)
            }
        }

    override suspend fun exportM3uPlaylist(playlistId: Long, destinationUriString: String): AppResult<Int> =
        withContext(dispatchers.io) {
            runCatching {
                val resolvedSongs = observePlaylistSongs(playlistId).first()
                val content = M3uParser.formatM3u8(resolvedSongs)
                val destUri = destinationUriString.toUri()
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                } ?: return@withContext AppResult.Error("Cannot write to selected destination")
                AppResult.Success(resolvedSongs.size)
            }.getOrElse { err ->
                AppResult.Error(err.localizedMessage ?: "Failed to export playlist", err)
            }
        }

    companion object {
        private val PLAY_STATS_SMART_TYPES = setOf(
            SmartPlaylistType.MOST_PLAYED,
            SmartPlaylistType.RECENTLY_PLAYED,
            SmartPlaylistType.NEVER_PLAYED,
        )

        fun evaluateSmartRule(rule: SmartPlaylistRule, songs: List<Song>): List<Song> {
            val limit = rule.limit.coerceIn(1, 500)
            return when (rule.type) {
                SmartPlaylistType.RECENTLY_ADDED -> songs.sortedByDescending { it.dateAddedSec }.take(limit)
                SmartPlaylistType.MOST_PLAYED -> songs.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(limit)
                SmartPlaylistType.RECENTLY_PLAYED -> songs.filter { it.lastPlayedMs > 0L }.sortedByDescending { it.lastPlayedMs }.take(limit)
                SmartPlaylistType.NEVER_PLAYED -> songs.filter { it.playCount == 0 }.sortedBy { it.title.lowercase() }.take(limit)
                SmartPlaylistType.FAVORITES -> songs.filter { it.isFavorite }.sortedBy { it.title.lowercase() }.take(limit)
                SmartPlaylistType.BY_ARTIST -> songs.filter {
                    it.artist.contains(rule.filterValue, ignoreCase = true)
                }.take(limit)
                SmartPlaylistType.BY_YEAR -> {
                    val yr = rule.filterValue.toIntOrNull()
                    songs.filter { yr != null && it.year == yr }.take(limit)
                }
                SmartPlaylistType.BY_GENRE -> songs.filter {
                    it.genre.contains(rule.filterValue, ignoreCase = true)
                }.take(limit)
            }
        }
    }
}

data class M3uEntry(
    val pathOrUri: String,
    val title: String = "",
    val durationSec: Int = -1,
)

object M3uParser {
    fun parseEntries(lines: List<String>): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        var pendingTitle = ""
        var pendingDuration = -1
        for (rawLine in lines) {
            val line = rawLine.trim().trimStart('\uFEFF')
            if (line.isBlank()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val meta = line.substringAfter(':')
                pendingDuration = meta.substringBefore(',').trim().toIntOrNull() ?: -1
                pendingTitle = meta.substringAfter(',', "").trim()
            } else if (!line.startsWith("#")) {
                entries += M3uEntry(
                    pathOrUri = line,
                    title = pendingTitle,
                    durationSec = pendingDuration,
                )
                pendingTitle = ""
                pendingDuration = -1
            }
        }
        return entries
    }

    fun formatM3u8(songs: List<Song>): String = buildString {
        appendLine("#EXTM3U")
        for (song in songs) {
            val durationSec = (song.durationMs / 1000L).toInt()
            appendLine("#EXTINF:$durationSec,${song.artist} - ${song.title}")
            appendLine(song.filePath.ifBlank { song.contentUri })
        }
    }
}
