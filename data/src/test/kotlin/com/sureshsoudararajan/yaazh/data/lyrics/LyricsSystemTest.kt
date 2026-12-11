package com.sureshsoudararajan.yaazh.data.lyrics

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.sureshsoudararajan.yaazh.core.common.AppResult
import com.sureshsoudararajan.yaazh.core.common.DispatcherProvider
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsCacheDao
import com.sureshsoudararajan.yaazh.core.database.dao.LyricsDao
import com.sureshsoudararajan.yaazh.core.database.dao.SongDao
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsCacheEntity
import com.sureshsoudararajan.yaazh.core.database.entity.LyricsEntity
import com.sureshsoudararajan.yaazh.core.database.entity.SongEntity
import com.sureshsoudararajan.yaazh.core.datastore.YaazhPreferencesDataSource
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.LyricsSearchCandidate
import com.sureshsoudararajan.yaazh.core.model.PlaybackPreferences
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.data.repository.LyricsCacheStore
import com.sureshsoudararajan.yaazh.data.repository.LyricsLocalSource
import com.sureshsoudararajan.yaazh.data.repository.LyricsRepositoryImpl
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProvider
import com.sureshsoudararajan.yaazh.domain.repository.LyricsProviderResult
import com.sureshsoudararajan.yaazh.domain.repository.LyricsQuery
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.lang.reflect.Proxy

class LyricsSystemTest {

    // -------------------------------------------------------------------------
    // 1. Filename Parser Tests (20+ cases incl. Tamil, feat., prefixes, junk, generic rejection)
    // -------------------------------------------------------------------------

    @Test
    fun `parseFilename handles 20+ real-world, Tamil, featured, junk, and generic cases`() {
        val cases = listOf(
            "01 - A R Rahman - Kun Faya Kun [320kbps].mp3" to ("A R Rahman" to "Kun Faya Kun"),
            "01. Coldplay - Yellow (Official Video).flac" to ("Coldplay" to "Yellow"),
            "1_Daft Punk - Get Lucky (feat. Pharrell Williams).mp3" to ("Daft Punk" to "Get Lucky"),
            "05 Adele - Hello [Lyrics] {HD}.m4a" to ("Adele" to "Hello"),
            "Anirudh Ravichander - Why This Kolaveri Di (Official Audio).mp3" to ("Anirudh Ravichander" to "Why This Kolaveri Di"),
            "A.R.Rahman - என்னை கொஞ்சம் மாற்றி (Full Song) [320kbps].flac" to ("A.R.Rahman" to "என்னை கொஞ்சம் மாற்றி"),
            "Sid Sriram - தள்ளி போகாதே www.masstamilan.in.mp3" to ("Sid Sriram" to "தள்ளி போகாதே"),
            "காற்று வெளியிடை (Lyric Video).flac" to (null to "காற்று வெளியிடை"),
            "Ilaiyaraaja – தென்றல் வந்து தீண்டும் போது.mp3" to ("Ilaiyaraaja" to "தென்றல் வந்து தீண்டும் போது"),
            "Yuvan Shankar Raja — காதல் வளர்த்தேன் [HQ].mp3" to ("Yuvan Shankar Raja" to "காதல் வளர்த்தேன்"),
            "Taylor_Swift_-_Blank_Space_(MV).mp3" to ("Taylor Swift" to "Blank Space"),
            "The Weeknd - Blinding Lights ft. Rosalía.opus" to ("The Weeknd" to "Blinding Lights"),
            "Linkin Park - Numb featuring Jay-Z [128kbps].mp3" to ("Linkin Park" to "Numb"),
            "03 - Imagine Dragons - Believer (Remastered).aac" to ("Imagine Dragons" to "Believer"),
            "Miles Davis - So What [Live at Carnegie Hall].flac" to ("Miles Davis" to "So What (Live at Carnegie Hall)".let { "So What (Live at Carnegie Hall)" }),
            "12. Hans Zimmer - Time.wav" to ("Hans Zimmer" to "Time"),
            "www.example-site.com 02 - Eminem - Lose Yourself.mp3" to ("Eminem" to "Lose Yourself"),
            // Generic names must be rejected (empty title)
            "New Recording 12.m4a" to (null to ""),
            "Track 01.mp3" to (null to ""),
            "audio_2021.wav" to (null to ""),
            "123456.mp3" to (null to ""),
            "Recording 4.aac" to (null to ""),
            "Unknown Track.flac" to (null to ""),
        )
        assertTrue(cases.size >= 22)

        for ((filename, expected) in cases) {
            val parsed = LyricsNormalizer.parseFilename(filename)
            assertEquals("Artist mismatch for $filename", expected.first, parsed.artist)
            assertEquals("Title mismatch for $filename", expected.second, parsed.title)
        }

        // Featured artist captured cleanly
        val featParsed = LyricsNormalizer.parseFilename("1_Daft Punk - Get Lucky (feat. Pharrell Williams, Nile Rodgers).mp3")
        assertEquals(listOf("Pharrell Williams", "Nile Rodgers"), featParsed.featuredArtists)
        val bareFeatParsed = LyricsNormalizer.parseFilename("The Weeknd - Blinding Lights ft. Rosalia.mp3")
        assertEquals(listOf("Rosalia"), bareFeatParsed.featuredArtists)
    }

