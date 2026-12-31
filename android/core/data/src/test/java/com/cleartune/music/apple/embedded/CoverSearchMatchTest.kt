package com.cleartune.music.apple.embedded

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Strict matching rules for filling a missing cover from official song search results. */
class CoverSearchMatchTest {
    private fun row(
        name: String,
        author: String,
        duration: Long,
        cover: String = "http://imge.kugou.com/stdmusic/{size}/20241118/cover.jpg",
    ): JSONObject = JSONObject()
        .put("songname", name)
        .put("author_name", author)
        .put("timelength", duration)
        .put("sizable_cover", cover)
        .put("hash", "0123456789ABCDEF0123456789ABCDEF")

    @Test
    fun exactTitleArtistAndDurationPicksRealCover() {
        val rows = listOf(
            row("相见恨晚 (Live)", "彭佳慧", 270000),
            row("相见恨晚", "彭佳慧", 254000),
        )

        val cover = KugouNormalize.matchSearchCover("相见恨晚", "彭佳慧", 255000L, rows)

        assertEquals("https://imge.kugou.com/stdmusic/400/20241118/cover.jpg", cover)
    }

    @Test
    fun differentVersionOrArtistOrDurationIsRejected() {
        val rows = listOf(
            row("相见恨晚 (DJ版)", "彭佳慧", 255000),
            row("相见恨晚", "半吨兄弟", 255000),
            row("相见恨晚", "彭佳慧", 285000),
        )

        assertEquals("", KugouNormalize.matchSearchCover("相见恨晚", "彭佳慧", 255000L, rows))
    }

    @Test
    fun multiArtistTokenMatchAcceptsSharedArtist() {
        val rows = listOf(row("望洞庭", "Vk / 游九州音乐企划", 221000))

        assertEquals(
            "https://imge.kugou.com/stdmusic/400/20241118/cover.jpg",
            KugouNormalize.matchSearchCover("望洞庭", "Vk、游九州音乐企划", 221000L, rows),
        )
    }

    @Test
    fun unknownTargetDurationStillRequiresExactTitleAndArtist() {
        val rows = listOf(row("无时长", "某歌手", 180000))

        assertEquals(
            "https://imge.kugou.com/stdmusic/400/20241118/cover.jpg",
            KugouNormalize.matchSearchCover("无时长", "某歌手", 0L, rows),
        )
    }
}
