package com.cleartune.music.apple.embedded

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PopularPicksCardRulesTest {
    @Test
    fun acceptsOfficialCard3Rows() {
        assertTrue(PopularPicksCardRules.isOfficialCardBatch("3", listOf("0", "0", "0")))
    }

    @Test
    fun rejectsPersonalizedExpansionBranch() {
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("3", List(30) { "2" }))
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("3", listOf("0", "2")))
    }

    @Test
    fun rejectsWrongCardOrMissingMetadata() {
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("1", listOf("0")))
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("3", emptyList()))
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("3", listOf("")))
        assertFalse(PopularPicksCardRules.isOfficialCardBatch("", listOf("0")))
    }
}
