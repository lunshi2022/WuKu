# 搜索里的艺人/专辑：真实详情、分页与折叠简介（2026-12-20，14:30 更新）

## 问题一：为什么点完像“又搜索了一遍”

首版 `SearchScreen.kt` 给搜索结果绑的是：

- 艺人头像：`vm.submitSearch(artist.name)`
- 专辑封面：`vm.submitSearch("${album.title} ${album.artist}")`

`submitSearch` 取消旧任务、改写 `searchQuery`、清空旧结果并设 `searching=true`，但仍停在 `SEARCH`。所以没有导航目的地，只是改名重搜并丢掉原结果。

现在整卡点击走 `AppleViewModel.openArtist/openAlbum` → `DetailRoute.Artist/Album`，不再调用搜索；原查询与结果保留，系统 Back/页头返回回原搜索页。

## 问题二：“显示 30 / 1829 首”是不是只能 30 首

不是曲库只有 30 首。1829 是上游 `total`，30 是上一轮我们自己把 `page=1, pagesize=30` 写死后只请求第一批造成的假上限。

官方客户端源码不在本仓库，不能把猜测写成官方 UI 事实；能核实的是官方上游协议和两个开源参考客户端：

- **MakcRe KuGouMusicApi 文档**（`tmp/research/refs/MakcRe__KuGouMusicApi`）：`/artist/audios/new` 的 `page/pagesize` 默认 30、上限 100，超过返回 `error_code=20010`；默认的 `/artist/audios` 同样分页。本机只读探测确认旧版 `POST /kmr/v1/audio_group/author` 在 `pagesize=100` 时：第 1 页 100 首、第 18 页 100 首、第 19 页 29 首、第 20 页空，`total=1829`；前 3 页互不重复。这证明数据接口本来就能翻完，不是只有 30 首或 100 首。
- **Samoyed Music**（`feature/entitydetail/ArtistDetailScreen.kt`、`data/remote/kugou/KugouArtistProtocol.kt`）：歌手页分歌曲/专辑/视频等页签；歌曲按 100 首一页，页脚有“加载更多歌曲”、加载中/失败重试和 `hasMore`；歌手介绍放在独立详情页签，默认 `maxLines=3`，可展开/收起。它不把整段介绍塞进主头图。
- **时音 shiyin-music**（`lib/ui/pages/artist_detail_page.dart`、`lib/ui/widgets/expandable_intro.dart`、`lib/services/music_api_artist.dart`）：歌手页先取 30 首，可触底/渐进续页；长简介用 `ExpandableIntro` 默认折叠 3 行，只有实测溢出才显示“详细”，展开后可“收起”。专辑曲目按每页最多 50 首循环翻页取全，并设 30 页防御上限；专辑简介独立加载，默认折叠。
- **本机上游实测**：`/v1/album_audio/lite` 的 `pagesize` 上限为 50（100 返回 `error_code=20010 invalid param`）。用多曲目专辑 `175757673`（total 9300）实测前 3 页各返回 50 首、互不重复，说明专辑也可继续翻页。

### 无酷现在的处理

- **艺人歌曲**：首屏改为 100 首（协议允许的单页最大值）。按用户 16:17 的最新要求，界面**直接显示上游总数**：标题右侧写 `共 1829 首`，不再展示“已载入 100 / 1829”这类分子/分母；底部分页结束也不显示已载入数量。滚动接近列表尾仍自动请求下一页，追加时按歌曲身份去重；还有下一页时页脚保留“加载更多歌曲”按钮，失败显示原因和“重试”，重试沿用同一页，成功才推进下一页。收到空页/上游短页/到达真实总数就停止，不会无限转圈。
- **专辑曲目**：首屏 50 首，同样自动续页 + 手动按钮 + 重试；短专辑一次性全部加载（《一眼万年》真实 2 首全量）。顺序保持上游返回顺序。
- **播放按钮的诚实口径**：未载入全部时，无障碍标签是“播放当前列表”/“随机播放当前列表”，不在标签里报分子，也不把部分列表写成“播放全部”；当前队列就是已取回的那批。要继续听完整个曲库，需要先把后续页载入；没有做“一次点击后台取完 1829 首再起播”的预取事务，也不宣称已做。
- 代码：`EmbeddedCatalog.kt` 的 `artistSongsPage/albumTracksPage` 与 `CatalogPagingRules.kt`；`AppleApi.artistSongs/albumTracks`；`AppleViewModel.loadMoreDetail()` 及 `detailLoadingMore/detailMoreError/detailHasMore/detailNextPage`；`DetailScreen.kt` 的 `DetailPagingFooter`。

