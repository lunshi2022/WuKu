# 播放页点击歌手打开歌手页（2026-12-31）

## 改了什么

- 播放页显示歌手的位置（竖屏主舞台、歌词页顶部迷你头、横屏左侧信息栏，`PlayerScreenNext.kt` 的 `MeloXArtistText`）现在可点击，调用 `AppleViewModel.openArtistFromPlayer(song)`。
- 歌手 id 优先取歌曲行里上游返回的真实 `artistId`：`KugouNormalize.normalizeSong` 从 `author_id`/`AuthorId`/`singerid` 等标量字段或 `Singers`/`singerinfo`/`singers`/`authors` 数组首个有效 id 读取（`/v1/album_audio/lite` 的 `base.author_id` 经 `flattenAlbumTrack` 保留）；只接受正数字符串，绝不把歌曲自身 `id` 当歌手 id。`normalizeArtist` 同时补齐 `singerid`/`singername` 等别名（仅字段归一，不改请求协议）。
- 老数据（本次升级前落盘的本机队列/收藏/歌单、无 id 的上游行）没有 `artistId` 时，按主歌手名（` / ` 连接时取第一段）调用公开的歌手搜索 `/v1/search/author`，仅在 **归一化名称完全相等且 id 为有效正整数** 时接受结果（`KugouNormalize.pickExactArtist`）；邻近/翻唱歌手不会被误开，找不到时提示，不伪造。
- 成功打开歌手页前关闭全屏播放器（详情页显示在根层），`detailFromPlayer` 记录来源，从歌手页返回时重新打开播放器；从搜索等其它入口进入的歌手页行为不变。
- `Song.artistId` 为带默认值的末位字段；`AppleStore` 本机资料库与 `PlaybackCheckpoint` 队列序列化/反序列化都保留它。

## 验证

- `gradle testDebugUnitTest assembleDebug`：53 套件 282 项全过。新增 `PlayerArtistNavigationRulesTest`（2 项）及 `CatalogDetailNormalizeTest` 中 3 项（歌曲行 artistId 提取、album lite base.author_id、歌手名精确匹配）。
- 模拟器（MuMu，真实已登录账号，仅只读浏览/播放，无任何账号写操作）实测：
  - 竖屏播放页点击歌手「苏诗丁」→ 歌手页显示真实头像、`歌手 · 166 首歌曲 · 56 张专辑`、真实简介与热门歌曲；返回箭头回到全屏播放器。
  - 歌词页顶部迷你头点击歌手「苏诗丁」→ 同一歌手页；返回后回到播放器。
  - 升级前落盘的「最近播放」歌曲「让泪化作相思雨 - 巴昱凯」（无 artistId）→ 点击歌手走公开歌手搜索精确匹配，打开真实歌手页（200 首歌曲 · 71 张专辑）。
  - 升级安装后的最终包（SHA-256 `8ba7e6e1…`）复测后两条路径均正常。
- 未验：横屏左侧信息栏点击（代码路径同 `MeloXArtistText`，未在横屏实机操作）、多歌手串里的非首位歌手、真机。

## 交付

- `dist/wuku-debug.apk` 62,552,727 bytes，SHA-256 `8ba7e6e1e21ff6b5e07f1e2c0773b21f1fad6e167e4a346b21cc5311a84d212b`；已安装启动于模拟器。
- 本项未新增任何需要真实账号写的上游调用；原 P2 列表中的真联想/云歌单改名/取消收藏/排序/歌手专辑列表/官方播放历史未在本次改动范围。
