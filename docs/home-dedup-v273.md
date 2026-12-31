# v273 主页去重与专属推荐改版（2026-12-19）

> 版本仍为 2.7.0 debug / versionCode 10（内部迭代号 v273）。本轮只调整展示层的信息架构与一个按需播放歌单的 ViewModel 分支；未改上游端点、签名、权益核验、播放授权、持久化结构或参考项目依赖。

## 1. 起因与旧主页审计

用户反馈主页模块重复，并给出无酷当前主页截图与官方「推荐」页截图。只读核对源码后确认：旧主页 5 个内容模块里 4 个来自同一份 `state.daily.items` 或同一份 `state.browse.playlists`，只有「最近播放」独立。

| 旧主页模块 | 实际来源 | 问题 |
| --- | --- | --- |
| 今日精选 · 每日推荐 | `items.first()` 的封面；播放键播整个 `items` | 日推第一个包装；未显示官方 `daily.coverUrl` |
| 会员专享 · 多听 N 首 | `items.drop(30)`（`bonusReceived > 0` 且 `size > 30`）；封面 `bonus.first()`；点击仍进同一日推详情 | 把同一批日推按 0..29 / 30..59 切开伪装成第二张推荐卡；会员权益被当成内容模块 |
| 为你推荐的歌曲 | `base.drop(1).take(6)`，即基础 30 首里的第 2–7 首 | 日推第三个包装；“播放全部”播整个 `items`（60 首）而区域只显示 6 行；副标题“从 60 首中精选”与顺序切片不符 |
| 最近播放 | `library.recents.take(10)` | 独立，保留 |
| 编辑精选 | `browse.playlists.take(8)`，来自 `/v2/special_recommend` | 与「新发现 → 精选歌单」同一份数据、两个标题；“来自歌单广场”与实际官方专属推荐接口不符 |
| 游客第二张卡「漫游模式 · 无酷电台」 | `RadioStations.daily`，队列仍为 `daily.items` | 日推同源队列换名为电台，第三次露出 |

旧逻辑位置：`HomeScreen.kt` 的 `base/bonus/picks`、`FeatureTile` 两张卡、`picks_header/picks_card`、`editorial_header/editorial_row`；`AppleViewModel.loadDetail(Radio)` 的 daily 分支；`BrowseScreen.kt` 的精选歌单网格。以上旧切片已从主页移除。

## 2. 官方截图与参考项目对照（静态，仅说明结构）

- **用户提供的官方推荐页截图**：顶部「乐库 / 猜你喜欢 / 每日推荐 / 排行榜 / 更多」是圆形功能入口，不是内容预览卡；主体为「专属推荐」歌单卡，附真实播放量；首屏没有把每日推荐拆成多张歌曲卡或歌曲列表。此处只依据该截图描述，不外推到官方所有页面与版本。
- **Samoyed Music**（`tmp/research/refs/Samoyed0107__Samoyed-Music`）：`DiscoverScreen.kt` Hero = 歌单推荐 / 专辑推荐 / 新歌推荐；后接「今日推荐」歌曲列表与「为你推荐」歌单行；各自由专辑、新歌、`/everyday_song_recommend`、`/v2/special_recommend` 等仓库支撑。它也有轻微复用：第一张歌单同时进入 Hero 与推荐行；本实现明确避免该重复。
- **时音 ShiYin**（`tmp/research/refs/bamboostrip__shiyin-music`）：推荐 tab 的「猜你喜欢」特性卡是 `/personal/fm` 私人 FM（每日推荐只作卡内次级入口），随后「大家都在听」用 `daily.songs` 一次，再后是独立 `/top/card` 推荐歌曲卡、推荐歌单、`/top/song` 新歌速递；`fetchData` 并发拉四路数据。
- **VibeMusic**（`tmp/research/refs/j4587698__VibeMusic`）：`DiscoverView.axaml` / `DiscoverPageViewModel.cs` 依次为新歌速递、猜你喜欢 FM / 私人电台、Youth 推荐（`/top/card`，cardId 3005，30 首），是不同来源；Hero 取新歌第一首属轻度复用；私人 FM 失败时才降级到日推并明确提示“已切到每日推荐电台”。
- **MoeTune / 元音**（`tmp/research/refs/3884634611-cloud__moetune`）：主页双入口卡是「每日推荐 · 每天 30 首」与「猜你喜欢 · 推荐歌单」，再加最近播放；简单但两卡是不同内容类型，没有把同一份日推切片成两张内容卡。
- 参考项目只做静态阅读，本轮没有构建、运行或复制它们的源码/素材/凭证；v273 没有把它们的接口接入无酷。

