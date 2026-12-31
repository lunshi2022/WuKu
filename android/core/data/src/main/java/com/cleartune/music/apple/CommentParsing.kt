package com.cleartune.music.apple

import com.cleartune.music.data.ApiException
import java.net.URI
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Text for a scalar JSON value; objects/arrays are ignored. */
internal fun JSONObject.scalarText(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key) ?: return null
    return when (value) {
        is String -> value.trim().takeIf { it.isNotEmpty() }
        is Number -> value.toString()
        else -> null
    }
}

/**
 * A real ranked row can carry `is_publish: 0` while still being a visible,
 * ordinary comment (observed on legacy/alternate audio resources), so only
 * explicit hidden flags, negative status and empty body are treated as hidden.
 */
internal fun isHiddenCommentRow(row: JSONObject): Boolean =
    row.optInt("is_hidden_cmt", 0) == 1 ||
        row.optInt("status", 0) < 0

/**
 * Comment images are only fetched over HTTPS from KuGou's own image CDNs.
 * Plain-HTTP legacy URLs are dropped instead of being upgraded blindly: the
 * observed `webimg.bssdl.kugou.com` host fails TLS certificate validation and
 * the alternate HTTPS hosts return 404 for those paths.
 */
internal fun safeCommentImageUrl(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text.length > 512) return null
    val uri = runCatching { URI(text) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (uri.rawUserInfo != null) return null
    if (uri.port != -1 && uri.port != 443) return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (host != "kugou.com" && !host.endsWith(".kugou.com")) return null
    val path = uri.rawPath.orEmpty().trim('/')
    if (path.isEmpty()) return null
    return text
}

/** Weak location label from upstream `location`; rejects URLs and control text. */
internal fun safeCommentLocation(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text.length > 24) return null
    if (text.contains("://") || text.startsWith("//")) return null
    if (text.any { it.isISOControl() }) return null
    return text
}

private fun cleanMedal(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    if (text.equals("undefined", ignoreCase = true) || text.equals("null", ignoreCase = true)) return null
    return text.take(48)
}

private fun parseCommentImages(row: JSONObject): List<CommentImageUi> {
    val array = row.optJSONArray("images") ?: return emptyList()
    val images = LinkedHashMap<String, CommentImageUi>()
    for (index in 0 until array.length()) {
        val image = array.optJSONObject(index) ?: continue
        val url = safeCommentImageUrl(image.scalarText("url")) ?: continue
        if (images.containsKey(url)) continue
        val width = image.optInt("width", 0).takeIf { it > 0 } ?: 0
        val height = image.optInt("height", 0).takeIf { it > 0 } ?: 0
        images[url] = CommentImageUi(url = url, width = width, height = height)
    }
    return images.values.toList()
}

private fun parseReplyPreviews(row: JSONObject, enabled: Boolean): List<CommentReplyPreviewUi> {
    if (!enabled) return emptyList()
    val array = row.optJSONArray("replys") ?: return emptyList()
    val previews = ArrayList<CommentReplyPreviewUi>(2)
    for (index in 0 until array.length()) {
        if (previews.size >= 2) break
        val reply = array.optJSONObject(index) ?: continue
        if (isHiddenCommentRow(reply)) continue
        val id = reply.scalarText("id") ?: continue
        val content = reply.scalarText("content") ?: continue
        previews.add(
            CommentReplyPreviewUi(
                id = id,
                authorName = reply.scalarText("user_name") ?: "酷狗用户",
                content = content,
                replyToName = reply.scalarText("puser"),
            ),
        )
    }
    return previews
}

