package com.sureshsoudararajan.yaazh.domain.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainContractsTest {

    @Test
    fun `DeleteSongsResult RequiresConfirmation preserves deferred batch ids`() {
        val token = Any()
        val result = DeleteSongsResult.RequiresConfirmation(
            intentSender = token,
            pendingSongIds = listOf(1L, 2L),
            deferredSongIds = listOf(3L, 4L, 5L),
        )

        assertEquals(token, result.intentSender)
        assertEquals(listOf(1L, 2L), result.pendingSongIds)
        assertEquals(listOf(3L, 4L, 5L), result.deferredSongIds)
    }

    @Test
    fun `SearchResults and LyricsQuery provide clean offline defaults`() {
        val results = SearchResults()
        assertTrue(results.songs.isEmpty())
        assertTrue(results.albums.isEmpty())
        assertTrue(results.artists.isEmpty())
        assertTrue(results.playlists.isEmpty())

        val query = LyricsQuery(title = "Track")
        assertEquals("Track", query.title)
        assertEquals("", query.artist)
        assertEquals("", query.album)
        assertEquals(0, query.durationSec)
        assertTrue(query.featuredArtists.isEmpty())
        assertEquals("", query.freeTextFallbackQuery)
    }
}
