# 主页真实「猜你喜欢」、每日推荐固定封面与标题渐隐滚动

> 2026-12-20 后续迭代（内部记账 v276，仍为 2.7.0 debug / versionCode 10）。本记录覆盖用户连续反馈的四点：右卡要真实推荐、右卡封面是否错配、每日推荐封面每次打开不同、卡片长标题要滚动并以渐隐消失。未改版本号、播放/权益口径或持久化结构。

## 1. 「猜你喜欢」不再是换字的官方歌单

v274 只把右卡标签由「专属推荐」改成「猜你喜欢」，数据仍是首张官方歌单；用户指出这不算真实猜你喜欢。v276 改为两条真实的推荐歌曲通路，实际入口在 `core:data/.../embedded/EmbeddedGuessLike.kt`：

| 状态 | 上游 | UI 如何如实说明 |
| --- | --- | --- |
| 已登录 | `POST /v2/personal_recommend`，`x-router: persnfm.service.kugou.com`；标准 appid 1005 / clientver 20489；只取首次 `action=login` 批次 | 右卡「猜你喜欢」显示本批第一首真实歌曲的封面与标题；点卡进「猜你喜欢」详情，副标题「私人FM · 本次实际返回 N 首」，说明来自酷狗私人FM个性化推荐。 |
| 游客，或登录态下私人FM临时失败 | `POST /rec.songwalk/v1/get_songs`，JSON 体 `{}`，只读公开推荐流 | 同样只在真正拿到歌曲后显示「猜你喜欢」；详情副标题为「漫游推荐 · 本次实际返回 N 首」，说明是公开推荐流的漫游推荐，不冒充账号个性化。 |

- 私人FM只取首批真实返回，不伪造 `action=play` 去扩队列；两个上游都不在客户端生成歌曲、不缓存/落盘推荐结果和个人 token。
- `AppleModels.kt` 增 `GuessLikeSource`、`GuessLikeResult`、`GuessLikeUi`；`AppleApi.guessLike()` 返回歌曲与实际来源。`AppleViewModel` 用代际计数与取消保证较慢的游客/登录请求不会覆盖新模式；退出登录立即清空旧个性化歌曲。顶部刷新每日推荐会重新请求本批真实推荐。
- `HomeFeedRules.plan` 只在 `GuessLikeUi.songs` 有真实可播 `id + hash` 时选 `GuessLikeFeature`；加载中是独立的 `GuessLikeLoading`，失败才退回官方首张歌单并恢复标签「专属推荐」，不再把歌单叫猜你喜欢。歌单类型右卡与网格仍互斥去重；歌曲右卡没有占用官方歌单，所以下方「专属推荐」网格保留全部去重歌单（包括原来的首张）。
- 点右卡已是真实的 `DetailRoute.GuessLike` 歌曲列表；右卡播放键把这一批真实歌曲整体交给既有 `playQueue`，仍逐曲走既有取流/授权/失败提示。

### 1.1 实测：

- 私有FM登录实网：模拟器已登录会话冷启，日志只记公开曲目元数据，一次返回 5 首（如《雨中仙》——音阙诗听、昆玉，封面 `https://imge.kugou.com/stdmusic/320/20231008/20231008155203997104.jpg`）；首页成为 5 首真实队列，`播放猜你喜欢，共 5 首`，点卡详情列出 5 首真实歌名、歌手、时长。多次刷新首批歌曲会轮换（实测出现《才知相思到如今》《雨中仙》《Shiny Diamond (璀璨之钻)》《泪落星河》《最美中国》《踏歌逐梦·2018版》等不同首批），说明不是写死的本地歌曲。
- 公开 songwalk 实网：按用户提供的 `tmp/kg_api_probe/VERIFY_REPORT.md` 与 `probe.js` 核对只读协议，另用临时探测构建走公开流并解析；真实返回 5 首（《千万人之中》——王奕心等），UI 标签「猜你喜欢」、详情准确标注「漫游推荐 · 本次实际返回 5 首」。探测构建已撤回，交付源码已恢复登录优先，游客走公开流。未退出模拟器现有真实账号去破坏登录态；游客 UI 分支由同解析路径实测、规则单测和所给游客探测证据共同覆盖。
- 真实起播：模拟器点右卡播放键后迷你播放器当前歌变为该批第一首，控制键为「暂停」；MediaSession 读回 `PLAYING(3)`（位置约 72 秒），随后用媒体暂停键停止，控制键回「播放」。未把一次成功外推为全部曲目/音质/VIP保证。

