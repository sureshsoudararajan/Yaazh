package com.sureshsoudararajan.yaazh.core.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sureshsoudararajan.yaazh.core.database.dao.EqualizerPresetDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsCacheDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.PlaybackHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.PlaylistDao
import com.sureshsoudararajan.yaazh.core.database.dao.SearchHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongStatsDao
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaybackHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistSongCrossRef
import com.sureshsoudararajan.yaazh.core.database.entity.SearchHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongFtsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongStatsEntity
import com.sureshsoudararajan.yaazh.core.model.DefaultEqualizerPresets
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Database(
    entities = [
        SongEntity::class,
        SongFtsEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        PlaybackHistoryEntity::class,
        EqualizerPresetEntity::class,
        LyricsEntity::class,
        LyricsCacheEntity::class,
        SearchHistoryEntity::class,
        SongStatsEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class YaazhDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun songStatsDao(): SongStatsDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun equalizerPresetDao(): EqualizerPresetDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun lyricsCacheDao(): LyricsCacheDao
    abstract fun searchHistoryDao(): SearchHistoryDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lyrics_cache` (
                        `cache_key` TEXT NOT NULL,
                        `song_id` INTEGER NOT NULL,
                        `file_uri_or_path` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `lrclib_id` INTEGER,
                        `synced` INTEGER NOT NULL,
                        `content` TEXT NOT NULL,
                        `instrumental` INTEGER NOT NULL,
                        `fetched_at` INTEGER NOT NULL,
                        `expires_at` INTEGER,
                        PRIMARY KEY(`cache_key`)
                    )
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TEMP TABLE IF NOT EXISTS `song_stats_stage` AS
                    SELECT `id` AS `song_id`, `play_count`, `last_played_ms`
                    FROM `songs`
                    WHERE `play_count` > 0 OR `last_played_ms` > 0
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `songs_new` (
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
                        `is_favorite` INTEGER NOT NULL,
                        `rating` INTEGER NOT NULL,
                        `file_hash` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `songs_new` (
                        `id`, `title`, `artist`, `album`, `album_artist`, `album_id`, `artist_id`,
                        `genre`, `year`, `track_number`, `disc_number`, `composer`, `duration_ms`,
                        `file_size_bytes`, `file_path`, `content_uri`, `artwork_uri`, `mime_type`,
                        `audio_format`, `codec`, `bitrate_kbps`, `sample_rate_hz`, `bit_depth`,
                        `channel_count`, `replay_gain_track_db`, `replay_gain_album_db`,
                        `date_added_sec`, `date_modified_sec`, `is_favorite`, `rating`, `file_hash`
                    )
                    SELECT
                        `id`, `title`, `artist`, `album`, `album_artist`, `album_id`, `artist_id`,
                        `genre`, `year`, `track_number`, `disc_number`, `composer`, `duration_ms`,
                        `file_size_bytes`, `file_path`, `content_uri`, `artwork_uri`, `mime_type`,
                        `audio_format`, `codec`, `bitrate_kbps`, `sample_rate_hz`, `bit_depth`,
                        `channel_count`, `replay_gain_track_db`, `replay_gain_album_db`,
                        `date_added_sec`, `date_modified_sec`, `is_favorite`, `rating`, `file_hash`
                    FROM `songs`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE `songs`")
                db.execSQL("ALTER TABLE `songs_new` RENAME TO `songs`")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_songs_content_uri` ON `songs` (`content_uri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_file_path` ON `songs` (`file_path`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_album_id` ON `songs` (`album_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_artist_id` ON `songs` (`artist_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_genre` ON `songs` (`genre`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_date_added_sec` ON `songs` (`date_added_sec`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_is_favorite` ON `songs` (`is_favorite`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_songs_file_size_bytes` ON `songs` (`file_size_bytes`)")
                recreateSongsFtsContentSync(db)
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `song_stats` (
                        `song_id` INTEGER NOT NULL,
                        `play_count` INTEGER NOT NULL,
                        `last_played_ms` INTEGER NOT NULL,
                        PRIMARY KEY(`song_id`),
                        FOREIGN KEY(`song_id`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_stats_play_count` ON `song_stats` (`play_count`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_song_stats_last_played_ms` ON `song_stats` (`last_played_ms`)")
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `song_stats` (`song_id`, `play_count`, `last_played_ms`)
                    SELECT `song_id`, `play_count`, `last_played_ms` FROM `song_stats_stage`
                    """.trimIndent(),
                )
                db.execSQL("DROP TABLE IF EXISTS `song_stats_stage`")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Restores Room FTS4 content-sync triggers dropped by earlier v2->v3 DROP TABLE songs.
                recreateSongsFtsContentSync(db)
            }
        }

        private fun recreateSongsFtsContentSync(db: SupportSQLiteDatabase) {
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_songs_fts_BEFORE_UPDATE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_songs_fts_BEFORE_DELETE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_songs_fts_AFTER_UPDATE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_songs_fts_AFTER_INSERT`")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_songs_fts_BEFORE_UPDATE` BEFORE UPDATE ON `songs` BEGIN DELETE FROM `songs_fts` WHERE `docid`=OLD.`rowid`; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_songs_fts_BEFORE_DELETE` BEFORE DELETE ON `songs` BEGIN DELETE FROM `songs_fts` WHERE `docid`=OLD.`rowid`; END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_songs_fts_AFTER_UPDATE` AFTER UPDATE ON `songs` BEGIN INSERT INTO `songs_fts`(`docid`, `title`, `artist`, `album`, `album_artist`, `genre`, `file_path`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`album_artist`, NEW.`genre`, NEW.`file_path`); END")
            db.execSQL("CREATE TRIGGER IF NOT EXISTS `room_fts_content_sync_songs_fts_AFTER_INSERT` AFTER INSERT ON `songs` BEGIN INSERT INTO `songs_fts`(`docid`, `title`, `artist`, `album`, `album_artist`, `genre`, `file_path`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`artist`, NEW.`album`, NEW.`album_artist`, NEW.`genre`, NEW.`file_path`); END")
            db.execSQL("INSERT INTO `songs_fts`(`songs_fts`) VALUES('rebuild')")
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideYaazhDatabase(@ApplicationContext context: Context): YaazhDatabase =
        Room.databaseBuilder(
            context,
            YaazhDatabase::class.java,
            "yaazh_library.db",
        )
            .addMigrations(
                YaazhDatabase.MIGRATION_1_2,
                YaazhDatabase.MIGRATION_2_3,
                YaazhDatabase.MIGRATION_3_4,
            )
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        DefaultEqualizerPresets.builtInPresets.forEach { preset ->
                            val values = ContentValues().apply {
                                put("name", preset.name)
                                put("band_levels_json", Json.encodeToString(preset.bandLevelsMb))
                                put("is_built_in", 1)
                            }
                            db.insert("equalizer_presets", SQLiteDatabase.CONFLICT_IGNORE, values)
                        }
                    }
                },
            )
            .build()

    @Provides
    fun provideSongDao(db: YaazhDatabase): SongDao = db.songDao()

    @Provides
    fun provideSongStatsDao(db: YaazhDatabase): SongStatsDao = db.songStatsDao()

    @Provides
    fun providePlaylistDao(db: YaazhDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun providePlaybackHistoryDao(db: YaazhDatabase): PlaybackHistoryDao = db.playbackHistoryDao()

    @Provides
    fun provideEqualizerPresetDao(db: YaazhDatabase): EqualizerPresetDao = db.equalizerPresetDao()

    @Provides
    fun provideLyricsDao(db: YaazhDatabase): LyricsDao = db.lyricsDao()

    @Provides
    fun provideLyricsCacheDao(db: YaazhDatabase): LyricsCacheDao = db.lyricsCacheDao()

    @Provides
    fun provideSearchHistoryDao(db: YaazhDatabase): SearchHistoryDao = db.searchHistoryDao()
}
