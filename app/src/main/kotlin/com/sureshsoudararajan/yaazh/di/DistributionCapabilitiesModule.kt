package com.sureshsoudararajan.yaazh.di

import com.sureshsoudararajan.yaazh.BuildConfig
import com.sureshsoudararajan.yaazh.core.common.DistributionCapabilities
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DistributionCapabilitiesModule {
    @Provides
    @Singleton
    fun provideDistributionCapabilities(): DistributionCapabilities =
        object : DistributionCapabilities {
            override val supportsAllFilesAccess: Boolean = BuildConfig.ENABLE_ALL_FILES_ACCESS
        }
}
