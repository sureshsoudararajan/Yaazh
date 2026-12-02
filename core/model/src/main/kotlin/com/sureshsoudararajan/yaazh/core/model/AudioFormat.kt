package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

/**
 * Supported audio container/codec classifications and their decoder routing tier.
 */
@Serializable
enum class DecoderTier {
    MEDIA3_PLATFORM,
    FFMPEG_EXTENSION,
    UNKNOWN,
}

@Serializable
enum class AudioFormat(
    val displayName: String,
    val extensions: Set<String>,
    val mimeTypes: Set<String>,
    val decoderTier: DecoderTier,
    val isLossless: Boolean,
) {
    MP3("MP3", setOf("mp3"), setOf("audio/mpeg", "audio/mp3"), DecoderTier.MEDIA3_PLATFORM, false),
    AAC("AAC", setOf("aac", "adts"), setOf("audio/aac", "audio/aacp"), DecoderTier.MEDIA3_PLATFORM, false),
    M4A("M4A", setOf("m4a", "mp4", "m4b"), setOf("audio/mp4", "audio/m4a"), DecoderTier.MEDIA3_PLATFORM, false),
    WAV("WAV", setOf("wav", "wave"), setOf("audio/wav", "audio/x-wav", "audio/wave"), DecoderTier.MEDIA3_PLATFORM, true),
    FLAC("FLAC", setOf("flac"), setOf("audio/flac", "audio/x-flac"), DecoderTier.MEDIA3_PLATFORM, true),
    OGG("OGG Vorbis", setOf("ogg", "oga"), setOf("audio/ogg", "application/ogg", "audio/vorbis"), DecoderTier.MEDIA3_PLATFORM, false),
    OPUS("Opus", setOf("opus"), setOf("audio/opus"), DecoderTier.MEDIA3_PLATFORM, false),
    WMA("WMA", setOf("wma"), setOf("audio/x-ms-wma"), DecoderTier.FFMPEG_EXTENSION, false),
    AIFF("AIFF", setOf("aiff", "aif", "aifc"), setOf("audio/aiff", "audio/x-aiff"), DecoderTier.FFMPEG_EXTENSION, true),
    ALAC("ALAC", setOf("alac"), setOf("audio/alac"), DecoderTier.FFMPEG_EXTENSION, true),
    AMR("AMR", setOf("amr", "awb"), setOf("audio/amr", "audio/amr-wb"), DecoderTier.MEDIA3_PLATFORM, false),
    APE("Monkey's Audio (APE)", setOf("ape"), setOf("audio/ape", "audio/x-ape"), DecoderTier.FFMPEG_EXTENSION, true),
    WAVPACK("WavPack", setOf("wv"), setOf("audio/wavpack", "audio/x-wavpack"), DecoderTier.FFMPEG_EXTENSION, true),
    TTA("True Audio (TTA)", setOf("tta"), setOf("audio/tta", "audio/x-tta"), DecoderTier.FFMPEG_EXTENSION, true),
    AC3("Dolby AC-3", setOf("ac3"), setOf("audio/ac3"), DecoderTier.FFMPEG_EXTENSION, false),
    EAC3("Dolby E-AC-3", setOf("eac3", "ec3"), setOf("audio/eac3"), DecoderTier.FFMPEG_EXTENSION, false),
    DTS("DTS", setOf("dts", "dtshd"), setOf("audio/vnd.dts", "audio/vnd.dts.hd"), DecoderTier.FFMPEG_EXTENSION, false),
    DSF("DSD (DSF)", setOf("dsf"), setOf("audio/dsf", "audio/x-dsf"), DecoderTier.FFMPEG_EXTENSION, true),
    DFF("DSD (DFF)", setOf("dff", "dsdiff"), setOf("audio/dff", "audio/x-dff"), DecoderTier.FFMPEG_EXTENSION, true),
    MKA("Matroska Audio", setOf("mka"), setOf("audio/x-matroska"), DecoderTier.FFMPEG_EXTENSION, false),
    CAF("Core Audio Format", setOf("caf"), setOf("audio/x-caf"), DecoderTier.FFMPEG_EXTENSION, false),
    UNKNOWN("Unknown", emptySet(), emptySet(), DecoderTier.UNKNOWN, false);

    companion object {
        fun fromExtension(ext: String): AudioFormat {
            val normalized = ext.lowercase().trimStart('.')
            return entries.firstOrNull { normalized in it.extensions } ?: UNKNOWN
        }

        fun fromMimeType(mimeType: String?): AudioFormat {
            if (mimeType.isNullOrBlank()) return UNKNOWN
            val normalized = mimeType.lowercase().substringBefore(';').trim()
            return entries.firstOrNull { normalized in it.mimeTypes } ?: UNKNOWN
        }
    }
}
