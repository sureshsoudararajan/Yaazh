package com.sureshsoudararajan.yaazh.data.repository

import android.content.Context
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegStreamBridge
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.model.LyricLine
import com.sureshsoudararajan.yaazh.core.model.LyricsData
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.LyricsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class LyricsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val lyricsDao: LyricsDao,
    private val dispatchers: DispatcherProvider,
) : LyricsRepository {

    @OptIn(UnstableApi::class)
    override suspend fun loadLyricsForSong(song: Song): LyricsData? = withContext(dispatchers.io) {
        // 1. User-saved or previously imported lyrics in DB
        lyricsDao.getForSong(song.id)?.let { entity ->
            return@withContext LrcParser.parse(song.id, entity.rawText, entity.sourceLabel)
        }

        // 2. Sidecar .lrc / .txt file next to audio file
        if (song.filePath.startsWith("/") && PathValidator.isSafeLocalFile(song.filePath)) {
            val audioFile = File(song.filePath)
            val baseName = audioFile.nameWithoutExtension
            val parent = audioFile.parentFile
            if (parent != null && parent.isDirectory) {
                val sidecar = listOf("$baseName.lrc", "$baseName.LRC", "$baseName.txt")
                    .map { File(parent, it) }
                    .firstOrNull { it.exists() && it.isFile && it.length() in 1..512_000 }
                if (sidecar != null) {
                    val text = runCatching { sidecar.readText(Charsets.UTF_8) }.getOrNull()
                    if (!text.isNullOrBlank()) {
                        return@withContext LrcParser.parse(song.id, text, sidecar.name)
                    }
                }
            }
        }

        // 3. Embedded lyrics via FFmpeg probe
        if (FfmpegNativeBridge.isLibraryLoaded && song.contentUri.isNotBlank()) {
            val uri = song.contentUri.toUri()
            val ds = DefaultDataSource.Factory(context).createDataSource()
            val probed = FfmpegStreamBridge(ds, uri).use { bridge ->
                FfmpegNativeBridge.probeMetadata(bridge)
            }
            val embedded = probed?.lyrics
            if (!embedded.isNullOrBlank()) {
                return@withContext LrcParser.parse(song.id, embedded, "Embedded tags")
            }
        }
        null
    }

    override suspend fun importLrcFile(songId: Long, uriString: String): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            runCatching {
                val uri = uriString.toUri()
                val fileName = resolveDisplayName(uri) ?: uri.lastPathSegment.orEmpty()
                if (!fileName.endsWith(".lrc", ignoreCase = true)) {
                    return@withContext AppResult.Error(
                        "Only .lrc lyrics files are supported (selected: ${fileName.ifBlank { "unknown" }})",
                    )
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext AppResult.Error("Unable to read selected .lrc file")
                val raw = decodeLrcBytes(bytes)
                val parsed = LrcParser.parse(songId, raw, fileName.ifBlank { "Imported LRC" })
                if (parsed.lines.isEmpty()) {
                    return@withContext AppResult.Error("Selected .lrc file is empty")
                }
                lyricsDao.upsert(
                    LyricsEntity(
                        songId = songId,
                        isSynchronized = parsed.isSynchronized,
                        rawText = raw,
                        sourceLabel = parsed.sourceLabel,
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
                AppResult.Success(parsed)
            }.getOrElse { err ->
                AppResult.Error(err.localizedMessage ?: "Failed to import .lrc file", err)
            }
        }

    private fun resolveDisplayName(uri: android.net.Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override suspend fun saveManualLyrics(songId: Long, rawText: String): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            val parsed = LrcParser.parse(songId, rawText, "Edited locally")
            lyricsDao.upsert(
                LyricsEntity(
                    songId = songId,
                    isSynchronized = parsed.isSynchronized,
                    rawText = rawText,
                    sourceLabel = parsed.sourceLabel,
                    updatedAtMs = System.currentTimeMillis(),
                ),
            )
            AppResult.Success(parsed)
        }

    override suspend fun fetchOnlineLyrics(song: Song, customQuery: String?): AppResult<LyricsData> =
        withContext(dispatchers.io) {
            val cleanedFileQuery = LrcQueryBuilder.cleanFileNameQuery(song.fileName)
            val metadataQuery = listOf(song.artist, song.title)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
                .joinToString(" ")
            val primaryQuery = customQuery?.trim()?.takeIf { it.isNotBlank() }
                ?: cleanedFileQuery.ifBlank { metadataQuery }

            if (primaryQuery.isBlank()) {
                return@withContext AppResult.Error("No file name or title available to search")
            }

            val candidatesToTry = buildList {
                add(primaryQuery)
                if (customQuery.isNullOrBlank() && metadataQuery.isNotBlank() && !metadataQuery.equals(primaryQuery, ignoreCase = true)) {
                    add(metadataQuery)
                }
            }

            var networkFailure: Throwable? = null
            for (query in candidatesToTry) {
                val result = runCatching { queryLrclibSearch(query) }
                result.onFailure { networkFailure = it }
                val records = result.getOrNull().orEmpty()
                val best = selectBestLrclibRecord(records, song.durationMs)
                if (best != null) {
                    val synced = best.syncedLyrics?.trim()?.takeIf { it.isNotEmpty() }
                    val plain = best.plainLyrics?.trim()?.takeIf { it.isNotEmpty() }
                    val chosenText = synced ?: plain ?: continue
                    val trackLabel = best.trackName?.takeIf { it.isNotBlank() } ?: query
                    val sourceLabel = "LRCLIB • $trackLabel"
                    val parsed = LrcParser.parse(song.id, chosenText, sourceLabel)
                    lyricsDao.upsert(
                        LyricsEntity(
                            songId = song.id,
                            isSynchronized = parsed.isSynchronized,
                            rawText = chosenText,
                            sourceLabel = sourceLabel,
                            updatedAtMs = System.currentTimeMillis(),
                        ),
                    )
                    return@withContext AppResult.Success(parsed)
                }
            }

            if (networkFailure != null) {
                AppResult.Error(
                    "Unable to reach LRCLIB. Check your internet connection.",
                    networkFailure,
                )
            } else {
                AppResult.Error("No lyrics found on LRCLIB for \"$primaryQuery\". Try editing the search query.")
            }
        }

    private fun queryLrclibSearch(query: String): List<LrclibRecord> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://lrclib.net/api/search?q=$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", LRCLIB_USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("LRCLIB HTTP $code")
            }
            lrclibJson.decodeFromString<List<LrclibRecord>>(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun selectBestLrclibRecord(records: List<LrclibRecord>, songDurationMs: Long): LrclibRecord? {
        val usable = records.filter {
            !it.instrumental &&
                (!it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank())
        }
        if (usable.isEmpty()) return null
        val targetSec = songDurationMs / 1000.0
        return usable.minWithOrNull(
            compareBy<LrclibRecord> { if (!it.syncedLyrics.isNullOrBlank()) 0 else 1 }
                .thenBy { record ->
                    val recDur = record.duration ?: 0.0
                    if (targetSec > 0.0 && recDur > 0.0) abs(recDur - targetSec) else 999.0
                },
        )
    }

    private fun decodeLrcBytes(bytes: ByteArray): String {
        val charset: Charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return bytes.toString(charset).removePrefix("\uFEFF")
    }

    @Serializable
    private data class LrclibRecord(
        val id: Long = 0L,
        val trackName: String? = null,
        val artistName: String? = null,
        val albumName: String? = null,
        val duration: Double? = null,
        val instrumental: Boolean = false,
        val plainLyrics: String? = null,
        val syncedLyrics: String? = null,
    )

    companion object {
        private const val LRCLIB_USER_AGENT =
            "Yaazh Offline Music Player/1.0 (https://github.com/sureshsoudararajan/Yaazh)"
        private val lrclibJson = Json { ignoreUnknownKeys = true }
    }
}

object LrcQueryBuilder {
    private val leadingTrackRegex = Regex("^\\d{1,3}[.\\-_\\s]+")
    private val bracketTagRegex = Regex("[\\[\\(][^\\]\\)]*(320|128|kbps|flac|mp3|opus|m4a|official|audio|video|lyric|lyrics|hq|hd|remaster|feat\\.?)[\\]\\)]", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("\\s{2,}")

    fun cleanFileNameQuery(rawName: String): String {
        if (rawName.isBlank()) return ""
        val withoutExt = rawName.substringBeforeLast('/').substringBeforeLast('.')
        val withoutTags = bracketTagRegex.replace(withoutExt, " ")
        val spaced = withoutTags.replace('_', ' ').replace(multiSpaceRegex, " ").trim()
        val withoutTrackNum = leadingTrackRegex.replace(spaced, "").trim()
        return withoutTrackNum.trim('-', ' ', '.').trim()
    }
}

object LrcParser {
    private val timestampRegex = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.,:](\\d{1,3}))?\\]")

    fun parse(songId: Long, rawText: String, sourceLabel: String = ""): LyricsData {
        val timedLines = mutableListOf<LyricLine>()
        val plainLines = mutableListOf<LyricLine>()

        for (rawLine in rawText.lines()) {
            val line = rawLine.removePrefix("\uFEFF").trim()
            if (line.isEmpty()) continue
            val matches = timestampRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val lyricBody = timestampRegex.replace(line, "").trim()
                for (m in matches) {
                    val min = m.groupValues[1].toLongOrNull() ?: 0L
                    val sec = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracStr = m.groupValues[3]
                    val msPart = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = min * 60_000L + sec * 1000L + msPart
                    timedLines += LyricLine(timestampMs = totalMs, text = lyricBody.ifBlank { "♪" })
                }
            } else if (!line.startsWith("[")) {
                plainLines += LyricLine(timestampMs = 0L, text = line)
            }
        }

        val isSync = timedLines.isNotEmpty()
        val finalLines = when {
            isSync -> timedLines.sortedBy { it.timestampMs }
            plainLines.isNotEmpty() -> plainLines
            else -> rawText.lines()
                .map { it.removePrefix("\uFEFF").trim() }
                .filter { it.isNotEmpty() }
                .map { LyricLine(timestampMs = 0L, text = it) }
        }
        return LyricsData(
            songId = songId,
            isSynchronized = isSync,
            lines = finalLines,
            rawText = rawText,
            sourceLabel = sourceLabel,
        )
    }

    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timestampMs <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
