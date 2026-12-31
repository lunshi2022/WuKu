# 评论区 P0 升级 — 2026-12-28

## 结论

按参考项目调研的 P0 范围完成评论区升级，仍保持**只读**（不发评论、不点赞、不点踩、不投胎/不发送）：

1. 顶部「热门 / 最新」分段是**上游真实排序**：热门 = `/r/v1/rank/topliked`，最新 = `/r/v1/rank/newest`，没有客户端自行重排、没有假数据回退；失败/无资源时展示真实错误或不可用态。
2. 评论行视觉重构：相对时间（近期）+ 紧凑日期（当年 `M月D日`、跨年 `yyyy-MM-dd`）、统一操作行（点赞图标 + 真实赞数只读展示；回复图标 + 回复数胶囊）、展开/收起胶囊配 chevron 图标、间距与分割线对齐。
3. 播放页评论按键显示**真实评论总数**角标：轻量 `pageSize=1` 计数请求，按歌曲缓存，失败静默不显示假数字；进入评论面板加载完成后同步更新缓存。
4. 主评论列表加载态改为骨架屏（`MochiSkeleton` 占位，5 行），楼中楼加载仍用原小加载提示；既有错误、空、不可用与回复列表保持。

## 参考项目对照（只借鉴交互/可观察协议，Kotlin 独立实现）

| 参考 | 文件/模块 | 采用 |
| --- | --- | --- |
| Samoyed0107/Samoyed-Music | `feature/comments/*` | 热门/最新双排序、按排序分别缓存、状态所有者与请求代次守卫；失败不做本地伪排序 |
| bamboostrip/shiyin-music | `comment.dart`、`player_comment_button.dart` | 播放页评论按钮真实数量角标；`pageSize=1` 轻量计数并按曲缓存、静默失败 |
| VibeMusic | `KugouJsonMapper.cs`、`CommentThreadView.axaml` | 评论字段映射（赞数、回复数、时间）与列表行主次层级 |
| MakcRe/kugou-api（已 vendor 的 MIT 协议快照） | `comment_music.js`、`_comment_rank_common.js`、`comment_rank_newest.js`、`comment_rank_topliked.js`、`comment_floor.js` | 排序接口路径与参数（`mixsongid`/`extdata`/`schash`/`p`/`pagesize` 等）、`childrenid` 回退链、楼中楼仍走 `hot_replylist` |
| PEACE-MUSIC | `PlayerPanels.kt` | **不采用**：其客户端假排序/假发送，与无酷真实性原则冲突 |

## 上游协议核对（guest 探针，仅只读）

用合成匿名身份（无真实凭证）直连探测并核对响应结构；探针脚本为 `tmp/` 临时草稿，已删除，不进入交付源码/凭证：

- 基线 `POST /mcomment/v1/cmtlist`（标准 profile 1005/20489，`code` 与既有实现一致）：根级字段 `childrenid`、`count`、`list`（无 `data` 包裹）。`pageSize=1` 可用，返回真实总数与 `childrenid`。
- 排序 `GET https://gateway.kugou.com/r/v1/rank/topliked|newest`，显式 `x-router: m.comment.service.kugou.com`：
  - 参数：`ver=10`、`code=<同名评论池 code>`、`mixsongid=<song.audioId>`、`extdata=<song.hash>`、`schash=<song.hash>`、`p`、`pagesize`、`ret_relativity_label=1`、`ret_images=1`、`hidden_cmt=1`、`reply_version=3`；已登录时附带 `clienttoken`、`kugouid`（来自现有私有 vault 会话 cookie）。
  - 响应根级 `childrenid` 与基线一致，`count` 为真实总数，`list` 行字段与现有 `parseCommentRows` 兼容（`id`、`content`、`user_name`、`user_pic`、`addtime`、`like.count`、`reply_num` 等）；两排序均可翻页，热门首行赞数显著高于最新、最新行时间更晚且赞数接近 0，证明上游真实排序。
- 楼中楼 `POST /mcomment/v1/hot_replylist`（`childrenid` + `tid`）协议未变。
- 备注：探针核对的是匿名身份；登录态的 `clienttoken`/`kugouid` 参数已在模拟器现有会话下随真实请求验证（模拟器会话态随重装变化，本轮未单独对“真实登录账号”的排序响应对账）。

## 实现

### 数据层

