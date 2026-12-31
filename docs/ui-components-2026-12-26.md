# UI 组件升级实施记录（2026-12-26，P0–P3）

依据 `docs/ui-ceiling-plan-2026-12-26.md`；只借鉴 mochi-compose 的行为规格与组件分工，未依赖其 AAR、未复制其 glass shader。新增设计系统依赖仅 `io.github.kyant0:capsule:2.1.3`（Apache-2.0，用于 G2 连续圆角）。

## 1. 设计令牌与设计系统（`:core:designsystem`）

| 文件 | 内容 |
| --- | --- |
| `CtShapes.kt` | `CtShapes` 圆角阶梯（small 8 → huge 32、capsule、`rounded/topRounded/concentric/innerRadius`），通过 capsule 提供连续拐角 |
| `CtMotion.kt` | `CtMotionTier`（Page/Present/Pop/Control/Settle/QuickSettle/Bounce/PressDown/PressRelease）、`CtMotion.spec/stiffnessFor`、`shortContentSwap`、`LocalCtMotionEnabled` |
| `CtHaptics.kt` | `CtHapticProfile{IosLike,Rich,Off}`、`CtHaptics{tapOpen,longPress,tick,confirm}`、24ms `tick` 节流、`rememberCtHaptics` |
| `CtSwitch.kt` | `CtSwitch/CtSwitchColors`：拖拽/点按、拇指拉伸、轨道插值、触感、语义 |
| `CtContent.kt` | `CtBlurCrossfade`、`CtBlurText`、`CtRoomVisibility`、`CtCounterText`、`ctBounce`、`ctSymbolEffect`（Bounce/Wiggle/Pulse/Scale/Rotate/Breathe）、`LocalCtBlurEnabled` |
| `CtExpandableText.kt` | 多行展开/收起，尾部渐隐 + 行内按钮 |
| `CtAdaptive.kt` | `CtDefaults`（maxContentWidth 640dp、medium 600dp、expanded 840dp）、`CtWidthClass`、`ctWidthClass()` |

测试：`CtMotionTest`、`CtHapticsTest`、`CtAdaptiveTest`、`LiquidGlassPolicyTest`（`:core:designsystem` 4 套件 14 项）。

## 2. 应用组件（`:app`）

