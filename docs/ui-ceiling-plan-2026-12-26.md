# 无酷 UI 上限提升方案（Mochi Compose 全面研究与落地蓝图）

> 日期：2026-12-26（Asia/Shanghai）。性质：调研 + 设计/工程方案，**尚未修改任何应用代码**。
>
> 研究样本：`feice11/mochi-compose` 仓库 `main`（克隆在 `tmp/research/refs/mochi-compose`，仅作草稿对照，不提交、不打包）。Maven Central 实际最新 Android 产物为 `io.github.feice11:mochi-compose-android:0.7.0`（AAR 8,659,587 bytes），仓库 README 已写 `0.7.1`。
>
> 证据边界：以下均为**静态文档/源码对比**；未在本项目构建或运行 Mochi，未做设备性能或观感验证。凡涉及“更好看/更顺滑”的判断，须在模拟器（及后续真机）逐项验收后再写入证据。
>
> 配套：[ui-design-standard.md](ui-design-standard.md)、[ui-motion-audit-2026-12-20.md](ui-motion-audit-2026-12-20.md)、[AGENTS.md](../AGENTS.md)。

---

## 0. 结论摘要

1. **Mochi 的真正价值不是“更多控件”，而是一套把“手感与一致性”做成系统的方法**：令牌分层（主题/字阶/形状/动效/材质）、统一交互物理（按压高光/形变/果冻/拖尾/触感/越界回弹）、成体系的内容变换与符号效果、以及围绕“选择/输入/反馈”的完整控件契约。
2. **我们不需要、也不应该替换现有视觉身份**：暖色 FluidBackdrop、玻璃 Dock/迷你播放器、播放页 valley morph 与逐词歌词、覆盖层锚点 morph、去重后的主页/榜单，是我们已经验证且用户认可的上限资产；Mochi 是通用 iOS/M3 风格库，不提供音乐场景能力。
3. **我们的上限瓶颈集中在“统一与反馈”**，不是页面数量：
   - 形状/动效/触感没有令牌，129 处 `RoundedCornerShape`、各处手写 `spring(...)`，仅 2 处触感调用；
   - 轻提示仍是一个无动画、无撤销、无队列的黑色底部胶囊（`eventMessage`）；
   - 分段、开关、选择行、菜单只做到“能点”，缺少拖选、果冻/拖尾、连续字重、触感、按压滑选、选中指示 morph；
   - 设置页仍混用 Material3 `Switch` 与 Material3 `PullToRefreshBox`；分段/分段标签有三份实现；
   - 内容变换与符号效果基本空白：收藏/音量/队列模式图标瞬切、数字跳变、状态文字硬切、对话框无滚动/键盘避让/校验抖动；
   - 搜索缺少聚焦形态变化、即时本地候选、可管理的历史芯片；
   - 无组件级截图测试/自定义 Lint，没有统一 44dp 热区与宽屏宽度分级。
4. **路线**：自研一套精简的 `:core:designsystem` 组件与令牌（借鉴 Mochi 的**规格与交互行为**，不复制其专有玻璃 shader 源码；不整包引入 8.7MB AAR），按“令牌 → 选择/输入/反馈 → 内容变换/符号 → 逐屏接入 → 验证/工程”五阶段推进。仅新增一个小依赖 `io.github.kyant0:capsule:2.1.3`（Apache-2.0，连续圆角）作为可选底座。

---

## 1. Mochi Compose 全景（研究后要“消化”的部分）

### 1.1 规模与工程

| 维度 | 事实 |
|---|---|
| 模块 | `mochi-compose`（核心）、`mochi-icons`（Lucide 1.86.0，2170 图标）、`mochi-ios`、`mochi-nothing`、`mochi-material3`、`mochi-navigation3`、`mochi-nav-typed`、`mochi-markdown`、`mochi-lint` |
| 代码 | 核心模块 630 个 Kotlin 文件；`commonMain` 343 个文件约 10.9 万行 |
| 文档 | 60 个组件文档页 + 25+ 指南页，中英文同步、snippets 可编译 |
| 测试 | 仓库 217 个测试文件（Roborazzi 截图、instrumented 基准、lint 测试、API 兼容检查脚本） |
| 约束 | `-Xexplicit-api=strict`、KDoc 检查、API 兼容脚本、spotless/ktlint、9 类自定义 Lint（卡片套卡片、多个主按钮、`·` 硬拼、emoji、渐变底、硬编码阴影、装饰描边等） |
| 技术基线 | Kotlin 2.3.21、Compose BOM 2026.02（Compose 1.10.3）、minSdk 23、compileSdk 36；依赖 `kyant0:capsule 2.1.3`、`kyant0:backdrop 1.0.6`、`materialkolor`；核心不依赖 material3 |

**许可要点**：核心 Apache-2.0；`effect/glass/engine/` 的液态玻璃着色器移植自 proprietary 的 `liquid.refract.im`（在 `THIRD_PARTY_NOTICES` 声明“经作者许可发布”，非开源许可）；Cresto 越界回弹 Apache-2.0；Lucide ISC。**结论：Mochi 的玻璃 shader 源码不可复制；也不要依赖其玻璃管线；非玻璃组件的交互规格可作为行为参照，由我们用 Kotlin 独立实现。**

### 1.2 它的七层能力（我们真正该学的）

1. **主题令牌分层**
   - `MochiColorScheme`（M3 语义色角色）、`MochiTextStyles`（MD3 字阶 + iOS 位置字阶：largeTitle/navTitle/body/subhead/footnote；全局 `CenterLineHeightStyle` 让文字与图标/开关中心对齐；静态列表用 `TextMotion.Static`、动效文字用 `Animated`）、`MochiShapes`（G2 连续圆角 4/8/12/16/20/28/32/48 + 胶囊；`MochiConcentric` 同心圆角）、`MochiMotionScheme`（空间/效果两族快中慢 + menu）、`MochiShadows`（仅浮层可投影的白名单）、`MochiMaterials`（bar/control/menu/alert/sheet/scrollEdge 材质槽位，默认纯色，玻璃 opt-in）。
   - 组件只读主题，不写外观分支；外观预设（iOS/Nothing）通过替换令牌实现。
2. **运动体系**
   - 响应/阻尼档位：`Page 0.42/1.0`、`Present 0.42/0.86`、`Pop 0.36/0.78`、`Control 0.34/0.86`、`Settle 0.28/1.0`、`QuickSettle 0.16/1.0`、`Bounce 0.34/0.55`、`PressDown 0.22/0.62`、`PressRelease 0.38/0.62`（刚度 `(2π/response)²`）。
   - `MochiSpringState` 中途改目标保留速度；`MochiFollowSpring` 二维跟手弹簧；`rubberBand` 橡皮筋、`mochiJelly` 速度形变、`mochiPressDeform` 按压偏移拉长；`MochiPressGlow` 触点柔光（Plus 混合、90ms 滚动容器延迟、不消费事件）；越界回弹（Cresto 思路）。
3. **内容变换**（`effect.content`）
   - `MochiBlurText` / `MochiBlurCrossfade` / `MochiBlurVisibility`：旧内容 280ms 先散焦退场，新内容 480ms 收束，模糊连续变化，尺寸不同时平滑推开相邻元素；5 档预设 `Replace/Appear/Subtle/Depth/Counter`。
   - `MochiRoomVisibility`（撑开/收回相邻布局，不模糊）、`Modifier.mochiShift`（换位）、`MochiRollText`（有方向的文字前后翻）。
   - `MochiMorphIcon`（图标轮廓配对变形：96 采样点、贪心匹配、闭合起点对齐、未配对笔画生长收缩、中点微模糊、中途切换可接力）；`MochiDrawIcon`（描边逐笔描绘）。
   - `MochiCounterText`（逐位 0–9 弧面滚轮，右对齐比对，只动变化位，等宽数字，高位展开/收起，非数字符号走 blur 替换）。
   - `MochiBlurPortal`（景深切换）、`MochiProgressiveImage`（模糊缩略图收束）、`MochiExpandableText`（末行渐隐 + 展开/收起）、`MochiMarqueeText`。
