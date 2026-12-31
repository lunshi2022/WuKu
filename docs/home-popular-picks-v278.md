# v278：右卡接入真实「热门好歌精选」

> 核实：2026-12-20 09:50（上海）。仍为 2.7.0 debug / versionCode 10。用户从上一轮在线候选里选择「热门好歌精选」；本记录只说明这个明确选择的官方单曲推荐卡，不把任何其他流称作官方「猜你喜欢」。

## 1. 来源与选择

- 上游模块：MakcRe `module/top_card.js` 的 `card_id=3`，官方注释与 interface 类型均称 **热门好歌精选**；其他项目 Aurora cpplayer `src/modules/top.rs`、md3Music Rust 网关也有对应 `single_card_recommend` 单卡实现，作为静态交叉核对。
- v278 的真实请求：`POST https://gateway.kugou.com/singlecardrec.service/v1/single_card_recommend`；query 带 `card_id=3`、`area_code=1`、`platform=ios` 等，JSON body 为标准版 Android 客户端上下文。签名常量与协议细节留在内嵌实现，不在文档记录凭证或完整签名 URL。
- 只读性质：仅取推荐元数据，不发播放上报、不写远端收藏或账号数据。返回的歌曲列表是瞬态内存状态，不落盘、不冒充每日推荐、不挤占官方歌单。

## 2. 实现

