# 搜索页优化（2026-12-23）

> 触发：用户贴出旧搜索页（仅搜索框 + 最近搜索 chip + 单列热搜榜），要求参考其他项目优化；随后根据实测截图追加多项修正：去掉“取消”、分类顺序改为综合/艺人/专辑/歌曲、取消前 24 首预览并支持完整分页加载、三点菜单改为原地 morph 的小窗口、紧凑菜单去掉歌名/艺人并收窄加顺滑动效；再按反馈去掉最佳匹配“歌曲 · 最佳匹配”标签、修正按压蒙版轮廓、收藏统一红心、最佳匹配卡播放/更多按钮改玻璃材质并平行分布、紧凑菜单提高不透明度避免背景色透出、根弹层（登录提示/扫码登录）改统一玻璃卡与玻璃胶囊按钮并去掉“验证会话”式提示文案；再按反馈调浓弹层卡片/按钮避免内容透色影响可读性、删除播放提示弹窗顶部感叹号图标。  
> 范围：`:app` 搜索/详情 UI、搜索与详情状态、`:core:data` 搜索分页接口；不改播放/权益逻辑、不新增假数据、不改上游端点。2026-12-24 追加：歌曲页“播放全部”改玻璃胶囊、详情内存缓存与 202dp 精确尺寸封面预热、搜索分类与滚动位置跨分类/详情返回恢复（见 §2.10）；再按反馈去掉“正在准备全部歌曲…”长文案（改为位内 16dp 进度环、文案始终“播放全部”）与自绘渐变描边（统一用玻璃自身白亮边），并让详情封面改走 Coil 内存同步命中首帧真图、路由 URL 优先（见 §2.10 末三段）。
> 证据：模拟器截图见 `docs/screenshots/search-*.png`；JVM 测试 34 套件 179 项全过；终版 APK 见 §3。

## 1. 参考项目观察（只读静态审阅，未复制源码/素材）

本轮自查了本地参考仓/摘要中的搜索与菜单实现（MeloX-Android、QsMusic、Samoyed-Music、shiyin-music、Folia 系），只提取交互结构与信息层级，用 Kotlin/Compose 按无酷组件重写：

| 参考做法 | 无酷取舍 |
| --- | --- |
| 固定页头 + 页内结果分类切换（分类仅有数据时出现） | 采用；复用 `CtSegmented` 玻璃胶囊，顺序与综合页一致：综合 / 艺人 / 专辑 / 歌曲 |
| 艺人/专辑在独立分类用纵列行（圆封面 + 名称 + 副标题 + 箭头）进详情 | 采用；副标题直接使用上游真实的歌曲数/专辑数，不编造热度 |
| 热搜多分组横向可滚动标签，标签名使用上游真实分组名 | 采用；来自 `/api/v3/search/hot_tab` 的 9 个真实分组，不再把 9 个标签压进等分格 |
| 热搜双列榜单卡、前三名用强调色序号、无多余趋势箭头 | 采用；去掉会暗示未经上游证实的升降趋势的 `TrendingUp` 图标 |
| 输入框聚焦态、清空按钮、忙时前导图标转圈、防抖期间不清空当前内容 | 采用；搜索框右侧不再放“取消”（清空已有圆形 X），防抖期间显示可立即提交的“搜索‘xxx’”提示行 |
| 最近搜索 chip（历史图标、清除动作）、交互后才写入历史 | 采用；点击结果播放/进详情/播放全部/加载更多时才记入历史，最多 8 条、忽略大小写去重 |
| MeloX `GlasmioMenu` / 菜单 morph：圆形按钮原地展开为紧凑圆角小窗，带页面锚点与动效开关；Glasmio `DropdownMorphSpring` 与 620ms 命中门控、中途反转保留速度 | 采用；三点按钮弹出 `GlassMorphOverlay` 紧凑锚定玻璃小窗（170dp 宽、仅 4 个操作行、无歌名/艺人/底部分隔线/“取消”行），动效关闭时静态呈现；无锚点调用保留底部弹层回退 |
| 诚实呈现加载/空/错/部分失败 | 采用；骨架屏使用 `MotionPolicy` 跟随动效开关；部分失败按当前分类提示，不伪造结果 |

未带走参考项目中的任何私有接口、签名、假数据、自动领奖/猜档逻辑或素材授权不明资源。

## 2. 改动清单

### 2.1 页面：`android/app/src/main/java/com/cleartune/music/apple/SearchScreen.kt`

