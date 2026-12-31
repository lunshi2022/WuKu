# 刷新交互调研与改版（2026-12-20）

> 触发：用户指出「每个页面刷新按钮太突兀」，要求参考官方酷狗与参考项目重看刷新设计。
> 结论先行：**刷新不是一级导航动作。** 常驻页头的刷新图标全部撤下；已有真实内容可刷新的页面改为列表顶部**下拉手势**，刷新期间保留旧内容，只在顶栏下方出现三根很轻的墨色音柱；首载、空态、错误态不显示下拉指示，错误沿用页面内「重试」；扫码登录的二维码刷新仍属于内容本身，保留。

## 1. 改前的问题

- 主页、新发现、我的、官方累计听歌榜、收藏歌单详情五处页头都在 48dp 触控位里放 `Icons.Rounded.Refresh`；有的旁边又出现设置齿轮，页头动作拥挤。
- 刷新是低频维护动作，却与页面标题、设置等长期入口同等显眼；用户滚动浏览时它一直在右上角抢占注意力，深色 Fluid 背景上的白色裸图标尤其突兀。
- 新发现原 `refreshBrowse()` 先把 `browse = null` 再加载，刷新时整张榜单单被清空成加载态；收藏歌单刷新同样先清空曲目。视觉上就是「点刷新 → 页面闪空 → 重新长出来」。

## 2. 官方与参考项目如何做

### 2.1 官方酷狗音乐 Android 22.0.0（静态核对，2026-12-20）

样本来自共用测试设备上已安装的官方包（`versionName=22.0.0`，`versionCode=22009`），仅拉入 `tmp/research/official-kugou-22.0.0/` 做只读解包扫描，不登录、不改官方 App 状态、不复制素材。

| 维度 | 观察到的事实 |
|---|---|
| 下拉动画资产 | `assets/svgfile/kg11_pull_to_refresh.json` 为 Lottie JSON：画布 360×180、60fps、0–130 帧，顶层图层名「动画蓝」，是同包唯一带 `pull_to_refresh` 的 Lottie 资产 |
| 下拉组件 | 32 个 dex 中检索到 `PullToRefresh` 1128、`RefreshLayout` 140、`SwipeRefresh` 61、`SmartRefresh` 65、`PtrFrameLayout` 38、`OnRefreshListener` 155、`setPtrHandler` 3、`autoRefresh` 15 等引用；含 `androidx.swiperefreshlayout` 依赖版本标记 |
| 下拉状态文案 | dex 与 `resources.arsc` 里存在「下拉刷新」「下拉可以刷新」「松开刷新」「松开即可刷新」「释放刷新」「正在刷新」「刷新中」「刷新成功」「刷新失败」「已经是最新」「上拉加载更多」等字符串 |
| 资源 | `assets/images/ic_refresh.png`、`assets/common/kg_sound_flow_ic_refresh.png` 仍在包内，**推不出**它们被哪个页面使用，不能据包内存在图标就断言官方每页都有刷新按钮 |

**证据边界**：官方 App 在测试设备上停留在登录页，本轮没有登录官方账号、没有拿到官方各主页面逐屏实拍或手势录屏；因此本文只把「官方内置成套下拉刷新/下拉动画与状态文案」作为实据，不宣称逐个核过官方主页/榜单的顶栏结构。对官方吸收的是方向：**主要刷新入口是列表下拉，动画/提示是随手势短暂出现的专属指示，而不是常驻按钮。**

### 2.2 时音（bamboostrip/shiyin-music，Flutter，只读源码）