## 3. 落地方案

### 3.1 主页（`:app/.../apple/HomeScreen.kt` + 新增 `HomeFeedRules.kt`）

模块顺序：顶部问候/刷新/头像（未改，仍 `FluidBackdrop` 暖色动态背景）→ 首行双卡 → 游客登录提示（未改，仅未登录显示）→「专属推荐」两列歌单网格 →「最近播放」。液态底栏/迷你播放器未改。

- **左卡「今日精选 · 每日推荐」**：唯一使用日推的卡片。封面用官方 `daily.coverUrl`（仅接受 `http(s)`，否则回退首曲封面）；保留原玻璃圆角卡尺寸与播放键。会员加赠仅当 `entitlement.bonusReceived > 0` 且上游实际返回超过基础 30 首时显示金色角标“会员加赠 +N 首”（N 取实际额外列出的数量）；不再有独立「多听 N 首」卡、队列或封面。点击整卡仍打开既有日推详情页（详情页原样保留全部/基础/加赠筛选）；播放键播放今天实际返回的整份 `daily.items`，按钮可访问性描述含真实首数。
- **右卡（独立来源）**：优先取 `browse.playlists` 的第一张有效官方专属推荐歌单；显示其真实封面、标题、真实播放量角标（`formatCount(playCount)`，`playCount <= 0` 不显示）。点卡打开歌单详情；点播放键调用 `AppleViewModel.playRemotePlaylist` 按需取 `api.playlist(id)` 后 `playQueue` 播放，无需先打开详情。歌单加载中显示同尺寸玻璃骨架与转圈（不伪造内容）；已结束加载但列表为空时退到真实的 `RadioStations.themes.first()`（现为「华语流行」主题电台，由酷狗实时搜索编制，队列独立于日推），用同尺寸渐变电台卡展示。
- **下方「专属推荐」**：标题与副标题“来自酷狗音乐官方推荐歌单”对齐 `/v2/special_recommend` 实际含义。两列网格使用共享 `PlaylistGridCard`（封面 + 真实播放量胶囊 + 最多两行标题 + 作者；20dp 圆角），只展示 `playlists.drop(1)`；输入先过滤空 id、按 id 去重，因此首张不会在网格再次出现。`browse` 失败为空时该段整体不显示。
- **「最近播放」**：沿用原 `RecentCard` 横滑与“查看全部”，数据仍为本机真实出声记录 `library.recents.take(10)`；不并入任何上游推荐。若太久无记录则不显示。
- 旧的 `FluidLoginHint`、`RecentCard`、问候逻辑保持；`EditorialCard` 及主页旧的 picks/多听/编辑精选代码删除。规则投影全部集中在 `HomeFeedRules.plan`，主页不再自行切 `daily.items`。

### 3.2 新发现（`BrowseScreen.kt`）

- 移除同一份 `browse.playlists` 的「精选歌单」两列网格（代码与组件移至 `AppleComponents.kt` 的共享 `PlaylistGridCard` 供主页使用），**新发现只保留「排行榜」横滑与「大家都在搜」热搜词**；空态判断改为 `charts.isEmpty() && hot.isEmpty()`，文案改为“没有返回可用的榜单或热搜”。加载/错误/刷新沿用原样，未改 `api.browse()` 或上游调用。
- 因为 `browse` 仍在 ViewModel `init` 拉取并有同一状态，主页的歌单/播放量来自真实 `/v2/special_recommend` 返回；新发现刷新也会更新它。

### 3.3 无酷电台 1 → 每日推荐电台（`core:data/.../apple/AppleModels.kt`、`RadioScreen.kt`、`DetailScreen.kt`）

- `RadioStations.daily.title` 改为「每日推荐电台」，tagline 改为“把今天的每日推荐连成一条电台队列，想听就接着听。”；id 仍为 `daily`，队列逻辑仍取 `daily.items`（保留历史语义）。
- `RadioScreen` hero 不再硬编码「无酷电台 1 / 编辑电台·每日更新」，改读 `station.title`，眉题“每日推荐 · 同源电台”，计数“同源日推 · N 首”；`DetailScreen` 该站副标题“每日推荐电台 · 同源日推”。它不再出现在主页双卡，只作广播页中显式标明同源的入口，不冒充独立算法推荐。
- 普通官方专属推荐歌单详情副标题从“精选歌单”改为“官方专属推荐”。

### 3.4 按需播放专属推荐（`AppleViewModel.kt`）

