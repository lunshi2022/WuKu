package com.cleartune.music.apple

import androidx.compose.ui.graphics.Color
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Minimal AppleColors stand-in: buildFluidColors uses Android HSV, unavailable in JVM tests. */
private fun testColors(
    dark: Boolean,
    washTop: Color,
    washMid: Color,
    washBottom: Color,
): AppleColors {
    val neutral = if (dark) Color(0xFF141414) else Color(0xFFF7F7F7)
    return AppleColors(
        dark = dark,
        background = neutral,
        backgroundElevated = neutral,
        surface = neutral,
        surface2 = neutral,
        surface3 = neutral,
        dock = neutral,
        textPrimary = neutral,
        textSecondary = neutral,
        textTertiary = neutral,
        accent = Color(0xFF6EA8FF),
        accentSecondary = neutral,
        divider = Color.White.copy(alpha = 0.10f),
        success = neutral,
        gold = neutral,
        warningSurface = neutral,
        warningText = neutral,
        washTop = washTop,
        washMid = washMid,
        washBottom = washBottom,
    )
}

class CommentRulesTest {
    @Test
    fun commentSheetFollowsCoverHueAndGlassPreference() {
        val cool = testColors(
            dark = true,
            washTop = Color(0xFF2B3340),
            washMid = Color(0xFF1C222D),
            washBottom = Color(0xFF10141B),
        )
        val coolGlass = commentSheetSurface(cool, glassEnabled = true)
        val coolSolid = commentSheetSurface(cool, glassEnabled = false)

        // No fixed warm-brown paint: the glass surface carries the cool cover hue.
        assertTrue(coolGlass.page.blue > coolGlass.page.red)
        assertTrue(coolGlass.top.red > coolGlass.bottom.red)
        // Always opaque so player lyrics/controls never ghost through the list.
        assertEquals(1f, coolGlass.top.alpha, 0.0001f)
        assertEquals(1f, coolGlass.page.alpha, 0.0001f)
        assertEquals(1f, coolGlass.bottom.alpha, 0.0001f)
        // Glass fallback is neutral dark ink, not old warm-brown paper.
        assertEquals(coolSolid.page.red, coolSolid.page.blue, 0.03f)
        assertTrue(coolSolid.page.red < 0.2f && coolSolid.page.blue < 0.2f)

        val warm = testColors(
            dark = true,
            washTop = Color(0xFF40302B),
            washMid = Color(0xFF2B201D),
            washBottom = Color(0xFF1B1210),
        )
        val warmGlass = commentSheetSurface(warm, glassEnabled = true)
        assertTrue(warmGlass.page.red > warmGlass.page.blue)
        assertEquals(1f, warmGlass.page.alpha, 0.0001f)

        val light = testColors(
            dark = false,
            washTop = Color(0xFFC8D9FF),
            washMid = Color(0xFFE0E8FA),
            washBottom = Color(0xFFEEF2FC),
        )
        val lightGlass = commentSheetSurface(light, glassEnabled = true)
        val lightSolid = commentSheetSurface(light, glassEnabled = false)
        assertEquals(1f, lightGlass.page.alpha, 0.0001f)
        assertTrue(lightGlass.page.red > 0.8f && lightGlass.page.blue > 0.8f)
        assertTrue(lightSolid.page.red > 0.9f && lightSolid.page.blue > 0.9f)
    }

    @Test
    fun countsUseCompactChineseUnitsOnlyAboveTenThousand() {
        assertEquals("0", formatCommentCount(0))
        assertEquals("999", formatCommentCount(999))
        assertEquals("3624", formatCommentCount(3624))
        assertEquals("1.0万", formatCommentCount(10_000))
        assertEquals("1.2万", formatCommentCount(12_345))
        assertEquals("1.0亿", formatCommentCount(100_000_000))
    }

