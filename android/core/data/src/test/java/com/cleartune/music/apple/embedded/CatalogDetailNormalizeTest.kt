package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shapes captured from the public catalogue endpoints used by the artist and
 * album detail pages. These tests cover local field mapping only, not whether
 * the upstream service answers.
 */
class CatalogDetailNormalizeTest {
    @Test
    fun artistAudioRowKeepsRealTrackIdentityAndUnionCover() {
        val raw = JSONObject()
            .put("album_audio_id", 32246707)
            .put("album_id", 983011)
            .put("audio_id", 184517)
            .put("audio_name", "她说")
            .put("author_name", "林俊杰")
            .put("album_name", "她说 概念自选辑")
            .put("hash", "11226b371f8ae0d01e4b4ffd6bb44264")
            .put("timelength", 258114)
            .put("trans_param", JSONObject().put("union_cover", "http://imge.kugou.com/stdmusic/{size}/cover.jpg"))

        val song = KugouNormalize.normalizeSong(raw)

        assertEquals("她说", song.getString("title"))
        assertEquals("林俊杰", song.getString("artist"))
        assertEquals("她说 概念自选辑", song.getString("album"))
        assertEquals("11226B371F8AE0D01E4B4FFD6BB44264", song.getString("hash"))
        assertEquals("32246707", song.getString("audioId"))
        assertEquals("983011", song.getString("albumId"))
        assertEquals(258114L, song.getLong("durationMs"))
        assertEquals("https://imge.kugou.com/stdmusic/400/cover.jpg", song.getString("coverUrl"))
    }

    @Test
    fun albumLiteRowFlattensNestedBaseAudioAndAlbum() {
        val raw = JSONObject()
            .put(
                "base",
                JSONObject()
                    .put("audio_id", "467836424")
                    .put("album_audio_id", "765336415")
                    .put("album_id", "151053323")
                    .put("audio_name", "一眼万年")
                    .put("author_name", "小时姑娘"),
            )
            .put(
                "audio_info",
                JSONObject()
                    .put("hash", "1339E935B4787A37BCD40B4C9C748AD2")
                    .put("duration", "217991"),
            )
            .put("album_info", JSONObject().put("album_name", "一眼万年").put("cover", "http://imge.kugou.com/stdmusic/{size}/album.jpg"))

        val song = KugouNormalize.normalizeSong(raw)

        assertEquals("一眼万年", song.getString("title"))
        assertEquals("小时姑娘", song.getString("artist"))
        assertEquals("一眼万年", song.getString("album"))
        assertEquals("1339E935B4787A37BCD40B4C9C748AD2", song.getString("hash"))
        assertEquals("765336415", song.getString("audioId"))
        assertEquals("151053323", song.getString("albumId"))
        assertEquals(217991L, song.getLong("durationMs"))
        assertEquals("https://imge.kugou.com/stdmusic/400/album.jpg", song.getString("coverUrl"))
    }

    @Test
    fun artistDetailReadsPublicProfileFields() {
        val raw = JSONObject()
            .put("author_id", 1574)
            .put("author_name", "林俊杰")
            .put("song_count", 1829)
            .put("album_count", 88)
            .put("fansnums", 14327719)
            .put("sizable_avatar", "http://singerimg.kugou.com/uploadpic/softhead/{size}/avatar.jpg")
            .put("intro", "歌手简介")

        val artist = KugouNormalize.normalizeArtist(raw)

        assertEquals("1574", artist.getString("id"))
        assertEquals("林俊杰", artist.getString("name"))
        assertEquals(1829, artist.getInt("songCount"))
        assertEquals(88, artist.getInt("albumCount"))
        assertEquals(14327719L, artist.getLong("fansCount"))
        assertEquals("歌手简介", artist.getString("description"))
        assertTrue(artist.getString("avatarUrl").startsWith("https://singerimg.kugou.com/"))
    }

    @Test
    fun albumDetailReadsPublicMetadataAndIntro() {
        val raw = JSONObject()
            .put("album_id", 151053323)
            .put("album_name", "一眼万年")
            .put("author_name", "小时姑娘")
            .put("publish_date", "2025-06-19")
            .put("sizable_cover", "http://imge.kugou.com/stdmusic/{size}/album.jpg")
            .put("intro", "广播剧插曲")

        val album = KugouNormalize.normalizeAlbum(raw)

        assertEquals("151053323", album.getString("id"))
        assertEquals("一眼万年", album.getString("title"))
        assertEquals("小时姑娘", album.getString("artist"))
        assertEquals("2025-06-19", album.getString("publishDate"))
        assertEquals("广播剧插曲", album.getString("description"))
        assertEquals("https://imge.kugou.com/stdmusic/400/album.jpg", album.getString("coverUrl"))
    }

    @Test
    fun albumSizableCoverAliasAndCaseInsensitivePlaceholderAreNormalized() {
        val raw = JSONObject()
            .put("album_id", 7)
            .put("album_name", "Alias Album")
            .put("album_sizable_cover", "http://imge.kugou.com/stdmusic/{SIZE}/alias.jpg")
            .put("img", "http://imge.kugou.com/stdmusic/{size}/fallback.jpg")

        val album = KugouNormalize.normalizeAlbum(raw)

        assertEquals("https://imge.kugou.com/stdmusic/400/alias.jpg", album.getString("coverUrl"))
    }