4. **符号效果**（`effect.symbol`）
   - 离散触发（`trigger`）：Bounce / Wiggle / Rotate / Scale / Pulse / Breathe；持续状态（`isActive`）：Rotate / Scale / Pulse / Breathe（只用于真实进行中状态）。
   - `MochiSymbol`（替换样式 DownUp/UpUp/OffUp/Magic；隐藏保留占位）与 `MochiSymbolVisibility`；`MochiVariableColorSymbol` 分层点亮（信号/进度）。
   - 减弱动态时离散效果退化为轻微透明度下潜；连点不堆积（峰值时排队 max 1 次）。
5. **选择与输入控件**
   - `MochiSegmentedControl`：2–5 段，可按住拖选，滑块前沿跟目标/后沿滞后形成单胶囊拖尾，到达后收拢；按住选中段放大 1.14；双字重叠放连续交叉；触感按档；`MochiSegmentedDefaults.behavior(height/segmentPadding/gel/trail/pressScale)`。
   - `MochiTabRow`：下划线滑动 + 宽度变化，可接 `PagerState`，`scrollable` 时选中项滚到中间；与分段分工明确（>5 项或长文案用标签）。
   - `MochiSwitch`：点击/拖动，过半切换，果冻拉伸、到位压扁、轨道颜色随位置连续插值、触感；整行可点场景 `onCheckedChange = null`。
   - `MochiListRow`：单行 title + subtitle + value + leading（Tile/Symbol）+ trailing + chevron/checked/loading/status/selected/toggleableState/role/destructive/enabled；`MochiListSection`/`MochiListCard`（最小 52dp 行高、分组小标题/页脚、高度自适应动画、懒加载版本 `mochiListSection`）；`MochiListPickerRow`、`MochiListTextFieldRow`、`MochiListFormRow`、`MochiListSliderRow`、`MochiListInputRow`。
   - `MochiDropdown` / `MochiIconDropdown`：带 `selectedIndex` 单选、`checked`、`destructive`、`divider`、`submenu`（多层子菜单）；按住展开后直接滑到某项松手选中；选项高亮滑动；选中后延迟 150ms 收起让指示块落位；`MochiItemLayout.Material/Ios`；`MochiItem.panel` 自定义二级面板。
   - `MochiPopoverButton` / `MochiPopoverBox`（自动上下翻转、安全区/键盘避让、超出滚动、汇合颈、箭头、cover 模式）；`MochiConfirmationDialogBox`（按钮旁确认）与 `MochiConfirmationDialog`（底部确认）。
   - `MochiRadioButton` / `MochiCheckbox` / `MochiTriStateCheckbox`（44dp 热区、`selected` + 整行委托）；`MochiChip`（选中一笔画对勾并撑宽）/`MochiRemovableChip`/`MochiChipGroup`（横向滚动 + 边缘渐隐 + bleed / wrap FlowRow / 移位动画）；`MochiSelectFrame` + `MochiSelectionCheck` + `MochiMiniature` + `MochiPrerendered`（真实界面缩小预览 + 选中缩放/外框/勾选 morph）。
   - `MochiTextField`（胶囊 48dp、无边框、清除/密码/错误抖动/字数计数/字数上限/supporting/leading·trailing 槽位）、`MochiDialogTextField`、`MochiInlineTextField`、`MochiSuggestionField`（聚焦候选项把后续内容往下推、桌面键盘上下选）。
   - `MochiSearchBar`：胶囊 36dp，放大镜头与圆头同心；聚焦时右侧滑入同高度圆形玻璃 `✕`，胶囊收窄让位；点 `✕` 清空+失焦+收键盘+`onCancel`；placeholder 淡入淡出；清除按钮原地缩放显出。
6. **反馈与覆盖层**
   - `MochiToastHost` + `rememberMochiToastState`：顶部胶囊；`show`（2.2s）/`enqueue`/`showUndo`（5s，进度环与计时共用、按住暂停、松手至少 800ms）/`dismiss`；显示中 `show` 原地形变到新尺寸、文字 blur 替换；上滑关闭；按住不消失。
   - `MochiNotificationHost` 横幅通知（图标/标题/副标题/正文/时间/点击跳转）。
   - `MochiDialog`（图标描边入场、正文过长滚动且按钮固定底部、键盘避让、`MochiDialogActionRole` Cancel/Primary/Destructive）；`MochiSheet`（Medium/Large detents、≥600dp 居中且上限 640dp、子页返回栈、开始收起即可操作下页）。
   - `MochiLoadMore` + `MochiLoadMoreEffect`（Idle/Loading/Failed/End 四态等高；<0.3s 不闪转圈；出现后至少 0.5s）。
   - `MochiPullRefreshBox`/`MochiRefreshIndicator`：自有越界回弹；96dp 触发（无需等松手）、56dp 驻留、16dp 重新待命、8 辐条随下拉逐根点亮；快速滚到顶部不触发。
   - 其余：`MochiBarButton/BackButton/BarGroup` 共享顶栏控件可原位变形、`MochiTitleBar` 滚动边缘毛玻璃四档、`MochiScrollIndicator` 可拖动滚动条、`MochiSwipeRow` 左右滑操作（全滑执行、`removesRow` 先收起行高再回调）、`MochiReorder` 长按拖动排序、编辑多选、字母索引、`MochiTooltip`、`MochiContextMenu`（长按/右键 + 预览 + 滑动选中）、`MochiGuideHost`、`MochiPrompt` 等。
7. **工程化与设计规范**
   - 设计规范把“跟手与可用性 > 零裁切/零过曝 > 几何关系 > 光学平衡 > 内容不瞬切 > iOS 细节 > 性能降级”排成优先级；文案与版式规则（不硬拼 `·`、不用空洞修饰、每页一个视觉重心、正文卡片最多一层、主操作优先纯图标 + 相邻辅助按钮尺寸梯度）。
   - 组件参数统一用 `XxxDefaults`，显式 API 模式，文档先用途后示例；Lint 强制设计禁忌；截图测试防回归。

### 1.3 完整组件目录的“对我方价值”速览

| 价值 | 组件/机制 | 说明 |
|---|---|---|
| **直接借鉴交互规格，值得自研落地** | segmented、tab-row、switch/checkbox/radio、chip/chip-group、select-frame、list/list-row/section/picker-row/swipe-row/reorder/load-more、dropdown/context-menu/popover、search-bar/textfield/suggestion-field、toast/undo、dialog、sheet、refresh、scroll-indicator、content transitions、symbol-effects、shapes、motion tokens、haptics、icons（画法与光学归一） | 下文第 5 节逐项落到我们的组件与页面 |
| **参考思路，按需小范围做** | marquee-text（我们已有标题渐隐滚动）、expandable-text（详情简介）、stat（我的页读数）、gauge/progress、card-stack/notification、pager/page-control、stretchy-header、guide-host、tooltip、picker（滚轮）、spotlight/lightbox、share-sheet、task-progress-card、signature/手写无需 | 只做有真实业务触发且不增装饰的项 |
| **与本产品无关，明确跳过** | chart、calendar、date-range-field、color-picker、int-field、intensity-slider、stepper、composer-bar、message-bubble、edit-menu、editable-grid、browser-sheet、desktop-window、log-view、markdown、privacy、m3-controls、iOS/Nothing 外观与动态取色主题、Mochi 自研 AGSL 玻璃引擎、MochiNavHost/TabScaffold 整页骨架 | 音乐 App 无对应业务，或与我们的视觉/许可/导航资产冲突 |

---

## 2. 我们当前 UI 的真实状态与上限瓶颈