| 文件 | 内容与接入 |
| --- | --- |
| `AppleTheme.kt` | `AppleType` 统一居中行高（`LineHeightStyle(Center, Trim.None)`）、默认 `TextMotion.Static`、hero/largeTitle/number 用 Animated、新增 `numeric` |
| `CtComponents.kt` | `CtSegmented` v2：紧凑/标准高度、拖选、前后两块 `Animatable` 果冻拖尾、双字重、触感、减弱动态回退；已删 `CtSettingText/CtRadioRow`；检查 `CtSegmented`/`CtSwitch` 全部调用点 |
| `CtTabs.kt` | `CtTabRow` 下划线页签，Pager 联动 + 选中项自动滚动居中；设置页 6 分类已接入（取代旧 `SegmentedPillTabs`） |
| `CtSelect.kt` | `CtSelectionMark`（Radio/Check/Checkbox）、`CtSelectRow`、`CtMenuRow`、`CtSelectFrame`、`CtChip`；已接入音质/睡眠/队列模式/添加歌单/设置默认音质/外观模式；Aa 弹层分段改 compact `CtSegmented` |
| `CtSearch.kt` | `CtSearchField`：聚焦/取消玻璃按钮、清除缩放、忙碌 morph、占位淡入；搜索页接入本地候选、历史编辑模式 + `CtChip`、热搜分组 `CtChip`、结果页签 v2 |
| `CtToast.kt` | `CtToastHost` 顶部胶囊、撤销倒计时进度环、按住暂停、上滑关闭、点击执行；替换旧底部 `eventMessage` |
| `CtIconSet.kt` | 自建 `CtLucide` 图形子集（Lucide ISC，见 `THIRD_PARTY_NOTICES.md`）与 `CtHeartIcon` 空/实心 + bounce；接入播放页传输/播放器/音量/页签/定时/队列模式、收藏心、详情/每日歌曲、播放队列模式 |
| `CtPullRefresh.kt` | 自研 `NestedScrollConnection` 下拉刷新：96dp 触发、56dp 刷新驻留、16dp 重新待命，保留三柱均衡器 |
| `CtLoadMore.kt` | `CtLoadMoreFooter` 统一加载更多（延迟显示、最短停留、失败重试、无更多）；接入搜索/详情/评论 |
| `CtSwipeRow.kt` | 左滑胶囊移除，半滑回弹/停靠、全滑触发、触感、无障碍自定义操作；接入**本机歌单**详情曲目（云歌单仍由菜单走真实上游移除 + 失败不改本地状态） |
| `CtDialogs.kt` | `AppleDialog` v2：可滚动、IME 避让、最高 88% 高度、`CtShapes` 圆角；`LibraryDialogHost` 校验抖动/字数计数/错误文案；`AppleSheet` 顶部把手拖拽关闭 |
| `GlassButtons.kt` | 新增 `MIN_TOUCH_TARGET = 44.dp`；`GlassCircleButton` 小于 44dp 时外包 44dp 点击区并共享按压交互；`RetryPill`、SectionHeader 操作、空态按钮、`ActionPill`、恢复默认等高度提到 44dp |
| `SettingsScreen.kt` | M3 `Switch` → `CtSwitch`；页签 → `CtTabRow`；音质/外观/默认音质 → `CtSelectRow/CtSelectFrame`；开关副标题 `CtBlurText`；正文限宽 640dp |
| `PersonalCenter.kt` | 分段 → `CtSegmented`；官方/本机统计数值 → `CtCounterText`；正文限宽 640dp |
| `PlayerPanels.kt` / `PlayerScreenNext.kt` / `PlayerRules.kt` | 音质/睡眠行 → `CtSelectRow`；状态/描述 → `CtBlurText`；播放页图标 → `CtLucide/CtHeartIcon`；传输/播放/页签触感；音量行 44dp；定时激活 Pulse；队列模式按钮 44dp + bounce + blur |
| `DetailScreen.kt` | 简介 → `CtExpandableText`；合集心形 → `CtLucide`；分页 → `CtLoadMoreFooter`；本机歌单曲目接入 `CtSwipeRow` |
| `AppleRoot.kt` | 顶级页面正文居中限宽 640dp（≥600dp 宽屏）；提供 `LocalCtMotionEnabled`（系统动画缩放）与 `LocalCtBlurEnabled`（`glass_blur`） |
| ViewModel / `AppleModels.kt` | `AppleToast`、`AppleUiState.toast`、`showToast/showUndoToast/pauseToast/resumeToast/dismissToast/performToastAction`；真实撤销：收藏（调用 `toggleFavorite`，登录态清 pending）、歌单移除（本机恢复原索引；云歌单重新加入上游）；发歌单等仍按真实事件提示 |

## 3. 44dp 热区与减弱动态

- 统一常量 `MIN_TOUCH_TARGET = 44.dp`；修复 `RetryPill`、搜索清除/取消（玻璃按钮 44dp）、详情展开、队列模式按钮、播放页音量/紧凑页签、SectionHeader 操作、空态按钮、个人中心 `ActionPill`、恢复默认。
- `CtSegmented/CtSwitch/CtSelectRow/CtMenuRow/CtSearchField/CtToastHost/CtSwipeRow/CtLoadMoreFooter` 均以 44dp 为最小点按高度；仅图标按钮提供 contentDescription 或语义替代。
- 减弱动态：`LocalCtMotionEnabled` 关闭弹簧/Blur；`CtMotion` 在关闭时直接落到终态；自研下拉刷新、toast、SwipeRow、sheet 拖拽均按系统动画缩放决定是否动画，仍保留状态可见性。

## 4. 本轮明确未做 / 未验证

