package com.cleartune.music.apple

import com.cleartune.music.data.ApiException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Pure parsing tests for real P1 comment fields (synthetic JSON, no network). */
class CommentParsingTest {

    private fun parseRankedPage(row: JSONObject, count: Int = 1): SongCommentsPage =
        CommentParsing.parsePage(
            json = JSONObject()
                .put("status", 1)
                .put("count", count)
                .put("childrenid", "resource-1")
                .put("list", JSONArray().put(row)),
            replies = false,
            errorMessage = "invalid",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )

    @Test
    fun rankedRowKeepsOnlyHttpsKugouImagesAndRealMetadata() {
        val row = JSONObject()
            .put("id", 42)
            .put("user_name", "测试用户")
            .put("user_pic", "https://imge.kugou.com/avatar.jpg")
            .put("content", "好听")
            .put("addtime", "2022-05-03 06:21:00")
            .put("like", JSONObject().put("count", 12))
            .put("reply_num", 3)
            .put("location", "新疆")
            .put("vipinfo", JSONObject().put("vip_type", 6))
            .put("udetail", JSONObject().put("word_v3", "Lv.6 评论达人"))
            .put(
                "images",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("url", "https://cmtimgbssdl.cloud.kugou.com/a/b.jpg")
                            .put("width", 800)
                            .put("height", 1133),
                    )
                    .put(JSONObject().put("url", "http://webimg.bssdl.kugou.com/a/b.jpg"))
                    .put(JSONObject().put("url", "https://cdn.example.com/a.jpg"))
                    .put(
                        JSONObject()
                            .put("url", "https://ugcportraitbssdl.tx.kugou.com/c/d.jpg")
                            .put("width", 0)
                            .put("height", -3),
                    ),
            )
            .put(
                "replys",
                JSONArray()
                    .put(JSONObject().put("id", 100).put("user_name", "甲").put("content", "回复一"))
                    .put(
                        JSONObject()
                            .put("id", 101)
                            .put("user_name", "乙")
                            .put("content", "隐藏回复")
                            .put("is_hidden_cmt", 1),
                    )
                    .put(
                        JSONObject()
                            .put("id", 102)
                            .put("user_name", "丙")
                            .put("content", "回复二")
                            .put("puser", "测试用户"),
                    )
                    .put(JSONObject().put("id", 103).put("user_name", "丁").put("content", "回复三")),
            )

        val page = parseRankedPage(row)