`android/app/src/main/java/com/cleartune/music/apple/` 共 50 个文件约 2.15 万行；`:core:designsystem` 仅 `LiquidGlass.kt` 196 行。逐文件阅读后的诊断：

| # | 瓶颈 | 源码证据 | 后果 |
|---|---|---|---|
| 1 | **两套产品语言残留** | 设置开关用 M3 `Switch`（[SettingsScreen.kt:851](../android/app/src/main/java/com/cleartune/music/apple/SettingsScreen.kt)）；下拉刷新用 M3 `PullToRefreshBox`（[CtPullRefresh.kt:16](../android/app/src/main/java/com/cleartune/music/apple/CtPullRefresh.kt)）；`CtToggleRow`/`CtSwitchVisual`/`CtSettingRow` 无外部调用；分段有 `CtSegmented`、`SegmentedPillTabs`、`ChoiceSegment`、`PopoverSegmentedRow` 四套 | 外观/手感不统一，维护成本高，新页面不断复制旧实现 |
| 2 | **几何无令牌** | 129 处 `RoundedCornerShape(...)`、几十种临时圆角；`CtRadius` 仅 3 个值；全部是圆弧圆角而非 G2 连续曲率；内外圆角未用同心公式 | 大卡片/胶囊轮廓略生硬；同心关系靠目测 |
| 3 | **动效无令牌** | 各文件手写 `spring(dampingRatio, stiffness)` / `tween`；`shortContentSwap` 仅淡入+3% 横移；`LocalSystemAnimationScale` 覆盖不全 | 相同语义的手感不一致，新增组件难以复用 |
| 4 | **触感几乎为零** | 全 app 仅 `LiquidChrome.kt` 2 处 `performHapticFeedback` | 选择、收藏、菜单、滑动开关、拖拽确认缺少触觉确认 |
| 5 | **轻提示原始** | `eventMessage`：底部黑胶囊、`Color(0xEE2C2C2E)`、无入场/退场、无图标、无撤销、无队列、不可按压暂停/上滑关闭、固定 2.6s（[Overlays.kt:1268](../android/app/src/main/java/com/cleartune/music/apple/Overlays.kt)、[AppleViewModel.kt:3364](../android/app/src/main/java/com/cleartune/music/apple/AppleViewModel.kt)） | 反馈存在感弱，破坏性/可逆操作无法撤销，多条提示互相覆盖 |
| 6 | **选择控件只有“静态选中态”** | `CtSegmented` 仅点选、无拖选/果冻/拖尾/字重连续过渡/触感；`CtSwitchVisual` 仅 190ms tween；`QualityOptionRow`/`CtRadioRow`/`QueueModeButton` 选中标记瞬切；菜单无按住滑选；`AddToPlaylistSheet` 行无按压容器/状态语义 | 选中动作不够“跟手”，列表型选择缺少统一契约 |
| 7 | **搜索体验未到顶** | `SearchField` 固定 48dp 圆角框，聚焦仅边框变色；清除按钮盘 24dp；`busy` 直接替换放大镜；无输入中候选（只有“搜索 xx”提交条）；历史只有“清除全部”；热搜分组是静态 38dp 胶囊；结果页签点击切换 | 搜索缺少“聚焦形态变化、即时联想、可管理历史、手势选择”的精致感 |
| 8 | **对话框能力不足** | `AppleDialog` 无长内容滚动、无键盘避让（IMPORTANT：新建/重命名歌单输入、QR 弹层）、无图标描绘、无输入校验抖动/字数计数、内容状态硬切 | 小屏/大字体/键盘弹出时有裁切或遮挡风险 |
| 9 | **内容变换/符号效果空白** | 收藏图标、队列模式图标、音量/静音图标瞬切；数字/状态文字（设置副标题、QR 状态、账号权益、质量“当前播放”）硬切；`ExpandableDetailIntro` 用卡片+药丸按钮；无触感+回弹的收藏反馈；无 symbol effect 体系 | 页面“活”的感觉只靠少数关键动画，细节层级低 |
| 10 | **列表能力不完整** | 加载更多在搜索/详情/评论三处各自实现且时长策略不同；无滑动操作（歌单删歌、本机歌单改名/删除只能走菜单）、无拖动排序/编辑多选；`CtPullRefreshBox` 手势由 M3 决定 | 操作路径偏长，列表手感不统一 |
| 11 | **触控热区不达标** | `GlassPillButton` 多处 34/36dp 高（`RetryPill`、搜索“清除”、详情“展开/收起”）；`QueueModeButton` 36dp；播放页音量图标 24dp；紧凑 `MeloXPageButton` 40dp | 违反设计标准/无障碍 ≥44dp 要求，误触与可达性风险 |
| 12 | **字体细节** | `AppleType` 未统一 `lineHeightStyle = Center`、`platformStyle(includeFontPadding=false)`、`TextMotion.Static/Animated`；仅个别胶囊手动设置 tnum | 行内图标/开关/对勾垂直中心略偏；长列表文本渲染与动画文本未区分 |
| 13 | **宽屏与工程保障** | 无宽度分级（600dp/840dp）与内容限宽；无截图测试/Lint；40 套件 224 项均为纯逻辑单测；图标来自已弃用的 `material-icons-extended`（58 个 rounded 图标） | 平板/横屏未验证；视觉回归只能靠人眼 |

---

## 3. 优化总纲：不加新页面，先把“手感与一致性”做到上限

一句话：**保留视觉身份，统一底层物理；每个真实状态变化都要有恰到好处的过渡，每个可操作元素都要有按压/触感/选中反馈。**

五项统一：

1. **统一几何**：G2 连续圆角 + 同心半径 + 8dp/4dp 间距 + 44dp 热区；大卡片 28dp、面板 24–28dp、行内块 12–16dp、胶囊 full。
2. **统一字体**：`CtType` 全部居中行高 + 去 font padding；列表/正文 `Static`，滚动缩放/过渡文字 `Animated`；数值统一 tnum。
3. **统一运动**：`CtMotion` 九档响应/阻尼；空间可微弹、效果（色/透明/模糊/裁剪/圆角）不过冲；手势跟随时保留速度；减弱动态一律 `snap`。
4. **统一触感**：`CtHaptics` 四类（轻触开菜单、长按成立、刻度 tick ≥24ms 间隔、确认）；跟随系统触感设置，不伪造。
5. **统一反馈**：轻提示（含撤销/队列/按压暂停/上滑关闭）、对话框（滚动/键盘/校验/图标/状态过渡）、加载（阈值防闪烁）、错误/空态、加载更多——全 app 同一套状态机与视觉。

**必须守住的边界**（来自 AGENTS.md 与 UI 标准）：
- 真实性第一：不新增假数据、假数量、假进度、假会员；数字与状态只来自真实上游/本地档案。
- 暖色 Fluid 与玻璃只用于浮起层；正文卡片保持温暖实色/半透明；不照搬 Mochi 的 M3 动态取色/iOS Nothing 外观。
- 不复制 Mochi 玻璃 shader 源码，不整包引入 `mochi-compose` AAR（会带入 proprietary shader、backdrop 1.0.6、Compose 1.10.3/Kotlin 2.3 构建产物，与我们的 Compose 1.12/13、backdrop 2.0.2、Kotlin 2.4 叠加风险）；可引入的只有 `io.github.kyant0:capsule:2.1.3`（Apache-2.0）。
- 动效只回应真实操作或真实进行中状态；无数据的装饰效果不做；全部可降级（关闭模糊/减弱动态/低端性能）。

---

## 4. 分组件落地设计（借规格、自研实现）

> 所有新增基础件优先放 `:core:designsystem`（可单测、可复用、可截图测试），`apple/` 只保留业务适配；不要继续把新组件堆在 `CtComponents.kt`。

### 4.1 设计令牌（P0）

