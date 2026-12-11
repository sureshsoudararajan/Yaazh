package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
class SongDaoBatchAndDownloadsTest {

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
    fun `batch DAO operations safely exceed 999 SQLite bind parameter limit`() = runTest {
        val songDao = db.songDao()
        val entities = (1..1250).map { idx ->
            SongEntity(
                title = "Track $idx",
                artist = "Artist",
                album = "Album",
                filePath = "/storage/emulated/0/Music/track_$idx.mp3",
                contentUri = "content://media/external/audio/media/$idx",
            )
        }
        songDao.upsertAll(entities)
        val allIds = songDao.getAllSnapshot().map { it.id }
        assertEquals(1250, allIds.size)

        songDao.setFavorite(allIds, favorite = true)
        assertEquals(1250, songDao.observeFavorites().first().size)

        val keepUris = (1..200).map { "content://media/external/audio/media/$it" }
        val removedMissing = songDao.deleteMissingByUris(keepUris)
        assertEquals(1050, removedMissing)

        // Ensure deleting > 999 IDs directly via deleteByIds works too.
        val moreEntities = (2001..3100).map { idx ->
            SongEntity(
                title = "Extra $idx",
                artist = "Artist",
                album = "Album",
                filePath = "/storage/emulated/0/Music/extra_$idx.mp3",
                contentUri = "content://media/external/audio/media/$idx",
            )
        }
        songDao.upsertAll(moreEntities)
        val allRemainingIds = songDao.getAllSnapshot().map { it.id }
        assertEquals(1300, allRemainingIds.size)

        val deletedCount = songDao.deleteByIds(allRemainingIds)
        assertEquals(1300, deletedCount)
        assertEquals(0, songDao.getAllSnapshot().size)
    }

    @Test
    fun `observeDownloads matches filesystem and encoded SAF Download URIs without false positives`() = runTest {
        val songDao = db.songDao()
        songDao.upsertAll(
            listOf(
                SongEntity(
                    title = "Local Download",
                    artist = "Artist",
                    album = "Album",
                    filePath = "/storage/emulated/0/Download/local.mp3",
                    contentUri = "content://media/1",
                ),
                SongEntity(
                    title = "Saf Root Download",
                    artist = "Artist",
                    album = "Album",
                    filePath = "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Fsaf.flac",
                    contentUri = "content://saf/2",
                ),
                SongEntity(
                    title = "Saf Nested Downloads",
                    artist = "Artist",
                    album = "Album",
                    filePath = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FDownloads%2Fnested.opus",
                    contentUri = "content://saf/3",
                ),
                SongEntity(
                    title = "Non Download Similar Name",
                    artist = "Artist",
                    album = "Album",
                    filePath = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3ADownloadable%2Fskip.mp3",
                    contentUri = "content://saf/4",
                ),
                SongEntity(
                    title = "Regular Music",
                    artist = "Artist",
                    album = "Album",
                    filePath = "/storage/emulated/0/Music/regular.mp3",
                    contentUri = "content://media/5",
                ),
            ),
        )

        val downloads = songDao.observeDownloads().first().map { it.song.title }.toSet()
        assertEquals(
            setOf("Local Download", "Saf Root Download", "Saf Nested Downloads"),
            downloads,
        )
    }
}
