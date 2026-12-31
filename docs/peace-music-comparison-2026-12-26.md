# PEACE MUSIC 静态对比调研（2026-12-26）

> 参考仓库：https://github.com/2936844336-cpu/PEACE-MUSIC
> 本地快照：`tmp/research/refs/PEACE-MUSIC`（浅克隆，HEAD `c73cc0b22afa213d53ca74cc6928dc5ae6cf57f7`，提交 2026-12-23，`v4.0.5 (464)`；**仅草稿，不提交、不打包**）
> 方法：只读静态审阅源码/清单/资源，未编译、未运行、未联网访问其服务端。结论均以源码为准，README 宣称仅作对照。

## 1. 一句话定位

PEACE MUSIC 是一款体量大、功能铺得很宽的“全平台聚合”音乐 App：Compose + Media3 单 `:app` 模块，界面全面对标 Apple Music（深色 + 液态玻璃 Dock + 共享元素转场），数据侧同时接了**自有服务端**、**本机原生酷狗 Rust 服务（.so）**、**本机网易云 eapi**、**用户导入的 LX JS 音源插件（WebView/V8）**以及第三方“星海”聚合 API，并带自动签到领 VIP、音源换源、AutoMix、人声分离、十段 EQ、下载、本地扫描等一整套功能。

与无酷 的思路几乎相反：无酷刻意收敛到**官方酷狗单源 + 进程内直连 + 权益核验 fail-closed + 4 模块 + 36 个测试套件**；PEACE 是**多源聚合 + 多后端 + 单模块 + 0 测试**。

## 2. 快照与体量

| 项 | PEACE MUSIC | 无酷 |
|---|---|---|
| 版本/提交 | v4.0.5 (464)，`c73cc0b`，2026-12-23 | 2.7.0 (10)，debug WIP |
| 模块 | 单 `:app`（另有被注释弃用的 `:overscroll_core`） | `:app` + `:core:model` + `:core:designsystem` + `:core:data` |
| 包名 | 默认 flavor `com.tencent.qqmusic`；共存版 `com.peace.nativeapp` | `com.cleartune.music` |
| Android | minSdk 26 / target 35 / compileSdk 37.0；AGP 9.1.0 | minSdk 34 / target 36 / compile 37.2 |
| 技术栈 | Compose 1.13、Media3 1.7.0、Coil 2.7.0、OkHttp 4.12、Moshi、MMKV、Gson、ZXing、TFLite（2.x）、Palette | Compose、Media3 1.8.0、Coil 3.6.3、Kotlin 2.4.21 |
| 源码量 | 208 `.kt` + 1 `.java`，约 **49,900 行**（含 vendored/移植代码） | 109 `.kt`，约 **30,100 行**（含测试 3,200 行，36 个测试文件） |
| 测试 | **0**（无 `test/`、`androidTest/` 目录） | 36 套件 198 项 JVM 测试全过（2026-12-25 基线） |
| 构建脚本 | 无 `gradlew` 包装器，需本机 SDK 37 base 平台 | 有 `gradlew` 包装器 |
| 许可 | 根目录**无 LICENSE**，README 写“Source Available，禁止商用”；`assets/licenses/` 内置 AGPL/GPL/Apache/MIT 全文 | 无酷新增代码 MIT；`server/vendor` 为 MakcRe MIT |
| 主要来源 | 自主编写 + 大量移植/内嵌（见 §3） | 独立 Kotlin 重写 |

### 代码分布（PEACE，按行数）

| 区域 | 行数 | 说明 |
|---|---:|---|
| `com/peace/nativeapp/ui` | 16,685 | 51 个页面/组件（`WebPlayerContent` 1,296、`SonifyMoreMenu` 983、`HomeScreen` 799、`SettingsScreens` 789…） |
| `com/peace/nativeapp/data` | 6,905 | `MainViewModel` 1,208、`ApiClient` 875、`KugouHomeRepository` 629、`NeteaseLocalApi` 491… |
| `com/kyant` | 6,292 | **vendored** AndroidLiquidGlass（Backdrop/Capsule/Shaders），Apache-2.0 |
| `com/peace/nativeapp/player` | 5,556 | `PlaybackService` 1,154、`PlayerController` 1,126、Crossfade/AutoMix 处理器、EQ、缓存 |
| `yos/music/player` | 5,453 | **移植自/对齐 Sonify、md3Music**（GPL-3.0 / AGPL-3.0 系），含 `KugouApiService` 2,761、`KugouUpstreamClient` 780、PlaybackRecovery 315 |
| `com/peace/nativeapp/liquid` | 2,902 | 液态玻璃 Dock、Ios27GlassEdge、拖拽弹簧等（含 AuraPlayer/Backdrop 思路） |
| `com/peace/nativeapp/vocalsep` | 1,939 | MSS TFLite 人声分离 |
| `com/peace/nativeapp/automix` | 1,416 | BeatNet 节拍/自动混音 |
| `com/peace/nativeapp/lx` | 638 | WebView(V8) 执行 LX JS 音源插件 |
| 其他（根目录、effects、theme、md3 shim 等） | ~1,800 | `MainActivity` 831；`androidx/media3/session/PlatformLyricsAccess.java` 126 |

