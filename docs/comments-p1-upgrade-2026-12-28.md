# 评论区 P1 升级 — 2026-12-28

## 结论

在 P0 真实排序与只读基础上完成 P1 真实内容增强，**仍保持只读**（不点赞、不发评、不回复、不删评、不举报；后续 P2 写方案已于 2026-12-29 取消并移除）：

1. **富字段开放**：评论列表请求开放 `need_show_image=1`、`show_hotword_list=1`、`show_classify=1`；解析上游返回的图片、属地、会员/勋章、分类/热词与行内回复预览，未返回则保持空，不补造。
2. **评论图片**：1 张单列（按真实宽高比，限 0.8–1.6，最高 210dp 宽）、2 张两列、3 张及以上三列（方形缩略图）；点击进入全屏 `HorizontalPager` 看图（黑底、`i / n`、关闭键）。仅加载 `https://*.kugou.com` 图片，使用共享 Coil 加载器，不套封面尺寸改写拦截器，不落盘签名 URL。
3. **属地/徽标**：`location` 作为弱信息接在时间后（`时间 · 属地`，超长截断）；VIP 与勋章仅在上游真实存在时显示（`vipinfo.vip_type`/`vip_type`、`udetail.word_v3`/`medal_roll_word`，过滤 `undefined`/空值）。
4. **分类/热词筛选**：顶部「全部 + 真实分类 + 真实热词」横向筛选条；分类走官方 `cmt_classify_list`（`type_id` + `sort_method`：1=热门、2=最新），热词走官方 `get_hot_word`；上游无分类/热词时不渲染筛选条，不造 tab。
5. **行内回复预览**：仅当上游行内真实返回 `replys` 数组且非空时，展示 1–2 条「作者 回复 @对象：内容」+「共 N 条回复 ›」，点击仍进入原有完整楼中楼；无预览时保留原回复胶囊。楼中楼内不递归展示预览。
6. **歌曲评分**：本轮**不显示**。探针中 `song_score` 均为 `is_show=0`、`song_score=0`、`score_user_count=0`，分值量纲/显示条件未核实；`star_cmts` 亦未出现，故不展示评分/星级，避免造数。

## 上游协议核对（匿名 guest 探针，只读、脱敏）

探针脚本/输出为 `tmp/` 临时草稿，已删除；不记录 token/cookie/二维码 key/原始回包。

- 排序列表 `GET /r/v1/rank/topliked|newest`（P0 已有）行本身已含 `images`、`location`、`vipinfo`/`vip_type`、`udetail`、`like`、`reply_num`；部分热门页行含非空 `replys` 数组；最新页未观察到行内 `replys`。
- 旧基线 `POST /mcomment/v1/cmtlist` 开启 `need_show_image=1`、`show_hotword_list=1`、`show_classify=1`、`pagesize=1` 时，根级返回 `classify_list`、`hot_word_list`、`tag`、`song_score`。示例（`孤注 · 谭维维`）：`classify_list` 含 `有图`（id=12，cnt=19），`hot_word_list` 含「这首歌」「丰兰息」「且试天下」等真实词条与计数；`song_score` 全为 0/`is_show=0`；未返回 `star_cmts`。
- 分类列表 `POST /mcomment/v1/cmt_classify_list`：`mixsongid`、`type_id`、`page`、`pagesize`、`sort_method`（1=热门、2=最新）、`need_show_image=1`、`extdata=0`、`code`；根级 `count`、`childrenid`、`list`（无根 `classify_list`）。`孤注` 的 `type_id=12` 返回 19 条子集，按 `sort_method=1` 为赞数降序子集、`sort_method=2` 为时间降序子集。
- 热词列表 `POST /mcomment/v1/get_hot_word`：`mixsongid`、`hot_word`、`p`、`pagesize`、`need_show_image=1`、`extdata=0`、`code`；`孤注` 选「丰兰息」返回真实过滤行（模拟器实测可见）；部分探针歌曲返回成功但 `count=0` 且无 `list`，按**真实空结果**处理而非报错。
- 图片 URL：旧评论/热门页多数为 `http://webimg.bssdl.kugou.com/...`；同主机 HTTPS 证书不匹配，替换为其他 HTTPS 酷狗 CDN 主机对同一路径返回 404；最新页/部分行存在可直接加载的 `https://cmtimgbssdl.cloud.kugou.com/...`、`https://ugcportraitbssdl.tx.kugou.com/...`。因此仅放行 HTTPS 且主机为 `kugou.com` 或其子域；HTTP 或其他主机图片直接跳过，不伪装占位。
- 行内回复预览 `replys`：仅在真实数组时取 `id`、`user_name`、`content`、`puser`，跳过隐藏/空内容，最多 2 条；`puser` 作为「回复 @对象」。没有 `replys` 的接口/页不显示预览。
- 勋章/VIP：`udetail.word_v3` 存在真实勋章文本（如等级/活动/地区类称号），缺失/`undefined` 不显示；`vipinfo.vip_type>0` 或行级 `vip_type>0` 视为 VIP，仅作展示，不推断权益。

