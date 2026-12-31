package com.cleartune.music.apple.embedded

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cover-field mapping for the playlist shapes used by the home feed and detail pages. */
class PlaylistNormalizeTest {
    @Test
    fun recommendedPlaylistKeepsCoverInsteadOfCreatorAvatar() {
        val raw = JSONObject()
            .put("global_collection_id", "collection_3_1_2_0")
            .put("specialname", "推荐歌单")
            .put("imgurl", "http://imge.kugou.com/soft/collection/{size}/cover.jpg")
            .put("flexible_cover", "http://c1.kgimg.com/custom/{size}/cover.jpg")
            .put("pic", "http://imge.kugou.com/kugouicon/165/avatar.jpg")

        val playlist = KugouNormalize.normalizePlaylist(raw, includePicFallback = false)

        assertEquals("https://imge.kugou.com/soft/collection/400/cover.jpg", playlist.getString("coverUrl"))
    }

    @Test
    fun recommendedPlaylistNeverUsesCreatorAvatarWhenCoverFieldsAreMissing() {
        val raw = JSONObject()
            .put("global_collection_id", "collection_3_1_2_0")
            .put("specialname", "推荐歌单")
            .put("pic", "http://imge.kugou.com/kugouicon/165/avatar.jpg")

        val playlist = KugouNormalize.normalizePlaylist(raw, includePicFallback = false)

        assertEquals("", playlist.getString("coverUrl"))
    }

    @Test
    fun playlistDetailUsesPicAsCoverWhenListInfoHasNoImgurl() {
        // Shape captured from `/pubsongs/v2/get_other_list_file_nofilt` list_info.
        val raw = JSONObject()
            .put("listid", 146)
            .put("name", "详情歌单")
            .put("pic", "http://c1.kgimg.com/custom/{size}/20240201/20240201114930650748.jpg")
            .put("create_user_pic", "http://imge.kugou.com/kugouicon/165/avatar.jpg")

        val playlist = KugouNormalize.normalizePlaylist(raw)

        assertEquals("详情歌单", playlist.getString("title"))
        assertEquals("https://c1.kgimg.com/custom/400/20240201/20240201114930650748.jpg", playlist.getString("coverUrl"))
    }

    @Test
    fun invalidFirstCoverAliasFallsThroughToNextRealUrl() {
        val raw = JSONObject()
            .put("global_collection_id", "collection_3_1_2_0")
            .put("specialname", "相对路径回退")
            .put("imgurl", "custom/20240201114930650748.jpg")
            .put("flexible_cover", "http://imge.kugou.com/stdmusic/{size}/cover.jpg")

        val playlist = KugouNormalize.normalizePlaylist(raw)

        assertEquals("https://imge.kugou.com/stdmusic/400/cover.jpg", playlist.getString("coverUrl"))
    }

    @Test
    fun alternateCoverAliasesAreAccepted() {
        val raw = JSONObject()
            .put("global_collection_id", "collection_3_1_2_0")
            .put("specialname", "别名封面")
            .put("sizable_cover", "//imge.kugou.com/stdmusic/{SIZE}/cover.jpg")

        val playlist = KugouNormalize.normalizePlaylist(raw)

        assertEquals("https://imge.kugou.com/stdmusic/400/cover.jpg", playlist.getString("coverUrl"))
    }
}
