# AGENTS.md — 无酷 项目记忆

> 给后续 Agent 的项目工作记忆，由 DSH 自动加载，不是对外 README。
> 最后核实：2026-12-19 08:15（Asia/Shanghai），对应已交付的 无酷 2.7.0（原动态背景与主页排版 + 新液态玻璃底栏/迷你播放器；真实多模块；minSdk 34 / Android 14）。判断现状以源码、实测和最新证据为准。

## 1. 项目速览

- **产品**：无酷，非官方第三方酷狗音乐 Android 客户端；原生 Kotlin + Jetpack Compose + Media3。2.7.0 保留原有 FluidBackdrop 动态主页与原排版，仅底栏/迷你播放器换成液态玻璃；五栏信息架构、真实 KRC 逐字歌词舞台与数据能力不变。不是 Apple 官方应用。
- **位置**：`E:\AI`；`android/` 现行客户端；`server/` 仅保留为历史网关研究原型和 vendored KuGouMusicApi（MIT）对照，**App 不依赖、不访问、不打包它**；`dist/` 交付 APK；`docs/` 截图与证据；`tmp/` 草稿区。
- **当前基线（v2.7.0，2026-12-19 08:15）**：`Android → AppleApi → EmbeddedBackend（进程内函数调用）→ OkHttp 直连酷狗上游`，无电脑网关或监听端口。2.5.1 冷恢复一律暂停仍现行；2.6.0 夜幕主页被用户否决并完整撤回；2.7.0 仅保留新液态 Chrome、恢复原动态主页，并将工程拆为 `:app` + `:core:model` + `:core:designsystem` + `:core:data`，全部 `minSdk 34`。
- **Android 身份**：`applicationId/namespace com.cleartune.music`；`versionName 2.7.0`、`versionCode 10`；`minSdk 34 / targetSdk 36 / compileSdk 37.2`；AGP 9.5.3、Kotlin 2.4.21、Compose UI 1.13.0、Media3 1.8.0。
- **交付物**：`dist/wuku-debug.apk`，76,109,527 bytes，SHA-256 `6a79159a6d49919cc3af5d1eee3baf964a4cc4a51873d4081725955cc29fa6ad`（clean build 输出与已安装设备哈希一致）；证据 `v270-apk-sha256.txt`、`v270-multimodule-hybrid-ui-summary.json`、`android-build-v2.7.0.txt`、游客主页真实截图 `docs/screenshots/v270-home-hybrid.png`。`clean testDebugUnitTest assembleDebug` 25 项测试跨模块通过（app 9、core:data 13、core:designsystem 3）。minSdk34 的 debug 包使用未压缩 DEX，所以约76MB，不是重复打包多应用。2.5.x 证据保留为历史。

## 2. 不可退让的原则

### 2.1 真实性

- 只展示真实上游返回的歌曲、榜单、歌单、热搜、推荐数量与权益核验。不伪造会员、不用其他音源补位；每日推荐基础 30 首，只有官方核验有效会员才请求官方加赠，实际给多少展示多少。
- **不绕过播放验证**。上游要求验证 → `PLAYBACK_VERIFICATION_REQUIRED` 并引导重新登录；无权益 → `PLAYBACK_NOT_ENTITLED`；其他无地址/版权限制 → 如实提示。不缓存、不记录、不回显签名音频 URL。
- 分页未取完就如实写「已载入 30 / 500」；底部导航、广播主题台等自有编排不冒充官方内容。

### 2.2 证据类型

- 能编译 ≠ 运行通过；Node 假上游单测 ≠ 内嵌 Kotlin 实现正确；模拟器 ≠ 真机。
- **v2.2.0 已实测（历史，当轮最终 APK + 已有真实登录 + 模拟器）**：保留会话/强停恢复；VIP、日推 60＝30+30；128/320/flac `/v5/url` 完整文件实际 `PLAYING`，数值见 `v22-real-playback-summary.json`。**v2.3.0 同会话复验真实播放，并实测 UI 动效/开关/帧采样**：`v23-ui-motion-summary.json`，仅模拟器 UI 证据。
- **未验证/边界**：带真实 `vip_token` 的 `/v6/priv_url` 成功分支（本机会话无该字段，仅按参考补齐）；本轮未重做首次扫码确认；未在实体手机、全曲目、整首听完或发布签名上测试。v2.1.0 首轮证据（内嵌冷启动/30 首推荐/榜单歌单搜索歌词/游客需验证）仍在 `v21-embedded-live-summary.json`；合成 WAV/Mock 截图只证明 UI。

