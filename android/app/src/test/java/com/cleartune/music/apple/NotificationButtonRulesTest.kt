package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationButtonRulesTest {
    @Test
    fun noCurrentItemPublishesNoButtons() {
        assertTrue(
            playbackNotificationButtons(
                hasCurrentItem = false,
                favoriteAvailable = true,
                isFavorite = true,
                mode = QueuePlaybackMode.LIST_REPEAT,
            ).isEmpty(),
        )
    }

    @Test
    fun playModeButtonFollowsEveryLiveMode() {
        val expected = mapOf(
            QueuePlaybackMode.ORDER to PlaybackNotificationButtonIcon.Order,
            QueuePlaybackMode.LIST_REPEAT to PlaybackNotificationButtonIcon.RepeatAll,
            QueuePlaybackMode.SINGLE_REPEAT to PlaybackNotificationButtonIcon.RepeatOne,
            QueuePlaybackMode.SHUFFLE to PlaybackNotificationButtonIcon.Shuffle,
        )
        expected.forEach { (mode, icon) ->
            val button = playbackNotificationButtons(
                hasCurrentItem = true,
                favoriteAvailable = false,
                isFavorite = false,
                mode = mode,
            ).single()
            assertEquals(PlaybackNotificationAction.PlayMode, button.action)
            assertEquals(icon, button.icon)
            assertTrue(button.label.contains(mode.label))
        }
    }

    @Test
    fun favoriteButtonReflectsConfirmedState() {
        val notFavorite = playbackNotificationButtons(
            hasCurrentItem = true,
            favoriteAvailable = true,
            isFavorite = false,
            mode = QueuePlaybackMode.ORDER,
        )
        assertEquals(
            listOf(PlaybackNotificationAction.PlayMode, PlaybackNotificationAction.Favorite),
            notFavorite.map { it.action },
        )
        assertEquals(PlaybackNotificationButtonIcon.FavoriteOutline, notFavorite.last().icon)
        assertEquals("添加到喜爱的歌曲", notFavorite.last().label)

        val favorite = playbackNotificationButtons(
            hasCurrentItem = true,
            favoriteAvailable = true,
            isFavorite = true,
            mode = QueuePlaybackMode.ORDER,
        )
        assertEquals(PlaybackNotificationButtonIcon.FavoriteFilled, favorite.last().icon)
        assertEquals("取消喜爱", favorite.last().label)
    }

    @Test
    fun favoriteButtonIsHiddenWithoutTheUiBridge() {
        val buttons = playbackNotificationButtons(
            hasCurrentItem = true,
            favoriteAvailable = false,
            isFavorite = true,
            mode = QueuePlaybackMode.SHUFFLE,
        )
        assertEquals(listOf(PlaybackNotificationAction.PlayMode), buttons.map { it.action })
    }
}
