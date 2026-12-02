package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

@Serializable
data class EqualizerPreset(
    val id: Long = 0L,
    val name: String,
    val bandLevelsMb: List<Int>,
    val isBuiltIn: Boolean = false,
)

@Serializable
data class EqualizerBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int,
    val minLevelMb: Int,
    val maxLevelMb: Int,
)

@Serializable
data class AudioEffectsState(
    val equalizerEnabled: Boolean = false,
    val bandCount: Int = 5,
    val bands: List<EqualizerBandInfo> = emptyList(),
    val activePresetName: String = "Normal",
    val bassBoostEnabled: Boolean = false,
    val bassBoostStrength: Int = 0,
    val virtualizerEnabled: Boolean = false,
    val virtualizerStrength: Int = 0,
    val loudnessEnabled: Boolean = false,
    val loudnessGainMb: Int = 0,
    val balance: Float = 0f,
    val monoEnabled: Boolean = false,
    val replayGainMode: ReplayGainMode = ReplayGainMode.OFF,
    val volumeBoostDb: Float = 0f,
    val equalizerSupported: Boolean = false,
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val loudnessSupported: Boolean = false,
)

object DefaultEqualizerPresets {
    val builtInPresets: List<EqualizerPreset> = listOf(
        EqualizerPreset(1, "Normal", listOf(0, 0, 0, 0, 0), isBuiltIn = true),
        EqualizerPreset(2, "Flat", listOf(0, 0, 0, 0, 0), isBuiltIn = true),
        EqualizerPreset(3, "Classical", listOf(400, 200, -100, 250, 400), isBuiltIn = true),
        EqualizerPreset(4, "Dance", listOf(500, 200, 100, 300, 400), isBuiltIn = true),
        EqualizerPreset(5, "Electronic", listOf(450, 150, -150, 250, 500), isBuiltIn = true),
        EqualizerPreset(6, "Hip-Hop", listOf(550, 350, 0, 100, 300), isBuiltIn = true),
        EqualizerPreset(7, "Jazz", listOf(300, 150, -150, 200, 350), isBuiltIn = true),
        EqualizerPreset(8, "Pop", listOf(-100, 250, 400, 200, -100), isBuiltIn = true),
        EqualizerPreset(9, "Rock", listOf(450, 250, -150, 250, 450), isBuiltIn = true),
        EqualizerPreset(10, "Acoustic", listOf(300, 150, 100, 250, 200), isBuiltIn = true),
        EqualizerPreset(11, "Vocal", listOf(-200, 0, 450, 300, -100), isBuiltIn = true),
        EqualizerPreset(12, "Bass Boost", listOf(600, 400, 0, 0, 0), isBuiltIn = true),
        EqualizerPreset(13, "Treble Boost", listOf(0, 0, 100, 400, 600), isBuiltIn = true),
        EqualizerPreset(14, "Custom", listOf(0, 0, 0, 0, 0), isBuiltIn = true),
    )

    fun resampleBands(fiveBandMb: List<Int>, targetBandCount: Int): List<Int> {
        if (targetBandCount <= 0 || fiveBandMb.isEmpty()) return emptyList()
        if (targetBandCount == fiveBandMb.size) return fiveBandMb
        if (fiveBandMb.size == 1) return List(targetBandCount) { fiveBandMb[0] }
        return List(targetBandCount) { idx ->
            val pos = idx.toFloat() * (fiveBandMb.size - 1) / (targetBandCount - 1)
            val low = pos.toInt().coerceIn(0, fiveBandMb.lastIndex)
            val high = (low + 1).coerceIn(0, fiveBandMb.lastIndex)
            val fraction = pos - low
            (fiveBandMb[low] + (fiveBandMb[high] - fiveBandMb[low]) * fraction).toInt()
        }
    }
}