- **搜索框**：48dp 高 `MATTE` surface，聚焦时 accent 细边；前导图标在搜索中变为 18dp 进度环；清空按钮 48dp 命中；**不再显示“取消”动作**。
- **搜索发现页**：
  - 防抖期间（`searchQuery` 非空、尚未进入 `searching`）显示“搜索‘关键词’”立即提交行，不清空页面也不白屏。
  - 最近搜索：48dp 命中“清除”动作；`FlowRow` 历史 chip（历史图标，38dp 视觉胶囊置于 48dp 触控带内，单条最大 220dp，长词不挤压布局）。
  - 搜索趋势：分组名来自真实上游；分组数 > 1 时用横向滚动 `HotGroupTabs`（选中态 accent 淡底+描边，未选中态 surface），分组选择用 `rememberSaveable` 在重组间保留；热搜卡为双列榜单卡（序号 `tnum` 等宽数字，前三 accent ExtraBold，其余 tertiary SemiBold），无“热度值/升降箭头”等未证实信息。
  - 加载时 `HotSearchSkeleton` 与卡片同几何；失败时 `AppleErrorState` + 重试。
- **搜索结果页**：
  - 结果为空且无部分失败 → 统一 `AppleEmptyState`；结果为空但有部分失败 → 明确提示“搜索没有全部完成”并允许重试。
  - 分类由 `SearchRules.tabs(hasSongs, hasArtists, hasAlbums)` 决定，顺序为 **综合 / 艺人 / 专辑 / 歌曲**，只有有数据的分类才出现；`selectedTab` / `LaunchedEffect` 以 `result.query` 为 key，续页追加歌曲不会把用户重置回综合、也不会丢滚动位置；每分类独立 `LazyListState`。
  - **综合**：最佳匹配卡（可直接播放/更多）、艺人横滑、专辑横滑、歌曲列表。为避免重复，综合页歌曲列表不重复首曲（首曲已在最佳匹配），但队列索引仍使用原始 `indexedValue`，播放顺序正确。
  - **歌曲**：`搜索` 区头 + “播放全部”动作 + 真实上游总数“共 N 首相关歌曲”；列表为 `AppleSongRow` 原模板；触底自动续页（`SearchLoadMoreFooter`，加载中转圈、失败显示原因与重试）；不再有“仅展示前 24 首”预览提示。
  - **艺人**：纵列行（54dp 圆形封面、名称、“N 首歌曲 · M 张专辑”、箭头），头部“相关艺人 / 已显示 N 位”。
  - **专辑**：纵列行（54dp 圆角封面、专辑名、“歌手 · N 首歌曲”、箭头），头部“相关专辑 / 已显示 N 张”。
  - **播放全部**：胶囊文案始终为“播放全部”，加载中仅把左侧 20dp 图标位换成 16dp 进度环（胶囊宽度不变）；同时按 350ms 间隔顺序预取剩余上游分页（每页去重合并），每页到达即更新列表与 `searchNextPage`；全部取完后以完整队列开始播放；单页遇到瞬时上游拒绝/空响应会退避重试，仍失败时保留已取到的页并播放已载入部分，同时如实提示条数与原因。
  - **三点菜单**：搜索页的最佳匹配卡/歌曲行的 `…` 通过 `GlassMorphOverlay` 从按钮位置原地 morph 为紧凑玻璃小窗（`MorphPlacement.Anchored(maxWidthDp = 170f)`、圆角 24dp、轻遮罩），沿用 `MotionPolicy`；没有锚点的入口（如每日推荐行）仍走底部弹层 `SongActionSheet`。
  - **部分失败**：按 `SearchRules.partialFailure(tab, failures)` 只在受影响分类/综合提示；具体缺失部分用已有文案映射，未知标签给通用提示，不臆造失败项。
  - 所有播放/打开详情/播放全部/续页动作先调用 `vm.rememberCurrentSearch()`，再进入原有播放或导航逻辑。
- 沿用 `AppleArtLoader.prefetch` 预热可见封面；封面仍走公开图缓存，不缓存任何签名 URL。

### 2.2 纯规则：`android/app/src/main/java/com/cleartune/music/apple/SearchRules.kt`

- `SearchResultTab`（综合/艺人/专辑/歌曲）。
- `tabs`：综合在前，其后按艺人 → 专辑 → 歌曲只展示有真实数据的分类。
- `visibleSongs`：综合页去首曲防重复并保留原始队列索引；歌曲页全量展示。
- `mergeSongs`：按上游顺序追加后续页并去重（id/hash/标题+歌手兜底）。
- `canLoadMore(songs, total, nextPage)`：上游总数仍大于已载入且未超过 50 页上限时才继续请求。
- `PREFETCH_PACING_MS` / `PREFETCH_RETRIES` / `PREFETCH_RETRY_BASE_MS` 与 `shouldRetryPageRequest`：顺序预取节拍与瞬时拒绝重试规则。
- `partialFailure`：按分类作用域生成提示，未知标签仅在综合页提示。
- `trendGroups` / `trendKeywords`：清洗分组名、去重、丢弃空组，关键词默认最多 10 条，不伪造趋势。

### 2.3 数据：`:core:data`