### 2.3 凭证与隐私

- 不提交、不记录、不回显 token、cookie、二维码 key、登录凭证、带签名的音频 URL 或 `.env`。`ClearTuneEmbedded` 只写通用错误/数值码/阶段；新增 `Log.i("playback ready: path=legacy requested=… actual=… format=… bitRate=… fileSize=… timeLength=…")` 只含档位与数值，不含 URL/凭证。探针代码不得留在交付源码。
- 上游登录会话只存 App 私有 `cleartune_upstream_vault`，用 AndroidKeyStore AES-256-GCM 加密；凭证不写入 logs/docs/evidence/截图；可提交测试用游客或合成夹具，真实账号仅本机临时实测。

### 2.4 原创与许可

- 参考项目只借鉴产品结构、交互与可观察协议行为，用独立实现，不复制 AGPL/GPL 源码、`.so`、素材、字体、图标或 Apple 资产。现行界面是 Compose 原生实现。
- `server/vendor/kugou-api/` 为 MakcRe/KuGouMusicApi 1.6.3（MIT，提交 `083ec6b189037e35ec402830fa3d31d7089c85fb`）。`apple/embedded/` 是其公开请求规则的 Kotlin 独立移植；2.2.0 取流语义另对照 md3Music 公开 Rust/Dart（见 §6），未复制其源码或库，项目新增代码 MIT。

## 3. 代码地图

### 3.1 Android 现行 UI

`android/app/src/main/java/com/cleartune/music/`：

- `MainActivity.kt`：唯一 Activity，挂 `apple.ClearTuneAppleRoot`；旧的 `ui/`、`AppViewModel.kt` 不可达，只保留历史与少量共享模型依赖（`data/Song`、`Account`、`ApiException`、`DailyPayload`、`PreferencesStore.installId`）。不要误把旧 UI 或 `data/ApiClient.kt` 的网关字符串当现行行为，也不要轻率删除共享模型。
- `apple/AppleViewModel.kt`：`MutableStateFlow<AppleUiState>` 单一状态；搜索 450ms 防抖 + 序号；播放控制/歌词任务等各 Job；`PlaybackSession.error` 只放 `PlaybackFailure(code,message)`。`PlaybackCheckpointStore` 在首帧前填回上次播放；`restoreIntoController` 只重建全新空控制器，**只 `setMediaItems`，绝不 `prepare()/play()`**，`awaitingRestore` 在队列回传前保留乐观状态；冷恢复一律 IDLE+paused，`resumeAfterSeek` 仅由用户播放/前后切歌/队列点播触发 prepare。`syncFromController` 仅在 `restoredIdle`（IDLE、无错误、!playWhenReady、count/index与快照一致）时用快照进度，防止被0覆盖；`isPlaying` 时约1.5s落盘，`onCleared` 最后写一次。正常后台退到桌面而服务仍活着则直接接管现场，不强制暂停。
- `apple/AppleModels.kt` / `AppleStore.kt` / `AppleApi.kt`：UI 模型、偏好持久化、数据门面。`AppleSettings` 含 quality/appearance/`liveMotion`（默认 true，`live_motion` 持久化）；`backendUrl/urlError/saveBackendUrl` 已移除，旧源码再引用即过期。
- `apple/AppleApi.kt`：只调度 `EmbeddedBackend.get(store)`，IO 线程执行阻塞网络调用；JSON→模型；没有网关 URL、Bearer、X-Install-Id、OkHttp 客户端。
- `HomeScreen / BrowseScreen / RadioScreen / LibraryScreen / SearchScreen / DetailScreen / Overlays / PlayerScreen / AppleTheme / FluidBackdrop / AppleComponents / SystemMotion / PlayerMorph`：五栏、设置/队列 Sheet、播放页、KRC/LRC 舞台。**2.3.0 UI**：`FluidBackdrop` 低清软封面（128px 缓存）+启用 `liveMotion` 时 3 层 120/90/70s 旋转与呼吸光池（42ms 采样）；`PlayerScreen` 封面播放1.0/缓冲.95/暂停.86×、阴影28/20/16dp、300ms 曲线，KRC 活动句 FlowRow 逐词（放大至1.105×、上浮2.6dp、9dp柔光，≥900ms长音 hold，LRC/关闭开关降级）；`AppleComponents.PlayingBars` 四柱。**2.4.0 歌词**：`SyncedLyrics` 监听拖动→暂停跟随+「回到当前」胶囊，拖稳后2500ms恢复；新句不重置计时/不抢滚动；点句 seek 并恢复跟随；每句 `clearAndSetSemantics` 整句contentDescription+Button+onClick，隐藏逐词装饰节点。`SystemMotion.kt` 观测 `Settings.Global.ANIMATOR_DURATION_SCALE`+`ValueAnimator.areAnimatorsEnabled()`，`MotionPolicy.isMotionEnabled(liveMotion,scale)` 门控 FluidBackdrop/封面/KRC动效/PlayingBars/PlayerMorph；系统移除动画优先于App开关且不改偏好；设置说明会提示当前静态。
- `apple/PlaybackService.kt`：Media3 ExoPlayer + MediaSessionService；`PlaybackResolver` 拦 `cleartune://track/...`，真正需流时才 `AppleApi.songUrl`，其内部走 `backend.resolveSongUrl`。

