package com.cleartune.music.apple

import com.cleartune.music.data.Song

/**
 * Official account-profile values; never synthesized from local playback.
 * Growth/next-level points from the legacy lite snapshot are omitted because they are not
 * the current figures shown by the official app.
 */
data class OfficialGrade(
    val dSec: Long,
    val durationMinutes: Long,
    val level: Int,
)

data class OfficialRankedSong(val song: Song, val listenCount: Int)

data class OfficialRanking(
    val type: Int,
    val totalWeek: Long,
    val totalHistory: Long,
    val listenTotal: Long,
    val dataDate: String,
    val serverTime: String,
    val songs: List<OfficialRankedSong>,
)

data class OfficialListening(
    val grade: OfficialGrade?,
    val gradeError: String?,
    val weekly: OfficialRanking?,
    val allTime: OfficialRanking?,
    val rankingError: String?,
    val loadedAt: Long,
)

/** Official account play history page state; entirely separate from local 「最近播放」. */
data class OfficialPlayHistoryUi(
    val entries: List<OfficialPlayHistoryEntry> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val hasMore: Boolean = false,
    val nextBp: String? = null,
    val loadedAt: Long = 0L,
)

data class AccountPlaylist(
    val listId: String,
    val gid: String,
    val sourceGid: String,
    val name: String,
    val coverUrl: String,
    val songCount: Int,
    val type: Int,
    val source: Int,
    val isDef: Int,
    val isPrivate: Boolean,
    val sourceUserId: String,
    val sourceListId: String,
    val listVer: Int,
    /** Album id carried by a collected-album entry (`musiclib_id`); empty for playlists. */
    val musiclibId: String = "",
) {
    val isLiked: Boolean get() = isDef == 2
    val isDefaultFavorites: Boolean get() = isDef == 1
    val isOwnedEditable: Boolean get() = isDef == 0 && type == 0 && source != 2
    val isCollectedPlaylist: Boolean get() = isDef == 0 && type == 1 && source != 2
    val isCollectedAlbum: Boolean get() = isDef == 0 && source == 2

    /** Real album id behind a collected-album membership row. */
    val collectedAlbumId: String get() = musiclibId.ifBlank { sourceListId }
}

data class PersonalUiState(
    val open: Boolean = false,
    val official: OfficialListening? = null,
    val officialLoading: Boolean = false,
    val local: LocalArchiveSummary = LocalArchiveSummary(),
    val syncLoading: Boolean = false,
    val syncError: String? = null,
    val lastLibrarySyncAt: Long = 0L,
    val collected: List<AccountPlaylist> = emptyList(),
    val collectedAlbums: List<AccountPlaylist> = emptyList(),
    val lastSyncUploadedFavorites: Int = 0,
    val lastSyncUploadedPlaylists: Int = 0,
    val operationInProgress: Boolean = false,
    /** Full cumulative official board; the profile itself only previews its first few songs. */
    val officialRankingOpen: Boolean = false,
    /** Official account play-history list (cloud, read-only), distinct from local recents. */
    val officialHistoryOpen: Boolean = false,
    val officialHistory: OfficialPlayHistoryUi = OfficialPlayHistoryUi(),
    val notice: String? = null,
    /** Transient: the stored KuGou session was rejected and has been cleared. */
    val sessionExpired: Boolean = false,
)
