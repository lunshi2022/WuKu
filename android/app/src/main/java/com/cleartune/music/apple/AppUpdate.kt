package com.cleartune.music.apple

import org.json.JSONArray
import org.json.JSONObject

/**
 * Public update endpoints for 无酷 (WuKu). The app only reads a small JSON
 * manifest from the project's public GitHub repository or the GitHub Releases
 * API; it never sends any account, cookie or playback data.
 */
const val WUKU_UPDATE_REPOSITORY = "lunshi2022/WuKu"
const val WUKU_UPDATE_MANIFEST_URL =
    "https://raw.githubusercontent.com/lunshi2022/WuKu/main/update/version.json"
const val WUKU_UPDATE_RELEASES_API =
    "https://api.github.com/repos/lunshi2022/WuKu/releases/latest"
const val WUKU_UPDATE_RELEASES_PAGE =
    "https://github.com/lunshi2022/WuKu/releases"
const val WUKU_UPDATE_AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
private const val WUKU_UPDATE_MAX_NOTES = 12

/** Public GitHub mirrors tried only when direct GitHub access fails. */
internal val WUKU_UPDATE_MIRROR_PREFIXES = listOf(
    "https://ghproxy.net/",
    "https://gh-proxy.org/",
)

/** Ordered candidate URLs: direct GitHub first, then public mirror prefixes. */
fun updateMirrorUrls(original: String): List<String> {
    val githubHosted = original.startsWith("https://github.com/") ||
        original.startsWith("https://api.github.com/") ||
        original.startsWith("https://raw.githubusercontent.com/")
    if (!githubHosted) return listOf(original)
    return listOf(original) + WUKU_UPDATE_MIRROR_PREFIXES.map { prefix -> prefix + original }
}

/** Parsed update description from either the repository manifest or GitHub Releases. */
data class AppUpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val releaseNotes: List<String> = emptyList(),
    val apkUrl: String? = null,
    val releasePageUrl: String = WUKU_UPDATE_RELEASES_PAGE,
    val apkSizeBytes: Long? = null,
    val sha256: String? = null,
    val publishedAt: String = "",
)

enum class UpdateDownloadState { IDLE, DOWNLOADING, READY, FAILED }

data class AppUpdateUi(
    val checking: Boolean = false,
    val dialogVisible: Boolean = false,
    val info: AppUpdateInfo? = null,
    val downloadState: UpdateDownloadState = UpdateDownloadState.IDLE,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val downloadedPath: String? = null,
    val error: String? = null,
)

fun normalizedVersionName(raw: String): String =
    raw.trim().removePrefix("v").removePrefix("V").trim()

internal fun versionSegments(version: String): List<Int> =
    Regex("""\d+""").findAll(normalizedVersionName(version))
        .map { it.value.toIntOrNull() ?: 0 }
        .toList()

/** Returns a positive number when [remote] is newer than [current], negative when older. */
fun compareVersionNames(remote: String, current: String): Int {
    val left = versionSegments(remote)
    val right = versionSegments(current)
    if (left.isEmpty() || right.isEmpty()) {
        return normalizedVersionName(remote).compareTo(normalizedVersionName(current), ignoreCase = true)
    }
    val length = maxOf(left.size, right.size)
    for (index in 0 until length) {
        val a = left.getOrElse(index) { 0 }
        val b = right.getOrElse(index) { 0 }
        if (a != b) return a.compareTo(b)
    }
    return 0
}

fun isNewerVersionName(remote: String, current: String): Boolean =
    compareVersionNames(remote, current) > 0

/**
 * Manifest entries carry the authoritative versionCode; GitHub release
 * fallbacks carry only a tag name, so they fall back to numeric comparison.
 */
fun isNewerUpdate(info: AppUpdateInfo, currentVersionCode: Long, currentVersionName: String): Boolean =
    if (info.versionCode > 0L) {
        info.versionCode > currentVersionCode
    } else {
        isNewerVersionName(info.versionName, currentVersionName)
    }

fun shouldAutoCheckUpdate(
    lastSuccessfulCheckAtMillis: Long?,
    nowMillis: Long,
    intervalMillis: Long = WUKU_UPDATE_AUTO_CHECK_INTERVAL_MS,
): Boolean {
    if (lastSuccessfulCheckAtMillis == null) return true
    if (nowMillis < lastSuccessfulCheckAtMillis) return true
    return nowMillis - lastSuccessfulCheckAtMillis >= intervalMillis
}