- `core/data/.../apple/AppleModels.kt`：新增 `CommentSort { HOT, LATEST }`；`CommentsUi.sort` 记录当前排序；`AppleUiState.commentCounts: Map<String, Int>` 缓存真实总数。
- `core/data/.../apple/embedded/EmbeddedComments.kt`：
  - `songRankedCommentsRaw(song, sort, page, pageSize)`：校验 `audioId` 非空且非 `"0"`、`hash` 非空，缺失时抛 `COMMENTS_UNAVAILABLE`（不伪造数据）；GET 到排序服务，HTTPS gateway + `x-router`，标准 Android 签名由 `KugouTransport` 统一附加；检查 `err_code == 0` 且 `status == 1`。
  - 基线 `songCommentsRaw` / 回复 `songCommentRepliesRaw` 未改动。
- `core/data/.../apple/AppleApi.kt`：抽出 `parseCommentsPage` 公共解析（兼容根/`data` 列表、`count`、`childrenid` 回退）；新增 `songRankedComments(song, sort, page, pageSize = 20)`。

### 状态层（`AppleViewModel.kt`）

- 新增 `commentsBySort: MutableMap<CommentSort, CommentsUi>` 与 `commentCountInFlight: MutableSet<String>`。
- 打开评论：默认「热门」；同曲已有排序偏好时沿用；切歌清空排序缓存；不可用歌曲直接进入 `COMMENTS_UNAVAILABLE` 文案态；沿用每首歌曲评论资源标识与总数做加载期占位（非伪造）。
- `selectCommentSort`：同排序=重试/无操作；切排序取消旧任务并递增代次，命中可用缓存（无错误且已加载或不可用）直接切换 UI 状态与对应排序的独立滚动位置；未命中则发起对应排序首屏请求。
- `loadMoreComments`：按当前快照的 `sort` 请求下一页；代次/歌曲/排序三重守卫；按 `id` 去重合并；失败只更新追加错误，不清空已有行。
- `ensureCommentCount(song)`：仅对评论资源可用歌曲请求；已有 Active 已加载评论总数则直接写入缓存；否则按歌曲去重并发起 `songComments(song, page=1, pageSize=1)`；仅缓存非空真实总数（含 0），失败静默且不写入假值，finally 移除 in-flight。
- 失败信息使用 `ApiException.message` 或通用「评论加载失败，请稍后重试。」；不把错误伪装成空列表/热门数据。

### UI 层

- `CommentsPanel.kt`：
  - 主面板在标题与分割线之间渲染 `MochiSegmented`「热门 / 最新」，仅主列表显示（回复页不显示）；切换调用 `vm.selectCommentSort`。
  - 每个排序使用独立的 `LazyListState`（`key(song.id, sort)` 记忆），切换回来保留各自滚动位置。
  - `CommentRow`：头像 38dp、正文行高 23sp、内边距对齐；`CommentAuthorLine` 名称省略、时间使用 `formatCommentListTime` 右对齐；操作行「赞 N」静态只读（thumbs-up 图标，`tnum` 数字）与回复胶囊（message-circle 图标，仅真实回复数 > 0 显示）；展开/收起胶囊带 `chevron-down`/`chevron-up`。
  - 主列表加载分支换为 `CommentLoadingSkeleton()`（5 行 `MochiSkeleton` 头像/名称/时间/正文/操作占位 + 分割线，语义 `正在加载评论…`）；底部加载更多、追加失败、空态/不可用/错误与回复列表结构保持。
- `CommentRules.kt`：新增 `formatCommentListTime(raw, nowMillis, zone)`：`刚刚`、`N分钟前`、`N小时前`、`昨天`、当年 `M月D日`、跨年 `yyyy-MM-dd`；兼容秒/毫秒时间戳、`yyyy-MM-dd HH:mm:ss`/`HH:mm`、ISO；不可解析时退回原 `formatCommentTime`。对应单测 `CommentRulesTest.listTimesUseRelativeRecentTextAndCompactDates`。
- `PlayerScreenNext.kt`：`MeloXPageSelector` 在 `LaunchedEffect(currentSong.id, hash)` 调 `ensureCommentCount`；角标优先取 Active 同曲已加载真实总数，否则取 `commentCounts[song.id]`；`> 0` 才显示 `formatCommentCount`（万以上紧凑单位）；评论键 `contentDescription` 同步为「评论 · N 条」；角标样式为右上角小胶囊，不改变既有选中态主键视觉。

### 背景修订（同日，用户反馈后）

问题：评论面板原用 `warmGroupedPalette(colors)` 的固定深暖棕底（`#1B1614` 76% + 封面 washBottom 24%）叠米色高光/描边；封面是冷色时（如用户截图 `孤注 · 谭维维` 的蓝灰 backdrop），面板呈泥橄榄棕，与播放页氛围及冷色 accent 冲突。

修改：

