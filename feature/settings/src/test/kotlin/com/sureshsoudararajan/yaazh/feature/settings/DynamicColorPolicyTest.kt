package com.sureshsoudararajan.yaazh.feature.settings

import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.ThemePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicColorPolicyTest {
    @Test
    fun `choosing preset turns dynamic color off and clears custom accent`() {
        val initial = AppearancePreferences(
            themePreset = ThemePreset.MATERIAL_YOU,
            dynamicColorEnabled = true,
            customAccentArgb = 0xFF336699,
        )

        val afterPreset = applyThemePresetSelection(initial, ThemePreset.OCEAN_BLUE)

        assertEquals(ThemePreset.OCEAN_BLUE, afterPreset.themePreset)
        assertNull(afterPreset.customAccentArgb)
        assertFalse(afterPreset.dynamicColorEnabled)
    }

    @Test
    fun `enabling dynamic color after preset restores material you and clears custom accent on android 12+`() {
        val afterPreset = AppearancePreferences(
            themePreset = ThemePreset.MIDNIGHT_BLUE,
            dynamicColorEnabled = false,
            customAccentArgb = 0xFF123456,
        )

        val afterDynamicOn = applyDynamicColorChange(
            current = afterPreset,
            enabled = true,
            supportsDynamicColor = true,
        )

        assertTrue(afterDynamicOn.dynamicColorEnabled)
        assertEquals(ThemePreset.MATERIAL_YOU, afterDynamicOn.themePreset)
        assertNull(afterDynamicOn.customAccentArgb)
    }

    @Test
    fun `disabling dynamic color turns flag off`() {
        val initial = AppearancePreferences(
            themePreset = ThemePreset.MATERIAL_YOU,
            dynamicColorEnabled = true,
        )

        val afterOff = applyDynamicColorChange(
            current = initial,
            enabled = false,
            supportsDynamicColor = true,
        )

        assertFalse(afterOff.dynamicColorEnabled)
        assertEquals(ThemePreset.MATERIAL_YOU, afterOff.themePreset)
    }

    @Test
    fun `dynamic color stays disabled below android 12`() {
        val initial = AppearancePreferences(
            themePreset = ThemePreset.EMERALD_GREEN,
            dynamicColorEnabled = true,
        )

        val result = applyDynamicColorChange(
            current = initial,
            enabled = true,
            supportsDynamicColor = false,
        )

        assertFalse(result.dynamicColorEnabled)
        assertEquals(ThemePreset.EMERALD_GREEN, result.themePreset)
    }
}
