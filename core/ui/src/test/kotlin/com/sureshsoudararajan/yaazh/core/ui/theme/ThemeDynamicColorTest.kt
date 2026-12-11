package com.sureshsoudararajan.yaazh.core.ui.theme

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeDynamicColorTest {
    @Test
    fun `isDynamicColorActive requires android 12 or higher`() {
        val prefs = AppearancePreferences(
            themePreset = ThemePreset.MATERIAL_YOU,
            dynamicColorEnabled = true,
            customAccentArgb = null,
        )

        assertFalse(isDynamicColorSupported(Build.VERSION_CODES.R))
        assertFalse(isDynamicColorActive(prefs, Build.VERSION_CODES.R))

        assertTrue(isDynamicColorSupported(Build.VERSION_CODES.S))
        assertTrue(isDynamicColorActive(prefs, Build.VERSION_CODES.S))
    }

    @Test
    fun `isDynamicColorActive returns false when preset or custom accent is set`() {
        assertFalse(
            isDynamicColorActive(
                AppearancePreferences(
                    themePreset = ThemePreset.OCEAN_BLUE,
                    dynamicColorEnabled = true,
                    customAccentArgb = null,
                ),
                Build.VERSION_CODES.S,
            ),
        )
        assertFalse(
            isDynamicColorActive(
                AppearancePreferences(
                    themePreset = ThemePreset.MATERIAL_YOU,
                    dynamicColorEnabled = true,
                    customAccentArgb = 0xFF112233,
                ),
                Build.VERSION_CODES.S,
            ),
        )
        assertFalse(
            isDynamicColorActive(
                AppearancePreferences(
                    themePreset = ThemePreset.MATERIAL_YOU,
                    dynamicColorEnabled = false,
                    customAccentArgb = null,
                ),
                Build.VERSION_CODES.S,
            ),
        )
    }

    @Test
    fun `applyCustomBackground derives contrasting text and surface containers for light and dark backgrounds`() {
        val darkBase = presetColorScheme(ThemePreset.OCEAN_BLUE, dark = true)
        val lightOverride = applyCustomBackground(darkBase, 0xFFF4F6FA)
        assertEquals(Color(0xFFF4F6FA), lightOverride.background)
        assertEquals(Color(0xFFF4F6FA), lightOverride.surface)
        assertTrue(lightOverride.onBackground.luminance() < 0.2f)
        assertTrue(lightOverride.onSurface.luminance() < 0.2f)
        assertTrue(lightOverride.surfaceContainerHigh.luminance() > 0.6f)

        val lightBase = presetColorScheme(ThemePreset.OCEAN_BLUE, dark = false)
        val darkOverride = applyCustomBackground(lightBase, 0xFF12151C)
        assertEquals(Color(0xFF12151C), darkOverride.background)
        assertEquals(Color(0xFF12151C), darkOverride.surface)
        assertTrue(darkOverride.onBackground.luminance() > 0.7f)
        assertTrue(darkOverride.onSurface.luminance() > 0.7f)
        assertTrue(darkOverride.surfaceContainerHigh.luminance() < 0.2f)
    }
}