另含资源：`pingfang_sc.ttf` 15.4 MB（苹方字体）、`mss-model.tflite` 4.9 MB、`beatnet_weights.bin` 1.6 MB、`libkugou_server.so` 4.9 MB（arm64）+ 另一 ABI、4 个 LX `.js` 脚本。

## 3. 架构与数据链路

```
Compose UI (MainActivity 831 行 + 51 个页面)
   ├─ MainViewModel (1,208 行，单一全局状态)
   ├─ PlayerController / PlaybackService (Media3 1.7.0 + 多层音频 Processor)
   └─ 四种数据后端并存：
        A. 自有服务端  https://findstars.lnjzzyh.xyz/music/   （与网页端同源：账号/推荐/热歌/搜索/播放/历史/歌单同步/管理员上传 APK）
        B. 本机酷狗    libkugou_server.so (Rust，md3Music 的 kugou_server 编译产物)
                       → 本机随机端口 HTTP；JNI 用 com.md3music.premium.KugouApiService shim
                       → 凭证/dfid 存 MMKV(kugou_auth)；yos/music/player 为 Sonify/md3 移植层
        C. 本机网易云  NeteaseLocalApi + NeteaseCrypto（eapi/weapi，凭证明文 MMKV ncm_local_auth）
        D. LX JS 插件  WebView 注入 NativeBridge（http/md5/sha256/aes）
                       → 用户导入的 .js/.zip；assets/lx 内置 4 份（含第三方脚本与硬编码 key）
        E. 第三方聚合  music-api.gdstudio.xyz（“星海”）出现在内置 JS 与换源注释中
```

关键实现点（源码可证）：

- **自有服务端账号**：`ApiClient.kt` 全部业务走 `findstars.lnjzzyh.xyz/music/`，`X-PM-Token` 放 `peace_native` SharedPreferences；QQ 凭证存在服务端（`api/me` 返回 `platforms.qq`），QQ/酷我/汽水/波点/JOOX cookie 可经 `api/cred` 上传；播放历史 `api/history` 上报服务端。
- **酷狗本机服务**：`KugouNativeBridge` 加载 `libkugou_server.so` 并启动本机端口；`KugouApiService` 实现 `/song/url`、`/song/url/new`（会员 `vip_token`）、`/login/qr/*`、`/user/*`、歌单写、榜单、日推、`/top/card/youth`、每日 VIP 签到（`/youth/day/vip`、`/upgrade`、听歌/广告领取）等约 80 个方法。
- **自动续期与自动领 VIP**：`PeaceApplication` 冷启 3s 后刷新 `vip_token`、每 30 分钟保活、5s 后 `autoSignInIfNeeded()`（默认开启，本地已签按账号隔离防重）。
- **网易云**：`NeteaseCrypto` 本地实现 eapi/weapi；`/eapi/song/enhance/player/url/v1` 取流；只取 `http` 开头 URL 即返回，**不检查 `fee`/`trial`/VIP 字段**。
- **LX 插件**：`LxManager` 扫描 `filesDir/lx/*.js`；`assets/lx` 保留 4 个脚本（`PEACE专属播放核心.js`、`PEACE内置聚合音源.js`、`溯音音源.js`（含第三方明文 API key，本文不引用）、`聚合API接口-CF.js`），管理员自检页会拷贝测试；旧版“PEACE内置聚合音源.js”在启动时被清理，但 README 仍把“多平台聚合”当卖点。
- **取流/换源策略**：`MainViewModel.resolvePlayable` 先本平台按档位降级请求；失败后 `VipFallbackResolver` 按 `QQ > 酷狗 > 网易云` 跨平台用“歌名+歌手”搜索同名曲取址（先严格歌手，再退到仅歌名完全一致），注释明确“只要已登录就视为会员候选”。`KugouApiService.resolvePlayUrl` 只从响应里拣 `url`，不校验 `priv_status`/`fail_process`/试听。
- **首页补位**：`HomeScreen` 中 `daily = recSections[0].entries.ifEmpty { hot }`、`niche = …ifEmpty { hot.drop(3) }`、`newSongList = newSongs.ifEmpty { hot.drop(5) }`、`newAlbumList = newAlbums.ifEmpty { hot.drop(2) }`、`fmPool = fmSongs.ifEmpty { favorites.ifEmpty { hot } }`——真实分区为空时用热歌列表顶上，且同一批热歌会以不同分区标题重复出现。
- **界面**：5 栏底部导航（主页/新发现/广播/资料库/搜索）；主页 8–9 个分区（专属精选推荐、私人电台、每日推荐、小众宝藏佳作、精选歌单、新歌精选、Peace Music 精选、排行榜、最近播放）；首页平台可在 网易云/酷狗 间切换（`homePlatform`）；8 平台搜索（网易云/QQ/酷狗/酷我/汽水/波点/咪咕/JOOX）。
- **播放与音频**：AutoMix（BeatNet TFLite 节拍/无限衔接）、MSS 人声分离（TFLite，实时）、十段 EQ + 曲风智能 EQ、Crossfade/双播放器、HeadMix、音频缓存、Range 头部探测 (`AudioProbe`) 显示真实采样率/位深/编码（FLAC STREAMINFO）。
- **歌词**：QQ YRC 逐字 + LRC；翻译 tlyric；QQ 音译 QRC；kuromoji 服务端 ruby + 本地 `RomajiConverter` 兜底；Karaoke 渲染用 `lyrics-ui:2.0.0-rc.2-patched28`（Sonify 私有补丁，GPL-3.0）；ColorOS 锁屏歌词通过放在 `androidx.media3.session` 包内的 `PlatformLyricsAccess.java` 反射式写入 `lyricInfo`。
- **其他**：引导页、自建账号注册/登录、扫码/手机号登录（QQ/网易云/酷狗）、评论、下载（MediaStore/SAF）、本地音乐扫描补全、听歌时长统计、存储分类清理、7 套桌面图标切换、崩溃页、桌面向导、管理员上传 APK/发公告/发版本、检查更新并调起系统安装器（`REQUEST_INSTALL_PACKAGES`）。
- **清单权限**：INTERNET、ACCESS_NETWORK_STATE、FOREGROUND_SERVICE(+MEDIA_PLAYBACK)、WAKE_LOCK、REQUEST_INSTALL_PACKAGES、VIBRATE、READ_MEDIA_AUDIO、READ_EXTERNAL_STORAGE(max 32)、POST_NOTIFICATIONS、BLUETOOTH/BLUETOOTH_ADMIN/BLUETOOTH_CONNECT、MODIFY_AUDIO_SETTINGS；`allowBackup=true`、`usesCleartextTraffic=true`。

