package com.cleartune.music.apple

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Reads the public update manifest, falling back to the GitHub Releases API. */
internal object AppUpdateRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun fetchLatest(userAgent: String): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val manifest = updateMirrorUrls(WUKU_UPDATE_MANIFEST_URL).firstNotNullOfOrNull { url ->
            fetchJson(url, "application/json", userAgent)?.let(::parseUpdateManifest)
        }
        manifest ?: updateMirrorUrls(WUKU_UPDATE_RELEASES_API).firstNotNullOfOrNull { url ->
            fetchJson(url, "application/vnd.github+json", userAgent)?.let(::parseGitHubRelease)
        }
    }

    private fun fetchJson(url: String, accept: String, userAgent: String): String? = try {
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", userAgent)
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                null
            } else {
                val text = response.peekBody(256L * 1024L).string()
                text.takeIf { it.isNotBlank() }
            }
        }
    } catch (_: Exception) {
        null
    }
}

/** Small non-sensitive preferences: only check timestamps and skipped version names. */
internal class AppUpdatePreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("wuku_app_update_v1", Context.MODE_PRIVATE)

    var lastSuccessfulCheckAtMs: Long?
        get() = prefs.getLong(KEY_LAST_CHECK, -1L).takeIf { it >= 0L }
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK, value ?: -1L).apply()
        }

    var skippedVersionName: String?
        get() = prefs.getString(KEY_SKIPPED_VERSION, null)
        set(value) {
            prefs.edit().putString(KEY_SKIPPED_VERSION, value).apply()
        }

    private companion object {
        const val KEY_LAST_CHECK = "last_successful_check_at_ms"
        const val KEY_SKIPPED_VERSION = "skipped_version_name"
    }
}