    @Test
    fun headerCountsStayHiddenUntilOfficialTotalsAreReliable() {
        assertEquals(42, commentHeaderCount(totalCount = 42, loaded = true, error = null, available = true))
        assertNull(commentHeaderCount(totalCount = null, loaded = true, error = null, available = true))
        assertNull(commentHeaderCount(totalCount = 42, loaded = false, error = null, available = true))
        assertNull(commentHeaderCount(totalCount = 42, loaded = true, error = "fail", available = true))
        assertNull(commentHeaderCount(totalCount = 42, loaded = true, error = null, available = false))

        assertEquals("3624 条", commentCountBadge(3624))
        assertNull(commentCountBadge(null))

        // The parent's real reply count wins; a partial replies page never
        // invents a total from the rows already loaded.
        assertEquals(13, replyHeaderCount(13, repliesLoaded = false, repliesError = null, repliesTotal = null))
        assertEquals(
            4,
            replyHeaderCount(parentReplyCount = 0, repliesLoaded = true, repliesError = null, repliesTotal = 4),
        )
        assertNull(replyHeaderCount(parentReplyCount = 0, repliesLoaded = false, repliesError = null, repliesTotal = 4))
        assertNull(replyHeaderCount(parentReplyCount = 0, repliesLoaded = true, repliesError = "fail", repliesTotal = 4))
    }

