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

    @Test
    fun parsesAlbumAndMixIdsForCloudTrackIdentity() {
        val body = JSONObject().put(
            "data",
            JSONArray()
                .put(JSONObject().put("hash", "other").put("album_id", 1).put("album_audio_id", 2))
                .put(
                    JSONObject()
                        .put("hash", hash.uppercase())
                        .put("album_id", "557711")
                        .put("album_audio_id", 987654321),
                ),
        )
        val identity = CommentResourceLookup.parseTrackIdentity(body, hash)
        assertNotNull(identity)
        assertEquals(557711L, identity!!.albumId)
        assertEquals(987654321L, identity.audioId)
        assertTrue(identity.isComplete)
    }

    @Test
    fun trackIdentityRejectsRowsMissingEitherPositiveId() {
        val missingAlbum = JSONObject().put(
            "data",
            JSONArray().put(JSONObject().put("hash", hash).put("album_audio_id", 123)),
        )
        assertNull(CommentResourceLookup.parseTrackIdentity(missingAlbum, hash))
        val zeroAlbum = JSONObject().put(
            "data",
            JSONArray().put(JSONObject().put("hash", hash).put("album_id", "0").put("album_audio_id", 123)),
        )
        assertNull(CommentResourceLookup.parseTrackIdentity(zeroAlbum, hash))
        val nested = JSONObject().put(
            "data",
            JSONArray().put(
                JSONObject().put("hash", hash).put(
                    "info",
                    JSONObject().put("album_id", 88).put("album_audio_id", 99),
                ),
            ),
        )
        val identity = CommentResourceLookup.parseTrackIdentity(nested, hash)
        assertNotNull(identity)
        assertEquals(88L, identity!!.albumId)
        assertEquals(99L, identity.audioId)
    }

    @Test
    fun partialPrivilegeFieldsKeepReturnedMixIdWhenAlbumMissing() {
        val body = JSONObject().put(
            "data",
            JSONArray().put(JSONObject().put("hash", hash).put("album_id", 0).put("album_audio_id", 576303815)),
        )
        assertNull(CommentResourceLookup.parseTrackIdentity(body, hash))
        val fields = CommentResourceLookup.parseTrackIdentityFields(body, hash)
        assertNotNull(fields)
        assertEquals(0L, fields!!.albumId)
        assertEquals(576303815L, fields.audioId)
        assertFalse(fields.isComplete)
    }

    @Test
    fun parsesKrmAudioBaseAndAudioInfoRow() {
        val body = JSONObject().put(
            "status",
            1,
        ).put(
            "data",
            JSONArray().put(
                JSONObject()
                    .put(
                        "base",
                        JSONObject()
                            .put("audio_id", "467836424")
                            .put("album_audio_id", "765336415")
                            .put("album_id", "151053323")
                            .put("audio_name", "轻涟 La vaguelette")
                            .put("author_name", "HOYO-MiX"),
                    )
                    .put("audio_info", JSONObject().put("hash", "1339E935B4787A37BCD40B4C9C748AD2"))
                    .put("album_info", JSONObject().put("album_name", "轻涟")),
            ),
        )
        val identity = CommentResourceLookup.parseKrmAudioIdentity(body)
        assertNotNull(identity)
        assertEquals(765336415L, identity!!.audioId)
        assertEquals(151053323L, identity.albumId)
        assertEquals("1339E935B4787A37BCD40B4C9C748AD2", identity.hash)
        assertTrue(identity.isComplete)
    }
}
