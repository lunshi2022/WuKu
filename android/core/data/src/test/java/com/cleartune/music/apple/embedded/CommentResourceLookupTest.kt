package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic fixtures for resolving a comment mixsongid from the audio hash. */
class CommentResourceLookupTest {
    private val hash = "ff35719cb558578a9de36567ddc59fdd"

    @Test
    fun buildsOfficialPrivilegeLookupRequest() {
        val cookie = linkedMapOf("dfid" to "fixture", "KUGOU_API_MID" to "1234567890")
        val request = CommentResourceLookup.buildRequest(hash.uppercase(), cookie)
        assertNotNull(request)
        request!!
        assertEquals("https://gateway.kugou.com", request.baseUrl)
        assertEquals("/v2/get_res_privilege/lite", request.path)
        assertEquals("POST", request.method)
        assertEquals(mapOf("x-router" to "media.store.kugou.com"), request.headers)
        assertEquals(cookie, request.cookie)
        val data = request.data as JSONObject
        assertEquals(1005, data.getInt("appid"))
        assertEquals(20489, data.getInt("clientver"))
        val resource = data.getJSONArray("resource").getJSONObject(0)
        assertEquals("audio", resource.getString("type"))
        assertEquals(hash, resource.getString("hash"))
    }

    @Test
    fun emptyHashHasNoLookupRequest() {
        assertNull(CommentResourceLookup.buildRequest("   ", emptyMap()))
    }

    @Test
    fun prefersExactHashRowOverOtherRows() {
        val body = JSONObject().put(
            "data",
            JSONArray()
                .put(JSONObject().put("hash", "ffffffffffffffffffffffffffffffff").put("album_audio_id", 111))
                .put(JSONObject().put("hash", hash.uppercase()).put("album_audio_id", 576303815)),
        )
        assertEquals("576303815", CommentResourceLookup.parseMixSongId(body, hash))
    }

    @Test
    fun acceptsStringIdAndNestedInfoFallback() {
        val body = JSONObject().put(
            "data",
            JSONArray()
                .put(JSONObject().put("hash", hash).put("album_audio_id", "987654321"))
                .put(
                    JSONObject()
                        .put("hash", hash)
                        .put("info", JSONObject().put("album_audio_id", 222)),
                ),
        )
        assertEquals("987654321", CommentResourceLookup.parseMixSongId(body, hash))

        val nestedOnly = JSONObject().put(
            "data",
            JSONArray().put(
                JSONObject()
                    .put("hash", hash)
                    .put("info", JSONObject().put("album_audio_id", 222)),
            ),
        )
        assertEquals("222", CommentResourceLookup.parseMixSongId(nestedOnly, hash))
    }

    @Test
    fun usesCanonicalFallbackRowButSkipsInvalidIds() {
        val body = JSONObject().put(
            "data",
            JSONArray()
                .put(JSONObject().put("hash", "other").put("album_audio_id", 0))
                .put(JSONObject().put("hash", "canonical").put("album_audio_id", 333)),
        )
        assertEquals("333", CommentResourceLookup.parseMixSongId(body, hash))
    }

    @Test
    fun missingOrZeroIdYieldsEmpty() {
        assertEquals("", CommentResourceLookup.parseMixSongId(JSONObject(), hash))
        assertEquals("", CommentResourceLookup.parseMixSongId(JSONObject().put("data", JSONArray()), hash))
        val zero = JSONObject().put(
            "data",
            JSONArray().put(JSONObject().put("hash", hash).put("album_audio_id", "0")),
        )
        assertEquals("", CommentResourceLookup.parseMixSongId(zero, hash))
    }

    @Test
    fun validatesResourceIds() {
        assertTrue(CommentResourceLookup.isValidId("576303815"))
        assertFalse(CommentResourceLookup.isValidId(""))
        assertFalse(CommentResourceLookup.isValidId("  "))
        assertFalse(CommentResourceLookup.isValidId("0"))
    }
}