/** Normalises plain text or simple Markdown release notes into bullet lines. */
fun parseReleaseNotes(body: String): List<String> {
    val notes = ArrayList<String>()
    var inCodeBlock = false
    body.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("```")) {
            inCodeBlock = !inCodeBlock
            return@forEach
        }
        if (inCodeBlock || line.isEmpty()) return@forEach
        var cleaned = line.replace(Regex("^#{1,6}\\s*"), "")
        cleaned = cleaned.replace(Regex("^[-*+•]\\s+"), "")
        cleaned = cleaned.replace(Regex("^\\d+[.)、]\\s*"), "")
        cleaned = cleaned.replace("**", "").replace("__", "").trim()
        if (cleaned.isNotEmpty() && cleaned.any { it.isLetterOrDigit() } && notes.size < WUKU_UPDATE_MAX_NOTES) {
            notes.add(cleaned)
        }
    }
    return notes
}

private fun parseNoteArray(array: JSONArray?): List<String> {
    if (array == null) return emptyList()
    val notes = ArrayList<String>()
    for (index in 0 until array.length()) {
        val note = array.optString(index).trim()
        if (note.isNotEmpty()) {
            notes.add(note.replace("**", "").replace("__", ""))
            if (notes.size >= WUKU_UPDATE_MAX_NOTES) break
        }
    }
    return notes
}

private fun httpsUrl(raw: String?): String? {
    val value = raw?.trim().orEmpty()
    return value.takeIf { it.startsWith("https://") && it.length > "https://".length }
}

private fun validSha256(raw: String?): String? {
    val value = raw?.trim()?.removePrefix("sha256:")?.lowercase().orEmpty()
    return value.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
}

/** Parses `update/version.json` published on the repository's main branch. */
fun parseUpdateManifest(json: String): AppUpdateInfo? {
    if (json.isBlank()) return null
    return try {
        val obj = JSONObject(json)
        val versionCode = obj.optLong("versionCode", 0L)
        val versionName = normalizedVersionName(obj.optString("versionName"))
        if (versionCode <= 0L || versionName.isEmpty()) return null
        val notes = if (obj.has("releaseNotes")) {
            parseNoteArray(obj.optJSONArray("releaseNotes"))
        } else {
            parseReleaseNotes(obj.optString("notes"))
        }
        val apkUrl = httpsUrl(obj.optString("apkUrl"))
            ?: httpsUrl(obj.optString("apk_url"))
            ?: httpsUrl(obj.optString("downloadUrl"))
        val releasePage = httpsUrl(obj.optString("releasePageUrl"))
            ?: httpsUrl(obj.optString("html_url"))
            ?: WUKU_UPDATE_RELEASES_PAGE
        val sizeBytes = obj.optLong("sizeBytes", 0L).takeIf { it > 0L }
            ?: obj.optLong("apkSizeBytes", 0L).takeIf { it > 0L }
        AppUpdateInfo(
            versionCode = versionCode,
            versionName = versionName,
            releaseNotes = notes,
            apkUrl = apkUrl,
            releasePageUrl = releasePage,
            apkSizeBytes = sizeBytes,
            sha256 = validSha256(obj.optString("sha256")),
            publishedAt = obj.optString("publishedAt").trim(),
        )
    } catch (_: Exception) {
        null
    }
}

/** Parses the unauthenticated GitHub "latest release" API response. */
fun parseGitHubRelease(json: String): AppUpdateInfo? {
    if (json.isBlank()) return null
    return try {
        val obj = JSONObject(json)
        if (obj.optBoolean("draft", false) || obj.optBoolean("prerelease", false)) return null
        val versionName = normalizedVersionName(obj.optString("tag_name"))
        if (versionName.isEmpty()) return null
        var apkUrl: String? = null
        var apkSize: Long? = null
        var apkSha: String? = null
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                val url = httpsUrl(asset.optString("browser_download_url")) ?: continue
                apkUrl = url
                apkSize = asset.optLong("size", 0L).takeIf { it > 0L }
                apkSha = validSha256(asset.optString("digest"))
                break
            }
        }
        AppUpdateInfo(
            versionCode = 0L,
            versionName = versionName,
            releaseNotes = parseReleaseNotes(obj.optString("body")),
            apkUrl = apkUrl,
            releasePageUrl = httpsUrl(obj.optString("html_url")) ?: WUKU_UPDATE_RELEASES_PAGE,
            apkSizeBytes = apkSize,
            sha256 = apkSha,
            publishedAt = obj.optString("published_at").trim(),
        )
    } catch (_: Exception) {
        null
    }
}

fun formatUpdateSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb) else "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}
