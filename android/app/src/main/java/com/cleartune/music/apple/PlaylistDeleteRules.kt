package com.cleartune.music.apple

/**
 * Copy and availability for the playlist delete confirmation. A mirrored KuGou
 * playlist is not a local-only list: deleting it must be an explicit cloud
 * write, while an unsigned session must never silently drop only the mirror.
 */
internal data class PlaylistDeletePresentation(
    val title: String,
    val message: String,
    val syncCloud: Boolean,
)

internal fun playlistDeletePresentation(
    name: String,
    isCloudMirror: Boolean,
    signedIn: Boolean,
): PlaylistDeletePresentation = when {
    !isCloudMirror -> PlaylistDeletePresentation(
        title = "删除歌单？",
        message = "「$name」是仅保存在本机的歌单，删除后将从本机资料库移除，不影响酷狗账号。",
        syncCloud = false,
    )
    signedIn -> PlaylistDeletePresentation(
        title = "删除云歌单？",
        message = "「$name」将从酷狗账号中删除，并同时从本机资料库移除。",
        syncCloud = true,
    )
    else -> PlaylistDeletePresentation(
        title = "无法同步删除",
        message = "「$name」是酷狗云歌单，需要先登录酷狗账号才能删除；本机副本不会被单独移除。",
        syncCloud = false,
    )
}
