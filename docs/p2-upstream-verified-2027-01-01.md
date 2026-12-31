# P2 上游核验与补齐（2027-01-01）

> 范围：搜索真联想、歌手页专辑列表 + 关注歌手、官方播放历史页、云歌单重命名、歌单/收藏取消、专辑收藏/取消、歌单内排序（上移/下移/置顶）。
> 真实账号写入均为可逆验证并已还原/清理；临时探针代码在最终构建前已全部删除（最终 APK 内 `probe` 字符串为 0）。

## 1. 搜索真联想（只读）

- 协议核验：`GET /v2/getSearchTip`，`x-router: searchtip.kugou.com`，参数 `keyword/AlbumTipCount/CorrectTipCount/MVTipCount/MusicTipCount/radiotip`。实测 `http=200 status=1 error_code=0`，`data` 为分组数组（`LableName/RecordCount/RecordDatas`），`RecordDatas[].HintInfo` 为联想词。
- 实现：`EmbeddedCatalog.searchSuggest` 兼容分组数组与旧的 `{music:[{keyword}]}` 形态；`AppleApi.searchSuggest` → `AppleUiState.searchSuggestions`。
- 交互：输入 160ms 后请求联想；上游返回非空联想时取消 450ms 盲目自动搜索并保留建议列表，等用户点建议/「搜索“xxx”」/键盘搜索；无联想或失败时仍按原 450ms 自动搜索。建议列表以真实上游结果优先，本机历史/热搜仅补位，最多 8 条。
- 模拟器：输入 `love` 显示 `love story / love song / love me like you do / love me` 等 8 条真实联想并停留；点击 `love me like you do` 进入真实搜索结果。

## 2. 歌手页专辑列表 + 关注（只读 + 可逆写）

- 协议核验 `/kmr/v1/author/albums`（openapi，`author_id/pagesize/page/sort=1/category=1/area_code=all`，`kg-tid=36`）：实测 `data` 数组 + 顶层 `total`；周杰伦 50 张、苏诗丁 56 张、巴昱凯 71 张；`cover` 是裸文件名、`sizable_cover` 是真实 URL，沿用 `normalizeAlbum` 归一并新增 `artistId`（仅取 `authors/author_id`，绝不取专辑自身 `id`）。
- 歌手详情并行取首 30 张专辑；`ArtistCatalog` 增加 `albums/albumTotal/albumsHasMore/albumsFailed`；详情缓存 `DetailSnapshot` 同步保存专辑分页。专辑区显示「专辑 共 N 张」横向卡片（封面/标题/发行日期），点卡片进专辑详情；触底或点尾部卡片「加载更多 / 已载入 X / Y 张」续页；首取失败显示「加载失败 · 点击重试」。
- 关注：核验 `/followservice/v3/follow_singer` / `unfollow_singer`（AES 生成种子 + RSA PKCS1 包 `{clienttime,key}`，`p/params`）与 `/v4/follow_list` 回读。真实账号对「苏诗丁」关注→`afterFollowPresent=true`→取消→`afterFollowUnfollowPresent=false`，随后在 UI 对「巴昱凯」关注/取消，最终恢复未关注。歌手页仅登录且账号关注列表已加载时显示「关注 / 已关注」。
- 模拟器：巴昱凯页显示「专辑 共 71 张」三张真实卡片；点关注→已关注，再点→关注。

## 3. 官方播放历史页（只读）

- 协议核验 `/playhistory/v1/get_songs`：`data` 含 `songs(100)/bp/has_more/bp_finished`；行字段 `info/mxid/op/ot/pc/sr`，`info` 内为真实歌曲字段；`ot` 为播放起始秒、`pc` 为次数。
- 实现：`accountPlayHistory(bp)` 用 `mergeNestedInfo` + `normalizeSong` 归一，读取 `ot/pc/bp/has_more`；`AppleApi.officialPlayHistory(bp)`；个人中心「官方账号」新入口「官方播放历史（酷狗账号云端记录 · 与本机最近播放分开）」→ 独立页 `OfficialHistoryView`，行显示封面/歌名/歌手/今天·昨天·日期时间/播放 N 次，支持下拉刷新、播放全部、逐条起播、加载更多。
- 模拟器：首屏显示 100 条真实记录（含 `播放 2 次`、`今天 22:11` 等）；滚到底点「加载更多历史」后变为「已载入 200 条」。

