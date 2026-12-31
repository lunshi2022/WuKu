package com.cleartune.music.apple.embedded

import com.cleartune.music.data.ApiException
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Redacted, synthetic fixtures for [PlaybackResolver]. No real credentials,
 * signed URLs or upstream responses are used; hosts use the reserved
 * `.invalid` TLD.
 */
class PlaybackResolverTest {
    private companion object {
        const val HASH_LOWER = "0123456789abcdef0123456789abcdef"
        const val HASH_UPPER = "0123456789ABCDEF0123456789ABCDEF"
        const val ALBUM_AUDIO_ID = "88990011"
        const val ALBUM_ID = "77665544"
    }

    private val baseCookie = linkedMapOf(
        "token" to "fixture-token",
        "userid" to "424242",
        "KUGOU_API_MID" to "1234567890",
    )

    private fun response(json: String, cookies: List<String> = emptyList()): KugouResponse =
        KugouResponse(JSONObject(json), json, cookies, 200)

    private fun resolve(
        cookies: Map<String, String> = baseCookie,
        quality: String = "128",
        hash: String = HASH_UPPER,
        responder: (KugouRequest) -> KugouResponse,
    ): Pair<JSONObject, List<KugouRequest>> {
        val requests = mutableListOf<KugouRequest>()
        val resolver = PlaybackResolver(
            call = { request ->
                requests += request
                responder(request)
            },
            cookieProvider = { cookies },
        )
        return resolver.resolveSongUrl(hash, ALBUM_AUDIO_ID, ALBUM_ID, quality) to requests
    }

    private fun expectFailure(
        cookies: Map<String, String> = baseCookie,
        quality: String = "128",
        hash: String = HASH_UPPER,
        responder: (KugouRequest) -> KugouResponse,
    ): Pair<ApiException, List<KugouRequest>> {
        val requests = mutableListOf<KugouRequest>()
        val resolver = PlaybackResolver(
            call = { request ->
                requests += request
                responder(request)
            },
            cookieProvider = { cookies },
        )
        var caught: ApiException? = null
        try {
            resolver.resolveSongUrl(hash, ALBUM_AUDIO_ID, ALBUM_ID, quality)
        } catch (error: ApiException) {
            caught = error
        }
        assertNotNull("expected ApiException", caught)
        return caught!! to requests
    }

    @Test
    fun legacyRootReplyReportsRealBitrateQualityAndSignedRequest() {
        val url = "https://example.invalid/audio/root.mp3"
        val (result, requests) = resolve(quality = "320") {
            response(
                """{"status":1,"error_code":0,"url":"$url","backupUrl":["https://example.invalid/backup/root.mp3"],"fileSize":4000000,"timeLength":250,"extName":"mp3"}""",
            )
        }

        assertEquals(url, result.getString("url"))
        assertEquals("128", result.getString("quality"))
        assertEquals("mp3", result.getString("format"))
        assertEquals("kugou-official-playback-legacy", result.getString("source"))
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals("https://gateway.kugou.com", request.baseUrl)
        assertEquals("/v5/url", request.path)
        assertEquals("GET", request.method)
        assertEquals("trackercdn.kugou.com", request.headers["x-router"])
        assertTrue(request.encryptKey)
        assertEquals(HASH_LOWER, request.params["hash"])
        assertEquals("320", request.params["quality"])
        assertEquals(ALBUM_ID, request.params["album_id"]?.toString())
        assertEquals(ALBUM_AUDIO_ID, request.params["album_audio_id"]?.toString())
        // Per-request dfid overlays the cookie copy without mutating the caller's map.
        assertTrue(request.cookie["dfid"].orEmpty().isNotEmpty())
        assertTrue(baseCookie.keys.none { it == "dfid" })
    }