### 3.1.1 2.7.0 多模块与液态 Chrome（现行）

- 模块 DAG：`:core:model`（纯 `data/Models` 契约）→ `:core:data`（`apple/embedded/*`、`AppleModels/AppleStore/AppleApi/ListeningArchive/PersonalModels`、`data/Preferences`）；`:core:designsystem` 独立仅依赖 Compose+Backdrop；`:app` 依赖三个 core，保留 Activity/Service/ViewModel/页面。
- `core/designsystem/.../designsystem/LiquidGlass.kt`：`GlassPalette`、`GlassFinish`、`GlassPolicy` 与 `liquidBodyTint/liquidGlassSurface/liquidTabIndicator`；不引用任何 apple 数据/ViewModel。`:core:designsystem` 公开 `api(io.github.kyant0:backdrop:2.0.2)`。app 的 `LiquidChrome.kt` 仅做 `AppleColors.toGlassPalette()` 适配，保留原 `PlayerHeroGeometry` 44dp/15sp 契约供 morph。Root 只在 `glass_blur` 开且非 playerScene 时采样 Backdrop；关闭或遗留 API 为静态回退。
- **主页禁止再改版**：用户明确只接受原来的暖色动态背景和原排版（`HomeScreen.kt` 的 `ListenNowScreen` + `FluidBackdrop` + 原双卡/推荐列表）。`NightHome.kt` 与 `NightAppleColors` 已删除；不要重新引入夜幕封面墙/不透明底。Root 不再局部覆盖 `LocalAppleColors`。`LiquidMiniPlayer/LiquidBottomDock` 直接浮在原主题上。
- **跨模块坑**：`:core:data` 的 public data class 字段在 app 中不能 smart-cast；`BrowseScreen/DetailScreen/HomeScreen/Overlays/PersonalCenter/PlayerScreen/AppleViewModel` 已用局部非空值或 `orEmpty()` 修复，行为不变。Embedded 仍 internal 于 core:data；外部只经 AppleStore/API/ListeningArchive。feature 页面仍在 app，尚未拆 `feature:*`。

### 3.2 内嵌数据层 `apple/embedded/`（全部 `internal`，同模块可见）