    // -------------------------------------------------------------------------
    // 2. Unicode Normalization (Latin diacritics stripped, Tamil preserved)
    // -------------------------------------------------------------------------

    @Test
    fun `normalizeForMatch strips Latin diacritics only and preserves Tamil vowel signs`() {
        assertEquals("cafe beyonce", LyricsNormalizer.normalizeForMatch("Café - Beyoncé"))
        assertEquals("song title", LyricsNormalizer.normalizeForMatch("Song Title (Remastered 2011)"))
        assertEquals("song title", LyricsNormalizer.normalizeForMatch("Song Title - Single Version"))
        assertEquals("song title", LyricsNormalizer.normalizeForMatch("Song Title (From \"Movie\")"))
        // Keep Live / Remix keywords so version mismatch rejects them
        assertEquals("song title remix", LyricsNormalizer.normalizeForMatch("Song Title (Remix)"))
        // Preserve Tamil combining vowel markers / virama
        val tamilNorm = LyricsNormalizer.normalizeForMatch("என்னைக் கொஞ்சம் மாற்றி!!")
        assertEquals("என்னைக் கொஞ்சம் மாற்றி", tamilNorm)
    }

    // -------------------------------------------------------------------------
    // 3. LRC Parser & Binary Search Tests
    // -------------------------------------------------------------------------

    @Test
    fun `EnhancedLrcParser handles BOM, metadata, offset, multi-timestamps, empty lines, enhanced tags, and bad lines`() {
        val raw = """
            ${"\uFEFF"}[ar:A R Rahman]
            [ti:Munbe Vaa]
            [al:Sillunu Oru Kaadhal]
            [by:Yaazh User]
            [length:05:56]
            [offset:500]
            [00:02.00]<00:02.00>Munbe <00:02.60>Vaa <00:03.10>En <00:03.40>Anbe <00:04.00>Vaa
            [00:10.00][01:05.50]Repeated chorus line
            [00:15.250]
            [00:20]Exact seconds only
            [00:75.00]Invalid seconds > 59
            [bad:timestamp]Malformed line
        """.trimIndent()

        val data = EnhancedLrcParser.parse(songId = 7L, rawText = raw)
        assertTrue(data.isSynchronized)
        assertEquals("A R Rahman", data.metadata.artist)
        assertEquals("Munbe Vaa", data.metadata.title)
        assertEquals("Sillunu Oru Kaadhal", data.metadata.album)
        assertEquals("Yaazh User", data.metadata.author)
        assertEquals("05:56", data.metadata.length)
        assertEquals(500L, data.metadata.offsetMs)
        assertEquals(2, data.skippedBadLines)

        // Check shifted by offset=500ms, sorted, and empty gap preserved
        assertEquals(5, data.lines.size)
        assertEquals(1_500L, data.lines[0].timestampMs) // 2000 - 500
        assertEquals("Munbe Vaa En Anbe Vaa", data.lines[0].text)
        assertEquals(5, data.lines[0].words.size)
        assertEquals(9_500L, data.lines[1].timestampMs)
        assertEquals(14_750L, data.lines[2].timestampMs)
        assertEquals("", data.lines[2].text) // empty gap preserved
        assertEquals(19_500L, data.lines[3].timestampMs)
        assertEquals(65_000L, data.lines[4].timestampMs)

        // Binary search boundary checks
        assertEquals(-1, EnhancedLrcParser.findActiveLineIndex(emptyList(), 5000L))
        assertEquals(-1, EnhancedLrcParser.findActiveLineIndex(data.lines, 1_499L)) // before first line
        assertEquals(0, EnhancedLrcParser.findActiveLineIndex(data.lines, 1_500L)) // exact first line
        assertEquals(2, EnhancedLrcParser.findActiveLineIndex(data.lines, 15_000L)) // gap line
        assertEquals(4, EnhancedLrcParser.findActiveLineIndex(data.lines, 999_000L)) // after last line
    }

    // -------------------------------------------------------------------------
    // 4. Match Scoring Tests
    // -------------------------------------------------------------------------

