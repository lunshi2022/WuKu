package com.cleartune.music.apple.embedded

import com.cleartune.music.apple.CommentSort
import com.cleartune.music.data.ApiException
import com.cleartune.music.data.Song
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private const val SONG_COMMENT_CODE = "fc4be23b4e972707f36b8a828a93ba8a"
private const val COMMENT_SERVICE_ROUTER = "m.comment.service.kugou.com"

/** Hash → resolved official `mixsongid`; empty string remembers a confirmed miss. */
private val commentMixSongIdCache = ConcurrentHashMap<String, String>()

/**
 * Read-only official ranked comment list. Both tabs are provider-ranked
 * (`topliked` / `newest`) for the song's audio id and hash; the service host
 * is reached through the HTTPS gateway with an explicit router header.
 */
internal fun EmbeddedBackend.songRankedCommentsRaw(
    song: Song,
    sort: CommentSort,
    page: Int,
    pageSize: Int,
): JSONObject {
    val resourceId = commentAudioId(song)
    val hash = song.hash.trim()
    if (hash.isEmpty()) {
        throw ApiException("这首歌缺少可用的评论资源标识。", "COMMENTS_UNAVAILABLE", 404)
    }
    require(page >= 1)
    require(pageSize in 1..50)
    val cookie = requestCookie()
    val params = linkedMapOf<String, Any?>(
        "ver" to 10,
        "code" to SONG_COMMENT_CODE,
        "mixsongid" to resourceId,
        "extdata" to hash,
        "schash" to hash,
        "p" to page,
        "pagesize" to pageSize,
        "ret_relativity_label" to 1,
        "ret_images" to 1,
        "hidden_cmt" to 1,
        "reply_version" to 3,
    )
    cookie["token"]?.takeIf { it.isNotEmpty() }?.let { params["clienttoken"] = it }
    cookie["userid"]?.takeIf { it.isNotEmpty() && it != "0" }?.let { params["kugouid"] = it }
    val path = when (sort) {
        CommentSort.HOT -> "/r/v1/rank/topliked"
        CommentSort.LATEST -> "/r/v1/rank/newest"
    }
    val response = call(
        KugouRequest(
            path = path,
            method = "GET",
            params = params,
            headers = linkedMapOf("x-router" to COMMENT_SERVICE_ROUTER),
            cookie = cookie,
        ),
    )
    val body = assertOk(response.body, "ranked song comments")
    val err = KugouNormalize.numberValue(body.opt("err_code"))
    val status = KugouNormalize.numberValue(body.opt("status"))
    if ((err != null && err != 0.0) || (status != null && status != 1.0)) {
        throw ApiException("评论服务暂时没有返回可读内容，请稍后重试。", "COMMENTS_UNAVAILABLE", 502)
    }
    return body
}

/**
 * Read-only official song comment list. The request follows the public Android
 * listener contract (standard 1005/20489 profile, POST, mixsongid + song pool
 * code); it is independent of the legacy Node gateway and never logs payloads.
 */