- `KugouCrypto.kt`：MD5、Android/Web 参数签名、`paramsKey`、`signKey`、`trackerKey`、虚拟设备 MID（MD5 转十进制）、零填充 raw RSA（用于 `user_detail.p`）、随机标识、Base64、KRC Base64→跳过 4 字节→循环 XOR→zlib 解压。**本项目全局仍是标准版 appid 1005 / clientver 20489 / 标准 Android 盐；md3Music 已改成概念版 3116/11440/另一盐，别混用两者的 key/盐。** 2.2.0 实测成功的是本项目现行 profile 的 `/v5/url`。
- `KugouTransport.kt`：复刻 KuGouMusicApi `createRequest` 的 OkHttp 实现。默认 dfid/mid/uuid/appid/clientver/clienttime、登录 token/userid；按 encryptKey 加 key；按参数排序签名；POST JSON 与 GET 查询；默认设备头 + 显式 x-router/kg-tid/自定义 UA；`Set-Cookie` 合并。**不配置 CookieJar、不监听端口、不打印请求 URL/头/体**。上游业务成功用 `assertOk` 判断（空体、status=0、error_code≠0 都拒绝）；播放取流例外需读原始错误分类。
- `KugouNormalize.kt`：cleanText/toSafeLong/truthy/pick，归一歌曲、资料、艺人、专辑、榜单、歌单、热搜。`normalizeSong` 的 hash 取 `pick(item,"hash","FileHash") ?: audio_info.hash_128 ?: deprecated.hash`。
- `KugouLyrics.kt`：`TimedWord/TimedLine`；`parseKrcLine` 保证词文本拼接等于整行；`parseLrc`；`isDisplayableLyricLine` 过滤制作角色/推广行；`lineToJson`。**2.4.0** `isLeadingMetadataLine/displayableForTrack`：只对首条带时间行且 `0..5000ms`，删除与“曲名+歌手（归一标点/`、/＆,;|` 分隔与顺序）+可选影视/OST括号”或“精确曲名+明确媒介描述括号（无歌手）”匹配的标题卡；普通提及、晚于5s/非首行、无空格短横线、不同歌手、单独歌名/Live 均保留；KRC/LRC 均走 `displayableForTrack`（EmbeddedCatalog 已接入）。
- `EmbeddedBackend.kt`：单例 `get(store)`/`forget()`；`LoginSession/PendingQr/DailyResult/VipState/VipCache`。设备 cookie 由 `installId` 派生；`requestCookie()` 合并 guest+登录；官方 QR `/v2/qrcode`、`/v2/get_userinfo_qrcode`（web 签名）；确认后 `userDetail` + `vipState` + `saveSession`；`getDaily` 真实每日推荐，有效会员才请求 member `/everyday/api/v1/more`。**2.2.0 `resolveSongUrl`**：`playbackPayload` 接受 `{data:{…}}` 或扁平根；只有 `vip_token` 非空才先试 `https://tracker.kugou.com/v6/priv_url`（小写 hash、trackerKey、vip=6 规则），拒绝 `priv_status=0`/非空 `fail_process`/<200KB，`pickIndexedStream` 按 9 档索引并反推实际档位；随后 `/v5/url`（encryptKey、小写 hash），根 `url/backupUrl` 取流，`fail_process:buy` 且非标准档则重试 128，`qualityFromBitrate`（fileSize×8/timeLength 优先）标实际档，`playbackFailureFrom` 映射验证/权益/通用错误。
- `EmbeddedCatalog.kt`：顶层扩展函数 `EmbeddedBackend.browse()/chart(id)/playlist(id)/searchExplore(query)/lyricsFor(...)`；调用方跨包必须显式 import 这些顶层扩展。搜索 song `/v2/search/song`、author `/v1/search/author`、album `/v1/search/album`；浏览 `rank_list/top_playlist/search_hot`；详情 `rank_audio/playlist_track_all`；歌词 `/v1/search`（**clearDefaultParams=true 但仍必须生成 Android 签名**）、`/download` KRC 优先 LRC 回退。
- 易踩坑：`notSign:true` 是 vendor 拼错的键，实际检查 `options.notSignature`，照样签名；`song_url_new` 的 x-router 等要保留。**2.2.0 已证实旧认知「v5只给验证错误」不完整**：真实登录下 `/v5/url` 成功响应是无 `data` 的扁平根（status=1、url 数组2项、backupUrl 1项、priv_status=1），旧解析只读 `body.data` 才误报无地址；无 `vip_token` 时 v6 回 status=0/error_code=20010。错误分类仍保留，游客/无权益/验证不得绕过。

### 3.3 持久化与边界

