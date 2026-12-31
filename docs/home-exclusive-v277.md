# v277：撤回误判的「猜你喜欢」取数，主页改为「专属推荐」板块

> 核实：2026-12-20 09:20（上海）。基线仍为 2.7.0 / versionCode 10 的 debug 包。
> 本轮结论分两件事：**先纠正接口判断**，再交付已经实测的界面修改。官方猜你喜欢链路的静态来源已定位；真实运行参数尚未完整复现，因此现行包没有把任何近似接口继续标成「猜你喜欢」。

## 1. 先纠错：v276 选错了取数

v276 把以下两条真实上游流当作官方主页「猜你喜欢」英雄卡：

| v276 用的接口 | 官方 v22.0.0 中的实际协议 | 结论 |
|---|---|---|
| `POST /v2/personal_recommend`（`persnfm.service.kugou.com`，`action=login`） | `NewPersonfmProtocol$PersonalRecommendService`，所在 `com.kugou.android.mymusic` 私人FM模块 | 是私人FM的推荐服务，不是官方主页「猜你喜欢」英雄卡的数据源。即使歌曲真实、可播，也不能据此把它标成猜你喜欢。 |
| `POST /rec.songwalk/v1/get_songs`（`gateway.kugou.com`） | `classes23.dex` → `com.kugou.android.mymusic.roam.RoamHelper`，方法名 `getSceneRecommend`；解析类 `mymusic.roam.a` 的缺省说明是「歌曲漫游」「根据你的听歌口味漫游」 | 是「歌曲漫游」，官方资源把猜你喜欢和漫游作为不同文案。把它标成「漫游推荐」是诚实的，但仍不等于官方猜你喜欢英雄卡。 |

v276 的旧探测只证明了「真实返回、可播放、不同模式」，没有证明「它就是官方猜你喜欢英雄卡的来源」。这一步推论不成立，v277 明确撤回。

## 2. 官方 v22.0.0 静态证据：真正的英雄卡调用链

对本地安装的官方 `com.kugou.android` 仅做只读 UI hierarchy 核对；对其 v22.0.0 APK 做静态反汇编，不复制其实现、素材或凭证。

1. **先定位 UI，而不是猜接口。** 官方游客主页 dump 中，「猜你喜欢」文字节点是 `com.kugou.android:id/hx51`，下面副标题（当时实际为 `NOP (治愈版)-Vrauy`）是 `hx21`；同一排的「每日推荐」「排行榜」使用不同节点。资源布局 `res/layout/j8a.xml` 里 `hx51` 是卡片主标题，`hx21` 是 `com.kugou.android.app.newtingtab.widget.V22QuickSubtitleView`。
2. **定位到这个标题对应的专用组件。** `classes19.dex` 中 `com.kugou.android.app.newtingtab.binder.QuickItemViewAdapter` 持有 `TingRecQuickBigGuessSongView`（`TingRecQuickBigGuessSongView.kt`），通过 `QuickItemViewAdapter$a` 调 `setData(..., TingRecQuickBean, ...)`。该组件即官方「BigGuessSong」英雄卡，不是私人FM页面。
3. **定位到它消费的数据模型。** `TingRecQuickBean` 明确有 `guessSongs: ArrayList<KGSong>`、`guessToolTips`、`guessFreeListenVisibility`；同时还有 `dailySongs`、`dailyModel`，说明同一套 KingKong/Quick 推荐系统同时承载「猜你喜欢」「每日推荐」等英雄卡。
4. **定位到真实取数入口。** `classes17.dex` 的 `com.kugou.android.app.newtingtab.helper.quickitem.k`：
   - 解析 `KingKongDataResponse`；该模型字段有 `guessLikeSongs`、`dailybillSongs`、`songListResponse`。`k.a` 中 `[parse.mix.head]` 日志分别读取 `fm_song_list`、`everyday_song_list`，末尾把两个列表落到 `dailybillSongs`、`guessLikeSongs`。
   - `k.f()` 构造一个模块名为 **`mix_song_recommend`** 的子请求：`method=POST`，目标 **`https://everyday.fm.kugou.com/v2/mix_song_recommend`**；请求体由 `dw2/a` 聚合（含 `token`、`fm_mode`、`m_type`、`vip_flags`、`rec_vip_info`、`explicit_rec`、`client_playlist` 等客户端上下文，部分经加密封装）。同一文件另建 `mix_song_recommend_v2`、榜单、天气等兄弟请求。
5. **定位到外层真实端点。** `classes17.dex` 的 `com.kugou.android.app.newtingtab.request.TingRecCardProtocol` 把上述模块交给聚合协议：
   - 主端点 **`POST https://gateway.kugou.com/card/v1/pxy/recommend_stream_v2`**（备用 firemencdn 同路径），业务 `biztype=homerankstream`，请求体是聚合的 `requests` 子请求描述；更有针对性的单卡刷新端点为 `/singlecardrec.service/v2/common_card_recommend`。
   - 因而正确层级是：官方主页 Quick 英雄卡 → `TingRecCardProtocol` 聚合流 `/card/v1/pxy/recommend_stream_v2` → 其中 `mix_song_recommend` 子请求 `/v2/mix_song_recommend` → KingKong `guessLikeSongs`/`guessSongs` → `TingRecQuickBigGuessSongView`。不是把私人FM或 RoamHelper 换个标签。

