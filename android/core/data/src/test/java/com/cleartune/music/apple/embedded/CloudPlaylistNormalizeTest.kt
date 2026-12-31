package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Local field mapping for account playlist rows from `/v4/get_list_all_file_v3`.
 * Shape only: `name` is the collected audio file name, `singerinfo[]` carries
 * display names (possibly empty for delisted rows), `timelen` is milliseconds.
 */
class CloudPlaylistNormalizeTest {
    private fun cloudRow(
        name: String,
        timelen: Int,
        singers: List<String>,
        album: String = "专辑",
        hash: String = "0123456789abcdef0123456789abcdef",
    ): JSONObject = JSONObject()
        .put("name", name)
        .put("timelen", timelen)
        .put("hash", hash)
        .put("album_id", "42")
        .put("mixsongid", 987654321L)
        .put("audio_id", 0)
        .put("cover", "http://imge.kugou.com/stdmusic/{size}/cover.jpg")
        .put("albuminfo", JSONObject().put("name", album).put("id", 42))
        .put("singerinfo", JSONArray().apply { singers.forEach { put(JSONObject().put("name", it)) } })

    private fun song(name: String, timelen: Int, singers: List<String>): JSONObject =
        KugouNormalize.normalizeSong(cloudRow(name, timelen, singers))

    @Test
    fun plainFileNameLosesExtensionAndKeepsRealSingerDurationCover() {
        val song = song("南方的灯照不亮北方的夜.mp3", 222000, listOf("冷漠"))

        assertEquals("南方的灯照不亮北方的夜", song.getString("title"))
        assertEquals("冷漠", song.getString("artist"))
        assertEquals("专辑", song.getString("album"))
        assertEquals(222000L, song.getLong("durationMs"))
        assertEquals("987654321", song.getString("audioId"))
        assertEquals("42", song.getString("albumId"))
        assertEquals("0123456789ABCDEF0123456789ABCDEF", song.getString("hash"))
        assertEquals("https://imge.kugou.com/stdmusic/400/cover.jpg", song.getString("coverUrl"))
    }

    @Test
    fun artistPrefixFromFileIsDroppedWhenSingerListNamesThoseArtists() {
        val song = song("Vk、游九州音乐企划 - 望洞庭.mp3", 221000, listOf("Vk", "游九州音乐企划"))

        assertEquals("望洞庭", song.getString("title"))
        assertEquals("Vk / 游九州音乐企划", song.getString("artist"))
        assertEquals(221000L, song.getLong("durationMs"))
    }

    @Test
    fun emptySingerNameFallsBackToFileNamePrefix() {
        val song = song("炫迈妹 - 带走我的心啊.mp3", 203000, listOf(""))

        assertEquals("带走我的心啊", song.getString("title"))
        assertEquals("炫迈妹", song.getString("artist"))
    }

    @Test
    fun multipleArtistsWrittenWithIdeographicCommaStillMatchSlashJoin() {
        val song = song("杨优秀、魏佳艺 - 别输了年轻的心.mp3", 235000, listOf("杨优秀", "魏佳艺"))

        assertEquals("别输了年轻的心", song.getString("title"))
        assertEquals("杨优秀 / 魏佳艺", song.getString("artist"))
    }

    @Test
    fun titleWithSpacedDashIsNotTruncatedWhenItDoesNotNameTheSinger() {
        val song = song("Love - Story.mp3", 180000, listOf("某歌手"))

        assertEquals("Love - Story", song.getString("title"))
        assertEquals("某歌手", song.getString("artist"))
    }

    @Test
    fun zeroUpstreamDurationStaysUnknown() {
        val song = song("明明我们才是最相爱的人.mp3", 0, listOf("贝拉"))

        assertEquals("明明我们才是最相爱的人", song.getString("title"))
        assertEquals("贝拉", song.getString("artist"))
        assertEquals(0L, song.getLong("durationMs"))
    }

    @Test
    fun uppercaseExtensionIsRemoved() {
        val song = song("Counting the Days.MP3", 431000, listOf("Oliver Scheffner"))

        assertEquals("Counting the Days", song.getString("title"))
        assertEquals("Oliver Scheffner", song.getString("artist"))
    }

    @Test
    fun ordinaryDisplayTitlesAreLeftAlone() {
        val raw = JSONObject()
            .put("songname", "A - B")
            .put("author_name", "C")
            .put("timelength", 200000)
        val song = KugouNormalize.normalizeSong(raw)

        assertEquals("A - B", song.getString("title"))
        assertEquals("C", song.getString("artist"))
    }
}
