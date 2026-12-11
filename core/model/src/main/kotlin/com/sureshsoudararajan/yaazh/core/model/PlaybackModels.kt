package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

@Serializable
enum class AudioFocusBehavior {
    DUCK_AND_PAUSE,
    ALWAYS_PAUSE,
    IGNORE,
}

@Serializable
enum class HeadsetBehavior {
    PAUSE_ON_UNPLUG,
    RESUME_ON_PLUG,
    PAUSE_AND_RESUME,
    DO_NOTHING,
}

@Serializable
enum class ReplayGainMode {
    OFF,
    TRACK,
    ALBUM,
}

@Serializable
enum class AudioEnginePreference {
    AUTO,
    MEDIA3_NATIVE,
    FFMPEG_PREFERRED,
}

@Serializable
data class PlaybackState(
    val currentSong: Song? = null,
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val sleepTimerRemainingMs: Long? = null,
    val activeDecoderName: String = "",
    val errorMessage: String? = null,
)

@Serializable
data class DecoderDiagnostics(
    val media3Version: String,
    val ffmpegAvailable: Boolean,
    val ffmpegVersion: String,
    val supportedFormats: List<AudioFormat>,
    val activeAudioSessionId: Int,
    val outputSampleRateHz: Int,
    val deviceSupportsEqualizer: Boolean,
    val deviceEqualizerBands: Int,
    val deviceSupportsBassBoost: Boolean,
    val deviceSupportsVirtualizer: Boolean,
    val deviceSupportsLoudnessEnhancer: Boolean,
)
