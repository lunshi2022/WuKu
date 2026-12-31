package com.cleartune.music.apple

/** Index of the same currently playing song after moving one queue row. */
internal fun queueIndexAfterMove(currentIndex: Int, fromIndex: Int, toIndex: Int): Int = when {
    currentIndex < 0 -> currentIndex
    currentIndex == fromIndex -> toIndex
    fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
    fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
    else -> currentIndex
}

/** Index of the current item after removing one queue row from the real player. */
internal fun queueIndexAfterRemove(currentIndex: Int, removedIndex: Int, newSize: Int): Int = when {
    newSize <= 0 -> -1
    currentIndex < 0 -> currentIndex
    removedIndex < currentIndex -> currentIndex - 1
    removedIndex == currentIndex -> removedIndex.coerceAtMost(newSize - 1)
    else -> currentIndex
}
