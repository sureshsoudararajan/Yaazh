package com.sureshsoudararajan.yaazh.data.repository

import android.app.RecoverableSecurityException
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.system.Os
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegStreamBridge
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsCacheDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.toDomain
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.MetadataEditRequest
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.domain.repository.MetadataRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val lyricsDao: LyricsDao,
    private val lyricsCacheDao: LyricsCacheDao,
    private val dispatchers: DispatcherProvider,
    private val playbackController: PlaybackController,
) : MetadataRepository {

    @OptIn(UnstableApi::class)
    override suspend fun readFullMetadata(song: Song): AppResult<MetadataEditRequest> =
        withContext(dispatchers.io) {
            val dbLyrics = lyricsDao.getForSong(song.id)?.rawText
            val probed = if (FfmpegNativeBridge.isLibraryLoaded && song.contentUri.isNotBlank()) {
                val uri = song.contentUri.toUri()
                val ds = DefaultDataSource.Factory(context).createDataSource()
                FfmpegStreamBridge(ds, uri).use { bridge ->
                    FfmpegNativeBridge.probeMetadata(bridge)
                }
            } else {
                null
            }

            AppResult.Success(
                MetadataEditRequest(
                    songId = song.id,
                    title = probed?.title?.takeIf { it.isNotBlank() } ?: song.title,
                    artist = probed?.artist?.takeIf { it.isNotBlank() } ?: song.artist,
                    album = probed?.album?.takeIf { it.isNotBlank() } ?: song.album,
                    albumArtist = probed?.albumArtist?.takeIf { it.isNotBlank() } ?: song.albumArtist,
                    genre = probed?.genre?.takeIf { it.isNotBlank() } ?: song.genre,
                    year = probed?.date?.take(4)?.toIntOrNull() ?: song.year,
                    trackNumber = probed?.track?.substringBefore('/')?.trim()?.toIntOrNull() ?: song.trackNumber,
                    discNumber = probed?.disc?.substringBefore('/')?.trim()?.toIntOrNull() ?: song.discNumber,
                    composer = probed?.composer?.takeIf { it.isNotBlank() } ?: song.composer,
                    lyrics = dbLyrics ?: probed?.lyrics?.takeIf { it.isNotBlank() },
                ),
            )
        }

    override suspend fun writeMetadata(request: MetadataEditRequest): AppResult<Song> =
        withContext(dispatchers.io) {
            val entity = songDao.getById(request.songId)
                ?: return@withContext AppResult.Error("Song not found in database")
            val format = AudioFormat.entries.firstOrNull { it.name == entity.audioFormatName } ?: AudioFormat.UNKNOWN
            if (format != AudioFormat.MP3 && format != AudioFormat.FLAC) {
                return@withContext AppResult.Error(
                    "In-file tag editing is only supported for MP3 and FLAC files (${format.displayName} cannot be rewritten).",
                )
            }

            val stagedFile = File.createTempFile("yaazh_tag_", ".tmp", context.cacheDir)
            var suspension: PlaybackController.ActiveSongSuspension? = null
            var updatedSongForResume: Song? = null
            try {
                val input = openReadableStream(entity.contentUri, entity.filePath)
                    ?: return@withContext AppResult.Error("Cannot open audio file for reading.")
                val rewritten = input.use { stream ->
                    stageAudioTagRewriteToFile(
                        stream = stream,
                        format = format,
                        request = request,
                        stagedFile = stagedFile,
                        cacheDirUsableBytes = context.cacheDir.usableSpace,
                    )
                }
                if (rewritten != null) {
                    return@withContext AppResult.Error(rewritten)
                }

                suspension = playbackController.suspendIfPlayingSong(entity.id)
                val writeError = commitStagedFile(entity.contentUri, entity.filePath, stagedFile)
                if (writeError != null) {
                    return@withContext AppResult.Error(writeError)
                }
                if (entity.filePath.startsWith("/") && PathValidator.isSafeLocalFile(entity.filePath)) {
                    MediaScannerConnection.scanFile(context, arrayOf(entity.filePath), null, null)
                }

                val artDir = File(context.filesDir, "artwork")
                var updatedArtUri = entity.artworkUri
                if (request.removeArtwork) {
                    updatedArtUri = null
                    pruneEditedArtworkFiles(artDir, entity.id, keepFileName = null)
                } else if (request.newArtworkBytes != null && request.newArtworkBytes!!.isNotEmpty()) {
                    artDir.mkdirs()
                    val fileName = "edited_${entity.id}_${System.currentTimeMillis()}.jpg"
                    val artFile = File(artDir, fileName)
                    artFile.writeBytes(request.newArtworkBytes!!)
                    pruneEditedArtworkFiles(artDir, entity.id, keepFileName = fileName)
                    updatedArtUri = Uri.fromFile(artFile).toString()
                }

                val updatedEntity = entity.copy(
                    title = request.title.trim(),
                    artist = request.artist.trim(),
                    album = request.album.trim(),
                    albumArtist = request.albumArtist.trim(),
                    genre = request.genre.trim(),
                    year = request.year,
                    trackNumber = request.trackNumber,
                    discNumber = request.discNumber,
                    composer = request.composer.trim(),
                    artworkUri = updatedArtUri,
                    fileSizeBytes = stagedFile.length(),
                )
                songDao.update(updatedEntity)

                request.lyrics?.let { lrc ->
                    val now = System.currentTimeMillis()
                    if (lrc.isNotBlank()) {
                        val parsed = LrcParser.parse(entity.id, lrc)
                        lyricsDao.upsert(
                            LyricsEntity(
                                songId = entity.id,
                                isSynchronized = parsed.isSynchronized,
                                rawText = lrc,
                                sourceLabel = "Embedded / Local",
                                updatedAtMs = now,
                            ),
                        )
                        lyricsCacheDao.deleteNonManualForSong(entity.id)
                        lyricsCacheDao.upsert(
                            LyricsCacheEntity(
                                cacheKey = "manual_song_${entity.id}",
                                songId = entity.id,
                                fileUriOrPath = entity.contentUri.ifBlank { entity.filePath },
                                source = LyricsRepositoryImpl.SOURCE_MANUAL,
                                lrclibId = null,
                                synced = parsed.isSynchronized,
                                content = lrc,
                                instrumental = false,
                                fetchedAt = now,
                                expiresAt = null,
                            ),
                        )
                    } else {
                        lyricsDao.deleteForSong(entity.id)
                        lyricsCacheDao.deleteByKey("manual_song_${entity.id}")
                        lyricsCacheDao.deleteNonManualForSong(entity.id)
                    }
                }

                val domainSong = updatedEntity.toDomain()
                updatedSongForResume = domainSong
                playbackController.resumeAfterFileMutation(domainSong, suspension)
                AppResult.Success(domainSong)
            } finally {
                stagedFile.delete()
                if (updatedSongForResume == null && suspension != null) {
                    playbackController.resumeAfterFileMutation(entity.toDomain(), suspension)
                }
            }
        }

    private fun openReadableStream(contentUri: String, filePath: String): InputStream? {
        if (filePath.startsWith("/") && PathValidator.isSafeLocalFile(filePath)) {
            val f = File(filePath)
            if (f.exists() && f.canRead()) {
                return f.inputStream()
            }
        }
        return context.contentResolver.openInputStream(contentUri.toUri())
    }

    private fun commitStagedFile(
        contentUri: String,
        filePath: String,
        stagedFile: File,
    ): String? {
        if (filePath.startsWith("/") && PathValidator.isSafeLocalFile(filePath)) {
            val target = File(filePath)
            if (target.canWrite()) {
                val parent = target.parentFile
                val stagedLen = stagedFile.length()
                if (parent != null && parent.usableSpace in 1L until (stagedLen + MIN_FREE_HEADROOM_BYTES)) {
                    return "Insufficient storage space on target drive to save edited audio file."
                }
                if (atomicCopyAndReplaceLocal(stagedFile, target)) return null
            }
        }

        val uri = contentUri.toUri()
        // Check available space before truncating via "wt" so disk-full cannot wipe the target file.
        val spaceCheckError = checkDestinationSpaceBeforeTruncate(uri, stagedFile.length())
        if (spaceCheckError != null) return spaceCheckError

        return safeCommitToStreams(
            stagedFile = stagedFile,
            cacheDir = context.cacheDir,
            openInput = { context.contentResolver.openInputStream(uri) },
            openTruncatedOutput = { context.contentResolver.openOutputStream(uri, "wt") },
            mapError = { err ->
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && err is RecoverableSecurityException ->
                        "System write approval is required to modify this file under Scoped Storage."
                    err is SecurityException ->
                        "Android Scoped Storage denied write access to this file. Grant access via SAF folder selection."
                    err != null ->
                        "Failed to save tags to file: ${err.localizedMessage ?: err::class.java.simpleName}"
                    else ->
                        "Could not open file for writing. Grant write access via SAF folder selection."
                }
            },
        )
    }

    private fun checkDestinationSpaceBeforeTruncate(uri: Uri, newSizeBytes: Long): String? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val stat = Os.fstatvfs(pfd.fileDescriptor)
            val availBytes = stat.f_bavail * stat.f_bsize
            val existingSize = pfd.statSize.coerceAtLeast(0L)
            val growthBytes = (newSizeBytes - existingSize).coerceAtLeast(0L)
            if (availBytes in 1L until (growthBytes + MIN_FREE_HEADROOM_BYTES)) {
                return@runCatching "Insufficient storage space to save edited audio file."
            }
        }
        null
    }.getOrNull()

    private companion object {
        const val MIN_FREE_HEADROOM_BYTES = 1024L * 1024L
    }
}

