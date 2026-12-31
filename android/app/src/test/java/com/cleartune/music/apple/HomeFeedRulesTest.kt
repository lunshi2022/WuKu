package com.cleartune.music.apple

import com.cleartune.music.data.DailyPayload
import com.cleartune.music.data.Entitlement
import com.cleartune.music.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedRulesTest {
    @Test
    fun dailyAndOfficialPlaylistAreSeparateModulesAndRecentHistoryIsNotPlanned() {
        val items = (0 until 60).map(::song)
        val playlist = playlist("p1")
        val plan = HomeFeedRules.plan(
            daily = daily(items, bonusReceived = 30),
            browse = BrowseData(charts = emptyList(), playlists = listOf(playlist), hotGroups = emptyList()),
            browseLoading = false,
        )

        val card = plan.daily!!
        assertEquals(items.map { it.id }, card.queue.map { it.id })
        assertEquals("https://cover/s0.jpg", card.coverUrl)
        val tile = plan.secondary as HomeSecondaryFeature.PlaylistFeature
        assertEquals("p1", tile.playlist.id)
        assertTrue(plan.exclusivePlaylists.isEmpty())
    }

    @Test
    fun officialPlaylistWaitsWhileLoading() {
        val plan = HomeFeedRules.plan(daily = daily((0 until 30).map(::song), 8750), browse = null, browseLoading = true)
        assertEquals("https://cover/s0.jpg", plan.daily!!.coverUrl)
        assertEquals(HomeSecondaryFeature.PlaylistLoading, plan.secondary)
    }

    @Test
    fun rotatingUpstreamCampaignCoverNeverChangesTheDailyCardArtwork() {
        val items = (0 until 3).map(::song)
        val first = HomeFeedRules.plan(daily = daily(items, 0, coverUrl = "https://cover/campaign-a.jpg"), browse = null, browseLoading = false).daily!!
        val second = HomeFeedRules.plan(daily = daily(items, 0, coverUrl = "https://cover/campaign-b.jpg"), browse = null, browseLoading = false).daily!!

        assertEquals(items.first().coverUrl, first.coverUrl)
        assertEquals(first.coverUrl, second.coverUrl)
        assertEquals(first.artKey, second.artKey)
    }

    @Test
    fun dailyCardUsesTheNextRealSongCoverWhenTheFirstSongHasNoPoster() {
        val items = listOf(song(0).copy(coverUrl = ""), song(1), song(2).copy(coverUrl = "file:///local.jpg"))
        val card = HomeFeedRules.plan(daily = daily(items, 0, coverUrl = "https://cover/rotating.jpg"), browse = null, browseLoading = false).daily!!

        assertEquals(items[1].coverUrl, card.coverUrl)
        assertEquals(items.map { it.id }, card.queue.map { it.id })
    }

    @Test
    fun everyActuallyReturnedDailySongStaysInQueueWithoutCarryingBonusCopyOnHome() {
        val base = (0 until 30).map(::song)
        val extra = (30 until 60).map(::song)

        val claimedButMissing = HomeFeedRules.plan(daily(base, 30), null, false)
        assertEquals(30, claimedButMissing.daily!!.queue.size)

        val extraWithoutEntitlement = HomeFeedRules.plan(daily(base + extra, 0), null, false).daily!!
        assertEquals(60, extraWithoutEntitlement.queue.size)

        val partial = HomeFeedRules.plan(daily(base + extra.take(5), 5), null, false).daily!!
        assertEquals(35, partial.queue.size)
    }

    @Test
    fun featuredOfficialPlaylistIsRemovedFromTheGridAndDuplicatesCollapse() {
        val p1 = playlist("p1", playCount = 950_000L)
        val p2 = playlist("p2", playCount = 2_773_200L)
        val p3 = playlist("p3", playCount = 5_490_000L)
        val browse = BrowseData(charts = emptyList(), playlists = listOf(p1, p2, p3, p2, p1), hotGroups = emptyList())

        val plan = HomeFeedRules.plan(daily(listOf(song(0)), 0), browse, false)

        val featured = (plan.secondary as HomeSecondaryFeature.PlaylistFeature).playlist
        assertEquals("p1", featured.id)
        assertEquals(listOf("p2", "p3"), plan.exclusivePlaylists.map { it.id })
        assertTrue(plan.exclusivePlaylists.none { it.id == featured.id })
    }

    @Test
    fun popularPicksBackTheSongTileAndKeepEveryOfficialPlaylistInTheGrid() {
        val p1 = playlist("p1")
        val p2 = playlist("p2")
        val browse = BrowseData(charts = emptyList(), playlists = listOf(p1, p2), hotGroups = emptyList())
        val first = song(0).copy(coverUrl = "https://cover/s0.jpg")
        val second = song(1)
        val plan = HomeFeedRules.plan(
            daily = daily(listOf(song(99)), 0),
            browse = browse,
            browseLoading = false,
            popularPicks = PopularPicksUi(songs = listOf(first, second, first.copy(title = "重复 hash")), loading = false),
        )

        val tile = plan.secondary as HomeSecondaryFeature.TopPicksFeature
        assertEquals(listOf("s0", "s1"), tile.songs.map { it.id })
        assertEquals("Song 0", tile.songs.first().title)
        assertEquals("Artist", tile.songs.first().artist)
        assertEquals("https://cover/s0.jpg", tile.songs.first().coverUrl)
        // The right card is a song, not a playlist: every real official playlist remains below.
        assertEquals(listOf("p1", "p2"), plan.exclusivePlaylists.map { it.id })
    }

    @Test
    fun popularPicksLoadingIsSeparateFromOfficialPlaylistLoadingAndKeepsTheGridWhole() {
        val p1 = playlist("p1")
        val p2 = playlist("p2")
        val plan = HomeFeedRules.plan(
            daily = daily(listOf(song(99)), 0),
            browse = BrowseData(charts = emptyList(), playlists = listOf(p1, p2), hotGroups = emptyList()),
            browseLoading = false,
            popularPicks = PopularPicksUi(loading = true),
        )

        assertEquals(HomeSecondaryFeature.TopPicksLoading, plan.secondary)
        assertEquals(listOf("p1", "p2"), plan.exclusivePlaylists.map { it.id })
    }

    @Test
    fun unavailableOrEmptyPopularPicksFallBackToTheOfficialPlaylistWithItsOwnMeaning() {
        val p1 = playlist("p1")
        val p2 = playlist("p2")
        val browse = BrowseData(charts = emptyList(), playlists = listOf(p1, p2), hotGroups = emptyList())
        for (picks in listOf(
            PopularPicksUi(loading = false, error = "上游暂时不可用"),
            PopularPicksUi(songs = emptyList(), loading = false, error = "暂时没有可用的推荐歌曲"),
        )) {
            val plan = HomeFeedRules.plan(daily(listOf(song(99)), 0), browse, false, picks)
            val tile = plan.secondary as HomeSecondaryFeature.PlaylistFeature
            assertEquals("p1", tile.playlist.id)
            assertEquals(listOf("p2"), plan.exclusivePlaylists.map { it.id })
        }
    }

    @Test
    fun popularPickEntriesWithoutPlayableHashCannotBackTheSongTile() {
        val plan = HomeFeedRules.plan(
            daily = daily(listOf(song(99)), 0),
            browse = BrowseData(charts = emptyList(), playlists = listOf(playlist("p1")), hotGroups = emptyList()),
            browseLoading = false,
            popularPicks = PopularPicksUi(songs = listOf(song(0).copy(hash = "")), error = "无可用推荐"),
        )

        assertTrue(plan.secondary is HomeSecondaryFeature.PlaylistFeature)
    }

    @Test
    fun officialPlaylistsWithBlankIdsAreDiscarded() {
        val valid = playlist("p1")
        val plan = HomeFeedRules.plan(
            daily = daily(listOf(song(0)), 0),
            browse = BrowseData(charts = emptyList(), playlists = listOf(playlist(" "), valid, playlist("")), hotGroups = emptyList()),
            browseLoading = false,
        )
        assertEquals("p1", (plan.secondary as HomeSecondaryFeature.PlaylistFeature).playlist.id)
        assertTrue(plan.exclusivePlaylists.isEmpty())
    }

    @Test
    fun emptyOfficialFeedLeavesTheSecondarySlotEmptyWithoutRevivingRadio() {
        val plan = HomeFeedRules.plan(
            daily = daily(listOf(song(0)), 0),
            browse = BrowseData(charts = emptyList(), playlists = emptyList(), hotGroups = emptyList()),
            browseLoading = false,
        )

        assertNull(plan.secondary)
        assertTrue(plan.exclusivePlaylists.isEmpty())
    }

    @Test
    fun absentDailyHasNoSyntheticCard() {
        val plan = HomeFeedRules.plan(daily = null, browse = null, browseLoading = false)
        assertNull(plan.daily)
    }

    private fun song(index: Int) = Song(
        id = "s$index",
        title = "Song $index",
        artist = "Artist",
        album = "Album",
        hash = "hash$index",
        coverUrl = "https://cover/s$index.jpg",
        durationMs = 180_000L,
        audioId = "audio$index",
        albumId = "album$index",
    )

    private fun playlist(id: String, playCount: Long = 1_234L) = Playlist(
        id = id,
        title = "Playlist $id",
        coverUrl = "https://cover/$id.jpg",
        creator = "酷狗音乐",
        description = "",
        playCount = playCount,
        trackCount = 20,
        tags = emptyList(),
    )

    private fun daily(items: List<Song>, bonusReceived: Int, coverUrl: String = "https://cover/daily.jpg") = DailyPayload(
        date = "20261220",
        coverUrl = coverUrl,
        subtitle = "",
        declaredCount = items.size,
        totalCount = items.size,
        fetchedAt = "",
        account = null,
        entitlement = Entitlement(
            status = if (bonusReceived > 0) "member_bonus_received" else "guest",
            title = "",
            detail = "",
            verified = bonusReceived > 0,
            active = bonusReceived > 0,
            labels = emptyList(),
            baseQuota = 30,
            bonusExpected = 30,
            baseReceived = items.size.coerceAtMost(30),
            bonusReceived = bonusReceived,
            totalReceived = items.size.coerceAtMost(30) + bonusReceived,
        ),
        items = items,
    )
}
