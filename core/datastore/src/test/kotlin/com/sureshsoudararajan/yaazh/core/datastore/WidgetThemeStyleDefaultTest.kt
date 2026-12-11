package com.sureshsoudararajan.yaazh.core.datastore

import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetThemeStyleDefaultTest {
    @Test
    fun `defaults unset widget theme style to Accent Tint (PRIMARY_TINT)`() {
        assertEquals(WidgetThemeStyle.PRIMARY_TINT, resolveWidgetThemeStyle(null))
        assertEquals(WidgetThemeStyle.PRIMARY_TINT, resolveWidgetThemeStyle(""))
        assertEquals(WidgetThemeStyle.PRIMARY_TINT, resolveWidgetThemeStyle("UNKNOWN_STYLE"))
        assertEquals("Accent Tint", resolveWidgetThemeStyle(null).displayName)
    }

    @Test
    fun `preserves previously chosen user widget theme style`() {
        assertEquals(WidgetThemeStyle.THEME_MATCH, resolveWidgetThemeStyle(WidgetThemeStyle.THEME_MATCH.name))
        assertEquals(WidgetThemeStyle.DARK_GLASS, resolveWidgetThemeStyle(WidgetThemeStyle.DARK_GLASS.name))
        assertEquals(WidgetThemeStyle.AMOLED_BLACK, resolveWidgetThemeStyle(WidgetThemeStyle.AMOLED_BLACK.name))
        assertEquals(WidgetThemeStyle.PRIMARY_TINT, resolveWidgetThemeStyle(WidgetThemeStyle.PRIMARY_TINT.name))
    }
}
