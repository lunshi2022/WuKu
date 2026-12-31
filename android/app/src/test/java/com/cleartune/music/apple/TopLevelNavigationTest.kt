package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Test

class TopLevelNavigationTest {
    @Test
    fun dockHasOnlyTheFourRemainingTabs() {
        assertEquals(
            listOf("主页", "榜单", "资料库", "搜索"),
            AppleTab.entries.map { it.label },
        )
    }
}
