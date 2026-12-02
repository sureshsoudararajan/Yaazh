package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.database.dao.PlaylistDao
import com.sureshsoudararajan.yaazh.core.database.dao.SearchHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.entity.SearchHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.domain.repository.SearchRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchResults
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SearchRepositoryImpl @Inject constructor(
    private val songDao: SongDao,
    private val playlistDao: PlaylistDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val dispatchers: DispatcherProvider,
) : SearchRepository {

    override fun search(query: String): Flow<SearchResults> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return flowOf(SearchResults())

        val ftsTokens = trimmed
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { token ->
                val clean = token.replace("\"", "").replace("*", "")
                if (clean.isNotBlank()) "\"$clean\"*" else ""
            }
            .trim()

        val songsFlow = if (ftsTokens.isNotBlank()) {
            songDao.searchSongsFts(ftsTokens)
        } else {
            songDao.searchSongsLike(trimmed)
        }

        return combine(
            songsFlow,
            songDao.searchSongsLike(trimmed),
            playlistDao.observePlaylists(),
        ) { ftsEntities, likeEntities, playlistEntities ->
            val songs = (ftsEntities + likeEntities)
                .distinctBy { it.id }
                .map { it.toDomain() }

            val albums = songs
                .groupBy { it.albumId }
                .values
                .map { group ->
                    val first = group.first()
                    Album(
                        id = first.albumId,
                        name = first.album,
                        artist = first.albumArtist.ifBlank { first.artist },
                        artistId = first.artistId,
                        year = first.year,
                        songCount = group.size,
                        totalDurationMs = group.sumOf { it.durationMs },
                        artworkUri = first.artworkUri,
                    )
                }

            val artists = songs
                .groupBy { it.artistId }
                .values
                .map { group ->
                    val first = group.first()
                    Artist(
                        id = first.artistId,
                        name = first.artist,
                        albumCount = group.map { it.albumId }.distinct().size,
                        songCount = group.size,
                        artworkUri = first.artworkUri,
                    )
                }

            val playlists = playlistEntities
                .filter { it.name.contains(trimmed, ignoreCase = true) }
                .map { it.toDomain() }

            SearchResults(
                songs = songs,
                albums = albums,
                artists = artists,
                playlists = playlists,
            )
        }.flowOn(dispatchers.default)
    }

    override fun observeRecentSearches(): Flow<List<String>> =
        searchHistoryDao.observeRecentSearches()

    override suspend fun saveSearchQuery(query: String) = withContext(dispatchers.io) {
        val trimmed = query.trim()
        if (trimmed.isNotBlank()) {
            searchHistoryDao.upsert(SearchHistoryEntity(trimmed, System.currentTimeMillis()))
        }
    }

    override suspend fun deleteSearchQuery(query: String) = withContext(dispatchers.io) {
        searchHistoryDao.deleteQuery(query)
    }

    override suspend fun clearSearchHistory() = withContext(dispatchers.io) {
        searchHistoryDao.clearAll()
    }
}
