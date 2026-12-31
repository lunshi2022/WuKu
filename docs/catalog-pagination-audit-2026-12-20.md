# 目录分页全站审计：只显示真实总数，不在界面露已载入分子（2026-12-20 17:30）

## 起因

用户先指出艺人页 `显示 30 / 1829 首`，随后专辑页展示完整制作名单；改成艺人/专辑分页和折叠简介后，用户又给出远端推荐歌单详情截图：`显示 60 / 208 首`，并要求“检查其他是不是也有，别只改一处”。因此按**所有可达详情页 + 所有可见数量文案 + 数据层固定上限**做一次横向审计，不保留只修某一页的特判。

## 审计结论与修复矩阵

| 页面/数据源 | 修改前 | 根因 | 现在的行为 |
| --- | --- | --- | --- |
| 艺人详情 | `显示 30 / 1829 首`，只能看/播30 | `artistSongsPage` 调 `/kmr/v1/audio_group/author` 写死 `page=1,pagesize=30` | 100/页；触底自动续页+去重+重试；界面只显示 `共 1829 首` |
| 专辑详情 | 首屏30（后来50）；长制作名单塞头图 | `/v1/album_audio/lite` 写死 `page=1,pagesize=30` | 50/页；自动续页；只显示总数；简介独立卡片默认折叠 |
| 排行榜详情 | `显示 30 / 500 首` | `EmbeddedCatalog.chart` 写死 `pagesize=30,page=1` | 100/页；界面只显示 `共 500 首`；触底自动续页、失败重试；未取全时按钮语义为“播放当前列表” |
| 远端推荐歌单详情（本次截图） | `显示 60 / 208 首`（另一张523首只载入60） | `EmbeddedCatalog.playlist` 写死 `begin_idx=0,pagesize=60` | 200/页，按 `(page-1)*200` 传 `begin_idx`；界面只显示 `共 523 首`；触底续页直到523全载入 |
| 搜索结果“歌曲”副标题 | `找到 24 首相关歌曲`，看起来总共只有24 | `searchSongs` 只返回过滤后的前24行，丢掉上游 `data.total` | 保留真实 `songTotal`（探测“一眼万年”上游total480），显示 `共 480 首相关歌曲`；结果区仍是已有 Top24 预览，未新增搜索翻页 |
| 每日推荐 | 标题数量为实际条目数 | 一次取回基础批次及有效会员加赠批次 | 保持；数量是实际到手批次，不是30首截断假象 |
| 热门好歌精选 | 标题数量为实际批次 | 官方card_id=3整批15首 | 保持；全部真实返回 |
| 本地喜爱/最近/自建歌单 | 数量为本地完整列表大小 | 本地库完整载入 | 保持；不存在远端分子 |
| 账号云歌单/收藏的他人歌单 | 头部显示真实`remoteSongCount/songCount`，操作条显示已取回曲目数 | `EmbeddedAccount.accountPlaylistTracks` 已按200/页循环至预期总数/末页，账号歌单列表100/页循环 | 已是全量循环，非首屏截断；本次未改其逻辑 |
| 评论与回复 | 顶部只显示上游总数，尾部“加载更多/重试/正在加载更多” | 已有独立分页状态与`endReached` | 已是“只显示总数”模式，本次无需改 |
| 官方听歌排行 | 显示接口返回的榜单并写“累计听歌榜前 N 首” | 上游一次性返回该榜，无首屏截断参数 | 保持；不冒充无限全量历史 |

共享渲染：`DetailScreen` 的 `pagedDetail = route.supportsIncrementalPaging`（`AppleModels` 集中定义 Chart / RemotePlaylist / Artist / Album）。所有分页详情统一用 `共 上游总数 首`；页脚只保留“加载中… / 失败+重试 / 加载更多”，没有“已载入 X / Y”、没有“已全部载入 · N 首”尾注、结束时无空占位。未取全时播放主胶囊的无障碍/可见语义是当前已取回列表，不是全量。

## 上游实测（公开只读目录，不记录凭证）