## 2. 「时光筹码」封面是《我的盖世英雄》——核查为官方 OST 封面，不是串图

用户截图里右卡标题《时光筹码》，配图却是写着「我的盖世英雄 影视原声」的群像。核查结论：**这是该歌曲的官方 OST 专辑封面，解析没有把别的歌封面配给它。**

- 私人FM原始条目直接包含同一首歌的 `songname/author_name/sizable_cover`；客户端只对同一对象 `raw.optString("sizable_cover")` 归一，UI `AppleArt` 以最终 URL 为键加载，缓存也按 URL 的 SHA-256 分文件，标题与封面没有分表取数的错位路径。
- 用同一套公开目录协议检索「时光筹码」，首条为：歌手张洛一、专辑《我的盖世英雄 网剧OST》、album id `22638308`、封面 `http://imge.kugou.com/stdmusic/{size}/20190613174916720840.jpg`。下载该公开原图到 `tmp/ui/guess-like/catalog-cover-20190613.jpg`，画面正是用户截图里的剧照群像＋「我的盖世英雄 影视原声」。因此保留该真实专辑图，不伪造一张只写歌名的替代图。
- 其他实网批次也能看到标题与图中文字一致/同专辑的例子：如《雨中仙》配音阙诗听水墨字封面；最终交付包首屏《Shiny Diamond (璀璨之钻)》配钻石主题并印有该英文名的封面；公开流《千万人之中》封面即同名专辑图。

## 3. 每日推荐封面每次打开不同：丢弃轮换宣传图，固定为第一批真实歌曲封面

### 3.1 根因证据

同一游客设备对 `POST /everyday_song_recommend?platform=ios` 连续只读四次，`data.creation_date` 均为 `20261220`，`song_list` 前 3 首完全相同（《人生棋子》《山风山风等等我 (治愈版)》《又是一场梨花雪》，首曲封面为 `stdmusic/{size}/20261217/20261217235005498182.jpg`）；但 `data.cover_img_url` 四次分别是：

```
commendpic/20241029/20241029174132267837.jpg
commendpic/20241029/20241029173323802103.jpg
commendpic/20241029/20241029174146716213.jpg
commendpic/20241029/20241029174632333999.jpg
```

旧逻辑优先用这张每次请求都换的 `cover_img_url`，所以同一账号/同一天每次冷启或刷新都可能换图。探测仅保存公开元数据摘要，未写账号。

### 3.2 新显示规则

1. `EmbeddedBackend.normalizeDaily` 不再把 `cover_img_url` 作为每日推荐封面；从本次真实返回且已归一的歌曲中，按原顺序取第一首具有 `http(s)` 封面 URL 的歌曲封面，写入稳定的 `DailyResult.coverUrl`。没有可用歌曲封面时给空串，由现有渐变/音符占位承接；不回退到轮换宣传图。
2. `HomeFeedRules.plan` 同样只从 `daily.items` 顺序取第一张真实有效歌曲封面，不再用 `daily.coverUrl` 兜底；`artKey` 仍按 `daily_${date}` 稳定。规则即使收到外部传入的轮换活动图也不会采用。
3. 主页左卡、DailyPayload 的 `coverUrl` 消费者与每日推荐详情使用同一稳定结果；右卡真实歌曲封面逻辑不受影响。

### 3.3 验证