- **未做**：自定义 Lint 规则模块（跨模块门槛高，本轮仅靠代码审查与单测）；Roborazzi/截图基准入库（未接截图框架）；`CtDrawIcon`、`CtProgressiveImage`、`CtMorphIcon` 通用 morph 仅对心形/Lucide 关键图标做了 bounce/模糊，未做全图标按路径 morph；`CtScrollIndicator`、拖拽排序均未做；Material Icons Extended 未移除（仅局部替换为 Lucide 子集，APK 未减包）。
- **未逐项完成**：列表中列出的长按上下文菜单（复用现有 `openSongMenu`，未添长按）；小程序/网页等无关能力按红线未做。
- **未验证**：真机、平板/横屏真机、低端性能/帧率、TalkBack 实机、触感强度手感；仅完成编译、JVM 单测与模拟器安装启动查看主页截图（模拟器有多个虚拟屏，截图为应用所在 display）。宽屏 640dp 限宽仅在代码层实现，未在平板模拟器逐页走查。
- **既有脏工作树**：本次会话之前已有大量已修改文件，未回退；本轮只增量修改组件与页面。

## 5. 验证证据

- `gradle testDebugUnitTest assembleDebug --console=plain`：`BUILD SUCCESSFUL`。
- 测试统计：`:app` 29 套件 151 项、`:core:data` 11 套件 76 项、`:core:designsystem` 4 套件 14 项，共 **44 套件 241 项，0 失败**。
- 模拟器：`emulator-5554` 在线，`adb install -r` 成功，`am start` 冷启动 1714ms；logcat 无 `FATAL EXCEPTION`；主页截图显示暖色 Fluid + 玻璃 Dock/迷你条正常。
- 产物：`dist/wuku-debug.apk` 94,069,594 bytes，SHA-256 `54c4d72e209fbc1ea4f22e6261ef5f3113c6501331772eaa8f0f7bdfa01a0f24`（P0–P3 首轮；后续复核见 §6）。
- 证据层级：编译 + JVM 单测 + 模拟器启动；**不等于**真机、线上账号写操作、触感/视觉细节逐页验收。

## 6. 2026-12-27 跟进：对照 Mochi 源码重校动效

起因：用户截图指出「搜索框聚焦无动效」「设置页签下划线位置不对且无动效」，并要求重新吃透 Mochi、全量复核现有组件。复核方式：逐行阅读 `mochi-compose` 的 `MochiSegmentedControl.kt`/`TabBarState.kt`/`MochiSwitch.kt`/`MochiToast.kt`/`MochiSearchBar` 等源码与其组件文档，只吸收交互/动效规格，用 Kotlin 独立重写，未复制源码或资源。

### 6.1 改动

| 文件 | 改动 |
| --- | --- |
| `CtTabs.kt` | 重写：下划线按实际文本测量边界定位（修复原等宽格导致的左偏），单帧循环 follow spring 驱动下划线/选中胶囊，选中项自动滚动居中，两层文本交叉淡化，切换 tick 触感；减弱动态直接落终态 |
| `CtSearch.kt` | 重写：聚焦/失焦动画展开收起「取消」并同步裁剪布局，清除圆盘缩放弹出，占位符淡入淡出，边框色动画，按压缩放，搜索图标原地切换加载环；取消可收回输入 |
| `CtComponents.kt`（`CtSegmented`） | 重写：单帧循环 follow spring（胶囊跟手 + 拖尾滞后 0.55，松手 0.42/0.72），按压缩放 1.14 并伴随纵向变薄，越界橡皮筋，未选中项按压缩暗 0.55，双层文本交叉淡化，按住拖动按格 tick 松手吸附最近项，tab 合拢处收窄；语义 `selectableGroup` + `Role.RadioButton`/`selected`/`onClick` |
| `CtSwitch.kt` | 重写：单帧循环 follow spring（拖动 0.12/1.0，松手 0.36/0.70；按压 0.22/0.38/0.62），拇指果冻拉伸与纵横比补偿，轨道按位置插值着色，拖动过中点 tick、松手按所在侧确认，48dp 扩展释放热区，RTL 镜像；对外参数不变 |
| `CtToast.kt` | 进入/退出动画按系统动画缩放开关（关闭时瞬切且不滑动）；上滑关闭阈值 24dp；按住暂停倒计时，松手后剩余环至少再走 800ms；位移 <10dp 且 <450ms 视为点击（撤销/关闭）；同 id 原地模糊交叉淡化替换 |
| `CtSwipeRow.kt` | 拖动改用同步 `dragX` 状态避免与 `offset` 协程竞争；过半 tick 停靠/回弹，全滑触发确认触感并滑出后 `onAction`；移除中禁用点击和二次拖动 |

