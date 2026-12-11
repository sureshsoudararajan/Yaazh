package com.sureshsoudararajan.yaazh.data.scanner

import android.content.ContentUris
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import com.sureshsoudararajan.yaazh.core.audio.AudioFormatDetector
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegNativeBridge
import com.sureshsoudararajan.yaazh.core.audio.ffmpeg.FfmpegStreamBridge
import com.sureshsoudararajan.yaazh.core.common.PathValidator
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class ScannedMediaCandidate(
    val contentUri: String,
    val filePath: String,
    val displayName: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val albumId: Long,
    val artistId: Long,
    val genre: String,
    val year: Int,
    val trackNumber: Int,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val mimeType: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val artworkUri: String?,
)

@Singleton
class MusicLibraryScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val supportedExtensions: Set<String> by lazy {
        AudioFormat.entries
            .filter { it != AudioFormat.UNKNOWN }
            .flatMap { it.extensions }
            .toSet()
    }

    fun queryMediaStoreCandidates(excludedFolders: Set<String>): List<ScannedMediaCandidate> {
        val candidates = mutableListOf<ScannedMediaCandidate>()
        val albumArtCache = HashMap<Long, String?>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.ARTIST_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.MIME_TYPE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Audio.Media.ALBUM_ARTIST)
                add(MediaStore.Audio.Media.GENRE)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val artistIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val modifiedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val displayNameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val albumArtistCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                } else {
                    -1
                }
                val genreCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val displayName = cursor.getString(displayNameCol).orEmpty()
                    val size = cursor.getLong(sizeCol)
                    if (size <= 0L) continue
                    if (isExcluded(path, excludedFolders)) continue

                    val ext = PathValidator.extractExtension(path.ifBlank { displayName })
                    val mime = cursor.getString(mimeCol).orEmpty()
                    if (ext.isNotBlank() && ext !in supportedExtensions && !mime.startsWith("audio/")) {
                        continue
                    }

                    val contentUri = ContentUris.withAppendedId(collection, id).toString()
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = if (albumId > 0L) {
                        albumArtCache.getOrPut(albumId) { resolveValidAlbumArtUri(albumId) }
                    } else {
                        null
                    }

                    candidates += ScannedMediaCandidate(
                        contentUri = contentUri,
                        filePath = path,
                        displayName = displayName,
                        title = cursor.getString(titleCol).orEmpty().ifBlank {
                            displayName.substringBeforeLast('.')
                        },
                        artist = cursor.getString(artistCol).orEmpty().ifBlank { "Unknown Artist" },
                        album = cursor.getString(albumCol).orEmpty().ifBlank { "Unknown Album" },
                        albumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol).orEmpty() else "",
                        albumId = albumId,
                        artistId = cursor.getLong(artistIdCol),
                        genre = if (genreCol >= 0) cursor.getString(genreCol).orEmpty() else "",
                        year = cursor.getInt(yearCol),
                        trackNumber = cursor.getInt(trackCol),
                        durationMs = cursor.getLong(durationCol),
                        fileSizeBytes = size,
                        mimeType = mime,
                        dateAddedSec = cursor.getLong(addedCol),
                        dateModifiedSec = cursor.getLong(modifiedCol),
                        artworkUri = artUri,
                    )
                }
            }
        }
        return candidates
    }

    fun querySafCandidates(
        safTreeUris: Set<String>,
        excludedFolders: Set<String>,
    ): List<ScannedMediaCandidate> {
        val candidates = mutableListOf<ScannedMediaCandidate>()
        for (treeUriStr in safTreeUris) {
            if (isExcluded(treeUriStr, excludedFolders)) continue
            val treeUri = runCatching { treeUriStr.toUri() }.getOrNull() ?: continue
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: continue
            collectSafRecursive(rootDoc, excludedFolders, candidates)
        }
        return candidates
    }

    private fun collectSafRecursive(
        doc: DocumentFile,
        excludedFolders: Set<String>,
        out: MutableList<ScannedMediaCandidate>,
    ) {
        if (isExcluded(doc.uri.toString(), excludedFolders)) return
        if (doc.isDirectory) {
            doc.listFiles().forEach { child ->
                collectSafRecursive(child, excludedFolders, out)
            }
            return
        }
        if (!doc.isFile) return
        val name = doc.name ?: return
        val ext = PathValidator.extractExtension(name)
        val mime = doc.type.orEmpty()
        if (ext !in supportedExtensions && !mime.startsWith("audio/")) return
        val size = doc.length()
        if (size <= 0L) return

        val uriStr = doc.uri.toString()
        out += ScannedMediaCandidate(
            contentUri = uriStr,
            filePath = uriStr,
            displayName = name,
            title = name.substringBeforeLast('.'),
            artist = "Unknown Artist",
            album = doc.parentFile?.name ?: "Folder",
            albumArtist = "",
            // Defer synthetic ID computation to enrichCandidate after tag probing so probed album/artist are grouped accurately.
            albumId = 0L,
            artistId = 0L,
            genre = "",
            year = 0,
            trackNumber = 0,
            durationMs = 0L,
            fileSizeBytes = size,
            mimeType = mime,
            dateAddedSec = doc.lastModified() / 1000L,
            dateModifiedSec = doc.lastModified() / 1000L,
            artworkUri = null,
        )
    }

    @OptIn(UnstableApi::class)
    fun enrichCandidate(
        candidate: ScannedMediaCandidate,
        existing: SongEntity?,
    ): SongEntity {
        val extOrPath = candidate.filePath.ifBlank { candidate.displayName }
        val fastFormat = AudioFormatDetector.detect(
            headerBytes = null,
            mimeType = candidate.mimeType,
            fileNameOrPath = extOrPath,
        )
        val format = if (fastFormat != AudioFormat.UNKNOWN) {
            fastFormat
        } else {
            val header = readHeaderBytes(candidate.contentUri.toUri())
            AudioFormatDetector.detect(
                headerBytes = header,
                mimeType = candidate.mimeType,
                fileNameOrPath = extOrPath,
            )
        }

        val needsFfmpegProbe = FfmpegNativeBridge.isLibraryLoaded && (
            format.decoderTier == com.sureshsoudararajan.yaazh.core.model.DecoderTier.FFMPEG_EXTENSION ||
                format == AudioFormat.UNKNOWN ||
                candidate.durationMs <= 0L
            )

        val probed = if (needsFfmpegProbe) {
            val ds = DefaultDataSource.Factory(context).createDataSource()
            FfmpegStreamBridge(ds, candidate.contentUri.toUri()).use { bridge ->
                FfmpegNativeBridge.probeMetadata(bridge)
            }
        } else {
            null
        }

        val title = probed?.title?.takeIf { it.isNotBlank() } ?: candidate.title
        val artist = probed?.artist?.takeIf { it.isNotBlank() } ?: candidate.artist
        val album = probed?.album?.takeIf { it.isNotBlank() } ?: candidate.album
        val albumArtist = probed?.albumArtist?.takeIf { it.isNotBlank() } ?: candidate.albumArtist
        val genre = probed?.genre?.takeIf { it.isNotBlank() } ?: candidate.genre
        val year = probed?.date?.take(4)?.toIntOrNull() ?: candidate.year
        val trackNum = probed?.track?.substringBefore('/')?.trim()?.toIntOrNull() ?: (candidate.trackNumber % 1000)
        val discNum = probed?.disc?.substringBefore('/')?.trim()?.toIntOrNull() ?: (candidate.trackNumber / 1000).coerceAtLeast(1)
        val composer = probed?.composer.orEmpty()
        val durationMs = probed?.durationMs?.takeIf { it > 0L } ?: candidate.durationMs
        val sampleRate = probed?.sampleRateHz ?: 0
        val bitDepth = probed?.bitsPerSample?.takeIf { it > 0 }
        val channels = probed?.channelCount?.takeIf { it > 0 } ?: 2
        val bitrateKbps = probed?.bitrateKbps?.takeIf { it > 0 }
            ?: if (durationMs > 0L) ((candidate.fileSizeBytes * 8L) / durationMs).toInt() else 0
        val codec = probed?.codecName?.takeIf { it.isNotBlank() } ?: format.displayName
        val rgTrackDb = probed?.replayGainTrackGain?.let(::parseReplayGainDb)

        val artBytes = probed?.artworkBytes
        val cachedArtUri = if (artBytes != null && artBytes.isNotEmpty()) {
            cacheArtwork(candidate.contentUri, artBytes)
        } else {
            candidate.artworkUri
        }

        val stableAlbumId = if (candidate.albumId > 0L) {
            candidate.albumId
        } else {
            stableSyntheticAlbumId(album = album, albumArtist = albumArtist)
        }
        val stableArtistId = if (candidate.artistId > 0L) {
            candidate.artistId
        } else {
            stableSyntheticArtistId(artist = artist)
        }

        return SongEntity(
            id = existing?.id ?: 0L,
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            albumId = stableAlbumId,
            artistId = stableArtistId,
            genre = genre,
            year = year,
            trackNumber = trackNum,
            discNumber = discNum,
            composer = composer,
            durationMs = durationMs,
            fileSizeBytes = candidate.fileSizeBytes,
            filePath = candidate.filePath,
            contentUri = candidate.contentUri,
            artworkUri = cachedArtUri,
            mimeType = candidate.mimeType,
            audioFormatName = format.name,
            codec = codec,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channelCount = channels,
            replayGainTrackDb = rgTrackDb,
            replayGainAlbumDb = existing?.replayGainAlbumDb,
            dateAddedSec = candidate.dateAddedSec,
            dateModifiedSec = candidate.dateModifiedSec,
            isFavorite = existing?.isFavorite ?: false,
            rating = existing?.rating ?: 0,
            fileHash = computeQuickHash(candidate.fileSizeBytes, durationMs, title, artist),
        )
    }

    private fun resolveValidAlbumArtUri(albumId: Long): String? {
        if (albumId <= 0L) return null
        val uri = ContentUris.withAppendedId(
            "content://media/external/audio/albumart".toUri(),
            albumId,
        )
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) uri.toString() else null
            }
        }.getOrNull()
    }

    private fun readHeaderBytes(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val buf = ByteArray(128)
            val read = stream.read(buf)
            if (read > 0) buf.copyOf(read) else null
        }
    }.getOrNull()

    private fun cacheArtwork(contentUri: String, bytes: ByteArray): String? = runCatching {
        val artDir = File(context.filesDir, "artwork").apply { mkdirs() }
        val key = sha256Short(contentUri)
        val file = File(artDir, "$key.jpg")
        val tmp = File(artDir, ".$key.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
        Uri.fromFile(file).toString()
    }.getOrNull()

    private fun sha256Short(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun computeQuickHash(size: Long, durationMs: Long, title: String, artist: String): String =
        "${size}_${durationMs / 2000L}_${title.lowercase().trim()}_${artist.lowercase().trim()}"

    private fun parseReplayGainDb(raw: String): Float? =
        raw.replace("dB", "", ignoreCase = true).trim().toFloatOrNull()

    private fun isExcluded(pathOrUri: String, excluded: Set<String>): Boolean {
        if (pathOrUri.isBlank() || excluded.isEmpty()) return false
        return excluded.any { ex ->
            ex.isNotBlank() && pathOrUri.startsWith(ex, ignoreCase = true)
        }
    }

    companion object {
        internal fun stableSyntheticId(key: String): Long {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(key.trim().lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
            var hash = 0L
            for (i in 0 until 8) {
                hash = (hash shl 8) or (digest[i].toLong() and 0xFFL)
            }
            val positive = (hash and 0x7FFF_FFFF_FFFF_FFFFL).let { if (it == 0L) 1L else it }
            return -positive
        }

        internal fun stableSyntheticAlbumId(album: String, albumArtist: String): Long =
            stableSyntheticId("album:${album.trim()}|${albumArtist.trim()}")

        internal fun stableSyntheticArtistId(artist: String): Long =
            stableSyntheticId("artist:${artist.trim()}")
    }
}
