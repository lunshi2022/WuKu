package com.cleartune.music.apple

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateRulesTest {
    @Test
    fun manifestParsesVersionAssetAndNotes() {
        val sha = "a".repeat(64)
        val info = parseUpdateManifest(
            """
            {
              "versionCode": 12,
              "versionName": "v2.9.0",
              "apkUrl": "https://github.com/lunshi2022/WuKu/releases/download/v2.9.0/wuku-2.9.0.apk",
              "sizeBytes": 66000000,
              "sha256": "$sha",
              "releasePageUrl": "https://github.com/lunshi2022/WuKu/releases/tag/v2.9.0",
              "releaseNotes": ["修复播放问题", "优化更新体验"]
            }
            """.trimIndent(),
        )
        assertNotNull(info)
        assertEquals(12L, info!!.versionCode)
        assertEquals("2.9.0", info.versionName)
        assertEquals(66_000_000L, info.apkSizeBytes)
        assertEquals(sha, info.sha256)
        assertEquals(listOf("修复播放问题", "优化更新体验"), info.releaseNotes)
        assertTrue(info.apkUrl!!.endsWith("wuku-2.9.0.apk"))
    }

    @Test
    fun manifestRejectsInsecureOrIncompleteData() {
        assertNull(parseUpdateManifest(""))
        assertNull(parseUpdateManifest("""{"versionCode":0,"versionName":"2.9.0"}"""))
        assertNull(parseUpdateManifest("""{"versionCode":12,"versionName":""}"""))
        val info = parseUpdateManifest(
            """{"versionCode":12,"versionName":"2.9.0","apkUrl":"http://example.com/a.apk","sha256":"bad"}""",
        )
        assertNotNull(info)
        assertNull(info!!.apkUrl)
        assertNull(info.sha256)
        assertEquals(WUKU_UPDATE_RELEASES_PAGE, info.releasePageUrl)
    }

    @Test
    fun gitHubReleaseParsesTagBodyAndApkAsset() {
        val info = parseGitHubRelease(
            """
            {
              "tag_name": "v2.9.0",
              "name": "无酷 v2.9.0",
              "body": "## 更新内容\n- 新增功能 A\n- 修复问题 B\n",
              "html_url": "https://github.com/lunshi2022/WuKu/releases/tag/v2.9.0",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10},
                {"name": "wuku-2.9.0.apk", "browser_download_url": "https://github.com/lunshi2022/WuKu/releases/download/v2.9.0/wuku-2.9.0.apk", "size": 12345, "digest": "sha256:${"b".repeat(64)}"}
              ]
            }
            """.trimIndent(),
        )
        assertNotNull(info)
        assertEquals("2.9.0", info!!.versionName)
        assertEquals(0L, info.versionCode)
        assertEquals(12_345L, info.apkSizeBytes)
        assertEquals("b".repeat(64), info.sha256)
        assertTrue(info.releaseNotes.contains("更新内容"))
        assertTrue(info.releaseNotes.contains("新增功能 A"))
        assertTrue(info.apkUrl!!.endsWith(".apk"))
    }

    @Test
    fun gitHubReleaseIgnoresDraftPrereleaseAndNonHttps() {
        assertNull(parseGitHubRelease("""{"tag_name":"v2.9.0","draft":true}"""))
        assertNull(parseGitHubRelease("""{"tag_name":"v2.9.0","prerelease":true}"""))
        val info = parseGitHubRelease(
            """{"tag_name":"v2.9.0","assets":[{"name":"a.apk","browser_download_url":"http://example.com/a.apk"}]}""",
        )
        assertNotNull(info)
        assertNull(info!!.apkUrl)
    }

    @Test
    fun versionComparisonHandlesMultiDigitSegments() {
        assertTrue(isNewerVersionName("2.10.0", "2.9.9"))
        assertTrue(isNewerVersionName("v2.8.1", "2.8.0"))
        assertFalse(isNewerVersionName("2.8.0", "2.8.0"))
        assertFalse(isNewerVersionName("2.7.9", "2.8.0"))
        assertEquals(0, compareVersionNames("v2.8", "2.8.0"))
    }

    @Test
    fun newerUpdatePrefersManifestVersionCode() {
        val manifest = AppUpdateInfo(versionCode = 12L, versionName = "9.9.9")
        assertTrue(isNewerUpdate(manifest, currentVersionCode = 11L, currentVersionName = "2.8.0"))
        val sameBuild = AppUpdateInfo(versionCode = 11L, versionName = "2.8.0")
        assertFalse(isNewerUpdate(sameBuild, currentVersionCode = 11L, currentVersionName = "2.8.0"))
        val releaseOnly = AppUpdateInfo(versionCode = 0L, versionName = "2.9.0")
        assertTrue(isNewerUpdate(releaseOnly, currentVersionCode = 11L, currentVersionName = "2.8.0"))
        val olderRelease = AppUpdateInfo(versionCode = 0L, versionName = "2.7.0")
        assertFalse(isNewerUpdate(olderRelease, currentVersionCode = 11L, currentVersionName = "2.8.0"))
    }

    @Test
    fun autoCheckRespectsThrottleWindow() {
        val now = 1_000_000_000L
        assertTrue(shouldAutoCheckUpdate(null, now))
        assertTrue(shouldAutoCheckUpdate(now + 1, now))
        assertFalse(shouldAutoCheckUpdate(now - 60_000L, now))
        assertTrue(
            shouldAutoCheckUpdate(
                now - WUKU_UPDATE_AUTO_CHECK_INTERVAL_MS,
                now,
            ),
        )
    }

    @Test
    fun releaseNotesStripMarkdownMarkers() {
        val notes = parseReleaseNotes(
            """
            # 重要更新
            - **修复** 播放卡顿
            1. 新增功能
            ---
            ```
            code
            ```
            """.trimIndent(),
        )
        assertEquals(listOf("重要更新", "修复 播放卡顿", "新增功能"), notes)
    }

    @Test
    fun mirrorUrlsKeepDirectFirstAndMirrorGithubOnly() {
        val apk = "https://github.com/lunshi2022/WuKu/releases/download/v2.8.0/wuku-2.8.0.apk"
        val urls = updateMirrorUrls(apk)
        assertEquals(1 + WUKU_UPDATE_MIRROR_PREFIXES.size, urls.size)
        assertEquals(apk, urls.first())
        assertTrue(urls.drop(1).all { it.endsWith(apk) && it.startsWith("https://") })
        val external = "https://example.com/wuku.apk"
        assertEquals(listOf(external), updateMirrorUrls(external))
    }

    @Test
    fun sizeFormattingIsReadable() {
        assertEquals("1 KB", formatUpdateSize(512))
        assertEquals("1.0 MB", formatUpdateSize(1024L * 1024L))
        assertEquals("62.7 MB", formatUpdateSize((62.7 * 1024 * 1024).toLong()))
    }
}
