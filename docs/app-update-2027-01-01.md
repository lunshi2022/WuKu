# 应用内更新功能（2027-01-01）

## 1. 目标与边界

- 为无酷 2.8.0 增加应用内检查更新、下载与安装能力；只读取公开 GitHub 仓库文件与 Releases 接口，不上传账号、Cookie、播放记录或任何本地数据。
- 不引入第三方更新 SDK，不修改酷狗上游协议、不触碰账号 vault。
- 参考项目只读观察更新流程，未复制源码：
  - `QsMusic/UpdateChecker.kt`：GitHub Releases API 优先，失败回退 `releases.atom` / 镜像。
  - `Samoyed-Music/AppUpdateChecker.kt`：仓库内 `update/version.json` 清单、`versionCode` 比较、12 小时节流。
  - `MeloX/MeloXUpdateClient.kt`：版本说明、下载与安装流程拆分；GitHub 直连失败时路由到 `ghproxy.net` / `gh-proxy.org` 镜像。
- 本项目独立实现：仓库内公开清单 `update/version.json` 为第一优先；失败回退 GitHub Releases API；GitHub 直连失败时按顺序尝试公开镜像前缀 `https://ghproxy.net/` 与 `https://gh-proxy.org/`；仍失败时提示网络错误或打开发布页。

## 2. 实现

- `android/app/.../apple/AppUpdate.kt`：纯规则与解析。
  - `parseUpdateManifest`、`parseGitHubRelease`、`parseReleaseNotes`、`isNewerUpdate`、`compareVersionNames`、`shouldAutoCheckUpdate`、`formatUpdateSize`、`updateMirrorUrls`。
  - 仅接受 `https://` 的安装包与发布页地址；SHA-256 仅接受 64 位十六进制；镜像仅用于 GitHub 托管地址。
- `android/app/.../apple/AppUpdater.kt`：
  - `AppUpdateRepository`：OkHttp 拉取清单/API（含镜像回退），限制响应体大小，不记录 URL 与凭证。
  - `AppUpdatePreferences`：仅保存上次成功检查时间与被跳过的版本名（`wuku_app_update_v1`）。
  - `AppUpdateInstaller`：下载到 `cacheDir/updates/wuku-<version>.apk`；按 2 MB HTTP Range 分段、断点续传与多源重试；临时文件按 `sha256` 前缀隔离；校验大小与 SHA-256；通过 `FileProvider` 调起系统安装器；引导开启「安装未知应用」权限。
- `android/app/.../apple/AppUpdateDialog.kt`：版本说明、下载进度、重试/安装操作；失败时提供手动前往 Releases 的入口。MochiDialog 按钮点击后会自动关闭对话框，故「立即更新」关闭弹窗后台下载，关于页显示下载状态，完成后可再次点击「检查更新」进入安装。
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
  "sizeBytes": 63221309,
  "sha256": "671cc843c5f078df1e872750073ee5e93a33d8f9105105952a1b19c39347e639",
  "releasePageUrl": "https://github.com/lunshi2022/WuKu/releases/tag/v2.8.0",
  "releaseNotes": []
}
```

发布新版本时更新 `versionCode`、`versionName`、`apkUrl`、`sizeBytes`、`sha256` 与 `releaseNotes`。

## 4. 验证

- JVM 单测：新增 `AppUpdateRulesTest` 10 项，覆盖清单/Release 解析、非 HTTPS 拒绝、版本号比较、`versionCode` 规则、自动检查节流、Markdown 说明清理、镜像 URL 顺序、大小格式化。
- 全模块 `testDebugUnitTest assembleDebug`：54 个测试套件 293 项全部通过（0 失败 / 0 错误 / 0 跳过）。
- 模拟器（MuMu，Android 15，真实已登录账号只读测试，无云写）：
  - 关于页显示「无酷 / 版本 2.8.0 · 开发者：论世先生 / GitHub 仓库 / 检查更新」。
  - 最新版本场景：点击「检查更新」提示「已是最新版本 v2.8.0」。
  - 临时把清单 `versionCode` 提到 12 验证新版本流程：弹出「发现新版本」对话框，展示当前/新版本号、安装包大小、更新内容；点击「立即更新」后对话框关闭、关于页显示「正在下载新版本…」。
  - 该模拟器网络直连 `github.com` 失败（Connection reset）；应用自动回退到公开镜像，分段下载成功并完成大小 + SHA-256 校验；关于页变为「新版本已下载，点击安装」。
  - 点击后进入「已下载」对话框；「安装更新」首次跳转系统「安装未知应用」授权页并提示「返回后自动继续」；授权后再次点击成功拉起系统 `com.android.packageinstaller/.PackageInstallerActivity`。
  - 测试用临时清单与测试版本未保留在仓库，最终清单为 `versionCode 11` / `2.8.0`。
- 待验证 / 边界：真机、不同品牌 ROM 的安装器与授权返回、弱网/断网下载、正式签名分发；Debug 签名不适用于正式分发。