    @Test
    fun listeningRankNestedInfoRowKeepsIdentityAndRealCover() {
        val raw = JSONObject().apply {
            put("listen_count", 12)
            put(
                "info",
                JSONObject()
                    .put("mixsongid", 9911)
                    .put("audio_id", 9910)
                    .put("album_audio_id", 9911)
                    .put("album_id", 7711)
                    .put("FileHash", "ABCDEF0123456789ABCDEF0123456789")
                    .put("SongName", "Nested Song")
                    .put("SingerName", "Nested Artist")
                    .put("AlbumName", "Nested Album")
                    .put("Duration", 215000)
                    .put("album_sizable_cover", "http://imge.kugou.com/stdmusic/{size}/nested.jpg"),
            )
        }

        val row = KugouNormalize.mergeNestedInfo(raw)
        val song = KugouNormalize.normalizeSong(row)

        assertEquals("ABCDEF0123456789ABCDEF0123456789", song.getString("hash"))
        assertEquals("Nested Song", song.getString("title"))
        assertEquals("Nested Artist", song.getString("artist"))
        assertEquals("9911", song.getString("audioId"))
        assertEquals("https://imge.kugou.com/stdmusic/400/nested.jpg", song.getString("coverUrl"))
    }

    @Test
    fun multilineIntroKeepsParagraphsButCollapsesNoisySpacing() {
        val raw = JSONObject()
            .put("album_id", 151053323)
            .put(
                "intro",
                "\r\n►天官赐福广播剧·第三季·插曲《一眼万年》◄\r\n\r\n  《一眼万年》  \r\n原著：墨香铜臭　　策划：括号君  \r\n\r\n",
            )

        val album = KugouNormalize.normalizeAlbum(raw)

        assertEquals(
            "►天官赐福广播剧·第三季·插曲《一眼万年》◄\n《一眼万年》\n原著：墨香铜臭 策划：括号君",
            album.getString("description"),
        )
    }

    @Test
    fun songRowCarriesPrimaryArtistIdWithoutUsingSongId() {
        val direct = KugouNormalize.normalizeSong(
            JSONObject()
                .put("songname", "她说")
                .put("author_name", "林俊杰")
                .put("hash", "AA11")
                .put("author_id", 520)
                .put("id", 99999),
        )
        assertEquals("520", direct.getString("artistId"))

        val fromSingers = KugouNormalize.normalizeSong(
            JSONObject()
                .put("songname", "合唱")
                .put("hash", "BB22")
                .put("Singers", JSONArray().apply {
                    put(JSONObject().put("id", 0).put("name", "无效"))
                    put(JSONObject().put("id", 901).put("name", "主唱"))
                    put(JSONObject().put("id", 902).put("name", "嘉宾"))
                }),
        )
        assertEquals("901", fromSingers.getString("artistId"))

        val fromSingerInfo = KugouNormalize.normalizeSong(
            JSONObject()
                .put("name", "主唱 - 云歌单曲目.mp3")
                .put("hash", "CC33")
                .put("singerinfo", JSONArray().put(JSONObject().put("id", "736").put("name", "主唱"))),
        )
        assertEquals("736", fromSingerInfo.getString("artistId"))

        val invalid = KugouNormalize.normalizeSong(
            JSONObject().put("songname", "未知").put("hash", "DD44").put("author_id", 0).put("id", 12345),
        )
        assertEquals("", invalid.getString("artistId"))
    }

    @Test
    fun albumLiteRowKeepsAuthorIdFromBase() {
        val raw = JSONObject()
            .put(
                "base",
                JSONObject()
                    .put("audio_name", "一眼万年")
                    .put("author_name", "小时姑娘")
                    .put("author_id", 736)
                    .put("album_id", 151053323),
            )
            .put("audio_info", JSONObject().put("hash", "1339E935B4787A37BCD40B4C9C748AD2").put("duration", "217991"))
            .put("album_info", JSONObject().put("album_name", "一眼万年"))

        val song = KugouNormalize.normalizeSong(raw)

        assertEquals("736", song.getString("artistId"))
    }

    @Test
    fun albumArtistIdComesFromAuthorsAndNeverAlbumId() {
        val raw = JSONObject()
            .put("album_id", 179652761)
            .put("album_name", "太阳之子")
            .put("authors", JSONArray().put(JSONObject().put("author_id", 3520).put("author_name", "周杰伦")))

        val album = KugouNormalize.normalizeAlbum(raw)

        assertEquals("3520", album.getString("artistId"))
        val none = KugouNormalize.normalizeAlbum(JSONObject().put("album_id", 99).put("album_name", "无歌手"))
        assertEquals("", none.getString("artistId"))
    }

    @Test
    fun artistLookupAcceptsOnlyExactNormalizedNameAndPositiveId() {
        val rows = listOf(
            JSONObject().put("author_id", 1).put("author_name", "林俊杰 Cover"),
            JSONObject().put("author_id", 0).put("author_name", "林俊杰"),
            JSONObject().put("author_id", 1574).put("author_name", " 林俊杰 "),
        )

        val matched = KugouNormalize.pickExactArtist(rows, "林俊杰")

        assertEquals("1574", matched?.getString("id"))
        assertNull(KugouNormalize.pickExactArtist(rows, "林俊"))
        assertEquals(
            "42",
            KugouNormalize.pickExactArtist(
                listOf(JSONObject().put("singerid", 42).put("singername", "Taylor  Swift")),
                "taylor swift",
            )?.getString("id"),
        )
    }
}
