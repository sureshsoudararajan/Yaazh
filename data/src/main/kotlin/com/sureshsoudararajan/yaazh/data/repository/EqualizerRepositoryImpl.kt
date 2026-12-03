package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.audio.dsp.AudioEffectsController
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.database.dao.EqualizerPresetDao
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.AudioEffectsState
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.ReplayGainMode
import com.sureshsoudararajan.yaazh.domain.repository.EqualizerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EqualizerRepositoryImpl @Inject constructor(
    private val effectsController: AudioEffectsController,
    private val playbackController: PlaybackController,
    private val presetDao: EqualizerPresetDao,
    private val preferencesDataSource: YaazhPreferencesDataSource,
    private val dispatchers: DispatcherProvider,
) : EqualizerRepository {

    override val audioEffectsState: Flow<AudioEffectsState> = effectsController.state

    override fun observePresets(): Flow<List<EqualizerPreset>> =
        presetDao.observePresets().map { list -> list.map { it.toDomain() } }

    override suspend fun setEqualizerEnabled(enabled: Boolean) = withContext(dispatchers.io) {
        effectsController.setEqualizerEnabled(enabled)
    }

    override suspend fun setBandLevel(bandIndex: Int, levelMb: Int) = withContext(dispatchers.io) {
        effectsController.setBandLevel(bandIndex, levelMb)
    }

    override suspend fun applyPreset(preset: EqualizerPreset) = withContext(dispatchers.io) {
        effectsController.applyPreset(preset)
    }

    override suspend fun saveCustomPreset(name: String, bandLevelsMb: List<Int>): AppResult<EqualizerPreset> =
        withContext(dispatchers.io) {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@withContext AppResult.Error("Preset name cannot be empty")
            val entity = EqualizerPresetEntity(
                name = trimmed,
                bandLevelsJson = Json.encodeToString(bandLevelsMb),
                isBuiltIn = false,
            )
            val id = presetDao.upsert(entity)
            AppResult.Success(entity.copy(id = id).toDomain())
        }

    override suspend fun renamePreset(presetId: Long, newName: String): AppResult<Unit> =
        withContext(dispatchers.io) {
            val trimmed = newName.trim()
            if (trimmed.isBlank()) return@withContext AppResult.Error("Preset name cannot be empty")
            presetDao.renameCustomPreset(presetId, trimmed)
            AppResult.Success(Unit)
        }

    override suspend fun deletePreset(presetId: Long): AppResult<Unit> =
        withContext(dispatchers.io) {
            presetDao.deleteCustomPreset(presetId)
            AppResult.Success(Unit)
        }

    override suspend fun setBassBoost(enabled: Boolean, strength: Int) = withContext(dispatchers.io) {
        effectsController.setBassBoost(enabled, strength)
    }

    override suspend fun setVirtualizer(enabled: Boolean, strength: Int) = withContext(dispatchers.io) {
        effectsController.setVirtualizer(enabled, strength)
    }

    override suspend fun setLoudnessEnhancer(enabled: Boolean, gainMb: Int) = withContext(dispatchers.io) {
        effectsController.setLoudnessEnhancer(enabled, gainMb)
    }

    override suspend fun setBalance(balance: Float) = withContext(dispatchers.io) {
        val clamped = balance.coerceIn(-1f, 1f)
        playbackController.yaazhAudioProcessor.balance = clamped
        effectsController.updateDspState(balance = clamped)
        preferencesDataSource.setBalance(clamped)
    }

    override suspend fun setMonoEnabled(enabled: Boolean) = withContext(dispatchers.io) {
        playbackController.yaazhAudioProcessor.monoEnabled = enabled
        effectsController.updateDspState(monoEnabled = enabled)
        preferencesDataSource.setMonoEnabled(enabled)
    }

    override suspend fun setReplayGainMode(mode: ReplayGainMode) = withContext(dispatchers.io) {
        effectsController.updateDspState(replayGainMode = mode)
        preferencesDataSource.setReplayGainMode(mode)
    }

    override suspend fun setVolumeBoostDb(db: Float) = withContext(dispatchers.io) {
        val clamped = db.coerceIn(0f, 6f)
        playbackController.yaazhAudioProcessor.volumeBoostDb = clamped
        effectsController.updateDspState(volumeBoostDb = clamped)
        preferencesDataSource.setVolumeBoostDb(clamped)
    }
}