- 新增 `android/core/data/.../embedded/EmbeddedPopularPicks.kt`：`EmbeddedBackend.popularPicks()` 发上述只读请求（[§5](#5-2026-12-20-1310-修正官方卡片批次与-30-首个性化分支) 补充官方固定字段并校验分支），从 `data.song_list` 逐条用既有 `KugouNormalize.normalizeSong` 归一；只保留同时有非空 `id` 与可播放身份 `hash` 的真实条目。已有归一保留该模块真实 `sizable_cover`、`songname`、`author_name`、`hash`、`album_audio_id`、`album_id` 等，封面直接取同一条歌曲对象，不按标题去别的歌单找图，也不生成替代封面。
- `AppleApi.popularPicks()` 解析成 `List<Song>`。`AppleModels` 删除 v276 遗留的私人FM/漫游 `GuessLikeSource`、`GuessLikeResult`、`GuessLikeUi` 与旧路由，改成明确的 `PopularPicksUi` 和 `DetailRoute.PopularPicks`；旧模块名与取数代码在客户端源码中不再存在。
- `AppleViewModel`：`popularPicksJob` 与代际计数管理加载，随每日推荐首载和下拉刷新重新取一批；较慢旧请求不能覆盖新刷新。刷新期间已有真实歌曲保持展示；首次加载且无数据才显示对应加载骨架。空结果记明确错误，不缓存空壳当推荐。登出或会话过期清空旧账号批次，再按新会话加载，避免把上一账号返回的歌曲留在界面。
- `HomeFeedRules`：完整可播的 `PopularPicksUi.songs` 去重后优先成为 `TopPicksFeature`，且**歌曲卡不占用歌单名额**，下方仍保留所有去重官方歌单。`TopPicksLoading` 独立于官方歌单的 `PlaylistLoading`。只有上游失败/空结果才诚实降级：首张官方歌单标「专属推荐」并提供独立主题电台兜底；正常成功路径右卡只属于热门好歌精选，右卡标题与下方板块不重复。
- 主页右卡：小标签「热门好歌精选」，大标题为本次真实首曲名，封面为同曲真实专辑艺术，封面左下显示该曲真实歌手胶囊；左下角歌曲封面与点播键互相独立。点卡只打开已经取回的真实批次，不额外发请求；详情标题「热门好歌精选」，副标题「官方单曲推荐 · 本次实际返回 N 首」，列全批可播歌曲，已有播放全部/随机/单曲更多或点播入口。播放键把整批真实 `Song` 队列交既有播放链路，队列名「热门好歌精选」。封面键 `popular_picks_{id}`，详情背景键同源，避免与其他卡串缓存。
- 下方：官方「专属推荐」继续由 `featuredPlaylists()` 调真实 `/v2/special_recommend` 返回，两列卡片显示官方封面、标题、创建者和真实播放量。无最近播放模块，也未把旧的私人FM或漫游重新接入。

## 3. 实机证据（最终包）

> 以下 §3/§4 的「30 首」是 v278 初版误把个性化推荐分支当作官方卡片的错误结果，已由 §5 修正并替换最终包；原文仅作历史记录。

1. 最终包安装后 warm/cold 启动成功，焦点为 `com.cleartune.music/.MainActivity`，`ClearTunePopularPicks` 与 AndroidRuntime 无错误日志。
2. 主页 UI dump `tmp/ui/guess-like/home-v278c.xml`：左卡标题「每日推荐」，标签「今日精选」，播放说明「播放每日推荐，共 60 首」（当时为已登录会话的实际返回）；右卡标签「热门好歌精选」，封面左下歌手「郑源」，主标题「只是路过」，点播说明「播放热门好歌精选，共 30 首」。真实截图 `tmp/ui/guess-like/home-v278c.png` 中右卡是《关于我的……（2025国语原创专辑）》的郑源人物专辑图，标题、歌手和封面属于同一返回对象。下方只有一个「专属推荐」板块标题与副标题「来自酷狗音乐官方推荐歌单」，两列分别为《8090经典老歌500首大全｜怀念逝去的青春》等不同真实官方歌单，带 1565.5万/78.6万等真实播放量，没有「最近播放」或「猜你喜欢」标签。
3. 点右卡进入详情：`tmp/ui/guess-like/detail-v278.xml` 标题「热门好歌精选」，显示「官方单曲推荐 · 本次实际返回 30 首」和说明；曲目首项《只是路过》郑源 · 《关于我的……（2025国语原创专辑）》，后续《枕边人》李袁杰/金南玲、《糖都没你甜》季彦霖、《明天，你好》牛奶咖啡等，与右卡首曲一致。证据截图 `detail-v278.png` 保留内部（含账号环境，不入仓库）。
4. 点右卡播放圆钮，最终包实机 `dumpsys media_session`：无酷 `state=PLAYING(3)`，位置推进，UI 迷你播放器当前曲《只是路过》/郑源，按钮说明变为「暂停」。验证后发系统媒体暂停键，最终 `state=PAUSED(2)`、speed=0，未让它继续出声。详细响应数量由上游当次决定：此前合成游客只读样本曾拿到 15 首，最终登录实机返回 30 首；产品只显示实际批次数量，不写死 15/30。
5. 自动证据边界：本轮为 debug 模拟器；对最终选中批次的第一曲确认了真实起播、暂停、UI/媒体会话一致，未逐首播放全部 30 首，不代表所有歌曲的权益/音质标签均核对；未测真机、低端、耗电、发布签名。此模块是用户选定的官方单曲推荐卡，官方主页「猜你喜欢」聚合流的完整真实子请求仍另案待闭合，二者不混称。

## 4. 构建与交付

- `gradle testDebugUnitTest assembleDebug --console=plain`：**BUILD SUCCESSFUL in 34s**。全部模块该次 JVM 测试 **67 项，0 failures，0 errors，0 skipped**；`HomeFeedRulesTest` 14 项，新增真实歌曲驱动右卡、全部官方歌单仍保留、加载状态分离、空/错误回退与缺 hash 不驱动歌曲卡等测试。其他模块工作区的并行 UI 改动保持不动。
- 最终交付 `dist/wuku-debug.apk`：**78,275,808 bytes**，SHA-256 **`9b9336ba6fb96c01027717c49cc0c4bf519a50d602338c0e0013c5ecdb2f4d98`**，与 Gradle 输出一致；覆盖安装 emulator-5554，记录安装时间 2026-12-20 09:49:18，当前包即上述实测包。
- 临时游客探针 `tmp/probe_more_recommend.js`、`tmp/probe_more_detail.js` 与 `tmp/ui/guess-like/more_*` 只作候选研究，不在交付源码或 APK 内；交付内嵌实现为独立 Kotlin。

## 5. 2026-12-20 13:10 修正：官方卡片批次与 30 首个性化分支

### 5.1 根因

- 官方 Android 22.0.0 的 `com.kugou.android.app.newtingtab.binder.a1` 构造该请求时，除 `card_id=3`、`module_id=1` 外，在 body 中**无条件发送 `rec_vip_info`**（`GuessYouLikeHelper.y()`，普通账号为空字符串）；其响应解析按行读取 `rec_source_type`。
- 旧实现省略了 `rec_vip_info`。同一账号/设备下实测：省略该字段时，`card_id=3` 返回 `song_list_size=30`、逐行 `rec_source_type=2`、`rec_desc` 为「🔥热门好歌精选」或「🔥全网都在单曲循环」的个性化流（每次请求歌名都变，曾出现《一纸婚书》《孤芳不自赏》等 30 首，或《这该死的爱》等另一批 30 首，并出现无歌手名的条目）；发送 `rec_vip_info=""` 后返回 `song_list_size=15`、逐行 `rec_source_type=0`、`rec_desc=热门好歌精选` 的官方卡片批次。`rec_vip_info` 在 body 中缺失与显式空串会被上游当成两种请求。
- 官方卡片批次也会随时间/场次轮换曲目（不同时刻实测可见《任天堂》《锁》《Magic》等不同 15 首），所以**不写死具体歌名或固定 15 首**，而是按分支元数据识别。

### 5.2 修复

- `EmbeddedPopularPicks.kt` 现在发送 `module_id=1`，并在 JSON body 显式写入 `rec_vip_info=""`。
- 新增纯规则 `PopularPicksCardRules.isOfficialCardBatch(cardId, sourceTypes)`：仅当响应 `data.card_id=3` 且每条原始歌曲的 `rec_source_type=0` 时才接受；否则抛出 `ApiException(..., "POPULAR_PICKS_UNOFFICIAL_BRANCH", 502)`，主页按既有空/错误路径降级，不把 30 首个性化流展示为官方卡片。
- 新增 `PopularPicksCardRulesTest`（3 项）：接受官方 3 号卡；拒绝 30 行 `rec_source_type=2` 及混合批次；拒绝错卡号、空列表、缺失或空来源类型。

### 5.3 验证（最终包）

- `testDebugUnitTest assembleDebug`：**BUILD SUCCESSFUL in 19s**，全部模块 JVM 测试 **89 项，0 failures，0 errors，0 skipped**（含新增 3 项）。
- 交付 `dist/wuku-debug.apk`：**78,546,824 bytes**，SHA-256 **`893dac2b37ca9f5d858f72319c1ff88480753b00b64d8aaf6d4249a40c5cde4d`**；覆盖安装 emulator-5554（已登录真账号），强停后冷启。
- 冷启主页 dump `tmp/fix-home.xml`：右卡标签「热门好歌精选」、首曲「晚风 (走心版)」/「怪哥」，播放说明「播放热门好歌精选，共 15 首」；不再出现 30 首个性化流。
- 点卡进入详情 dump `tmp/fix-detail.xml`、截图 `tmp/fix-detail.png`：标题「热门好歌精选」，曲目「15 首」；可见首曲《Magic》Foyon、Rumusen，其后《摇出新感觉 (车载硬曲DJ)》《不后悔》《情人》《冷冷的雪漫天纷飞 (现场版)》《长安姑娘 (红尘来去散无痕)》《Missing My Lover 2.0 (顶级音质版)》等，均与同次上游官方卡片响应一致。
- 点「播放全部」：`dumpsys media_session` 为 `state=PLAYING(3)`、position 推进（2840ms），日志 `playback ready: path=legacy requested=128 actual=128 format=mp3`；发系统媒体暂停键后为 `state=PAUSED(2)`、speed=0。
- 边界：仍为 debug 模拟器验证，未逐首播放全部 15 首，也未覆盖不同账号/地区可能出现的其他官方卡片轮换；若上游未来更改分支标识，校验会整批拒绝并显式报错，而不会误标。

## 6. 2026-12-20 13:16 修正：歌曲行副标题只显示歌手（对齐官方）

### 6.1 用户反馈与误判范围

- 用户澄清第一轮诉求不是「列表 30 首长」，而是**所有歌曲行的歌手位置信息过多**：`AppleSongRow` 把副标题拼成「歌手 · 专辑」，例如「流浪的蛙蛙 · 斗破苍穹 动画特别篇」「浜崎あゆみ · Colours」，长专辑名把整行挤满甚至省略。§5 的官方分支修正是另一项仍有效的独立问题，但并未解决该版式问题。

### 6.2 官方与对照项目

- 官方 KuGou Android **22.0.0** 已在 `emulator-5554` 以游客态实机打开对照：官方首页「精选好歌随心听」卡及点「更多内容」后的完整列表页，标题下一行**只显示歌手名**（如 `林宥嘉`、`Jung Kook、Jack Harlow`、`ChroNoiR`、`阿兰、三Z-STUDIO、HOYO-MiX`、`The 1999`），后面只接限免/蝰蛇母带/MV 等徽标；**不显示专辑名**。官方 UI dump `tmp/kg-official-list2.xml`、截图 `tmp/kg-official-list2.png`。
- 对照项目：Samoyed-Music 的 `RecommendedSongRow`（`DiscoverScreen.kt:795,846`）副标题直接 `text = song.artist`；时音 `lib/ui/widgets/app_song_row.dart:210` 默认副标题 `widget.subtitle ?? song.artist`。两侧均把专辑留在播放/详情元数据，不拼入列表歌手行。

### 6.3 修复与验证

- `android/app/.../apple/AppleComponents.kt` 的共享 `AppleSongRow` 副标题改为直接使用 `song.artist`；删除「非空且不等于标题/歌手时追加 ` · 专辑`」的拼接。详情页（日推/榜单/歌单/PopularPicks）、搜索结果、个人中心歌曲列表共用该组件，因此全部同步生效；专辑字段本身与 MediaSession/播放器元数据不变。
- `testDebugUnitTest assembleDebug`：**BUILD SUCCESSFUL in 26s**，全部 JVM 测试 **89 项，0 failures，0 errors，0 skipped**。
- 最终交付 `dist/wuku-debug.apk`：**78,546,532 bytes**，SHA-256 **`0b4ea9fc293cc59ea32215b25381bc3d1eb91e15e56826cc05fdda8cfe1ef278`**（§5.3 的包已被本版取代）；覆盖安装 emulator-5554 后冷启。
- 重开「热门好歌精选」详情：截图 `tmp/artist-detail.png`、dump `tmp/artist-detail.xml`；歌手行只显示 `HoneyWorks、かぴ`、`王一佳`、`亮声open`、`阿禹ayy`、`古巨基、黄子弘凡`、`木炎、DJ法老王`、`魏翔` 等，不再出现 ` · 专辑名`；列表仍为官方卡片 15 首，播放器元数据未受影响。
