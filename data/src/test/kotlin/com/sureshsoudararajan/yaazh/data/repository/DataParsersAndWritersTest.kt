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

    private fun sampleEditRequest(
        songId: Long = 1L,
        title: String = "Title",
        artist: String = "Artist",
        album: String = "Album",
        albumArtist: String = "",
        genre: String = "",
        year: Int = 0,
        trackNumber: Int = 0,
        discNumber: Int = 0,
        composer: String = "",
        lyrics: String? = null,
        newArtworkBytes: ByteArray? = null,
        removeArtwork: Boolean = false,
    ) = MetadataEditRequest(
        songId = songId,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        genre = genre,
        year = year,
        trackNumber = trackNumber,
        discNumber = discNumber,
        composer = composer,
        lyrics = lyrics,
        newArtworkBytes = newArtworkBytes,
        removeArtwork = removeArtwork,
    )

    @Test
    fun `stageAudioTagRewriteToFile streams tagless MP3 and short audio without truncation`() {
        val cacheDir = java.nio.file.Files.createTempDirectory("yaazh_tag_stage").toFile()
        try {
            // Audio shorter than 10-byte lookahead buffer
            val shortAudio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x12, 0x34)
            val staged = java.io.File(cacheDir, "short.mp3.tmp")
            val req = sampleEditRequest(songId = 1L, title = "Short Track")
            val err = stageAudioTagRewriteToFile(shortAudio.inputStream(), AudioFormat.MP3, req, staged)
            assertEquals(null, err)
            val result = staged.readBytes()
            val expectedSuffix = shortAudio
            assertEquals(
                expectedSuffix.toList(),
                result.copyOfRange(result.size - expectedSuffix.size, result.size).toList(),
            )
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun `stageAudioTagRewriteToFile streams FLAC across 10-byte boundary and preserves audio`() {
        val cacheDir = java.nio.file.Files.createTempDirectory("yaazh_flac_stage").toFile()
        try {
            val audioTail = ByteArray(128) { (it and 0xFF).toByte() }
            val originalFlac = byteArrayOf(
                'f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(),
                0x80.toByte(), 0, 0, 4,
                10, 20, 30, 40,
            ) + audioTail
            val staged = java.io.File(cacheDir, "flac.tmp")
            val err = stageAudioTagRewriteToFile(
                originalFlac.inputStream(),
                AudioFormat.FLAC,
                sampleEditRequest(songId = 2L, title = "Streamed FLAC", artist = "Artist"),
                staged,
            )
            assertEquals(null, err)
            val written = staged.readBytes()
            assertEquals("fLaC", String(written, 0, 4, Charsets.US_ASCII))
            assertTrue(String(written, Charsets.UTF_8).contains("TITLE=Streamed FLAC"))
            assertEquals(
                audioTail.toList(),
                written.copyOfRange(written.size - audioTail.size, written.size).toList(),
            )
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun `safeCommitToStreams restores original bytes via disk backup on mid-write failure`() {
        val dir = java.nio.file.Files.createTempDirectory("yaazh_commit_restore").toFile()
        try {
            val originalBytes = "ORIGINAL_AUDIO_BYTES".toByteArray()
            val target = java.io.File(dir, "target.mp3").apply { writeBytes(originalBytes) }
            val staged = java.io.File(dir, "staged.tmp").apply { writeBytes("NEW_HEADER_BYTES".toByteArray()) }

            var attempt = 0
            val err = safeCommitToStreams(
                stagedFile = staged,
                cacheDir = dir,
                openInput = { target.inputStream() },
                openTruncatedOutput = {
                    attempt++
                    val raw = java.io.FileOutputStream(target, false)
                    if (attempt == 1) {
                        object : java.io.OutputStream() {
                            override fun write(b: Int) {
                                raw.close()
                                throw java.io.IOException("Simulated disk error")
                            }
                            override fun write(b: ByteArray, off: Int, len: Int) {
                                raw.close()
                                throw java.io.IOException("Simulated disk error")
                            }
                        }
                    } else {
                        raw
                    }
                },
                mapError = { t -> t?.message ?: "Unknown error" },
            )
            assertEquals("Simulated disk error", err)
            assertEquals(originalBytes.toList(), target.readBytes().toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `Id3v2TagWriter preserves ID3v2_2 PIC and TXX frames as APIC and TXXX`() {
        // ID3v2.2 tag with TT2 (title, replaced), TXX (custom, kept -> TXXX), PIC PNG (kept -> APIC)
        fun frame22(id: String, body: ByteArray): ByteArray =
            id.toByteArray(Charsets.US_ASCII) + byteArrayOf(
                ((body.size shr 16) and 0xFF).toByte(),
                ((body.size shr 8) and 0xFF).toByte(),
                (body.size and 0xFF).toByte(),
            ) + body

        val picBody = byteArrayOf(0x00) + "PNG".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x03, 0x00) + byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val txxBody = byteArrayOf(0x00) + "REPLAYGAIN_TRACK_GAIN\u0000-4.2 dB".toByteArray(Charsets.ISO_8859_1)
        val tt2Body = byteArrayOf(0x00) + "Old".toByteArray(Charsets.ISO_8859_1)
        val tagPayload = frame22("TT2", tt2Body) + frame22("TXX", txxBody) + frame22("PIC", picBody)
        val syncSize = byteArrayOf(
            ((tagPayload.size shr 21) and 0x7F).toByte(),
            ((tagPayload.size shr 14) and 0x7F).toByte(),
            ((tagPayload.size shr 7) and 0x7F).toByte(),
            (tagPayload.size and 0x7F).toByte(),
        )
        val mp3 = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(2, 0, 0) + syncSize + tagPayload + byteArrayOf(0xFF.toByte(), 0xFB.toByte())

        val out = Id3v2TagWriter.rewriteMp3WithId3v2(mp3, sampleEditRequest(title = "New Title"))
        val outText = String(out, Charsets.ISO_8859_1)
        assertTrue(outText.contains("New Title"))
        assertTrue(outText.contains("TXXX"))
        assertTrue(outText.contains("REPLAYGAIN_TRACK_GAIN"))
        assertTrue(outText.contains("APIC"))
        assertTrue(outText.contains("image/png"))
    }

    @Test
    fun `Id3v2TagWriter preserves whole-tag unsync and non-zero status flags frames`() {
        // ID3v2.3 tag with flags=0x80 (whole-tag unsync): frameSize is pre-unsync (7), tagBody has 0xFF 0x00 stuffing (len 18)
        val decodedCommLen = 7
        val commUnsynced = byteArrayOf(0x00) + "eng".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x00) + byteArrayOf(0xFF.toByte(), 0x00, 0xAA.toByte())
        val fHdr = "COMM".toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0, decodedCommLen.toByte(), 0x40, 0x00)
        val tagBody = fHdr + commUnsynced
        val syncSize = byteArrayOf(0, 0, ((tagBody.size shr 7) and 0x7F).toByte(), (tagBody.size and 0x7F).toByte())
        val mp3 = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(3, 0, 0x80.toByte()) + syncSize + tagBody + byteArrayOf(0xFF.toByte(), 0xFB.toByte())

        val out = Id3v2TagWriter.rewriteMp3WithId3v2(mp3, sampleEditRequest(title = "Keep Comm"))
        val outText = String(out, Charsets.ISO_8859_1)
        assertTrue(outText.contains("COMM"))
        // Verify 0xFF 0x00 unsync stuffing was decoded back to 0xFF 0xAA
        assertTrue(out.toList().windowed(2).any { it[0] == 0xFF.toByte() && it[1] == 0xAA.toByte() })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Id3v2TagWriter rejects compressed or encrypted preserved frames instead of silently dropping them`() {
        val txxxBody = byteArrayOf(0x00) + "KEY\u0000VAL".toByteArray(Charsets.ISO_8859_1)
        val encFrame = "TXXX".toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0, txxxBody.size.toByte(), 0x00, 0x40) + txxxBody
        val syncSize = byteArrayOf(0, 0, 0, encFrame.size.toByte())
        val mp3 = "ID3".toByteArray(Charsets.US_ASCII) + byteArrayOf(3, 0, 0) + syncSize + encFrame + byteArrayOf(0xFF.toByte(), 0xFB.toByte())
        Id3v2TagWriter.rewriteMp3WithId3v2(mp3, sampleEditRequest(title = "Should Fail"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `FlacTagWriter rejects oversized artwork exceeding 24-bit FLAC metadata block limit`() {
        val dummyFlac = byteArrayOf(
            'f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(),
            0x80.toByte(), 0, 0, 4,
            1, 2, 3, 4,
            0xFF.toByte(), 0xF8.toByte(),
        )
        // 16 MiB artwork causes encodePictureBlock (> 0xFFFFFF) to exceed 24-bit length limit
        val hugeArt = ByteArray(16 * 1024 * 1024)
        FlacTagWriter.rewriteFlacVorbisComments(
            dummyFlac,
            sampleEditRequest(title = "Too Big", newArtworkBytes = hugeArt),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `FlacTagWriter throws on non-FLAC header instead of returning unchanged bytes`() {
        FlacTagWriter.rewriteFlacVorbisComments("RIFF0000".toByteArray(), sampleEditRequest())
    }

    @Test
    fun `pruneEditedArtworkFiles cleans old edited covers while keeping current and other songs`() {
        val dir = java.nio.file.Files.createTempDirectory("yaazh_art_prune").toFile()
        try {
            val old1 = java.io.File(dir, "edited_7_100.jpg").apply { writeText("old1") }
            val old2 = java.io.File(dir, "edited_7_200.jpg").apply { writeText("old2") }
            val current = java.io.File(dir, "edited_7_300.jpg").apply { writeText("cur") }
            val otherSong = java.io.File(dir, "edited_8_100.jpg").apply { writeText("other") }

            pruneEditedArtworkFiles(dir, songId = 7L, keepFileName = "edited_7_300.jpg")

            assertFalse(old1.exists())
            assertFalse(old2.exists())
            assertTrue(current.exists())
            assertTrue(otherSong.exists())

            pruneEditedArtworkFiles(dir, songId = 7L, keepFileName = null)
            assertFalse(current.exists())
            assertTrue(otherSong.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `rename helpers preserve intentional dots when extension omitted or extensionless`() {
        val target = buildRenamedTargetName("01. Intro", "mp3")
        assertEquals("01. Intro.mp3", target)
        assertEquals("01. Intro", deriveTitleFromRename(target, "mp3"))

        val explicitExt = buildRenamedTargetName("01. Intro.MP3", "mp3")
        assertEquals("01. Intro.MP3", explicitExt)
        assertEquals("01. Intro", deriveTitleFromRename(explicitExt, "mp3"))

        val extensionless = buildRenamedTargetName("Track 1.5", "")
        assertEquals("Track 1.5", extensionless)
        assertEquals("Track 1.5", deriveTitleFromRename(extensionless, ""))
    }

    @Test
    fun `MusicLibraryScanner synthetic album and artist IDs are negative 64-bit case-insensitive and distinct`() {
        val a1 = com.sureshsoudararajan.yaazh.data.scanner.MusicLibraryScanner.stableSyntheticAlbumId("Abbey Road", "The Beatles")
        val a2 = com.sureshsoudararajan.yaazh.data.scanner.MusicLibraryScanner.stableSyntheticAlbumId(" abbey road ", "the beatles")
        val otherAlbumArtist = com.sureshsoudararajan.yaazh.data.scanner.MusicLibraryScanner.stableSyntheticAlbumId("Abbey Road", "Other Band")
        val artistId = com.sureshsoudararajan.yaazh.data.scanner.MusicLibraryScanner.stableSyntheticArtistId("Abbey Road")

        assertTrue("Synthetic album ID must be negative to avoid MediaStore collision", a1 < 0L)
        assertTrue(otherAlbumArtist < 0L)
        assertTrue(artistId < 0L)
        assertEquals(a1, a2)
        assertTrue(a1 != otherAlbumArtist)
        assertTrue(a1 != artistId)
    }

    @Test
    fun `bounded stream helpers reject oversized HTTP and LRC streams`() {
        val over = ByteArray(65) { 'a'.code.toByte() }
        var threw = false
        try {
            com.sureshsoudararajan.yaazh.data.lyrics.HttpUrlConnectionLyricsHttpClient.readStreamBoundedUtf8(
                stream = java.io.ByteArrayInputStream(over),
                maxBytes = 64,
                throwOnOverflow = true,
            )
        } catch (_: java.io.IOException) {
            threw = true
        }
        assertTrue("Expected IOException when HTTP 2xx stream exceeds maxBytes", threw)

        val errTruncated = com.sureshsoudararajan.yaazh.data.lyrics.HttpUrlConnectionLyricsHttpClient.readStreamBoundedUtf8(
            stream = java.io.ByteArrayInputStream(over),
            maxBytes = 32,
            throwOnOverflow = false,
        )
        assertEquals(32, errTruncated.length)

        org.junit.Assert.assertNull(LyricsRepositoryImpl.readStreamWithLimit(java.io.ByteArrayInputStream(over), maxBytes = 64))
        assertEquals(65, LyricsRepositoryImpl.readStreamWithLimit(java.io.ByteArrayInputStream(over), maxBytes = 65)?.size)
    }

    @Test
    fun `LrclibLyricsProvider propagates CancellationException instead of turning it into NetworkError`() {
        kotlinx.coroutines.runBlocking {
            val cancellingClient = object : com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpClient {
                override suspend fun get(
                    url: String,
                    headers: Map<String, String>,
                ): com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpResponse {
                    throw kotlinx.coroutines.CancellationException("cancelled by caller")
                }
            }
            val provider = com.sureshsoudararajan.yaazh.data.lyrics.LrclibLyricsProvider(cancellingClient)
            var cancelled = false
            try {
                provider.fetchByTags(
                    com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery(
                        title = "Track",
                        artist = "Artist",
                        durationSec = 180,
                    ),
                )
            } catch (_: kotlinx.coroutines.CancellationException) {
                cancelled = true
            }
            assertTrue("Expected CancellationException to propagate", cancelled)
        }
    }

    @Test
    fun `SAF parent segment extraction handles root volume and nested folders`() {
        assertEquals(
            listOf("Jazz", "Miles"),
            LyricsRepositoryImpl.extractSafParentSegments("primary:Music", "primary:Music/Jazz/Miles/track.flac"),
        )
        assertEquals(
            emptyList<String>(),
            LyricsRepositoryImpl.extractSafParentSegments("primary:Music", "primary:Music/track.mp3"),
        )
        assertEquals(
            listOf("Folder"),
            LyricsRepositoryImpl.extractSafParentSegments("1234-5678:", "1234-5678:Folder/song.ogg"),
        )
        org.junit.Assert.assertNull(
            LyricsRepositoryImpl.extractSafParentSegments("primary:Music", "primary:Other/song.mp3"),
        )
    }

    @Test
    fun `PlaybackPreferences defaults to offline lyrics and validates custom LRCLIB server URLs`() {
        val defaults = com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences()
        assertFalse(defaults.fetchLyricsOnline)
        assertEquals(com.sureshsoudararajan.yaazh.core.model.DEFAULT_LRCLIB_BASE_URL, defaults.lrclibBaseUrl)

        assertEquals(
            "https://lyrics.example.org:8443/sub",
            com.sureshsoudararajan.yaazh.core.model.parseNormalizedHttpBaseUrlOrNull("  https://lyrics.example.org:8443/sub/  "),
        )
        org.junit.Assert.assertNull(
            com.sureshsoudararajan.yaazh.core.model.parseNormalizedHttpBaseUrlOrNull("javascript:alert(1)"),
        )
        org.junit.Assert.assertNull(
            com.sureshsoudararajan.yaazh.core.model.parseNormalizedHttpBaseUrlOrNull("https://user@evil.example"),
        )
        assertEquals(
            com.sureshsoudararajan.yaazh.core.model.DEFAULT_LRCLIB_BASE_URL,
            com.sureshsoudararajan.yaazh.core.model.normalizeLrclibBaseUrl("invalid url"),
        )
    }

    @Test
    fun `LrclibLyricsProvider routes requests to configured custom base URL`() {
        kotlinx.coroutines.runBlocking {
            val requestedUrls = mutableListOf<String>()
            val mockClient = object : com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpClient {
                override suspend fun get(
                    url: String,
                    headers: Map<String, String>,
                ): com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpResponse {
                    requestedUrls += url
                    return com.sureshsoudararajan.yaazh.data.lyrics.LyricsHttpResponse(
                        statusCode = 200,
                        body = """{"id":5,"trackName":"Track","artistName":"Artist","albumName":"","duration":180.0,"instrumental":false,"syncedLyrics":"[00:01.00]Line"}""",
                    )
                }
            }
            val provider = com.sureshsoudararajan.yaazh.data.lyrics.LrclibLyricsProvider(
                httpClient = mockClient,
                baseUrlProvider = { "https://lrclib.custom.org/" },
            ).apply { logger = {} }

            val result = provider.fetchByTags(
                com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery(
                    title = "Track",
                    artist = "Artist",
                    durationSec = 180,
                ),
            )
            assertTrue(result is com.sureshsoudararajan.yaazh.domain.repository.LyricsProviderResult.Found)
            assertTrue(requestedUrls.isNotEmpty())
            assertTrue(requestedUrls.all { it.startsWith("https://lrclib.custom.org/api/") })
        }
    }
}