- `cleartune_prefs`：旧 PreferencesStore，提供稳定 `install_id`（UUID）等。
- `cleartune_apple_v2`：quality、appearance、`live_motion`、library_v1（收藏/最近/歌单/搜索历史）；历史 `backend_url` 键已不再读写。
- `cleartune_session`：旧不透明 `session_token` 仅历史，AppleApi 不再使用；poll 仍可能写入但无鉴权作用；clearSession 只移该键。
- `cleartune_upstream_vault`：`blob = Base64(iv).Base64(AES-GCM ciphertext)`；密钥别名 `cleartune_upstream_session_key` 在 AndroidKeyStore，不存在则生成 AES-256-GCM。`AppleStore.saveUpstreamSession/loadUpstreamSession/eraseUpstreamSession`；`clearSession()`/`logout()` 清内存与密文。**2.2.0 最终 APK 强停冷启动后真实登录态/会员/60 首日推恢复，间接证明加密会话跨进程恢复工作；未导出或记录密钥/明文凭据。**
- `cleartune_playback_v1`（`last_session`，版本1）：仅公开曲目队列、当前 index、队列名、`positionMs/durationMs`、shuffle、repeat、volume。2.5.1 起不保存/不读取 `resumeOnRestore`，旧版遗留的 `true` 会被忽略并按暂停恢复。`PlaybackCheckpoint.kt` 的 `PlaybackRestoreRules` 为纯 Kotlin，已有4项 JUnit 进度边界测试。**永不存签名音频 URL/凭证**；冷恢复绝不自动出声/自动取流，用户点播放才走正常 resolver 重新授权；游客验证拒绝保持。
- VIP 缓存 TTL 2 分钟；QR TTL 10 分钟；登录记录 createdAt 但无后台定时任务；真实上游会话若过期会以请求失败呈现。

## 4. 常用命令

```powershell
# 构建（PATH 无 Java/Node 时的完整工具链示例；本会话直接运行成功）
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' assembleDebug --console=plain

# adb 在本机
$adb = 'D:\android-toolchain\sdk\platform-tools\adb.exe'
& $adb devices -l                      # 本会话 emulator-5554 online，API36 1440x3200
& $adb -s emulator-5554 install -r E:\AI\dist\wuku-debug.apk
& $adb -s emulator-5554 shell am start -W -n com.cleartune.music/.MainActivity
& $adb -s emulator-5554 logcat -d -s ClearTuneEmbedded:V AndroidRuntime:E
& $adb -s emulator-5554 shell uiautomator dump /sdcard/window.xml
& $adb -s emulator-5554 pull /sdcard/window.xml E:\AI\tmp\ui\window.xml
& $adb -s emulator-5554 shell screencap -p /sdcard/shot.png
& $adb -s emulator-5554 pull /sdcard/shot.png E:\AI\tmp\ui\shot.png

# 可选历史 Node 测试（非 App 运行依赖）
& 'C:\Users\<user>\.dsh\dsh-runtimes\dsh-primary-runtime\dependencies\node\bin\node.exe' --test test/*.test.js   # cwd E:\AI\server；2.4.0 镜像 28/28（server/src/upstream.js 同步标题卡规则）
```

- **交付陷阱**：Gradle 输出 `android/app/build/outputs/apk/debug/app-debug.apk`，不自动进 `dist/`。交付时复制到 `dist/wuku-debug.apk`、重算 SHA-256、更新 README/证据。v2.4.0 产物见 §1/`v24-apk-sha256.txt`，干净副本 `tmp/clean-android-v24` 构建且无探针 dex；`android/app/src/test` 已有 JVM 回归测试（Gradle 自动下载 junit 4.13.2 进缓存）。
- 模拟器实测常用坐标（1440×3200）：底部「主页/新发现/广播/资料库/搜索」约 x=200/456/720/980/1240,y=3096；搜索框点 (600,445)，`adb shell input text Beyond` ASCII 可输入；首次点播可能弹通知权限「不允许」在 (720,1898)（重装可能重置）；失败弹层「稍后再说」约 (720,2022)；迷你播放器点 (500,2825) 开播放页；播放页歌词按钮 (885,3092)；收起播放页 (146,156)。坐标随布局可能变化，先 dump UI 确认。
- 调试勿把含敏感数据的原始响应打印到 logcat/docs。测试结束可让 emulator 留在最终 App 主页。

## 5. 当前验证与维护备忘（最新 v2.7.0，2026-12-19 08:15）