internal fun pruneEditedArtworkFiles(
    artDir: File,
    songId: Long,
    keepFileName: String?,
) {
    if (!artDir.exists()) return
    val prefix = "edited_${songId}_"
    artDir.listFiles()?.forEach { file ->
        if (file.isFile &&
            file.name.startsWith(prefix) &&
            file.name.endsWith(".jpg") &&
            file.name != keepFileName
        ) {
            runCatching { file.delete() }
        }
    }
}

private const val MAX_TAG_HEADER_BYTES = 64 * 1024 * 1024
private const val STREAM_BUFFER_BYTES = 64 * 1024

internal fun stageAudioTagRewriteToFile(
    stream: InputStream,
    format: AudioFormat,
    request: MetadataEditRequest,
    stagedFile: File,
    cacheDirUsableBytes: Long = Long.MAX_VALUE,
): String? = runCatching {
    val headerPrefix = readUpToBytes(stream, 10)
    val (newHeader, trailingPrefix) = when (format) {
        AudioFormat.MP3 -> {
            if (Id3v2TagWriter.hasId3Header(headerPrefix)) {
                val tagBodySize = Id3v2TagWriter.readTagBodyAndFooterSize(headerPrefix)
                if (tagBodySize < 0 || tagBodySize > MAX_TAG_HEADER_BYTES) {
                    return "Embedded ID3 tag header exceeds supported 64 MB limit."
                }
                val rest = readExactBytesOrNull(stream, tagBodySize)
                    ?: return "Unexpected end of file while reading ID3 header."
                val fullTag = ByteArray(10 + tagBodySize)
                System.arraycopy(headerPrefix, 0, fullTag, 0, 10)
                System.arraycopy(rest, 0, fullTag, 10, tagBodySize)
                Id3v2TagWriter.rewriteMp3WithId3v2(fullTag, request) to null
            } else {
                Id3v2TagWriter.rewriteMp3WithId3v2(ByteArray(0), request) to headerPrefix
            }
        }

        AudioFormat.FLAC -> {
            if (headerPrefix.size < 4) {
                return "Unexpected end of file while reading FLAC header."
            }
            if (headerPrefix[0] != 'f'.code.toByte() ||
                headerPrefix[1] != 'L'.code.toByte() ||
                headerPrefix[2] != 'a'.code.toByte() ||
                headerPrefix[3] != 'C'.code.toByte()
            ) {
                return "Unsupported or invalid FLAC file header."
            }
            val headerStream = ByteArrayOutputStream(4096)
            headerStream.write(headerPrefix, 0, 4)
            // Carry over the up-to-6 bytes read past "fLaC" so block headers align cleanly.
            val lookahead = ByteArrayInputStreamPrefix(headerPrefix, 4, stream)
            var isLast = false
            var totalMetaBytes = 4L
            while (!isLast) {
                val blkHdr = readExactBytesOrNull(lookahead, 4)
                    ?: return "Corrupted or truncated FLAC metadata block."
                isLast = (blkHdr[0].toInt() and 0x80) != 0
                val blkLen = ((blkHdr[1].toInt() and 0xFF) shl 16) or
                    ((blkHdr[2].toInt() and 0xFF) shl 8) or
                    (blkHdr[3].toInt() and 0xFF)
                totalMetaBytes += 4L + blkLen
                if (totalMetaBytes > MAX_TAG_HEADER_BYTES) {
                    return "Embedded FLAC metadata exceeds supported 64 MB limit."
                }
                val payload = readExactBytesOrNull(lookahead, blkLen)
                    ?: return "Corrupted or truncated FLAC metadata payload."
                headerStream.write(blkHdr)
                headerStream.write(payload)
            }
            val remainingLookahead = lookahead.drainRemainingPrefix()
            FlacTagWriter.rewriteFlacVorbisComments(headerStream.toByteArray(), request) to remainingLookahead
        }

        else -> return "Unsupported audio format: ${format.displayName}"
    }

    val requiredCacheBytes = newHeader.size.toLong() + (trailingPrefix?.size ?: 0) + STREAM_BUFFER_BYTES
    if (cacheDirUsableBytes in 1L until requiredCacheBytes) {
        return "Insufficient temporary storage space to rewrite audio file."
    }
    FileOutputStream(stagedFile).use { out ->
        out.write(newHeader)
        if (trailingPrefix != null && trailingPrefix.isNotEmpty()) {
            out.write(trailingPrefix)
        }
        stream.copyTo(out, STREAM_BUFFER_BYTES)
        out.fd.sync()
    }
    null
}.getOrElse { err ->
    stagedFile.delete()
    err.localizedMessage ?: "Failed to prepare updated tags."
}