### 6.2 验证与证据层级

- `gradle testDebugUnitTest assembleDebug --console=plain`：`BUILD SUCCESSFUL`，44 套件 241 项全过（0 失败/0 跳过）。
- 产物：`dist/wuku-debug.apk` 94,069,594 bytes，SHA-256 `fef6fd522aa3e522775c73282ab69a4698841af054e96d2714622619cb3bf7f9`；`adb install -r` 到在线 `emulator-5554` 并冷启动。
- 模拟器（MuMu display 4，1440×3200，522dpi≈3.26 px/dp，系统动画缩放 0.5）录屏/截图人工逐帧查看：
  - 设置页签：下划线居中位于「播放」下方，切换页签时移动/淡换正常。
  - 搜索框：聚焦展开「取消」、蓝色描边渐入、占位淡出；清除圆盘出现/点击清除；失焦/取消收起恢复。
  - `CtSegmented`：点按与拖动时胶囊跟随、拖尾滞后、按压缩放变薄可见，松手吸附。
  - `CtSwitch`：点按滑动 + 轨道连续着色；拖动时拇指变宽变厚、轨道过渡色可见；过中点松手留在新侧。
  - `CtToast`：进入滑入淡入；同 id 新提示在原位模糊交叉淡化替换；点击关闭淡出；上滑约 40dp/250ms 立即关闭。测试后设置开关已恢复原状（同时播放关、常亮关、淡入淡出开、音质角标开），未触碰收藏/歌单写操作。
  - 测试备注：首轮上滑「未生效」为测试坐标误差——本模拟器 display 4 实际密度 522dpi（1dp≈3.26px），当时位移仅约 20dp < 24dp 阈值；按 130px≈40dp 重测通过，非代码缺陷。
- **未验证**：撤销 Toast 的倒计时进度环、按住暂停与松手 ≥800ms 剩余时间（需真实写操作，未在登录账号上触发收藏/歌单移除撤销）；系统动画缩放=0 的减弱动态回退未实测；`CtSwipeRow` 在本机登录态模拟器不可达（库内 40 个歌单均为云同步 `remoteListId != null`，本机歌单仅未登录或退出登录可建），仅编译通过 + 代码审查；真机、低端机帧率/耗电、触感手感未测；录屏采样约 10–20fps，只能证明关键帧行为而非 60fps 流畅度。

## 7. 2026-12-27 第二轮：对照 Mochi 源码与实机演示的组件库化

起因：用户在模拟器安装了 Mochi 演示应用并要求逐项对比源码与效果、形成组件库记忆文档；中途指出「现在我们的效果和原有的 Mochi 差太远了」。本轮新增与改写：

