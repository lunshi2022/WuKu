package com.cleartune.music.apple

/**
 * Pure rules for the detail page's batch-selection favourite toggle.
 *
 * The selection action stays a toggle like the single-row heart: it adds when
 * the selected set is not entirely favorited, and removes when every selected
 * song is already favorited. Keeping the selection mode open lets a second tap
 * undo the batch without re-entering selection.
 */
internal data class SelectionFavoritePlan(
    val favorite: Boolean,
    val label: String,
)

internal fun selectionFavoritePlan(
    selectedCount: Int,
    allSelectedFavorite: Boolean,
): SelectionFavoritePlan {
    val shouldUnfavorite = selectedCount > 0 && allSelectedFavorite
    return SelectionFavoritePlan(
        favorite = !shouldUnfavorite,
        label = if (shouldUnfavorite) "取消收藏" else "收藏",
    )
}