    @Test
    fun legacyReadsNestedDataArraysPrefersHttpsAndUsesBackupFields() {
        val secure = "https://example.invalid/secure/320.mp3"
        val (result, _) = resolve {
            response(
                """{"status":1,"data":{"url":["http://example.invalid/insecure.mp3","$secure"],"fileSize":10000000,"timeLength":250,"extName":"mp3"}}""",
            )
        }
        assertEquals(secure, result.getString("url"))
        assertEquals("320", result.getString("quality"))

        val backup = "https://example.invalid/backup/only.mp3"
        val (backupResult, _) = resolve {
            response("""{"status":1,"backup_url":"$backup","fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
        }
        assertEquals(backup, backupResult.getString("url"))
    }

    @Test
    fun legacyRejectsNonHttpLinksInsteadOfHandingThemToThePlayer() {
        val (error, requests) = expectFailure {
            response("""{"status":1,"url":["file:///trial.mp3","javascript:alert(1)"],"fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
        }
        assertEquals("PLAYBACK_SOURCE_UNAVAILABLE", error.code)
        assertEquals(502, error.httpStatus)
        assertEquals(1, requests.size)
    }

    @Test
    fun requestedTierWithBuyFlagRetriesStandardAndNeverReturnsTheTrialUrl() {
        val trialUrl = "https://example.invalid/trial/30s.mp3"
        val standardUrl = "https://example.invalid/audio/standard.mp3"
        val qualities = mutableListOf<String?>()
        val (result, requests) = resolve(quality = "320") { request ->
            val quality = request.params["quality"] as String
            qualities += quality
            if (quality == "320") {
                response("""{"status":1,"url":"$trialUrl","fail_process":["buy"],"fileSize":120000,"timeLength":30,"extName":"mp3"}""")
            } else {
                response("""{"status":1,"url":"$standardUrl","fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
            }
        }

        assertEquals(listOf("320", "128"), qualities)
        assertEquals(2, requests.size)
        assertEquals(standardUrl, result.getString("url"))
        assertEquals("128", result.getString("quality"))
        assertNotEquals(trialUrl, result.getString("url"))
    }

    @Test
    fun persistentBuyFlagIsNeverPresentedAsPlayable() {
        val (error, requests) = expectFailure(quality = "320") {
            response("""{"status":1,"url":"https://example.invalid/trial/30s.mp3","fail_process":["buy"],"fileSize":120000,"timeLength":30,"extName":"mp3"}""")
        }
        assertEquals(2, requests.size)
        assertEquals("PLAYBACK_SOURCE_UNAVAILABLE", error.code)
    }

    @Test
    fun upstreamPlaybackErrorsMapToVerificationEntitlementAndGenericFailures() {
        val cases = listOf(
            Triple("""{"status":0,"error_code":20028}""", "PLAYBACK_VERIFICATION_REQUIRED", 403),
            Triple("""{"status":0,"msg":"需要验证"}""", "PLAYBACK_VERIFICATION_REQUIRED", 403),
            Triple("""{"status":0,"error_code":30010}""", "PLAYBACK_NOT_ENTITLED", 403),
            Triple("""{"status":0,"error_code":30011}""", "PLAYBACK_NOT_ENTITLED", 403),
            Triple("""{"status":0,"error_code":30012}""", "PLAYBACK_NOT_ENTITLED", 403),
            Triple("""{"status":0,"errmsg":"该歌曲需购买"}""", "PLAYBACK_NOT_ENTITLED", 403),
            Triple("""{"status":0,"error_code":0,"msg":"会员权益不足"}""", "PLAYBACK_NOT_ENTITLED", 403),
            Triple("""{"status":0,"error_code":12345}""", "PLAYBACK_SOURCE_UNAVAILABLE", 502),
            Triple("""{}""", "PLAYBACK_SOURCE_UNAVAILABLE", 502),
        )
        for ((body, expectedCode, expectedStatus) in cases) {
            val (error, _) = expectFailure { response(body) }
            assertEquals(body, expectedCode, error.code)
            assertEquals(body, expectedStatus, error.httpStatus)
        }
    }

    @Test
    fun vipTokenUsesTrackerIndexedQualitiesAndRequestShape() {
        val flacUrl = "https://example.invalid/tracker/flac.flac"
        val qualities = listOf("128", "320", "flac", "high", "multitrack", "viper_atmos", "viper_tape", "viper_clear", "super")
        val urls = JSONArray()
        for (quality in qualities) urls.put(if (quality == "flac") flacUrl else "")
        val trackerBody = JSONObject().apply {
            put("status", 1)
            put("data", JSONObject().apply {
                put("url", urls)
                put("fileSize", 30_000_000)
                put("timeLength", 250)
                put("extName", "flac")
            })
        }.toString()
        val cookies = LinkedHashMap(baseCookie).apply { put("vip_token", "fixture-vip-token") }

        val (result, requests) = resolve(cookies = cookies, quality = "flac") { request ->
            assertEquals("/v6/priv_url", request.path)
            response(trackerBody)
        }

        assertEquals(flacUrl, result.getString("url"))
        assertEquals("flac", result.getString("quality"))
        assertEquals("kugou-official-playback", result.getString("source"))
        val request = requests.single()
        assertEquals("https://tracker.kugou.com", request.baseUrl)
        assertEquals("POST", request.method)
        val data = request.data as JSONObject
        assertEquals(HASH_LOWER, data.getJSONObject("resource").getString("hash"))
        assertEquals(JSONArray(qualities).toString(), data.getJSONArray("qualities").toString())
        assertEquals(6, data.getInt("vip"))
        assertEquals("fixture-token", data.getString("token"))
        assertEquals("424242", data.getString("userid"))
        val tracker = data.getJSONObject("tracker_param")
        assertEquals("fixture-vip-token", tracker.getString("viptoken"))
        assertEquals(KugouCrypto.trackerKey(HASH_LOWER, "1234567890", 424242L), tracker.getString("key"))
        assertEquals("fixture-vip-token", request.cookie["vip_token"])
    }

    @Test
    fun trackerPayloadCarriesExistingNonZeroVipType() {
        val url = "https://example.invalid/tracker/single.mp3"
        val cookies = LinkedHashMap(baseCookie).apply {
            put("vip_token", "fixture-vip-token")
            put("vip_type", "5")
        }
        val (_, requests) = resolve(cookies = cookies) { request ->
            response("""{"status":1,"data":{"url":"$url","fileSize":4000000,"timeLength":250,"extName":"mp3"}}""")
        }
        val data = requests.single().data as JSONObject
        assertEquals("5", data.get("vip").toString())
    }

    @Test
    fun trackerSingleUrlReportsBitrateQualityInsteadOfRequestedTier() {
        val single = "https://example.invalid/tracker/one.mp3"
        val cookies = LinkedHashMap(baseCookie).apply { put("vip_token", "fixture-vip-token") }
        val (result, requests) = resolve(cookies = cookies, quality = "high") {
            response("""{"status":1,"data":{"url":"$single","fileSize":4000000,"timeLength":250,"extName":"mp3"}}""")
        }
        assertEquals(1, requests.size)
        assertEquals("kugou-official-playback", result.getString("source"))
        assertEquals(single, result.getString("url"))
        assertEquals("128", result.getString("quality"))
    }

    @Test
    fun trackerTrialVariantsAreRejectedAndFallBackToStandardResolution() {
        val trialUrl = "https://example.invalid/tracker/trial.mp3"
        val legacyUrl = "https://example.invalid/legacy/full.mp3"
        val trialBodies = listOf(
            """{"status":1,"data":{"url":"$trialUrl","priv_status":0,"fileSize":9000000,"timeLength":250,"extName":"mp3"}}""",
            """{"status":1,"data":{"url":"$trialUrl","fail_process":["buy"],"fileSize":9000000,"timeLength":250,"extName":"mp3"}}""",
            """{"status":1,"data":{"url":"$trialUrl","fileSize":120000,"timeLength":30,"extName":"mp3"}}""",
        )
        for (trackerBody in trialBodies) {
            val seenPaths = mutableListOf<String>()
            val resolver = PlaybackResolver(
                call = { request ->
                    seenPaths += request.path
                    if (request.path == "/v6/priv_url") {
                        response(trackerBody)
                    } else {
                        response("""{"status":1,"url":"$legacyUrl","fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
                    }
                },
                cookieProvider = { LinkedHashMap(baseCookie).apply { put("vip_token", "fixture-vip-token") } },
            )
            val result = resolver.resolveSongUrl(HASH_UPPER, ALBUM_AUDIO_ID, ALBUM_ID, "128")
            assertEquals(listOf("/v6/priv_url", "/v5/url"), seenPaths)
            assertEquals(legacyUrl, result.getString("url"))
            assertEquals("kugou-official-playback-legacy", result.getString("source"))
            assertNotEquals(trialUrl, result.getString("url"))
        }
    }

    @Test
    fun trackerNetworkFailureFallsBackToLegacy() {
        val legacyUrl = "https://example.invalid/legacy/full.mp3"
        val seenPaths = mutableListOf<String>()
        val resolver = PlaybackResolver(
            call = { request ->
                seenPaths += request.path
                if (request.path == "/v6/priv_url") {
                    throw ApiException("network down", "NETWORK_ERROR")
                }
                response("""{"status":1,"url":"$legacyUrl","fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
            },
            cookieProvider = { LinkedHashMap(baseCookie).apply { put("vip_token", "fixture-vip-token") } },
        )
        val result = resolver.resolveSongUrl(HASH_UPPER, ALBUM_AUDIO_ID, ALBUM_ID, "128")
        assertEquals(listOf("/v6/priv_url", "/v5/url"), seenPaths)
        assertEquals(legacyUrl, result.getString("url"))
    }

    @Test
    fun whenBothPathsFailTheTrackerClassificationIsPreserved() {
        val seenPaths = mutableListOf<String>()
        val resolver = PlaybackResolver(
            call = { request ->
                seenPaths += request.path
                if (request.path == "/v6/priv_url") {
                    response("""{"status":0,"error_code":20028}""")
                } else {
                    response("{}")
                }
            },
            cookieProvider = { LinkedHashMap(baseCookie).apply { put("vip_token", "fixture-vip-token") } },
        )
        var caught: ApiException? = null
        try {
            resolver.resolveSongUrl(HASH_UPPER, ALBUM_AUDIO_ID, ALBUM_ID, "128")
        } catch (error: ApiException) {
            caught = error
        }
        assertNotNull(caught)
        assertEquals("PLAYBACK_VERIFICATION_REQUIRED", caught!!.code)
        assertEquals(listOf("/v6/priv_url", "/v5/url"), seenPaths)
    }

    @Test
    fun invalidHashFailsBeforeAnyUpstreamCall() {
        var calls = 0
        val resolver = PlaybackResolver(
            call = {
                calls++
                response("{}")
            },
            cookieProvider = { baseCookie },
        )
        var caught: ApiException? = null
        try {
            resolver.resolveSongUrl("not-a-hash", ALBUM_AUDIO_ID, ALBUM_ID, "128")
        } catch (error: ApiException) {
            caught = error
        }
        assertNotNull(caught)
        assertEquals("INVALID_TRACK", caught!!.code)
        assertEquals(400, caught.httpStatus)
        assertEquals(0, calls)
    }

    @Test
    fun unknownQualityFallsBackToStandardAndHashIsSentLowercase() {
        var seenHash: Any? = null
        val resolver = PlaybackResolver(
            call = { request ->
                seenHash = request.params["hash"]
                assertEquals("128", request.params["quality"])
                response("""{"status":1,"url":"https://example.invalid/audio/standard.mp3","fileSize":4000000,"timeLength":250,"extName":"mp3"}""")
            },
            cookieProvider = { baseCookie },
        )
        val result = resolver.resolveSongUrl(HASH_UPPER, "not-a-number", "", "ultra")
        assertEquals(HASH_LOWER, seenHash)
        assertEquals("https://example.invalid/audio/standard.mp3", result.getString("url"))
    }
}