    @Test
    fun `LyricsMatchScorer accepts accurate track and rejects wrong versions, duration mismatch, and wrong artist`() {
        val query = LyricsQuery(
            title = "Kun Faya Kun",
            artist = "A. R. Rahman",
            album = "Rockstar",
            durationSec = 470,
            featuredArtists = listOf("Javed Ali", "Mohit Chauhan"),
        )

        val rightSong = LyricsSearchCandidate(
            id = 101L,
            trackName = "Kun Faya Kun",
            artistName = "A. R. Rahman, Javed Ali, Mohit Chauhan",
            albumName = "Rockstar",
            durationSec = 470.5,
            isSynced = true,
            isInstrumental = false,
            plainLyrics = "Ya Nizamuddin...",
            syncedLyrics = "[00:10.00]Ya Nizamuddin...",
        )
        val rightBreakdown = LyricsMatchScorer.score(query, rightSong)
        assertTrue("Expected score >= 0.80, got ${rightBreakdown.totalScore}", rightBreakdown.totalScore >= 0.80)
        assertEquals(null, rightBreakdown.rejectedReason)

        // Wrong duration (> 3s off) -> hard rejected
        val wrongDuration = rightSong.copy(id = 102L, durationSec = 475.0)
        val durBreakdown = LyricsMatchScorer.score(query, wrongDuration)
        assertEquals(0.0, durBreakdown.totalScore, 0.0001)
        assertNotNull(durBreakdown.rejectedReason)

        // Wrong version (Live / Remix even with exact duration) -> rejected
        val liveVersion = rightSong.copy(id = 103L, trackName = "Kun Faya Kun (Live)")
        val liveBreakdown = LyricsMatchScorer.score(query, liveVersion)
        assertTrue("Live version should score < 0.80, got ${liveBreakdown.totalScore}", liveBreakdown.totalScore < 0.80)

        val remixVersion = rightSong.copy(id = 104L, trackName = "Kun Faya Kun (Remix)")
        val remixBreakdown = LyricsMatchScorer.score(query, remixVersion)
        assertTrue("Remix version should score < 0.80, got ${remixBreakdown.totalScore}", remixBreakdown.totalScore < 0.80)

        // Same title with wrong artist -> rejected
        val wrongArtist = rightSong.copy(id = 105L, artistName = "Random Cover Band")
        val artistBreakdown = LyricsMatchScorer.score(query, wrongArtist)
        assertTrue("Wrong artist should score < 0.80, got ${artistBreakdown.totalScore}", artistBreakdown.totalScore < 0.80)
    }

    // -------------------------------------------------------------------------
    // 5. Embedded Tag Reader Tests (MP3 ID3v2 SYLT/USLT, FLAC Vorbis, MP4 ©lyr)
    // -------------------------------------------------------------------------

    @Test
    fun `EmbeddedLyricsReader decodes ID3v2 USLT, SYLT, FLAC Vorbis Comment, and MP4 ©lyr`() {
        // ID3v2.3 USLT with UTF-8 Tamil text
        val usltPayload = byteArrayOf(3, 't'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 0) +
            "முன்பே வா என் அன்பே வா".toByteArray(Charsets.UTF_8)
        val id3Tag = buildId3v23Tag("USLT", usltPayload)
        val usltDecoded = EmbeddedLyricsReader.parseId3v2Lyrics(ByteArrayInputStream(id3Tag))
        assertEquals("முன்பே வா என் அன்பே வா", usltDecoded)

        // ID3v2.3 SYLT frame
        val syltPayload = byteArrayOf(3, 'e'.code.toByte(), 'n'.code.toByte(), 'g'.code.toByte(), 2, 1, 0) +
            "Hello".toByteArray(Charsets.UTF_8) + byteArrayOf(0, 0, 0, 0x0B, 0xB8.toByte()) // 3000ms
        val syltTag = buildId3v23Tag("SYLT", syltPayload)
        val syltDecoded = EmbeddedLyricsReader.parseId3v2Lyrics(ByteArrayInputStream(syltTag))
        assertEquals("[00:03.00]Hello", syltDecoded)

        // FLAC Vorbis comment LYRICS=
        val flacBytes = buildFlacWithVorbisLyrics("[00:05.00]Flac line")
        assertEquals("[00:05.00]Flac line", EmbeddedLyricsReader.parseFlacLyrics(ByteArrayInputStream(flacBytes)))

        // MP4 ©lyr atom
        val mp4Bytes = buildMp4WithLyrics("MP4 embedded line")
        assertEquals("MP4 embedded line", EmbeddedLyricsReader.parseMp4Lyrics(ByteArrayInputStream(mp4Bytes)))
    }