- `CtShapes`：新增依赖 `io.github.kyant0:capsule:2.1.3`，用 `MochiRoundedRectangle` 等价的连续圆角 Shape 提供 `small 8 / medium 12 / large 16 / xl 20 / 2xl 24 / 3xl 28 / 4xl 32 / full`；提供 `concentric(outer, padding)`。新代码一律用 `CtShapes`，旧 `RoundedCornerShape` 按页面迁移（优先卡片、弹层、胶囊、SelectFrame）。
- `CtMotion`（`ui/designsystem` 新文件）：写死九档 `FiniteAnimationSpec<Float>`，加 `ctSpring(response, damping)` 工具；提供 `CtMotion.enabled = LocalSystemAnimationScale > 0` 的统一判断；`shortContentSwap` 迁移进来并保留作为大块内容切换默认。
- `CtHaptics`：`rememberCtHaptics()` 返回 `tapOpen()/longPress()/tick()/confirm()/select()`；内部 `View.performHapticFeedback`（API 34+ 用更细的 `HapticFeedbackConstants`，低版本回退 `KEYBOARD_TAP/CONFIRM/LONG_PRESS`）；`tick` 24ms 节流；全局 profile `IosLike/Rich/Off`（默认 IosLike；可在设置里之后决定是否暴露）。
- `CtType` 调整：给 `AppleType` 所有样式加 `lineHeightStyle = LineHeightStyle(Center, Trim.None)` 与 `platformStyle = PlatformTextStyle(includeFontPadding = false)`（列表静态用 Default `TextMotion.Static`；标题/计数器/变形文字用 `TextMotion.Animated`），新增 `numeric` 样式带 `fontFeatureSettings = "tnum"`。先在设置行、按钮、分段、歌曲行验证不引起断行/行高变化。
- `CtTouch`：`Modifier.ctMinimumTouchTarget()` 用 `minimumInteractiveComponentSize` 思路对 34/36/40dp 视觉控件扩热区（不改变布局尺寸）；逐项修复 `RetryPill`、搜索“清除”、详情“展开/收起”、`QueueModeButton`、播放页音量图标/紧凑页签。
- 颜色：不引入 MochiColorScheme；继续 `AppleColors`。仅在需要时加 `CtControlColors` 语义（track/thumb/selected/disabled/destructive）由 `AppleColors` 派生，消除组件里散落的 `copy(alpha=...)`。

### 4.2 选择列表与选择行（P1）

新建 `CtSelectRow` / `CtSelectList` / `CtMenuRow`：
- 整行 `selectable`/`toggleable` 语义（`Role.RadioButton/Checkbox/Switch`，`selected`/`toggleableState`），统一最小 52–56dp 行高、左右 12–16dp、内缩按压高亮（圆角 14dp，高亮只看行内、不溢到卡片圆角）、禁用 `0.42f`、加载行内小转圈（≥0.3s 出现、≥0.5s 停留）。
- 选中指示：单选用 `CtSelectionMark`（对勾描边绘制 + 缩放/模糊过渡）；整行 0.5dp 分隔线内缩；可选 `leading`（图标块/符号）、`trailing`（值/开关/chevron）、`subtitle`、`status` 标签、破坏色。
- 菜单行 `CtMenuRow`：按压滑选（按下后在面板内移动高亮、松手选中、滑出取消）、选中项高亮滑动、`dismissDelay ≈150ms` 让指示块落位、`destructive`、`divider`、`icon` 槽位；禁用/loading 状态。
- 接入点：

| 场景 | 现状 | 改为 |
|---|---|---|
| `AddToPlaylistSheet` | 自定义 Row + 静态 Check | `CtSelectList`：已加入项整行 selected（`toggleableState`）；点击仍为“加入歌单”（不是取消），因此用 `CtSelectRow(selected=exists, onClick=add)` + 行尾状态“已加入”不误导；正在写入的行 loading；"新建歌单…" 作为末行 action row |
| 播放页音质面板 `PlayerQualityPanel` | `CtRadioRow` + `QualityStatusChip` | `CtSelectRow`（已选、待切换 loading、不可用禁用）+ 状态与标题用 `CtBlurText`/`CtCounterText` 替换；保留“当前播放/默认档位”真实双值 |
| 睡眠定时 `PlayerSleepTimerPanel` | 自定义 choice | `CtSelectList` 单选行（15/30/60/播完当前/关闭），已选对勾 morph；定时激活时图标状态变化 |
| 队列模式菜单 | 按钮轮换 + 弹层 | 弹层改 `CtMenuRow` 单选列表，对勾滑动；主按钮图标+文案 blur 替换并 bounce |
| 设置默认音质 `QualityOptionRow` | 自绘卡片 + CheckCircle/空圈 | 统一 `CtSelectRow`（含真实说明、tag），保留三档图标块 |
| 设置全部开关 | 私有 `SettingsToggleRow` + M3 Switch | `CtToggleRow`（`CtSwitch` 拖拽/果冻/触感 + 整行 toggleable），删除 M3 `Switch` 与未使用旧实现 |
| 外观模式卡片 | 静态预览 + 边框变色 | `CtSelectFrame`：真实缩小预览（静态，不采样实时玻璃）+ 选中外框/微缩放 + 底部 `CtSelectionCheck`；标签 `CtBlurText` |
| 歌单详情/本机歌单 | 菜单删歌/改名/删除 | 评估 `CtSwipeRow`（左滑“下一首/移除/改名/删除”），数据逆操作与云端失败回退必须真实处理；先做本机歌单改名/删除与本机歌单详情移除歌曲 |

### 4.3 分段与页内标签（P0/P1）

- `CtSegmented` v2（保留现有玻璃轨道 + accent 指示胶囊外观，升级交互）：
  - 参数 `options`、`selected`、`onSelect`、`compact`（30–34dp 行内）、`height`（默认 48–50dp，避免现在 54dp 过厚，按验收定）、`accent`（默认 selected 的 accent）；轨道仍用 `liquidGlassSurface`。
  - 点击：按住时目标文字降到 0.55 透明；滑出轨道取消；松手触发 `tick/confirm` 触感，指示胶囊滑向目标。
  - 拖选：按住当前选中段左右拖，经过每一段轻震，松手即选中；滑块前沿跟目标、后沿滞后形成拉长收窄的单胶囊（`gel` 0.6 / `trail` 0.55），到点收回；中途改目标从当前位置/速度接力（用 `Animatable` + 每帧目标）。
  - 双字重叠放：普通 Medium 与 SemiBold 叠放，不透明度随指示位置连续交叉（替代“二值字重跳变”）；颜色仍按 `inside` 插值到 accent。
  - 减弱动态：直接跳到位，无果冻；保留选中态。
  - 清理：删除 `SegmentedPillTabs`、`ChoiceSegment`、`PopoverSegmentedRow` 自绘副本，按场景全用 `CtSegmented`（compact 变体用于设置行与 Aa 弹层）。
- 新增 `CtTabRow`（下划线标签，接 `PagerState`）：下划线滑动+宽度过渡、点击/拖动跟手、`scrollable` 选中项居中、44dp 高、减弱动态即时切换。
  - 用在**设置页 6 个分类**（替换 `SegmentedPillTabs` + `HorizontalPager` 顶部页签；页面已有 `HorizontalPager`，下划线与拖动天然联动）。
  - 个人中心两态（官方/本机）继续用 `CtSegmented`；搜索热榜分组若 ≤4 组用 `CtSegmented`，否则用单行 `CtChipGroup` 单选。

### 4.4 搜索栏与输入（P1，收益最高的单点之一）