internal fun atomicCopyAndReplaceLocal(stagedFile: File, target: File): Boolean {
    val parent = target.parentFile ?: return false
    val sameDirTmp = File(parent, ".${target.name}.yaazh.tmp")
    return runCatching {
        FileOutputStream(sameDirTmp).use { out ->
            stagedFile.inputStream().use { src ->
                src.copyTo(out, STREAM_BUFFER_BYTES)
            }
            out.fd.sync()
        }
        if (sameDirTmp.renameTo(target)) return@runCatching true
        sameDirTmp.delete()
        false
    }.onFailure {
        sameDirTmp.delete()
    }.getOrDefault(false)
}

internal fun safeCommitToStreams(
    stagedFile: File,
    cacheDir: File,
    openInput: () -> InputStream?,
    openTruncatedOutput: () -> java.io.OutputStream?,
    mapError: (Throwable?) -> String,
): String? {
    // Stream a disk backup in 64 KB chunks so recovery never requires holding the file in heap memory.
    val backupFile = File.createTempFile("yaazh_bak_", ".tmp", cacheDir)
    var openedAndTruncated = false
    try {
        val backedUp = runCatching {
            openInput()?.use { src ->
                FileOutputStream(backupFile).use { bak ->
                    src.copyTo(bak, STREAM_BUFFER_BYTES)
                    bak.fd.sync()
                }
                true
            } ?: false
        }.getOrDefault(false)

        val uriResult = runCatching {
            openTruncatedOutput()?.use { out ->
                openedAndTruncated = true
                stagedFile.inputStream().use { src ->
                    src.copyTo(out, STREAM_BUFFER_BYTES)
                }
                out.flush()
                true
            } ?: false
        }
        if (uriResult.getOrDefault(false)) return null

        if (openedAndTruncated && backedUp && backupFile.exists()) {
            runCatching {
                openTruncatedOutput()?.use { restore ->
                    backupFile.inputStream().use { bak ->
                        bak.copyTo(restore, STREAM_BUFFER_BYTES)
                    }
                    restore.flush()
                }
            }
        }
        return mapError(uriResult.exceptionOrNull())
    } finally {
        backupFile.delete()
    }
}

