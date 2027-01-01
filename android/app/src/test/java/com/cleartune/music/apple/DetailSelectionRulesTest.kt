package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSelectionRulesTest {
    @Test
    fun emptySelectionOffersFavorite() {
        val plan = selectionFavoritePlan(selectedCount = 0, allSelectedFavorite = false)
        assertEquals("收藏", plan.label)
        assertTrue(plan.favorite)
    }

    @Test
    fun notAllFavoritedAddsFavorites() {
        val plan = selectionFavoritePlan(selectedCount = 3, allSelectedFavorite = false)
        assertEquals("收藏", plan.label)
        assertTrue(plan.favorite)
    }

    @Test
    fun allFavoritedOffersUnfavorite() {
        val plan = selectionFavoritePlan(selectedCount = 3, allSelectedFavorite = true)
        assertEquals("取消收藏", plan.label)
        assertFalse(plan.favorite)
    }
}