- 新增 `featuredPlaylistJob` 与 `playbackIntentGeneration`。`playRemotePlaylist(playlist)` 记录当前代际，取消上一笔页面内歌单取数请求，协程内 `api.playlist(playlist.id)`；仅当代际未变且列表非空时 `playQueue(detail.songs, 0, title)`。空列表提示“这个歌单暂时没有可播放的歌曲”，`ApiException` 提示“播放歌单失败：…”，不记录或回显任何 URL/凭证。
- `playQueue` 入口自增 `playbackIntentGeneration`，因此用户在歌单取数途中若已点播别的歌曲/队列，较慢返回的旧请求被丢弃，不抢走当前播放。无新增上游端点、无签名逻辑变化、无持久化变化。

### 3.5 命名与视觉说明

- 保留 `ListenNowScreen` + `FluidBackdrop` 暖色动态背景、顶部问候/刷新/头像、玻璃圆角双卡（仍 28dp 容器/21dp 封面/原排版尺寸）、液态底栏/迷你播放器。
- 日推角标沿用无酷原有会员金（`#FFD60A` 底 + 深色字）；歌单播放量沿用榜单/歌单既有深色半透明胶囊 + 白色字，直接复用 `AppleType`、`colors` 设计语汇，无参考项目素材/字体/图标。

## 4. 改动文件

| 文件 | 改动 |
| --- | --- |
| `android/app/src/main/java/com/cleartune/music/apple/HomeFeedRules.kt` | 新增：纯投影 `HomeFeedRules.plan`、`HomeDailyFeature`、`HomeSecondaryFeature`、`HomeFeedPlan`（日推单卡/权益角标/歌单首张与网格互斥/加载占位/电台回退/最近播放上限 10） |
| `android/app/src/main/java/com/cleartune/music/apple/HomeScreen.kt` | 重排主页模块；通用玻璃 `FeatureTile`（封面 + 角标 + 描述）；新增骨架与电台回退卡；删除多听卡、日推 picks、编辑精选；保留登录提示/最近播放/问候 |
| `android/app/src/main/java/com/cleartune/music/apple/AppleComponents.kt` | 新增共享 `PlaylistGridCard`（20dp 圆角），供主页专属推荐网格 |
| `android/app/src/main/java/com/cleartune/music/apple/BrowseScreen.kt` | 移除同源歌单网格/私有卡片/空态判定与未用 imports；只留排行榜、热搜 |
| `android/app/src/main/java/com/cleartune/music/apple/AppleViewModel.kt` | 新增 `playRemotePlaylist` 与代际保护；`playQueue` 自增代际 |
| `android/core/data/src/main/java/com/cleartune/music/apple/AppleModels.kt` | `RadioStations.daily` 标题/tagline 明确为每日推荐同源电台 |
| `android/app/src/main/java/com/cleartune/music/apple/RadioScreen.kt` | hero 文案与标题跟随 station，明示同源日推 |
| `android/app/src/main/java/com/cleartune/music/apple/DetailScreen.kt` | 每日推荐电台与官方专属推荐副标题命名 |
| `android/app/src/test/java/com/cleartune/music/apple/HomeFeedRulesTest.kt` | 新增 7 项 JVM 单测 |
| `AGENTS.md` | 更新 v273 基线、主页定稿规则、验证边界与当前备忘（仍 ≤16 KB） |
| `README.md` | 当前交付包大小/SHA-256、v273 主页与三页行为说明；旧 v270 截图明确标为历史、不再冒充现行排版 |

## 5. 验证与证据

### 5.1 构建与 JVM 测试

```
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain
```

- 结果：`BUILD SUCCESSFUL`；汇总所有模块 `build/test-results/testDebugUnitTest/TEST-*.xml` 共 **49** 项测试、**0** failures、**0** errors、**0** skipped。v272 基线为 42 项，本轮新增 `HomeFeedRulesTest` 7 项（全部通过）；原 `GlassPolicyTest`、`MotionPolicyTest`、`PlaybackRestoreRulesTest`、`PlayerDismissRulesTest`、`PlayerGlassContinuityTest`、`PlayerSecondBatchRulesTest`、核心数据/设计系统既有测试保持通过。
- `HomeFeedRulesTest` 覆盖：日推仅投影为一张卡且播放队列为完整返回列表；官方封面缺失回退首曲封面且游客无权益角标；只有已核验加赠且实际返回额外歌曲才显示 +N，声明加赠但无额外歌曲/无权益但多返回均不显示角标；首张专属歌单进右卡且从网格剔除、重复 id 折叠；加载中为 Loading；加载结束无歌单时回退独立主题电台（id 非 daily）；最近播放只取本机前 10；`RadioStations.daily` 名称/tagline 明示每日推荐同源。
- 构建仅原 `DetailScreen.kt` 的既有 `QueueMusic/ArrowBack` 弃用警告；无新增编译错误。

