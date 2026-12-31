package com.cleartune.music.apple.embedded

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic fixtures for lyric candidate ordering. The upstream search often
 * returns several same-title entries; the highest-scored one is not always the
 * one that carries timed lyrics, so ordering must keep the rest available.
 */
class LyricCandidateRankingTest {
    private fun candidate(
        id: String,
        song: String,
        singer: String,
        duration: Long,
        accesskey: String = "fixture-key",
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("accesskey", accesskey)
        .put("song", song)
        .put("singer", singer)
        .put("duration", duration)

    @Test
    fun exactArtistMatchRanksFirstAndKeepsOtherCandidatesAsFallback() {
        val partialArtist = candidate("c0", "星河之下", "执素兮、广州TTG丶清清、慕寒、卡修、橙翼", 229_071L)
        val exactArtist = candidate("c1", "星河之下", "执素兮、广州TTG丶清清、慕寒、卡修Rui、橙翼", 228_963L)
        val laterFallback = candidate("c2", "星河之下", "执素兮、广州TTG.清清、慕寒、卡修Rui、橙翼", 228_000L)

        val ranked = rankLyricCandidates(
            listOf(partialArtist, exactArtist, laterFallback),
            title = "星河之下",
            artist = "执素兮、广州TTG丶清清、慕寒、卡修Rui、橙翼",
            durationMs = 228_000L,
        )

        assertEquals(listOf("c1", "c0", "c2"), ranked.map { it.optString("id") })
    }

    @Test
    fun wrongTitleOrMissingCredentialsAreDropped() {
        val valid = candidate("ok", "星河之下", "执素兮", 228_000L)
        val wrongTitle = candidate("wrong", "别的歌", "执素兮", 228_000L)
        val noId = candidate("", "星河之下", "执素兮", 228_000L)
        val noKey = candidate("keyless", "星河之下", "执素兮", 228_000L, accesskey = "")

        val ranked = rankLyricCandidates(
            listOf(wrongTitle, noId, noKey, valid),
            title = "星河之下",
            artist = "执素兮",
            durationMs = 228_000L,
        )

        assertEquals(listOf("ok"), ranked.map { it.optString("id") })
    }

    @Test
    fun equalScoresKeepUpstreamOrder() {
        val first = candidate("a", "星河之下", "执素兮、慕寒", 228_000L)
        val second = candidate("b", "星河之下", "执素兮、慕寒", 228_000L)
        val third = candidate("c", "星河之下", "执素兮、慕寒", 228_000L)

        val ranked = rankLyricCandidates(
            listOf(first, second, third),
            title = "星河之下",
            artist = "执素兮、慕寒",
            durationMs = 228_000L,
        )

        assertEquals(listOf("a", "b", "c"), ranked.map { it.optString("id") })
    }

    @Test
    fun candidatesOutsideDurationToleranceStillRankWhenTitleMatches() {
        val far = candidate("far", "星河之下", "执素兮", 300_000L)
        val ranked = rankLyricCandidates(
            listOf(far),
            title = "星河之下",
            artist = "执素兮",
            durationMs = 228_000L,
        )

        assertTrue(ranked.isNotEmpty())
        assertEquals("far", ranked.single().optString("id"))
    }
}
