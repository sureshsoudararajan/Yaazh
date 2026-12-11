package com.sureshsoudararajan.yaazh.core.audio

import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class ExternalUriResolutionTest {

    @Test
    fun `resolves OpenableColumns display name and MIME type from opaque content uri`() {
        val resolved = resolveExternalAudioMetadata(
            uriString = "content://com.android.providers.downloads.documents/document/412",
            explicitDisplayTitle = null,
            fallbackLastPathSegment = "412",
            queryDisplayName = { "01 - Sunrise.flac" },
            resolveMimeType = { "audio/flac" },
            detectFromHeader = { _, _ -> null },
        )

        assertEquals("01 - Sunrise", resolved.title)
        assertEquals("audio/flac", resolved.mimeType)
        assertEquals(AudioFormat.FLAC, resolved.audioFormat)
    }

    @Test
    fun `falls back to stream magic bytes when uri display name and mime are generic`() {
        val flacHeader = "fLaC\u0000\u0000\u0000\u0022".toByteArray(Charsets.ISO_8859_1)
        val resolved = resolveExternalAudioMetadata(
            uriString = "content://org.example.files/item/99",
            explicitDisplayTitle = null,
            fallbackLastPathSegment = "99",
            queryDisplayName = { null },
            resolveMimeType = { "application/octet-stream" },
            detectFromHeader = { mime, hint ->
                AudioFormatDetector.detectFromStream(ByteArrayInputStream(flacHeader), mime, hint)
            },
        )

        assertEquals("99", resolved.title)
        assertEquals("audio/flac", resolved.mimeType)
        assertEquals(AudioFormat.FLAC, resolved.audioFormat)
    }

    @Test
    fun `preserves explicit display title while stripping extension only when known audio suffix`() {
        val resolved = resolveExternalAudioMetadata(
            uriString = "content://media/external/audio/media/7",
            explicitDisplayTitle = "Track.One.v2.opus",
            fallbackLastPathSegment = "7",
            queryDisplayName = { "ignored.mp3" },
            resolveMimeType = { null },
            detectFromHeader = { _, _ -> AudioFormat.OPUS },
        )

        assertEquals("Track.One.v2", resolved.title)
        assertEquals("audio/opus", resolved.mimeType)
        assertEquals(AudioFormat.OPUS, resolved.audioFormat)
    }
}
