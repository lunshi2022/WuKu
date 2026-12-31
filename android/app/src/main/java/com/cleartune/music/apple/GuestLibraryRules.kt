package com.cleartune.music.apple

/**
 * Account-synced favourites and cloud-mirrored playlists belong to the signed-in
 * KuGou account that produced them. Once that session ends they must not stay
 * on screen as the guest's on-device library. Recent plays, searches and
 * locally created playlists are device data and stay untouched.
 */
internal fun LibraryData.forGuestSession(cloudBacked: Boolean): LibraryData {
    val localPlaylists = playlists.filter { it.remoteListId == null }
    if (!cloudBacked && localPlaylists.size == playlists.size) return this
    return copy(
        favorites = if (cloudBacked) emptyList() else favorites,
        playlists = localPlaylists,
    )
}
