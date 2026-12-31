package com.cleartune.music.apple.embedded

import com.cleartune.music.data.ApiException
import org.json.JSONArray
import org.json.JSONObject

/** The standard-edition card whose official name is 「热门好歌精选」. */
private const val POPULAR_PICKS_CARD_ID = 3
private const val CARD_FAKE_MID = "60f7ebf1f812edbac3c63a7310001701760f"
private const val CARD_UI_INFO = "a0c35cd40af564444b5584c2754dedec"

/**
 * The endpoint has two very different response branches for card_id=3:
 * the official 15-song「热门好歌精选」card (every row has `rec_source_type=0`, plain `rec_desc`)
 * and a 30-song personalized stream (`rec_source_type=2`, `🔥…`/「全网都在单曲循环」description).
 * Only the former is the official card; the latter must never be labelled or played as it.
 */
internal object PopularPicksCardRules {
    fun isOfficialCardBatch(cardId: String, sourceTypes: List<String>): Boolean =
        cardId == POPULAR_PICKS_CARD_ID.toString() &&
            sourceTypes.isNotEmpty() &&
            sourceTypes.all { it == "0" }
}

/**
 * Reads the real songs of KuGou's 「热门好歌精选」 recommendation card.
 * Protocol mirror: `module/top_card.js`; no play/report action is sent. Different calls may return
 * a different publisher-curated batch, so no cache or persisted substitution is made here.
 */
internal fun EmbeddedBackend.popularPicks(): JSONObject {
    val cookie = requestCookie()
    val timestamp = System.currentTimeMillis()
    val payload = JSONObject().apply {
        put("appid", KugouCrypto.APP_ID)
        put("clientver", KugouCrypto.CLIENT_VER)
        put("platform", "android")
        put("clienttime", timestamp)
        put("userid", cookie["userid"]?.takeIf { it.isNotEmpty() } ?: 0)
        put("key", KugouCrypto.paramsKey(timestamp.toString()))
        put("fakem", CARD_FAKE_MID)
        put("area_code", 1)
        put("mid", cookie["KUGOU_API_MID"].orEmpty())
        put("uuid", "-")
        put("client_playlist", JSONArray())
        put("u_info", CARD_UI_INFO)
        // The official client always sends this field, even when empty. Omitting it makes the
        // upstream choose the 30-song personalized branch instead of the official card.
        put("rec_vip_info", "")
    }
    val response = call(
        KugouRequest(
            path = "/singlecardrec.service/v1/single_card_recommend",
            method = "POST",
            params = linkedMapOf(
                "card_id" to POPULAR_PICKS_CARD_ID,
                "fakem" to CARD_FAKE_MID,
                "area_code" to 1,
                "platform" to "ios",
                "module_id" to 1,
            ),
            data = payload,
            cookie = cookie,
        ),
    )
    val body = assertOk(response.body, "Popular picks")
    val data = body.optJSONObject("data")
    val rawSongs = data?.optJSONArray("song_list") ?: JSONArray()
    if (rawSongs.length() == 0) return JSONObject().put("songs", JSONArray())
    val sourceTypes = ArrayList<String>(rawSongs.length())
    for (index in 0 until rawSongs.length()) {
        val raw = rawSongs.optJSONObject(index) ?: continue
        sourceTypes += KugouNormalize.cleanText(raw.opt("rec_source_type"))
    }
    val cardId = KugouNormalize.cleanText(data?.opt("card_id"))
    if (!PopularPicksCardRules.isOfficialCardBatch(cardId, sourceTypes)) {
        throw ApiException(
            "热门好歌精选返回的并非官方卡片批次，本次不展示。",
            "POPULAR_PICKS_UNOFFICIAL_BRANCH",
            502,
        )
    }
    val songs = JSONArray()
    for (index in 0 until rawSongs.length()) {
        val raw = rawSongs.optJSONObject(index) ?: continue
        val song = KugouNormalize.normalizeSong(raw)
        // Only complete, resolvable identities may back a song tile or enter its play queue.
        if (song.optString("id").isNotBlank() && song.optString("hash").isNotBlank()) songs.put(song)
    }
    return JSONObject().put("songs", songs)
}
