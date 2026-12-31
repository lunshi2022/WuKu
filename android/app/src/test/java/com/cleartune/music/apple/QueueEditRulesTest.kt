package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueEditRulesTest {
    @Test
    fun movingRowsKeepsTheSameSongCurrent() {
        // Moving the current row itself follows it to its new index.
        assertEquals(1, queueIndexAfterMove(currentIndex = 2, fromIndex = 2, toIndex = 1))
        assertEquals(3, queueIndexAfterMove(currentIndex = 1, fromIndex = 1, toIndex = 3))
        // Moving an earlier row below the current one shifts current up by one.
        assertEquals(1, queueIndexAfterMove(currentIndex = 2, fromIndex = 0, toIndex = 2))
        // Moving a later row above the current one shifts current down by one.
        assertEquals(3, queueIndexAfterMove(currentIndex = 2, fromIndex = 4, toIndex = 1))
        // Unrelated moves keep the current index.
        assertEquals(2, queueIndexAfterMove(currentIndex = 2, fromIndex = 4, toIndex = 5))
    }

    @Test
    fun removingRowsKeepsOrAdvancesTheCurrentIndex() {
        // Removing an earlier item shifts current down by one.
        assertEquals(1, queueIndexAfterRemove(currentIndex = 2, removedIndex = 0, newSize = 4))
        // Removing the current middle item advances to the next item at the same index.
        assertEquals(2, queueIndexAfterRemove(currentIndex = 2, removedIndex = 2, newSize = 4))
        // Removing the current last item falls back to the new last item.
        assertEquals(3, queueIndexAfterRemove(currentIndex = 4, removedIndex = 4, newSize = 4))
        // Removing a later item keeps the current index.
        assertEquals(1, queueIndexAfterRemove(currentIndex = 1, removedIndex = 3, newSize = 4))
        // Removing the only item clears the queue.
        assertEquals(-1, queueIndexAfterRemove(currentIndex = 0, removedIndex = 0, newSize = 0))
    }
}
