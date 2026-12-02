package com.sureshsoudararajan.yaazh.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultEqualizerPresetsTest {
    @Test
    fun `contains all 14 required built-in presets`() {
        assertEquals(14, DefaultEqualizerPresets.builtInPresets.size)
        val names = DefaultEqualizerPresets.builtInPresets.map { it.name }.toSet()
        assertEquals(
            setOf(
                "Normal", "Flat", "Classical", "Dance", "Electronic",
                "Hip-Hop", "Jazz", "Pop", "Rock", "Acoustic",
                "Vocal", "Bass Boost", "Treble Boost", "Custom",
            ),
            names,
        )
    }

    @Test
    fun `resampleBands scales 5-band preset to 10-band cleanly`() {
        val rock = DefaultEqualizerPresets.builtInPresets.first { it.name == "Rock" }.bandLevelsMb
        val tenBand = DefaultEqualizerPresets.resampleBands(rock, 10)
        assertEquals(10, tenBand.size)
        assertEquals(rock.first(), tenBand.first())
        assertEquals(rock.last(), tenBand.last())
    }
}