/** Downloads the public release APK into cache and hands it to the system installer. */
internal object AppUpdateInstaller {
    private const val MAX_ATTEMPTS_PER_SOURCE = 3
    private const val CHUNK_SIZE = 2L * 1024L * 1024L

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun download(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Float, Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val apkUrl = info.apkUrl ?: throw IOException("没有可下载的安装包")
        if (!apkUrl.startsWith("https://")) throw IOException("安装包地址不安全")
        val safeVersion = info.versionName.filter { it.isLetterOrDigit() || it == '.' || it == '-' || it == '_' }
            .ifBlank { "latest" }
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "wuku-$safeVersion.apk")
        val expectedSize = info.apkSizeBytes?.takeIf { it > 0L }
        val expectedSha = info.sha256
        // Tie the resume file to this APK's identity so a rebuilt release with
        // the same version name can never append onto an older partial file.
        val contentKey = (expectedSha ?: expectedSize?.toString() ?: "apk").take(12)
        val temp = File(dir, "wuku-$safeVersion-$contentKey.apk.part")
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part") && file.name != temp.name) file.delete()
            if (file.name.endsWith(".apk") && file.name != target.name) file.delete()
        }
        if (temp.exists() && expectedSize != null && temp.length() > expectedSize) temp.delete()
        if (target.isFile && target.length() == expectedSize &&
            (expectedSha.isNullOrBlank() || sha256Hex(target).equals(expectedSha, ignoreCase = true))
        ) {
            onProgress(1f, target.length())
            return@withContext target
        }

        val sources = updateMirrorUrls(apkUrl)
        var lastError: IOException? = null
        for (sourceUrl in sources) {
            var attempt = 0
            while (attempt < MAX_ATTEMPTS_PER_SOURCE) {
                attempt++
                try {
                    if (expectedSize != null) {
                        downloadChunks(sourceUrl, info, temp, expectedSize, onProgress)
                    } else {
                        downloadFull(sourceUrl, info, temp, onProgress)
                    }
                    val actualSize = temp.length()
                    if (expectedSize != null && actualSize != expectedSize) {
                        if (actualSize > expectedSize) temp.delete()
                        throw IOException(
                            if (actualSize > expectedSize) "安装包大小校验失败" else "下载未完成",
                        )
                    }
                    if (!expectedSha.isNullOrBlank() && !sha256Hex(temp).equals(expectedSha, ignoreCase = true)) {
                        temp.delete()
                        throw IOException("安装包完整性校验失败")
                    }
                    if (target.exists()) target.delete()
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                    onProgress(1f, target.length())
                    return@withContext target
                } catch (error: IOException) {
                    lastError = error
                    if (error.message?.contains("校验失败") == true) temp.delete()
                    if (temp.exists() && expectedSize != null && temp.length() > expectedSize) temp.delete()
                    val progress = if (expectedSize != null) {
                        (temp.length().toFloat() / expectedSize.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    onProgress(progress, temp.length())
                    if (attempt < MAX_ATTEMPTS_PER_SOURCE) {
                        kotlinx.coroutines.delay(800L * attempt)
                    }
                }
            }
        }
        throw lastError ?: IOException("下载失败，请检查网络后重试")
    }

    /**
     * Downloads the file in short HTTP Range chunks so a flaky connection only
     * loses the current chunk; the next attempt resumes from the bytes already
     * written to [temp]. Falls back to a single stream when a mirror ignores
     * Range on the first chunk.
     */
    private fun downloadChunks(
        url: String,
        info: AppUpdateInfo,
        temp: File,
        total: Long,
        onProgress: (Float, Long) -> Unit,
    ) {
        var position = if (temp.exists()) temp.length() else 0L
        if (position > total) {
            temp.delete()
            position = 0L
        }
        while (position < total) {
            val end = minOf(total - 1, position + CHUNK_SIZE - 1)
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "WuKu/${info.versionName}")
                .header("Accept", "application/octet-stream")
                .header("Accept-Encoding", "identity")
                .header("Range", "bytes=$position-$end")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 416) {
                    temp.delete()
                    throw IOException("续传范围无效")
                }
                if (!response.isSuccessful) throw IOException("服务器返回 HTTP ${response.code}")
                val body = response.body ?: throw IOException("服务器没有返回安装包")
                val fullStream = response.code == 200
                if (response.code == 206) {
                    val rangeStart = parseContentRangeStart(response.header("Content-Range"))
                    if (rangeStart == null || rangeStart != position) {
                        if (rangeStart == 0L && position != 0L) {
                            temp.delete()
                        }
                        throw IOException("续传范围不匹配")
                    }
                } else if (fullStream && position != 0L) {
                    temp.delete()
                    throw IOException("服务器不支持分段续传")
                }
                val need = if (fullStream) total - position else end - position + 1
                var got = 0L
                body.byteStream().use { input ->
                    FileOutputStream(temp, position > 0L).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (got < need) {
                            val want = minOf(buffer.size.toLong(), need - got).toInt()
                            val read = input.read(buffer, 0, want)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            got += read
                            onProgress(((position + got).toFloat() / total.toFloat()).coerceIn(0f, 1f), position + got)
                        }
                    }
                }
                if (got < need) throw IOException("连接中断，正在重试")
                position += got
                if (position > total) {
                    temp.delete()
                    throw IOException("安装包大小校验失败")
                }
            }
        }
    }

    /** Single-stream fallback used only when the manifest omits the APK size. */
    private fun downloadFull(
        url: String,
        info: AppUpdateInfo,
        temp: File,
        onProgress: (Float, Long) -> Unit,
    ) {
        if (temp.exists()) temp.delete()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "WuKu/${info.versionName}")
            .header("Accept", "application/octet-stream")
            .header("Accept-Encoding", "identity")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("服务器返回 HTTP ${response.code}")
            val body = response.body ?: throw IOException("服务器没有返回安装包")
            val contentLength = body.contentLength()
            var downloaded = 0L
            var lastReported = 0L
            body.byteStream().use { input ->
                FileOutputStream(temp, false).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastReported >= 512L * 1024L) {
                            lastReported = downloaded
                            onProgress(0f, downloaded)
                        }
                    }
                }
            }
            if (contentLength > 0L && downloaded != contentLength) {
                throw IOException("连接中断，正在重试")
            }
        }
    }

    private fun parseContentRangeStart(header: String?): Long? {
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header.orEmpty()) ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context): Boolean = runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }.isSuccess

    fun installApk(context: Context, file: File): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            clipData = ClipData.newRawUri("wuku-update", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess

    fun openUrl(context: Context, url: String): Boolean = runCatching {
        if (!url.startsWith("https://")) return@runCatching false
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