## 问题三：专辑红框里那一大段是什么

那是上游专辑 `intro` 原文，不是简介摘要：这张广播剧插曲专辑的 `intro` 把“策划/作曲/编曲/作词/演唱/录音”等工作名单直接塞进了简介字段。上一轮把所有 `intro` 原样放进头图 `description`（居中 4 行自动省略），所以变成红框里的密集制作名单，既像乱码又抢占头图；歌手的长年表也会撑开头部。

现在不再把长简介塞进头图：

- 头部只留头像/封面、名称、真实统计和操作按钮；简介移到下面的独立卡片，标注“歌手简介”/“专辑简介”。
- 默认折叠：艺人 3 行、专辑 2 行；只有文字真的放不下时才显示“展开”，点击展开全文（保留上游段落换行，清理多余空白），底部可“收起”；短简介不挂无意义按钮。标题/封面/计数仍全部来自真实上游。
- 歌手的 1400 余字介绍展开后是真实原始长文，默认折叠时不再占据头图；专辑首屏只展示官方标题行与作品名，不再直接铺满制作名单，完整原文仍可主动展开，不删改/伪造上游文案。
- 代码：`KugouNormalize.multiLineText` 保留段落；`DetailScreen.kt` 的 `ExpandableDetailIntro`（`hasVisualOverflow` 判定、`rememberSaveable` 展开状态）。

## 本轮验证

- 代理同源实测：`gradle testDebugUnitTest assembleDebug --console=plain` 成功；仓库 JVM 结果 **21 套件 / 98 项，0 failures / 0 errors**。本轮新增/更新 `CatalogDetailNormalizeTest`（5 项，含段落保留）与 `CatalogPagingRulesTest`（4 项：1829 曲 100/页的最后一页、整页边界、过滤后不能假无限、缺失 total 回退）。
- 交付包：`dist/wuku-debug.apk` 78,536,412 bytes，SHA-256 `AE76FA686CF22A382C1F06D7971B4C00F57146F73F5574554406E56A5325735A`（含总数显示简化及并行构建合并；简化版先由 78,546,676 bytes 的同源构建实拍验证）。此前的 78,552,672 / 78,547,112 / 78,546,676 bytes 中途包均已被替代，不作为交付。
- 独立冷启模拟器 `emulator-5558`（`ct-verify`，1080×1920，游客，非真机；与其它自动化隔离）安装最终候选包实测：
  - 搜索“一眼万年” → 林俊杰：首屏真实显示圆头像、`歌手 · 1829 首歌曲 · 88 张专辑`、简介卡片默认折叠 3 行并带“展开”、标题右侧直接写 `共 1829 首`；无障碍标签为“播放当前列表”/“随机播放当前列表”，界面没有“已载入 X / Y”。点击“展开”出现完整带段落的长文；返回再进恢复默认折叠。截图 `docs/screenshots/search-artist-detail.png`（16:21 同源构建实拍）。
  - 分页内部仍工作：前一轮独立模拟器实测滚动自动追加，内部队列从100变200（可见 UI 仅总数，不显示分子），无需点击“加载更多”；继续滚动到尾部才可能再请求。
  - 搜索“一眼万年” → 小时姑娘专辑：头图只显示真实封面/标题/`小时姑娘 · 2025-06-19 · 2 首歌曲`/操作；“专辑简介”独立卡片默认 2 行折叠并显示“展开”，完整原文可展开；曲目标题右侧直接写 `共 2 首`，两首真实曲目在列。截图 `docs/screenshots/search-album-detail.png`。
  - 本轮独立模拟器 `AndroidRuntime:E` / `ClearTuneEmbedded:V` 未见本批崩溃或错误；游客不测登录态取流。
- 上游翻页实测（只读公开目录）：艺人 100/页的 1、2、18、19、20 页与去重；多曲目专辑 50/页的 1–3 页。未把上游原始包写入交付。
- 仍未测/未做：真机、极端弱网逐页重试实拍、全部 19 页滚完的耗时与内存；点击“播放全部”的后台全量预取未实现（未取全时按当前列表播放并明确标签）；艺人专辑列表页签未做。