- `EmbeddedCatalog.kt`：`searchSongs(keyword, page, pagesize)` 保留上游 `data.total` 并返回 `SearchSongBatch(songs, total)`；新增 `searchSongPage(keyword, page)` 输出 `{ok, query, page, songs, total}`；`searchExplore` 首页返回完整一页 30 首（不再 `.take(24)`）。
- `AppleApi.kt`：`searchExplore` 记录产生结果的 `query` 并保留上游 `songTotal`；新增 `searchSongsPage(query, page)`。
- `AppleModels.kt`：`ExploreSearch` 增加 `query`；新增 `SearchSongPage`；`AppleUiState` 增加 `searchLoadingMore`、`searchLoadMoreError`、`searchNextPage`、`searchPreparingAll`。

### 2.4 状态：`android/app/src/main/java/com/cleartune/music/apple/AppleViewModel.kt`

- `updateSearchQuery`：输入时不再立刻 `searching=true`，仅清除旧错误/等待防抖；450ms 后若序列和关键词仍匹配才置 `searching=true` 并发起 `performSearch(remember=false)`。旧任务/旧结果被序列号约束；新搜索/清空会取消 `searchJob`/`searchMoreJob` 并重置分页状态。
- `loadMoreSearchSongs`：单页续页，防重入与序列号校验；去重合并、更新上游总数，遇空页/无新增/达到总数或页上限则停止；失败写 `searchLoadMoreError` 供底部重试。
- `fetchSearchSongsPage`：统一分页请求，`UPSTREAM_REJECTED` / `EMPTY_UPSTREAM_RESPONSE` 退避重试 2 次；预取模式在每页首次请求前加节拍延迟，避免快速连发被上游拒绝（模拟器实测无节拍连发曾被拒，加入节拍后 479 首全部取完）。
- `playAllSearch`：从当前 `searchNextPage` 顺序取完剩余页，每页落地即更新列表与页码；全部完成播放完整队列，若已到页上限仍未取完则如实提示“已载入 X / Y 首”；异常时保留已取页、页码停在失败页，提示原因并播放已载入部分。
- 新增 `rememberCurrentSearch()`：仅在用户实际使用搜索结果时把当前关键词写入最近搜索（最多 8 条、忽略大小写去重），持久化仍走 `store.saveLibrary` 的 `library_v1`。

### 2.5 弹层：`android/app/src/main/java/com/cleartune/music/apple/Overlays.kt`

- `SheetActionRow` / `SongHeader` / `SongActionContent` 增加 `compact` 样式：横向 14dp / 纵向 10dp 内边距、18dp 图标、14sp Medium 文字；紧凑模式不渲染 `SongHeader`、分隔线、顶部留白和“取消”行，只保留操作行（`SongHeader` 仅非紧凑弹层继续使用）。
- `SongActionMorphHost`：`GlassMorphOverlay(visible = selected != null && anchor != null, placement = MorphPlacement.Anchored(maxWidthDp = 170f), cornerDp = 24f, scrimMaxAlpha = 0.18f, estimatedHeightDp = 180f, content padding top/bottom 6dp)`；`SongActionSheet` 仅作为无锚点调用（`songMenuAnchor == null`）的回退。170dp 按模拟器实测收敛：196dp 时“添加到喜爱的歌曲”右侧仍有约 45dp 空白，170dp 时约 17dp，与左侧 42dp（14dp 内边距 + 18dp 图标 + 10dp 间距）视觉平衡且 8 字标签不截断。

### 2.6 动效：`GlassMorph.kt` 与 `GlassMorphRulesTest.kt`（紧凑菜单细化）

参考静态审阅（MeloX `MeloXGlasmioQuickMenu.kt` + Glasmio `IosMenus.kt` / `LiquidMenuMorphMotion`，未复制源码、未引入依赖）：

- **打开**：宽度主弹簧 `spring(dampingRatio = 0.76f, stiffness = 438.65f, visibilityThreshold = 0.001f)`（与 Glasmio `DropdownMorphSpring` 同刚度、阻尼略软以获得轻微回弹），高度延迟 40ms 后走 `spring(0.82f, 340f)`；面板宽度先于高度到达，外壳从圆形按钮向左/下展开。
- **外壳透明度**：打开 `tween(120ms, FastOutSlowInEasing)`；关闭 `tween(170ms, FastOutLinearInEasing)`，比几何收缩更快消失，避免看到“硬折回去”。
- **过冲**：`morphPanelRect` 不再把生长量夹在 0..1，`grow/drop` 在 `-0.08..1.12` 内取值，弹簧可越过目标位置产生小幅自然回弹；`morphCornerRadius` 仍按 `min(width, height)/2` 限幅。
- **内容揭示**：仍由统一进度 `open = min(grow, drop)` 驱动（`((open - 0.10) / 0.55)`），不另设游离进度；内容随外壳缩放固定在锚点对角。
- **关闭**：临界阻尼更快收回，宽度 `spring(1f, 820f)`、高度延迟 28ms 后 `spring(1f, 620f)`，无回弹。
- **中断/反转**：关闭动画未结束时再次打开，不重置 `grow/drop/shellAlpha`，保留当前值与速度直接反向；打开中关闭同理。已渲染状态下直接进入关闭，不再等两帧。
- **命中门控**：`armed` 在打开弹簧稳定后才置 true（关闭中/打开中均拦截内容点击，遮罩在 `!closing` 时才可点）；`motionEnabled = false` 时立即 `armed = true` 并静态显示。
- 测试：`GlassMorphRulesTest` 新增 `panelRectAllowsSpringOvershootPastTarget`，验证超过 1 的生长量会让面板越过目标宽/右边界（原 7 项保留，共 8 项）。

