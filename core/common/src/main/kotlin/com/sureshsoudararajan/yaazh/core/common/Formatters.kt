package com.sureshsoudararajan.yaazh.core.common

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {
    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            String.format(Locale.US, "%d %s", bytes, units[0])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatSampleRate(sampleRateHz: Int): String {
        if (sampleRateHz <= 0) return ""
        val khz = sampleRateHz / 1000.0
        return if (sampleRateHz % 1000 == 0) {
            String.format(Locale.US, "%.0f kHz", khz)
        } else {
            String.format(Locale.US, "%.1f kHz", khz)
        }
    }

    fun formatAudioSpecs(
        formatName: String,
        bitDepth: Int?,
        sampleRateHz: Int,
        bitrateKbps: Int,
    ): String {
        val parts = buildList {
            if (formatName.isNotBlank() && formatName != "Unknown") add(formatName)
            if (bitDepth != null && bitDepth > 0) add("$bitDepth-bit")
            if (sampleRateHz > 0) add(formatSampleRate(sampleRateHz))
            if (bitrateKbps > 0) add("$bitrateKbps kbps")
        }
        return parts.joinToString(" • ")
    }
}