## 4. 与无酷 的核心对比

| 维度 | PEACE MUSIC | 无酷（2.7.0） | 判断 |
|---|---|---|---|
| 产品气质 | Apple Music 式深色 + 液态玻璃 Dock + 共享元素转场；功能“全景铺开” | 暖色 FluidBackdrop + 玻璃底栏/迷你；4 栏 + MeloX 式播放页；刻意收敛 | 用户既定偏好是无酷暖色/去重/无广播页，PEACE 的路径不采纳 |
| 数据来源 | 自有服务端 + 本机酷狗 Rust 服务 + 本机网易云 + 第三方星海 + LX JS 插件；跨平台换源 | 官方酷狗单源：Android → AppleApi → EmbeddedBackend（进程内函数调用）→ OkHttp 直连；无端口/无常驻服务 | 无酷“单源、进程内、可审计”更符合项目原则 |
| 权益与真实性 | “已登录即会员候选”；取流不校验试听/`fail_process`/`priv_status`；跨平台同名换源；首页空分区用热歌补位 | 官方核验 fail-closed：`PLAYBACK_VERIFICATION_REQUIRED` / `PLAYBACK_NOT_ENTITLED`；不换源补位、不伪装试听、分页如实写“已载入 X / Y” | PEACE 与无酷 §2 真实性原则直接冲突；可借鉴的只有 `AudioProbe` 的“实测参数徽标”思路 |
| 账号与凭据 | 自建账号；QQ 凭证在服务端；酷狗 MMKV 明文；网易云 cookie 明文；`allowBackup=true`；崩溃堆栈写入公共 Downloads；第三方 key 硬编码进资源 | 上游会话仅私有 vault（AES-256-GCM + AndroidKeyStore），logout 清除；debug 日志不含凭证/URL；无自建账号 | PEACE 的凭据处理多处踩无酷红线 |
| 许可合规 | 根无 LICENSE（源码可用/禁商用），却内嵌 GPL-3.0（Sonify lyrics-ui + 移植）、AGPL-3.0（md3Music 的 `libkugou_server.so`、AuraPlayer/AliveSmusic 思路）、15MB 苹方字体、类 Apple 图标与“仿 Apple Music”定位、默认包名 `com.tencent.qqmusic` | 新增代码 MIT；仅 vendor MakcRe MIT；不复制 GPL/AGPL 源码、私有字体、品牌素材；独立 Kotlin 重写 | PEACE 存在明确的许可冲突与品牌/包名风险；无酷边界更干净 |
| 自动化副作用 | 启动自动签到领 VIP（默认开）、30 分钟保活、自动续期、自动播放历史回传 | 无自动领奖/自动签到；冻结 2.5.0 自动续播；冷恢复一律暂停 | 不采纳 |
| 工程结构 | 单模块、巨型文件（2,761 行的 `KugouApiService`、1,296 行 `WebPlayerContent`、1,208 行 `MainViewModel`）、全局 object 单例、把 `androidx.media3.session` 内部包放进 app 源码、vendored 第三方源码直接进 app 树、0 测试 | 4 模块；数据层 `internal` 隔离；`AppleViewModel` 单一状态流；36 测试套件 198 项；决策/证据写 `docs/` 与 `AGENTS.md` | 无酷的模块边界与测试厚度明显更好 |
| 功能宽度 | 远宽：EQ、AutoMix、人声分离、下载、本地扫描、多平台搜索、评论、VIP 页、更新/公告/管理后台、引导页、锁屏歌词、7 套图标、听歌统计 | 较窄：官方搜索/榜单/歌单/艺人/专辑、日推、热门好歌精选、逐词歌词与动效、只读评论、设置（外观/歌词/存储/关于等） | PEACE 适合当“功能清单”参考，不适合当结构模板 |
| 构建/验证 | 无 gradlew；README 宣称 24MB、仅必需权限等与清单/资源不完全一致；本次未编译未运行 | 本地 Gradle 可构建，模拟器实测，未测真机/低端/发布签名 | 两边都不能拿“源码存在”当“线上可用” |