- **2.7.0 主页纠偏 + 多模块 + Android14（2026-12-19 07:58–08:15，最终包 + API35 MuMu）**：2.6.0 夜幕主页被用户嫌不好看，先全撤回2.5.1；用户澄清仅主页背景/排版要改回，不是撤销底栏/迷你播放器。最终2.7.0只保留新 Chrome 与原主页。`clean testDebugUnitTest assembleDebug`→BUILD SUCCESSFUL 1m3s、25 tests 0失败；最终 APK SHA `6a79159a…fa6ad`/76,109,527 bytes，覆盖安装设备哈希一致，versionName2.7.0/code10/minSdk34。真机模拟器当前游客：主页节点为原「主页/今日精选/每日推荐/漫游模式/无酷电台/为你推荐的歌曲」，暖色动态背景平均RGB(82,75,92)，非夜幕深蓝；新Dock在暖背景上出现真实折射色，点新发现→横拖到资料库→拖回主页成功；胶囊点开播放器读到「收起播放页/显示歌词」，返回主页正常。gfxinfo 4s 81帧、jank0、p50–99约5ms。证据 `v270-*.json`、`v270-apk-sha256.txt`、`android-build-v2.7.0.txt`、截图 `v270-home-hybrid.png`。**未做**：实体机、逐功能拆 feature 模块、真实登录/取流回归。历史：2.6.0 夜幕主页被明确否决，2.5.1 原交付哈希 `b4ea5d8c…bf3d0455` 可从 `tmp/glass-research/gtest.apk` 核对。

- **2.5.0**：个人听歌档案在 `PersonalCenter.kt`/`ListeningArchive.kt`，播放服务计时写私有 `cleartune_listening_v1.db`；账号 API 在 `embedded/EmbeddedAccount.kt`。真账号曾读到官方 `d_sec=<秒数>, p_grade=<n>`、周/总榜真实 120 首；建临时私有云歌单、加歌、加/删红心、删歌、删歌单均回读成功并恢复。随后旧会话过期 `20017/20018`，`/v5/login_by_token` 因无 `t1` 也不能续期；最终包只游客冷启动/个人页冒烟。待重新扫码复验最终 UI 写出、收藏他人歌单、历史入账、首登迁移、续期；时长增量上报未启用。证据 `v25-personal-account-summary.json`、`v25-apk-sha256.txt`、`personal-listening-verification.md`。
- **2.5.1 冷恢复保持暂停（2026-12-19 00:30–00:34，最终包 + 真实已登录 MuMu）**：用户明确指出正在播放时强停再开不能自动出声；改为冷恢复一律暂停、点播放才续播。源码删去 `PlaybackCheckpoint.resumeOnRestore`/`shouldAutoResume`，`restoreIntoController` 仅重建队列；旧版 `resumeOnRestore=true` 记录向后兼容。`testDebugUnitTest assembleDebug`→BUILD SUCCESSFUL 18s、22 tests 0失败；最终 `dist` SHA `b4ea5d8c…bf3d0455`（code8）与设备安装哈希一致。真账号现场：覆盖前旧版正在 PLAYING、落盘`22919/235075ms,resumeOnRestore=true`；安装后冷启动新PID2734，记录已无 resume 字段、`MediaSession=NONE@22919ms`、迷你键「播放」。点播放后 `PLAYING` 进度 `24564→28863ms`；再次播到落盘`48663ms`（MediaSession PLAYING@47475ms）时强停，冷启动新PID3015仍 `NONE@48663ms`、无自动取流/出声；用户点播放后真实`PLAYING@51611→54606ms`，最后暂停在`55136/235075ms`、迷你键「播放」留主页。证据 `docs/evidence/v251-paused-restore-policy-summary.json`、`v251-apk-sha256.txt`、`android-build-v2.5.1.txt`。**2.5.0 的自动续播实测仅作历史记录，不再代表现行行为。**
- 历史 2.5.0 最终包真实账号重启恢复实测（2026-12-19 00:17–00:22，当时策略为播放中强停后自动续播，已被 2.5.1 取代）：用户自行扫码登录；设备内 APK SHA-256 与 dist 最终包 `dd88ff7c…35b14420` 完全一致。真实点播《爱很美》(日推60首/index1/dur308976ms，官方正常授权 `/v5/url` 128k MP3)：强停前落盘 `34107ms,resume=true`、MediaSession PLAYING；强停PID消失/会话消失，冷启动新PID2498仍 `PLAYING`，6s落盘`39458ms`、MediaPosition`38774ms`，9s `42467ms`。暂停实测`64519ms,resume=false`且稳定；暂停态强停冷启动新PID2769，MediaSession `NONE@64519ms`、首页当前行+迷你播放器保留并显示播放键；点播放后4s `PLAYING@67744ms`/落盘`67134ms`，7s `73105ms`。整机安卓重启（00:20:40请求，00:21:09 boot完成）：重启前App未运行，落盘`90234ms`；启动PID2032后MediaSession `NONE@90234ms`、当前歌曲与播放键保留；点播放真实取流4s `PLAYING@93539ms`/落盘`92843ms`，7s `96525ms`/落盘`98794ms`；最后暂停在 `114777ms`。证据 `docs/evidence/v25-playback-restore-real-session-summary.json`、`docs/screenshots/v25-real-reboot-restored-paused.png`、`v25-real-reboot-resumed-playing.png`。