### 2.7 视觉细化（2026-12-23 后续追加，同一批文件）

- **最佳匹配卡**：去掉“歌曲 · 最佳匹配”标签。播放与更多操作由原单个强调色圆形按钮改为**两个 44dp 玻璃圆盘水平平行排列**（间距 8dp，`SearchScreen.kt` 的 `TopResultCard` → `TopResultGlassButton`）：`Modifier.liquidGlassSurface(palette, backdrop = glass.backdrop, shape = CircleShape, finish = glass.finish, tint = …, elevation = 9.dp)`，外圈 1dp 渐变亮边（播放盘 accent→白→accent，更多盘 textPrimary→白→textTertiary）；播放盘为 accent 0.22（按压 0.34）暖色烟玻璃 + accent 播放图标，更多盘为通用玻璃体色（按压时 textPrimary 0.09/0.16）+ textPrimary 三点图标；按压用 `spring(0.55f, 900f)` 缩放，`clickable(interactionSource, indication = null, role = Role.Button)` 避免矩形 ripple；玻璃环境取 `LocalPlayerGlass ?: LocalPageGlass ?: PlayerGlass(null, STATIC)`，关动效时缩放 `snap()`。
- **紧凑菜单按压蒙版**：`Overlays.kt` 中 `SheetActionRow(compact = true)` 不再使用 Material 矩形 ripple，改为 `clip(RoundedCornerShape(14.dp))` 的 5dp 内缩胶囊高亮（`tween(110ms, FastOutSlowInEasing)`，文字主色 0.075 亮/0.12 暗），上下左右都随面板轮廓内收。`SongActionMorphHost` 向 `GlassMorphOverlay` 传 `denseTint = true`，`GlassMorph.kt` 新增参数并在 `tintOverride = playerPanelTint(colors, glass.finish, dense = denseTint)` 使用；`PlayerGlass.kt` 中 `playerPanelTint(dense)` 最终取不透明白色系（LIQUID 亮 0.94 / 暗 0.88；FROSTED 亮 0.95 / 暗 0.90），避免按压行底部透出封面暖粉/灰斑。
- **收藏统一红心**：`AppleTheme.kt` 新增 `AppleColors.favorite = Color(0xFFF0454A)`（不再随封面取色/accent 变化）；`Overlays.kt`、`DetailScreen.kt`、`AppleComponents.kt`、`DailyTrackRows.kt`、`PersonalCenter.kt`、`LibraryScreen.kt`、`PlayerScreenNext.kt`、`SearchScreen.kt` 的收藏/取消收藏图标统一使用 `colors.favorite`，文案保持“添加到喜爱的歌曲/取消喜爱”等真实语义。
- 结果：`docs/screenshots/search-redesign-top-card-2026-12-23.png`（两枚平行玻璃按钮）、`search-redesign-compact-menu-2026-12-23.png`（不透明洁净小窗）、`search-redesign-compact-menu-pressed-2026-12-23.png`（底部行按压内缩胶囊 + 红心行）。

### 2.8 测试：`android/app/src/test/java/com/cleartune/music/apple/SearchRulesTest.kt`

9 项：分类可见性与顺序、综合/歌曲可见歌曲与索引、部分失败按分类提示、未知失败标签处理、热搜分组清洗/去重/限制、续页去重与顺序、分页继续条件、瞬时拒绝重试规则、搜索滚动记忆键（按 query+tab 隔离并限制条数）。

### 2.9 根弹层统一玻璃材质与登录文案（2026-12-23 追加）