- `CommentRules.kt` 新增 `commentSheetSurface(colors, glassEnabled)`：深色以中性墨 `#101114` 为基底混入当前封面色（`washTop` 46% 作顶部、`washBottom` 34% 作页面、底部再压暗 42%），冷/暖封面色自然带入面板；高光/描边改中性冷白，不再使用固定米色；浅色分支以白底混入封面 wash。
- 面板保持**不透明**：曾先试 0.86–0.94 半透明，但面板下方是未模糊的完整播放页（歌词/进度条/控制台），会从评论列表背后透出重影，故撤回半透明；`glass_blur` 关闭时回退纯中性墨实底 `#111317`（不混封面色）。
- `CommentsPanel.kt` 用 `commentSheetSurface(colors, LocalCtBlurEnabled.current)` 替换 `warmGroupedPalette`；`CtComponents.kt` 移除已无引用的 `warmGroupedPalette`/`CtWarmPalette`/`blendCt`。
- 未引入实时 Backdrop/模糊采样（高密度滚动列表性能考虑），背景仍为静态渐变+纯色层。

验证：`CommentRulesTest.commentSheetFollowsCoverHueAndGlassPreference` 覆盖冷/暖封面色跟随、表面保持不透明、关闭 glass 回退中性墨、浅色分支。模拟器（`婚书烬 (Live)`，冷色封面）评论区变为深石板蓝灰渐变，与顶部蓝紫封面 backdrop 衔接、无播放控件重影（`docs/screenshots/comments-p0-background-2026-12-28.png`）；用户截图歌曲 `孤注 · 谭维维` 未单独重放，仅通过同色系冷色分支推断；宽屏/浅色面板未实测。

## 验证（按证据层级如实）

- **单元测试**：`gradle testDebugUnitTest assembleDebug --console=plain` 通过；汇总 45 套件 246 项全过（app 28/142、core:data 13/90、core:designsystem 4/14），新增列表时间与评论表面 2 项测试。
- **交付 APK**：`dist/wuku-debug.apk`，76,896,626 bytes，SHA-256 `2b945e4eb4a6178741f8b7477cfe1c5eeea61028081f879a8407d5cfcb852112`；已自动 `adb install -r` 到 MuMu 模拟器并启动。
- **模拟器实测（MuMu，1440×3200 竖屏，Android debug）**：
  - 播放页评论按键显示真实 `161` 角标（`docs/screenshots/player-comment-badge-2026-12-28.png`）。
  - 评论面板默认「热门」选中，标题「评论 161 条」、副标题「秋落 · 熙宝」；行展示头像、真实赞数 84/45/40、带图标回复胶囊（1/9/1）、展开胶囊 chevron 与紧凑日期（`docs/screenshots/comments-p0-hot-2026-12-28.png`）。
  - 切「最新」显示不同真实行（2025/2024 年近期时间、赞数 1/0 左右、相对/紧凑日期），选中态正确（`docs/screenshots/comments-p0-latest-2026-12-28.png`）。
  - 最新列表下滑触发触底续页加载，日期推进到更早年份（2023 → 2022），证明排序接口翻页与去重/结束判断生效（`docs/screenshots/comments-p0-latest-paged-2026-12-28.png`）。
  - 切回「热门」直接恢复缓存列表（截图字节数与首次热门一致，无重新加载/闪白）；随后点击第二条「回复 9」进入回复页，原评论卡片 + 9 条真实回复正常渲染，返回正常（`docs/screenshots/comments-p0-replies-2026-12-28.png`）。
  - `logcat` 未见崩溃。
- **尚未验证/边界**：
  - 骨架屏因网络较快未单独截到首帧；展开/收起长评论仅结构检查，未单独截图；强制制造错误/空/不可用态未在本轮重测（沿用既有状态组件）。
  - 真实登录账号下的排序响应未单独对账；v6/写操作不在本轮范围。
  - 平板/横屏/宽屏布局未优化也未实测；真机、低端性能、弱网未测。
  - 评论写操作（发评、点赞、点踩、删评、举报）全部未做；后续 P2 写方案已于 2026-12-29 取消并移除（真实发评遇 60045 风控需官方安全验证），评论区保持只读。

## 文件

- 修改：`android/core/data/.../apple/AppleModels.kt`、`.../apple/embedded/EmbeddedComments.kt`、`.../apple/AppleApi.kt`、`android/app/.../apple/AppleViewModel.kt`、`.../apple/CommentRules.kt`、`.../apple/CommentsPanel.kt`、`.../apple/PlayerScreenNext.kt`、`.../apple/CtComponents.kt`、`android/app/src/test/.../apple/CommentRulesTest.kt`
- 证据：`docs/screenshots/comments-p0-*.png`、`docs/screenshots/player-comment-badge-2026-12-28.png`
- 交付：`dist/wuku-debug.apk`