- 移动端：三个主页 tab 各自 `RefreshIndicator`/等价下拉，列表始终可滚到顶；主页顶部下拉时由下拉手势**顶出空白并渐现均衡器**，触发刷新后指示器吸附为 26px 高继续律动，结束后收回。
- 参数与在途保护：`home_page.dart:164-167` 触发阈值 60px、最大下拉 90px、刷新保持高 26px；`:565-607` 有每 tab 的 `_pullBusy`，在途时再下拉不重复发请求；`:1724-1758` 说明推荐页「下拉指示器 = 刷新均衡器」，排行页由子页自身指示器接管，避免两个指示器叠出 52px。
- 分形态：`:1635-1640` 桌面端无下拉惯例，才把刷新放到页头按钮；车机端不要小圆圈，改为顶栏点击当前 tab；移动端才是下拉为主。
- 其它列表：`recommended_playlists_page.dart:200`、`top_songs_page.dart:188` 同样使用 `RefreshIndicator(onRefresh: _loadInitial)`。
- **对我们最有用**：移动产品把刷新放在手势里；刷新状态本来就可以是音乐化的轻量律动（但不照搬其组件/代码，用无酷自己的三根短墨柱重画）；必须有在途保护且刷新后收回。

### 2.3 Samoyed Music（Compose 同栈，只读源码）

- 新发现/公开榜单进入时自动载入：`feature/discover/LitePublicRankingScreen.kt:124` 的 `LaunchedEffect(owner) { owner.ensureLoaded() }`；状态 owner 的 `ensureLoaded/retry/loadInitial`（`LitePublicRankStateOwner.kt:50-55` 等）负责首次加载与失败重试；页面只在错误/状态行给「重试」，没有常驻页头刷新图标。
- 资料库的歌单刷新不是页头常驻图标：`feature/library/LibraryScreen.kt:328,366-372` 把「刷新」放进账号歌单分组的局部动作（`PlaylistAction("刷新", MyGraphic.Refresh, onRefreshPlaylists)`，手机紧凑态只显示图标），即**只在具体歌单上下文内、需要时出现**；全仓检索 `MyGraphic.Refresh` 只在歌单动作与本地下载页出现，没有一级页头刷新按钮。
- 云盘删除状态不明/失败时才有显式 `OutlinedButton("刷新")`（`feature/cloud/CloudScreens.kt:1713-1734`）。同类还有登录二维码页的「刷新二维码」（`feature/account/login/ProductionLoginScreen.kt:581`）。
- **对我们最有用**：主内容自动进页加载 + 错误内联重试；刷新是局部、上下文相关的动作，不是每个页面都长一样的常驻 chrome。

### 2.4 moeTune 等其余参考（只读源码抽样）

- `3884634611-cloud/moetune` 的 `lib/pages/login_page.dart:493` 只有「刷新二维码」；抽样页面未见常驻页面刷新按钮。
- VibeMusic 是桌面 Avalonia，`CloudViewModel.RefreshCommand` 属于云盘页命令；形态不同，不直接套到 Android 一级页头。

## 3. 无酷新的刷新规则

1. **页头不设刷新动作位**：一级页与二级页的 `CtTabPageHeader` / `CtSubPageHeader` 默认只有标题与返回；资料库唯一保留设置齿轮这一全局入口。不再用刷新图标填右侧空位。
2. **页面有真实内容才可下拉**：`CtPullRefreshBox` 包裹可滚动内容；首载、无数据错误、未登录本机档案不启用下拉（`enabled=false`），首载仍是安静的内联进度，错误仍有「重试」。空列表绝不靠下拉制造假内容。
3. **刷新期间旧内容留在原位**：
   - 主页沿用既有语义：`refreshDaily()` 保留日推与热门好歌精选，重新取日推与真实推荐批次，失败用瞬时提示说明，旧内容不消失。
   - 新发现：`loadBrowse(force=true)`；刷新不再清空 `browse`，旧榜单单保留；成功后替换并回到真实最新结果；失败保留旧榜单单并提示「排行榜刷新失败：…」；没有旧数据时仍走整块错误态 + 重试。
   - 收藏歌单：新增 `refreshCollectedPlaylist()`，保留已显示曲目重读同一 `listId`；旧响应不会覆盖新歌单；失败保留旧曲目并提示；首次打开仍走初次加载态。
   - 我的：自动进页刷新（官方档案 + 账号资料库）不弹手势指示；只有用户下拉才置本地 `pulledRefresh`，等 `officialLoading` 与 `syncLoading` 都结束再收指示。
   - 官方累计听歌榜：下拉调用既有 `refreshOfficialListening()`，数据与错误口径不改；与「我的」相同用本地 `pulledRefresh` 门控，进页时可能仍在跑的自动刷新不会凭空弹出指示；首屏无数据时仍只显示内联错误 + 重试。