- `:core:designsystem` 新增 `CtGlow.kt`（按压光斑：12 色标径向渐变 + `BlendMode.Plus`、跟随弹簧 0.32/0.78、按住才跑帧）、`CtElastic.kt`（`ctRubberBand`、`ctSpringStep` 240Hz、果冻 `ctJellyStretch/ctJellyCrossScale`、`ctPressDeform`）；`CtContent.kt` 的 `CtBlurCrossfade` 改为 Mochi 曲线（0.48/0.28、隐藏 scale 0.86、blur 7dp·(1−p^1.6)）；`CtSwitch.kt` 加光斑并接入。
- `:app`：`GlassButtons.kt`、`CtSelect.kt`（行/菜单/Frame/Chip）、`CtTabs.kt`、`CtComponents.kt`（`CtSegmented`）接光斑与按压高亮/形变；`CtToast.kt` 入场 Pop(0.36,0.78) 上滑/缩放、退场 Settle(0.28,1.0) 上滑/淡出、玻璃表面 + 光斑；`CtDialogs.kt` 圆角 36dp、宽 360dp 封顶、32dp 边距、遮罩 0.46/0.28、1.12→1 / 1→0.94 弹簧 + 按钮光斑；`SettingsScreen.kt` 开关改白拇指（深色 #F2E9E2 未开态）并传深色光斑。
- 逐项规格/差距/路线图与实拍证据见 **`docs/wuku-component-library-2026-12-27.md`**。
- 最终产物：`dist/wuku-debug.apk` 94,069,594 bytes，SHA-256 `76f7fd19af0ca2df37990786d0dba29e6c6deb37978f0d27b6e5db7f1fcaeeea`；44 套件 241 项 0 失败；模拟器新包实拍白拇指开关、36dp/360dp 对话框、按钮按压缩放光斑与顶部 Toast；未验证项（撤销环 Toast、按钮/行光斑逐项、`ctPressDeform` 接入、真机）见新文档 §6。

## 8. 2026-12-27 第三轮：直接引入 Mochi 依赖，废止歌曲菜单三套实现

起因：用户截图指出同一个歌曲「⋯」菜单在每日推荐详情（带标题/取消的底 Sheet）、歌单详情（深色小窗）、播放页（白底 popover）三种样式，且展开/收起与 Mochi 不同。源码确认是 `SongActionSheet` + `SongActionMorphHost(matchMeloxButton)` + `MeloXMoreButton` 三条路径各写各的。

- 新增依赖：`io.github.feice11:mochi-compose:0.7.0`（Maven Central，Apache-2.0）、`kotlinx-collections-immutable:0.5.2`；设置「关于→开源组件」已加署名。
- 新增 `apple/MochiBridge.kt`（`rememberMochiColorScheme` 暖色→`MochiColorScheme`、`MochiToastBridge`、`MochiSegmented`、`CtMochiTabRow`）；`AppleTheme.kt` 根包 `MochiTheme`（`glassBlur` 开→`mochiGlassMaterials`，关→`MochiMaterials`）。
- 新增 `apple/SongMenu.kt` 唯一歌曲菜单 `SongMenuButton`（`MochiIconDropdown`，4 项 + 歌单来源时第 5 项红色「从这张歌单中移除」），接入每日推荐/榜单/歌单/搜索/我的/播放页/歌词紧凑头；删除 `Overlays.kt` 旧 `SongActionContent/SongActionSheet/SongMenuHolder/SongActionMorphHost`。
- 迁移：`MochiSegmented`（资料库、搜索、外观、我的、设置、歌词 Aa）；`MochiSwitch`（设置开关）；`MochiTabRow`（设置六页签）；`MochiToastHost`（全局 Toast，含撤销）；`PersonalCenter.kt` 两个确认框合并为 `ConfirmDialog`（AppleDialog）。
- 详细根因、文件清单、截图证据与未验证项见 `docs/wuku-component-library-2026-12-27.md` §8。
- 产物：`dist/wuku-debug.apk` 105,684,155 bytes（+约 11.6 MB debug），SHA-256 `4e3997d1276788a887f702d77d52be70d335fd3aa6ff58e59440037b8f68cfea`；44 套件 241 项 0 失败；仅模拟器实拍，未新增单测。

## 9. 2026-12-27 第四/五轮：全部控件改走 Mochi

