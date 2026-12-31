package com.cleartune.music.apple

/** The two action keys 无酷 publishes to the system media notification. */
internal enum class PlaybackNotificationAction {
    PlayMode,
    Favorite,
}

/** Symbolic icon choices; mapped to Media3's built-in CommandButton icons in the service. */
internal enum class PlaybackNotificationButtonIcon {
    Order,
    Shuffle,
    RepeatAll,
    RepeatOne,
    FavoriteFilled,
    FavoriteOutline,
}

internal data class PlaybackNotificationButtonSpec(
    val action: PlaybackNotificationAction,
    val label: String,
    val icon: PlaybackNotificationButtonIcon,
)

/**
 * Builds the ordered notification button specs from real playback state.
 *
 * - No current item → no buttons.
 * - The play-mode button always mirrors the controller's live shuffle/repeat
 *   state and uses the same order as the in-app queue-mode control.
 * - The favorite button appears only while the UI bridge is alive, and its
 *   filled/outline icon and label follow the confirmed favorite list.
 */
internal fun playbackNotificationButtons(
    hasCurrentItem: Boolean,
    favoriteAvailable: Boolean,
    isFavorite: Boolean,
    mode: QueuePlaybackMode,
): List<PlaybackNotificationButtonSpec> {
    if (!hasCurrentItem) return emptyList()
    return buildList {
        add(
            PlaybackNotificationButtonSpec(
                action = PlaybackNotificationAction.PlayMode,
                label = "播放模式：${mode.label}",
                icon = when (mode) {
                    QueuePlaybackMode.ORDER -> PlaybackNotificationButtonIcon.Order
                    QueuePlaybackMode.LIST_REPEAT -> PlaybackNotificationButtonIcon.RepeatAll
                    QueuePlaybackMode.SINGLE_REPEAT -> PlaybackNotificationButtonIcon.RepeatOne
                    QueuePlaybackMode.SHUFFLE -> PlaybackNotificationButtonIcon.Shuffle
                },
            ),
        )
        if (favoriteAvailable) {
            add(
                PlaybackNotificationButtonSpec(
                    action = PlaybackNotificationAction.Favorite,
                    label = if (isFavorite) "取消喜爱" else "添加到喜爱的歌曲",
                    icon = if (isFavorite) {
                        PlaybackNotificationButtonIcon.FavoriteFilled
                    } else {
                        PlaybackNotificationButtonIcon.FavoriteOutline
                    },
                ),
            )
        }
    }
}
