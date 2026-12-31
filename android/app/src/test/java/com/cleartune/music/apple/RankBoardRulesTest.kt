package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RankBoardRulesTest {
    private fun chart(id: String, title: String = "榜$id", category: Int, playCount: Long = 0L) = Chart(
        id = id,
        title = title,
        coverUrl = "",
        updateFrequency = "",
        description = "",
        playCount = playCount,
        category = category,
    )

    @Test
    fun sectionsUseOfficialOrderAndKeepEveryRealChart() {
        val charts = listOf(
            chart("1", category = 5),
            chart("2", category = 1),
            chart("3", category = 3),
            chart("4", category = 1),
            chart("5", category = 9),
            chart("6", category = 2),
            chart("7", category = 4),
        )

        val sections = RankBoardRules.sections(charts)

        assertEquals(listOf("星曜榜", "地区榜", "特色榜", "海外榜", "曲风榜", "更多榜单"), sections.map { it.title })
        assertEquals(listOf("2", "4"), sections.first().charts.map { it.id })
        assertEquals(listOf("5"), sections.last().charts.map { it.id })
        assertEquals(charts.map { it.id }.toSet(), sections.flatMap { it.charts }.map { it.id }.toSet())
        assertEquals(charts.size, sections.sumOf { it.charts.size })
    }

    @Test
    fun sectionsOmitEmptyGroupsAndHandleNoCharts() {
        assertTrue(RankBoardRules.sections(emptyList()).isEmpty())
        val onlyGenre = RankBoardRules.sections(listOf(chart("1", category = 5), chart("2", category = 5)))
        assertEquals(1, onlyGenre.size)
        assertEquals("曲风榜", onlyGenre.single().title)
        assertEquals(listOf("1", "2"), onlyGenre.single().charts.map { it.id })
    }

    @Test
    fun everyChartStaysExactlyOnceInItsOfficialGroup() {
        val charts = listOf(
            chart("1", category = 1),
            chart("2", category = 2),
            chart("3", category = 1),
            chart("4", category = 5),
            chart("5", category = 3),
            chart("6", category = 1),
            chart("7", category = 4),
        )
        val sections = RankBoardRules.sections(charts)
        val flat = sections.flatMap { it.charts }
        assertEquals(charts.size, flat.size)
        assertEquals(charts.map { it.id }.toSet(), flat.map { it.id }.toSet())
        assertEquals(listOf("1", "3", "6"), sections.first { it.title == "星曜榜" }.charts.map { it.id })
        assertEquals("海外榜", sections.first { it.category == 4 }.title)
    }

    @Test
    fun upstreamMetadataDefaultsAreEmptyForOlderFixtures() {
        val legacy = Chart("8888", "TOP500", "", "", "", 0L)
        assertEquals(0, legacy.category)
        assertEquals("", legacy.newBadge)
        assertTrue(legacy.previewSongs.isEmpty())
    }
}
