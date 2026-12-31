# v275 封面加载诊断与缓存（2026-12-20）

> 版本仍为 2.7.0 debug / versionCode 10（内部迭代号 v275）。本轮只处理封面/头像等封面图的加载链路：不修改上游端点、推荐来源、权益核验、播放授权、文案或页面结构。

## 1. 用户反馈

用户附上主页截图：标题、标签、播放量已出现，但多张卡片仍是渐变底 + 白色音符占位，过一会儿才逐张变成真实封面。用户问“为什么整个软件的封面都是等一下才加载出来”。

## 2. 原因（v274 代码）

| 位置（改前） | 行为 | 结果 |
| --- | --- | --- |
| `AppleComponents.kt` → `AppleArtLoader` | 只有 `LruCache<String, ImageBitmap>(120)` 内存缓存，OkHttp 无磁盘缓存 | 进程冷启后缓存清空，每张封面都要重新联网下载；`AppleArt` 先画渐变+音符占位 |
| `AppleArt` | `LaunchedEffect(url)` 在卡片进入组合后才发请求 | 文字状态先到先画，图片只能跟随组合逐张开始 |
| `FluidBackdrop` / `AppleTheme` / 卡片 | 同一 URL 可同时被卡片、背景、取色调用，缓存只在下载完成后才写入，没有同 URL 单飞 | 同张封面可能重复请求并挤占连接 |
| OkHttp 默认 dispatcher | 每 host 同时 5 个请求 | 首屏十几张封面要排队分批下载，后加载的卡片长时间显示占位 |
| 外部推荐数据 | 模拟器多次冷启拿到的每日推荐/专属推荐封面在轮换 | 新 URL 即使有磁盘缓存也仍是首次访问，不能靠缓存完全消除首轮网络等待 |

这不是 UI 故意延时，也不是封面解析错误；它是“懒加载 + 仅内存缓存 + 重复请求/低并发”的必然表现。占位本身是原有诚实加载态，本轮保留。

## 3. 改动（v275）

| 文件 | 改动 |
| --- | --- |
| `android/app/src/main/java/com/cleartune/music/apple/ArtworkCache.kt` | 新文件承载 `AppleArtLoader`：内存 LRU 120 + app 私有磁盘缓存 `cacheDir/artwork-v1`。磁盘存原始压缩封面字节（非解码位图、非签名 URL），文件名为 URL 的 SHA-256，避免在文件名暴露内容；按 mtime 近似 LRU，超过 128 MB 淘汰最旧项，单张网络加载上限沿用 10 MB。磁盘损坏/读写失败回退网络或内存，不影响占位显示。 |
| 同上 | 同一 URL 的并发调用共享一个 IO 任务（`inFlight` + 惰性 `async`），卡片/背景/取色不再重复下载；取消某个调用方不会取消共享任务。OkHttp dispatcher 调为总并发 64、每 host 12（320px 小缩略图场景）；连接/读取超时仍 7s/18s，UA 不变。磁盘命中先校验文件长度并解码，失败删除后自动重取。 |
| `AppleComponents.kt` | 移除旧的内嵌 `AppleArtLoader`，`AppleArt` 的占位/成功显示、圆角、`key` 行为不改，仍由同一 loader 触发加载。 |
| `HomeScreen.kt` | `ListenNowContent` 在 feed 计划好即用 `LaunchedEffect(feed)` 调 `AppleArtLoader.prefetch`，按屏内优先级预取：每日推荐封面 → 猜你喜欢/右卡歌单封面 → 专属网格前 6 张 → 最近播放前 4 张。卡片之后进入组合只会 join 同一任务。 |
| `MainActivity.kt` | `onCreate` 在 `setContent` 前调用 `AppleArtLoader.install(applicationContext)`，使冷启第一张卡片就能使用磁盘缓存。 |

边界：只缓存公开目录封面/头像图，不缓存、不落盘任何签名音频/播放 URL；磁盘缓存位于 app 私有 cache，系统或用户清缓存后会重新联网。封面获取仍只来自上游真实返回 URL，不内置假图或顶替图源。

## 4. 验证

### 4.1 构建与单测

```
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain
```

- `BUILD SUCCESSFUL in 10s`（最终增量构建）；日志 `tmp/art-cache-build-final.log`。
- 10 个测试套件共 49 项 JVM 测试，`failures=0 errors=0 skipped=0`；未新增 JVM 测试（缓存/UI 属 Android 运行时，以下用模拟器实测）。

### 4.2 交付包

- 源：`android/app/build/outputs/apk/debug/app-debug.apk` → `dist/wuku-debug.apk`。
- 大小：**78,131,512 bytes**；SHA-256：`404c8ff541f729662132573d2d429e598eda56349c34e8921f509fdacf4e46eb`。
- `versionName 2.7.0` / `versionCode 10`；debug 签名；已 `adb install -r` 覆盖安装 `emulator-5554` 成功。

### 4.3 模拟器实测（emulator-5554，1440×3200）

1. 装前 `run-as com.cleartune.music ls cache` 无 `artwork-v1`；装后冷启等待 10 秒，`cache/artwork-v1` 实际生成 **13 个文件 / 752 KB**；日志 `AndroidRuntime:E` 无崩溃。截图 `tmp/ui/art-cache/first-run-loaded.png` 中当前首屏卡片全部为真实封面，无音符占位。
2. 多轮 `am force-stop` + `am start -W`（`LaunchState: COLD`，系统 TotalTime 约 0.9–1.1s）：缓存文件数依次 13 → 29 → 37 → 45（最终 `du -sh` 约 **2.0 MB**）。命中项会刷新 mtime，未命中项在磁盘中新增。多轮冷启取到的推荐/封面 URL 在上游会轮换，所以新增文件与复用同时存在，不能把每轮都当成 100% 磁盘命中。
3. 用设备端 `screenrecord` 录冷启（`tmp/ui/art-cache/warm2-coldstart.mp4`），2 fps 联系表 `warm2-contact.jpg`：录屏前半段是桌面/启动页/“正在同步今日推荐…”加载态；首次出现带标题和卡片骨架的主页帧约在启动后 2.0s，下一采样帧（约 0.5s 后）首屏上部的双卡、专属推荐首行及下一行可见封面已补齐为真实图，没有长时间停留音符。联系表仅存 tmp，含账号昵称/头像等模拟状态，不作为交付传播。
4. 最终包覆盖后再次冷启 5 秒截图 `final-home-loaded.png`：可见双卡、专属推荐两行真实封面均加载完成，底部迷你播放器/玻璃底栏未变；最终缓存 45 文件；无 `AndroidRuntime:E`。

## 5. 验证边界与后续

- 本轮只核对模拟器冷启、缓存文件、首屏快速加载与无崩溃；**未重播音频**、未测试所有五栏逐页首访、搜索/详情/个人中心长列表、深色/静态回退、真机/低端机/弱网/耗电。封面依赖上游 CDN，首次访问的新 URL 仍要网络时间，不能承诺零等待。
- 未改动数据层/签名/授权/权益、日推条数或推荐策略；v273/v274 的主页去重与双卡文案保持。
- 如后续继续优化首次访问的新封面，可考虑在 `AppleViewModel` 数据层完成时更早把首屏 URL 交给预取/更细的 CDN 缩略图规格核对；本轮不扩到该范围。
