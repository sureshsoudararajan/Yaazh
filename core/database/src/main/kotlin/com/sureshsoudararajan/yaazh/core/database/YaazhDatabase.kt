package com.sureshsoudararajan.yaazh.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sureshsoudararajan.yaazh.core.database.dao.EqualizerPresetDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.PlaybackHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.PlaylistDao
import com.sureshsoudararajan.yaazh.core.database.dao.SearchHistoryDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaybackHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistSongCrossRef
import com.sureshsoudararajan.yaazh.core.database.entity.SearchHistoryEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongFtsEntity
import com.sureshsoudararajan.yaazh.core.model.DefaultEqualizerPresets
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
        SearchHistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class YaazhDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun equalizerPresetDao(): EqualizerPresetDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun searchHistoryDao(): SearchHistoryDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideYaazhDatabase(@ApplicationContext context: Context): YaazhDatabase {
        lateinit var dbRef: YaazhDatabase
        dbRef = Room.databaseBuilder(
            context,
            YaazhDatabase::class.java,
            "yaazh_library.db",
        )
            .addCallback(
                object : RoomDatabase.Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                            val builtIns = DefaultEqualizerPresets.builtInPresets.map { preset ->
                                EqualizerPresetEntity(
                                    name = preset.name,
                                    bandLevelsJson = Json.encodeToString(preset.bandLevelsMb),
                                    isBuiltIn = true,
                                )
                            }
                            dbRef.equalizerPresetDao().insertAllIgnore(builtIns)
                        }
                    }
                },
            )
            .build()
        return dbRef
    }

    @Provides
    fun provideSongDao(db: YaazhDatabase): SongDao = db.songDao()

    @Provides
    fun providePlaylistDao(db: YaazhDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun providePlaybackHistoryDao(db: YaazhDatabase): PlaybackHistoryDao = db.playbackHistoryDao()

    @Provides
    fun provideEqualizerPresetDao(db: YaazhDatabase): EqualizerPresetDao = db.equalizerPresetDao()

    @Provides
    fun provideLyricsDao(db: YaazhDatabase): LyricsDao = db.lyricsDao()

    @Provides
    fun provideSearchHistoryDao(db: YaazhDatabase): SearchHistoryDao = db.searchHistoryDao()
}
