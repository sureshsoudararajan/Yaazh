package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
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
        assertEquals("Midnight Raga (Remastered)", all.first().song.title)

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
        assertEquals(listOf("Track Two", "Track One"), songs.map { it.song.title })

        songDao.deleteByIds(listOf(id2))
        val afterDelete = playlistDao.observePlaylistSongs(playlistId).first()
        assertEquals(1, afterDelete.size)
        assertTrue(afterDelete.first().song.title == "Track One")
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

    @Test
    fun `songStatsDao increments play count separately from songs table`() = runBlocking {
        val songDao = db.songDao()
        val statsDao = db.songStatsDao()
        val songId = songDao.upsert(
            SongEntity(
                title = "Stats Track",
                artist = "Artist",
                album = "Album",
                contentUri = "content://media/stats/1",
            ),
        )
        statsDao.incrementPlayCount(songId, 1000L)
        statsDao.incrementPlayCount(songId, 2000L)

        val stats = statsDao.getBySongId(songId)
        assertEquals(2, stats?.playCount)
        assertEquals(2000L, stats?.lastPlayedMs)

        val mostPlayed = songDao.observeMostPlayed(10).first()
        assertEquals(1, mostPlayed.size)
        assertEquals(2, mostPlayed.first().playCount)
        assertEquals(2000L, mostPlayed.first().lastPlayedMs)
    }

    @Test
    fun `migration 2 to 3 moves play stats into song_stats and preserves FTS`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "yaazh_migration_2_3_test.db"
        context.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `songs` (
                                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                `title` TEXT NOT NULL,
                                `artist` TEXT NOT NULL,
                                `album` TEXT NOT NULL,
                                `album_artist` TEXT NOT NULL,
                                `album_id` INTEGER NOT NULL,
                                `artist_id` INTEGER NOT NULL,
                                `genre` TEXT NOT NULL,
                                `year` INTEGER NOT NULL,
                                `track_number` INTEGER NOT NULL,
                                `disc_number` INTEGER NOT NULL,
                                `composer` TEXT NOT NULL,
                                `duration_ms` INTEGER NOT NULL,
                                `file_size_bytes` INTEGER NOT NULL,
                                `file_path` TEXT NOT NULL,
                                `content_uri` TEXT NOT NULL,
                                `artwork_uri` TEXT,
                                `mime_type` TEXT NOT NULL,
                                `audio_format` TEXT NOT NULL,
                                `codec` TEXT NOT NULL,
                                `bitrate_kbps` INTEGER NOT NULL,
                                `sample_rate_hz` INTEGER NOT NULL,
                                `bit_depth` INTEGER,
                                `channel_count` INTEGER NOT NULL,
                                `replay_gain_track_db` REAL,
                                `replay_gain_album_db` REAL,
                                `date_added_sec` INTEGER NOT NULL,
                                `date_modified_sec` INTEGER NOT NULL,
                                `play_count` INTEGER NOT NULL,
                                `last_played_ms` INTEGER NOT NULL,
                                `is_favorite` INTEGER NOT NULL,
                                `rating` INTEGER NOT NULL,
                                `file_hash` TEXT NOT NULL
                            )
                            """.trimIndent(),
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_songs_content_uri` ON `songs` (`content_uri`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_play_count` ON `songs` (`play_count`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_last_played_ms` ON `songs` (`last_played_ms`)")
                        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `songs_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `album_artist` TEXT NOT NULL, `genre` TEXT NOT NULL, `file_path` TEXT NOT NULL, content=`songs`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `is_smart` INTEGER NOT NULL, `smart_rule_json` TEXT, `created_at_ms` INTEGER NOT NULL, `updated_at_ms` INTEGER NOT NULL)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_name` ON `playlists` (`name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`playlist_id` INTEGER NOT NULL, `song_id` INTEGER NOT NULL, `position` INTEGER NOT NULL, `added_at_ms` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`, `song_id`), FOREIGN KEY(`playlist_id`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlist_id_position` ON `playlist_songs` (`playlist_id`, `position`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_song_id` ON `playlist_songs` (`song_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playback_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `song_id` INTEGER NOT NULL, `played_at_ms` INTEGER NOT NULL, `duration_listened_ms` INTEGER NOT NULL, FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_song_id` ON `playback_history` (`song_id`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_played_at_ms` ON `playback_history` (`played_at_ms`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `equalizer_presets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `band_levels_json` TEXT NOT NULL, `is_built_in` INTEGER NOT NULL)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_equalizer_presets_name` ON `equalizer_presets` (`name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics` (`song_id` INTEGER NOT NULL, `is_synchronized` INTEGER NOT NULL, `raw_text` TEXT NOT NULL, `source_label` TEXT NOT NULL, `updated_at_ms` INTEGER NOT NULL, PRIMARY KEY(`song_id`), FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics_cache` (`cache_key` TEXT NOT NULL, `song_id` INTEGER NOT NULL, `file_uri_or_path` TEXT NOT NULL, `source` TEXT NOT NULL, `lrclib_id` INTEGER, `synced` INTEGER NOT NULL, `content` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, `fetched_at` INTEGER NOT NULL, `expires_at` INTEGER, PRIMARY KEY(`cache_key`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `searched_at_ms` INTEGER NOT NULL, PRIMARY KEY(`query`))")

                        db.execSQL(
                            """
                            INSERT INTO `songs` (
                                `id`, `title`, `artist`, `album`, `album_artist`, `album_id`, `artist_id`,
                                `genre`, `year`, `track_number`, `disc_number`, `composer`, `duration_ms`,
                                `file_size_bytes`, `file_path`, `content_uri`, `artwork_uri`, `mime_type`,
                                `audio_format`, `codec`, `bitrate_kbps`, `sample_rate_hz`, `bit_depth`,
                                `channel_count`, `replay_gain_track_db`, `replay_gain_album_db`,
                                `date_added_sec`, `date_modified_sec`, `play_count`, `last_played_ms`,
                                `is_favorite`, `rating`, `file_hash`
                            ) VALUES (
                                7, 'Vennila', 'A. R. Rahman', 'Duet', '', 1, 2,
                                'Soundtrack', 1994, 1, 1, '', 240000,
                                5000000, '/Music/vennila.flac', 'content://media/7', NULL, 'audio/flac',
                                'FLAC', 'FLAC', 900, 44100, 16, 2, NULL, NULL,
                                100, 100, 5, 1700000000000, 1, 5, 'hash7'
                            )
                            """.trimIndent(),
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()

        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        val migratedDb = Room.databaseBuilder(context, YaazhDatabase::class.java, dbName)
            .addMigrations(YaazhDatabase.MIGRATION_1_2, YaazhDatabase.MIGRATION_2_3, YaazhDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()

        try {
            val song = migratedDb.songDao().getById(7L)
            assertEquals("Vennila", song?.title)
            val stats = migratedDb.songStatsDao().getBySongId(7L)
            assertEquals(5, stats?.playCount)
            assertEquals(1700000000000L, stats?.lastPlayedMs)
            val fts = migratedDb.songDao().searchSongsFts("Vennila*").first()
            assertEquals(1, fts.size)

            // Verify post-migration FTS content-sync triggers work on INSERT, UPDATE, DELETE
            val newId = migratedDb.songDao().upsert(
                SongEntity(
                    title = "Kamban Engae",
                    artist = "A. R. Rahman",
                    album = "Duet",
                    contentUri = "content://media/99",
                ),
            )
            assertEquals(1, migratedDb.songDao().searchSongsFts("Kamban*").first().size)
            migratedDb.songDao().update(song!!.copy(title = "Silver Moon", filePath = "/Music/silver_moon.flac"))
            assertEquals(0, migratedDb.songDao().searchSongsFts("Vennila*").first().size)
            assertEquals(1, migratedDb.songDao().searchSongsFts("Silver*").first().size)
            migratedDb.songDao().deleteByIds(listOf(newId))
            assertEquals(0, migratedDb.songDao().searchSongsFts("Kamban*").first().size)
        } finally {
            migratedDb.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `migration 3 to 4 repairs missing FTS triggers from earlier broken v2 to v3 upgrades`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "yaazh_migration_3_4_repair_test.db"
        context.deleteDatabase(dbName)

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `album_artist` TEXT NOT NULL, `album_id` INTEGER NOT NULL, `artist_id` INTEGER NOT NULL, `genre` TEXT NOT NULL, `year` INTEGER NOT NULL, `track_number` INTEGER NOT NULL, `disc_number` INTEGER NOT NULL, `composer` TEXT NOT NULL, `duration_ms` INTEGER NOT NULL, `file_size_bytes` INTEGER NOT NULL, `file_path` TEXT NOT NULL, `content_uri` TEXT NOT NULL, `artwork_uri` TEXT, `mime_type` TEXT NOT NULL, `audio_format` TEXT NOT NULL, `codec` TEXT NOT NULL, `bitrate_kbps` INTEGER NOT NULL, `sample_rate_hz` INTEGER NOT NULL, `bit_depth` INTEGER, `channel_count` INTEGER NOT NULL, `replay_gain_track_db` REAL, `replay_gain_album_db` REAL, `date_added_sec` INTEGER NOT NULL, `date_modified_sec` INTEGER NOT NULL, `is_favorite` INTEGER NOT NULL, `rating` INTEGER NOT NULL, `file_hash` TEXT NOT NULL)",
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_songs_content_uri` ON `songs` (`content_uri`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_file_path` ON `songs` (`file_path`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_album_id` ON `songs` (`album_id`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_artist_id` ON `songs` (`artist_id`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_genre` ON `songs` (`genre`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_date_added_sec` ON `songs` (`date_added_sec`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_is_favorite` ON `songs` (`is_favorite`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_file_size_bytes` ON `songs` (`file_size_bytes`)")
                        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `songs_fts` USING FTS4(`title` TEXT NOT NULL, `artist` TEXT NOT NULL, `album` TEXT NOT NULL, `album_artist` TEXT NOT NULL, `genre` TEXT NOT NULL, `file_path` TEXT NOT NULL, content=`songs`)")
                        // Intentionally omit FTS triggers to simulate a v3 DB hit by old DROP TABLE songs.
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `is_smart` INTEGER NOT NULL, `smart_rule_json` TEXT, `created_at_ms` INTEGER NOT NULL, `updated_at_ms` INTEGER NOT NULL)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlists_name` ON `playlists` (`name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`playlist_id` INTEGER NOT NULL, `song_id` INTEGER NOT NULL, `position` INTEGER NOT NULL, `added_at_ms` INTEGER NOT NULL, PRIMARY KEY(`playlist_id`, `song_id`), FOREIGN KEY(`playlist_id`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlist_id_position` ON `playlist_songs` (`playlist_id`, `position`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_song_id` ON `playlist_songs` (`song_id`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playback_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `song_id` INTEGER NOT NULL, `played_at_ms` INTEGER NOT NULL, `duration_listened_ms` INTEGER NOT NULL, FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_song_id` ON `playback_history` (`song_id`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_played_at_ms` ON `playback_history` (`played_at_ms`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `equalizer_presets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `band_levels_json` TEXT NOT NULL, `is_built_in` INTEGER NOT NULL)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_equalizer_presets_name` ON `equalizer_presets` (`name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics` (`song_id` INTEGER NOT NULL, `is_synchronized` INTEGER NOT NULL, `raw_text` TEXT NOT NULL, `source_label` TEXT NOT NULL, `updated_at_ms` INTEGER NOT NULL, PRIMARY KEY(`song_id`), FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics_cache` (`cache_key` TEXT NOT NULL, `song_id` INTEGER NOT NULL, `file_uri_or_path` TEXT NOT NULL, `source` TEXT NOT NULL, `lrclib_id` INTEGER, `synced` INTEGER NOT NULL, `content` TEXT NOT NULL, `instrumental` INTEGER NOT NULL, `fetched_at` INTEGER NOT NULL, `expires_at` INTEGER, PRIMARY KEY(`cache_key`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `search_history` (`query` TEXT NOT NULL, `searched_at_ms` INTEGER NOT NULL, PRIMARY KEY(`query`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `song_stats` (`song_id` INTEGER NOT NULL, `play_count` INTEGER NOT NULL, `last_played_ms` INTEGER NOT NULL, PRIMARY KEY(`song_id`), FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_stats_play_count` ON `song_stats` (`play_count`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_stats_last_played_ms` ON `song_stats` (`last_played_ms`)")
                        db.execSQL(
                            "INSERT INTO `songs` (`id`, `title`, `artist`, `album`, `album_artist`, `album_id`, `artist_id`, `genre`, `year`, `track_number`, `disc_number`, `composer`, `duration_ms`, `file_size_bytes`, `file_path`, `content_uri`, `artwork_uri`, `mime_type`, `audio_format`, `codec`, `bitrate_kbps`, `sample_rate_hz`, `bit_depth`, `channel_count`, `replay_gain_track_db`, `replay_gain_album_db`, `date_added_sec`, `date_modified_sec`, `is_favorite`, `rating`, `file_hash`) VALUES (1, 'Orphan FTS Track', 'Composer', 'Album', '', 1, 1, 'Folk', 2020, 1, 1, '', 180000, 1000, '/Music/orphan.mp3', 'content://media/1', NULL, 'audio/mpeg', 'MP3', 'mp3', 320, 44100, 16, 2, NULL, NULL, 10, 10, 0, 0, 'h1')",
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase.close()

        val repairedDb = Room.databaseBuilder(context, YaazhDatabase::class.java, dbName)
            .addMigrations(YaazhDatabase.MIGRATION_1_2, YaazhDatabase.MIGRATION_2_3, YaazhDatabase.MIGRATION_3_4)
            .allowMainThreadQueries()
            .build()
        try {
            // Rebuilt pre-existing row is searchable
            assertEquals(1, repairedDb.songDao().searchSongsFts("Orphan*").first().size)
            // Newly inserted row is indexed by restored AFTER_INSERT trigger
            repairedDb.songDao().upsert(
                SongEntity(title = "Restored Symphony", artist = "Artist", album = "Album", contentUri = "content://media/2"),
            )
            assertEquals(1, repairedDb.songDao().searchSongsFts("Restored*").first().size)
        } finally {
            repairedDb.close()
            context.deleteDatabase(dbName)
        }
    }
}