- 导航：底部玻璃 Dock 改 `MochiTabBar`（`MochiTabBarDefaults.behavior` gel/fuse/标签、`MochiTheme.materials.bar`、`rememberMochiBackdrop`/`mochiBackdropSource` 全页背景捕获），收起态保留无酷紧凑圆点/迷你条过渡；见 `LiquidChrome.kt` `LiquidDockCapsule`、`AppleRoot.kt`。
- 效果：根 `ProvideMochiOverscroll` 接管全部滚动过度；`CtPullRefresh.kt` 重写为 `rememberMochiOverscrollEffect`+`rememberMochiRefreshState`+`Modifier.mochiRefreshHold`+`MochiRefreshIndicator`（保留 `isRefreshing/onRefresh` 契约）。
- 滑杆：`CtCapsuleSlider` 适配 `MochiSlider`，播放页音量滑杆已接入（`PlayerPanels.kt`/`PlayerScreenNext.kt`）；进度轨因官方高潮标记/磁吸保留自写。
- 控件：`GlassButtons.kt` 基于 `MochiButton`（Tonal 底+accent 内容，修播放入口图标不可见）；`AppleDialog`→`MochiDialog`；`AppleSheet`→`MochiSheet`；`CtSearchField`→`MochiSearchBar`；`CtChip`→`MochiChip`；`CtSelectRow`→`MochiListRow`+`MochiRadioButton`/`MochiCheckbox`；`CtSwipeRow`→`MochiSwipeRow`；`AppleEmptyState`/`AppleLoadingState`/返回键→`MochiEmptyState`/`MochiActivityIndicator`/`MochiBackButton`；`RoundIconButton`→`MochiIconButton`。
- 仍自写：页头大标题（MochiTitleBar 居中+自带状态栏 padding 与现有左对齐透明轻页头冲突）、锚定 morph 浮层（队列/定时/音质/Aa）、高潮进度轨、Fluid 背景/封面/迷你条/业务卡片。
- 产物：`dist/wuku-debug.apk` 105,684,155 bytes，SHA-256 `56d4def714ee86bb427829cbd4b18c82ce751e660fefdaa23c18251bf1396979`；44 套件 241 项 0 失败；模拟器 displayId 17 实拍（`d5home_s.png`…`d5pull2_s.png`）；未验证项见 `docs/wuku-component-library-2026-12-27.md` §9.3。

## 10. 2026-12-27 第六轮：播放页深色 Mochi 作用域与图标/反馈统一

- **修复播放页白底白「⋯」**：`NowPlayingScreenNext` 现以深色 MeloX 封面取色生成 `LocalAppleColors` + `MochiTheme`（继承根 materials）包裹整页，解决根浅色主题与深色舞台错配导致 `MochiIconDropdown` 默认白底 + 白色图标不可见；`SongMenu.kt` 按钮色跟随 `iconTint ?: MochiTheme.colorScheme.onSurface`。
- **图标统一**：`CtHeartIcon` 改为 `MochiMorphIcon(Heart/HeartFilled)` + `Bounce(trigger = filled)`，播放页/歌词/歌曲菜单/已喜爱标记/我的官歌/详情空态全部复用它；菜单红心项同步替换。
- **播放页控件 Mochi 化**：圆形玻璃键/传输键/页键/音量键 → `MochiIconButton`（Glass/Text/Tonal 经 MochiButtonDefaults 配色）；播放/暂停 → `MochiIconButton` + `MochiMorphIcon(PlayFilled/PauseFilled)` + 缓冲 `MochiActivityIndicator`；静音键 `MochiBlurCrossfade(Volume2/VolumeX)` + Bounce；页键选中白盘 Tonal + `selected` 语义；定时键 `MochiSymbolEffect.Pulse`。
- **其余**：所有 `CircularProgressIndicator`/自绘加载环 → `MochiActivityIndicator`；`CtBlurText` → `MochiBlurText`；外观卡选中改 `MochiSelectionCheck`；`CtSelectFrame` → `MochiSelectFrame`；`CtSelectRow`/`CtMenuRow` → `MochiListRow` + radio/checkbox/selection check；主页/浏览/搜索发现/我的/详情加 `.mochiScrollIndicator(listState)`。
- **清理**：删除无引用 `CtTabs.kt`、`CtToast.kt`、`CtSegmented`、`CtSelectionMark`/`drawTick`。
- 仍自写：页头大标题、锚定 morph 浮层（队列/定时/音质/Aa，内部控件已 Mochi 化）、高潮标记进度轨、Fluid 背景/抓握条/跳动条/封面占位/迷你条/业务卡片/评论楼层、`CtIconAction` 等薄封装。
- 产物：`dist/wuku-debug.apk` 105,684,155 bytes，SHA-256 `63c454c6cf410814f0eff04ba8cc832504b399c859fab9c24516230948a1220b`；44 套件 241 项 0 失败；模拟器 displayId 18→19 实拍（`r6p3_s.png`、`r6menu_s.png`、`r6s1_s.png`…`r6s13_s.png`、`r6f1_s.png`、`r6f2_s.png`）；未验证项见 `docs/wuku-component-library-2026-12-27.md` §10.5。