4. **指示器只是手势反馈，不是新按钮**：不占布局命中、无容器底、无阴影、无强调色大色块；三根圆头墨柱（`colors.textPrimary`）从固定页头下方随下拉出现，刷新中律动，结束收回。静止时零像素可见。
5. **内容随手下移让位**：Material3 `PullToRefreshBox` 的默认指示是浮在内容上方；本轮在它内部把手势内容层一同下移，让三根柱有独立的过渡区，避免压在首张卡片或问候语上。
6. **保留的显式刷新/重试**：错误/空态里的「重试」、详情分页失败的 `RetryPill`、扫码二维码的「重新生成二维码/刷新二维码」；它们是内容或恢复动作，不在页头 chrome。

## 4. 落地映射

| 文件 | 改动 |
|---|---|
| `android/app/.../apple/CtPullRefresh.kt`（新增） | `CtPullRefreshBox(isRefreshing,onRefresh,modifier,enabled,indicatorTopInset,content)`；`ctTabPullIndicatorTopInset()`；私有 `CtPullRefreshIndicator` + `CtRefreshEqualizer` + `CtEqualizerBars`。使用 Material3 1.5.0-alpha22 的 `PullToRefreshBox`（`enabled`/`threshold` 新版重载，经 `javap` 核对签名）。`onRefresh` 在 `enabled && !isRefreshing` 时才转发，挡在途重复。 |
| `HomeScreen.kt` | 删 `actions` 刷新块与 `Refresh` 导入；`CtBlurredTabHost` 内容外包 `CtPullRefreshBox(isRefreshing=state.dailyRefreshing, enabled=daily!=null && !dailyLoading && !dailyRefreshing, indicatorTopInset=ctTabPullIndicatorTopInset())`；首载/错误 LazyColumn 原样保留。 |
| `BrowseScreen.kt` | 删 `actions` 刷新块与 `Refresh`/`CircularProgressIndicator` 导入；保留 `data` 局部量；`CtPullRefreshBox(isRefreshing=browseLoading && data!=null && charts.isNotEmpty(), enabled=!browseLoading && 有榜单, onRefresh=vm::refreshBrowse, indicatorTopInset=...)` 包住原 `when` 各分支。 |
| `AppleViewModel.kt` | `loadBrowse(silent, force=false)`；`force` 跳过「已有数据早退」；失败区分保留旧数据（刷新失败提示）与首载失败。`refreshBrowse()` 改 `loadBrowse(silent=false, force=true)`，不再清空 `browse`。`openCollectedPlaylist` 抽 `loadCollectedPlaylist(playlist, keepStaleOnError)`；新增 `refreshCollectedPlaylist()`，保留曲目、校验 `listId`、失败保留旧数据并 `showEvent`。 |
| `PersonalCenter.kt` | 三处 `CtIconAction(Icons.Rounded.Refresh…)` 与 `Refresh` 导入删除。`PersonalCenterMain` 用本地 `pulledRefresh` + `LaunchedEffect(archiveBusy)` 控制指示，只在用户下拉时显示，`archiveBusy = authenticated && (officialLoading || syncLoading)`。`OfficialRankingView` 同样用本地 `pulledRefresh` 门控（`isRefreshing=pulledRefresh && officialLoading`），`LazyColumn` 外包 `CtPullRefreshBox`。`CollectedPlaylistView` 包 `CtPullRefreshBox(isRefreshing=loading&&songs非空, enabled=songs非空&&!loading)`，加载态 item 只在曲目为空时显示。 |

### 4.1 指示器参数