- **玻璃弹层**：`CtDialogs.kt` 的 `AppleDialog` 卡片与 `AppleDialogAction` 胶囊按钮改用统一 `Modifier.liquidGlassSurface`（不再用暖色不透明面板/Material 按钮）。`Overlays.kt` 中 `AppleOverlays` 用 `CompositionLocalProvider(LocalPageGlass provides activeGlass)` 包裹 `QrLoginDialog`/`PlaybackAlertDialog`/`LibraryDialogHost`，弹层可采样当前页面玻璃底图与 finish。`PlayerGlass.kt` 新增 `dialogGlassTint`，为避免长文案和按钮标签被底图/封面透色干扰，2026-12-23 追加调浓为接近紧凑菜单的不透明度：LIQUID 亮 0.92/暗 0.90、FROSTED 亮 0.94/暗 0.92（此前 .62/.60、.70/.68 实测会把主页登录卡与彩色封面透到按钮上），静态模式透明；卡片 28dp 圆角、20dp 阴影、1dp 白→半透明渐变亮边，保留 205ms 进入/140ms 退出轻缩放淡入。按钮 48dp 高胶囊：主操作 accent 浓玻璃（常态 0.90/按压 0.97，字色 `colors.onAccent`；静态回退时另补 `background(colors.accent, CircleShape)` 不透明底色）、次操作浓中性玻璃（亮白 0.90/按压 #DEE3EE 0.96，暗 #232B44 0.88/按压 #2A3350 0.94）、危险操作 warningText 烟玻璃；彩色按钮保留 1dp 同色系渐变亮边，**中性按钮（如“稍后再说”）不画 `border` 描边**，仅由玻璃白高光与柔和投影定义轮廓（先降到 0.12 仍显灰线，用户反馈“描边太突兀了”后去掉），+ `spring(0.55f, 900f)` 按压缩放（关动效 `snap()`），`clickable(interactionSource, indication = null, role = Role.Button)` 无矩形 ripple。播放提示弹窗原 54dp 圆形感叹号图标已删除，标题直接作为首行。
- **登录文案直白化**：游客点播提示标题“需要验证播放会话”→“需要登录”，消息“请先登录酷狗账号，再试一次播放。”，主按钮“重新登录”→“去登录”，次按钮仍“稍后再说”；播放页内联错误标题“播放需要重新验证账号”→“请先登录酷狗账号”、按钮“重新登录”→“去登录”；`EmbeddedPlayback.kt` 的 `PLAYBACK_VERIFICATION_REQUIRED` 错误消息改为“请先登录酷狗账号，再试一次播放。”（协议码与 403 分类、识别条件不变，仍按上游要求引导登录）；`AccountSheet` 长说明改为“播放授权来自当前账号的官方权益。登录过期时，重新扫码登录即可恢复播放；今日推荐数量以官方实际返回为准。”，按钮“重新扫码验证账号”→“重新登录账号”。
- 真实性边界不变：上游要求验证/未登录时仍返回 `PLAYBACK_VERIFICATION_REQUIRED`、不绕验证、不伪造权益，仅调整面向用户的措辞。

### 2.10 2026-12-24 追加：玻璃“播放全部”、详情缓存/预热与搜索位置恢复