新建 `CtSearchField`（基于 `BasicTextField`，延续现有视觉暖玻璃参数）：
- 胶囊 48dp，聚焦态边框/表面轻微提亮，放大镜与胶囊圆头同心；placeholder 淡入淡出。
- 清除按钮：内容非空时原地缩放淡入（24dp 盘，48dp 热区）；`busy` 时同一位置 morph 为小型进度指示（不要整颗替换导致跳动）。
- 聚焦取消：聚焦且非空时右侧滑入一颗与输入同高的玻璃圆形 `✕`（`CtIconButton` glass），胶囊按权重收窄让位；点击清空、失焦、收键盘并回调 `onCancel`；失焦收回。复用 `CtMotion.Control`。
- 内容区即时候选（`CtSuggestionField` 机制）：不访问网络，仅用真实本地数据——最近搜索 + 已加载热搜关键词，按输入过滤（前缀/包含/拼音不需要）；候选显示在输入框下方，焦点在输入框时随输入更新（`Subtle` blur 过渡，200ms 级）；点候选填入并触发 `onSearch`（与当前提交一致）；`ImeAction.Search` 提交；按键盘收起/失焦时保留“搜索 xx”提交条作为现有 `SearchSubmitHint` 升级版。
- 历史芯片升级为 `CtChip`（见 4.6）：普通态点击搜索；“编辑”态显示移除图标（tappable remove），支持单个删除或删除动画（`mochiShift` 等价：items animateItem/移位）；“清除”保留二次确认？不需要，可撤销提示更佳。
- 热搜分组：单行 chip group / segmented 可拖选；热榜卡片关键词行按压形变 + 刻度触感；卡片入场沿用现有骨架，不增加闪烁。
- 搜索结果页签：`CtSegmented` v2 可拖选；切换时保持现有滚动位置记忆；结果列表分页接入 `CtLoadMore`。
- “最佳匹配”卡片：播放全部玻璃按钮加按压高光/触感；`isCurrent` 状态用 `CtBlurText` 切“播放中/播放”文案，图标 bounce。

### 4.5 轻提示与撤销（P1）

新建 `CtToastHost` + `rememberCtToastState()`，挂根（`AppleOverlays` 之上，对话框之下），替换 `eventMessage`：
- 位置：状态栏下方 8–10dp 顶部居中（避免遮挡底部播放控制/Dock/迷你条，也符合 iOS 提示心智）；最大宽 360dp；玻璃胶囊（复用 `liquidGlassSurface`，静态回退也用暖色高不透明底）。
- API：`show(title, subtitle?, icon?, duration=2200, onClick?)`、`enqueue(...)`、`showUndo(title, actionLabel, duration=5000, onUndo)`、`dismiss()`；同一时刻仅一条，`show` 原地尺寸形变 + 内部 `CtBlurText`/`CtBlurCrossfade`；`showUndo` 左侧画 28dp 进度环（与计时同源），按住暂停（松手至少保留 800ms），上滑关闭，点按执行撤销。
- 接入与真实性约束：
  - 收藏/取消收藏（列表行、详情、播放页、评论外）成功后 `showUndo`：撤销回调必须调用真实的逆向写入；逆向失败时 toast 显示失败、不静默回滚 UI；单飞 `favoritePendingIds` 已有，撤销期间禁用重复点击。
  - 加入歌单成功 `show("已加入《xx》")`（或带“查看” onClick 打开歌单详情，需 ViewModel 支持导航）；从歌单移除 `showUndo`（本地歌单可真实恢复原位置；云歌单撤销=重新添加，涉及顺序则明确提示）。
  - 设置开关：由现在 `showEvent` 迁移到 `show`（无撤销）；仅对需要解释结果的开关提示（如“已关闭播放页常亮，遵循系统息屏”），可见即所得的简单开关可不出提示，避免噪音——按设计标准“文案写具体事实”。
  - 清除本机档案/退出登录保持对话框确认，不用撤销（高影响操作必须显式确认）。
- 现有 `showEvent` 调用点改为 `showToast`；保留 `eventMessage` 兼容字段到迁移完再删。

### 4.6 对话框（P1）

保留 `AppleDialog` 玻璃卡（升级圆角到 `CtShapes` 28dp 连续圆角），补能力：
- 结构：可滚动正文区（`weight(1f, fill=false)` + `verticalScroll`，`heightIn(max = 可用高度 - 键盘)`) + 固定底部动作区；`imePadding()`/`windowInsetsPadding(WindowInsets.ime)` 让输入框可见并把整个卡片上移，而不是被键盘遮挡；状态栏/导航栏安全区。
- 输入：`CtInlineTextField`（胶囊/圆角填充、聚焦强调、清除按钮）；重命名打开自动聚焦并全选；`maxLength=40` 右下角 `CtCounterText` 计数（接近/达到上限变警示色）；空名提交时输入框抖动（`shakeTrigger` 递增，70/140ms 微型水平抖动）+ 行内错误文本 + 无障碍 error 语义。
- 图标：`icon` 槽位（警示三角/问号/二维码/成功对勾）以描边逐笔画出（`CtDrawIcon`），填充图同步淡入；`PlaybackAlertDialog` 登录/权益/错误三类图标；QR 确认成功用对勾描入。
- 状态文本：`AppleDialogMessage` 支持 `CtBlurText`；QR 状态（等待扫码→已扫码→已确认）、账号权益核验、重试错误原地模糊替换而不跳布局。
- 动作：`AppleDialogAction` 按 tone（Primary/Neutral/Destructive）统一按压回弹 + 触感确认；动作行布局规则：两个动作并排（等宽）用于表单/破坏确认；单个主操作+“稍后再说”竖向排列用于提示型。禁用态/loading（如“创建中…”）明确。
- 对话框内滚动时按钮固定；超长 About 文档仍可用独立文档对话框（可滚动正文）。
- 底部面板 `AppleSheet`（fallback/账号/加入歌单/队列）：补拖动把手拖拽关闭（跟手 + 速度/位移阈值决定收起或弹回）、背景遮罩随拖动淡化、`CtShapes` 顶部连续圆角；不做 Mochi 式多档 detent（当前业务不需要半屏停靠）。

### 4.7 内容变换（P2）

在 `:core:designsystem` 新增 `ctcontent` 小组件（都遵守减弱动态/关闭模糊回退）：

| 组件 | 行为要点 | 接入点 |
|---|---|---|
| `CtBlurText` / `CtBlurCrossfade` | 旧 280ms 临界阻尼散焦退场、新 480ms 收束；透明度提前升满避免中段发灰；尺寸不同时按显出程度加权撑开相邻布局；模糊关闭/减弱动态时退化为短交叉淡入或直接替换；自动留 3σ 边距防裁切 | 设置开关副标题（“已关闭 · …”）、质量“当前播放/默认档位”值、QR/账号状态、搜索忙碌提示、页面内状态标签、收藏按钮文字（如“收藏/已收藏”）、评论数/队列数局部文字 |
| `CtBlurVisibility` / `CtRoomVisibility` | 角标/标记出现时先撑开空间再浮入；消失原路收回；无模糊版本用于行内文本让位 | 设置行 tag/状态（如“系统已移除动画”）、搜索清除/取消按钮、收藏心旁边的小计数/状态、歌单“同步中”徽标 |
| `CtCounterText` | 逐位滚轮只动变化位；等宽；高位展开；非数字字符走 blur；减弱动态直接更新 | 我的页统计（累计分钟、周/总次数、等级、本机有效播放/活跃天数）、资料库歌单计数、详情“共 N 首”（分页追加时）、队列总数、收藏数量、评论总数（分页追加时） |
| `CtMorphIcon`（先做策展对 + 通用 `CtBlurCrossfade` 兜底） | 同轮廓对（心形空/实、音量、队列模式、播放/暂停可选）逐点变形，中点微模糊；几何差异过大走模糊替换；中途切换可接力 | 收藏心（列表/详情/播放页/评论）、静音切换、队列模式、睡眠定时、搜索/清空?（搜索图标→进度用模糊替换即可） |
| `Modifier.ctBounce(trigger, depth)` | 触发值变化时 70ms 下压再 `Bounce(0.34/0.55)` 回弹；首次组合不触发 | 点收藏成功/点击瞬间、队列模式切换、播放页页签选中、弹层选中确认 |
| `CtExpandableText` | 末行尾部渐隐 + 行内“展开/收起”文字点击（不再用卡片+药丸按钮）；不溢出时不显示动作 | 详情页歌手/专辑简介（替换 `ExpandableDetailIntro` 的按钮形态，保留卡片外框可选） |
| `CtProgressiveImage`（P2 可选） | 低清/模糊占位→高清收束；只在首次网络解码时启用 | 详情 hero 202dp 封面、播放页大封面（Coil 内存缓存命中则直接显示） |