## 实现

### 数据层（`:core:data`）

- `AppleModels.kt`：新增 `CommentImageUi`、`CommentReplyPreviewUi`、`CommentClassifyUi`、`CommentHotWordUi`、`CommentMetaUi`、`SongCommentMetaPage`、`CommentFilter { All; Classify; HotWord }`；`SongCommentUi` 增加 `images`、`location`、`vip`、`medal`、`replyPreviews` 默认值；`CommentsUi` 增加 `filter` 与 `resultCount`；`AppleUiState` 增加 `commentMeta`。
- `CommentParsing.kt`（新增）：集中解析评论行与元数据。
  - `safeCommentImageUrl`：去空白后 1..512 字符，必须 `https`、无 userInfo、端口为空或 443、主机等于 `kugou.com` 或以 `.kugou.com` 结尾、路径非空；`safeCommentLocation` 限制 24 字符并拒绝 URL/控制字符。
  - 保留 P0 隐藏/审核/负状态过滤、赞数与回复数口径；`images` 去重并保留真实宽高（缺失记 0）；`replyPreviews` 仅在非楼中楼模式且 `replys` 为数组时解析；勋章清洗空白/`undefined`/`null` 后截 48 字符。
  - `parsePage`：兼容根/`data` 包裹与 `list`/`comments`；**列表缺失且 `total==0` 时返回真实空页**，否则抛错；`parseMeta` 解析 `classify_list`、`hot_word_list` 并保留总数。
- `AppleApi.kt`：`songCommentMeta`、`songClassifiedComments`、`songHotWordComments` 新接口；既有 `songComments`/`songRankedComments`/`songCommentReplies` 统一走 `CommentParsing.parsePage`。
- `embedded/EmbeddedComments.kt`：新增 `songCommentMetaRaw`（`cmtlist` `pagesize=1` 富标记取元数据）、`songClassifiedCommentsRaw`、`songHotWordCommentsRaw`；回复接口补 `need_show_image=1`、`show_hotword_list=1`；统一状态校验。

### 状态层（`AppleViewModel.kt`）

- 评论缓存改为按查询 `(sort, filter)` 缓存；新歌曲清空查询缓存与元数据；元数据与列表独立加载，元数据失败静默保持无筛选条，不阻断评论列表。
- `fetchCommentPage` 按当前筛选选择真实接口：全部→排序接口、分类→`cmt_classify_list`、热词→`get_hot_word`。
- `selectCommentFilter`/`selectCommentSort`：同项重试；切换取消旧任务、递增代次并复用已有查询缓存；热词筛选下不保留排序切换入口。
- `switchCommentQuery`/`loadMoreComments`：分页按快照 `(sort, filter)` 请求并以代次/歌曲/查询守卫；`resultCount` 记录当前筛选真实总数，`totalCount` 始终保留歌曲整体真实总数；仅「全部」查询更新播页总数缓存；失败保留已有行与真实总数，不造数。

### UI 层（`CommentsPanel.kt` / `CommentRules.kt`）

- `CommentsPanel.kt`：
  - 头部在「热门/最新」下增加 `CommentFilterRow`：`全部` + 真实分类 chip（`label count`）+ 真实热词 chip（`#word count`），横向滚动；热词筛选时隐藏排序分段（热词接口无排序参数，不伪装热门/最新）。
  - 评论行：作者行右侧 `commentMetaLine(时间, 属地)`；作者名下方按真实字段显示 VIP/勋章小徽标；正文后依次展示图片网格、行内回复预览块；有预览时隐藏原单行回复胶囊，点击预览「共 N 条回复」仍打开完整回复；楼中楼回复行不再嵌套预览。
  - 图片：`CommentImageGrid`/`CommentImageThumb` 使用共享 Coil `ImageProvider` 直接加载（不经过封面尺寸改写器），12dp 圆角、点击查看大图；`CommentImageViewerDialog` 全屏黑底 + 页码 + 关闭键。
  - 空态按当前筛选显示真实文案（全部通用、分类/热词指名当前筛选）。
  - 新增 `CommentBadge`、`CommentFilterChip`、`CommentReplyPreviewBlock` 等组件，沿用既有玻璃/墨色表面变量。
- `CommentRules.kt`：纯函数 `commentMetaLine`、`commentChipLabel`、`commentHotWordChipLabel`、`commentReplyPreviewLine`、`commentImageColumns`、`commentImageAspectRatio`、`commentEmptyMessage`。

### 图片加载策略