### 5.2 最终 APK

- 产物：`E:\AI\android\app\build\outputs\apk\debug\app-debug.apk` 已复制为交付 `E:\AI\dist\wuku-debug.apk`（覆盖 v272 旧包）。
- 大小：**78,118,412 bytes**；SHA-256：`2e334a67720af9006d1a2f63c3024c58b62515d28fd85f2d155d59d9f4906ee9`（与 `AGENTS.md` 一致；tmp 中另有原始哈希记录）。

### 5.3 模拟器实测（emulator-5554，1440×3200，已登录会话）

说明：UI dump 与截屏含真实账号昵称/头像/最近播放，只保存在 `tmp/ui/home-dedup/` 作为本轮内部证据，不复制进 docs、不提交、不作为交付素材。以下只记界面数值与行为。

1. **安装与冷启**：`adb install -r` 最终 `dist` 包成功，`am force-stop` 后冷启 `MainActivity` 成功，无 `AndroidRuntime:E` 崩溃。Root 默认回主页，暖色 FluidBackdrop 仍在。
2. **主页首屏 UI dump/截图核对**：
   - 左卡出现 `今日精选 / 每日推荐 / 播放每日推荐，共 60 首`，封面是官方日推封面，左上金色角标 `会员加赠 +30 首`；不再有独立 `多听 30 首` 卡。
   - 右卡为 `专属推荐`，显示官方歌单真实标题/封面与播放量胶囊（实测 `2470.3万`），其标题与封面不在下方网格重复。
   - 下方 SectionHeader `专属推荐 / 来自酷狗音乐官方推荐歌单`，两列网格显示余下歌单，带播放量（实测如 `97.6万`、`1771.1万`、`334.3万`、`3.7万`、`663.2万`）与作者，卡片圆角 20dp 与主页玻璃卡风格协调；最后一行只有一张时左对齐。
   - `为你推荐的歌曲`、`编辑精选`、`来自酷狗音乐歌单广场`、`无酷电台 1`、`多听 30 首` 均不在 UI 文本/描述中。
3. **滚动至底部**：网格最后一行后出现 `最近播放 / 查看全部` 与本地最近卡片（原有横滑）；底部液态迷你播放器/Dock 正常。
4. **专属推荐按需播放**：按 UI dump 点击右卡播放按钮（原意象素中心约 1276,1105）后，页内拉取歌单成功；迷你播放器主按钮描述由 `播放` 变为 `暂停`，说明进入播放态；滚动到底见 `最近播放` 新增了该歌单第一首（即真实出声/起播被记录）。随后手动暂停，主按钮回到 `播放`。未测实际音质/整首授权时长，未打印上游签名 URL 或任何凭证。
5. **新发现**：切到底栏「新发现」，UI dump 只含 `排行榜`（TOP500/星曜星光榜/内地榜等真实卡）与 `大家都在搜` 热搜词；不再有 `精选歌单` 区域或同一歌单重复。
6. **广播**：切到「广播」，UI dump 显示 `每日推荐 · 同源电台 / 每日推荐电台 / 同源日推 · 60 首 / 开始收听 / 主题电台`；证明改名与同源标注生效，仍保留原主题电台列表。
7. **最终包复验**：清理 imports 后重新 `testDebugUnitTest assembleDebug` 并覆盖 `dist`，再次 `install -r` 最终包、强停冷启，确认主页文本、角标、专属推荐网格与无旧重复文案；最终包冷启显示正常。

### 5.4 未覆盖/边界

- 未写 Compose UI 仪器测试；本轮 UI 核对靠模拟器截图 + uiautomator dump + adb 点击，不是自动化视觉回归。
- 加载骨架 `FeatureTileLoading` 与断网/无歌单时 `RadioFeatureTile` 回退仅在 JVM `HomeFeedRulesTest` 验证数据投影；未在模拟器强制断网/制造空歌单来目测两态。`RadioFeatureTile` 复用广播 StationCard 的渐变/图标语汇，代码可编译但无截图证据。
- 未复测 VIP/320/flac 整首、实际输出档位/权益、真实云收藏写、实体机/低端耗电、深色/静态玻璃回退或不同字号；这些沿用 v272 边界，不把本轮 UI 冒烟当全量回归。
- 未改 `server/`、`EmbeddedCatalog/EmbeddedBackend`、`KugouTransport`、播放授权分类、`HomeFeedRules` 之外的数据模型（仅电台展示名称/tagline）；无新参考依赖，没有复制参考项目代码/素材/凭证。
