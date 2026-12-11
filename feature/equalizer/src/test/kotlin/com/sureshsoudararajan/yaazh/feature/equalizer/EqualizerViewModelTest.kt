package com.sureshsoudararajan.yaazh.feature.equalizer

import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.AudioEffectsState
import com.sureshsoudararajan.yaazh.core.model.DefaultEqualizerPresets
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.core.model.SortOrder
import com.sureshsoudararajan.yaazh.domain.repository.EqualizerRepository
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EqualizerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `falls back to built-in presets and surfaces repository validation messages`() = runTest {
        val presetsFlow = MutableStateFlow<List<EqualizerPreset>>(emptyList())
        val vm = EqualizerViewModel(
            equalizerRepository = object : EqualizerRepository {
                override val audioEffectsState = MutableStateFlow(AudioEffectsState())
                override fun observePresets(): Flow<List<EqualizerPreset>> = presetsFlow
                override suspend fun setEqualizerEnabled(enabled: Boolean) = Unit
                override suspend fun setBandLevel(bandIndex: Int, levelMb: Int) = Unit
                override suspend fun applyPreset(preset: EqualizerPreset) = Unit
                override suspend fun saveCustomPreset(name: String, bandLevelsMb: List<Int>): AppResult<EqualizerPreset> =
                    if (name == "Flat") {
                        AppResult.Error("Built-in presets cannot be overwritten")
                    } else {
                        AppResult.Success(EqualizerPreset(id = 100L, name = name, bandLevelsMb = bandLevelsMb, isBuiltIn = false))
                    }
                override suspend fun renamePreset(presetId: Long, newName: String) =
                    if (presetId <= 10L) AppResult.Error("Built-in presets cannot be renamed") else AppResult.Success(Unit)
                override suspend fun deletePreset(presetId: Long) =
                    if (presetId <= 10L) AppResult.Error("Built-in presets cannot be deleted") else AppResult.Success(Unit)
                override suspend fun setBassBoost(enabled: Boolean, strength: Int) = Unit
                override suspend fun setVirtualizer(enabled: Boolean, strength: Int) = Unit
                override suspend fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int) = Unit
                override suspend fun setBalance(balance: Float) = Unit
                override suspend fun setMonoEnabled(enabled: Boolean) = Unit
                override suspend fun setReplayGainMode(mode: ReplayGainMode) = Unit
                override suspend fun setVolumeBoostDb(db: Float) = Unit
            },
            preferencesRepository = fakePrefsRepo(),
        )

        val collector = backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }
        assertEquals(DefaultEqualizerPresets.builtInPresets, vm.uiState.value.presets)

        vm.saveCustomPreset("Flat")
        assertEquals("Built-in presets cannot be overwritten", vm.uiState.value.message)
        vm.clearMessage()
        assertNull(vm.uiState.value.message)

        vm.saveCustomPreset("Late Night")
        assertEquals("Saved preset \"Late Night\"", vm.uiState.value.message)

        vm.renamePreset(1L, "X")
        assertEquals("Built-in presets cannot be renamed", vm.uiState.value.message)

        vm.deletePreset(200L)
        assertEquals("Preset deleted", vm.uiState.value.message)

        collector.cancel()
    }

    private fun fakePrefsRepo(): PreferencesRepository = object : PreferencesRepository {
        override val appearancePreferences = flowOf(AppearancePreferences())
        override val playbackPreferences = flowOf(PlaybackPreferences())
        override val excludedFolders = flowOf(emptySet<String>())
        override val safTreeUris = flowOf(emptySet<String>())
        override val songSortOrder = flowOf(SortOrder.TITLE_ASC)
        override suspend fun updateAppearance(transform: (AppearancePreferences) -> AppearancePreferences) = Unit
        override suspend fun updatePlaybackPreferences(transform: (PlaybackPreferences) -> PlaybackPreferences) = Unit
        override suspend fun setExcludedFolders(folders: Set<String>) = Unit
        override suspend fun addSafTreeUri(uri: String) = Unit
        override suspend fun removeSafTreeUri(uri: String) = Unit
        override suspend fun setSongSortOrder(sortOrder: SortOrder) = Unit
        override suspend fun resetAllPreferences() = Unit
    }
}