        assertEquals(1, page.totalCount)
        assertEquals("resource-1", page.resourceId)
        val comment = page.comments.single()
        assertEquals(42, comment.id.toInt())
        assertEquals("测试用户", comment.authorName)
        assertEquals(12, comment.likeCount)
        assertEquals(3, comment.replyCount)
        assertEquals("新疆", comment.location)
        assertTrue(comment.vip)
        assertEquals("Lv.6 评论达人", comment.medal)
        assertEquals(2, comment.images.size)
        assertEquals("https://cmtimgbssdl.cloud.kugou.com/a/b.jpg", comment.images[0].url)
        assertEquals(800, comment.images[0].width)
        assertEquals(1133, comment.images[0].height)
        assertEquals("https://ugcportraitbssdl.tx.kugou.com/c/d.jpg", comment.images[1].url)
        assertEquals(0, comment.images[1].width)
        assertEquals(0, comment.images[1].height)
        assertEquals(2, comment.replyPreviews.size)
        assertEquals("100", comment.replyPreviews[0].id)
        assertEquals("甲", comment.replyPreviews[0].authorName)
        assertNull(comment.replyPreviews[0].replyToName)
        assertEquals("102", comment.replyPreviews[1].id)
        assertEquals("测试用户", comment.replyPreviews[1].replyToName)
    }

    @Test
    fun imageUrlGateRequiresHttpsKugouHostAndPath() {
        assertEquals(
            "https://cmtimgbssdl.cloud.kugou.com/0b/abc.jpg",
            safeCommentImageUrl(" https://cmtimgbssdl.cloud.kugou.com/0b/abc.jpg "),
        )
        assertEquals("https://kugou.com/a.jpg", safeCommentImageUrl("https://kugou.com/a.jpg"))
        assertEquals("https://CMT.kugou.com/a.jpg", safeCommentImageUrl("https://CMT.kugou.com/a.jpg"))
        assertNull(safeCommentImageUrl("http://webimg.bssdl.kugou.com/a.jpg"))
        assertNull(safeCommentImageUrl("https://cdn.example.com/a.jpg"))
        assertNull(safeCommentImageUrl("https://kugou.com.evil.example/a.jpg"))
        assertNull(safeCommentImageUrl("https://user@imge.kugou.com/a.jpg"))
        assertNull(safeCommentImageUrl("https://imge.kugou.com:8443/a.jpg"))
        assertNull(safeCommentImageUrl("https://imge.kugou.com/"))
        assertNull(safeCommentImageUrl("javascript:alert(1)"))
        assertNull(safeCommentImageUrl(""))
        assertNull(safeCommentImageUrl("https://imge.kugou.com/" + "a".repeat(512)))
    }

    @Test
    fun missingRewardFieldsStayEmptyAndUnsafeValuesAreDropped() {
        val row = JSONObject()
            .put("id", 7)
            .put("user_name", "用户")
            .put("content", "内容")
            .put("location", "https://example.com/not-a-place")
            .put("vipinfo", JSONObject().put("vip_type", 0))
            .put("udetail", JSONObject().put("word_v3", "undefined").put("medal_roll_word", "青铜I 发行官"))
            .put("replys", "")
            .put("images", "")

        val comment = parseRankedPage(row).comments.single()

        assertNull(comment.location)
        assertFalse(comment.vip)
        assertEquals("青铜I 发行官", comment.medal)
        assertTrue(comment.images.isEmpty())
        assertTrue(comment.replyPreviews.isEmpty())

        val minimal = parseRankedPage(
            JSONObject().put("id", 8).put("content", "仅正文"),
        ).comments.single()
        assertNull(minimal.location)
        assertFalse(minimal.vip)
        assertNull(minimal.medal)
        assertTrue(minimal.images.isEmpty())
        assertTrue(minimal.replyPreviews.isEmpty())
    }

    @Test
    fun hiddenRowsAndBlankIdentityAreSkipped() {
        val page = CommentParsing.parsePage(
            json = JSONObject()
                .put("count", 4)
                .put(
                    "list",
                    JSONArray()
                        .put(JSONObject().put("id", 1).put("content", "a").put("is_hidden_cmt", 1))
                        .put(JSONObject().put("id", 2).put("content", "b").put("is_publish", 0))
                        .put(JSONObject().put("id", 3).put("content", "c").put("status", -1))
                        .put(JSONObject().put("id", 4).put("content", "  "))
                        .put(JSONObject().put("content", "no id"))
                        .put(JSONObject().put("id", 5).put("content", "保留")),
                ),
            replies = false,
            errorMessage = "invalid",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
        // is_publish=0 appears on ordinary visible legacy/alternate-audio rows; keep them.
        assertEquals(listOf("2", "5"), page.comments.map { it.id })
    }

    @Test
    fun repliesModeUsesPuserAndDoesNotNestPreviews() {
        val replyRow = JSONObject()
            .put("id", 9)
            .put("user_name", "回复者")
            .put("content", "回复内容")
            .put("puser", "被回复者")
            .put("replys", JSONArray().put(JSONObject().put("id", 10).put("content", "nested")))
        val page = CommentParsing.parsePage(
            json = JSONObject().put("count", 1).put("list", JSONArray().put(replyRow)),
            replies = true,
            errorMessage = "invalid",
            errorCode = "REPLIES_INVALID_RESPONSE",
            resourceId = "resource-2",
        )
        val reply = page.comments.single()
        assertEquals("被回复者", reply.replyToName)
        assertTrue(reply.replyPreviews.isEmpty())
        assertEquals("resource-2", page.resourceId)
    }

    @Test
    fun metaParsesClassifyAndHotWordsFromRootOrData() {
        val root = JSONObject()
            .put("count", 927)
            .put(
                "classify_list",
                JSONArray()
                    .put(JSONObject().put("id", 12).put("label", "有图").put("cnt", 19))
                    .put(JSONObject().put("id", 12).put("label", "重复").put("cnt", 1))
                    .put(JSONObject().put("id", 13).put("label", " ").put("cnt", 2)),
            )
            .put(
                "hot_word_list",
                JSONArray()
                    .put(JSONObject().put("content", "这首歌").put("count", 57))
                    .put(JSONObject().put("content", "这首歌").put("count", 1))
                    .put(JSONObject().put("content", "心疼").put("count", 22)),
            )
            .put("song_score", JSONObject().put("is_show", 0).put("song_score", 0))

        val meta = CommentParsing.parseMeta(root)

        assertEquals(927, meta.totalCount)
        assertEquals(1, meta.classifies.size)
        assertEquals("12", meta.classifies[0].id)
        assertEquals("有图", meta.classifies[0].label)
        assertEquals(19, meta.classifies[0].count)
        assertEquals(2, meta.hotWords.size)
        assertEquals("这首歌", meta.hotWords[0].content)
        assertEquals(57, meta.hotWords[0].count)

        val wrapped = JSONObject().put(
            "data",
            JSONObject()
                .put("count", 1)
                .put("classify_list", JSONArray().put(JSONObject().put("id", 1).put("label", "有图").put("cnt", 1)))
                .put("hot_word_list", JSONArray().put(JSONObject().put("content", "热词").put("count", 2))),
        )
        val wrappedMeta = CommentParsing.parseMeta(wrapped)
        assertEquals(1, wrappedMeta.totalCount)
        assertEquals("热词", wrappedMeta.hotWords.single().content)
    }

    @Test
    fun emptyHotWordPageWithoutListIsARealEmptyPage() {
        val page = CommentParsing.parsePage(
            json = JSONObject().put("status", 1).put("err_code", 0).put("count", 0),
            replies = false,
            errorMessage = "invalid",
            errorCode = "COMMENTS_INVALID_RESPONSE",
        )
        assertTrue(page.comments.isEmpty())
        assertEquals(0, page.totalCount)

        val malformed = JSONObject().put("status", 1).put("count", 5)
        try {
            CommentParsing.parsePage(malformed, false, "invalid", "COMMENTS_INVALID_RESPONSE")
            fail("missing list with non-zero count must be rejected")
        } catch (error: ApiException) {
            assertEquals("COMMENTS_INVALID_RESPONSE", error.code)
        }
    }
}