- **2.4.0 歌词二轮（2026-12-18 晚，模拟器）**：干净副本 `gradle clean testDebugUnitTest assembleDebug`→`BUILD SUCCESSFUL in 26s`；KugouLyricsTest 9/9、MotionPolicyTest 3/3（并行测试2+4项也通过），Node 28/28。真实登录 emulator-5554：0:00 实际KRC《半场烟雨》首行标题卡已消失，首屏从「男：/风不忍凌乱…」起；活动句 `云下炊烟 肆意地漫延` 单节点content-desc整句、0子节点、clickable=true；按住拖动跨新句时顶部锚点 bounds 不变、按钮「回到当前」可见、活动句从 y1298 留在 y1972→y2156，点按钮/等待后恢复居中；日文《风恋歌》同样验证。隔离 emulator-5558 上系统 `animator_duration_scale` 1→0→1 背景两帧平均RGB差 1.8–4.1→0→3.6–8.6，设置说明切为「系统移除动画已开启…」，未改 `liveMotion`。证据 `docs/evidence/v24-lyrics-second-round-summary.json`、`v24-lyrics-tests.txt`、`docs/screenshots/v24-lyrics-merged-semantics.png`、`v24-lyrics-metadata-filtered.png`。**未做**：实体手机/TalkBack 语音听审/仪器化 Compose 测试/全曲目/发布签名。
- **2.4.0 重启恢复上次播放（2026-12-18 晚，模拟器）**：实现 `PlaybackCheckpoint.kt` + `AppleViewModel.kt` 播放引擎区；`PlaybackRestoreRulesTest` 4/4，最终干净副本 `testDebugUnitTest assembleDebug` 共18项通过、`BUILD SUCCESSFUL in 53s`。带真实登录的工作构建上播放《半场烟雨》后强停（保存 `29590/274337 ms`、`resume=true`、queue 60、index2），冷启动 `COLD` 新进程 MediaSession `PLAYING` 从 `29596 ms` 续播，4s后落盘 `32364 ms`，UI 当前标题青色、音柱动效与迷你播放器均如图二。实测暂停使 `resume=false` 且进度稳定。最终 APK SHA `8ba31ef9…0beecef` 在隔离 API36 游客实例复验：夹具 paused `84500/200000 ms` 冷启动后仍保持，MediaSession `NONE` 同位置、迷你进度条约42%，点播放进入 `BUFFERING@84500`（游客随后按上游规则被拒验证）；synthetic `resume=true@41700` 可见播放意图保留至上游拒绝后回落，不绕过。**边界**：最终哈希包未在唯一已登录共享模拟器重跑真实音频（被并行探针占用）；真实续播证据来自同实现前一工作构建；不宣称真机/全曲。证据 `docs/evidence/v24-playback-restore-summary.json`、`android-build-v2.4.0-playback-restore.txt`、`docs/screenshots/v24-playback-restore-final-paused.png`。
- 历史 v2.3.0：最终构建 `BUILD SUCCESSFUL in 24s`，日志 `docs/evidence/android-build-v2.3.0.txt`；真实播放《半场烟雨》验证动态背景开/关帧差、封面播放/暂停、KRC逐词抓帧、四柱动画、`live_motion` 持久化；`gfxinfo` 6s 368帧0 jank，p50–99=17/18/19/19ms，仅供参考。证据 `v23-ui-motion-summary.json`；真实账号昵称/头像截图未进 docs。
- 手机号+验证码真实上游试探（2026-12-18 21:53，**仅历史 Node 参考，不在 App 内**）：真实发码/验证码提交后 login_by_verifycode、user_detail、user_vip_detail 均成功；凭证只驻留进程内存未落盘，参考进程已退出。**用户决定暂不接入手机验证码登录（明文 HTTP 等风险）；无酷只保留扫码登录，勿把试探当 App 功能。** 脱敏证据 `docs/evidence/v23-phone-login-probe.json`。App 内发码、会话保存/冷启动、取流/风控分支未验证。
- 历史 v2.2.0：真实 VIP+加赠30（共60）、128/320/flac `/v5/url` 实际播放，数值见 `v22-real-playback-summary.json`；v2.1.0证据只作历史。
- 仍待做：真机/低端机/平板/长时热耗、发布签名、`vip_token` tracker 成功分支、仪器化/真机 UI 自动化。**动态封面视频已结案 NO-GO（2026-12-18）**：匿名实测样本仅 2/54；端点是反编译规则、无公开授权/SLA，不扩展模型/后端/UI，不抓 Apple/第三方；见 `docs/dynamic-cover-feasibility.md` 与脱敏证据。