- **歌曲页“播放全部”玻璃胶囊**：`SearchScreen.kt` 的 `SearchSongsHeader` 原纯 accent 文字+三角图标改为 42dp 高强调色烟熏玻璃胶囊（`Modifier.liquidGlassSurface`、`CircleShape`、tint accent 0.22/按压 0.36、elevation 4/8dp）；按压 `spring(0.55f, 900f)` 缩放 0.95（关动效 `snap()`）；静态回退时叠加 0.12 accent 淡底以贴近玻璃观感。**反馈修正（12-24）**：初版加载时把文案换成“正在准备全部歌曲…”导致胶囊过长，且额外叠加 `.border(1dp, accent→白→accent 渐变)` 压在玻璃自带 `Highlight.Default` 之上，出现上下描边不一致；现改为文案始终“播放全部”，左侧固定 20dp 图标位在 16dp `CircularProgressIndicator` 与 `PlayArrow` 之间切换（宽高稳定不跳动），并删除自绘渐变描边，轮廓只由玻璃表面自身白亮边+投影形成，四边一致。播放/预取/登录校验链路不变。`docs/screenshots/search-play-all-glass-2026-12-24.png`（常态）、`search-play-all-loading-2026-12-24.png`（准备中，宽度与常态一致）。
- **详情内存缓存**：新增 `app/.../apple/DetailMemoryCache.kt`（`DetailSnapshot` + 12 条 LRU）；仅进程内保存已成功加载的公开目录数据（歌曲、总数、歌单/艺人/专辑摘要、简介、`hasMore/nextPage`），不落盘、不含签名 URL。键为 `artist:<id>` / `album:<id>` / `chart:<id>` / `playlist:<id>`；`Daily`/`PopularPicks`/`Local` 不入缓存；空歌曲结果不缓存以便重试仍会重新请求上游。`AppleViewModel.setDetail` 命中缓存时直接用快照填充并 `detailLoading=false`、不再发请求；`cacheLoadedDetail` 在首屏/续页成功后更新同一条目；`backFromDetail()` 只清当前详情状态，不丢缓存。
- **精确尺寸封面预热**：`DetailScreen` 用 `LocalDensity` 计算 202dp 主封面的像素尺寸并 `AppleArtLoader.prefetch`，同时预热前 12 首歌曲小封面；`SearchScreen` 的 `ArtistResultRow`/`AlbumResultRow` 在行可见时按同一 202dp 像素尺寸预热艺人头像/专辑封面，点击进入详情可直接命中 Coil 内存缓存而不是重新起占位图。
- **详情首帧真图（12-24 反馈修正）**：用户反馈进入详情“还是会先加载我们默认图片再加载出来”。原因二：(1) 详情加载完成后把封面源从路由 URL（搜索行已显示/已预热）切到详情接口返回的另一 URL，造成内存缓存未命中重新拉取占位；(2) `AsyncImage` 即使内存命中也要等异步解析+180ms 交叉淡入，首帧仍先画渐变+音符。修复：`DetailScreen` 改为优先使用路由 `avatarUrl`/`coverUrl`（仅非 http 时才回退详情接口 URL）；`AppleArt` 新增 `cacheSize: Dp?` 参数，组合时用 `LocalDensity` 算目标像素并同步查询 `SingletonImageLoader.memoryCache`（`AppleArtLoader.cachedBitmap`，依次尝试按请求尺寸改写后的 CDN key、原始 URL、400/150 变体 key，取 `BitmapImage.bitmap`），命中则首帧直接 `Image(bitmap)` 绘制真实封面，同时 `AsyncImage` 仍保留为后续加载/取消通道；详情 hero（202dp）、搜索行（54dp）、横滑卡（82/100/134dp）与 `AppleSongRow`（46/50dp）均传入 `cacheSize`。探针日志曾确认艺人/专辑 hero 首次组合即 `hit=true`，随后已从交付源码移除。
- **搜索分类保持**：`SearchResults` 的 `selectedTab` 由 `rememberSaveable(result.query)` 保存，`AppleRoot` 用 `rememberSaveableStateHolder()` 的 `SaveableStateProvider("search")` 包裹 `SearchScreen`，进入详情再返回后仍停留在原分类（如“艺人”）与同一关键词。
- **搜索滚动位置恢复**：`SearchRules.scrollKey(query, tab)` 生成隔离键；`AppleViewModel.searchScrollMemory = SearchScrollMemory()`（LRU 24）记录每个 query+tab 的首条索引与偏移。`SearchResults` 的 `LazyListState` 以记忆值播种；**Compose 实测坑**：从详情返回时新进入组合的列表会在首次 layout 把播种索引重置为 0，`LaunchedEffect` 里立即 `scrollToItem` 也不生效，因此恢复需等待两帧（两次 `withFrameNanos { }`）后再校正到保存位置，且 `snapshotFlow` 实时记录只在恢复之后启动，避免瞬时 0 覆盖记忆；`DisposableEffect.onDispose` 另存离开时的位置。分类切换与详情返回均回到离开前的那一行。
- **测试**：新增 `DetailMemoryCacheTest.kt` 4 项（艺人路由键恢复不重取、专辑/榜单/歌单键独立、续页更新同条且空结果不缓存、LRU 容量）；`SearchRulesTest` 增加滚动记忆测试（共 9 项）。
- **模拟器验证**：最终 clean APK 上搜索“Taylor”→艺人 tab→上滑使“相关艺人 / 已显示 8 位”页头滚出、Taylor Swift 行置顶（`search-artist-scrolled-2026-12-24.png`）→点击进入 Taylor Swift 详情；第二次进入 1.2s 内截图已显示真实头像、“歌手 · 1730 首歌曲 · 220 张专辑”、简介、热门歌曲真实封面与“共 1730 首”，无“正在加载曲目…”或占位头像（`search-detail-cached-2026-12-24.png`）；返回后仍在“艺人”分类且列表停在 Taylor Swift 行（`search-back-restore-scroll-2026-12-24.png`，与进入前一致）。临时插桩日志曾确认：跨分类切换 `create saved=1` → `restore saved=1` → `now=1`；详情返回修复前 `start=0`/`now=0`，两帧等待后 `restored now=1`、`later idx=1 off=20`；插桩已全部移除，交付源码无 `CTScratch`。**12-24 反馈修正后的 clean 终版**（SHA-256 `41a7948cb435582729cb703c71d472e997a4993e006604b3c0cbdc3cae66bfe3`）复测：艺人列表上滑后点 Taylor Swift，点击后约 0.25s 截屏即显示真实头像、名称/数量与“播放全部”，无渐变占位头像；此时歌曲区仍如实显示“正在加载曲目…”（首次请求未返回，非默认图），随后稳定显示热门歌曲与封面（`search-detail-hero-instant-2026-12-24.png`、`search-detail-cached-2026-12-24.png`）；专辑详情同样首帧显示真实封面；从详情返回仍停留原滚动行（`search-back-restore-scroll-2026-12-24.png`）。歌曲 tab 常态与准备中截图（`search-play-all-glass-2026-12-24.png`、`search-play-all-loading-2026-12-24.png`）可见胶囊宽度一致、进度环仅替换左侧图标、四边白色亮边均匀；交付源码 `CTProbe|CTScratch` 计数为 0。

