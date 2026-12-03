package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaybackHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YaazhDatabaseTest {
    private lateinit var db: YaazhDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, YaazhDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `insert songs avoids duplicates on contentUri and supports FTS search`() = runBlocking {
        val songDao = db.songDao()
        val s1 = SongEntity(
            title = "Midnight Raga",
            artist = "Ilaiyaraaja",
            album = "Classical Acoustics",
            albumId = 10L,
            artistId = 20L,
            genre = "Classical",
            durationMs = 240_000L,
            fileSizeBytes = 32_000_000L,
            filePath = "/storage/emulated/0/Music/midnight.flac",
            contentUri = "content://media/external/audio/media/101",
            audioFormatName = "FLAC",
        )
        songDao.upsertAll(listOf(s1))
        songDao.upsertAll(listOf(s1.copy(title = "Midnight Raga (Remastered)")))

        val all = songDao.observeAllByTitleAsc().first()
        assertEquals(1, all.size)
        assertEquals("Midnight Raga (Remastered)", all.first().title)

        val fts = songDao.searchSongsFts("Midnight*").first()
        assertEquals(1, fts.size)
    }

    @Test
    fun `playlist cascade and song reorder work inside transaction`() = runBlocking {
        val songDao = db.songDao()
        val playlistDao = db.playlistDao()

        val id1 = songDao.upsert(
            SongEntity(
                title = "Track One",
                artist = "Artist A",
                album = "Album A",
                contentUri = "content://media/1",
            ),
        )
        val id2 = songDao.upsert(
            SongEntity(
                title = "Track Two",
                artist = "Artist B",
                album = "Album B",
                contentUri = "content://media/2",
            ),
        )
        val playlistId = playlistDao.insertPlaylist(
            PlaylistEntity(name = "Roadtrip", createdAtMs = 1000L, updatedAtMs = 1000L),
        )
        playlistDao.replacePlaylistOrder(playlistId, listOf(id2, id1), 2000L)

        val songs = playlistDao.observePlaylistSongs(playlistId).first()
        assertEquals(listOf("Track Two", "Track One"), songs.map { it.title })

        songDao.deleteByIds(listOf(id2))
        val afterDelete = playlistDao.observePlaylistSongs(playlistId).first()
        assertEquals(1, afterDelete.size)
        assertTrue(afterDelete.first().title == "Track One")
    }

    @Test
    fun `lyrics cache stores negative and positive entries and clears cleanly`() = runBlocking {
        val dao = db.lyricsCacheDao()
        val now = 1_700_000_000_000L
        dao.upsert(
            LyricsCacheEntity(
                cacheKey = "k1",
                songId = 42L,
                fileUriOrPath = "content://media/42",
                source = "negative",
                synced = false,
                content = "",
                instrumental = false,
                fetchedAt = now,
                expiresAt = now + 7 * 86_400_000L,
            ),
        )
        val stored = dao.getByKey("k1")
        assertEquals("negative", stored?.source)
        dao.upsert(stored!!.copy(source = "manual", content = "[00:01.00]La", synced = true, expiresAt = null))
        assertEquals("manual", dao.getManualForSong(42L)?.source)
        assertEquals(listOf(42L), dao.observeSongIdsWithLyrics().first())
        assertEquals(1, dao.clearAll())
        assertTrue(dao.observeSongIdsWithLyrics().first().isEmpty())
    }

    @Test
    fun `playback history accumulates listening duration without inflating play count`() = runBlocking {
        val songDao = db.songDao()
        val historyDao = db.playbackHistoryDao()
        val songId = songDao.upsert(
            SongEntity(
                title = "Time Track",
                artist = "Artist",
                album = "Album",
                contentUri = "content://media/time/1",
            ),
        )
        val rowId = historyDao.insert(
            PlaybackHistoryEntity(songId = songId, playedAtMs = 1000L, durationListenedMs = 0L),
        )
        historyDao.addListeningTime(rowId, 15_000L)
        historyDao.addListeningTime(rowId, 25_000L)

        assertEquals(1, historyDao.observeTotalPlays().first())
        assertEquals(40_000L, historyDao.observeTotalListeningTimeMs().first())
    }
}
