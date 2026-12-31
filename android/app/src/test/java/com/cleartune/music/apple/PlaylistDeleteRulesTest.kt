package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistDeleteRulesTest {
    @Test
    fun signedInCloudMirrorUsesSyncedCloudDeleteCopy() {
        val copy = playlistDeletePresentation("每日推荐·2026年12月20日", isCloudMirror = true, signedIn = true)

        assertEquals("删除云歌单？", copy.title)
        assertEquals(
            "「每日推荐·2026年12月20日」将从酷狗账号中删除，并同时从本机资料库移除。",
            copy.message,
        )
        assertTrue(copy.syncCloud)
    }

    @Test
    fun signedOutCloudMirrorNeverClaimsLocalOnlyDeletion() {
        val copy = playlistDeletePresentation("每日推荐·2026年12月20日", isCloudMirror = true, signedIn = false)

        assertEquals("无法同步删除", copy.title)
        assertTrue(copy.message.contains("需要先登录酷狗账号才能删除"))
        assertTrue(copy.message.contains("本机副本不会被单独移除"))
        assertFalse(copy.syncCloud)
    }

    @Test
    fun localOnlyPlaylistKeepsLocalDeletionCopy() {
        val copy = playlistDeletePresentation("我的本机歌单", isCloudMirror = false, signedIn = true)

        assertEquals("删除歌单？", copy.title)
        assertEquals(
            "「我的本机歌单」是仅保存在本机的歌单，删除后将从本机资料库移除，不影响酷狗账号。",
            copy.message,
        )
        assertFalse(copy.syncCloud)
    }
}
