package com.sureshsoudararajan.yaazh.core.ui.theme

import android.os.Build
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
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
}
