package com.sureshsoudararajan.yaazh.data.repository

import android.app.RecoverableSecurityException
import android.content.Context
import android.net.Uri
import android.os.Build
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
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val songDao: SongDao,
    private val lyricsDao: LyricsDao,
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

            val fileBytes = readSourceBytes(entity.contentUri, entity.filePath)
                ?: return@withContext AppResult.Error("Cannot read audio file bytes (or file exceeds 150 MB tag editor limit).")

            val updatedBytes: ByteArray = when (format) {
                AudioFormat.MP3 -> Id3v2TagWriter.rewriteMp3WithId3v2(fileBytes, request)
                AudioFormat.FLAC -> FlacTagWriter.rewriteFlacVorbisComments(fileBytes, request)
                else -> return@withContext AppResult.Error("Unsupported audio format: ${format.displayName}")
            }

            val writeError = writeTargetBytes(entity.contentUri, entity.filePath, updatedBytes, fileBytes)
            if (writeError != null) {
                return@withContext AppResult.Error(writeError)
            }

            var updatedArtUri = entity.artworkUri
            if (request.removeArtwork) {
                updatedArtUri = null
            } else if (request.newArtworkBytes != null && request.newArtworkBytes!!.isNotEmpty()) {
                val artDir = File(context.filesDir, "artwork").apply { mkdirs() }
                val artFile = File(artDir, "edited_${entity.id}_${System.currentTimeMillis()}.jpg")
                artFile.writeBytes(request.newArtworkBytes!!)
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
                fileSizeBytes = updatedBytes.size.toLong(),
            )
            songDao.update(updatedEntity)

            request.lyrics?.let { lrc ->
                lyricsDao.upsert(
                    LyricsEntity(
                        songId = entity.id,
                        isSynchronized = LrcParser.parse(entity.id, lrc).isSynchronized,
                        rawText = lrc,
                        sourceLabel = "Embedded / Local",
                        updatedAtMs = System.currentTimeMillis(),
                    ),
                )
            }

            val domainSong = updatedEntity.toDomain()
            playbackController.updateSongInQueue(domainSong)
            AppResult.Success(domainSong)
        }

    private fun readSourceBytes(contentUri: String, filePath: String): ByteArray? = runCatching {
        if (filePath.startsWith("/") && PathValidator.isSafeLocalFile(filePath)) {
            val f = File(filePath)
            if (f.exists() && f.canRead()) {
                if (f.length() > MAX_TAG_EDIT_BYTES) return@runCatching null
                return@runCatching f.readBytes()
            }
        }
        val uri = contentUri.toUri()
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
            if (afd.length > MAX_TAG_EDIT_BYTES) return@runCatching null
        }
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_TAG_EDIT_BYTES) return@runCatching null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun writeTargetBytes(
        contentUri: String,
        filePath: String,
        bytes: ByteArray,
        backupBytes: ByteArray,
    ): String? {
        if (filePath.startsWith("/") && PathValidator.isSafeLocalFile(filePath)) {
            val writtenLocally = runCatching {
                val target = File(filePath)
                if (target.canWrite()) {
                    val temp = File(target.parentFile, ".${target.name}.yaazh.tmp")
                    temp.writeBytes(bytes)
                    if (temp.renameTo(target)) return@runCatching true
                    temp.delete()
                }
                false
            }.getOrDefault(false)
            if (writtenLocally) return null
        }
        val uri = contentUri.toUri()
        var openedAndTruncated = false
        val uriResult = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                openedAndTruncated = true
                out.write(bytes)
                out.flush()
                true
            } ?: false
        }
        if (uriResult.getOrDefault(false)) return null
        if (openedAndTruncated) {
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { restore ->
                    restore.write(backupBytes)
                    restore.flush()
                }
            }
        }
        val err = uriResult.exceptionOrNull()
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && err is RecoverableSecurityException ->
                "System write approval is required to modify this file under Scoped Storage."
            err is SecurityException ->
                "Android Scoped Storage denied write access to this file. Grant access via SAF folder selection."
            err != null ->
                "Failed to save tags to file: ${err.localizedMessage ?: err::class.java.simpleName}"
            else ->
                "Could not open file for writing. Grant write access via SAF folder selection."
        }
    }

    private companion object {
        const val MAX_TAG_EDIT_BYTES = 150L * 1024 * 1024
    }
}

/**
 * Pure Kotlin ID3v2.4 tag writer supporting UTF-8 text frames, USLT lyrics, and APIC artwork
 * while preserving existing unedited frames (e.g. APIC, TXXX, COMM) and the MPEG audio stream.
 */