- **艺人** `POST /kmr/v1/audio_group/author`，林俊杰：`pagesize=100`，total1829；第1–18页各100，第19页29，第20页空；前3页互不重复。
- **专辑** `POST /v1/album_audio/lite`：上限50，100返回 `error_code=20010 invalid param`；专辑 `175757673` total9300，前3页各50且150条互不重复。
- **排行榜** `POST /openapi/kmr/v2/rank/audio` rank_id8888（TOP500）：total500；实测 pagesize30/50/100均按页返回（1页100，2页100），每页 `data.total=500`。实现选100/页，共5页。
- **远端歌单** `GET /pubsongs/v2/get_other_list_file_nofilt`：`data.count`是总数，不是当前页大小。对523首的 `collection_3_520033052_181_0` 实测：`begin_idx=0/200/400,pagesize=200` 分别返回200/200/123条，三批共523条、无重叠；`begin_idx=600`返回空。上游实际把pagesize300截到300行，实现保守取200/页。
- **搜索** `GET /v2/search/song` keyword“一眼万年”: `data.total=480`，`page=1,pagesize=24`只返回24行；修复前把24当成“找到”数。

## 实现映射

- `EmbeddedCatalog.kt`：`chart(rankid,page,pageSize=100)` 写页码与每页大小，返回 page/pageSize/hasMore/total；`playlist(id,page,pageSize=200)` 用绝对偏移 `begin_idx`，返回同上；`searchSongs` 返回歌曲与 `songTotal`，`searchExplore` 透出。
- `CatalogPagingRules.kt`：`catalogPageHasMore(page,pageSize,reportedTotal,rawRowCount)` 四类共用，按上游总数×偏移判断结束；无total用原始页长；无hash行被过滤不会把满页误判成已到末尾或死循环。
- `AppleModels.kt`：`ChartDetail/PlaylistDetail` 带 `hasMore/page`；`ExploreSearch.songTotal`；`DetailRoute.supportsIncrementalPaging` 覆盖四类分页详情。
- `AppleApi.kt`：`chart(id,page=1)`、`playlist(id,page=1)` 透传分页；`artist/album/artistSongs/albumTracks` 保持既有；搜索解析真实总数。
- `AppleViewModel.kt`：Chart与RemotePlaylist首屏加载记录 hasMore/nextPage；`loadMoreDetail()`统一支持四类，成功后按歌曲身份去重、追加、推进页码，错误保留原页可重试，旧路由响应不写新页；翻页失败不清空已有列表。
- `DetailScreen.kt`：`pagedDetail` 统一驱动触底 `LaunchedEffect` 自动续页、页脚、标题总数和主按钮语义；只有 Artist/Album 使用折叠简介卡。
- `SearchScreen.kt`：相关歌曲副标题用上游 `songTotal`。

## 验证与边界

- `gradle testDebugUnitTest assembleDebug --console=plain` 成功；仓库合计 **21 套件 / 102 项，0 failures / 0 errors**。`CatalogPagingRulesTest` 6项，新增TOP500五页、远端歌单208/523末页边界（既有艺人1829、专辑整页、过滤行、缺失total回退继续通过）。
- 最新合并交付 `dist/wuku-debug.apk` **76,895,959 bytes**，SHA-256 `7A0BC2DD7B8DA36C5D5398EB5E1038FE044E0D32F121005D7C803D6EEDFABA84`（含并行UI收口与本次分页/总数代码，构建产物与dist哈希一致）。
- 独立冷启 `emulator-5558`（新建自有AVD `ct-verify`，游客，非真机）：
  - 远端歌单 `抖音热歌2026：全网热门歌曲推荐`：首屏界面 `曲目 · 共 523 首`、主按钮“播放当前列表”，没有任何已载入分子；滚至首批尾部实际出现“正在加载下一页…”，追加后原底部下方继续出现新曲目；继续滚完并返回顶部，播放语义恢复为“播放全部”（当时并行的随机胶囊也恢复为“随机播放”；未取全时才用当前列表），界面始终 `共 523 首`。这是同源分页实现构建的实测；随后并行UI收口仅调整按钮外观。
  - TOP500榜单：最终合并包实测 `曲目 · 共 500 首`、主按钮“播放当前列表”，无“显示 X / Y”；截图 `docs/screenshots/chart-total-only.png`。`AndroidRuntime:E` 无本批崩溃。
  - 艺人/专辑：前一轮独立模拟器实测100→200自动追加、专辑真实2首；本轮界面仍 `共 1829 首`/`共 2 首`，最新包截图 `search-artist-detail.png`、`search-album-detail.png`。
- 边界：搜索只显示真实总数，列表仍是Top24预览；本次没有给搜索加无限翻页。分页详情是**按需**逐页读，不自动后台取完整个大曲库；主胶囊只播当前已取回列表并如实显示“当前列表”。未测真机/全部500或9300条逐页滚完耗时/弱网各页重试实拍。