**不做/慎做**：`BlurPortal` 景深切换（页面对比强、性能成本高）、`ProgressiveImage` 全列表应用（列表已有占位与内存缓存）；大段滚动内容上的实时模糊。

### 4.8 符号效果与图标（P2）

- `Modifier.ctSymbolEffect(effect, trigger / isActive, options, transformOrigin)` + `CtSymbol` 替换包装：
  - 离散：`Bounce`（上下/下压）、`Wiggle`（列表错误/清空? 只用于真实反馈）、`Scale`、`Pulse`、`Rotate`；支持连点排队与中途接力。
  - 持续：`Pulse/Breathe/Rotate/Breathe` 仅用于真实进行中状态：账号收藏同步中、播放缓冲中（现有 `CircularProgressIndicator` 可换自有 morph 指示器，不再各页统一用 M3 圆环）、睡眠定时进行中（轻 pulse + 圆点）、二维码等待确认（呼吸）。
  - 减弱动态：退化为轻微明暗下潜或静态，不丢状态可见性（如睡眠定时圆点仍保留）。
- 图标：
  - 不直接引入 `mochi-icons`（其 AAR 依赖 `mochi-compose-android`）。
  - 方案 A（推荐，分两步）：先把 25 个核心图标在 `CtIcons` 内做成自有 `ImageVector`（路径参考 Lucide 几何，ISC 许可需在 THIRD_PARTY/NOTICE 记录；含 outline/filled 对：heart、volume-2/x、list-music、repeat/repeat-1/shuffle、timer、play/pause/skip、search、x、check、chevron、ellipsis、settings、user、palette、moon、sun、messages、music、disc 等），支持光学归一与线宽随字重；其余保持 Material icons 过渡。最终评估移除 `material-icons-extended`（同时减包）。
  - 方案 B（保守）：继续使用 Material Icons，只做 `ctBounce`/`ctBlurCrossfade`，不做轮廓 morph（心形空/实在 Material Rounded 下几何差异较大，morph 质量差）。
- 接入点：
  - 收藏心：`ctMorphIcon` 空↔实 + `ctBounce` on click + `CtHaptics.confirm()`；失败时回弹原状态并 `CtBlurText` 错误提示（不假成功）。
  - 播放页：`MeloXPlayPauseButton` 保留 valley morph，加按压回弹/触感；`MeloXPageButton` 选中态 bounce（选中盘 + 图标）；队列模式 `QueueModeButton` 图标 morph/bounce + 文案 `CtBlurText`；音量图标 mute↔unmute morph/bounce；睡眠定时图标 active 轻微 pulse（实际激活才播放）。
  - 睡眠/音质/队列面板里的进度与状态：真实 pending → 行内 loading + 文案 blur，不伪造。
  - 列表播放中的 `PlayingBars` 可加实心 pause/播放状态切换；dock 选中图标 bounce（可选，克制）。

### 4.9 菜单 / 下拉 / 弹出层（P1）

- `GlassMorphOverlay` 保持锚点 morph 外观（这是我们的强项）。内部菜单行升级为 `CtMenuRow`：
  - 按住滑选（按下后移动高亮、松手执行；滑出取消 + 触感）；`CtHaptics.tapOpen()`（Rich 档）/长按 `longPress()`；选中项高亮滑动/对勾 morph；`dismissDelay 150ms` 让对勾落位；loading 行（收藏同步中）显示小指示器，文案 `CtBlurText`；破坏项分隔。
  - 面板宽度/高度自适应：当前 `estimatedHeightDp` 估算可保留但加入内容高度测量后再决定锚点上方/下方翻转（已有 `anchoredMenuTarget` 逻辑，核对小屏+大字体）；内部可滚动（超过可用高度时）。
  - Aa 歌词外观弹层：`PopoverSegmentedRow` 换成 compact `CtSegmented` v2（可拖选、连续字重）；“恢复默认” row 用 `CtMenuRow`。
  - 队列/音质/睡眠面板：头部计数用 `CtCounterText`；音质行 selection 见 4.2；睡眠行见 4.2。
- 长按/右键上下文菜单（P2 可选）：歌单/歌曲行支持长按打开同一菜单（复用当前 `openSongMenu`，cursor 用长按位置），需要长按热区与滚动容器 90ms 延迟逻辑；不做网页预览/表情回应等无关能力。

### 4.10 列表附加能力（P1/P2）

- `CtLoadMore` 统一状态机：`Idle / Loading / Failed(message) / End`；等高底部区（避免切换跳动）；0.3s 内完成不闪 loading、出现后至少 0.5s；失败文案 + 重试按钮；自动触发只对最后一屏前 2–3 项生效且失败后停自动、手动重试恢复。替换 `SearchLoadMoreFooter`、`DetailPagingFooter`、评论页脚三处重复实现；对应 ViewModel 状态字段保持真实。
- `CtSwipeRow`（P2，按业务价值逐个接）：左滑胶囊操作（已回弹、全滑触发、`onClick` 在行高收起后回调）；本机歌单行改名/删除；本地歌单/收藏列表移除歌曲；云歌单移除要处理失败恢复；不做没有对应真实操作的滑动。
- `CtReorder` / 编辑多选（P2 评估）：若队列拖拽排序或歌单批量管理纳入产品范围再做，涉及 `AppleViewModel` 队列/歌单数据变更与持久化；不要仅 UI 假排序。
- `CtChip` / `CtChipGroup`：横向滚动带边缘渐隐与 bleed，或 wrap FlowRow；单选/多选/可移除；选中一笔画对勾（多选）；移除时相邻 chip 移位。接入：搜索历史、热搜分组、可能音质 tag。
- `CtSelectFrame` 见 4.2（设置外观模式）。
- `CtPullRefresh` v2：替换 M3 `PullToRefreshBox`。自研 `NestedScrollConnection` 下拉：只接顶部越界；96dp 触发且过阈值即刷新（无需等松手）；刷新中内容驻留 56dp；回落到 16dp 内重新待命；保留现有三柱均衡器指示器但做成 3 辐条逐根点亮/呼吸（符合品牌，不照搬 8 辐条）；减少动态：下拉仍跟手，指示器静态，完成即收起；`onRefresh` 真实 suspend/回调结束后弹回。接入主页/榜单（当前 4 处调用）及后续可刷新列表。
- `CtScrollIndicator`（P2 可选）：各长列表（搜索/详情/评论/歌单）加 3dp 胶囊淡入滚动条，可长按拖动，消失 1s；与 640dp 限宽/底部 dock 避让；减少动态时保留显隐但不做弹簧。
- 骨架加载：统一列表占位（FeatureTileLoading、HotSearchSkeleton 已存在），核对尺寸不跳动与减弱动态静态呈现。

### 4.11 宽屏 / 无障碍 / 性能（P2/P3）

- 宽度分级：`CtWindow.widthClass()`（Compact <600、Medium ≥600、Expanded ≥840）；`CtDefaults.maxContentWidth = 640dp`。
  - 设置/我的/搜索正文在宽屏居中限宽 640dp（排行榜/主页网格可 2 列→3 列需单独设计，先做安全限宽）。
  - 弹层/对话框/Toast 最大宽度已有各自上限，统一用 `CtDefaults`。
  - 播放页宽屏双栏已有；评论右侧栏已有（≥600dp）；底栏在宽屏保持居中悬浮（不做侧栏导航，保持品牌 Dock）。
  - 横屏/平板仅模拟器验证并记录为“未真机”。
