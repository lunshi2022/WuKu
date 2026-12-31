package com.cleartune.music.apple.embedded

import com.cleartune.music.apple.SongClimax
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Synthetic fixtures for the official chorus/climax response parser and
 * request shape. No real hashes, credentials or upstream responses are used.
 */
class KugouClimaxTest {
    private val hash = "0123456789abcdef0123456789abcdef"

    @Test
    fun parsesDataArrayRowForMatchingHash() {
        val raw = JSONObject()
            .put("status", 1)
            .put(
                "data",
                JSONArray().put(
                    JSONObject()
                        .put("hash", hash.uppercase())
                        .put("start_time", 45_000)
                        .put("end_time", 75_000),
                ),
            )
            .toString()

        assertEquals(SongClimax(45_000L, 75_000L), KugouClimax.parse(raw, hash.uppercase()))
        assertTrue(KugouClimax.parse(raw, hash)!!.isValid)
    }

    @Test
    fun parsesBareRootArrayAndNumericStrings() {
        val raw = JSONArray().put(
            JSONObject()
                .put("hash", hash)
                .put("start_time", "61000")
                .put("end_time", "96000"),
        ).toString()

        assertEquals(SongClimax(61_000L, 96_000L), KugouClimax.parse(raw, hash))
    }

    @Test
    fun prefersMatchingRowAndSkipsMalformedRanges() {
        val data = JSONArray()
            .put(JSONObject().put("hash", "ffffffffffffffffffffffffffffffff").put("start_time", 1_000).put("end_time", 2_000))
            .put(JSONObject().put("hash", hash).put("start_time", 50_000).put("end_time", 50_000))
            .put(JSONObject().put("hash", hash).put("start_time", 60_000).put("end_time", 55_000))
            .put(JSONObject().put("hash", hash).put("start_time", -1).put("end_time", 5_000))
            .put(JSONObject().put("hash", hash).put("start_time", 100_000).put("end_time", 130_000))
        val raw = JSONObject().put("data", data).toString()

        assertEquals(SongClimax(100_000L, 130_000L), KugouClimax.parse(raw, hash))
    }

    @Test
    fun emptyOrMalformedPayloadsYieldNull() {
        assertNull(KugouClimax.parse("", hash))
        assertNull(KugouClimax.parse("not json", hash))
        assertNull(KugouClimax.parse("""{"status":0,"error_code":20010}""", hash))
        assertNull(KugouClimax.parse("""{"data":[]}""", hash))
    }

    @Test
    fun acceptsCanonicalVersionRangeReturnedForRequestedHash() {
        val otherHash = "ffffffffffffffffffffffffffffffff"
        val raw = """{"data":[{"hash":"$otherHash","start_time":"78700","end_time":"108800"}]}"""

        assertEquals(SongClimax(78_700L, 108_800L), KugouClimax.parse(raw, hash))
    }

    @Test
    fun prefersExactHashRowOverCanonicalFallback() {
        val otherHash = "ffffffffffffffffffffffffffffffff"
        val data = JSONArray()
            .put(JSONObject().put("hash", otherHash).put("start_time", 78_700).put("end_time", 108_800))
            .put(JSONObject().put("hash", hash.uppercase()).put("start_time", 90_000).put("end_time", 120_000))
        val raw = JSONObject().put("data", data).toString()

        assertEquals(SongClimax(90_000L, 120_000L), KugouClimax.parse(raw, hash))
    }

    @Test
    fun buildsStandardAndroidRequestWithLowercaseHashArray() {
        val cookie = linkedMapOf("dfid" to "fixture-dfid", "KUGOU_API_MID" to "1234567890")
        val request = KugouClimax.buildRequest(hash.uppercase(), cookie)
        assertNotNull(request)
        request!!
        assertEquals("https://expendablekmrcdn.kugou.com", request.baseUrl)
        assertEquals("/v1/audio_climax/audio", request.path)
        assertEquals("GET", request.method)
        assertEquals("android", request.encryptType)
        assertEquals(cookie, request.cookie)
        assertEquals("""[{"hash":"$hash"}]""", request.params["data"])
    }

    @Test
    fun rejectsNonAudioHashes() {
        assertNull(KugouClimax.buildRequest("", emptyMap()))
        assertNull(KugouClimax.buildRequest("ne_removed_song", emptyMap()))
        assertNull(KugouClimax.buildRequest("1234", emptyMap()))
        assertNull(KugouClimax.buildRequest("zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz", emptyMap()))
    }
}