以上是静态协议定位；类名、方法名、字段名与字符串来自官方二进制，不是根据产品截图猜测。证据只保留在本地临时反汇编与脱敏输出，不进入交付源码。

## 3. 新接口做到哪一步

- 用既有合成游客设备与标准签名做了最小只读探测。外层 `/card/v1/pxy/recommend_stream_v2` 在 `biztype=homerankstream`、非空 `card_rank`、标准 `requests` 描述下返回 HTTP 200、`status=1`、`responses[0].module=mix_song_recommend`，说明外层的路由、签名与聚合格式已对上。
- 当前子请求用的最小 `{}`/仅 `token` body，经代理返回的内层是 `status=0, error_code=200103, data=""`；官方 `dw2/a` 的完整聚合 body（包括模式/会员/实验上下文与加密封装）还没有完整复现。这个错误不是「没有推荐歌曲」，也不能当作空结果在产品里展示。
- 所以 **v277 不宣称已接通官方猜你喜欢**。真正接通需要复现子请求真实 body 并核对返回的 `guessLikeSongs`/`fm_song_list` 与官方英雄卡对应，再做产品接入。本轮没有用第二个猜测接口补位。

## 4. 已交付的主页修改

### 删除错误的推荐取数

- 删除 `android/core/data/.../embedded/EmbeddedGuessLike.kt` 整条 v276 猜测实现。
- `AppleApi` 删除 `guessLike()`；`AppleViewModel` 删除 `guessLikeJob`/代际/加载与清理调用；登录、游客、日推刷新都不再发 `/v2/personal_recommend` 或 `/rec.songwalk/v1/get_songs`。
- `HomeFeedRules` 删除 `GuessLikeFeature`、`GuessLikeLoading` 及猜你喜欢优先分支。没有真实正确的猜你喜欢数据时，右卡不冒充该模块。

### 删除「最近播放」，改为「专属推荐」板块

- `HomeFeedPlan` 不再携带 `recents`；主页不再预取最近播放封面，也不渲染「最近播放」标题/横向歌曲卡。本机听歌历史仍可在资料库等独立入口使用，删除的是主页模块。
- 修复同伴将新排行榜改成数据驱动时把 `browse.playlists` 硬编码为空带来的连带回归：`EmbeddedCatalog` 恢复独立的 `featuredPlaylists()`，只保留主页需要，继续调用真实官方 `/v2/special_recommend`；新排行榜页仍只消费榜单与热搜，不因这次恢复而重新拉歌单。
- 两张顶部主卡仍是「每日推荐」与「专属推荐」。右卡有真实官方推荐歌单时显示该歌单封面、标题、真实播放量角标及「专属推荐」标签，点击进歌单、播放键播真实歌单。下方固定是「专属推荐」板块，副标题「来自酷狗音乐官方推荐歌单」，用两列卡片展示去重后的其余官方歌单；只有一张时不重复占网格名额。加载失败/空结果的边界仍由规则明确处理，不伪造歌单或歌曲。

### 保留的显示逻辑

- 每日推荐封面仍取当天真实返回歌曲首张有效 `http(s)` 封面，不采用上游每请求轮换的 `cover_img_url`。
- 长标题仅真实溢出时水平往返滚动，两侧约 24dp alpha 渐隐，短标题静止；系统关动画走两行。

## 5. 实测与交付

- `gradle testDebugUnitTest assembleDebug --console=plain`：**BUILD SUCCESSFUL in 22s**。全部模块该次 `testDebugUnitTest` 合计 **63 项，0 failures，0 errors，0 skipped**；`HomeFeedRulesTest` 重写为 10 项，覆盖日推与歌单分离、稳定封面、真实队列长度、官方歌单去重/首卡不重复、空与加载边界；旧的 5 个「猜你喜欢」分支测试随错误功能移除，所以总数从 68 变为 63。
- 最终 APK：`dist/wuku-debug.apk`，78,266,404 bytes，SHA-256 `41217014022d4168ce58d391c174c28c7994f185fbf941a9ccc549d68d6548bc`；与 Gradle build 输出哈希一致，已覆盖安装 emulator-5554，记录安装时间 2026-12-20 09:20:31。
- 最终包强停冷启 COLD 成功，焦点 `com.cleartune.music/.MainActivity`，AndroidRuntime 无新崩溃。
- 最终实机 UI dump 核对：`猜你喜欢` 节点 **0**、`最近播放` 节点 **0**；出现「专属推荐」右卡标签+下方板块标题两处及副标题「来自酷狗音乐官方推荐歌单」。实际截图中右卡是带 845.3万 播放量的真实官方歌单，下方是不同封面的官方歌单两列网格，原始截图仅留内部 `tmp/ui/guess-like/home-v277.png`（含账号昵称，未放仓库）。
- 边界：本轮为 debug 模拟器验证；官方猜你喜欢聚合流的完整真实运行参数未闭合，当前产品明确不展示该模块；未把最小探测产生的内层错误包装成可用推荐。

## 6. 临时探针（非交付）

- `tmp/probe_card_stream.js`、`tmp/probe_card_query.js`、`tmp/probe_proxy_mix.js`：仅合成游客只读结构探测，不读取真实账号状态、不打印 token/签名 URL/敏感原始体。
- `tmp/v22_guess_probe/`：本地官方样本反汇编与只读 UI dump 草稿；`E:\KG` 为外部参考工具及输出，不属于无酷交付或构建依赖。
