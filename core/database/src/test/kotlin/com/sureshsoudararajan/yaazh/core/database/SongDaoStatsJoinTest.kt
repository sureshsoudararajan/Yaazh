package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SongDaoStatsJoinTest {

    private lateinit var db: YaazhDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, YaazhDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `all SongDao and PlaylistDao song observation queries include song_stats`() = runTest {
        val songDao = db.songDao()
        val statsDao = db.songStatsDao()
        val playlistDao = db.playlistDao()

        val id = songDao.upsert(
            SongEntity(
                title = "Carnatic Fusion",
                artist = "Violin Ensemble",
                album = "Concert Live",
                albumId = 42L,
                artistId = 77L,
                genre = "Carnatic",
                filePath = "/storage/emulated/0/Download/fusion.flac",
                contentUri = "content://media/external/audio/media/42",
                fileSizeBytes = 12_000_000L,
                isFavorite = true,
            ),
        )
        val playedAt = 1_750_000_123_000L
        statsDao.incrementPlayCount(id, playedAt)
        statsDao.incrementPlayCount(id, playedAt + 5000L)

        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(name = "Favorites Mix", createdAtMs = 100L, updatedAtMs = 100L),
        )
        playlistDao.replacePlaylistOrder(playlistId, listOf(id), 200L)

        val expectedPlays = 2
        val expectedTs = playedAt + 5000L

        val queries = listOf(
            songDao.observeAllByTitleAsc().first().single(),
            songDao.observeAllByTitleDesc().first().single(),
            songDao.observeAllByArtistAsc().first().single(),
            songDao.observeAllByAlbumAsc().first().single(),
            songDao.observeAllByDurationDesc().first().single(),
            songDao.observeAllByDateAddedDesc().first().single(),
            songDao.observeAllByYearDesc().first().single(),
            songDao.observeAllBySizeDesc().first().single(),
            songDao.observeRecentlyAdded(10).first().single(),
            songDao.observeFavorites().first().single(),
            songDao.observeDownloads().first().single(),
            songDao.observeLargeFiles(1_000_000L).first().single(),
            songDao.observeSongsByAlbum(42L).first().single(),
            songDao.observeSongsByArtist(77L).first().single(),
            songDao.observeSongsByGenre("Carnatic").first().single(),
            songDao.searchSongsFts("Carnatic*").first().single(),
            songDao.searchSongsLike("Fusion").first().single(),
            songDao.observeById(id).first()!!,
            playlistDao.observePlaylistSongs(playlistId).first().single(),
        )

        queries.forEach { row ->
            assertEquals(expectedPlays, row.playCount)
            assertEquals(expectedTs, row.lastPlayedMs)
            val domain = row.toDomain()
            assertEquals(expectedPlays, domain.playCount)
            assertEquals(expectedTs, domain.lastPlayedMs)
        }
    }
}