- 指示槽：44×22dp，位于页头底部下方（一级页取 `statusBars.top + 56dp`，二级页为 0 即固定返回栏正下方），再留 8dp 上边距。
- 图案：22×16dp Canvas，三条圆头竖柱，间距约 16% 宽；非刷新/系统动画关闭时显示静止剪影（约 46%/90%/64%）；刷新中三条以 360/460/410ms 往返、幅值 34%–94% 的音乐律动。
- 出现：读 `PullToRefreshState.distanceFraction`（在 `graphicsLayer` 中延迟读取，拖动不重组列表）；下拉比例同时驱动透明度、0.72→1 缩放与 24dp 上移入场；`isRefreshing=true` 时直接满存在。
- 让位：内容层 `graphicsLayer.translationY = presence × 38dp`；刷新中停在 38dp，结束后随状态收回。无额外点击目标，不改变无障碍节点。
- 颜色：`colors.textPrimary`（浅色暖墨、深色暖白），与现行动态底色主题同源，不引入新色值或图标资产。

## 5. 验证

- `:app:compileDebugKotlin` 成功（17:43、17:54 两次；第二次含内容随动）。最终 `gradle testDebugUnitTest assembleDebug --console=plain`（`android/` 根）`BUILD SUCCESSFUL in 13s`（18:05:05）：本轮重跑 `:app` **15 套件 / 74 项**、`:core:data` **7 套件 / 40 项**，`:core:designsystem` **1 套件 / 3 项**（本轮任务结果为 UP-TO-DATE，沿用同日通过结果），合计 **23 套件 / 117 项，0 failures / 0 errors / 0 skipped**。期间并行会话的页头材质单测曾因 alpha 取整（0.55 vs 0.549）失败一次，由其修正后本轮全绿，与本轮刷新改动无关。
- 最终构建产物 `android/app/build/outputs/apk/debug/app-debug.apk` → 已复制 `dist/wuku-debug.apk`：**79,384,184 bytes**（APK 写入时间 18:04:58），SHA-256 **`FB688EBAC905153AEB5EF87C4D09FE56A195C385EA46FA242EF1878C8FB54A6C`**，源与交付哈希一致；项目 `AGENTS.md` 已由并行会话同步为该构建号。
- 共用设备 `emulator-5554`（Android 15 / 1440×3200 / 522dpi；adb 序列名是 emulator-5554，但 `ro.kernel.qemu` 为空、机型 23116PN5BC，本文只称测试设备）覆盖安装并冷启：
  - 冷启落资料库：页头仅有设置齿轮，UI 树 `刷新每日推荐/刷新排行榜/刷新档案/刷新官方榜单/刷新歌单` 全为 0。
  - 首页实拍无右上刷新图标（只有「主页」标题、问候、双卡）；`tmp/ui/refresh-audit/home-before-pull.png`。
  - 我的页旧构建：`tmp/ui/refresh-audit/e5554-now.png/xml`，标题行无刷新图标，`刷新`/`设置` 文本匹配 0。
  - 新构建（含 38dp 随动）：在我的页做下拉 → 松手，实拍 `tmp/ui/refresh-audit/home-drag.png`（拖动/刷新中，文件名沿用）与 `home-after.png`；可见三根短墨柱居中于标题下方与身份卡之间，身份卡随手下移留出空隙；官方统计服务器时间在刷新前为 `17:48:34`，刷新后为 `17:55:15`，页面未清空、身份卡与官方榜数据仍在，随后恢复原位。之后 App 进程与界面在共用设备上被其它并行验证切走，本轮未把该现象算作 App 故障。
- 证据边界：**逐页手势**只完成「我的」一页的实拍核对；主页/新发现/官方榜单/收藏歌单已接入同一 `CtPullRefreshBox` 并通过编译与代码审阅，未逐页录屏；未在真机、弱网失败分支、大字号或系统动效关闭下专门实拍。`tmp/` 下截图仅内部证据，可能含真实账号昵称/头像/官方数据，不复制进 docs/dist。

## 6. 后续（本轮不做）

- 若以后觉得「我的」自动进入刷新与手动刷新的状态显示还可更简，可把账号同步状态统一成一条安静的状态脚注，不恢复页头图标。
- 资料库与搜索保持各自的自然更新方式：资料库随登录/进入我的同步与本地归档事件更新，搜索由输入/提交触发；本轮没有给它们增加新的手动刷新入口。
- 不把音柱复用作播放状态图标；播放中的律动仍由既有 `PlayingBars` 承担。