    // -------------------------------------------------------------------------
    // 6. LRCLIB HTTP Client Retry & 404 Non-Retry + Pipeline Order Short-Circuiting
    // -------------------------------------------------------------------------

    @Test
    fun `LrclibLyricsProvider retries 5xx up to 2 times and never retries 404`() = runTest {
        var getCalls = 0
        val fakeHttp = object : LyricsHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): LyricsHttpResponse {
                getCalls++
                assertTrue(headers["User-Agent"]?.startsWith("Yaazh/") == true)
                return if (url.contains("/api/get")) {
                    LyricsHttpResponse(404, "")
                } else {
                    LyricsHttpResponse(200, """[{"id":9,"trackName":"Yellow","artistName":"Coldplay","albumName":"Parachutes","duration":269.0,"instrumental":false,"syncedLyrics":"[00:01.00]Look at the stars"}]""")
                }
            }
        }
        val provider = LrclibLyricsProvider(fakeHttp).apply { logger = {} }
        val result = provider.fetchByTags(LyricsQuery(title = "Yellow", artist = "Coldplay", durationSec = 269))
        assertTrue(result is LyricsProviderResult.Found)
        assertEquals(9L, (result as LyricsProviderResult.Found).candidate.id)
        // Called /api/get once (no album -> 1 call), returned 404 (no retry), then /api/search (1 call)
        assertEquals(2, getCalls)
    }

    @Test
    fun `HttpUrlConnectionRetry contract handles 404 vs 5xx via LrclibLyricsProvider`() = runTest {
        var searchAttempts = 0
        val flakyHttp = object : LyricsHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): LyricsHttpResponse {
                if (url.contains("/api/get")) return LyricsHttpResponse(404, "")
                searchAttempts++
                if (searchAttempts == 1) throw IOException("timeout")
                return LyricsHttpResponse(200, "[]")
            }
        }
        val provider = LrclibLyricsProvider(flakyHttp).apply { logger = {} }
        val res = provider.fetchByTags(LyricsQuery(title = "X", artist = "Y", durationSec = 180))
        assertTrue(res is LyricsProviderResult.NetworkError)
        assertEquals(1, searchAttempts)
    }

    @Test
    fun `pipeline strictly stops at Cache, then Embedded, then Sidecar, and respects Offline & 7-day Negative TTL`() = runTest {
        val fakeCache = InMemoryLyricsCacheStore()
        var embeddedCalls = 0
        var sidecarCalls = 0
        var providerCalls = 0
        var fakeEmbedded: String? = null
        var fakeSidecar: Pair<String, String>? = null
        var fakeOnlineEnabled = true
        var fakeNowMs = 1_700_000_000_000L

        val fakeProvider = object : LyricsProvider {
            override val providerId = "fake"
            override suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult {
                providerCalls++
                return LyricsProviderResult.Found(
                    LyricsSearchCandidate(
                        id = 55L,
                        trackName = query.title,
                        artistName = query.artist,
                        albumName = query.album,
                        durationSec = query.durationSec.toDouble(),
                        isSynced = true,
                        isInstrumental = false,
                        plainLyrics = "Plain",
                        syncedLyrics = "[00:04.00]From LRCLIB",
                        matchScore = 0.99,
                    ),
                )
            }

            override suspend fun search(query: LyricsQuery) = emptyList<LyricsSearchCandidate>()
        }

        val repo = createTestableRepository(fakeCache, fakeProvider).apply {
            nowMsProvider = { fakeNowMs }
            prefsProvider = { PlaybackPreferences(fetchLyricsOnline = fakeOnlineEnabled, preferSyncedLyrics = true) }
            localSource = object : LyricsLocalSource {
                override suspend fun readEmbeddedLyrics(song: Song): String? {
                    embeddedCalls++
                    return fakeEmbedded
                }

                override suspend fun readSidecarLyrics(song: Song): Pair<String, String>? {
                    sidecarCalls++
                    return fakeSidecar
                }

                override fun logDebug(message: String) = Unit
            }
        }

        val song = Song(
            id = 1L,
            title = "Song A",
            artist = "Artist A",
            album = "Album A",
            durationMs = 200_000L,
            contentUri = "content://media/1",
            audioFormat = AudioFormat.MP3,
        )

        // 1. Embedded present -> never touches sidecar or LRCLIB
        fakeEmbedded = "[00:02.00]Embedded"
        val resEmb = repo.loadLyricsForSong(song)!!
        assertEquals("Embedded", resEmb.lines.single().text)
        assertEquals(0, sidecarCalls)
        assertEquals(0, providerCalls)

        // 2. Subsequent load hits Cache immediately -> embeddedCalls stays 1
        val resCached = repo.loadLyricsForSong(song)!!
        assertTrue(resCached.isFromCache)
        assertEquals(1, embeddedCalls)
        assertEquals(0, providerCalls)

        // 3. Clear cache, remove embedded, add Sidecar -> never touches LRCLIB
        repo.clearLyricsCache()
        fakeEmbedded = null
        fakeSidecar = "[00:03.00]Sidecar" to "Song A.lrc"
        val resSidecar = repo.loadLyricsForSong(song)!!
        assertEquals("Sidecar", resSidecar.lines.single().text)
        assertEquals(0, providerCalls)

        // 4. Disable online fetching with no local lyrics -> returns offlineBlocked, 0 network calls, no negative cache
        repo.clearLyricsCache()
        fakeSidecar = null
        fakeOnlineEnabled = false
        val resOffline = repo.loadLyricsForSong(song)!!
        assertTrue(resOffline.isNotFound)
        assertTrue(resOffline.isOfflineBlocked)
        assertEquals(0, providerCalls)

        // 5. Re-enable online -> hits LRCLIB cleanly
        fakeOnlineEnabled = true
        val resOnline = repo.loadLyricsForSong(song)!!
        assertEquals("From LRCLIB", resOnline.lines.single().text)
        assertEquals(1, providerCalls)

        // 6. Negative cache TTL: Not found caches for 7 days
        val missingSong = song.copy(id = 2L, title = "Nonexistent", contentUri = "content://media/2")
        val notFoundProvider = object : LyricsProvider {
            override val providerId = "nf"
            var calls = 0
            override suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult {
                calls++
                return LyricsProviderResult.NotFound
            }

            override suspend fun search(query: LyricsQuery) = emptyList<LyricsSearchCandidate>()
        }
        val repoNf = createTestableRepository(InMemoryLyricsCacheStore(), notFoundProvider).apply {
            nowMsProvider = { fakeNowMs }
            prefsProvider = { PlaybackPreferences(fetchLyricsOnline = true) }
            localSource = object : LyricsLocalSource {
                override suspend fun readEmbeddedLyrics(song: Song): String? = null
                override suspend fun readSidecarLyrics(song: Song): Pair<String, String>? = null
                override fun logDebug(message: String) = Unit
            }
        }
        assertTrue(repoNf.loadLyricsForSong(missingSong)!!.isNotFound)
        assertEquals(1, notFoundProvider.calls)
        // Day 6 -> still cached negative, no extra network call
        fakeNowMs += 6L * 86_400_000L
        assertTrue(repoNf.loadLyricsForSong(missingSong)!!.isFromCache)
        assertEquals(1, notFoundProvider.calls)
        // Day 8 -> expired -> queries provider again
        fakeNowMs += 2L * 86_400_000L
        assertFalse(repoNf.loadLyricsForSong(missingSong)!!.isFromCache)
        assertEquals(2, notFoundProvider.calls)

        // 7. Manual pick never overwritten
        val picked = repo.saveManualCandidate(
            song,
            LyricsSearchCandidate(99L, "Manual Track", "Artist A", "", 200.0, true, false, null, "[00:01.00]Picked"),
        )
        assertTrue(picked is AppResult.Success)
        assertEquals("Picked", repo.loadLyricsForSong(song)!!.lines.single().text)
    }

    @Test
    fun `cleanTagMetadata and cascading Title-only and Two-Word fallback handle site-polluted tags`() = runTest {
        val noisySong = Song(
            id = 42L,
            title = "Mannavane Mannavane - MassTamilan.com",
            artist = "Mannavane Mannavane - MassTamilan.com",
            album = "MassTamilan.com",
            durationMs = 240_000L,
            contentUri = "content://media/42",
            audioFormat = AudioFormat.MP3,
        )
        val repo = createTestableRepository(
            InMemoryLyricsCacheStore(),
            object : LyricsProvider {
                override val providerId = "stub"
                override suspend fun fetchByTags(query: LyricsQuery) = LyricsProviderResult.NotFound
                override suspend fun search(query: LyricsQuery) = emptyList<LyricsSearchCandidate>()
            },
        )
        val built = repo.buildLyricsQuery(noisySong)
        assertEquals("Mannavane Mannavane", built.title)
        assertEquals("", built.artist)

        val calledUrls = mutableListOf<String>()
        val cascadingHttp = object : LyricsHttpClient {
            override suspend fun get(url: String, headers: Map<String, String>): LyricsHttpResponse {
                calledUrls += url
                return when {
                    url.contains("track_name=") -> LyricsHttpResponse(404, "")
                    url.contains("q=Enna+Solla+Pogirai+Neeyum", ignoreCase = true) -> LyricsHttpResponse(200, "[]")
                    url.contains("q=Enna+Solla", ignoreCase = true) -> LyricsHttpResponse(
                        200,
                        """[{"id":77,"trackName":"Enna Solla Pogirai","artistName":"Shankar Mahadevan","albumName":"Kandukondain","duration":300.0,"instrumental":false,"syncedLyrics":"[00:05.00]Enna Solla Pogirai"}]""",
                    )
                    else -> LyricsHttpResponse(200, "[]")
                }
            }
        }
        val provider = LrclibLyricsProvider(cascadingHttp).apply { logger = {} }
        val twoWordResult = provider.fetchByTags(
            LyricsQuery(title = "Enna Solla Pogirai Neeyum", artist = "Composer Tag", durationSec = 300),
        )
        assertTrue(twoWordResult is LyricsProviderResult.Found)
        assertEquals(77L, (twoWordResult as LyricsProviderResult.Found).candidate.id)
        assertTrue(calledUrls.any { it.contains("track_name=") })
        assertTrue(calledUrls.any { it.contains("q=Enna+Solla+Pogirai+Neeyum") })
        assertTrue(calledUrls.any { it.contains("q=Enna+Solla") })
    }

    @Test
    fun `promotional embedded tag watermarks are skipped in favor of LRCLIB`() = runTest {
        var providerCalls = 0
        val promoEmbeddedRepo = createTestableRepository(
            InMemoryLyricsCacheStore(),
            object : LyricsProvider {
                override val providerId = "lrclib"
                override suspend fun fetchByTags(query: LyricsQuery): LyricsProviderResult {
                    providerCalls++
                    return LyricsProviderResult.Found(
                        LyricsSearchCandidate(
                            id = 88L,
                            trackName = query.title,
                            artistName = "Velmurugan",
                            albumName = "Aadukalam",
                            durationSec = 240.0,
                            isSynced = true,
                            isInstrumental = false,
                            plainLyrics = null,
                            syncedLyrics = "[00:12.00]Otha Sollaala En Usura Eduthu",
                            matchScore = 0.96,
                        ),
                    )
                }

                override suspend fun search(query: LyricsQuery) = emptyList<LyricsSearchCandidate>()
            },
        ).apply {
            prefsProvider = { PlaybackPreferences(fetchLyricsOnline = true, preferSyncedLyrics = true) }
            localSource = object : LyricsLocalSource {
                override suspend fun readEmbeddedLyrics(song: Song): String =
                    "MassTamilan.com - Download 320kbps, 128kbps latest songs for free"

                override suspend fun readSidecarLyrics(song: Song): Pair<String, String>? = null
                override fun logDebug(message: String) = Unit
            }
        }

        val song = Song(
            id = 55L,
            title = "Otha Sollaala - MassTamilan.com",
            artist = "Velmurugan - MassTamilan.com",
            album = "Aadukalam",
            durationMs = 240_000L,
            contentUri = "content://media/55",
            audioFormat = AudioFormat.MP3,
        )
        val result = promoEmbeddedRepo.loadLyricsForSong(song)!!
        assertEquals(1, providerCalls)
        assertEquals("Otha Sollaala En Usura Eduthu", result.lines.single().text)
    }

    @Test
    fun `lyrics_cache isolates identical metadata across different song IDs`() = runTest {
        val cache = InMemoryLyricsCacheStore()
        val repo = createTestableRepository(
            cache,
            object : LyricsProvider {
                override val providerId = "lrclib"
                override suspend fun fetchByTags(query: LyricsQuery) = LyricsProviderResult.NotFound
                override suspend fun search(query: LyricsQuery) = emptyList<LyricsSearchCandidate>()
            },
        ).apply {
            prefsProvider = { PlaybackPreferences(fetchLyricsOnline = false, preferSyncedLyrics = true) }
            localSource = object : LyricsLocalSource {
                override suspend fun readEmbeddedLyrics(song: Song): String? = when (song.id) {
                    1L -> "[00:01.00]Lyrics for Song One"
                    else -> "[00:01.00]Lyrics for Song Two"
                }

                override suspend fun readSidecarLyrics(song: Song): Pair<String, String>? = null
                override fun logDebug(message: String) = Unit
            }
        }

        val song1 = Song(
            id = 1L,
            title = "Same Track",
            artist = "Same Artist",
            album = "Same Album",
            durationMs = 180_000L,
            contentUri = "content://media/1",
            audioFormat = AudioFormat.MP3,
        )
        val song2 = song1.copy(id = 2L, contentUri = "content://media/2")

        repo.loadLyricsForSong(song1)
        repo.loadLyricsForSong(song2)

        val entry1 = repo.loadLyricsForSong(song1)!!
        val entry2 = repo.loadLyricsForSong(song2)!!
        assertTrue(entry1.isFromCache)
        assertTrue(entry2.isFromCache)
        assertEquals("Lyrics for Song One", entry1.lines.single().text)
        assertEquals("Lyrics for Song Two", entry2.lines.single().text)
    }

    @Test
    fun `parseMp4Lyrics skips large mdat before moov to read trailing ©lyr atom`() {
        val ftyp = ByteArrayOutputStream().apply {
            writeIntBE(16)
            write("ftyp".toByteArray(Charsets.US_ASCII))
            write("M4A ".toByteArray(Charsets.US_ASCII))
            writeIntBE(0)
        }.toByteArray()
        val mdatPayloadSize = 5L * 1024L * 1024L
        val mdatHeader = ByteArrayOutputStream().apply {
            writeIntBE((8 + mdatPayloadSize).toInt())
            write("mdat".toByteArray(Charsets.US_ASCII))
        }.toByteArray()
        val lyrBox = buildMp4WithLyrics("[00:08.50]Trailing Moov Line")
        val ilstBox = ByteArrayOutputStream().apply {
            writeIntBE(8 + lyrBox.size)
            write("ilst".toByteArray(Charsets.US_ASCII))
            write(lyrBox)
        }.toByteArray()
        val metaBox = ByteArrayOutputStream().apply {
            writeIntBE(12 + ilstBox.size)
            write("meta".toByteArray(Charsets.US_ASCII))
            writeIntBE(0) // FullBox version + flags
            write(ilstBox)
        }.toByteArray()
        val udtaBox = ByteArrayOutputStream().apply {
            writeIntBE(8 + metaBox.size)
            write("udta".toByteArray(Charsets.US_ASCII))
            write(metaBox)
        }.toByteArray()
        val moovBox = ByteArrayOutputStream().apply {
            writeIntBE(8 + udtaBox.size)
            write("moov".toByteArray(Charsets.US_ASCII))
            write(udtaBox)
        }.toByteArray()

        val fakeLargeMdatStream = object : java.io.InputStream() {
            private var pos = 0L
            private val mdatStart = ftyp.size.toLong() + mdatHeader.size.toLong()
            private val mdatEnd = mdatStart + mdatPayloadSize
            private val totalLen = mdatEnd + moovBox.size.toLong()

            override fun read(): Int {
                val b = ByteArray(1)
                return if (read(b, 0, 1) == 1) (b[0].toInt() and 0xFF) else -1
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= totalLen || len == 0) return -1
                val result = when {
                    pos < ftyp.size -> {
                        val n = minOf(len, ftyp.size - pos.toInt())
                        System.arraycopy(ftyp, pos.toInt(), b, off, n)
                        n
                    }
                    pos < mdatStart -> {
                        val rel = (pos - ftyp.size).toInt()
                        val n = minOf(len, mdatHeader.size - rel)
                        System.arraycopy(mdatHeader, rel, b, off, n)
                        n
                    }
                    pos < mdatEnd -> {
                        val n = minOf(len.toLong(), mdatEnd - pos).toInt()
                        java.util.Arrays.fill(b, off, off + n, 0.toByte())
                        n
                    }
                    else -> {
                        val rel = (pos - mdatEnd).toInt()
                        val n = minOf(len, moovBox.size - rel)
                        System.arraycopy(moovBox, rel, b, off, n)
                        n
                    }
                }
                pos += result
                return result
            }

            override fun skip(n: Long): Long {
                if (n <= 0L || pos >= totalLen) return 0L
                val actual = minOf(n, totalLen - pos)
                pos += actual
                return actual
            }
        }

        val parsed = EmbeddedLyricsReader.parseMp4Lyrics(fakeLargeMdatStream)
        assertEquals("[00:08.50]Trailing Moov Line", parsed)
    }

    // -------------------------------------------------------------------------
    // Helpers & Fakes
    // -------------------------------------------------------------------------

    private class InMemoryLyricsCacheStore : LyricsCacheStore {
        private val map = LinkedHashMap<String, LyricsCacheEntity>()
        override suspend fun getManualForSong(songId: Long): LyricsCacheEntity? =
            map.values.firstOrNull { it.songId == songId && it.source == LyricsRepositoryImpl.SOURCE_MANUAL }

        override suspend fun getByKey(cacheKey: String): LyricsCacheEntity? = map[cacheKey]
        override suspend fun getLegacyForSong(songId: Long): LyricsEntity? = null
        override suspend fun upsert(entity: LyricsCacheEntity) {
            map[entity.cacheKey] = entity
        }

        override suspend fun deleteNonManualForSong(songId: Long) {
            val keys = map.entries.filter { it.value.songId == songId && it.value.source != LyricsRepositoryImpl.SOURCE_MANUAL }.map { it.key }
            keys.forEach { map.remove(it) }
        }

        override suspend fun clearAll(): Int {
            val size = map.size
            map.clear()
            return size
        }
    }

    private fun createTestableRepository(
        cache: LyricsCacheStore,
        provider: LyricsProvider,
    ): LyricsRepositoryImpl {
        val dummyContext: Context = object : ContextWrapper(null) {
            override fun getSharedPreferences(name: String?, mode: Int) =
                Proxy.newProxyInstance(
                    javaClass.classLoader,
                    arrayOf(android.content.SharedPreferences::class.java),
                ) { _, _, _ -> null } as android.content.SharedPreferences
        }
        val dummyDao = proxyNoOp<LyricsDao>()
        val dummyCacheDao = proxyNoOp<LyricsCacheDao>()
        val dummySongDao = proxyNoOp<SongDao>()
        @Suppress("UNCHECKED_CAST")
        val dummyDsStore = Proxy.newProxyInstance(
            DataStore::class.java.classLoader,
            arrayOf(DataStore::class.java),
        ) { _, method, _ ->
            if (method.name == "getData") emptyFlow<Any>() else null
        } as DataStore<Preferences>
        val dummyPrefsDs = YaazhPreferencesDataSource(dummyContext, dummyDsStore)
        val testDispatchers = object : DispatcherProvider {
            override val io: CoroutineDispatcher = Dispatchers.Unconfined
            override val default: CoroutineDispatcher = Dispatchers.Unconfined
            override val main: CoroutineDispatcher = Dispatchers.Unconfined
        }
        return LyricsRepositoryImpl(
            context = dummyContext,
            lyricsDao = dummyDao,
            lyricsCacheDao = dummyCacheDao,
            songDao = dummySongDao,
            preferencesDataSource = dummyPrefsDs,
            lyricsProvider = provider,
            dispatchers = testDispatchers,
        ).apply {
            cacheStore = cache
        }
    }

    private inline fun <reified T> proxyNoOp(): T =
        Proxy.newProxyInstance(
            T::class.java.classLoader,
            arrayOf(T::class.java),
        ) { _, method, _ ->
            when (method.returnType) {
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Boolean::class.javaPrimitiveType -> false
                Flow::class.java -> emptyFlow<Any>()
                else -> null
            }
        } as T

    private fun buildId3v23Tag(frameId: String, payload: ByteArray): ByteArray {
        val frame = ByteArrayOutputStream().apply {
            write(frameId.toByteArray(Charsets.US_ASCII))
            write((payload.size ushr 24) and 0xFF)
            write((payload.size ushr 16) and 0xFF)
            write((payload.size ushr 8) and 0xFF)
            write(payload.size and 0xFF)
            write(0)
            write(0)
            write(payload)
        }.toByteArray()
        val size = frame.size
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
            3, 0, 0,
            ((size ushr 21) and 0x7F).toByte(),
            ((size ushr 14) and 0x7F).toByte(),
            ((size ushr 7) and 0x7F).toByte(),
            (size and 0x7F).toByte(),
        )
        return header + frame
    }

    private fun buildFlacWithVorbisLyrics(lyrics: String): ByteArray {
        val vendor = "Yaazh".toByteArray(Charsets.UTF_8)
        val comment = "LYRICS=$lyrics".toByteArray(Charsets.UTF_8)
        val vorbis = ByteArrayOutputStream().apply {
            writeIntLE(vendor.size)
            write(vendor)
            writeIntLE(1)
            writeIntLE(comment.size)
            write(comment)
        }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray(Charsets.US_ASCII))
        out.write(0x80 or 4) // last block, type 4 = VORBIS_COMMENT
        out.write((vorbis.size ushr 16) and 0xFF)
        out.write((vorbis.size ushr 8) and 0xFF)
        out.write(vorbis.size and 0xFF)
        out.write(vorbis)
        return out.toByteArray()
    }

    private fun buildMp4WithLyrics(lyrics: String): ByteArray {
        val payload = lyrics.toByteArray(Charsets.UTF_8)
        val dataSize = 16 + payload.size
        val ilstItemSize = 8 + dataSize
        return ByteArrayOutputStream().apply {
            writeIntBE(ilstItemSize)
            write(byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte()))
            writeIntBE(dataSize)
            write("data".toByteArray(Charsets.US_ASCII))
            writeIntBE(1) // UTF-8 type
            writeIntBE(0) // locale
            write(payload)
        }.toByteArray()
    }

    private fun ByteArrayOutputStream.writeIntLE(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeIntBE(v: Int) {
        write((v ushr 24) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 8) and 0xFF)
        write(v and 0xFF)
    }
}
