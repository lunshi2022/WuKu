# 应用内更新功能（2027-01-01）

## 1. 目标与边界

- 为无酷 2.8.0 增加应用内检查更新、下载与安装能力；只读取公开 GitHub 仓库文件与 Releases 接口，不上传账号、Cookie、播放记录或任何本地数据。
- 不引入第三方更新 SDK，不修改酷狗上游协议、不触碰账号 vault。
- 参考项目只读观察更新流程，未复制源码：
  - `QsMusic/UpdateChecker.kt`：GitHub Releases API 优先，失败回退 `releases.atom` / 镜像。
  - `Samoyed-Music/AppUpdateChecker.kt`：仓库内 `update/version.json` 清单、`versionCode` 比较、12 小时节流。
  - `MeloX/MeloXUpdateClient.kt`：版本说明、下载与安装流程拆分。
- 本项目独立实现：仓库内公开清单 `update/version.json` 为第一优先；失败回退 GitHub Releases API；仍失败时提示网络错误或打开发布页。

## 2. 实现

- `android/app/.../apple/AppUpdate.kt`：纯规则与解析。
  - `parseUpdateManifest`、`parseGitHubRelease`、`parseReleaseNotes`、`isNewerUpdate`、`compareVersionNames`、`shouldAutoCheckUpdate`、`formatUpdateSize`。
  - 仅接受 `https://` 的安装包与发布页地址；SHA-256 仅接受 64 位十六进制。
- `android/app/.../apple/AppUpdater.kt`：
  - `AppUpdateRepository`：OkHttp 拉取清单/API，限制响应体大小，不记录 URL 与凭证。
  - `AppUpdatePreferences`：仅保存上次成功检查时间与被跳过的版本名（`wuku_app_update_v1`）。
  - `AppUpdateInstaller`：流式下载到 `cacheDir/updates/wuku-<version>.apk`，显示进度；校验大小与 SHA-256；通过 `FileProvider` 调起系统安装器；引导开启「安装未知应用」权限。
- `android/app/.../apple/AppUpdateDialog.kt`：版本说明、下载进度、重试/安装操作。
- `AppleViewModel`：`update: StateFlow<AppUpdateUi>`、自动检查（12 小时节流）、手动检查、下载/安装状态、授权返回后继续安装；不进入 `AppleUiState`，保持功能自包含。
- `SettingsScreen`：关于页新增「检查更新」入口与开发者信息；更新日志新增 2.8.0 条目。
- `AndroidManifest.xml`：新增 `REQUEST_INSTALL_PACKAGES` 与 `androidx.core.content.FileProvider`；`res/xml/update_paths.xml` 仅暴露 `cache/updates/`。
- 版本：`versionName 2.8.0` / `versionCode 11`（原 2.7.0 / 10）。

## 3. 清单格式

`update/version.json`：

```json
{
  "versionCode": 11,
  "versionName": "2.8.0",
  "apkUrl": "https://github.com/lunshi2022/WuKu/releases/download/v2.8.0/wuku-2.8.0.apk",
  "sizeBytes": 0,
  "sha256": "",
  "releasePageUrl": "https://github.com/lunshi2022/WuKu/releases/tag/v2.8.0",
  "releaseNotes": []
}
```

发布新版本时更新 `versionCode`、`versionName`、`apkUrl`、`sizeBytes`、`sha256` 与 `releaseNotes`。

## 4. 验证

- JVM 单测：新增 `AppUpdateRulesTest` 9 项，覆盖清单/Release 解析、非 HTTPS 拒绝、版本号比较、`versionCode` 规则、自动检查节流、Markdown 说明清理、大小格式化。
- 全模块 `testDebugUnitTest assembleDebug`：54 个测试套件 292 项全部通过（0 失败 / 0 错误 / 0 跳过）。
- 模拟器：新 APK 覆盖安装成功，冷启动进入主页，无 `AndroidRuntime` 崩溃；`versionName=2.8.0`、`versionCode=11`。
- 待验证 / 边界：真机、弱网/断网下载、系统安装器在各品牌 ROM 上的授权返回与安装流程需实测；Debug 签名不适用于正式分发。