private fun readUpToBytes(stream: InputStream, maxCount: Int): ByteArray {
    if (maxCount <= 0) return ByteArray(0)
    val out = ByteArray(maxCount)
    var offset = 0
    while (offset < maxCount) {
        val read = stream.read(out, offset, maxCount - offset)
        if (read <= 0) break
        offset += read
    }
    return if (offset == maxCount) out else out.copyOf(offset)
}

private fun readExactBytesOrNull(stream: InputStream, count: Int): ByteArray? {
    if (count == 0) return ByteArray(0)
    val out = ByteArray(count)
    var offset = 0
    while (offset < count) {
        val read = stream.read(out, offset, count - offset)
        if (read <= 0) return null
        offset += read
    }
    return out
}

private class ByteArrayInputStreamPrefix(
    private val prefix: ByteArray,
    private var pos: Int,
    private val delegate: InputStream,
) : InputStream() {
    override fun read(): Int =
        if (pos < prefix.size) prefix[pos++].toInt() and 0xFF else delegate.read()

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (pos < prefix.size) {
            val n = minOf(len, prefix.size - pos)
            System.arraycopy(prefix, pos, b, off, n)
            pos += n
            return n
        }
        return delegate.read(b, off, len)
    }

    fun drainRemainingPrefix(): ByteArray? =
        if (pos < prefix.size) prefix.copyOfRange(pos, prefix.size) else null
}

/**
 * Pure Kotlin ID3v2.4 tag writer supporting UTF-8 text frames, USLT lyrics, and APIC artwork
 * while preserving existing unedited frames (e.g. APIC, TXXX, COMM) and the MPEG audio stream.
 */
object Id3v2TagWriter {
    private const val MAX_SYNC_SAFE_SIZE = 0x0FFFFFFF

    private val REPLACED_FRAME_IDS = setOf(
        "TIT2", "TPE1", "TALB", "TPE2", "TCON", "TDRC", "TYER", "TRCK", "TPOS", "TCOM",
    )

    private val REPLACED_V22_IDS = setOf(
        "TT2", "TP1", "TAL", "TP2", "TCO", "TYE", "TRK", "TPA", "TCM",
    )

    private val V22_TO_V24_TEXT_OR_STANDARD_IDS = mapOf(
        "TXX" to "TXXX",
        "COM" to "COMM",
        "ULT" to "USLT",
        "TCR" to "TCOP",
        "TEN" to "TENC",
        "TPB" to "TPUB",
        "TXT" to "TEXT",
        "TLA" to "TLAN",
        "TLE" to "TLEN",
        "TMT" to "TMED",
        "TOR" to "TDOR",
        "TSS" to "TSSE",
        "WXX" to "WXXX",
        "WCM" to "WCOM",
        "WCP" to "WCOP",
        "WOA" to "WOAF",
        "WAR" to "WOAR",
        "WAS" to "WOAS",
        "WPB" to "WPUB",
        "POP" to "POPM",
        "CNT" to "PCNT",
        "UFI" to "UFID",
    )

