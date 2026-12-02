package com.sureshsoudararajan.yaazh.data.di

import com.sureshsoudararajan.yaazh.core.common.DefaultDispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.data.lyrics.HttpUrlConnectionLyricsHttpClient
import com.sureshsoudararajan.yaazh.data.lyrics.LrclibLyricsProvider
import com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpClient
import com.sureshsoudararajan.yaazh.data.repository.EqualizerRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.LibraryRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.LyricsRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.MetadataRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.PlaybackRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.PlaylistRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.PreferencesRepositoryImpl
import com.sureshsoudararajan.yaazh.data.repository.SearchRepositoryImpl
import com.sureshsoudararajan.yaazh.domain.repository.EqualizerRepository
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProvider
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import com.sureshsoudararajan.yaazh.domain.repository.MetadataRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaybackRepository
import com.sureshsoudararajan.yaazh.domain.repository.PlaylistRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import com.sureshsoudararajan.yaazh.domain.repository.SearchRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindDispatcherProvider(impl: DefaultDispatcherProvider): DispatcherProvider

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(impl: PreferencesRepositoryImpl): PreferencesRepository

    @Binds
    @Singleton
    abstract fun bindPlaybackRepository(impl: PlaybackRepositoryImpl): PlaybackRepository

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(impl: LibraryRepositoryImpl): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindEqualizerRepository(impl: EqualizerRepositoryImpl): EqualizerRepository

    @Binds
    @Singleton
    abstract fun bindPlaylistRepository(impl: PlaylistRepositoryImpl): PlaylistRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchRepositoryImpl): SearchRepository

    @Binds
    @Singleton
    abstract fun bindLyricsHttpClient(impl: HttpUrlConnectionLyricsHttpClient): LyricsHttpClient

    @Binds
    @Singleton
    abstract fun bindLyricsProvider(impl: LrclibLyricsProvider): LyricsProvider

    @Binds
    @Singleton
    abstract fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository

    @Binds
    @Singleton
    abstract fun bindMetadataRepository(impl: MetadataRepositoryImpl): MetadataRepository
}