- 只接受 HTTPS 酷狗域图片；HTTP 旧图不加载、不尝试降级替换、不伪造占位；URL 仅随列表内存态使用，不写入 prefs/checkpoint/DB 或日志。
- 评论图不经过 `KugouArtworkSizeInterceptor` 的封面尺寸改写；`ArtworkSizePolicyTest` 断言评论 CDN 主机（`cmtimgbssdl.cloud.kugou.com`、`ugcportraitbssdl.tx.kugou.com`、`webimg.bssdl.kugou.com`）不被改写。

## 验证（按证据层级如实）

- **单元测试**：`gradle testDebugUnitTest assembleDebug --console=plain` 通过；汇总 **46 套件 / 254 项全过**（`:app` 28/143、`:core:data` 14/97、`:core:designsystem` 4/14）。P1 新增 `CommentParsingTest.kt` 7 项（HTTPS 酷狗图片白名单、真实元数据、奖励字段缺失不造数、隐藏/空身份过滤、回复预览不嵌套、元数据解析、热词空页为真实空页），并扩展 `CommentRulesTest.kt` 富字段展示规则与 `ArtworkSizePolicyTest.kt` 拦截器不碰评论 CDN。
- **交付 APK**：`dist/wuku-debug.apk`，76,896,626 bytes，SHA-256 `f4f6302f61472fd134fd25635e9085e5f349e57911ffe71018b5455d6df7e013`；已自动 `adb install -r` 到 MuMu 模拟器（`emulator-5554`）并启动；构建产物源文件时间均早于 APK；`logcat` 未见崩溃。
- **模拟器实测（MuMu，1440×3200 竖屏，Android debug）**：
  - `婚书烬 (Live)`（388 条）：热门/最新列表显示 VIP/勋章、时间 · 属地（如「12月26日 · 四川」「12月25日 · 上海」）、真实 HTTPS 图片缩略图；点击图片进入全屏查看器（`1 / 1`、关闭键）；「有图」分类筛选显示对应子集，分类下切换「最新」走 `sort_method=2`；该曲未返回热词，故不显示热词 chip；未观察到行内回复预览。
  - `孤注 · 谭维维`（927 条）：评论面板标题仍显示歌曲整体真实总数 927；筛选条显示「全部 / 有图 19 / #这首歌 57 / #丰兰息 45 / #且试天下 28」等真实分类/热词及计数（`docs/screenshots/comments-p1-filters-2026-12-28.png`）；点击 `#丰兰息 45` 隐藏排序分段、选中态正确，并显示包含该热词的真实过滤行（`comments-p1-hotword-filter-2026-12-28.png`）。
  - `孤注` 热门列表第 2 页可见真实行内回复预览块：2 条「回复 @…」摘要 + 「共 5 条回复 ›」（`comments-p1-reply-preview-2026-12-28.png`）；点击进入原有完整楼中楼「回复 5 条」，原评论卡片与 5 条真实回复不变、只读，返回正常。
  - `孤注`「有图 19」+「最新」显示真实 HTTPS 图片单列缩略图（按真实宽高比，`comments-p1-image-2026-12-28.png`）；点击进入全屏查看器显示原图（`1 / 1`，`comments-p1-image-viewer-2026-12-28.png`）。展开另一条仅含 HTTP 图片的有图评论时只显示正文与话题标签、不渲染图片，符合仅 HTTPS 策略。
- **尚未验证/边界**：
  - 仅模拟器实测；真机、低端性能、弱网、耗电、平板/横屏/宽屏与浅色主题未测。
  - HTTP 图片按策略不显示，用户看到的图片数量可能少于上游「有图」计数；未做代理/图床上传等绕过。
  - 热词筛选仅在 `孤注` 上实测有数据；其他歌曲返回空结果或部分词条为空按真实空态处理，未逐曲核对。分类与热词分页翻页未单独截到多页；行内回复预览仅在热门页观察到。
  - 歌曲评分因量纲与显示条件未核实而有意不展示；`star_cmts` 未出现，未实现星级。
  - 未对真实登录账号的富字段/排序响应单独对账；P2 写操作（发评、点赞、点踩、删评、举报）未做，且 P2 写方案已于 2026-12-29 取消并移除，评论区保持只读。

## 文件

- 修改/新增：`android/core/data/.../apple/AppleModels.kt`、`.../apple/CommentParsing.kt`（新）、`.../apple/AppleApi.kt`、`.../apple/embedded/EmbeddedComments.kt`、`android/app/.../apple/AppleViewModel.kt`、`.../apple/CommentRules.kt`、`.../apple/CommentsPanel.kt`、`android/core/data/src/test/.../apple/CommentParsingTest.kt`（新）、`android/app/src/test/.../apple/CommentRulesTest.kt`、`.../apple/ArtworkSizePolicyTest.kt`
- 证据：`docs/screenshots/comments-p1-filters-2026-12-28.png`、`comments-p1-hotword-filter-2026-12-28.png`、`comments-p1-reply-preview-2026-12-28.png`、`comments-p1-image-2026-12-28.png`、`comments-p1-image-viewer-2026-12-28.png`
- 交付：`dist/wuku-debug.apk`