- 无障碍：所有选择行/开关/分段/Tab 正确 role/selected/stateDescription；加载/错误用 `liveRegion`；图标按钮必有 contentDescription 或 clearAndSetSemantics；点击热区统一 44dp；对比度：玻璃上的次要字沿用现有标准，不做低于阈值的半透明。
- 性能预算：
  - 文本/列表 `TextMotion.Static`；动效文字才 `Animated`；数字计数器只对变化位重组（`derivedStateOf`/`remember` 分位）。
  - 滚动区域不挂实时模糊/Backdrop（Mochi 自身也强调这一点）；模糊过渡只在局部小元素，提供模糊关闭时的降级；`graphicsLayer` 延迟读避免整页重组（延续现有 `state` 读取风格）。
  - 模拟器上做帧耗时/内存观察作为参考（不等于真机结论）。

---

## 5. 逐屏优化蓝图（按用户旅程）

### 5.1 搜索页 `SearchScreen`
1. `SearchField` → `CtSearchField`：聚焦取消玻璃圆钮滑入 + 胶囊收窄；清除按钮缩放显出；busy 原地 morph；placeholder 淡入淡出。
2. 即时本地候选（最近搜索 + 已加载热词过滤）在输入框下方展开，点候选直接提交；保留“搜索 xx”提交条作为无候选时入口。
3. 历史芯片：`CtChip` 可点击搜索；右上“编辑/完成”切换移除态，单个移除带动画；右侧“清除”全部保留。
4. 热搜分组：`CtChipGroup` 单选横向滚动（边缘渐隐）或 ≤4 组时 `CtSegmented` compact；切组时卡片标题/内容 `CtBlurText`/`CtBlurCrossfade`。
5. 结果页签：`CtSegmented` v2；切页不再硬替换（列表淡入/位移沿用 `shortContentSwap`）。
6. 分页/空/错/部分失败：`CtLoadMore`、`AppleErrorState`（图标/文案统一）、`PartialFailureNotice` 用 `CtBlurVisibility` 出现，重试按钮加按压高光/热区。

### 5.2 主页 `HomeScreen` / 榜单 `BrowseScreen`
- FeatureTile 播放球：按压高光/回弹 + 触感；当前播放上下文标识用 `CtBlurText`/bounce（若无真实状态则不做）。
- 下拉刷新换 `CtPullRefresh` v2；刷新中不遮挡内容、失败保留旧内容 + 顶部轻提示（真实错误）。
- 榜单分类 `CtSegmented` v2 可拖选；网格切换用 `shortContentSwap` 或 `CtBlurCrossfade`（一次内容多，用 `shortContentSwap` 即可）；榜单卡片计数用 `CtCounterText` 仅在数据刷新变化时滚动。
- 主页骨架 `FeatureTileLoading`：减弱动态下静态；尺寸与真实卡一致避免跳动。

### 5.3 详情页 `DetailScreen`
- 简介 `ExpandableDetailIntro` → `CtExpandableText`（末行渐隐 + 行内展开/收起），去掉卡内药丸按钮的笨重感；`overflows` 检测保留。
- 收藏按钮：心形 morph + bounce + 撤销 toast；`isCollected` 状态文案（收藏/已收藏/已加入）blur 替换。
- “播放全部/播放当前列表”玻璃主按钮：按压高光/回弹；若当前上下文正在播放，文案/图标状态真实切换（可 pin 播放 ↔ 播放全部，不伪造）。
- 曲目计数 `共 N 首` 随分页追加用 `CtCounterText`；加载更多统一 `CtLoadMore`；Hero 封面 `CtProgressiveImage`（可选）+ 滚动时保持静态不模糊。
- 行内“正在播放”`PlayingBars` 可加轻微 bounce 切换；列表项按压高亮已有则核对圆角内缩。

### 5.4 资料库 `LibraryScreen`
- 账号条/快捷卡按压高光与回弹；计数（喜爱/最近）变化用 `CtCounterText`。
- 分段 v2；本机歌单行接入 `CtSwipeRow`（改名/删除）或保留菜单入口 + 长按菜单；新建歌单对话框走新对话框规格（字数计数/空名校验/键盘避让）。
- 收藏歌单同步中：图标/状态文案 blur + 行内指示；空态/同步失败重试动作统一。

### 5.5 我的 / 个人中心 `PersonalCenter`
- 官方/本机切换用 `CtSegmented` v2（sticky 背景保持 washTop，滚动时不透明过渡）；吸顶时加 0.5dp 底部渐隐/分隔，避免内容硬切。
- 所有统计数字（累计分钟、等级、周/总次数、本机有效播放、活跃天数、歌手/歌曲次数）在真实数据到达/更新时用 `CtCounterText`；等宽不抖动。
- 账号权益状态/等级文案变化 `CtBlurText`；`OfficialGradeCard` 进度条（如有）可接 `CtGauge` 风格但不新增假上限。
- 退出/清空档案确认框走新对话框规格（破坏色 + 明确说明），**不做撤销**。
- 带头像的 bell/徽标无业务不接通知。

### 5.6 设置 `SettingsScreen`
1. 六个分类：`SegmentedPillTabs` → `CtTabRow`（与 `HorizontalPager` 联动；点击/滑动下划线跟随；6 项过长可滚动且选中居中）。`CtSegmented` 保留给 ≤5 短标签场景。
2. 开关：`SettingsToggleRow` 改用 `CtSwitch`（拖拽、过半、果冻、触感、轨道颜色随位置连续插值），整行 toggleable，删除 M3 `Switch` 相关导入；未使用的 `CtToggleRow/CtSwitchVisual/CtSettingRow` 合并成一份实现。
3. 默认音质：`CtSelectRow` 单选列表；`tag`、禁用、说明；删除自绘 `QualityOptionRow`。
4. 歌词选项行（字号/字重/对齐/动效）：compact `CtSegmented` v2 可拖选；行内 `CtBlurText` 展示当前值?（已有选中；无需重复）。
5. 外观模式：`CtSelectFrame` + `CtSelectionCheck`（选中外框变粗、微缩放、勾选模糊出现；内部为静态真实小预览，不动画/不采样）；选择后 `warm/duck/system` 预览文字 blur 替换。
6. 存储：封面缓存统计数字用 `CtCounterText`；清除按钮/统计变化 blur；清除后 toast 报真实结果。
7. 关于文档：`AboutDocumentDialog` 长内容可滚动（新对话框规格）；“展开/收起”类内容按需 `CtExpandableText`。
8. `SettingsOverlay` 进入/退出与 `AppleDialog` 协作核对（现有事件消息迁移到 toast）。

### 5.7 播放页与播放浮层 `PlayerScreenNext` / `Overlays` / `PlayerPanels` / `CommentsPanel`
- **保留**：valley morph 播放键、逐词歌词、Fluid 背景、进度轨（含高潮磁吸）、封面 morph、队列/音质/睡眠/Aa 锚点玻璃 morph、评论暖色面板。
- 升级：
  - 收藏：心形 morph + bounce + `CtHaptics.confirm()`；同步中状态行 loading。
  - 队列模式按钮：图标 morph/bounce + 文案 `CtBlurText`；弹层 mode 选择行对勾 morph；按钮 36dp→44dp 热区。
  - 音量：静音/恢复图标 morph/bounce；音量两端 24dp 按钮扩到 44dp 热区；滑动时跟手（已有），松手 `tick` 可选。
  - 睡眠定时：面板选项 `CtSelectList`；激活时图标 pulse/圆点 + 真实倒计时文案（若已有剩余时间显示则用 tnum/blur，不显示假倒计时）。
  - 音质面板：`CtSelectRow` 单选 + loading/禁用；当前/默认双值 `CtBlurText`；切换成功/失败 toast 或保持现有 alert。
  - 页签（评论/队列/定时）：选中盘切换加 bounce；`MeloXPageButton` 40dp compact 扩热区。
  - 播放/暂停：保留 valley morph，点击加确认触感；缓冲时圆环可换自有 morph 指示器。
  - 评论面板：数量 `CtCounterText`、加载更多 `CtLoadMore`、进入/退出用 `CtMotion.Present` 弹簧或现有 tween 对齐；列表空态/错误态统一 `AppleEmptyState` 风格；只读不新增输入。
  - 播放失败对话框：图标 draw-in（登录/权益/通用三态）、文案 blur、动作 loading/禁用（重试中）真实反映请求状态。
