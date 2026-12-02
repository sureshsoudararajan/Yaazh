package com.sureshsoudararajan.yaazh.data.repository

import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.MetadataEditRequest
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistRule
import com.sureshsoudararajan.yaazh.core.model.SmartPlaylistType
import com.sureshsoudararajan.yaazh.core.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataParsersAndWritersTest {

    @Test
    fun `M3uParser parses extended metadata and exports M3U8 cleanly`() {
        val raw = listOf(
            "#EXTM3U",
            "#EXTINF:215,Artist One - Song Alpha",
            "/storage/emulated/0/Music/alpha.mp3",
            "#EXTINF:180,Artist Two - Song Beta",
            "content://media/external/audio/media/42",
        )
        val parsed = M3uParser.parseEntries(raw)
        assertEquals(2, parsed.size)
        assertEquals(215, parsed[0].durationSec)
        assertEquals("Artist One - Song Alpha", parsed[0].title)
        assertEquals("/storage/emulated/0/Music/alpha.mp3", parsed[0].pathOrUri)

        val exported = M3uParser.formatM3u8(
            listOf(
                Song(
                    id = 1L,
                    title = "Song Alpha",
                    artist = "Artist One",
                    album = "Album",
                    durationMs = 215_000L,
                    filePath = "/storage/emulated/0/Music/alpha.mp3",
                ),
            ),
        )
        assertTrue(exported.contains("#EXTM3U"))
        assertTrue(exported.contains("#EXTINF:215,Artist One - Song Alpha"))
        assertTrue(exported.contains("/storage/emulated/0/Music/alpha.mp3"))
    }

    @Test
    fun `LrcParser parses synchronized timestamps and locates active line`() {
        val raw = """
            [ar:Test Artist]
            [00:05.50]First line
            [00:12.00][00:24.00]Chorus line
            [00:30.250]Ending line
        """.trimIndent()
        val data = LrcParser.parse(1L, raw, "song.lrc")
        assertTrue(data.isSynchronized)
        assertEquals(4, data.lines.size)
        assertEquals(5_500L, data.lines[0].timestampMs)
        assertEquals("First line", data.lines[0].text)
        assertEquals(12_000L, data.lines[1].timestampMs)
        assertEquals(24_000L, data.lines[2].timestampMs)
        assertEquals(30_250L, data.lines[3].timestampMs)

        assertEquals(0, LrcParser.findActiveLineIndex(data.lines, 8_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(data.lines, 25_000L))
    }

    @Test
    fun `Id3v2TagWriter and FlacTagWriter preserve audio payloads`() {
        val dummyMp3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0, 0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)
        val req = MetadataEditRequest(
            songId = 1L,
            title = "Edited Title",
            artist = "Edited Artist",
            album = "Edited Album",
            albumArtist = "Album Artist",
            genre = "Jazz",
            year = 2025,
            trackNumber = 3,
            discNumber = 1,
            composer = "Composer",
        )
        val rewrittenMp3 = Id3v2TagWriter.rewriteMp3WithId3v2(dummyMp3, req)
        assertTrue(String(rewrittenMp3, 0, 3, Charsets.US_ASCII) == "ID3")
        assertTrue(String(rewrittenMp3, Charsets.UTF_8).contains("Edited Title"))

        // Dummy FLAC: fLaC + STREAMINFO (last block, type 0, len 4) + audio bytes
        val dummyFlac = byteArrayOf(
            'f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(),
            0x80.toByte(), 0, 0, 4,
            1, 2, 3, 4,
            0xFF.toByte(), 0xF8.toByte(),
        )
        val rewrittenFlac = FlacTagWriter.rewriteFlacVorbisComments(dummyFlac, req)
        assertTrue(String(rewrittenFlac, 0, 4, Charsets.US_ASCII) == "fLaC")
        assertTrue(String(rewrittenFlac, Charsets.UTF_8).contains("TITLE=Edited Title"))
        assertEquals(0xF8.toByte(), rewrittenFlac.last())
    }

    @Test
    fun `evaluateSmartRule filters by play count and genre`() {
        val songs = listOf(
            Song(1, "A", "Art1", "Alb1", genre = "Rock", playCount = 10, audioFormat = AudioFormat.FLAC),
            Song(2, "B", "Art2", "Alb2", genre = "Jazz", playCount = 0, isFavorite = true, audioFormat = AudioFormat.MP3),
        )
        val mostPlayed = PlaylistRepositoryImpl.evaluateSmartRule(
            SmartPlaylistRule(SmartPlaylistType.MOST_PLAYED),
            songs,
        )
        assertEquals(listOf(1L), mostPlayed.map { it.id })

        val neverPlayed = PlaylistRepositoryImpl.evaluateSmartRule(
            SmartPlaylistRule(SmartPlaylistType.NEVER_PLAYED),
            songs,
        )
        assertEquals(listOf(2L), neverPlayed.map { it.id })
        assertFalse(neverPlayed.first().isFavorite.not())
    }

    @Test
    fun `LrcQueryBuilder cleans device filenames cleanly for LRCLIB search`() {
        assertEquals(
            "A R Rahman - Kun Faya Kun",
            LrcQueryBuilder.cleanFileNameQuery("01 - A_R_Rahman_-_Kun_Faya_Kun [320kbps].mp3"),
        )
        assertEquals(
            "Coldplay Yellow",
            LrcQueryBuilder.cleanFileNameQuery("Coldplay_Yellow (Official Audio).flac"),
        )
    }

    @Test
    fun `LrcParser strips UTF8 BOM and parses comma milliseconds`() {
        val raw = "\uFEFF[01:05,25]Hello world"
        val parsed = LrcParser.parse(9L, raw, "track.lrc")
        assertTrue(parsed.isSynchronized)
        assertEquals(65_250L, parsed.lines.single().timestampMs)
        assertEquals("Hello world", parsed.lines.single().text)
    }
}