## 5. 可独立借鉴的点（只借行为，不抄代码/素材）

1. **`AudioProbe` 的真实音频参数探测**：用 Range 读文件头（FLAC STREAMINFO / MP3 帧头 / MP4 `ftyp`）显示真实采样率/位深/编码。无酷已有 `qualityFromBitrate` 推断与实际/默认分开的档位状态，可评估是否值得用 256KB Range 探测做“官方档位 vs 实测参数”的二次校验（注意：需评估流量、CDN 兼容与不缓存签名 URL 的边界）。
2. **ColorOS 锁屏歌词协议**：把逐字歌词写成 `MediaMetadata["lyricInfo"]` 走系统锁屏。思路可参考，但 PEACE 的 `PlatformLyricsAccess` 把类放进 `androidx.media3.session` 包并取 `getImpl()` 内部 API，属于脆弱 hack，**不照搬**。
3. **本机存储统计/清理**（无酷已有封面缓存统计+清除，可扩展到音频/歌词分类）与**下载落盘到 MediaStore/SAF**（未来做离线下载时可直接对比其权限与落盘路径）。
4. **自建听歌时长统计**（无酷 `ListeningArchive` 已是同思路）、**设置页的“默认音质按 WLAN/移动网络分开”**、**引导页/公告/更新**等产品细节按需评估。
5. **酷狗官方首页接口整理**：`KugouHomeRepository` 用了 `/recommend/songs`、`/top/card/youth?3006/3004`、`/rank/list`、`/rank/audio` 等；无酷若要扩官方内容，应先对照 `server/src` 与 `core:data/embedded` 现有规则并做真实/合成校验，不因对方在用就照接。

## 6. 明确不采纳的部分

- 多源聚合 / 跨平台换源 / 第三方“星海”聚合 API / LX JS 插件宿主（WebView 执行任意脚本 + NativeBridge 暴露网络与加密）。
- 自建服务端账号、把平台凭证或播放历史放到第三方服务器、`allowBackup=true`、明文 HTTP、崩溃堆栈落公共目录、远程 APK 无签名校验自更新。
- 自动领取每日 VIP、自动签到、换取权益。
- 不校验试听/权益字段就播放、缺失分区用热歌补位并沿用原分区标题。
- GPL-3.0 / AGPL-3.0 代码或二进制（Sonify `lyrics-ui` 补丁、md3Music `kugou_server` .so、AuraPlayer/AliveSmusic 衍生实现）、苹方字体、类 Apple Music 图标与定位、`com.tencent.qqmusic` 包名。
- 单模块巨型文件、把 AndroidX 内部包与 vendored 代码直接放进 app 源码树、无测试。

## 7. 复现与限制

- 克隆命令：`git clone --depth 1 https://github.com/2936844336-cpu/PEACE-MUSIC.git tmp/research/refs/PEACE-MUSIC`
- 本调研仅静态阅读；**未构建、未安装、未运行**，也未访问其服务端 `findstars.lnjzzyh.xyz` 或第三方 API。
- 行数统计基于快照 `c73cc0b`；README 的功能列表与源码有少量出入（如“内置音源已不再自动加载”、公网脚本仍保留在 assets 仅用于自检），以源码为准。