- `AppleSheet`：增加拖拽把手关手势 + 遮罩跟随；`AppleDialog` 新规格覆盖 QR/歌单增删改/播放提示。
- 歌词弹层 Aa：`CtSegmented` compact 可拖选；“恢复默认”行 `CtMenuRow`。

---

## 6. 分期路线图与验收

### P0 基础令牌与清理（约 1–2 天，低风险）
- `:core:designsystem`：`CtShapes`（引入 capsule 2.1.3）、`CtMotion`、`CtHaptics`、`CtType` 行高居中/tnum/TextMotion 调整（先接入不改变现有布局的页面）。
- 修 `SettingsScreen` 的 M3 `Switch` → 统一开关实现；删/合并 `CtComponents` 未用行组件与重复分段；`SegmentedPillTabs` 留到 P1 由 `CtTabRow` 替换。
- 单测：令牌数值、减弱动态开关规则、热区规则。
- 验收：`gradle testDebugUnitTest assembleDebug` 全过；模拟器安装；设置/主页/搜索/播放页无回归（截图对比人工）。

### P1 选择、输入、反馈（约 2–4 天）
- `CtSegmented` v2、`CtTabRow`、`CtSwitch`、`CtSelectRow/List/MenuRow`、`CtSelectFrame/Check`、`CtChip/ChipGroup`、`CtSearchField` + 本地候选、`CtToastHost` + undo、`AppleDialog` v2、`CtPullRefresh` v2、`CtLoadMore`。
- 接入：设置页全部、搜索页、添加歌单、播放页质量/睡眠/队列模式/Aa、评论加载更多、主页/榜单刷新。
- ViewModel：toast/undo 状态与真实逆操作（收藏、移除歌单歌曲等）；空名/字数校验；不伪造数据。
- 验收：44dp 热区清单逐项核对；减弱动态下全部降级可用；真实登录/网络失败路径仍正确提示（不把失败伪装成功）。

### P2 内容变换、符号与图标（约 2–4 天）
- `CtBlurText/BlurCrossfade/BlurVisibility/RoomVisibility/CounterText/Bounce`、`ctMorphIcon`（策展对 + 兜底）、`ctSymbolEffect`、`CtDrawIcon`、`CtExpandableText`、`CtProgressiveImage`（可选）。
- 接入收藏心/静音/队列模式/页签/统计数字/状态文案/详情简介/QR 状态/权益状态/评论与队列计数。
- 图标方案拍板（方案 A 自建 Lucide 子集或方案 B 保留 Material）；若 A，先做播放器 + 列表核心 25 个。
- 验收：Blur/动效关闭时的回退；计数器逐位不抖动；只对真实状态播放持续效果；帧率观察（模拟器参考）。

### P3 列表操作、宽屏、工程保障（约 2–4 天）
- `CtSwipeRow` 接入本机歌单/歌单歌曲移除；队列/歌单拖拽排序仅在数据层支持后做。
- 宽度分级 + 640dp 限宽；平板/横屏模拟器走查（仍记录真机未验）。
- 自定义 Lint（禁止 `·` 拼异质信息、禁 M3 控件、禁硬编码圆角/阴影、要求 `ctMotion`）；Roborazzi 或等价截图冒烟（组件级 + 关键页）；组件文档（`docs/ui-components-*.md`）与 AGENTS 证据更新。
- 验收：截图基准入库；lint 在 CI/本地 gradle 可通过；文档引用真实文件。

### 每阶段共同验收门
- `& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain` 全过；`dist/wuku-debug.apk` 重新复制并更新 SHA/大小。
- 模拟器安装启动；按 AGENTS §4 走查关键路径；保留“模拟器≠真机”的结论边界。
- 不将真实 token/登录信息写入日志/文档；不新增未验证断言。

---

## 7. 不采用 / 红线 / 待拍板

### 明确不做
- 不整包依赖 `mochi-compose-android`；不复制其 `effect/glass/engine` 专有 shader；不引入 MochiTheme 动态取色/iOS/Nothing 外观替换暖色 Fluid。
- 不换 `MochiNavHost`/`MochiTabScaffold`/侧栏导航；不因“组件库有”而加入图表/日历/输入坞/浏览器/下载任务等无业务功能。
- 不加装饰性持续动画；不伪造进度、计数、会员、音源或“已同步”。
- 不做只有 UI 没有真实数据/逆操作的撤销与排序。

### 待拍板（影响下一阶段）
1. **图标方案**：A 自建 Lucide 子集（工作量大、可 morph/减包）还是 B 保留 Material Rounded（先只做 scale/blur/bounce）。建议先 B 验证，再按播放器 + 收藏试点 A。
2. **Toast 位置**：顶部（Mochi 式，避开播放控制/底栏）还是沿用底部（现有 `eventMessage` 位置）。建议顶部。
3. **撤销范围**：先做收藏 + 从歌单移除；加入歌单/删除歌单/清空历史是否支持撤销（需数据层逆操作与云同步失败处理）。
4. **滑动操作范围**：本机歌单改名/删除、歌单歌曲移除优先；队列/歌单拖拽排序是否立项。
5. **宽屏目标**：仅限宽+播放页双栏+评论侧栏，还是投资平板/横屏三列与侧栏（需单独设计，不建议顺带做）。

---

## 8. 一页行动清单（直接可执行）

- [ ] P0：`:core:designsystem` 新增 `CtShapes`（capsule 2.1.3）、`CtMotion`、`CtHaptics`、`CtType` 调整；新增对应单测。
- [ ] P0：设置开关去 M3；清理未用 `CtComponents`；重复分段收敛为一份。
- [ ] P1：`CtSegmented` v2（拖选/果冻拖尾/双字重/触感）并替换现有 5 处调用与自绘副本。
- [ ] P1：`CtTabRow`（Pager 联动）替换设置 6 分类 `SegmentedPillTabs`。
- [ ] P1：`CtSwitch`（拖拽/果冻/触感）接入设置；`CtSelectRow/List` 接入音质、睡眠、队列模式、添加歌单、设置默认音质；`CtSelectFrame` 接入外观模式。
- [ ] P1：`CtSearchField` + 本地候选 + 历史/热搜 `CtChip`；结果页签换 v2。
- [ ] P1：`CtToastHost`（show/enqueue/showUndo + 进度环 + 按暂停 + 上滑关闭）替换 `eventMessage`，接收藏/歌单/提示。
- [ ] P1：`AppleDialog` v2（滚动/键盘/图标/校验抖动/计数/状态 blur）；`AppleSheet` 拖拽关闭；`CtPullRefresh` v2；`CtLoadMore` 统一。
- [ ] P2：`CtBlurText/BlurCrossfade/BlurVisibility/RoomVisibility/CounterText/Bounce/MorphIcon/SymbolEffect/DrawIcon/ExpandableText`；逐项接入第 5 节页面。
- [ ] P2：强制 44dp 热区清单修复（`RetryPill`、搜索清除/取消、详情展开、队列模式按钮、播放页音量/紧凑页签）。
- [ ] P3：`CtSwipeRow`、宽度分级/限宽、Lint + 截图测试、组件文档与 AGENTS 更新。