internal fun EmbeddedBackend.songCommentsRaw(song: Song, page: Int, pageSize: Int): JSONObject {
    val resourceId = commentAudioId(song)
    require(page >= 1)
    require(pageSize in 1..50)
    val params = linkedMapOf<String, Any?>(
        "ver" to 6,
        "mixsongid" to resourceId,
        "need_show_image" to 0,
        "p" to page,
        "pagesize" to pageSize,
        "show_classify" to 1,
        "show_hotword_list" to 0,
        "extdata" to "0",
        "code" to SONG_COMMENT_CODE,
    )
    val response = call(
        KugouRequest(
            path = "/mcomment/v1/cmtlist",
            method = "POST",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "song comments")
    val err = KugouNormalize.numberValue(body.opt("err_code"))
    val status = KugouNormalize.numberValue(body.opt("status"))
    if ((err != null && err != 0.0) || (status != null && status != 1.0)) {
        throw ApiException("评论服务暂时没有返回可读内容，请稍后重试。", "COMMENTS_UNAVAILABLE", 502)
    }
    return body
}

/** Read-only floor replies for one real top-level comment. */
internal fun EmbeddedBackend.songCommentRepliesRaw(
    song: Song,
    resourceId: String,
    parentId: String,
    page: Int,
    pageSize: Int,
): JSONObject {
    val mixSongId = commentAudioId(song)
    if (resourceId.isBlank() || parentId.isBlank()) {
        throw ApiException("这条评论暂时没有可读取的回复资源。", "REPLIES_UNAVAILABLE", 404)
    }
    require(page >= 1)
    require(pageSize in 1..50)
    val params = linkedMapOf<String, Any?>(
        "ver" to 6,
        "mixsongid" to mixSongId,
        "need_show_image" to 1,
        "p" to page,
        "pagesize" to pageSize,
        "show_classify" to 1,
        "show_hotword_list" to 1,
        "extdata" to "0",
        "code" to SONG_COMMENT_CODE,
        "childrenid" to resourceId,
        "tid" to parentId,
    )
    val response = call(
        KugouRequest(
            path = "/mcomment/v1/hot_replylist",
            method = "POST",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "comment replies")
    assertCommentStatus(body, "REPLIES_UNAVAILABLE", "回复服务暂时没有返回可读内容，请稍后重试。")
    return body
}

private fun assertCommentStatus(body: JSONObject, code: String, message: String) {
    val err = KugouNormalize.numberValue(body.opt("err_code"))
    val status = KugouNormalize.numberValue(body.opt("status"))
    if ((err != null && err != 0.0) || (status != null && status != 1.0)) {
        throw ApiException(message, code, 502)
    }
}

/**
 * Official `mixsongid` for the song's comment resource. Prefers the stored
 * `audioId`; when a persisted/cloud-playlist row omitted it, resolves the
 * song's exact audio hash through the official privilege lookup once and
 * caches the answer in memory for this process.
 */
private fun EmbeddedBackend.commentAudioId(song: Song): String {
    val direct = song.audioId.trim()
    if (CommentResourceLookup.isValidId(direct)) return direct
    val hash = song.hash.trim()
    if (hash.isEmpty()) throw ApiException("这首歌缺少可用的评论资源标识。", "COMMENTS_UNAVAILABLE", 404)
    val key = hash.uppercase(Locale.ROOT)
    commentMixSongIdCache[key]?.let { cached ->
        if (CommentResourceLookup.isValidId(cached)) return cached
        throw ApiException("这首歌缺少可用的评论资源标识。", "COMMENTS_UNAVAILABLE", 404)
    }
    val request = CommentResourceLookup.buildRequest(hash, requestCookie())
        ?: throw ApiException("这首歌缺少可用的评论资源标识。", "COMMENTS_UNAVAILABLE", 404)
    val response = call(request)
    if (response.httpStatus !in 200..299) {
        throw ApiException("评论服务暂时没有返回可读内容，请稍后重试。", "COMMENTS_UNAVAILABLE", 502)
    }
    val body = assertOk(response.body, "comment resource id")
    val err = KugouNormalize.numberValue(body.opt("err_code"))
    val status = KugouNormalize.numberValue(body.opt("status"))
    if ((err != null && err != 0.0) || (status != null && status != 1.0)) {
        throw ApiException("评论服务暂时没有返回可读内容，请稍后重试。", "COMMENTS_UNAVAILABLE", 502)
    }
    val resolved = CommentResourceLookup.parseMixSongId(body, hash)
    if (commentMixSongIdCache.size > 512) commentMixSongIdCache.clear()
    commentMixSongIdCache[key] = resolved
    if (!CommentResourceLookup.isValidId(resolved)) {
        throw ApiException("这首歌缺少可用的评论资源标识。", "COMMENTS_UNAVAILABLE", 404)
    }
    return resolved
}

/**
 * Root metadata for filter chips: legacy `/mcomment/v1/cmtlist` returns the
 * official `classify_list` (e.g. 有图) and `hot_word_list` only when the rich
 * flags are enabled. A single-row page keeps the payload small; its comment
 * rows are intentionally ignored by the caller.
 */
internal fun EmbeddedBackend.songCommentMetaRaw(song: Song): JSONObject {
    val resourceId = commentAudioId(song)
    val params = linkedMapOf<String, Any?>(
        "ver" to 6,
        "mixsongid" to resourceId,
        "need_show_image" to 1,
        "p" to 1,
        "pagesize" to 1,
        "show_classify" to 1,
        "show_hotword_list" to 1,
        "extdata" to "0",
        "code" to SONG_COMMENT_CODE,
    )
    val response = call(
        KugouRequest(
            path = "/mcomment/v1/cmtlist",
            method = "POST",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "song comment meta")
    assertCommentStatus(body, "COMMENTS_UNAVAILABLE", "评论服务暂时没有返回可读内容，请稍后重试。")
    return body
}

/** Official classify-filtered list (`/mcomment/v1/cmt_classify_list`); sort 1=hot, 2=newest. */
internal fun EmbeddedBackend.songClassifiedCommentsRaw(
    song: Song,
    typeId: String,
    sort: CommentSort,
    page: Int,
    pageSize: Int,
): JSONObject {
    val resourceId = commentAudioId(song)
    val cleanTypeId = typeId.trim()
    if (cleanTypeId.isEmpty()) {
        throw ApiException("该评论分类暂时不可用。", "COMMENTS_UNAVAILABLE", 404)
    }
    require(page >= 1)
    require(pageSize in 1..50)
    val params = linkedMapOf<String, Any?>(
        "mixsongid" to resourceId,
        "need_show_image" to 1,
        "page" to page,
        "pagesize" to pageSize,
        "type_id" to cleanTypeId,
        "extdata" to "0",
        "code" to SONG_COMMENT_CODE,
        "sort_method" to if (sort == CommentSort.HOT) 1 else 2,
    )
    val response = call(
        KugouRequest(
            path = "/mcomment/v1/cmt_classify_list",
            method = "POST",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "classified song comments")
    assertCommentStatus(body, "COMMENTS_UNAVAILABLE", "评论服务暂时没有返回可读内容，请稍后重试。")
    return body
}

/** Official hot-word filtered list (`/mcomment/v1/get_hot_word`); success with count=0 has no `list`. */
internal fun EmbeddedBackend.songHotWordCommentsRaw(
    song: Song,
    hotWord: String,
    page: Int,
    pageSize: Int,
): JSONObject {
    val resourceId = commentAudioId(song)
    val cleanWord = hotWord.trim()
    if (cleanWord.isEmpty()) {
        throw ApiException("该热词暂时不可用。", "COMMENTS_UNAVAILABLE", 404)
    }
    require(page >= 1)
    require(pageSize in 1..50)
    val params = linkedMapOf<String, Any?>(
        "mixsongid" to resourceId,
        "need_show_image" to 1,
        "p" to page,
        "pagesize" to pageSize,
        "hot_word" to cleanWord,
        "extdata" to "0",
        "code" to SONG_COMMENT_CODE,
    )
    val response = call(
        KugouRequest(
            path = "/mcomment/v1/get_hot_word",
            method = "POST",
            params = params,
            cookie = requestCookie(),
        ),
    )
    val body = assertOk(response.body, "hot word song comments")
    assertCommentStatus(body, "COMMENTS_UNAVAILABLE", "评论服务暂时没有返回可读内容，请稍后重试。")
    return body
}
