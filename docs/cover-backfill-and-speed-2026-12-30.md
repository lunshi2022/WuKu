# 封面缺失补齐与加载提速（2026-12-30）

## 1. 现象与根因

- 用户截图：迷你播放器正在播放「相见恨晚 — 彭佳慧」，封面停在渐变+音符占位。
- 设备核对（模拟器 `cleartune_playback_v1` / `cleartune_apple_v2`）：该曲来自己持久化歌单，上游行本身无 `coverUrl`（`coverUrl=""`、`albumId="0"`、`audioId=""`），不是加载失败。
- 加载慢/不流畅的源码原因：
  1. 共享 Coil 的 OkHttp `Dispatcher` 为 `maxRequests=64 / maxRequestsPerHost=10`，而所有封面集中在少数酷狗图片域名，列表并发实际被压到 10。
  2. `KugouArtworkSizeInterceptor` 在 Coil 计算缓存键之后才改写请求 URL，150px 缩略图与 400px 大图共用原始 URL 的 memory/disk 键，互相覆盖/复用；`AppleArtLoader.cachedBitmap` 查改写后的键经常落空，首帧占位闪现。
  3. 预热未去重、未检查内存命中；搜索 100dp 歌曲行（实际取 400 变体）却被以 160px 预热。
  4. 多数 `AppleArt` 调用未传已知显示尺寸，无法首帧读内存，也无法按变体分键。

## 2. 改动

- **缺失封面真实补齐**：
  - `KugouNormalize.matchSearchCover`：仅在官方歌曲搜索结果中做严格匹配（归一化标题完全相等、歌手包含/全 token 匹配、双方有时长时相差 ≤5s，且候选自带封面）；不匹配保持空，不借用其他版本封面。
  - `EmbeddedCatalog.resolveCoverBySearch`：调用既有 `/v2/search/song`，进程内缓存命中/未命中（上限 512），不持久化；凭据与请求路径不变。
  - `AppleApi.resolveMissingCovers`：最多 16 首、并发 3，返回大写 hash/歌曲 id → 真实 HTTPS 封面。
  - `AppleViewModel.backfillMissingCovers/applyResolvedCovers`：在启动（恢复队列+本机库）、`playQueue`/`playNext`、详情首屏/续页/本地歌单打开时异步补齐；结果写回播放队列、详情列表、日推/热门好歌、本机收藏/最近/歌单并持久化，同步更新检查点并预热新封面。补齐后若当前队列变化会重置预热键并再次预热。
- **封面加载链路**：
  - `ClearTuneApplication`：`Dispatcher` 调整为 `maxRequests=96 / maxRequestsPerHost=32`。
  - `AppleArt`：已知 `cacheSize` 时先按显示像素算出目标变体，`memoryCacheKey/diskCacheKey` 固定到变体 URL（避免 150/400 互相覆盖）；请求仍用原始 URL，由拦截器改写并在失败时回退原 URL。命中内存位图时关闭 crossfade 防闪烁。
  - 为迷你条(44dp)、个人中心(44/42dp)、主页卡片(160dp)、推荐歌单卡(200dp)、浮层歌头(40/58dp)、头像等调用补 `cacheSize`。
  - `AppleArtLoader.prefetch`：按变体改写后的 URL 建键、30 秒内去重、内存已有则跳过；虚拟/歌曲行同时预热 400 与 150。
  - `loadSoftwareArtwork`（取色/虚化）同样使用变体缓存键。
  - `SearchScreen` 第二段歌曲预热由 160 改为 400，匹配 100dp 歌曲行实际变体。

## 3. 测试与实测

- 新增 `CoverSearchMatchTest`（4 项：精确补齐、拒绝 Live/DJ/不同歌手/时长不符、多歌手 token、目标无时长）。
- `gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`；JVM **48 套件 260 项全过**（0 失败/跳过/错误）。
- 交付 APK：`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `de6acceb55b082f79f43208ee9acb7864e9d9f269264849abfb950a1be5d91b1`；已 `adb install -r` 到 `emulator-5554`，冷启动 `TotalTime: 1817ms`。
- 模拟器实测（保留旧数据直接覆盖安装）：启动后「相见恨晚」补齐为 `https://imge.kugou.com/stdmusic/400/20241118/20241118143503371788.jpg`（官方搜索首条真实结果），迷你条显示真实封面；`cleartune_playback_v1` 与 `cleartune_apple_v2` 均已写入该封面。上滑主页列表封面连续加载，logcat 无 `AndroidRuntime`/FATAL。
- 限制：仅模拟器定性验证，未做真机/低端机、量化帧率或冷启动对比；补齐依赖官方搜索在严格匹配下返回结果，搜索无匹配或网络失败时仍保留原占位，不伪造封面。
