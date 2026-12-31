package com.cleartune.music.apple.embedded

import com.cleartune.music.apple.SongDisplayText
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.truncate

/**
 * Field normalisation for KuGou catalogue payloads. Ported one-to-one from
 * the former Node BFF so both raw upstream variants map to the same app
 * models.
 */
internal object KugouNormalize {
    fun cleanText(value: Any?, fallback: String = ""): String {
        if (value == null || value == JSONObject.NULL) return fallback
        val text = value.toString().replace(Regex("\\s+"), " ").trim()
        return text.ifEmpty { fallback }
    }

    /** Preserve paragraph breaks in upstream introductions while trimming noisy whitespace around each line. */
    private fun multiLineText(value: Any?): String {
        if (value == null || value == JSONObject.NULL) return ""
        return value.toString()
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.replace(Regex("[\\t \\u3000]+"), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    fun numberValue(value: Any?): Double? = when (value) {
        null, JSONObject.NULL -> null
        is Number -> value.toDouble()
        is String -> value.trim().toDoubleOrNull()
        is Boolean -> if (value) 1.0 else 0.0
        else -> null
    }

    fun toSafeLong(value: Any?, fallback: Long = 0L): Long {
        val number = numberValue(value) ?: return fallback
        if (!number.isFinite()) return fallback
        return truncate(number).toLong()
    }

    fun toSafeInt(value: Any?, fallback: Int = 0): Int {
        val number = numberValue(value) ?: return fallback
        if (!number.isFinite()) return fallback
        return truncate(number).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    }

    /** JavaScript truthiness for JSON values, used by `a || b || c` chains. */
    fun truthy(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is Boolean -> value
        is Number -> value.toDouble() != 0.0 && !value.toDouble().isNaN()
        is String -> value.isNotEmpty()
        else -> true
    }

    fun pick(item: JSONObject?, vararg keys: String): Any? {
        if (item == null) return null
        for (key in keys) {
            val value = item.opt(key)
            if (truthy(value)) return value
        }
        return null
    }

    private val sizePlaceholder = Regex("\\{size\\}", RegexOption.IGNORE_CASE)

    fun normalizeCover(raw: Any?): String {
        var url = cleanText(raw)
        if (url.isEmpty()) return ""
        if (url.startsWith("//")) url = "https:$url"
        if (url.startsWith("http://")) url = "https://${url.substring(7)}"
        if (!url.startsWith("https://", ignoreCase = true)) return ""
        // Keep the 400px variant as the normalized baseline; the shared image
        // loader rewrites small display surfaces down to the 150px CDN variant.
        return sizePlaceholder.replace(url, "400")
    }

    /** First alias that yields a real http(s) cover; invalid/relative values fall through. */
    fun firstNormalizedCover(item: JSONObject?, vararg keys: String): String {
        if (item == null) return ""
        for (key in keys) {
            val cover = normalizeCover(item.opt(key))
            if (cover.isNotEmpty()) return cover
        }
        return ""
    }

    /** Flatten `info`-nested rows (e.g. official listening rankings) without losing row-level counters. */
    fun mergeNestedInfo(raw: JSONObject): JSONObject {
        val info = raw.optJSONObject("info") ?: return raw
        val merged = JSONObject()
        val infoKeys = info.keys()
        while (infoKeys.hasNext()) {
            val key = infoKeys.next()
            merged.put(key, info.opt(key))
        }
        val rowKeys = raw.keys()
        while (rowKeys.hasNext()) {
            val key = rowKeys.next()
            merged.put(key, raw.opt(key))
        }
        return merged
    }

    private fun artistFromRaw(item: JSONObject): String {
        val direct = cleanText(pick(item, "author_name", "singername", "singer_name", "SingerName", "AuthorName"))
        if (direct.isNotEmpty()) return direct
        for (key in listOf("Singers", "singerinfo", "singers")) {
            val array = item.optJSONArray(key) ?: continue
            val names = mutableListOf<String>()
            for (index in 0 until array.length()) {
                val singer = array.optJSONObject(index) ?: continue
                val name = if (key == "singerinfo") cleanText(pick(singer, "name", "singername")) else cleanText(singer.opt("name"))
                if (name.isNotEmpty()) names += name
            }
            if (names.isNotEmpty()) return names.joinToString(" / ")
        }
        val filename = cleanText(item.opt("filename"))
        if (filename.contains(" - ")) return cleanText(filename.substringBefore(" - "), "未知歌手")
        return "未知歌手"
    }

    private val NUMERIC_ARTIST_ID = Regex("^\\d{1,20}$")

    /** Upstream artist ids are positive numeric strings; empty/zero/non-numeric values are ignored. */
    private fun validArtistId(value: Any?): String {
        if (value == null || value == JSONObject.NULL) return ""
        val text = when (value) {
            is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { validArtistId(value.opt(it)) }.orEmpty()
            is JSONObject -> ""
            else -> cleanText(value)
        }
        if (!NUMERIC_ARTIST_ID.matches(text) || text.all { it == '0' }) return ""
        return text
    }

    private val SONG_ARTIST_ID_KEYS = listOf(
        "author_id", "AuthorId", "AuthorID", "authorid",
        "singerid", "singer_id", "SingerId", "SingerID",
        "artist_id", "artistId", "ArtistId",
    )

    private val SONG_ARTIST_ARRAY_KEYS = listOf("Singers", "singerinfo", "singers", "authors", "author")

    /**
     * The primary artist id carried by a song row, when the upstream shape
     * includes one (`author_id` on most catalogue rows, or the first entry of
     * `Singers`/`singerinfo`). Never takes the song's own `id`.
     */
    private fun artistIdFromRaw(item: JSONObject): String {
        for (key in SONG_ARTIST_ID_KEYS) {
            val id = validArtistId(item.opt(key))
            if (id.isNotEmpty()) return id
        }
        for (key in SONG_ARTIST_ARRAY_KEYS) {
            val array = item.optJSONArray(key) ?: continue
            for (index in 0 until array.length()) {
                val singer = array.optJSONObject(index) ?: continue
                val id = validArtistId(pick(singer, "author_id", "AuthorId", "AuthorID", "id", "ID", "singerid", "singer_id", "SingerId", "SingerID", "artist_id"))
                if (id.isNotEmpty()) return id
            }
        }
        return ""
    }

    /** Case/whitespace-insensitive name key for confirming an exact artist-name match. */
    fun artistNameKey(value: String): String = cleanText(value)
        .replace("<em>", "", ignoreCase = true)
        .replace("</em>", "", ignoreCase = true)
        .lowercase(Locale.ROOT)
        .filterNot { it.isWhitespace() }

    /**
     * First upstream artist row whose name equals [query] exactly after
     * [artistNameKey] normalisation and whose id is a usable positive number.
     * Preserves upstream ranking order; never substitutes a different artist.
     */
    fun pickExactArtist(rows: List<JSONObject>, query: String): JSONObject? {
        val target = artistNameKey(query)
        if (target.isEmpty()) return null
        for (row in rows) {
            val artist = normalizeArtist(row)
            if (validArtistId(artist.opt("id")).isEmpty()) continue
            if (artistNameKey(artist.optString("name")) == target) return artist
        }
        return null
    }

    /**
     * `/v1/album_audio/lite` nests the playable identity under base/audio_info
     * and album_info. Flatten only that album-track shape; other catalogue
     * payloads already carry these fields at the top level.
     */
    private fun flattenAlbumTrack(raw: JSONObject): JSONObject {
        val base = raw.optJSONObject("base") ?: return raw
        val audio = raw.optJSONObject("audio_info") ?: JSONObject()
        val album = raw.optJSONObject("album_info") ?: JSONObject()
        val trans = raw.optJSONObject("trans_param") ?: JSONObject()
        return JSONObject().apply {
            put("songname", pick(base, "audio_name"))
            put("author_name", pick(base, "author_name"))
            put("author_id", pick(base, "author_id", "AuthorId", "authorid") ?: pick(raw, "author_id"))
            pick(base, "singerinfo")?.let { put("singerinfo", it) }
            put("album_name", pick(album, "album_name"))
            put("album_id", pick(base, "album_id"))
            put("audio_id", pick(base, "audio_id"))
            put("album_audio_id", pick(base, "album_audio_id"))
            put("hash", pick(audio, "hash", "hash_128"))
            put("timelength", pick(audio, "duration", "duration_128"))
            put("sizable_cover", pick(album, "cover") ?: pick(trans, "union_cover"))
        }
    }

    fun normalizeSong(raw: JSONObject?): JSONObject {
        val item = flattenAlbumTrack(raw ?: JSONObject())
        val audioInfo = item.optJSONObject("audio_info")
        var durationMs = toSafeLong(
            pick(item, "timelength", "timelen", "time_length", "Duration", "duration"),
            0L,
        )
        if (durationMs > 0 && durationMs < 10000) durationMs *= 1000
        else if (durationMs == 0L) {
            val fallback = pick(
                item,
                "timelength_320",
                "timelength_flac",
            ) ?: pick(audioInfo, "duration_128", "duration_320", "duration_flac")
            durationMs = toSafeLong(fallback, 0L)
        }

        val hashSource = pick(item, "hash", "FileHash")
            ?: pick(audioInfo, "hash_128")
            ?: item.optJSONObject("deprecated")?.opt("hash")
        val hash = cleanText(hashSource).uppercase()
        var artist = artistFromRaw(item)
        var title = cleanText(
            pick(item, "songname", "audio_name", "SongName", "official_songname", "name", "FileName", "filename"),
            "未知歌曲",
        )
        // KuGou cloud playlists (`/v4/get_list_all_file_v3`) label a row only by the
        // collected file name (`name` = "歌手 - 歌名.mp3") plus `singerinfo`; delisted
        // rows can have an empty singer name and keep the artist only in the prefix.
        val parsedName = SongDisplayText.parseFileName(title, artist)
        if (parsedName != null) {
            title = parsedName.title.ifEmpty { title }
            parsedName.artistFromFile?.let { artist = it }
        } else if (artist != "未知歌手" && title.startsWith("$artist - ")) {
            title = cleanText(title.substring(artist.length + 3), title)
        }
        val albumInfo = item.optJSONObject("album_info") ?: item.optJSONObject("albuminfo") ?: JSONObject()
        val album = cleanText(
            pick(item, "album_name", "albumname", "albumName", "AlbumName")
                ?: pick(albumInfo, "album_name", "name"),
        )
        val cover = firstNormalizedCover(
            item,
            "sizable_cover",
            "album_sizable_cover",
            "cover",
            "imgurl",
            "img_url",
            "cover_url",
            "image",
            "img",
            "album_cover",
            "album_img",
            "AlbumImage",
            "Image",
            "pic",
            "banner7url",
        ).ifEmpty {
            firstNormalizedCover(albumInfo, "sizable_cover", "album_sizable_cover", "cover", "imgurl", "img_url")
        }.ifEmpty {
            firstNormalizedCover(item.optJSONObject("trans_param"), "union_cover", "cover")
        }
        val audioId = cleanText(pick(item, "album_audio_id", "mixsongid", "audio_id", "MixSongID", "AudioID"))
        val albumId = cleanText(pick(item, "album_id", "AlbumID"))
        val id = hash.ifEmpty { cleanText(pick(item, "songid", "audio_id", "mixsongid"), "unknown") }
        return JSONObject().apply {
            put("id", id)
            put("title", title)
            put("artist", artist)
            put("album", album)
            put("hash", hash)
            put("coverUrl", cover)
            put("durationMs", durationMs)
            put("audioId", audioId)
            put("albumId", albumId)
            put("artistId", artistIdFromRaw(item))
        }
    }

    fun normalizeProfile(body: JSONObject): JSONObject {
        val data = body.optJSONObject("data") ?: JSONObject()
        return JSONObject().apply {
            put("nickname", cleanText(pick(data, "nickname", "user_name", "nick_name", "username"), "酷狗用户"))
            put("avatarUrl", firstNormalizedCover(data, "pic", "picture", "headimg", "headimgurl", "avatar"))
            put("userId", cleanText(pick(data, "userid", "user_id", "kugouid")))
        }
    }

    fun normalizeArtist(raw: JSONObject?): JSONObject {
        val item = raw ?: JSONObject()
        return JSONObject().apply {
            put("id", cleanText(pick(item, "AuthorId", "author_id", "authorid", "singerid", "singer_id", "SingerId", "artist_id", "artistId", "id")))
            put("name", cleanText(pick(item, "AuthorName", "author_name", "singername", "singer_name", "artist_name", "name"), "未知歌手"))
            put("avatarUrl", firstNormalizedCover(item, "Avatar", "avatar", "avatar_url", "FirstFrameImage", "sizable_avatar", "sizable_avatar_url"))
            put("songCount", toSafeInt(pick(item, "AudioCount", "audio_count", "song_count"), 0))
            put("albumCount", toSafeInt(pick(item, "AlbumCount", "album_count"), 0))
            put("fansCount", toSafeLong(pick(item, "FansNum", "fans_num", "fansnums"), 0L))
            put("description", multiLineText(pick(item, "intro", "description", "short_intro")))
        }
    }

    private val ALBUM_ARTIST_ID_KEYS = listOf(
        "author_id", "AuthorId", "AuthorID", "authorid",
        "singerid", "singer_id", "SingerId", "SingerID", "artist_id", "artistId", "ArtistId",
    )

    /** Album artist id used by the album-collection write; never the album's own id. */
    private fun albumArtistId(item: JSONObject): String {
        for (key in ALBUM_ARTIST_ID_KEYS) {
            val id = validArtistId(item.opt(key))
            if (id.isNotEmpty()) return id
        }
        for (key in listOf("authors", "author", "singers", "singerinfo")) {
            val value = item.opt(key) ?: continue
            val entries = when (value) {
                is JSONArray -> (0 until value.length()).mapNotNull { value.optJSONObject(it) }
                is JSONObject -> listOf(value)
                else -> emptyList()
            }
            for (entry in entries) {
                val id = validArtistId(
                    pick(entry, "author_id", "AuthorId", "AuthorID", "authorid", "id", "ID", "singerid", "singer_id", "SingerId", "SingerID", "artist_id"),
                )
                if (id.isNotEmpty()) return id
            }
        }
        return ""
    }

    fun normalizeAlbum(raw: JSONObject?): JSONObject {
        val item = raw ?: JSONObject()
        return JSONObject().apply {
            put("id", cleanText(pick(item, "albumid", "album_id", "id")))
            put("title", cleanText(pick(item, "albumname", "album_name", "title"), "未知专辑"))
            put("artist", cleanText(pick(item, "singer", "author_name", "singername"), "未知歌手"))
            put("artistId", albumArtistId(item))
            put(
                "coverUrl",
                firstNormalizedCover(
                    item,
                    "sizable_cover",
                    "album_sizable_cover",
                    "imgurl",
                    "img_url",
                    "cover_url",
                    "img",
                    "cover",
                    "album_cover",
                ),
            )
            put("songCount", toSafeInt(pick(item, "songcount", "song_count"), 0))
            put("publishDate", cleanText(pick(item, "publish_time", "publish_date")))
            put("description", multiLineText(pick(item, "intro", "description", "short_intro")))
        }
    }

    /**
     * The list endpoint's `songinfo` rows are display-only previews: they carry
     * names and cover art but no hash. Keep them separate from playable [Song]s.
     */
    private fun normalizeChartPreview(raw: JSONObject): JSONObject? {
        val full = cleanText(raw.opt("songname"))
        var title = cleanText(pick(raw, "name", "songname"))
        var artist = cleanText(pick(raw, "author", "author_name", "singername"))
        if (full.contains(" - ")) {
            val prefix = cleanText(full.substringBefore(" - "))
            val suffix = cleanText(full.substringAfter(" - "))
            if (title.isEmpty() || title == full) title = suffix
            if (artist.isEmpty()) artist = prefix
        }
        if (title.isEmpty() || title == " - ") return null
        val trans = raw.optJSONObject("trans_param")
        val cover = firstNormalizedCover(raw, "album_cover", "cover")
            .ifEmpty { firstNormalizedCover(trans, "union_cover") }
        return JSONObject().apply {
            put("title", title)
            put("artist", artist)
            put("coverUrl", cover)
        }
    }

    fun normalizeChart(raw: JSONObject?): JSONObject {
        val item = raw ?: JSONObject()
        val extra = item.optJSONObject("extra")?.optJSONObject("resp")
        val rankTags = extra?.optJSONArray("rank_tag")
        val newBadge = cleanText((0 until (rankTags?.length() ?: 0)).firstNotNullOfOrNull { index ->
            rankTags?.optJSONObject(index)?.let { tag -> pick(tag, "desc", "name") }
        })
        val previews = JSONArray()
        val songInfo = item.optJSONArray("songinfo")
        if (songInfo != null) {
            for (index in 0 until songInfo.length()) {
                val preview = songInfo.optJSONObject(index)?.let(::normalizeChartPreview) ?: continue
                previews.put(preview)
                if (previews.length() == 3) break
            }
        }
        return JSONObject().apply {
            put("id", cleanText(pick(item, "rankid", "rank_id", "id")))
            put("title", cleanText(pick(item, "rankname", "rank_name", "name"), "排行榜"))
            put("coverUrl", firstNormalizedCover(item, "album_img_9", "img_9", "imgurl", "cover"))
            put("updateFrequency", cleanText(pick(item, "update_frequency", "updateFrequency")))
            put("description", cleanText(pick(item, "intro")).take(300))
            put("playCount", toSafeLong(pick(item, "play_times", "play_count"), 0L))
            put("category", toSafeInt(pick(item, "classify", "category"), 0))
            put("newBadge", newBadge)
            put("previewSongs", previews)
        }
    }

    fun normalizePlaylist(raw: JSONObject?, includePicFallback: Boolean = true): JSONObject {
        val item = raw ?: JSONObject()
        val tags = mutableListOf<String>()
        val rawTags = item.opt("tags")
        if (rawTags is JSONArray) {
            for (index in 0 until rawTags.length()) {
                val tag = rawTags.opt(index)
                val name = when (tag) {
                    is JSONObject -> cleanText(tag.opt("tag_name"))
                    else -> cleanText(tag)
                }
                if (name.isNotEmpty()) tags += name
            }
        } else {
            cleanText(rawTags).split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { tags += it }
        }
        val creator = pick(item, "nickname", "list_create_username", "username")
        val trackCount = pick(item, "song_count", "count", "songcount", "percount")
        // `/v2/special_recommend` sets `pic` to the creator's avatar; only
        // list_info/account rows use `pic` as the playlist cover.
        val cover = if (includePicFallback) {
            firstNormalizedCover(
                item,
                "imgurl",
                "flexible_cover",
                "sizable_cover",
                "cover",
                "pic",
                "cover_url",
                "img_url",
                "imgurl2",
                "image",
                "img",
                "coverUrl",
                "ImgUrl",
            )
        } else {
            firstNormalizedCover(
                item,
                "imgurl",
                "flexible_cover",
                "sizable_cover",
                "cover",
                "cover_url",
                "img_url",
                "imgurl2",
                "image",
                "img",
                "coverUrl",
                "ImgUrl",
            )
        }
        return JSONObject().apply {
            put("id", cleanText(pick(item, "global_collection_id", "global_collection_id_str", "specialid")))
            put("title", cleanText(pick(item, "specialname", "name", "list_name"), "精选歌单"))
            put("coverUrl", cover)
            put("creator", cleanText(creator, "酷狗音乐"))
            put("description", cleanText(pick(item, "intro")).take(300))
            put("playCount", toSafeLong(pick(item, "play_count", "play_times", "heat"), 0L))
            put("trackCount", toSafeInt(trackCount, 0))
            put("tags", JSONArray(tags.take(4)))
        }
    }

    fun normalizeHotGroups(body: JSONObject): JSONArray {
        val data = body.opt("data")
        val groups: List<JSONObject> = if (data is JSONArray) {
            (0 until data.length()).mapNotNull { data.optJSONObject(it) }
        } else if (data is JSONObject) {
            val list = data.optJSONArray("list")
            if (list != null) (0 until list.length()).mapNotNull { list.optJSONObject(it) } else emptyList()
        } else {
            emptyList()
        }
        val result = JSONArray()
        for (group in groups) {
            val keywords = JSONArray()
            val rawKeywords = group.optJSONArray("keywords") ?: JSONArray()
            for (index in 0 until rawKeywords.length()) {
                val entry = rawKeywords.opt(index)
                val word = when (entry) {
                    is String -> cleanText(entry)
                    is JSONObject -> cleanText(KugouNormalize.pick(entry, "keyword", "word"))
                    else -> cleanText(entry)
                }
                if (word.isNotEmpty()) keywords.put(word)
            }
            if (keywords.length() > 0) {
                result.put(
                    JSONObject().apply {
                        put("name", cleanText(group.opt("name"), "热门搜索"))
                        put("keywords", keywords)
                    },
                )
            }
        }
        return result
    }

    fun jsonArrayOfStrings(values: List<String>): JSONArray = JSONArray().apply { values.forEach { put(it) } }

    /**
     * Picks a real cover from official search rows only when the row is the
     * same recording: exact normalised title, matching artist token and a
     * duration within 5 seconds when both sides report one. Returns "" when no
     * row qualifies so a missing cover stays an honest placeholder rather than
     * borrowing an unrelated version's artwork.
     */
    fun matchSearchCover(title: String, artist: String, durationMs: Long, rows: List<JSONObject>): String {
        val targetTitle = matchKey(title)
        val targetArtist = matchKey(artist)
        if (targetTitle.isEmpty() || targetArtist.isEmpty()) return ""
        val targetTokens = artistTokens(artist)
        for (raw in rows) {
            val candidate = normalizeSong(raw)
            val cover = candidate.optString("coverUrl")
            if (cover.isEmpty()) continue
            if (matchKey(candidate.optString("title")) != targetTitle) continue
            val candidateArtist = matchKey(candidate.optString("artist"))
            val candidateTokens = artistTokens(candidate.optString("artist"))
            val artistMatches = candidateArtist == targetArtist ||
                targetArtist in candidateTokens ||
                (targetTokens.isNotEmpty() && targetTokens.all { it in candidateTokens })
            if (!artistMatches) continue
            val candidateDuration = candidate.optLong("durationMs", 0L)
            if (durationMs > 0L && (candidateDuration <= 0L || abs(candidateDuration - durationMs) > 5000L)) continue
            return cover
        }
        return ""
    }

    private fun matchKey(value: String): String =
        value.lowercase(Locale.ROOT).replace(Regex("[\\s\\u3000]+"), "").trim()

    private fun artistTokens(value: String): Set<String> =
        value.split(Regex("[/、,，&＆;；|]+"))
            .map(::matchKey)
            .filter { it.isNotEmpty() }
            .toSet()
}