- `HomeFeedRulesTest` 新增两项：同一批歌曲配两张不同上游宣传图，卡片封面与 `artKey` 完全不变；首曲无海报/后曲为本地非法 URL 时取下一首真实歌曲的 `https` 封面，播放队列顺序与数量不变。
- 最终包模拟器两次真正强停冷启：后台非个性化每日推荐内容正常加载，左卡封面取图像内部矩形 `(125,450)-(635,950)` 逐通道 `ImageChops.difference` 极值 `(0,0)`、平均绝对差 `0.0`；两次右卡首批真实歌曲标题不同（如《泪落星河》→《最美中国》），排除截图未刷新或拿旧图的可能。证据只留 `tmp/ui/guess-like/final2/`，不把含账号的整屏图加入仓库。

## 4. 主页卡片标题：长标题滚动，边缘渐隐，不留省略号

`HomeScreen.kt` 的 `FeatureTileTitle` 用于双卡主标题（每日推荐、猜你喜欢真实歌曲、回退官方歌单/电台）：

- 用 `TextMeasurer` 在同一 `TextStyle`、单行不换行条件下量出文本宽度，仅当大于卡片可用宽度时启用 `basicMarquee`：水平往返、首轮延迟 900ms、周期间隔 1400ms、30dp/s；不换行、`TextOverflow.Clip`，没有省略号。短标题保持静止，不虚报溢出。
- 溢出时对滚动层使用离屏合成与 `BlendMode.DstIn` 水平 alpha 遮罩：左右各 24dp（约卡片宽度 21.5%）从透明线性过渡到全不透明，中间保持清晰；文字在玻璃背景上真正淡入淡出，而不是用不透明底色块遮挡或突然裁断。该遮罩是绘制层透明混合，不改文字语义、不改封面/背景。
- 系统动画尺度为 0 时不做自动滚动，标题允许两行并 `Clip`；用户要求查看的默认动画路径为滚动渐隐。

### 4.1 实测

最终安装包上右卡《踏歌逐梦·2018版》为溢出长标题，连续截取 14 帧：文字位置连续往返并出现循环间距，整段无省略号。对标题区域逐列统计最大亮度，左缘从背景约 84 依次升为 123→173→223→234 才进入清晰区，证明边缘是有 alpha 渐变的渐隐而非硬切；抽帧证据 `tmp/ui/guess-like/final2/mask/mask-strip.png`。此前未完成溢出判定时实测边缘直接满亮度 232，修正后已出现上述渐变。短标题《泪落星河》等保持静止。

## 5. 最终构建与边界

- 命令：`cd E:\AI\android; gradle.bat testDebugUnitTest assembleDebug --console=plain`。最终构建成功；汇总各模块 JUnit XML **68 项、0 failures、0 errors、0 skipped**，其中 `HomeFeedRulesTest` 14 项全过。工作区同时包含同伴的封面缓存、底栏滚动收缩与排行榜页改动，均在本轮全量测试中通过。
- 交付：[dist/wuku-debug.apk](../dist/wuku-debug.apk)，**78,292,944 bytes**，SHA-256 `b313ac6f6184dbbfef0ee80469a29d3afc487d40962d0d8ed9759d12e636b5f7`；`versionName 2.7.0` / `versionCode 10`；已覆盖安装 emulator-5554 并强停冷启核对。
- 主要源码：`core/data/.../embedded/EmbeddedGuessLike.kt`（新增）、同目录 `EmbeddedBackend.kt`、`core/data/.../AppleApi.kt` 与 `AppleModels.kt`、`app/.../HomeFeedRules.kt`、`HomeScreen.kt`、`AppleViewModel.kt`、`DetailScreen.kt`、`AppleRoot.kt`、`app/src/test/.../HomeFeedRulesTest.kt`。
- 证据边界：实网结果会随时间/账号变化，所列歌名、数量、播放量是当时快照；只验证了本次可观察行为，不宣称全部歌曲可完整播放或所有音质。模拟器为共享测试设备，含昵称/历史记录的原始截图与 XML 只留 `tmp/`，不进仓库、不打印凭证或签名音频 URL。
