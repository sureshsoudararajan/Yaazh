package com.sureshsoudararajan.yaazh.core.audio

import androidx.media3.common.Player
import com.sureshsoudararajan.yaazh.core.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipBoundsAndCommandsTest {
    @Test
    fun `single song disables both prev and next unless repeat all is enabled`() {
        val off = computeSkipBounds(
            queueSize = 1,
            logicalIndex = 0,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = false,
            hasNextInTimeline = false,
        )
        assertEquals(SkipBounds(canSkipPrevious = false, canSkipNext = false), off)

        val repeatOne = computeSkipBounds(
            queueSize = 1,
            logicalIndex = 0,
            repeatMode = RepeatMode.ONE,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = false,
            hasNextInTimeline = false,
        )
        assertEquals(SkipBounds(canSkipPrevious = false, canSkipNext = false), repeatOne)

        val repeatAll = computeSkipBounds(
            queueSize = 1,
            logicalIndex = 0,
            repeatMode = RepeatMode.ALL,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = true,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = true), repeatAll)
    }

    @Test
    fun `first and last songs disable boundary skips unless repeat all is on`() {
        val first = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 0,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = false,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = false, canSkipNext = true), first)

        val middle = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 2,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = true,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = true), middle)

        val last = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 4,
            repeatMode = RepeatMode.ONE,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = true,
            hasNextInTimeline = false,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = false), last)

        val lastRepeatAll = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 4,
            repeatMode = RepeatMode.ALL,
            shuffleEnabled = false,
            isWindowed = false,
            hasPreviousInTimeline = true,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = true), lastRepeatAll)
    }

    @Test
    fun `follows shuffle order for unwindowed queues`() {
        // Logical index is 2 (middle in unshuffled order), but first in shuffle order
        val shuffledFirst = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 2,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = true,
            isWindowed = false,
            hasPreviousInTimeline = false,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = false, canSkipNext = true), shuffledFirst)

        // Logical index is 0, but middle in shuffle order -> both enabled
        val shuffledMiddle = computeSkipBounds(
            queueSize = 5,
            logicalIndex = 0,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = true,
            isWindowed = false,
            hasPreviousInTimeline = true,
            hasNextInTimeline = true,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = true), shuffledMiddle)
    }

    @Test
    fun `windowed large queues use full queue bounds rather than trimmed exoplayer window`() {
        // At logical index 60 while window starts at 60 (timeline reports hasPreviousInTimeline = false)
        val atWindowLeftEdge = computeSkipBounds(
            queueSize = 250,
            logicalIndex = 60,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = false,
            isWindowed = true,
            hasPreviousInTimeline = false,
            hasNextInTimeline = true,
        )
        assertTrue(atWindowLeftEdge.canSkipPrevious)
        assertTrue(atWindowLeftEdge.canSkipNext)

        // At logical index 170 while window ends at 171 (timeline reports hasNextInTimeline = false)
        val atWindowRightEdge = computeSkipBounds(
            queueSize = 250,
            logicalIndex = 170,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = true,
            isWindowed = true,
            hasPreviousInTimeline = true,
            hasNextInTimeline = false,
        )
        assertTrue(atWindowRightEdge.canSkipPrevious)
        assertTrue(atWindowRightEdge.canSkipNext)

        // True ends of the 250-song full queue
        val fullQueueEnd = computeSkipBounds(
            queueSize = 250,
            logicalIndex = 249,
            repeatMode = RepeatMode.OFF,
            shuffleEnabled = true,
            isWindowed = true,
            hasPreviousInTimeline = true,
            hasNextInTimeline = false,
        )
        assertEquals(SkipBounds(canSkipPrevious = true, canSkipNext = false), fullQueueEnd)
    }

    @Test
    fun `filterSessionCommandIds adds and removes media notification prev and next commands`() {
        val base = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        )

        val firstSong = filterSessionCommandIds(base, canSkipPrevious = false, canSkipNext = true)
        assertFalse(firstSong.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(firstSong.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertTrue(firstSong.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(firstSong.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
        assertTrue(firstSong.contains(Player.COMMAND_PLAY_PAUSE))

        val singleSong = filterSessionCommandIds(base, canSkipPrevious = false, canSkipNext = false)
        assertFalse(singleSong.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertFalse(singleSong.contains(Player.COMMAND_SEEK_TO_NEXT))

        val restored = filterSessionCommandIds(singleSong, canSkipPrevious = true, canSkipNext = true)
        assertTrue(restored.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(restored.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
        assertTrue(restored.contains(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(restored.contains(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
    }

    @Test
    fun `repeat all on unwindowed queue delegates to player timeline to preserve shuffle order`() {
        assertEquals(
            SkipStep.PlayerTimeline,
            chooseNextStep(
                queueSize = 10,
                logicalIndex = 9,
                windowEndExclusive = 10,
                repeatMode = RepeatMode.ALL,
                isWindowed = false,
                hasNextInTimeline = true,
            ),
        )
        assertEquals(
            SkipStep.PlayerTimeline,
            choosePreviousStep(
                queueSize = 10,
                logicalIndex = 0,
                windowStartIndex = 0,
                repeatMode = RepeatMode.ALL,
                isWindowed = false,
                hasPreviousInTimeline = true,
            ),
        )
    }

    @Test
    fun `repeat all on windowed queue steps across window edges and wraps full queue`() {
        assertEquals(
            SkipStep.JumpLogical(59),
            choosePreviousStep(
                queueSize = 250,
                logicalIndex = 60,
                windowStartIndex = 60,
                repeatMode = RepeatMode.ALL,
                isWindowed = true,
                hasPreviousInTimeline = true,
            ),
        )
        assertEquals(
            SkipStep.JumpLogical(0),
            chooseNextStep(
                queueSize = 250,
                logicalIndex = 249,
                windowEndExclusive = 250,
                repeatMode = RepeatMode.ALL,
                isWindowed = true,
                hasNextInTimeline = true,
            ),
        )
    }

    @Test
    fun `SessionValueCache reuses built command snapshot across unchanged inputs`() {
        var buildCount = 0
        val cache = SessionValueCache<Set<Int>, Set<Int>> { base, canPrev, canNext ->
            buildCount++
            filterSessionCommandIds(base, canPrev, canNext)
        }
        val base1 = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT,
        )
        val base1Copy = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT,
        )

        val first = cache.resolve(base1, canSkipPrevious = false, canSkipNext = true)
        val second = cache.resolve(base1Copy, canSkipPrevious = false, canSkipNext = true)
        assertSame(first, second)
        assertEquals(1, buildCount)
        assertFalse(first.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
        assertTrue(first.contains(Player.COMMAND_SEEK_TO_NEXT))

        val changed = cache.resolve(base1, canSkipPrevious = true, canSkipNext = true)
        assertNotSame(first, changed)
        assertEquals(2, buildCount)
        assertTrue(changed.contains(Player.COMMAND_SEEK_TO_PREVIOUS))
    }
}
