package com.cleartune.music.apple

import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Healing of display strings persisted by builds before cloud-list file names were parsed. */
class SongDisplayTextTest {
    private fun legacy(title: String, artist: String) = Song(
        id = "0123456789abcdef0123456789abcdef",
        title = title,
        artist = artist,
        album = "",
        hash = "0123456789abcdef0123456789abcdef",
        coverUrl = "",
        durationMs = 0L,
        audioId = "1",
        albumId = "2",
    )

    @Test
    fun savedCloudTitleDropsExtensionAndFilePrefix() {
        val healed = SongDisplayText.sanitize(legacy("Vk、游九州音乐企划 - 望洞庭.mp3", "Vk / 游九州音乐企划"))

        assertEquals("望洞庭", healed.title)
        assertEquals("Vk / 游九州音乐企划", healed.artist)
    }

    @Test
    fun savedFileTitleWithoutPrefixOnlyDropsExtension() {
        val healed = SongDisplayText.sanitize(legacy("想你.mp3", "艾辰"))

        assertEquals("想你", healed.title)
        assertEquals("艾辰", healed.artist)
    }

    @Test
    fun savedTitleWithUnknownArtistRecoversArtistFromFilePrefix() {
        val healed = SongDisplayText.sanitize(legacy("炫迈妹 - 带走我的心啊.mp3", "未知歌手"))

        assertEquals("带走我的心啊", healed.title)
        assertEquals("炫迈妹", healed.artist)
    }

    @Test
    fun cleanSongIsReturnedUnchanged() {
        val clean = legacy("不舍你走", "诗晴")

        assertSame(clean, SongDisplayText.sanitize(clean))
    }

    @Test
    fun ordinaryTitleWithDashIsNotTreatedAsFileName() {
        val clean = legacy("A - B", "C")

        assertSame(clean, SongDisplayText.sanitize(clean))
    }
}
