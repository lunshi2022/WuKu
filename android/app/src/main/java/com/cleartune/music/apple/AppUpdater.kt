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
        fetchJson(WUKU_UPDATE_MANIFEST_URL, "application/json", userAgent)
            ?.let(::parseUpdateManifest)
            ?: fetchJson(WUKU_UPDATE_RELEASES_API, "application/vnd.github+json", userAgent)
                ?.let(::parseGitHubRelease)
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
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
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
        val temp = File(dir, "wuku-$safeVersion.apk.part")
        if (temp.exists()) temp.delete()

        val request = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "WuKu/${info.versionName}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("服务器返回 HTTP ${response.code}")
            val body = response.body ?: throw IOException("服务器没有返回安装包")
            val contentLength = body.contentLength().takeIf { it > 0L } ?: info.apkSizeBytes ?: -1L
            var downloaded = 0L
            var lastReported = 0L
            body.byteStream().use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (contentLength > 0L) {
                            onProgress((downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f), downloaded)
                        } else if (downloaded - lastReported >= 512L * 1024L) {
                            lastReported = downloaded
                            onProgress(0f, downloaded)
                        }
                    }
                }
            }
            if (info.apkSizeBytes != null && downloaded != info.apkSizeBytes) {
                temp.delete()
                throw IOException("安装包大小校验失败（预期 ${info.apkSizeBytes} 字节，实际 $downloaded 字节）")
            }
            val expectedSha = info.sha256
            if (!expectedSha.isNullOrBlank() && !sha256Hex(temp).equals(expectedSha, ignoreCase = true)) {
                temp.delete()
                throw IOException("安装包完整性校验失败")
            }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
                temp.delete()
            }
            target
        }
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
