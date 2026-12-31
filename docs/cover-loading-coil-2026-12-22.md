# 封面加载：参考项目调研与 Coil 替换（2026-12-22）

## 1. 问题与现象

- 用户截图：资料库的「每日歌曲推荐…」等本机歌单行只有渐变+音符图标，无真实封面；底部迷你播放器却有封面；整体封面加载慢、滑动不流畅。
- 根因（源码核对）：
  1. 本机歌单（资料库 `LocalPlaylistRow`、详情 `DetailScreen` 本机歌单）只读本机 `coverUrl`/空串，没有用 `remoteCoverUrl` 或首曲的真实封面，所以即使数据已有真实封面也一直是渐变占位。
  2. 旧 `AppleArtLoader` 是自研内存 LRU(120)（同步版本另带 `artwork-v1` 磁盘缓存），手动下载并整图解码为 `ImageBitmap`，没有按控件尺寸降采样、没有 Coil 的按字节内存缓存与硬件位图、没有 crossfade、没有离屏自动取消，列表快速滚动/大量封面并发时慢且掉帧。

## 2. 参考项目如何做（仅静态阅读，2026-12-19 调研快照与 2026-12-22 复核）

见 `docs/reference-survey-2026-12-19.md` 与 `docs/cover-cache-v275.md`；以下只借鉴可观察做法，不复制源码/素材。

- **Samoyed0107/Samoyed-Music**（同栈 Kotlin/Compose/Media3）：Coil 3.3 `AsyncImage`；播放器给同一封面设固定 `memoryCacheKey("player-artwork:$identity")`，迷你图作为 `placeholderMemoryCacheKey` 同步占位；取色通过 `SingletonImageLoader.execute` 请求 96×96 软件位图；列表行在渐变+Hero 占位之上叠 `AsyncImage`；使用 Coil 默认内存/磁盘缓存与尺寸降采样。
- **MeloX-Third/MeloX-Android**：应用级 `SingletonImageLoader.setSafe`；自定义 `MeloXArtworkThumbnailInterceptor` 按请求像素把 CDN 封面重写为缩略图（酷狗 `imge.kugou.com/stdmusic/{150|400}/…` 等），带签名参数的 URL 不改写；共享独立 OkHttp 客户端；内存/磁盘缓存键按用途区分（如 `artist-hero:$url`）。
- **Qiersee/QsMusic**：`Application` 实现 `SingletonImageLoader.Factory`；内存缓存 `maxSizePercent(context, 0.22)`、磁盘 `image_cache` 150MB、`crossfade(180)`；封面尺寸桶改写（128/256/400/640…）；`FadeInCover` 用 `AsyncImage` 叠在调色板占位色上；取色复用小尺寸请求。
- 其余（Aurora、时音、Folia、QPlayer 等）多为 Rust/Flutter/TS 或本地优先，参考价值有限。共同模式：**成熟图片库 + 内存/磁盘两级缓存 + 按显示尺寸采样 + 占位/淡入 + 预取 + 离屏取消 + 真实 CDN 缩略尺寸**。

## 3. 本次改动（Kotlin/Compose）

- 依赖：`android/app/build.gradle.kts` 新增 `io.coil-kt.coil3:coil-compose:3.6.3`、`coil-network-okhttp:3.6.3`（兼容项目 Kotlin 2.4.21 与 OkHttp 4.12.0；Coil 3.7.0 需 Kotlin 2.5 未采用）。
- `ClearTuneApplication`（新，`AndroidManifest` 已登记）实现 `SingletonImageLoader.Factory`：
  - 内存缓存 `maxSizePercent(context, 0.22)`；磁盘 `cacheDir/image_cache` 160MB；
  - 独立 `OkHttpClient`：`connectTimeout 8s`、`readTimeout 18s`、`Dispatcher(maxRequests=64, maxRequestsPerHost=10)`；
  - `crossfade(180)`。