private fun parseCommentRow(row: JSONObject, replies: Boolean): SongCommentUi? {
    if (isHiddenCommentRow(row)) return null
    val id = row.scalarText("id") ?: return null
    val content = row.scalarText("content") ?: return null
    val like = row.optJSONObject("like")
    val likeCount = (like?.scalarText("count")?.toIntOrNull() ?: like?.optInt("count", 0) ?: 0).coerceAtLeast(0)
    val replyCount = when {
        row.has("reply_num") -> row.optInt("reply_num", 0)
        else -> row.optInt("comments_num", 0)
    }.coerceAtLeast(0)
    val vipInfo = row.optJSONObject("vipinfo")
    val vip = (vipInfo?.optInt("vip_type", 0) ?: 0) > 0 || row.optInt("vip_type", 0) > 0
    val udetail = row.optJSONObject("udetail")
    val medal = cleanMedal(udetail?.scalarText("word_v3")) ?: cleanMedal(udetail?.scalarText("medal_roll_word"))
    return SongCommentUi(
        id = id,
        authorName = row.scalarText("user_name") ?: "酷狗用户",
        avatarUrl = row.scalarText("user_pic")?.takeIf { it.startsWith("https://") || it.startsWith("http://") },
        content = content,
        timeText = row.scalarText("addtime").orEmpty(),
        likeCount = likeCount,
        replyCount = replyCount,
        replyToName = if (replies) row.scalarText("puser") else null,
        images = parseCommentImages(row),
        location = safeCommentLocation(row.scalarText("location")),
        vip = vip,
        medal = medal,
        replyPreviews = parseReplyPreviews(row, enabled = !replies),
    )
}

internal object CommentParsing {
    fun parseRows(rows: JSONArray, replies: Boolean): List<SongCommentUi> = buildList {
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            add(parseCommentRow(row, replies) ?: continue)
        }
    }

    fun parsePage(
        json: JSONObject,
        replies: Boolean,
        errorMessage: String,
        errorCode: String,
        resourceId: String? = null,
    ): SongCommentsPage {
        val data = json.optJSONObject("data") ?: json
        val total = when {
            data.has("count") -> data.optInt("count", -1).takeIf { it >= 0 }
            json.has("count") -> json.optInt("count", -1).takeIf { it >= 0 }
            else -> null
        }
        val rows = data.optJSONArray("list")
            ?: data.optJSONArray("comments")
            ?: json.optJSONArray("list")
            ?: if (total == 0) JSONArray() else throw ApiException(errorMessage, errorCode, 502)
        val comments = parseRows(rows, replies = replies)
        val resolvedResourceId = resourceId
            ?: data.scalarText("childrenid")
            ?: json.scalarText("childrenid")
            ?: data.scalarText("special_child_id")
        return SongCommentsPage(
            comments = comments,
            totalCount = total,
            resourceId = resolvedResourceId,
        )
    }

    /** Root-only classify/hot-word metadata from the legacy comment list. */
    fun parseMeta(json: JSONObject): SongCommentMetaPage {
        val data = json.optJSONObject("data") ?: json
        fun arrayOf(key: String): JSONArray? = data.optJSONArray(key) ?: json.optJSONArray(key)
        val classifies = LinkedHashMap<String, CommentClassifyUi>()
        arrayOf("classify_list")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.scalarText("id") ?: continue
                val label = item.scalarText("label") ?: continue
                if (classifies.containsKey(id)) continue
                val count = item.optInt("cnt", item.optInt("count", 0)).coerceAtLeast(0)
                classifies[id] = CommentClassifyUi(id = id, label = label, count = count)
            }
        }
        val hotWords = LinkedHashMap<String, CommentHotWordUi>()
        arrayOf("hot_word_list")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val content = item.scalarText("content") ?: item.scalarText("hot_word") ?: continue
                if (hotWords.containsKey(content)) continue
                val count = item.optInt("count", 0).coerceAtLeast(0)
                hotWords[content] = CommentHotWordUi(content = content, count = count)
            }
        }
        val total = when {
            data.has("count") -> data.optInt("count", -1).takeIf { it >= 0 }
            json.has("count") -> json.optInt("count", -1).takeIf { it >= 0 }
            else -> null
        }
        return SongCommentMetaPage(
            classifies = classifies.values.toList(),
            hotWords = hotWords.values.toList(),
            totalCount = total,
        )
    }
}