## 11. 2026-12-27 第七轮：圆底统一、全量 Mochi 图标、内容变换与设置页签

- **红心与「⋯」圆底不一致**：浅色日推行红心走 `GlassCircleButton`=`MochiButton(Tonal)` 的 `secondaryContainer`（淡紫），`SongMenuButton` 的 `MochiIconDropdown` 默认 `iconMenuContainerColor()` 为纯白。`SongMenuButton` 新增 `buttonColor`（默认 `MochiButtonDefaults.colors(Tonal).container`）与 `iconTint`；播放页传 `buttonColor = MeloXWhite.copy(alpha = 0.13f)`，与红心同底材（红心 Glass 带高光描边，`⋯` 平底）。
- **图标全部走 mochi-icons**：新增 `io.github.feice11:mochi-icons:0.7.0`（Apache-2.0 / Lucide ISC），删除 `material-icons-extended:1.7.8`、`CtIcons.kt`、`CtLucide`。`CtIcon(name, …, style)`→`MochiLucideIcon`，`rememberCtIcon`→`rememberMochiLucideIcon`，`CtHeartIcon`→`MochiLucideIcon("heart", Filled/Outline)`+`MochiMorphIcon`。全应用控件图标参数由 `ImageVector` 改 `String`（详见 `docs/wuku-component-library-2026-12-27.md` §11.3）。`trash-2` 在 0.7.0 缺失改用 `trash`；`circle-alert`/`history`/`music` 走别名。署名见 `THIRD_PARTY_NOTICES.md` 与设置「关于→开源组件」。
- **内容变换**：顶层四栏与榜单分类 `AnimatedContent`→`MochiBlurCrossfade(Replace)`；歌词三行轮播→`MochiBlurCrossfade(Counter/Subtle)`；播放页音量面板→`MochiBlurVisibility(Appear)`；迷你条歌名/歌手与详情 hero 标题/副标题→`MochiBlurText`。
- **设置页签**：本地 `selectedTab`（`rememberSaveable`）点击即高亮，`LaunchedEffect(pagerState)` 内 `snapshotFlow { pagerState.settledPage }` 回写 + `vm.selectSettingsTab`。下划线为 0.7.0 `MochiTabRow` 每页签居中短线（`0.32f` 宽、`Settle` 弹簧），无连续滑动指示条（0.7.1 未发布）。
- **产物与证据**：`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `3cffd2bb10ce2df5c285f3b113b20f4b877145e366cb242da38722af6e556ac9`；44 套件 241 项 0 失败；仅模拟器 displayId 23（`local:4619826883185188630`）静态实拍：主页/设置播放/设置外观/每日推荐详情（浅色+深色）/播放页/桌面「⋯」菜单开合；浅色外观已还原深色；未录屏验证动效逐帧、搜索/评论/登录/浮层图标、红心 Filled、release、真机；无上游写。详细清单见 `docs/wuku-component-library-2026-12-27.md` §11.6。