    fun rewriteMp3WithId3v2(mp3Bytes: ByteArray, req: MetadataEditRequest): ByteArray {
        val audioOffset = findAudioStartOffset(mp3Bytes)
        val preservedFrames = extractPreservedFrames(mp3Bytes, req)
        val frames = ByteArrayOutputStream()

        fun writeFrame(id: String, body: ByteArray) {
            require(body.size <= MAX_SYNC_SAFE_SIZE) {
                "ID3v2 frame '$id' exceeds 256 MB format limit."
            }
            frames.write(id.toByteArray(Charsets.US_ASCII))
            frames.write(toSyncSafeInt(body.size))
            frames.write(0)
            frames.write(0)
            frames.write(body)
        }

        fun writeTextFrame(id: String, value: String) {
            if (value.isBlank()) return
            val payload = ByteArrayOutputStream()
            payload.write(0x03) // UTF-8 encoding (ID3v2.4)
            payload.write(value.toByteArray(Charsets.UTF_8))
            writeFrame(id, payload.toByteArray())
        }

        writeTextFrame("TIT2", req.title)
        writeTextFrame("TPE1", req.artist)
        writeTextFrame("TALB", req.album)
        writeTextFrame("TPE2", req.albumArtist)
        writeTextFrame("TCON", req.genre)
        if (req.year > 0) writeTextFrame("TDRC", req.year.toString())
        if (req.trackNumber > 0) writeTextFrame("TRCK", req.trackNumber.toString())
        if (req.discNumber > 0) writeTextFrame("TPOS", req.discNumber.toString())
        writeTextFrame("TCOM", req.composer)

        if (!req.lyrics.isNullOrBlank()) {
            val body = ByteArrayOutputStream()
            body.write(0x03) // UTF-8
            body.write("eng".toByteArray(Charsets.US_ASCII))
            body.write(0) // content descriptor empty + NUL
            body.write(req.lyrics!!.toByteArray(Charsets.UTF_8))
            writeFrame("USLT", body.toByteArray())
        }

        val newArt = req.newArtworkBytes
        if (!req.removeArtwork && newArt != null && newArt.isNotEmpty()) {
            val body = ByteArrayOutputStream()
            body.write(0x03) // UTF-8
            body.write(detectImageMimeType(newArt).toByteArray(Charsets.US_ASCII))
            body.write(0)
            body.write(0x03) // Cover (front)
            body.write(0) // empty description
            body.write(newArt)
            writeFrame("APIC", body.toByteArray())
        }

        for ((id, body) in preservedFrames) {
            writeFrame(id, body)
        }

        val frameBytes = frames.toByteArray()
        require(frameBytes.size <= MAX_SYNC_SAFE_SIZE) {
            "Combined ID3v2 tag exceeds 256 MB format limit."
        }
        val out = ByteArrayOutputStream(10 + frameBytes.size + (mp3Bytes.size - audioOffset))
        out.write("ID3".toByteArray(Charsets.US_ASCII))
        out.write(4) // v2.4
        out.write(0)
        out.write(0) // flags
        out.write(toSyncSafeInt(frameBytes.size))
        out.write(frameBytes)
        out.write(mp3Bytes, audioOffset, mp3Bytes.size - audioOffset)
        return out.toByteArray()
    }

