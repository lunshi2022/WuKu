package com.cleartune.music.apple

import com.cleartune.music.data.DailyPayload
import com.cleartune.music.data.Song

/** One daily recommendation entry backed by the actual returned batch. Home shows no entitlement copy on it. */
internal data class HomeDailyFeature(
    val coverUrl: String,
    val artKey: String,
    val queue: List<Song>,
)

/** The tile beside the daily card. Only [TopPicksFeature] may be labelled 「热门好歌精选」. */
internal sealed interface HomeSecondaryFeature {
    data object TopPicksLoading : HomeSecondaryFeature
    data object PlaylistLoading : HomeSecondaryFeature
    data class TopPicksFeature(val songs: List<Song>) : HomeSecondaryFeature
    data class PlaylistFeature(val playlist: Playlist) : HomeSecondaryFeature
}

/**
 * Pure projection of upstream state into Home modules. The daily batch only backs the daily card.
 * Real songs from the official card_id=3 「热门好歌精选」 back the song tile. Only when that stream
 * is loading/unavailable does an official playlist keep the honest 「专属推荐」 label as fallback.
 * A song tile never consumes a playlist slot, so the section below always keeps every official
 * playlist; a fallback playlist removes only itself from the grid. Local recent history is not
 * a home module.
 */
internal data class HomeFeedPlan(
    val daily: HomeDailyFeature?,
    val secondary: HomeSecondaryFeature?,
    val exclusivePlaylists: List<Playlist>,
)

internal object HomeFeedRules {
    fun plan(
        daily: DailyPayload?,
        browse: BrowseData?,
        browseLoading: Boolean,
        popularPicks: PopularPicksUi = PopularPicksUi(),
    ): HomeFeedPlan {
        val items = daily?.items.orEmpty()
        // The card artwork is the first real cover among today's actual returned songs. Never use
        // the upstream rotating campaign picture: it changes per request and makes the card jump.
        val dailyCover = items.firstNotNullOfOrNull { song ->
            song.coverUrl.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        }.orEmpty()
        val dailyFeature = if (daily != null && items.isNotEmpty()) {
            HomeDailyFeature(
                coverUrl = dailyCover,
                artKey = "daily_${daily.date}",
                queue = items,
            )
        } else {
            null
        }

        val playlists = browse?.playlists.orEmpty()
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
        val featured = playlists.firstOrNull()
        val picks = popularPicks.songs
            .filter { it.id.isNotBlank() && it.hash.isNotBlank() }
            .distinctBy { it.hash }
        val secondary = when {
            picks.isNotEmpty() -> HomeSecondaryFeature.TopPicksFeature(picks)
            popularPicks.loading -> HomeSecondaryFeature.TopPicksLoading
            featured != null -> HomeSecondaryFeature.PlaylistFeature(featured)
            browseLoading -> HomeSecondaryFeature.PlaylistLoading
            // No real upstream module is available yet: leave the slot empty
            // instead of replacing the removed radio feature with invented data.
            else -> null
        }

        return HomeFeedPlan(
            daily = dailyFeature,
            secondary = secondary,
            exclusivePlaylists = when {
                featured == null -> emptyList()
                secondary is HomeSecondaryFeature.PlaylistFeature -> playlists.drop(1)
                else -> playlists
            },
        )
    }
}