object Id3v2TagWriter {
    private val REPLACED_FRAME_IDS = setOf(
        "TIT2", "TPE1", "TALB", "TPE2", "TCON", "TDRC", "TYER", "TRCK", "TPOS", "TCOM",
    )

    fun rewriteMp3WithId3v2(mp3Bytes: ByteArray, req: MetadataEditRequest): ByteArray {
        val audioOffset = findAudioStartOffset(mp3Bytes)
        val preservedFrames = extractPreservedFrames(mp3Bytes, req)
        val frames = ByteArrayOutputStream()

        fun writeFrame(id: String, body: ByteArray) {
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
        if (majorVersion != 3 && majorVersion != 4) return emptyList()
        val flags = bytes[5].toInt() and 0xFF
        if ((flags and 0x80) != 0) return emptyList() // Skip whole-tag unsynced streams

        val tagSize = readSyncSafeInt(bytes, 6)
        val tagEnd = (10 + tagSize).coerceAtMost(bytes.size)
        var pos = 10

        // Skip extended header if present (v2.3 size excludes the 4 size bytes; v2.4 includes them)
        if ((flags and 0x40) != 0 && pos + 4 <= tagEnd) {
            val extSize = if (majorVersion == 4) {
                readSyncSafeInt(bytes, pos)
            } else {
                4 + readBigEndianInt(bytes, pos)
            }
            if (extSize > 0 && pos + extSize <= tagEnd) {
                pos += extSize
            } else {
                return emptyList()
            }
        }

        val replaceArt = req.removeArtwork || (req.newArtworkBytes != null && req.newArtworkBytes!!.isNotEmpty())
        val replaceLyrics = req.lyrics != null
        val preserved = mutableListOf<Pair<String, ByteArray>>()

        while (pos + 10 <= tagEnd) {
            if (bytes[pos] == 0.toByte()) break
            val frameId = String(bytes, pos, 4, Charsets.US_ASCII)
            if (!frameId.all { it in 'A'..'Z' || it in '0'..'9' }) break

            val frameSize = if (majorVersion == 4) {
                readSyncSafeInt(bytes, pos + 4)
            } else {
                readBigEndianInt(bytes, pos + 4)
            }
            val frameFlags0 = bytes[pos + 8].toInt() and 0xFF
            val frameFlags1 = bytes[pos + 9].toInt() and 0xFF
            pos += 10
            if (frameSize <= 0 || pos + frameSize > tagEnd) break

            val hasNonZeroFlags = frameFlags0 != 0 || frameFlags1 != 0
            val shouldDrop = frameId in REPLACED_FRAME_IDS ||
                (frameId == "USLT" && replaceLyrics) ||
                (frameId == "APIC" && replaceArt)
            if (!shouldDrop && !hasNonZeroFlags) {
                preserved += frameId to bytes.copyOfRange(pos, pos + frameSize)
            }
            pos += frameSize
        }
        return preserved
    }

    private fun hasId3Header(bytes: ByteArray): Boolean =
        bytes.size >= 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()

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
    private val REPLACED_VORBIS_KEYS = setOf(
        "TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "GENRE", "DATE", "YEAR",
        "TRACKNUMBER", "DISCNUMBER", "COMPOSER",
    )

    fun rewriteFlacVorbisComments(flacBytes: ByteArray, req: MetadataEditRequest): ByteArray {
        if (flacBytes.size < 8 ||
            flacBytes[0] != 'f'.code.toByte() ||
            flacBytes[1] != 'L'.code.toByte() ||
            flacBytes[2] != 'a'.code.toByte() ||
            flacBytes[3] != 'C'.code.toByte()
        ) {
            return flacBytes
        }

        val preservedBlocks = mutableListOf<Pair<Int, ByteArray>>()
        var existingVorbisBlock: ByteArray? = null
        val replacePicture = req.removeArtwork || (req.newArtworkBytes != null && req.newArtworkBytes!!.isNotEmpty())
        var offset = 4
        var isLast = false
        while (!isLast && offset + 4 <= flacBytes.size) {
            val header = flacBytes[offset].toInt() and 0xFF
            isLast = (header and 0x80) != 0
            val blockType = header and 0x7F
            val length = ((flacBytes[offset + 1].toInt() and 0xFF) shl 16) or
                ((flacBytes[offset + 2].toInt() and 0xFF) shl 8) or
                (flacBytes[offset + 3].toInt() and 0xFF)
            offset += 4
            if (offset + length > flacBytes.size) return flacBytes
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
