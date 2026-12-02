package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    private val dataSource: YaazhPreferencesDataSource,
) : PreferencesRepository {
    override val appearancePreferences: Flow<AppearancePreferences> = dataSource.appearancePreferences
    override val playbackPreferences: Flow<PlaybackPreferences> = dataSource.playbackPreferences
    override val excludedFolders: Flow<Set<String>> = dataSource.excludedFolders
    override val safTreeUris: Flow<Set<String>> = dataSource.safTreeUris
    override val songSortOrder: Flow<SortOrder> = dataSource.songSortOrder

    override suspend fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences) {
        dataSource.updateAppearance(transform)
    }

    override suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) {
        dataSource.updatePlaybackPreferences(transform)
    }

    override suspend fun setExcludedFolders(folders: Set<String>) {
        dataSource.setExcludedFolders(folders)
    }

    override suspend fun addSafTreeUri(uri: String) {
        val current = dataSource.safTreeUris.first()
        dataSource.setSafTreeUris(current + uri)
    }

    override suspend fun removeSafTreeUri(uri: String) {
        val current = dataSource.safTreeUris.first()
        dataSource.setSafTreeUris(current - uri)
    }

    override suspend fun setSongSortOrder(sortOrder: SortOrder) {
        dataSource.setSongSortOrder(sortOrder)
    }

    override suspend fun resetAllPreferences() {
        dataSource.resetAll()
    }
}
