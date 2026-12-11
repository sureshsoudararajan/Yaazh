package com.sureshsoudararajan.yaazh.feature.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSectionDefaultsTest {
    @Test
    fun `only support developer section starts expanded by default`() {
        assertTrue(SettingsSectionDefaults.defaultExpanded(SettingsSectionDefaults.SUPPORT_DEVELOPER))
        SettingsSectionDefaults.allSectionKeys
            .filter { it != SettingsSectionDefaults.SUPPORT_DEVELOPER }
            .forEach { key ->
                assertFalse("Expected $key to start collapsed", SettingsSectionDefaults.defaultExpanded(key))
            }
    }
}