    private fun extractPreservedFrames(bytes: ByteArray, req: MetadataEditRequest): List<Pair<String, ByteArray>> {
        if (!hasId3Header(bytes)) return emptyList()
        val majorVersion = bytes[3].toInt() and 0xFF
        val flags = bytes[5].toInt() and 0xFF
        val rawTagSize = readSyncSafeInt(bytes, 6)
        val rawTagEnd = (10 + rawTagSize).coerceAtMost(bytes.size)
        val wholeTagUnsync = (flags and 0x80) != 0

        if (majorVersion != 2 && majorVersion != 3 && majorVersion != 4) {
            throw IllegalArgumentException("Unsupported ID3v2.$majorVersion header version.")
        }

        val tagData: ByteArray
        var pos: Int
        val tagEnd: Int
        if (wholeTagUnsync && majorVersion <= 3) {
            tagData = decodeUnsync(bytes, 10, rawTagEnd)
            pos = 0
            tagEnd = tagData.size
        } else {
            tagData = bytes
            pos = 10
            tagEnd = rawTagEnd
        }

        // Skip extended header if present (v2.3 size excludes the 4 size bytes; v2.4 includes them)
        if ((flags and 0x40) != 0 && majorVersion >= 3 && pos + 4 <= tagEnd) {
            val extSize = if (majorVersion == 4) {
                readSyncSafeInt(tagData, pos)
            } else {
                4 + readBigEndianInt(tagData, pos)
            }
            if (extSize > 0 && pos + extSize <= tagEnd) {
                pos += extSize
            } else {
                throw IllegalArgumentException("Corrupted ID3v2 extended header.")
            }
        }

        val replaceArt = req.removeArtwork || (req.newArtworkBytes != null && req.newArtworkBytes!!.isNotEmpty())
        val replaceLyrics = req.lyrics != null
        val preserved = mutableListOf<Pair<String, ByteArray>>()

        if (majorVersion == 2) {
            while (pos + 6 <= tagEnd) {
                if (tagData[pos] == 0.toByte()) break
                val id22 = String(tagData, pos, 3, Charsets.US_ASCII)
                if (!id22.all { it in 'A'..'Z' || it in '0'..'9' }) break
                val frameSize = ((tagData[pos + 3].toInt() and 0xFF) shl 16) or
                    ((tagData[pos + 4].toInt() and 0xFF) shl 8) or
                    (tagData[pos + 5].toInt() and 0xFF)
                pos += 6
                if (frameSize <= 0 || pos + frameSize > tagEnd) break

                val body = tagData.copyOfRange(pos, pos + frameSize)
                pos += frameSize

                val shouldDrop = id22 in REPLACED_V22_IDS ||
                    (id22 == "ULT" && replaceLyrics) ||
                    (id22 == "PIC" && replaceArt)
                if (shouldDrop) continue

                if (id22 == "PIC") {
                    convertV22PicToV24Apic(body)?.let { apic ->
                        preserved += "APIC" to apic
                    }
                } else {
                    val mappedId = V22_TO_V24_TEXT_OR_STANDARD_IDS[id22]
                    if (mappedId != null) {
                        preserved += mappedId to body
                    }
                }
            }
            return preserved
        }

        while (pos + 10 <= tagEnd) {
            if (tagData[pos] == 0.toByte()) break
            val frameId = String(tagData, pos, 4, Charsets.US_ASCII)
            if (!frameId.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val frameSize = if (majorVersion == 4) {
                readSyncSafeInt(tagData, pos + 4)
            } else {
                readBigEndianInt(tagData, pos + 4)
            }
            val frameFlags1 = tagData[pos + 9].toInt() and 0xFF
            pos += 10
            if (frameSize <= 0 || pos + frameSize > tagEnd) break

            val shouldDrop = frameId in REPLACED_FRAME_IDS ||
                (frameId == "USLT" && replaceLyrics) ||
                (frameId == "APIC" && replaceArt)
            val rawBody = tagData.copyOfRange(pos, pos + frameSize)
            pos += frameSize
            if (shouldDrop) continue

            val decodedBody = decodeFrameFormatFlags(majorVersion, frameId, frameFlags1, rawBody, wholeTagUnsync)
            preserved += frameId to decodedBody
        }
        return preserved
    }

    private fun decodeFrameFormatFlags(
        majorVersion: Int,
        frameId: String,
        flags1: Int,
        rawBody: ByteArray,
        wholeTagUnsync: Boolean,
    ): ByteArray {
        var body = rawBody
        var offset = 0
        if (majorVersion == 3) {
            if ((flags1 and 0x80) != 0 || (flags1 and 0x40) != 0) {
                throw IllegalArgumentException("Compressed or encrypted ID3v2.3 frame '$frameId' is not supported for rewrite.")
            }
            if ((flags1 and 0x20) != 0) {
                // Skip 1-byte grouping identity before frame payload.
                if (offset + 1 > body.size) return body
                offset += 1
            }
            return if (offset > 0) body.copyOfRange(offset, body.size) else body
        }

        // ID3v2.4 format flags byte
        if ((flags1 and 0x08) != 0 || (flags1 and 0x04) != 0) {
            throw IllegalArgumentException("Compressed or encrypted ID3v2.4 frame '$frameId' is not supported for rewrite.")
        }
        if ((flags1 and 0x40) != 0 && offset + 1 <= body.size) {
            offset += 1 // Group identifier
        }
        if ((flags1 and 0x01) != 0 && offset + 4 <= body.size) {
            offset += 4 // Data length indicator
        }
        if (offset > 0) {
            body = body.copyOfRange(offset, body.size)
        }
        if (wholeTagUnsync || (flags1 and 0x02) != 0) {
            body = decodeUnsync(body, 0, body.size)
        }
        return body
    }

    private fun convertV22PicToV24Apic(picBody: ByteArray): ByteArray? {
        // PIC layout: [textEncoding(1), imageFormat(3), pictureType(1), description(null-terminated), data...]
        if (picBody.size < 6) return null
        val encoding = picBody[0]
        val imgType = String(picBody, 1, 3, Charsets.US_ASCII).uppercase()
        val mime = when (imgType) {
            "PNG" -> "image/png"
            "JPG", "JPE" -> "image/jpeg"
            "GIF" -> "image/gif"
            "-->" -> "-->"
            else -> "image/jpeg"
        }
        val out = ByteArrayOutputStream(picBody.size + mime.length)
        out.write(encoding.toInt() and 0xFF)
        out.write(mime.toByteArray(Charsets.US_ASCII))
        out.write(0)
        out.write(picBody, 4, picBody.size - 4)
        return out.toByteArray()
    }

    private fun decodeUnsync(src: ByteArray, start: Int, end: Int): ByteArray {
        val out = ByteArrayOutputStream((end - start).coerceAtLeast(0))
        var i = start
        while (i < end) {
            val b = src[i]
            out.write(b.toInt() and 0xFF)
            if (b == 0xFF.toByte() && i + 1 < end && src[i + 1] == 0x00.toByte()) {
                i += 2
            } else {
                i += 1
            }
        }
        return out.toByteArray()
    }

    internal fun hasId3Header(bytes: ByteArray): Boolean =
        bytes.size >= 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()

    internal fun readTagBodyAndFooterSize(headerPrefix: ByteArray): Int {
        if (!hasId3Header(headerPrefix)) return 0
        val majorVersion = headerPrefix[3].toInt() and 0xFF
        val flags = headerPrefix[5].toInt() and 0xFF
        val size = readSyncSafeInt(headerPrefix, 6)
        val footerBytes = if (majorVersion >= 4 && (flags and 0x10) != 0) 10 else 0
        return size + footerBytes
    }

    private fun findAudioStartOffset(bytes: ByteArray): Int {
        if (hasId3Header(bytes)) {
            val majorVersion = bytes[3].toInt() and 0xFF
            val flags = bytes[5].toInt() and 0xFF
            val size = readSyncSafeInt(bytes, 6)
            val footerBytes = if (majorVersion >= 4 && (flags and 0x10) != 0) 10 else 0
            return (10 + size + footerBytes).coerceAtMost(bytes.size)
        }
        return 0
    }

    private fun readSyncSafeInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7F) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7F) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7F) shl 7) or
            (bytes[offset + 3].toInt() and 0x7F)

    private fun readBigEndianInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun toSyncSafeInt(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )
}