## 3. 验证记录

- 构建：`cd E:\AI\android && gradle.bat testDebugUnitTest assembleDebug --console=plain` 成功（终版 2026-12-24）。
- JVM 终版：34 套件 179 项全过（`SearchRulesTest` 9 项、`DetailMemoryCacheTest` 4 项、`GlassMorphRulesTest` 8 项、其余 31 套件既有项）。
- 产物终版（2026-12-24 反馈修正后）：`E:\AI\dist\wuku-debug.apk`，94,006,790 bytes，SHA-256 `41a7948cb435582729cb703c71d472e997a4993e006604b3c0cbdc3cae66bfe3`（含玻璃“播放全部”定宽环/统一白亮边、详情路由 URL 优先+首帧内存同步真图、搜索分类与滚动恢复的 clean 构建；临时插桩已移除）；已 `adb install -r` 到在线 MuMu 模拟器 emulator-5554（当次应用逻辑 Display 4，抓屏物理唯一 ID `4619827144452474627`，输入 `-d 4`；显示映射随重装/重启变化，需以 `dumpsys window displays` 对照 `dumpsys SurfaceFlinger --display-id`）。此前 `fb42d0b5…`（首版玻璃胶囊）、`7ab5b4d9…`（弹层去描边）、`750388d8…`、`bc2f7784…`、`a97f22b3…` 均被覆盖。
- 模拟器实测（MuMu，非真机）：
  - 搜索 “Taylor”：搜索框只有清空 X、无“取消”；结果页 tab 顺序为 综合/艺人/专辑/歌曲（`search-redesign-all-2026-12-23.png`）。
  - 歌曲 tab：区头“共 479 首相关歌曲”+“播放全部”，无“仅展示前 24 首”提示（`search-redesign-songs-2026-12-23.png`）。上游同词两次请求总数出现 479/480 波动，界面始终显示当次上游 `total`。
  - 触底续页：“Jay”（441 首）慢速上滑持续追加直至列表末尾，期间 tab 保持“歌曲”、滚动位置不回跳；早前曾在续页后因 `remember(result)` 被重置回综合，改为以 `result.query` 为 key 后修复。
  - “播放全部”：点击后区头显示“正在准备全部歌曲…”（`search-redesign-prepare-all-2026-12-23.png`），约 10 秒内取完 16 页后进入播放；继续高速上滑到列表底部可见最后一条结果且无页脚/错误（`search-redesign-songs-loaded-end-2026-12-23.png`）。播放阶段游客会话弹出“需要验证播放会话”，属既有权益/验证边界，非加载失败。
  - 三点菜单（细化后）：综合页最佳匹配卡 `…` 原地展开紧凑圆角玻璃小窗，**无歌名/艺人头、无分隔线**，仅 4 行操作（立即播放/下一首播放/添加到喜爱的歌曲/添加到歌单）；实测面板约 170dp 宽 × 173dp 高，右侧空白约 17dp，8 字标签不截断（`search-redesign-compact-menu-2026-12-23.png`，已用细化后截图覆盖旧图）。`screenrecord` 60fps 抽帧复核：打开时外壳从锚点向左下展开、宽度略先于高度、内容随统一进度淡入并在目标附近轻微过冲后落定；遮罩点击后外壳较快收回。命中门控与中途反转仅代码/编译验证+录屏抽帧观察，未做逐帧精确测量。
  - 搜索落地页：最近搜索 chip + 清除、横向滚动真实热搜分组、双列榜单卡（`search-redesign-landing-2026-12-23.png`）；分组切换与“Jay”艺人/专辑真实数量来自上游（`search-redesign-artists-2026-12-23.png`）。
  - 点击结果后最近搜索写入，`run-as` 读取 `cleartune_apple_v2.xml` 的 `library_v1.searches` 确认持久化。
  - 视觉细化终版（`a97f22b3…`）：搜索 “Taylor” 综合页最佳匹配卡仅保留歌名/歌手与两枚平行 44dp 玻璃圆盘——左播放为 accent 烟熏玻璃+渐变亮边、右更多为暖色中性玻璃+清晰白环（`search-redesign-top-card-2026-12-23.png`）；点按更多原地展开紧凑小窗，面板近乎纯白、无背景透色（`search-redesign-compact-menu-2026-12-23.png`）；同一条 adb shell 内 `input motionevent DOWN → sleep → screencap → CANCEL` 抓取按压态：中间“添加到喜爱的歌曲”行（红心 `colors.favorite`）与底部“添加到歌单”行均为内缩圆角胶囊高亮、无矩形直角与底角粉色渗色，CANCEL 后菜单保持展开（`search-redesign-compact-menu-pressed-2026-12-23.png`）；再点“下一首播放”菜单收起并出现“已加入下一首播放”提示（既有播放/验证链路不变）。
  - 弹层玻璃初版与登录文案（`750388d8…`）：游客态进入搜索“Taylor”，点最佳匹配玻璃播放圆盘后弹出玻璃卡弹窗，可见标题“需要登录”、正文“请先登录酷狗账号，再试一次播放。”、主胶囊“去登录”、次胶囊“稍后再说”；初版卡片/按钮偏透，主页登录卡与彩色封面透到按钮文字后（用户反馈“会不会影响到内容显示了”触发调浓）。点“去登录”后打开扫码登录弹窗，同样为玻璃卡，内部二维码白底留白正常可扫（未保存截图、未回显二维码内容）。
  - 浓玻璃/去图标终版（`bc2f7784…`，2026-12-23 追加）：同一路径游客态点最佳匹配播放圆盘，`docs/screenshots/login-required-dialog-glass-2026-12-23.png` 已用新截图覆盖：卡片为高不透明暖白浓玻璃、仅边缘保留轻微折射，正文“请先登录酷狗账号，再试一次播放。”深色清晰；主胶囊“去登录”为浓 accent 底+白字、次胶囊“稍后再说”为浓白底+深字，两枚按钮不再透出底图；顶部感叹号圆形图标已删除，标题“需要登录”为首行。未测：深色主题、关玻璃 `glass_blur`/静态回退、按下弹簧逐帧、真机。
  - 中性按钮去描边终版（`7ab5b4d9…`，2026-12-24 追加）：用户截图指出“稍后再说”外圈灰色描边突兀；先调淡中性 rim 仍见灰线，最终对 `AppleDialogActionTone.Neutral` 不画 `border`（彩色按钮仍保留同色系亮边）。模拟器同路径实测并再次覆盖 `docs/screenshots/login-required-dialog-glass-2026-12-23.png`：次胶囊“稍后再说”轮廓仅由白色高光与柔和投影形成，无生硬描边，深字清晰；主胶囊“去登录”蓝底白字不变，顶部无图标。边界同前：仅浅色模拟器验证，深色/静态回退/按压逐帧/真机未测。
