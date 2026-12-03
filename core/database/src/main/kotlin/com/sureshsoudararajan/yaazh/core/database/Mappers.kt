package com.sureshsoudararajan.yaazh.core.database

import com.sureshsoudararajan.yaazh.core.database.entity.AlbumAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.ArtistAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.EqualizerPresetEntity
import com.sureshsoudararajan.yaazh.core.database.entity.GenreAggregationRow
import com.sureshsoudararajan.yaazh.core.database.entity.PlaylistEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongWithStatsRow
import com.sureshsoudararajan.yaazh.core.model.Album
import com.sureshsoudararajan.yaazh.core.model.Artist
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.EqualizerPreset
import com.sureshsoudararajan.yaazh.core.model.Genre
import com.sureshsoudararajan.yaazh.core.model.Playlist
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.Song
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val mapperJson = Json { ignoreUnknownKeys = true }

fun SongEntity.toDomain(
    playCount: Int = 0,
    lastPlayedMs: Long = 0L,
): Song = Song(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    albumId = albumId,
    artistId = artistId,
    genre = genre,
    year = year,
    trackNumber = trackNumber,
    discNumber = discNumber,
    composer = composer,
    durationMs = durationMs,
    fileSizeBytes = fileSizeBytes,
    filePath = filePath,
    contentUri = contentUri,
    artworkUri = artworkUri,
    mimeType = mimeType,
    audioFormat = AudioFormat.entries.firstOrNull { it.name == audioFormatName } ?: AudioFormat.UNKNOWN,
    codec = codec,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    channelCount = channelCount,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    playCount = playCount,
    lastPlayedMs = lastPlayedMs,
    isFavorite = isFavorite,
    rating = rating,
    fileHash = fileHash,
)

fun SongWithStatsRow.toDomain(): Song = song.toDomain(
    playCount = playCount,
    lastPlayedMs = lastPlayedMs,
)

fun Song.toEntity(): SongEntity = SongEntity(
    id = id,
    title = title,
    artist = artist,
    album = album,
    albumArtist = albumArtist,
    albumId = albumId,
    artistId = artistId,
    genre = genre,
    year = year,
    trackNumber = trackNumber,
    discNumber = discNumber,
    composer = composer,
    durationMs = durationMs,
    fileSizeBytes = fileSizeBytes,
    filePath = filePath,
    contentUri = contentUri,
    artworkUri = artworkUri,
    mimeType = mimeType,
    audioFormatName = audioFormat.name,
    codec = codec,
    bitrateKbps = bitrateKbps,
    sampleRateHz = sampleRateHz,
    bitDepth = bitDepth,
    channelCount = channelCount,
    replayGainTrackDb = replayGainTrackDb,
    replayGainAlbumDb = replayGainAlbumDb,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    isFavorite = isFavorite,
    rating = rating,
    fileHash = fileHash,
)

fun AlbumAggregationRow.toDomain(): Album = Album(
    id = albumId,
    name = album,
    artist = artist,
    artistId = artistId,
    year = year,
    songCount = songCount,
    totalDurationMs = totalDurationMs,
    artworkUri = artworkUri,
)

fun ArtistAggregationRow.toDomain(): Artist = Artist(
    id = artistId,
    name = artist,
    albumCount = albumCount,
    songCount = songCount,
    artworkUri = artworkUri,
)

fun GenreAggregationRow.toDomain(): Genre = Genre(
    name = genre,
    songCount = songCount,
    totalDurationMs = totalDurationMs,
)

fun EqualizerPresetEntity.toDomain(): EqualizerPreset {
    val bands = runCatching {
        mapperJson.decodeFromString<List<Int>>(bandLevelsJson)
    }.getOrDefault(listOf(0, 0, 0, 0, 0))
    return EqualizerPreset(
        id = id,
        name = name,
        bandLevelsMb = bands,
        isBuiltIn = isBuiltIn,
    )
}

fun EqualizerPreset.toEntity(): EqualizerPresetEntity = EqualizerPresetEntity(
    id = id,
    name = name,
    bandLevelsJson = mapperJson.encodeToString(bandLevelsMb),
    isBuiltIn = isBuiltIn,
)

fun PlaylistEntity.toDomain(
    songCount: Int = 0,
    totalDurationMs: Long = 0L,
    artworkUri: String? = null,
): Playlist {
    val rule = smartRuleJson?.let {
        runCatching { mapperJson.decodeFromString<SmartPlaylistRule>(it) }.getOrNull()
    }
    return Playlist(
        id = id,
        name = name,
        isSmart = isSmart,
        smartRule = rule,
        songCount = songCount,
        totalDurationMs = totalDurationMs,
        createdAtMs = createdAtMs,
        updatedAtMs = updatedAtMs,
        artworkUri = artworkUri,
    )
}