internal fun detectImageMimeType(bytes: ByteArray): String = when {
    bytes.size >= 8 &&
        bytes[0] == 0x89.toByte() &&
        bytes[1] == 'P'.code.toByte() &&
        bytes[2] == 'N'.code.toByte() &&
        bytes[3] == 'G'.code.toByte() -> "image/png"
    bytes.size >= 12 &&
        bytes[0] == 'R'.code.toByte() &&
        bytes[1] == 'I'.code.toByte() &&
        bytes[2] == 'F'.code.toByte() &&
        bytes[3] == 'F'.code.toByte() &&
        bytes[8] == 'W'.code.toByte() &&
        bytes[9] == 'E'.code.toByte() &&
        bytes[10] == 'B'.code.toByte() &&
        bytes[11] == 'P'.code.toByte() -> "image/webp"
    else -> "image/jpeg"
}

/**
 * Pure Kotlin FLAC Vorbis Comment writer preserving STREAMINFO, existing custom comments
 * (e.g. REPLAYGAIN_*, ISRC), and audio frames cleanly.
 */
object FlacTagWriter {
    internal const val MAX_FLAC_METADATA_BLOCK_SIZE = 0xFFFFFF // 16 MiB - 1 (24-bit unsigned length)

    private val REPLACED_VORBIS_KEYS = setOf(
        "TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "GENRE", "DATE", "YEAR",
        "TRACKNUMBER", "DISCNUMBER", "COMPOSER",
    )