- 踩坑记录：预取循环最初无节拍连续请求 `/v2/search/song`，在部分页触发 `Search (song) rejected by upstream`；加入 350ms 节拍与退避重试、失败保留已取页后同一 “Taylor” 480 首队列可完整准备并开始播放。

## 4. 边界与后续

- 详情内存缓存与搜索滚动/分类记忆均为**进程内**（缓存 LRU 12、滚动 LRU 24），杀进程/系统回收后不保留；首次进入某艺人/专辑详情仍需真实请求上游，歌曲列表首次请求返回前仍如实显示“正在加载曲目…”。首帧真图依赖路由 URL 的 400/150 图已在 Coil 内存中：若用户在搜索行缩略图/202dp 预热完成前就点击，或入口路由 URL 为空只能回退详情接口 URL，仍会短暂显示渐变占位；未测弱网/慢速上游/清缓存后的首屏表现。搜索分类/滚动恢复只在模拟器浅色暖色主题验证（艺人 tab 场景、从详情返回与分类切换），未逐项覆盖专辑/歌曲 tab、深色、静态回退、真机。
- “播放全部”玻璃胶囊（定宽文案+位内进度环、单一玻璃白亮边）仅在浅色暖色模拟器截图核验；按压弹簧缩放、深色配色、静态回退（无玻璃高光时的淡 accent 底）观感未逐帧/真机核验；进度环在准备中的逐帧动画未录屏复核。
- 本轮只验证模拟器，未测真机/低端机/平板/深色主题/弱网长列表；`播放全部` 预取 16 页耗时约 10 秒（受节拍与上游响应时间影响），期间区头显示准备中，用户可切换/清空搜索取消。视觉细化中的玻璃圆盘与按压胶囊仅在浅色暖色主题下以静态截图核验，按压缩放弹簧/玻璃折射与暗色配色未做逐帧或真机核验。
- 紧凑菜单动效在模拟器 60fps 录屏中复核过开合过程；命中门控、快速连点反转、`motionEnabled = false` 静态路径与低性能设备的帧率未做真机/低端实测。
- 搜索分页仍遵循上游接口；预取上限 50 页（1500 首），若上游总数超过该上限会如实提示已载入数量，不伪造全量。
- 结果页沿用现有 `AppleSongRow` 与封面缓存，不缓存签名 URL、不改变登录/权益/播放链路；游客播放仍按既有逻辑要求登录/验证。
- 可选后续：将“播放全部”预取改为可取消的后台继续加载策略，或在弱网下进一步调低节拍并观测失败率。