## 6. 用户分享的参考项目（2026-12-18；说「我分享的项目」即指此清单）

- 原链接：https://github.com/huleixin/folia-rear-lyrics ；https://github.com/1989930042-pixel/AliveSmusic/releases ；https://github.com/ColdP/AuraPlayer ；https://github.com/zzyoxml/md3Music ；https://wave.kugou.com/ ；https://github.com/XiaoZhi0729/Sonify ；https://github.com/yulongc659-del/GlowMusic ；https://github.com/Zennmn/AM-plus-plus ；https://github.com/Zennmn/LyricKt 。（AuraPlayer重复；README有取舍。）
- md3Music：Flutter+内嵌Rust `libkugou_server.so` 随机本机端口、无需外部API；AliveSmusic把它直接打包进APK接酷狗。**登录/取流首要参考**；2026-12-18晚读公开导出分支 `rust-local-force` 提交 `9ea5ecd6b2fd2f4630a8f781cb7e860401be5635`，浅克隆 `tmp/research/refs/md3Music`，只参考不复制源码。
- AuraPlayer：网易云/QQ官方直连无需后端，Keystore会话，自建API可选；AliveSmusic是其衍生版加内置酷狗。
- Sonify：Compose/Media3，应用内 `KugouRepository`，在线能力上游md3Music。
- GlowMusic：iOS Swift/Metal原生直连无需电脑，`server/`只是可选Web实验。
- folia-rear-lyrics：Compose歌词舞台/本地库/多音源；只借鉴歌词交互，不取音源/背屏代码。
- AM++是Apple Music Xposed模块，只借鉴歌词模糊/底栏；LyricKt是歌词组件/渲染库无音源；wave.kugou.com是官方桌面，仅审美参考。
- **QsMusic**：https://github.com/Qiersee/QsMusic 、https://qsmusic.qiersee.com/ 。2026-12-19 用户分享并问能否用这种 UI、能否多模块及最低 Android14。参考克隆 `tmp/research/refs/QsMusic` 曾浅克隆后清理；自有代码大多 MIT，Backdrop/AndroidLiquidGlass Apache-2.0，但截图/平台素材不在许可。用户偏好：喜欢液态玻璃底栏/迷你播放器交互，**明确拒绝夜幕封面墙主页，要求原动态背景和排版保留**；希望工程多模块、最低 Android14。2.7.0 已独立实现，不复制 QsMusic 源码/业务/资源。
- v2错在只借鉴UI却把数据留在PC；2.1.0起纯Kotlin端内，未复制参考项目的源码/`.so`/素材。

## 7. 维护规则

- 开工先读本文件，再核对源码/构建/实测；第 5、6 节时效性强，过期就改。稳定事实写前文，临时事项写第 5/6 节并标日期。
- 改协议/歌词/权益时同步对照 `server/src` 与 `apple/embedded` 两边语义；内嵌版才是现行 App。增加新端点先验证真实请求签名与错误映射，别把网关旧注释当事实。
- 禁止写入真实密钥、token、cookie、账号隐私或未证实结论；不把 `tmp/` 草稿当交付。保持本文件在 16 KB 内。