## 4. 云歌单重命名（可逆写）

- 协议核验（真实账号临时歌单，已删除）：`/v1/modify_list`（createCloudRequest 信封：AES-CBC 密文体 + `p=RSA({aes,uid,token})` + 标准 1005 profile 参数）`v1=ok v1read=true`；`/cloudlist.service/v4/modify_list`（明文 JSON + `enckey/encstr`）`v4=ok v4read=true`。最终实现优先 v1，失败自动尝试 v4；`total_ver` 取最新账号列表 `list_ver`。
- UI：删除「云歌单暂不支持改名」限制；重命名按钮对已登录云歌单可见，确认后调 `renameCloudPlaylist`，仅成功后更新本机镜像名称/详情标题与 `remoteListVer`。
- 模拟器：云歌单详情（每日歌曲推荐20211025 / 20250924 等）已显示「重命名」按钮；后端重命名 + 回读见上。完整对话框确认链路受模拟器底部列表行点击命中不稳影响未在 UI 端到端走完（本机列表与对话框逻辑未改）。

## 5. 取消收藏歌单 / 专辑收藏与取消（可逆写）

- 歌单收藏/取消核验：用主页推荐歌单选一张未收藏者，`accountAddPlaylist(type=1,source=1,list_create_gid=...)` → `collect=ok readback=true rowType=1`，再用 `accountDeletePlaylist(listId,1)` → `del=ok gone=true`。
- 专辑收藏/取消核验：`/cloudlist.service/v5/add_list` `type=1, source=2, list_create_listid=<albumId>, list_create_userid=<专辑歌手 id>`；`collect=ok readback=true rowType=1`，`del(type=1)=ok gone=true`。
- UI：远程歌单/已收藏歌单/专辑详情 hero 的收藏胶囊在已收藏时变为可点击「已收藏」→ 取消收藏（`accessibilityLabel=取消收藏`），成功后才刷新 `personal.collected/collectedAlbums`；专辑收藏在专辑详情加载完成（拿到真实 `artistId`）后才显示「收藏」。
- 模拟器：专辑「看淡」点收藏→已收藏→再点→收藏；主页推荐歌单「经典老歌400首…」点收藏→已收藏→再点→收藏（两次均恢复原始状态）。

## 6. 歌单内排序（可逆写）

- 协议核验：`/v1/modify_song_sort`（与 sort 同一 createCloudRequest 信封；`list_ver` 取最新曲目响应）。真实临时歌单两首歌：`initial=[(1,1),(2,0)] listVer=2`，按展示序倒序赋 `sort=1..N` → `sortWrite=ok afterRaw=[(1,1),(2,2)] reversed=true`。排序按 `sort` 升序展示。
- 实现：`accountMovePlaylistTrack(listId, hash, move, type)` 读取最新顺序→按上移/下移/置顶重排→写入 1..N→回读返回；`AppleApi.cloudMovePlaylistTrack`；本地歌单直接重排并落盘，云歌单仅在上游成功后用回读顺序更新镜像。
- UI：歌单详情每首歌「⋯」菜单新增「上移 / 下移 / 置顶」（`SongMenu`，仅歌单来源行显示）。
- 模拟器：云歌单「每日歌曲推荐20211025」首曲「不舍你走」下移 → 顺序「明明我们才是最相爱的人 / 不舍你走」；再对该曲上移 → 恢复原顺序（截图字节大小与原详情一致）。

## 7. 验证与交付

- JVM：`gradle testDebugUnitTest assembleDebug` → 53 套件 283 项全过；新增歌曲行 `artistId`、`base.author_id`、歌手名精确匹配、专辑 `artistId`（仅 `authors`）等测试。
- 最终包：`dist/wuku-debug.apk` 62,702,959 bytes，SHA-256 `8c29d5947bd3dcd2ae7a652f7361b781e174c191ad2e308ee0aef4de5a38bf31`；已安装启动于模拟器；APK dex 内 `CtProbe/probe*` 命中 0。
- 真实账号写副作用均已还原/清理：临时歌单 5 张已全部删除（回读 remaining=0，资料库计数恢复 <n> 创建 / <n> 收藏）；专辑/歌单/关注均已取消；被排序测试的歌单顺序已恢复。
- 未验：真机；低端机；弱网/被上游风控时的写入交互；云歌单重命名对话框最终确认的 UI 端到端；横屏 UI。