    fun rewriteFlacVorbisComments(flacBytes: ByteArray, req: MetadataEditRequest): ByteArray {
        require(
            flacBytes.size >= 8 &&
                flacBytes[0] == 'f'.code.toByte() &&
                flacBytes[1] == 'L'.code.toByte() &&
                flacBytes[2] == 'a'.code.toByte() &&
                flacBytes[3] == 'C'.code.toByte(),
        ) { "Unsupported or invalid FLAC file header." }

        val preservedBlocks = mutableListOf<Pair<Int, ByteArray>>()
        var existingVorbisBlock: ByteArray? = null
        val replacePicture = req.removeArtwork || (req.newArtworkBytes != null && req.newArtworkBytes!!.isNotEmpty())
        var offset = 4
        var isLast = false
        while (!isLast) {
            require(offset + 4 <= flacBytes.size) { "Corrupted or truncated FLAC metadata header." }
            val header = flacBytes[offset].toInt() and 0xFF
            isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((flacBytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((flacBytes[offset + 2].toInt() and 0xFF) shl 8) or
                (flacBytes[offset + 3].toInt() and 0xFF)
            offset += 4
            require(offset + length <= flacBytes.size) { "Corrupted or truncated FLAC metadata payload." }
            val payload = flacBytes.copyOfRange(offset, offset + length)
            offset += length
            if (blockType == 4) {
                existingVorbisBlock = payload
            } else if (!(replacePicture && blockType == 6)) {
                preservedBlocks += blockType to payload
            }
        }

        val replaceLyrics = req.lyrics != null
        val customComments = existingVorbisBlock?.let { payload ->
            parseVorbisComments(payload).filter { entry ->
                val key = entry.substringBefore('=').uppercase()
                key !in REPLACED_VORBIS_KEYS && !(replaceLyrics && (key == "LYRICS" || key == "UNSYNCEDLYRICS"))
            }
        }.orEmpty()

        val comments = buildList {
            if (req.title.isNotBlank()) add("TITLE=${req.title}")
            if (req.artist.isNotBlank()) add("ARTIST=${req.artist}")
            if (req.album.isNotBlank()) add("ALBUM=${req.album}")
            if (req.albumArtist.isNotBlank()) add("ALBUMARTIST=${req.albumArtist}")
            if (req.genre.isNotBlank()) add("GENRE=${req.genre}")
            if (req.year > 0) add("DATE=${req.year}")
            if (req.trackNumber > 0) add("TRACKNUMBER=${req.trackNumber}")
            if (req.discNumber > 0) add("DISCNUMBER=${req.discNumber}")
            if (req.composer.isNotBlank()) add("COMPOSER=${req.composer}")
            if (!req.lyrics.isNullOrBlank()) add("LYRICS=${req.lyrics}")
            addAll(customComments)
        }
        preservedBlocks += 4 to encodeVorbisCommentBlock(comments)

        val newArt = req.newArtworkBytes
        if (!req.removeArtwork && newArt != null && newArt.isNotEmpty()) {
            preservedBlocks += 6 to encodePictureBlock(newArt)
        }

        val out = ByteArrayOutputStream(flacBytes.size + 4096)
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        preservedBlocks.forEach { (type, payload) ->
            require(payload.size <= MAX_FLAC_METADATA_BLOCK_SIZE) {
                "FLAC metadata block (type $type) exceeds 16 MB limit (${payload.size} bytes). Use a smaller cover image."
            }
        }
        preservedBlocks.forEachIndexed { idx, (type, payload) ->
            val lastFlag = if (idx == preservedBlocks.lastIndex) 0x80 else 0x00
            out.write(lastFlag or (type and 0x7F))
            out.write((payload.size shr 16) and 0xFF)
            out.write((payload.size shr 8) and 0xFF)
            out.write(payload.size and 0xFF)
            out.write(payload)
        }
        out.write(flacBytes, offset, flacBytes.size - offset)
        return out.toByteArray()
    }

    private fun parseVorbisComments(payload: ByteArray): List<String> {
        if (payload.size < 8) return emptyList()
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val vendorLen = buf.getInt()
        if (vendorLen < 0 || 4L + vendorLen + 4L > payload.size) return emptyList()
        buf.position(4 + vendorLen)
        val count = buf.getInt()
        if (count <= 0) return emptyList()
        val result = ArrayList<String>(count.coerceAtMost(256))
        repeat(count) {
            if (buf.remaining() < 4) return result
            val len = buf.getInt()
            if (len < 0 || len > buf.remaining()) return result
            val entryBytes = ByteArray(len)
            buf.get(entryBytes)
            result += String(entryBytes, Charsets.UTF_8)
        }
        return result
    }

    private fun encodeVorbisCommentBlock(comments: List<String>): ByteArray {
        val vendor = "Yaazh Tag Editor".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(vendor.size)
        out.write(buf.array())
        out.write(vendor)
        buf.clear()
        buf.putInt(comments.size)
        out.write(buf.array())
        for (c in comments) {
            val bytes = c.toByteArray(Charsets.UTF_8)
            buf.clear()
            buf.putInt(bytes.size)
            out.write(buf.array())
            out.write(bytes)
        }
        return out.toByteArray()
    }

    private fun encodePictureBlock(imageBytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN)
        fun writeInt(v: Int) {
            buf.clear()
            buf.putInt(v)
            out.write(buf.array())
        }
        val mime = detectImageMimeType(imageBytes).toByteArray(Charsets.US_ASCII)
        writeInt(3) // Front cover
        writeInt(mime.size)
        out.write(mime)
        writeInt(0) // description length
        writeInt(0) // width
        writeInt(0) // height
        writeInt(0) // color depth
        writeInt(0) // indexed colors
        writeInt(imageBytes.size)
        out.write(imageBytes)
        return out.toByteArray()
    }
}
