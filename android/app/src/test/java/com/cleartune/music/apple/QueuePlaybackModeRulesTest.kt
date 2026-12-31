package com.cleartune.music.apple

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueuePlaybackModeRulesTest {
    @Test
    fun singleButtonCyclesThroughEveryModeAndWrapsAround() {
        val visited = generateSequence(QueuePlaybackMode.ORDER) { it.next() }
            .take(QueuePlaybackMode.entries.size + 1)
            .toList()
        assertEquals(
            listOf(
                QueuePlaybackMode.ORDER,
                QueuePlaybackMode.LIST_REPEAT,
                QueuePlaybackMode.SINGLE_REPEAT,
                QueuePlaybackMode.SHUFFLE,
                QueuePlaybackMode.ORDER,
            ),
            visited,
        )
    }

    @Test
    fun mapsMedia3StatesToTheNearestMode() {
        assertEquals(QueuePlaybackMode.ORDER, queuePlaybackMode(shuffle = false, repeatMode = Player.REPEAT_MODE_OFF))
        assertEquals(QueuePlaybackMode.LIST_REPEAT, queuePlaybackMode(shuffle = false, repeatMode = Player.REPEAT_MODE_ALL))
        assertEquals(QueuePlaybackMode.SINGLE_REPEAT, queuePlaybackMode(shuffle = false, repeatMode = Player.REPEAT_MODE_ONE))
        assertEquals(QueuePlaybackMode.SHUFFLE, queuePlaybackMode(shuffle = true, repeatMode = Player.REPEAT_MODE_ALL))
        // Any live shuffle state is shown as random rather than inventing a mixed entry.
        assertEquals(QueuePlaybackMode.SHUFFLE, queuePlaybackMode(shuffle = true, repeatMode = Player.REPEAT_MODE_OFF))
        assertEquals(QueuePlaybackMode.SHUFFLE, queuePlaybackMode(shuffle = true, repeatMode = Player.REPEAT_MODE_ONE))
    }

    @Test
    fun modesApplyDistinctRealControllerStates() {
        val states = QueuePlaybackMode.entries.map { it.shuffle to it.repeatMode }
        assertEquals(states.size, states.toSet().size)
        assertEquals(QueuePlaybackMode.entries.size, QueuePlaybackMode.entries.map { it.label }.toSet().size)
        QueuePlaybackMode.entries.forEach { mode ->
            assertEquals(mode, queuePlaybackMode(mode.shuffle, mode.repeatMode))
        }
    }

    @Test
    fun shuffleKeepsTheQueueLoopingAndOrderIsPlainSequential() {
        assertTrue(QueuePlaybackMode.SHUFFLE.shuffle)
        assertEquals(Player.REPEAT_MODE_ALL, QueuePlaybackMode.SHUFFLE.repeatMode)
        assertFalse(QueuePlaybackMode.ORDER.shuffle)
        assertEquals(Player.REPEAT_MODE_OFF, QueuePlaybackMode.ORDER.repeatMode)
        assertFalse(QueuePlaybackMode.LIST_REPEAT.shuffle)
        assertFalse(QueuePlaybackMode.SINGLE_REPEAT.shuffle)
        assertEquals(Player.REPEAT_MODE_ONE, QueuePlaybackMode.SINGLE_REPEAT.repeatMode)
    }
}
