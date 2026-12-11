package com.sureshsoudararajan.yaazh.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModelsTest {
    @Test
    fun `player artwork and progress bar customization have rich style sets`() {
        assertTrue(ArtworkPlayerStyle.entries.size >= 10)
        assertTrue(ProgressBarStyle.entries.size >= 5)
        assertTrue(WidgetThemeStyle.entries.size >= 4)
        val defaults = AppearancePreferences()
        assertEquals(ArtworkPlayerStyle.VINYL_ROTATING, defaults.artworkPlayerStyle)
        assertEquals(ProgressBarStyle.WAVY_SQUIGGLE, defaults.progressBarStyle)
        assertEquals(WidgetThemeStyle.PRIMARY_TINT, defaults.widgetThemeStyle)
        assertEquals("Accent Tint", defaults.widgetThemeStyle.displayName)
        assertEquals(1, defaults.widgetTransparencyPercent)
    }
}
