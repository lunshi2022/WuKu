package com.cleartune.music.apple

/** One titled group of official ranks on the unified 榜单 rank page. */
data class RankBoardSection(
    val category: Int,
    val title: String,
    val charts: List<Chart>,
)

/**
 * Pure presentation rules for the KuGou-style rank page. Everything here is
 * derived from the charts that the live upstream feed actually returned:
 * no placeholder chart, count or badge is ever invented, and no chart is
 * featured, duplicated or hidden — every board is an equal peer.
 */
object RankBoardRules {
    /**
     * Upstream `classify` groups, in the order KuGou's own list presents them:
     * 1 星曜/hot, 2 region, 3 feature, 4 overseas/international, 5 genre.
     * The API only exposes the numeric `classify`; classify=4 contains
     * Billboard, UK Singles, Melon, Oricon, SS, Beatport and minority-language
     * charts, so it is labelled 海外榜 (not 「公信榜」 from 日本公信榜).
     */
    private val categoryTitles = linkedMapOf(
        1 to "星曜榜",
        2 to "地区榜",
        3 to "特色榜",
        4 to "海外榜",
        5 to "曲风榜",
    )

    /**
     * Partitions charts without dropping unknown categories; within each
     * section the upstream order is preserved. Unknown categories go under a
     * neutral title instead of being forced into an unrelated section.
     */
    fun sections(charts: List<Chart>): List<RankBoardSection> {
        if (charts.isEmpty()) return emptyList()
        val grouped = charts.groupBy { it.category }
        val result = mutableListOf<RankBoardSection>()
        categoryTitles.forEach { (category, title) ->
            grouped[category]?.takeIf { it.isNotEmpty() }?.let { rows ->
                result += RankBoardSection(category, title, rows)
            }
        }
        val unknown = charts.filter { it.category !in categoryTitles.keys }
        if (unknown.isNotEmpty()) result += RankBoardSection(0, "更多榜单", unknown)
        return result
    }
}