- `apple/AppleComponents.kt`：`AppleArt` 改为 Coil `AsyncImage`，保留渐变+音符底层占位；按控件尺寸自动采样、复用缓存、离屏自动取消；`motionEnabled`（`LocalSystemAnimationScale > 0f`）时 `crossfade(180)`，关闭动画时 `crossfade(false)`；仅加载 `http(s)` 公开封面 URL。
- `apple/ArtworkCoil.kt`（新）：`loadSoftwareArtwork(context, url, sizePx)` 经共享 `SingletonImageLoader` 取小尺寸软件位图（`Precision.INEXACT`、`allowHardware(false)`），供取色与背景使用。
- `apple/AppleTheme.kt`、`apple/FluidBackdrop.kt`：取色（96px）与底栏/背景虚化（160px）改走 `loadSoftwareArtwork`，复用 Coil 缓存，不再各自下载整图。
- `apple/ArtworkCache.kt`：旧自研磁盘缓存替换为 `AppleArtLoader` 预热封装（`install` 保留接口；`prefetch` 以 320px 入队预热双卡/歌单/最近）。
- 本机歌单真实封面回退：
  - `apple/LibraryScreen.kt` `LocalPlaylistRow`：`remoteCoverUrl`（http）优先，否则首曲真实封面；
  - `apple/DetailScreen.kt` 本机歌单 hero 同样回退首曲封面。
- 未改动：播放/歌词/接口/会员真实性、只缓存公开封面的边界、签名播放 URL 不落盘等原则。

## 4. 验证与限制

- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL in 39s`；JVM 测试 **131 通过，0 跳过，0 失败，0 错误**。
- 交付 APK：`dist/wuku-debug.apk`（2.7.0 debug）79,969,867 bytes，SHA-256 `e8a58bf19a390a7b15a4eda7efc5fecd6641931cb4bb5887f8c9a9c256b64b4b`。
- 模拟器（`emulator-5554`，1440×3200；非真机）实测我们构建的 APK：
  - 主页：4 栏（主页/新发现/资料库/搜索）、双卡真实封面与专属推荐封面正常显示；截图 `docs/screenshots/cover-coil-home-2026-12-22.png`。
  - 资料库：账号卡、创建/收藏分段、每日歌曲推荐等本机歌单行均显示真实封面（不再只有渐变音符）；截图 `docs/screenshots/cover-coil-library-2026-12-22.png`。
  - 运行后应用私有 `cache/image_cache` 由 Coil 建立并写入（观察时 61 文件约 1.2MB）；logcat `AndroidRuntime:E`/`ClearTuneEmbedded:V` 无崩溃输出。
- 限制：只做了模拟器定性验证，未做真机/低端机/耗电或量化帧率对比；`LocalSystemAnimationScale=0` 的无淡入分支未单独截图验证；同一模拟器上存在其他会话并发安装 `com.cleartune.music` 的情况（`lastUpdateTime` 多次在数十秒内被覆盖），上述截图是在我们构建安装后的时间窗内抓取并已核对为 4 栏最新界面。
- 参考项目只做静态源码审阅，未运行、未复制其代码/素材。

## 5. 2026-12-22 补强：并行取数、按尺寸取图与预热扩展

针对首屏/切页封面慢，本轮做了数据加载与封面尺寸链路优化；未切换任何上游端点或协议（审计与边界见 `docs/endpoint-audit-2026-12-22.md`）。

- **数据层并行**：
  - `EmbeddedCatalog`：`searchExplore` 的歌曲/歌手/专辑三请求、`browse` 的榜单/精选歌单/热搜三请求、`artistCatalog` 与 `albumCatalog` 的详情+首批歌曲请求改为并行（`runBlocking + coroutineScope + async(Dispatchers.IO)`），部分失败与错误优先级保持原语义；列表续页逻辑未改。
  - `EmbeddedBackend.getDaily`：日推接口与 VIP 权益缓存计算并行；`refreshVip` 内部抽出 `computeVipCache` 复用，确认后仍按原逻辑合并 cookie/更新缓存。
  - `AppleViewModel`：`refreshDaily` 同时启动 `loadPopularPicks()`，官方右卡不再等待日推完成；会话过期重试与退出登录路径同步重新加载右卡。
- **封面尺寸策略（Coil 拦截器）**：
  - `KugouNormalize.normalizeCover` 归一化基线的 `{size}` 从 320 改为 400，覆盖更大的播放页/hero；`AppleArtLoader.PREFETCH_SIZE=400`、`PREFETCH_SMALL_SIZE=160`。
  - 新增 `apple/ArtworkSizePolicy.kt`：`KugouArtworkSizePolicy` 按请求最大边长选 150（≤200px）或 400，仅重写白名单酷狗图片 CDN 路径（`imge.kugou.com` 的 `stdmusic`/`soft/collection`/`mcommon`、`c1.kgimg.com/custom`、`singerimg.kugou.com/uploadpic/softhead`），只降不升，保留 query；跳过 `{size}` 未替换 URL 与带签名参数 URL；未知 host 原样放行。实际请求尺寸从 Coil `Dimension.Pixels` 读取；尺寸无法读取或不在白名单时不改写，改写请求失败回退原请求。
  - `ClearTuneApplication` 的共享 `SingletonImageLoader` 注册 `KugouArtworkSizeInterceptor`（排在 `OkHttpNetworkFetcherFactory` 前）；磁盘缓存键仍为最终 URL，不同尺寸请求写入各自 URL 缓存，不改变内存/磁盘容量配置。
- **预热扩展**：`BrowseScreen` 预热榜单前 10 张封面；`SearchScreen` 预热歌曲/歌手/专辑首屏结果（歌曲列表其余小图用 160px）；`LibraryScreen` 预热当前分段前 10 个歌单封面（含本机歌单首曲回退）；`DetailScreen` 预热 hero 与首批 12 首歌曲小封面；主页原有预热沿用 400px 基线。
- **归一化补缺**：`normalizeSong` 扩充 `sizable_cover`/`album_sizable_cover`/`cover_url`/`image`/`img`/`album_cover`/`album_img`/`AlbumImage`/`Image`/`pic` 等别名并检查嵌套 `albumInfo` 与 `trans_param.union_cover`；`normalizeArtist` 增加 `avatar_url`/`sizable_avatar_url`；`normalizeAlbum` 调整封面优先级；新增 `mergeNestedInfo` 供听歌排行行合并嵌套 `info` 后再归一化（保留真实 `listen_count` 与封面）。
- **CDN 实测（未带凭证）**：`imge.kugou.com/stdmusic/{150,240,320,400,480,640}/…` 返回 HTTP 200；`soft/collection`、`mcommon`、`c1.kgimg.com/custom`、`singerimg.kugou.com/uploadpic/softhead` 的 150/400 变体均 HTTP 200；`http://` 版本 403。样本体积约：150px 4–12KB、400px 14–58KB（同图 320px 约 38KB，400px 约 58KB）。
- **测试与验证**：
  - 新增 `ArtworkSizePolicyTest`（3 项）；更新 `CatalogDetailNormalizeTest`/`CloudPlaylistNormalizeTest` 到 400 基线并覆盖别名/嵌套 `info` 归一化。
  - `gradle testDebugUnitTest assembleDebug --console=plain` 成功；JVM 测试 **31 套件 166 项全过**（app 22/104，core 9/62），0 失败/跳过。
  - 交付 APK：`dist/wuku-debug.apk` 77,650,940 bytes，SHA-256 `96a4f9761e9ba5ad1ddd2770910d8966285cf7164760eda1b8847da33e1dc65b`；已 `adb install -r` 到 `emulator-5554`，启动 `TotalTime: 3423ms`，主页真实封面正常显示，logcat 无 `AndroidRuntime` 崩溃；应用私有 `cache/image_cache` 文件数由 365 增至 383（约 7284KB→7812KB）。
  - 限制：未做冷启动/切页量化计时对比、未在真机/低端机验证；未做真实账号登录态接口回归。已存会话过期时日志出现既有 `UPSTREAM_REJECTED` 警告，不影响封面展示。