    @Test
    fun timesKeepRawIsoPrefixAndNormalizeUnixSecondsOrMillis() {
        assertEquals("", formatCommentTime("  "))
        assertEquals("2019-05-14 19:17", formatCommentTime("2019-05-14 19:17:00"))
        val seconds = 1_560_000_000L
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        val expected = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).format(formatter)
        assertEquals(expected, formatCommentTime(seconds.toString()))
        assertEquals(expected, formatCommentTime((seconds * 1000L).toString()))
    }

    @Test
    fun listTimesUseRelativeRecentTextAndCompactDates() {
        val zone = java.time.ZoneOffset.UTC
        val now = Instant.parse("2026-12-28T10:00:00Z").toEpochMilli()
        assertEquals("", formatCommentListTime(" ", now, zone))
        assertEquals("刚刚", formatCommentListTime("2026-12-28 09:59:30", now, zone))
        assertEquals("15分钟前", formatCommentListTime("2026-12-28 09:45:00", now, zone))
        assertEquals("3小时前", formatCommentListTime("2026-12-28 07:00:00", now, zone))
        assertEquals("昨天", formatCommentListTime("2026-12-27 08:00:00", now, zone))
        assertEquals("3月5日", formatCommentListTime("2026-03-05 12:00:00", now, zone))
        assertEquals("2023-07-07", formatCommentListTime("2023-07-07 22:37:00", now, zone))
        // Unix seconds and milliseconds keep the same compact result.
        val epoch = Instant.parse("2026-12-28T09:45:00Z")
        assertEquals("15分钟前", formatCommentListTime(epoch.epochSecond.toString(), now, zone))
        assertEquals("15分钟前", formatCommentListTime((epoch.toEpochMilli()).toString(), now, zone))
        // Unparseable text falls back to the raw prefix instead of inventing a time.
        assertEquals("not a date", formatCommentListTime("not a date", now, zone))
    }

    @Test
    fun initialsFallBackToTheWarmDefaultForBlankNames() {
        assertEquals("康", commentInitial(" 康哥 "))
        assertEquals("音", commentInitial("   "))
    }

    @Test
    fun replyContextAndMetadataOnlyAppearWhenReal() {
        assertEquals("沙话 · 阿悄", commentSongSubtitle("沙话", "阿悄"))
        assertEquals("沙话", commentSongSubtitle("沙话", "  "))
        assertEquals("", commentSongSubtitle(" ", ""))

        assertNull(commentReplyTarget(null))
        assertNull(commentReplyTarget("  "))
        assertEquals("回复 @小明", commentReplyTarget(" 小明 "))

        assertNull(commentLikeLabel(0))
        assertEquals("赞 74", commentLikeLabel(74))
        assertEquals("赞 1.2万", commentLikeLabel(12_345))

        assertNull(commentReplyActionLabel(0))
        assertEquals("回复 13", commentReplyActionLabel(13))
        assertEquals("回复 1.2万", commentReplyActionLabel(12_345))
    }

    @Test
    fun richCommentPresentationOnlyUsesRealFields() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-12-28T10:00:00Z").toEpochMilli()
        // Meta line joins real compact time and real location; missing either stays compact.
        assertEquals("15分钟前 · 新疆", commentMetaLine("2026-12-28 09:45:00", "新疆", now, zone))
        assertEquals("15分钟前", commentMetaLine("2026-12-28 09:45:00", "  ", now, zone))
        assertEquals("新疆", commentMetaLine("", "新疆", now, zone))
        assertEquals("", commentMetaLine("", null, now, zone))

        assertEquals("有图 19", commentChipLabel("有图", 19))
        assertEquals("有图", commentChipLabel("有图", 0))
        assertEquals("", commentChipLabel("  ", 19))
        assertEquals("#这首歌 57", commentHotWordChipLabel("这首歌", 57))
        assertEquals("#这首歌", commentHotWordChipLabel("#这首歌", 0))

        val parent = "原评论者"
        assertEquals(
            "回复者 回复 @原评论者：回复正文",
            commentReplyPreviewLine(parent, CommentReplyPreviewUi("1", "回复者", "回复正文", null)),
        )
        assertEquals(
            "回复者 回复 @被回复者：回复正文",
            commentReplyPreviewLine(parent, CommentReplyPreviewUi("2", "回复者", " 回复正文 ", " 被回复者 ")),
        )
        assertEquals(
            "酷狗用户 回复 @原评论者：正文",
            commentReplyPreviewLine(parent, CommentReplyPreviewUi("3", " ", "正文", null)),
        )

        assertEquals(1, commentImageColumns(0))
        assertEquals(1, commentImageColumns(1))
        assertEquals(2, commentImageColumns(2))
        assertEquals(3, commentImageColumns(3))
        assertEquals(3, commentImageColumns(6))
        assertEquals(1f, commentImageAspectRatio(0, 100), 0.0001f)
        assertEquals(0.8f, commentImageAspectRatio(500, 1000), 0.0001f)
        assertEquals(1.6f, commentImageAspectRatio(2000, 500), 0.0001f)
        assertEquals(1.2f, commentImageAspectRatio(1200, 1000), 0.0001f)

        assertEquals("这首歌还没有评论内容。", commentEmptyMessage(CommentFilter.All))
        assertEquals("「有图」下暂时没有评论。", commentEmptyMessage(CommentFilter.Classify("12", "有图")))
        assertEquals("热词「这首歌」下暂时没有评论。", commentEmptyMessage(CommentFilter.HotWord("这首歌")))
        // Keep the time-zone helper referenced so the test remains explicit about UTC inputs.
        assertEquals("15分钟前", formatCommentListTime("2026-12-28 09:45:00", now, zone))
    }

    @Test
    fun panelDragFollowsDownwardTravelAndDismissesOnPullOrFlick() {
        assertEquals(0f, commentPanelDragOffset(0f, -40f))
        assertEquals(0f, commentPanelDragOffset(30f, -80f))
        assertEquals(70f, commentPanelDragOffset(30f, 40f))
        assertEquals(50f, commentPanelDragOffset(-10f, 50f))

        // Deliberate pull past the distance limit.
        assertTrue(shouldDismissCommentPanel(120f, 96f, 0f, 900f, 24f))
        assertFalse(shouldDismissCommentPanel(90f, 96f, 0f, 900f, 24f))
        // Fast downward flick that already travelled a little.
        assertTrue(shouldDismissCommentPanel(30f, 96f, 1000f, 900f, 24f))
        assertFalse(shouldDismissCommentPanel(20f, 96f, 1000f, 900f, 24f))
        // Upward velocity or negative distance never dismisses on its own.
        assertFalse(shouldDismissCommentPanel(80f, 96f, -2000f, 900f, 24f))
        assertFalse(shouldDismissCommentPanel(-10f, 96f, 5000f, 900f, 24f))
    }
}
