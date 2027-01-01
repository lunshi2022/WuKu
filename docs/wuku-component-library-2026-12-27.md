# 无酷组件库对照记忆（2026-12-27，对照 mochi-compose 源码 + 实机演示）

依据：`tmp/research/refs/mochi-compose`（草稿，勿提交/打包）逐文件源码规格；模拟器上已安装的 Mochi 演示应用 `ui.feice.mochi.demo` v0.1.449（MuMu display 6）逐页截图；无酷 `:core:designsystem` 与 `:app` 现有源码与模拟器截图。
原则：只借鉴**动效数值、交互规则、组件分工**，全部用 Kotlin 独立重写；不复制 Mochi 源码、glass shader、字体、图标、素材；不依赖其 AAR。

---

## 1. Mochi 规格速记（本案对照基准）

### 1.1 动效令牌（`anim/MochiMotionTokens.kt`）

| 令牌 | 时长/弹簧 | 阻尼 | 用途 |
| --- | --- | --- | --- |
| Page | 0.42s | 1.0 | 页面切换、sheet 展开 |
| Present | 0.42s | 0.86 | toast/对话框入场 |
| Pop | 0.36s | 0.78 | 对话框入场缩放、选择高亮 |
| Control | 0.34s | 0.86 | 通用控件（取消按钮展开、房间可见性） |
| Settle | 0.28s | 1.0 | 收束/退场、高度动画 |
| QuickSettle | 0.16s | 1.0 | 极快收束、高亮拖尾 |
| Bounce | 0.34s | 0.55 | 符号弹跳 |
| PressDown | 0.22s | 0.62 | 按压缩放 |
| PressRelease | 0.38s | 0.62 | 松手回弹 |
| Fade / FadeOut | 150ms / 120ms | — | 透明度过渡 |
| 高亮释放/取消 | 350ms / 120ms | — | 列表行按压高亮 |

弹簧换算：`stiffness = (2π/r)²`，`visibilityThreshold = 0.0005`。

### 1.2 按压光斑（`effect/glow/MochiGlow.kt`）

| 项 | 规格 |
| --- | --- |
| 颜色 | 白，浅色 α0.30 / 深色 α0.22 |
| 跟随 | response 0.32s，damping 0.78 |
| 半径 | `(short*1.2 + long*0.15)` clamp 40–160dp |
| 按下 | 半径先 snap 到 0.35R 再弹簧到 R（0.6, 1.0）；强度弹簧到 1（0.2, 1.0） |
| 松手 | 强度弹簧到 0（0.5, 1.0） |
| 循环 | 仅按住或 intensity>0.001 时跑帧；静止阈值 \|Δ\|<0.3px 且 \|v\|<5px/s |
| 光斑 | 12 个径向色标 r=i×0.16 (i=0..11，末端 1.76)，body(r)=0.85·exp(-r³·1.6)，末位权重 0；输出 α=body×0.28，BlendMode.Plus；裁剪到轮廓 |
| 列表行 | 不缩放/不光斑，仅按下叠加 onSurface α0.07(浅)/0.10(深)，滚动容器内延迟 90ms，快点按回放 90ms 脉冲 |

### 1.3 果冻与橡皮筋（`effect/elastic/MochiElastic.kt`）

- 橡皮筋：`rubberBand(o, dim, max) = sign·(1 − 1/(|o|·0.55/dim + 1))·dim`，上限 max。
- 跟随弹簧：240Hz 半隐式欧拉子步，dt clamp [0, 1/20]，首步 1/120。
- `jellyStretch(v) = (v·0.045).coerceIn(-0.10, 0.16)`；`jellyCrossScale(s) = 1/(1 + s·0.6)`。
- 按压形变：scale 0.96 (0.24, 0.62)；跟手位移 3dp = follow·tanh((finger−center)/halfExtent)（0.3, 0.7）；拉伸 `1 + |shift|/size·0.6`；减弱动态关闭。

### 1.4 组件规格索引

| 组件 | Mochi 规格要点 |
| --- | --- |
| 按钮 | 按压缩放 1.08、跟手 4dp（hero 5dp）、最大增长 6dp；非玻璃缩放 (0.26, 0.6)、位移 (0.3, 0.7)；玻璃 flex 1.875%；文字按钮最小高 48dp、内边距 24×12；图标 36/48/56/64/72；条按钮 44dp；光斑仅 intensity>0.01 才画 |
| 列表 | 行高 ≥52dp、内边距 16×15、前导图块 28dp 圆角 6.25dp、间距 15dp；分组圆角 26dp、间距 28dp；标题 17/22、副标题 15/20；按压平铺高亮（见 1.2）；分隔线随相邻行按压渐隐 |
| 滑动行 | 动作宽 76dp；圆点 → 胶囊形变；全滑阈值 max(0.6w, open+32dp)，速度 250dp/s；开 (0.34, 0.86)、关 (0.28, 1.0) |
| 开关 | 轨道 64×28dp，内缩 2dp，拇指 38×24dp，行程 22dp；位置 (0.36, 0.68)，拖动 (0.12, 1.0)，按压 (0.24, 0.70)；果冻 s=jellyStretch(vel·travel/38)·0.6，宽 38·lerp(1,1.22,k)·(1+\|s\|)，高 24·lerp(1,1.34,k)·crossScale；越界 rubberBand(raw−c, 1, 0.12)；拖动过 0.5 刻度触感、松手确认触感；绿轨 #34C759 + 白拇指；禁用淡 0.4 |
| 页签 | 最小高 44dp，指示条 3dp 圆角、宽 0.64×tabWidth，Settle；滚动 16dp / 固定 4dp 边距；按压高亮 + 光斑 |
| 底部栏 | 高 64dp，项 92dp，胶囊内缩 4dp；指示弹簧 (0.42, 0.72)，按住 (0.22, 0.86)，拖尾 (0.24, 0.9)/(0.16, 0.9)；整条跟手 (0.3, 0.62)、rubberBand 上限 5dp；按压抬升 1.12；图标回弹深度 0.16；标签模糊显现 |
| Chip | 高 34dp、内边距 14dp；按压缩放 1.06、最大增长 4dp、跟手 4dp；光斑白 .28/.16 |
| 滑块 | 拇指 38×24、轨 6dp、最大拉伸 10dp、刻度点；拇指 (0.2, 0.82)、拖 (0.08, 1.0)、按 (0.24, 0.7)、松手拉伸 (0.26, 0.62)；步进 46×34，长按 500ms 后 180ms×0.86 递减到 40ms |
| 搜索栏 | 胶囊高 36dp（整条 44dp），底色 onSurface α0.08，放大镜 18dp，间距 8dp，输入 16/24；占位 180/90ms；清除槽 32×高、18dp 圆徽 α0.6、字形 8dp/1.6dp，Pop 进/Settle 出（α+scale 0.5→1，无位移）；取消宽度弹簧 Control，α Fade 150/FadeOut 120，按钮玻璃、高=条高、字形 12dp/1.8dp；仅在内部松手才请求焦点 |
| 下拉菜单 | 面板宽 232dp、项高 52dp、面板圆角 20dp（液态玻璃 32dp/项 42dp）；开 450ms、关 500ms；开弹簧 stiffness 400/damping .754；圆角弹簧 324/.75 延迟 70ms；水滴弹簧 165/.8；内容模糊 4dp；高亮前/后段 0.19/0.78 与 0.32/0.86；按压块 0.96 + 3dp 跟手；项光斑 (0.16, 0.8) |
| 对话框 | 最大宽 320dp、内边距 36dp、圆角 38dp、按钮高 48dp、内缩 14dp；入场 Pop（0.36, 0.78）scale 1.12→1，退场 Settle（0.28, 1.0）scale 1→0.94；α 在前 35% smoothstep；遮罩黑 0.3 浅/0.5 深、不模糊；预测返回 scale×(1−0.1·back) + 位移 12dp·back；按钮跨间隙滑动选中 + tick |
| 底部抽屉 | 中档 top=max(h×0.5, largeTop)，大档=statusTop+12dp；打开 Present，中→大 Page，关闭 Settle；越顶橡皮筋 48dp；收束投影 + v×0.22s；圆角 max(screenCorner,32dp)−gap clamp 0–48；把手 36×5dp α0.35 y=6dp；背景 1−0.07·largeness；遮罩 0.7·presence+0.3·largeness |
| 内容过渡 | MochiBlurCrossfade 默认 7dp / 隐藏 scale 0.86 / 入 480ms / 出 280ms；α=smoothstep(0,0.86,p)，blur=blurDp·(1−p^1.6)，scale=hidden+(1−hidden)·p_raw；Preset：Replace/Appear(9dp,0.78)/Subtle(3.5,0.96)/Depth/Counter(5dp,0.94,slide 0.55) |
| 数字滚轮 | `MochiCounterText`：字符节距 0.8×inkHeight，每格 45°，单元格 0.5–0.85 处淡出，下沉缩放；按速度附加缩放/α/模糊；另有 `MochiRollText` 滑入淡入 |
| 房间/位移/高度 | `MochiRoomVisibility` Control，已进入=smoothstep(0.35,1,fraction)，scale lerp(0.86,1)；`MochiShift` 0.34/0.86；`MochiAnimateHeight` Settle |
| 符号效果 | BounceUp 三段 (0.88,0.1,0.8)→(1.1,0.3,0.75)→(1,0.34,0.55) |
| 形状 | G2 smoothing=1.0（外扩 r·(1+0.528·smoothing)），全半径即胶囊；阶梯 4/8/12/16/20/28/32/48；同心内圆 max(outer−inset, 4dp)；阴影档 contact/contactPressed/low/raised/lifted/floating |
| 主题 | seed #FF2B6A5A；字体 largeTitle 34/41 Bold、navTitle 17/22 SemiBold、body 17/22、subhead 15/20、footnote 13/18；间距 page 16 / section 28 / stage 36、内容 max 640；disabled α0.40；填充 onSurface α0.12/.24；遮罩 .30/.50；过滚 rubberBand 0.65 / stiffness 150 / damping 1；滚动边缘模糊 22dp；玻璃材料 blur 8/16/22pt，press flex 1.875% |

### 1.5 模拟器实拍 Mochi 演示应用（display 6）

- ToastPage：顶部居中浅色玻璃/白胶囊，与页头重叠；墨色字「已取消收藏」、墨色倒计时圆环、绿色「撤销」。
- 搜索页：灰色胶囊输入框、清除圆盘、聚焦后右侧出现独立圆形 X 取消。
- SwitchPage：64×28 绿轨白拇指（#34C759），未开为灰轨；禁用行整体淡出；蓝 radio/checkbox（#007AFF）及三态复选。
- SegmentedPage：灰胶囊轨道 + 白色胶囊拇指，拖动实时拉伸；数字模糊滚轮「8485 步」→「8.2 GB」；下划线页签。

---

## 2. 无酷组件库现状（`:core:designsystem` 底座）

| 文件 | 内容 | 与 Mochi 的关系 |
| --- | --- | --- |
| `CtMotion.kt` | `CtMotionTier`(Page/Present/Pop/Control/Settle/QuickSettle/Bounce/PressDown/PressRelease)、`stiffnessFor(response)`、`spec`、`LaunchedEffect` 禁用回退、`LocalCtMotionEnabled` | 令牌一一对应（首次 P0 已建） |
| `CtShapes.kt` | `CtShapes` 阶梯 8/12/16/20/24/28/32、capsule、`rounded/topRounded/concentric/innerRadius`；Kyant capsule G2 连续拐角 | 对应 Mochi G2 smoothing=1.0 |
| `CtGlow.kt` **新** | `CtGlowSpec`、`CtGlowDefaults.spec(dark)`（白 α0.22/0.30）、`radius(size,density)`、`CtGlowState`(intensity/radius Animatable + 单帧 follow 循环)、`rememberCtGlowState`、`Modifier.ctGlow(state, shape, origin)`、`drawCtGlowBody` 12 色标 `Brush.radialGradient` + `BlendMode.Plus` α×0.28、静止阈值 0.3px/5px/s、`snap()` | 独立重写，数值按 §1.2 |
| `CtElastic.kt` **新** | `ctRubberBand`、`ctSpringStep`(240Hz 半隐式欧拉)、`ctJellyStretch`、`ctJellyCrossScale`、`internal CtFollow2D`、`Modifier.ctPressDeform(scale=0.96, follow=3dp)` | 数值按 §1.3 |
| `CtContent.kt` **改** | `CtBlurCrossfade` 改为 Mochi 曲线：Enter 0.48s / Exit 0.28s、`HiddenScale 0.86`、输出窗口 330ms；逐槽 `Animatable` 走 damping 1.0 弹簧；`alpha=smoothStep01(p/0.86)`、`scale=0.86+0.14p`、`blur=blurRadius·(1−p^1.6)`，默认 7dp；关动画/关模糊直接静态；另有 `CtBlurText`、`CtRoomVisibility`、`CtCounterText`、`ctSymbolEffect` | 对应 MochiBlurCrossfade |
| `CtSwitch.kt` **改** | 参数新增 `glowSpec`；64×28dp、拇指 38×24dp、pad 2dp、行程 22dp；`CtFollow2D` 240Hz 循环：拖动 (0.12, 1.0)、松手 (0.36, 0.68)、按压 (0.24, 0.70)；越界 `ctRubberBand(raw−c, 1, 0.12)`；`s=ctJellyStretch(speed)·0.6`，拇指宽/高/横缩按 §1.4；过 0.5 刻度 tick、松手确认触感；按压光斑；RTL 镜像；48dp 扩展热区 | 对应 MochiSwitch |
| `CtHaptics.kt` / `CtAdaptive.kt` / `CtExpandableText.kt` | 触感档位、`CtDefaults.maxContentWidth 640`、展开收起 | 对齐 Mochi 640dp 内容限宽 |
| `LiquidGlass.kt` | `GlassPalette/GlassFinish/GlassPolicy`、`Modifier.liquidGlassSurface(...)`（暖色玻璃表面，非 Mochi shader） | 无酷自有材质体系 |

---

## 3. 应用层组件逐项对照（`:app/.../apple/`）

| 组件（文件） | 无酷现状 | 对标 Mochi | 本轮（12-27）改动 | 验证 |
| --- | --- | --- | --- | --- |
| 玻璃按钮 `GlassButtons.kt`（`GlassCircleButton/GlassPillButton/GlassButtonSurface`） | 暖色玻璃、双态、弹簧缩放、静态回退、44dp 热区、`PressDown/PressRelease` | 光斑 + 跟手缩放 | 接入 `CtGlowState`：按压 `glow.press(event.pressPosition, CtGlowDefaults.radius(...))`，松手/取消 `glow.release()`，`.ctGlow(glow, shape)` | 模拟器「清除封面缓存」按住截图可见中心提亮；未逐按钮验证 |
| 选择/菜单 `CtSelect.kt`（`CtSelectRow/CtMenuRow/CtSelectFrame/CtChip/CtSelectionMark`） | Radio/Check/Checkbox 标记、高亮、按压 | 行高亮 150/350 + 光斑；Chip 1.06 + 光斑 | 行与菜单项加 `rememberInteractionGlow`、高亮 tween 150/350、`ctGlow(rounded(14dp))`；`CtSelectFrame` 加光斑；`CtChip` 按压缩放 1.06（PressDown/PressRelease）+ 胶囊光斑 | 编译 + 代码审查；模拟器未单独截图 |
| 分段 `CtComponents.kt` `CtSegmented` | 双字重、拖选、果冻拖尾、前后两块 `Animatable`、tab 合拢收窄、触感 | 轨道 + 白拇指拖动拉伸、越界回弹、整条跟手 | 接入光斑；跟手 (0.22, 0.86)/拖尾 (0.16, 0.9)、松手 (0.42, 0.72)/(0.24, 0.9)；整条位移 rubberBand + (0.30, 0.62)；`trackOriginX/thumbOriginX` 供光斑 `origin`；越界 `ctRubberBand(..., 0.35f)` | 模拟器旧包已录：左拖越界整条左移、轨道左延被裁、松手回弹 |
| 开关 `CtSwitch` + `SettingsScreen.SettingsToggleRow` | 应用内唯一调用在设置页 | 绿轨白拇指；深色下白拇指 | 设置行传 `glowSpec(colors.dark)`；`checkedThumb = Color.White`（原 `colors.onAccent` 深蓝）；未开轨道 `textPrimary α0.20/0.13`，未开拇指深色 #F2E9E2/浅色白 | 新包模拟器：播放页「淡入淡出/显示音质角标」为青轨白拇指（截图 `sw_new.png`）；拖/按帧来自上一包 |
| 页签 `CtTabs.kt` `CtTabRow` | 下划线按真实文本测量、follow 弹簧、自动居中、双层文本交叉淡化 | 指示条 0.64 宽、按压高亮 + 光斑 | 每项独立 `InteractionSource`；按压高亮 `pressAmount` tween 150/350，`drawBehind` 内缩 6dp、圆角 12dp、`textPrimary α0.07`；光斑 shape `RoundedCornerShape(16dp)` | 模拟器：按住「外观」出现内缩圆角高亮背板 `t1c.png` |
| 搜索栏 `CtSearch.kt` `CtSearchField` | 聚焦展开玻璃「取消」、清除圆盘、占位交叉淡入淡出、忙碌 morph、按压 | §1.4 搜索栏 | 本轮未改（此前 P0–P3 + 12-27 §6 重写已对齐） | 模拟器旧包已验证展开/清除/淡出 |
| Toast `CtToast.kt` `CtToastHost` | 顶部居中玻璃胶囊（`LocalAppleColors` 深色主题下为暗玻璃白字）、`animateContentSize` (0.34, 0.86)、内容 `CtBlurCrossfade` 4dp；按压光斑；倒计时环 22dp；上滑关闭橡皮筋；按住暂停；点击触发/关闭 | 顶部胶囊、撤销环、按住暂停、上滑关闭、光斑 | 入场 `slideInVertically(spring(0.78, 0.36)){-it} + fadeIn(150) + scaleIn(0.9→1)`；退场 `slideOutVertically(spring(1.0, 0.28)){ -it/2 } + fadeOut(140) + scaleOut(0.92, 180ms)`；玻璃表面 `elevation 14dp`；`.ctGlow(glow, capsule)`；底部 `onPause/onResume` 重算剩余环 | 新包模拟器：无按钮提示「已清除封面缓存，仅公开封面图片」顶部居中、压住页头、暗玻璃白字 `toast_nc.png`；**带「撤销」环的提示本轮未在登录账号上触发**（避免真实写操作），环/拖动/暂停仅代码审查 |
| 对话框 `CtDialogs.kt` `AppleDialog` + `AppleDialogAction` | 玻璃卡 + 浓玻璃 `dialogGlassTint`、可滚动、IME 避让 | 最大宽 320、圆角 38、内边距 36、Pop 入/Settle 出 1.12↔1/0.94、遮罩 .3/.5、按钮光斑 | 本轮几何改为圆角 **36dp**、水平 32dp、`widthIn(max = 360dp)`；遮罩黑 0.46 深/0.28 浅；入 spring(0.78, 0.36) 1.12→1，出 spring(1.0, 0.28) 1→0.94；α 前 35% smoothstep；动作按钮 48dp、按压缩放 0.965、`rememberInteractionGlow` + `ctGlow(CircleShape)`；三色 Primary/Neutral/Destructive | 新包模拟器：「关于→更新日志」玻璃卡圆角更大、宽度 360dp 封顶、遮罩变暗 `dlg_ns.png`；退场尺寸/淡出帧 `dx_grid.png`（旧几何）；入场缩放入场未录到；按钮光斑仅代码审查 |
| 底部抽屉 `AppleSheet`（`CtDialogs.kt`/Overlays） | 顶部把手拖拽关闭 | §1.4 抽屉 | 本轮未改 | 既有模拟器验证；未按 Mochi 分档/圆角/联动重做 |
| 下拉菜单/原地小窗 | `openSongMenu`、紧凑内缩胶囊 + denseTint、搜索「…」morph 小窗 | 232dp 菜单、450/500ms、圆角弹簧、水滴、模糊 4dp | 本轮未改 | 既有模拟器验证 |
| 滑动行 `CtSwipeRow.kt` | 半滑回弹/停靠、全滑触发、胶囊移除、触感 | 76dp 动作、全滑 0.6w、250dp/s、圆点→胶囊 | 本轮未改；用于本机歌单曲目 | 编译 + 代码审查（库内多为云歌单，未实机走查） |
| 下拉刷新 `CtPullRefresh.kt` | 自研 `NestedScrollConnection`、三柱均衡器 | 过滚 rubberBand 0.65 / 150 / damping 1 | 本轮未改 | 既有 |
| 底部栏/Dock `LiquidChrome.kt`/`AppleRoot.kt` | 暖色玻璃 Dock、选中白盘、迷你条 | 64dp/92dp 项、胶囊指示弹簧、水滴拖尾、整条跟手、图标回弹、标签模糊 | 本轮未改（结构不同，保留无酷暖色玻璃与现有选中态） | 既有模拟器验证 |
| 数字滚轮 `CtCounterText`（`CtContent.kt`） | 旧版简化计数 | MochiCounterText 字轮几何 | 本轮未改；新曲线仅用于 `CtBlurCrossfade` | JVM 单测 + 既有模拟器（个人中心） |
| 图标/符号 `CtIconSet.kt` | 自建 Lucide 子集、`CtHeartIcon` 空/实心 + `ctSymbolEffect` | BounceUp 三段 | 本轮未改 | 既有 |
| 内容过渡 `CtBlurCrossfade` | 见 §2 | 见 §1.4 | 本轮改为 Mochi 曲线 | 编译 + 单测；模拟器仅间接（Toast 内容切换） |
| 主题/令牌 | `AppleTheme.kt` 暖色深/浅、`CtDefaults` 640dp、`settings` 玻璃、`CtMotion` | Mochi 绿/蓝 seed 为 iOS 演示色 | 不套用 Mochi 配色（保持无酷暖色 + 青色 accent + 红心 `colors.favorite`）；只借数值与节奏 | — |
| 权限/证据/真实数据 | `EmbeddedBackend`、计数仅真实上游 | — | 本轮不涉及协议 | — |

---

## 4. 差距清单与路线图（按收益排序）

| 优先级 | 差距 | Mochi 参照 | 建议落点 |
| --- | --- | --- | --- |
| P1 | **底部栏选中胶囊/按压回弹**：现无每项按压抬升 1.12、图标回弹深度 0.16、指示胶囊弹簧跟手 | TabBarState（0.42/0.72、按住 0.22/0.86、拖尾 0.24/0.9） | `LiquidChrome.kt` Dock 项自绘指示胶囊；注意保持暖色玻璃与白盘选中态 |
| P1 | **对话框按钮选中滑动 + tick**（Mochi 对话框按钮在按下时高亮块跨间隙滑到按钮、配合触感） | Dialog 规格 | `AppleDialogAction` 增加高亮块、`CtHaptics.tick` |
| P1 | **数字滚轮** `CtCounterText` 对齐 MochiCounterText 字轮几何（节距 0.8×ink、45°、0.5–0.85 淡出、速度模糊） | `MochiCounterText` | `CtContent.kt`；用于个人中心统计/存储数值 |
| P2 | **滑块/步进**（无酷当前音量、播放进度是自定义手势）——Mochi 滑块拉伸、刻度、步进长按加速 | Slider 规格 §1.4 | 音量直滑/定时面板可借拉伸与刻度 |
| P2 | **下拉菜单液态圆角**（圆角弹簧、水滴指示、4dp 内容模糊、232dp 宽） | Dropdown 规格 | `CtSelect.kt` 菜单/队列模式菜单 |
| P2 | **Sheet 分档/圆角联动/背景缩放** | Sheet 规格 §1.4 | `AppleSheet` |
| P2 | **阴影档位令牌**（contact/low/raised/lifted/floating） | 形状规格 | `:core:designsystem` 新增 `CtElevation`，替换散落 `shadow(elevation)` |
| P2 | **滚动边缘模糊 22dp + 内容模糊** | 主题规格 | 需 `glass_blur` 开时；性能未测，谨慎 |
| P3 | **滑动行圆点→胶囊形变** | Swipe 规格 | `CtSwipeRow` 动作区 |
| P3 | **预测返回**（scale×(1−0.1·back)+12dp·back）用于对话框/Sheet | Dialog 规格 | `CtDialogs.kt` |
| P3 | **按压形变 `Modifier.ctPressDeform`** 接入卡片/按钮（目前只写入 `CtElastic.kt` 未接入页面） | 形变规格 §1.3 | 详情封面/个人中心卡片等 |
| 不照搬 | Mochi 的 iOS 绿/蓝配色、glass shader、字体、图标、演示文案 | — | 保持无酷暖色体系与原创素材 |

---

## 5. 本轮改动文件清单（2026-12-27）

- 新增：`core/designsystem/.../CtGlow.kt`、`core/designsystem/.../CtElastic.kt`、`app/.../apple/CtPressGlow.kt`、本文件。
- 修改：`core/designsystem/.../CtContent.kt`（CtBlurCrossfade 曲线）、`CtSwitch.kt`（glowSpec + 光斑 + 参数校准）、`app/.../CtToast.kt`、`CtDialogs.kt`、`CtTabs.kt`、`CtSelect.kt`、`CtComponents.kt`（CtSegmented）、`GlassButtons.kt`、`SettingsScreen.kt`（深色光斑 + 白拇指）。
- 参考草稿：`tmp/research/refs/mochi-compose`（不提交、不打包）；截图/录屏在会话 scratchpad（非交付）。

## 6. 验证与证据层级（2026-12-27）

- 构建：`cd E:\AI\android && gradle.bat testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`。
- 单测：`:app` 29 套件 151 项、`:core:data` 11 套件 76 项、`:core:designsystem` 4 套件 14 项，**44 套件 241 项，0 失败**。
- 产物：`dist/wuku-debug.apk` 94,069,594 bytes，SHA-256 `76f7fd19af0ca2df37990786d0dba29e6c6deb37978f0d27b6e5db7f1fcaeeea`；`adb install -r` 到 `emulator-5554` 成功，`am force-stop` 后 `am start -W` 冷启动 TotalTime 1889ms；主页正常。
- 模拟器实拍（MuMu 1440×3200，522dpi≈3.2625px/dp，441dp 宽；系统动画缩放 0.5；无酷在 display 10 `local:4619827446303777033`，输入 `adb shell input -d 10 ...`，截图 `screencap -d <uniqueId>`）：
  - 设置「播放」：淡入淡出/显示音质角标 = 青轨白拇指；未开开关灰轨浅拇指（`sw_new.png`）。
  - 设置「关于→更新日志」：圆角 36dp、360dp 封顶玻璃卡、暗遮罩、标题/滚动正文/关闭胶囊正常（`dlg_ns.png`）。
  - 设置「存储」：按住「清除封面缓存」可见中心光斑（`btn_hold_c.png`）；松手后顶部暗玻璃白字提示（`toast_nc.png`）；提示前缓存读数 1.0 MB，清除后读数未复截（前一轮同按钮已验证 52.1 MB → 0 B）。
  - 设置页签按压缩放高亮（`t1c.png`，上一包）、分段越界回弹（上一包 `d9_dragc*.png`）、开关按/拖帧（上一包 `sw*.png`）、对话框退场淡出缩小（`dx_grid.png`，旧几何录屏）。
- **未验证（仅编译/单测/代码审查）**：带「撤销」环的 Toast 倒计时/按住暂停/上滑橡皮筋（需真实写操作，登录着真实酷狗账号，未触发收藏或歌单写）；对话框入场缩放入场帧与按钮光斑；选择行/菜单行/Chip/分段光斑逐项截图；`ctPressDeform` 接入后的视觉；真机、低端帧率/耗电、触感手感、TalkBack、系统动画缩放=0 回退；录屏 10–20fps 只能证明关键帧而非 60fps 流畅度。
- 账号保护：模拟器内 App 处于真实账号登录态，本轮未点收藏、未进行任何云写操作；测试只切换设置开关（已还原）并清除了公开封面缓存。

## 7. 维护规则

- 新增/修改公共组件时：先在本文件登记「Mochi 规格 → 无酷实现 → 验证等级」；组件只放在 `:core:designsystem`（无业务依赖）或 `:app` 的 `Ct*.kt`/`GlassButtons.kt`；不引入 Mochi 源码/素材。
- 动效数值集中在 `CtMotion.kt` / `CtGlow.kt` / `CtElastic.kt` / `CtContent.kt`，页面不手写魔法数；所有新动效必须遵守 `LocalCtMotionEnabled` 与 `LocalCtBlurEnabled`。
- 每次视觉改动后按 §6 流程重打包、安装、截图，并在本文件与 `docs/ui-components-2026-12-26.md` 记录证据层级。

---

## 8. 2026-12-27 第三轮：直接引入 Mochi 依赖，统一歌曲「⋯」菜单

### 8.1 起因与根因诊断

用户发了 4 张截图：同一首歌「⋯」菜单出现三种结果——每日推荐详情是「带标题头 + 取消」的深色底部 Sheet；收藏歌单详情是深色小窗；播放页是白色不透明 popover；并指出展开/缩小动效与 Mochi 不一致。逐处查源码后根因是**同一个菜单被三条独立路径分别实现**：

| 入口 | 旧实现 | 触发条件 |
| --- | --- | --- |
| 每日推荐详情行 | `SongActionSheet` 底部 Sheet（标题头+取消） | 调 `vm.openSongMenu(song)` 未传 anchor |
| 收藏/本机歌单详情行、搜索行 | `SongActionMorphHost` → `GlassMorphOverlay` 深色紧凑小窗 | 传入了 `moreBounds` anchor |
| 播放页 / 歌词页紧凑头 | 同一 host 但 `matchMeloxButton=true` → 白 95% 不透明 + `meloxPanelColors` | `onPlayer=true` |
| 歌词页紧凑头（独立） | `MeloXMoreButton` 自带一套弹簧 | 独立实现 |

即：图标（MoreVert vs MoreHoriz）、容器、配色、锚点、弹簧各写各的。同类「自写多份」问题还存在于开关（`CtSwitch` 自绘 vs 设置行）、分段（`CtSegmented` 自绘）、页签（`CtTabRow` 自绘）、轻提示（`CtToastHost` 自绘）。

### 8.2 决策：直接依赖官方 Maven 产物

用户明确指示「还是不行就直接引入 mochi 的，不自己写了」。改为：

- `android/app/build.gradle.kts` 新增 `implementation("io.github.feice11:mochi-compose:0.7.0")`、`implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.5.2")`。Mochi 为 Apache-2.0（Maven Central 最新即 0.7.0，0.7.1 尚无产物）；只在设置「关于→开源组件」补充署名条目（`CLEARTUNE_LICENSES`），未复制其源码/shader/素材/字体/图标/配色，无酷仍保留暖色主题、青色 accent、红心。
- 草稿：`tmp/research/refs/mochi-compose`、`tmp/research/mochi-0.7.0`（0.7.0 sources jar 解包，查 API 用），均不提交/不打包。

### 8.3 统一桥接与迁移清单

| 文件 | 改动 |
| --- | --- |
| `app/.../apple/MochiBridge.kt`（新增） | `rememberMochiColorScheme(AppleColors)`：把无酷暖色 `AppleColors` 全量映射到 `MochiColorScheme`（accent/primary、elevated/surface 合成、warning/error 等）；`MochiToastBridge(AppleToast?, onAction)`：`rememberMochiToastState` + `MochiToastHost`，null→`dismiss()`，普通→`show(title,durationMillis)`，带动作→`showUndo(title,actionLabel,durationMillis){onAction()}`；`MochiSegmented(options,selected,onSelect,...)`：`persistentListOf` + `MochiSegmentedControl`（compact 32dp/12dp 内边距/1.10 缩放，否则用默认 36dp/14dp/1.14），选中文字=accent、未选=textSecondary、阴影透明；`CtMochiTabRow(labels,selectedIndex,onSelect)`：`MochiTabRow` |
| `AppleTheme.kt` | `ClearTuneAppleTheme` 内包 `MochiTheme(colors = rememberMochiColorScheme(colors), materials = glassBlur ? mochiGlassMaterials(scrollEdge=null) : MochiMaterials(scrollEdge=null), systemBarAppearance = false)`；`LocalAppleColors` 与 `MaterialTheme` 保留 |
| `app/.../apple/SongMenu.kt`（新增） | **唯一歌曲菜单** `SongMenuButton(song,state,vm,modifier,fromPlaylistId,buttonSize,iconSize,icon,iconTint,menuWidth,enabled,onClick)`：内部 `MutableState expanded`，`buildList{}.toPersistentList()` 生成 `MochiItem(label, destructive, icon, divider)`；各项：`从头播放这首歌/立即播放`、`下一首播放`、红心项（`正在同步喜爱状态…`/`取消喜爱`/`添加到喜爱的歌曲`，`Favorite/FavoriteBorder` 着色 `colors.favorite`）、`添加到歌单`、当 `fromPlaylistId!=null` 时追加 `divider=true, destructive=true` 的 `从这张歌单中移除`；交 `MochiIconDropdown(items, onItemClick={}, selectedIndex=-1, behavior=MochiDropdownDefaults.iconBehavior(), physics=MochiDropdownDefaults.physics(), menuWidth=220dp)`；徽标 `Icons.Rounded.MoreHoriz` 默认 `textSecondary`、播放页 `MeloXWhite 0.96` |
| `AppleComponents.kt`、`DailyTrackRows.kt` | `AppleSongRow`/`DailyTrackRow` 的 `onMore: (Rect?)->Unit` 改为 `more: (@Composable ()->Unit)?`，删 `moreBounds`/旧按钮；行尾 44dp 热区直接渲染 `more()` |
| `DetailScreen.kt` | 每日推荐行：`SongMenuButton(buttonSize=34dp, iconSize=18dp)`；榜单/歌单/艺人/专辑行：`SongMenuButton(fromPlaylistId=visual.localPlaylistId, buttonSize=36dp)` |
| `PersonalCenter.kt` | 收藏/历史歌曲行 `SongMenuButton(36dp)`；删除 `LogoutConfirmDialog`/`ClearLocalConfirmDialog` 两套 raw `Dialog{}`，改由同一 `ConfirmDialog(title,message,confirmLabel,onDismiss,onConfirm,destructive)`（`AppleDialog` + `AppleDialogAction`，取消 Neutral、确认 Destructive）承担「退出登录？」「清空本机听歌记录？」 |
| `SearchScreen.kt` | `SearchSongItem`/`TopResultCard` 改 `more: @Composable ()->Unit`；歌曲行/TopResult/各 tab 全部 `SongMenuButton`（tab 头 40dp/21dp）；搜索结果分段改 `MochiSegmented` |
| `PlayerScreenNext.kt` | `MeloXArtworkPage` 删 `moreOrigin`/`MeloXCircleActionButton`，改 `more()`；`MeloXMoreButton` 退化为 `SongMenuButton(buttonSize=36dp, iconSize=20dp, iconTint=MeloXWhite 0.96, enabled)` 的包装（播放页/歌词紧凑头/更多入口同一控件） |
| `Overlays.kt` | 删除 `SongActionContent`/`SongActionSheet`/`SongMenuHolder`/`SongActionMorphHost`（三种旧样式全部消失）；`AppleOverlays` 只剩队列/定时/音质 morph 与 `AddToPlaylistSheet`；`CtToastHost` → `MochiToastBridge(state.toast, vm::performToastAction)`；歌词 Aa 里的 `CtSegmented` → `MochiSegmented(compact=true)` |
| `SettingsScreen.kt` | `SettingsOverlay` 页签 `CtTabRow` → `CtMochiTabRow`（`onSelect` 起协程 `pagerState.animateScrollToPage(index)`）；`SettingsToggleRow` 开关 `CtSwitch` → `MochiSwitch(MochiSwitchDefaults.colors(checkedTrack=accent, uncheckedTrack=textPrimary 20%/13%, thumb=White, thumbShadow=colors.shadow))`；两份分段 → `MochiSegmented`；`CLEARTUNE_LICENSES` 增加「Mochi Compose 0.7.0」与「kotlinx.coroutines 1.10.2 · kotlinx.collections.immutable 0.5.2」，「开源组件」副标题改为 `Compose · Media3 · Coil · Mochi 等许可` |
| `BrowseScreen.kt`、`LibraryScreen.kt` | 分段全部 `MochiSegmented` |

旧 VM `openSongMenu/dismissSongMenu` 与 `selectedSong/selectedSongPlaylistId/songMenuAnchor` 已无 UI 调用（VM 内仍会清空，未删）；`CtSwitch`（`:core:designsystem`）、`CtSegmented`、`CtTabRow`、`CtToastHost` 源码仍在但已无引用，后续可清理。

### 8.4 验证与证据层级（2026-12-27，仅模拟器）

- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`。测试：`:app` 29 套件 151 项、`:core:data` 11 套件 76 项、`:core:designsystem` 4 套件 14 项，**44 套件 241 项 0 失败**（未新增单测，本轮验证为编译+模拟器实拍）。
- 产物：`dist/wuku-debug.apk` **105,684,155 bytes**（debug 未混淆，较上轮 94,069,594 增加约 11.6 MB，主要来自 Mochi 依赖的 dex），SHA-256 `4e3997d1276788a887f702d77d52be70d335fd3aa6ff58e59440037b8f68cfea`；`adb install -r` 成功，`am start -W` TotalTime 2425ms，logcat 无 FATAL。
- 模拟器（MuMu 1440×3200，522dpi，360 宽截图 = 物理 ×4；无酷 在不同启动会落到不同 displayId，以 `dumpsys window displays` 的焦点屏为准）逐项截图：
  - 每日推荐详情：每行 Mochi 圆盘 ⋯ → 右侧锚定暖色深玻璃 `MochiIconDropdown`，4 行（立即播放/下一首播放/添加到喜爱的歌曲/添加到歌单），无标题头、无「取消」；点外部关闭（`d1z.png`/`d2s.png`）。
  - 收藏歌单详情（这些歌一听就心痛 25 首）、本机歌单详情（每日歌曲推荐20211025 30 首）：同一 4 行面板；本机歌单多一条分隔线 + 红色破坏项「从这张歌单中移除」（`pl1s.png`/`cp1s.png`）。
  - 播放页：同一深色玻璃 dropdown（从头播放这首歌/下一首播放/添加到喜爱的歌曲/添加到歌单），旧白底 popover 已消失（`p1s.png`/`p2s.png`）；歌词页紧凑头右侧为深色圆盘 ⋯（同控件，`ly0s.png`）。
  - 展开/收起动效（screenrecord 逐帧，`open_tile.png`/`close_tile.png`）：展开 = ⋯ 按钮液态鼓起 → 面板自按钮处 morph 铺开并轻微过冲；收起 = 内容先模糊 → 面板缩回按钮并果冻鼓起 → 按钮。为 Mochi 库自带，非自写。
  - 资料库分段（我创建的 40 / 我收藏的 118）、搜索分段（综合/艺人/专辑/歌曲）、外观分段（标准/强烈）、我的分段（官方账号/本机档案）：均为 `MochiSegmentedControl` 胶囊轨道+滑块，选中 accent 色；切换正常（`libs.png`/`lib2s.png`/`sr1s.png`/`mine0s.png`/`st3s.png`）。
  - 设置页签：`MochiTabRow` 六项 + accent 下划线，点击切换页并跟动（`st0s.png`–`st3s.png`、`lic4s.png`）。
  - 设置→播放/账号开关：`MochiSwitch` 灰轨/青轨+白拇指，切「播放页保持常亮」开→关还原（`sw1s.png`/`sw2s.png`/`accs.png`）。
  - 存储→清除封面缓存：读数 8.2 MB→0 B，顶部 Mochi 胶囊 Toast「已清除封面缓存，仅公开封面图片」自动消失（`ts1s.png`/`ts4s.png`）。
  - 歌词 Aa：白色玻璃小窗内 4 行 `MochiSegmentedControl`（字号 小/标准/大、字重 常规/加粗、对齐 居中/左对齐、动效 逐字/整行）+ 恢复默认，点外部关闭（`ly2s.png`/`ly3s.png`）。白色小窗内分段轨道为深灰底、选中项为亮色文字+浅滑块，与深色背景上的观感略不同（仅记录，未改）。
  - 我的→退出登录：点击弹出统一 `ConfirmDialog`（AppleDialog 玻璃卡，标题「退出登录？」+ 取消/退出登录两键，确认键红调）；点「取消」关闭，未退出登录（`cd1s.png`/`cd2.png`）。弹窗沿用 AppleDialog，偏冷暗，未改为 MochiDialog。
  - 设置→关于→开源组件：列表出现「Mochi Compose 0.7.0（下拉菜单 · 开关 · 分段 · 标签栏 · 轻提示） Apache-2.0」与 kotlinx.collections.immutable（`lic5s.png`）。
  - 主页、搜索热榜、热门好歌精选详情（15 首，每行同一 ⋯ 圆盘）正常渲染（`new0s.png`/`sr0s.png`/`fin0s.png`/`lic1s.png`）。
- **未验证 / 已知差距**：队列/定时/音质 morph 浮层与「添加到歌单」面板仍是自写 `GlassMorph`/`AppleSheet`，未换 Mochi；`AppleDialog`、`AppleSheet`、`CtSearchField`、`GlassButtons`、播放页进度/音量滑块、底部 Dock、评论区、`CtSwipeRow`、`CtSelect` 菜单均为自写，未迁 Mochi（Mochi 对应能力未接：MochiSlider/MochiDialog/MochiSheet/MochiSearchBar 等）；撤销 Toast（`showUndo` 倒计时环/按住暂停）需真实写操作，未触发；清空记录确认框未点开；榜单分类分段、宽屏播放页未实拍；真机、低端帧率、触感、TalkBack、系统动画缩放=0、release/minify 后包体未测；未新增单元测试覆盖 `SongMenuButton`/`MochiBridge`。
- 账号保护：模拟器为真实账号登录态，本轮未完成任何云写。**异常披露**：在歌词页想点「Aa」(物理 x≈1056) 时误点到相邻红心 (物理 x≈1200, 184)，触发一次 `toggleFavorite(尘缘叹)`，被曲目身份校验拦截并弹出错误 Toast「红心同步失败：这首歌缺少完整的酷狗曲目身份，请…」（`ly1s.png`），收藏数仍为 1976，无上游写入；之后未再触碰红心。

### 8.5 维护规则更新

- 同类控件只允许一个实现：歌曲「⋯」只用 `SongMenuButton`（MochiIconDropdown）；开关/分段/页签/Toast 只用 `MochiSwitch`/`MochiSegmented`/`CtMochiTabRow`/`MochiToastBridge`；禁止再按页面手写变体。
- 后续若继续迁 Mochi，先在 `MochiBridge.kt` 增加适配（颜色/材质/文案），再替换调用点；保留暖色 `AppleColors` 与 `MochiTheme` 的映射；不复制 Mochi 源码/素材，依靠 Maven 依赖与 Apache-2.0 署名。

## 9. 2026-12-27 第四/五轮：按钮/弹层/导航/刷新/滑杆全部改走 Mochi

用户要求「全部组件都使用 mochi」「效果也是，导航也是，主体也是」。本轮在 §8 基础上继续把自写控件与动效引擎替换为 Mochi 直接实现；不复制 Mochi 源码/素材，全部经 Maven 依赖 `io.github.feice11:mochi-compose:0.7.0`。

### 9.1 迁移清单（对照 §8 未迁项）

| 领域 | 原自写 | 现行 Mochi 实现 | 文件 |
|---|---|---|---|
| 底部玻璃导航 Dock | 自写四格 + 自写拖动/胶囊指示 | `MochiTabBar`（`MochiTabBarDefaults.behavior` gel/fuse/selected 标签、`MochiTabItem` 四栏、`MochiTheme.materials.bar` 真玻璃材质）+ `rememberMochiBackdrop`/`mochiBackdropSource` 全页背景捕获；收起态保留无酷紧凑圆点/迷你条过渡 | `LiquidChrome.kt`（`LiquidDockCapsule`）、`AppleRoot.kt` |
| 全局过度滚动/橡皮筋 | 自写 `CtElastic` 橡皮筋 | 根部 `ProvideMochiOverscroll`（`LocalOverscrollFactory`），所有 Lazy/scroll 容器走 Mochi Cresto | `AppleRoot.kt` |
| 下拉刷新/下拉指示器 | `CtPullRefreshBox` 自写拖动/箭头/进度 | `rememberMochiOverscrollEffect` + `rememberMochiRefreshState` + `Modifier.mochiRefreshHold` + `MochiRefreshIndicator`（Trigger 96dp/Hold 56dp/Rearm 16dp/24dp 环，accent 色）；保留原 `isRefreshing/onRefresh` 契约、30s 兜底 | `CtPullRefresh.kt` |
| 音量/胶囊滑杆 | `CtCapsuleSlider` 自写拖动 | `MochiSlider` 适配（44dp 高、38×24 白拇指、6dp 轨；act. accent / inact. 主题墨色，`onValueChange` 含点按，`onValueChangeFinished` 结束回调）；播放页音量已换 `CtCapsuleSlider` | `PlayerPanels.kt`、`PlayerScreenNext.kt` |
| 播放/收藏胶囊按钮 | 自写 Box+clickable | `GlassButtonSurface` 改 `MochiButton(Tonal)` + accent 内容色（修复 Filled 同色底导致播放入口图标不可见）；`GlassPillButton` 改 `MochiButton(Filled/Tonal)`；`GlassCircleButton` 保留 44dp 热区外壳 | `GlassButtons.kt` |
| 对话框 | 自写玻璃卡 | `AppleDialog`→`MochiDialog`、`AppleDialogAction`→`MochiButton`（`AppleDialog` 语义/调用点不变） | `CtDialogs.kt` |
| 底部面板 | 自写 `AppleSheet` | `MochiSheet` + `rememberMochiSheetState`（Large detent） | `Overlays.kt` |
| 搜索框/标签 | `CtSearchField`/`CtChip` | `MochiSearchBar` / `MochiChip` | `CtSearch.kt`、`CtSelect.kt`(`CtChip`) |
| 列表选择行 | `CtSelectRow` 自写行 | `MochiListRow` + `MochiRadioButton`/`MochiCheckbox` | `CtSelect.kt` |
| 滑动行 | `CtSwipeRow` | `MochiSwipeRow` | `CtSwipeRow.kt` |
| 空态/加载/返回 | `AppleEmptyState`/`AppleLoadingState`/`CtSubPageHeader` 返回 | `MochiEmptyState`/`MochiActivityIndicator`/`MochiBackButton` | `AppleComponents.kt`、`CtPageHeaders.kt`、`PersonalCenter.kt`(RoundIconButton→MochiIconButton) |
| 主题 | 自写色/材质 | `rememberMochiColorScheme` 暖色映射 + `mochiGlassMaterials`/`MochiMaterials`；`MochiTheme` 根包 | `AppleTheme.kt` |

### 9.2 仍为无酷自写（有明确理由）

- **页头大标题** `CtTabPageHeader`（28sp 左对齐）/`CtSubPageHeader` 标题文本：`MochiTitleBar` 居中标题并自带状态栏 padding，四栏全部为透明轻页头且各屏已自行 `statusBarsPadding()`，直接替换会双重留白且改变现有左对齐版式；返回键已用 `MochiBackButton`。
- **锚定 morph 浮层**（队列/定时/音质/歌词 Aa 的 `GlassMorphOverlay`）：从触发按钮原地展开的父子尺寸 morph 是 Mochi `MochiSheet`/dropdown 未提供的锚定能力（歌曲「⋯」已用 `MochiIconDropdown`）。
- **播放进度轨** `MeloXMediaRail`：必须画官方高潮 start 标记并在 start±3s 磁吸，`MochiSlider` 无标记/磁吸插槽。
- **FluidBackdrop 暖色流体背景、专辑封面占位/加载、迷你播放器胶囊、主页卡片/宫格、评论区楼层、`CtSelectionMark`/`CtMenuRow`/`CtSelectFrame` 等排布结构**：属业务内容/品牌视觉，不是通用控件。

### 9.3 验证与证据层级（2026-12-27，仅模拟器）

- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → BUILD SUCCESSFUL in 17s（`Task :app:testDebugUnitTest` 执行；基线 44 套件 241 项，本轮未新增单测）。
- 产物：`dist/wuku-debug.apk` 105,684,155 bytes，SHA-256 `56d4def714ee86bb427829cbd4b18c82ce751e660fefdaa23c18251bf1396979`；`adb install -r` Success；`am start -W` Status ok TotalTime 2715ms；交互期间 logcat 无 FATAL EXCEPTION。
- 实拍（模拟器 displayId 17 / uniqueId `local:4619827210700952848`，360px 缩略图）：`d5home_s.png` 主页 MochiTabBar 玻璃 Dock + 播放圆钮（图标可见）+ 迷你条；`d5search_s.png` 搜索页 MochiSearchBar 胶囊 + MochiChip；`d5browse_s.png` 榜单页 MochiChip 分类 + 播放圆钮；`d5detail_s.png` 榜单详情 MochiBackButton + Mochi Filled「播放当前列表」+ 每曲 MochiIconDropdown「⋯」；`d5back_s.png` 返回榜单；`d5fold_s.png` 上滚后 Dock 收为紧凑圆点 + 迷你条 + 独立搜索圆球；`d5pull_s.png` 滚回顶部下拉后页面完整；`d5pull2_s.png` 下拉中途捕获到 MochiRefreshIndicator 青色旋转环（下拉刷新触发，页面数据重取后无崩溃）。
- 真实账号保护：全程未点红心/收藏/云写/确认退出；下拉刷新为只读重取。前述歌词页误触红心已披露于 §8.4，本轮未再触碰。
- **未验证**：MochiDialog/AppleDialog 的显示与取消路径实拍、MochiSheet 非歌曲菜单场景、MochiListRow 设置行（音质选项）实拍、播放页音量滑块实机拖动（代码已接 MochiSlider）、收起态 Dock 点击展开、浅色主题、TalkBack、触感、真机、低端帧率、系统动画缩放=0、release/minify、宽屏/平板。

### 9.4 维护规则更新

- 导航只允许 `MochiTabBar`；下拉刷新/过度滚动只允许 Mochi refresh/overscroll 引擎；滑杆优先 `MochiSlider`；按钮只经 `GlassButtons.kt`（MochiButton 底座）；弹层只走 `MochiDialog`/`MochiSheet`/`MochiIconDropdown`。
- 新增自写控件前先核对 Mochi 是否有对应件；确需自写时在本文件 §9.2 登记理由。

## 10. 2026-12-27 第六轮：播放页深色 Mochi 作用域 + 图标/反馈/动效全面换 Mochi 件

用户截图：播放/歌词页头灰色玻璃圆里是红色空心红心，旁边实心白圆里图标不可见。用户指示「继续深入替换，和整理统一控件和组件，包括图标、效果等，最大程度去适配 mochi，哪怕重构整个软件」。

### 10.1 根因与修复（白圆里的「⋯」）

- **根因**：播放页舞台恒为深色（`rememberMeloXPlayerColors(封面取色)`），但 `NowPlayingScreenNext` 里 `LocalAppleColors` 与根 `MochiTheme` 仍是根主题（浅色 FLUID）。`MochiIconDropdown` 的 `iconDropdownColors()` 默认 `buttonColor = onSurface`，在浅色 MochiTheme 下为白底；而 `MeloXMoreButton` 又传 `iconTint = MeloXWhite` → 白底白图标，表现为实心白圆。红心仍是自绘空心 `CtLucide.Heart`，未与 Mochi 图标语言统一。
- **修复**：`PlayerScreenNext.kt` `NowPlayingScreenNext` 以 `rememberMeloXPlayerColors(song.coverUrl.orEmpty())` 为源生成 `rememberMochiColorScheme(colors)`，继承根 `MochiTheme.materials`，用 `CompositionLocalProvider(LocalAppleColors provides colors, LocalPlayerGlass provides playerGlass) { MochiTheme(colors = playerMochiScheme, materials = playerMochiMaterials, systemBarAppearance = false) { … } }` 包裹播放页主体。播放页内所有 Mochi 控件（IconDropdown、IconButton、ActivityIndicator、MorphIcon）现拿到深色语义（按钮/图标默认 `onSurface` 为白）。
- `SongMenu.kt`：`dropdownColors = MochiDropdownDefaults.iconDropdownColors(buttonContentColor = iconTint ?: MochiTheme.colorScheme.onSurface)`，按钮内容色跟随调用方/当前主题，不再硬编码。菜单内红心项改 `CtHeartIcon(filled = isFavorite, tint = colors.favorite, size = 20.dp)`。

### 10.2 图标与控件替换清单

| 领域 | 原实现 | 现行实现 | 文件 |
|---|---|---|---|
| 红心图标 | 自绘 `Icon(CtLucide.Heart/HeartFilled)` + 各页各自 `animateFloat` | `CtHeartIcon(filled, tint, size, contentDescription)`：`MochiMorphIcon(HeartFilled/Heart)` + `Modifier.mochiSymbolEffect(MochiSymbolEffect.Bounce(), trigger = filled)`，外层 `Box` 挂无障碍语义 | `CtIconSet.kt` |
| 红心使用点 | 播放页/歌词页/歌曲菜单/已喜爱标记/我的官歌/详情空态 | 全部 `CtHeartIcon`（19/20/13/12/30dp），颜色统一 `colors.favorite` | `PlayerScreenNext.kt`、`SongMenu.kt`、`AppleComponents.kt`、`PersonalCenter.kt`、`DetailScreen.kt` |
| 播放页圆形玻璃键 | 自写 `Box`+`clickable`+玻璃底 | `MochiIconButton(style = Tonal, colors = …copy(container = White `MeloXStage.actionFillAlpha`, content = White 0.96))`；播放页 `SongMenuButton` 遇半透明 `buttonColor` 由外层自绘同色圆底、下拉传 `Color.Transparent`（防 Mochi 把半透明色合成到面板色） | `PlayerScreenNext.kt`(`MeloXCircleActionButton`)、`SongMenu.kt` |
| 传输键/音量键/页键 | 自写 `Box`+`clickable` | `MochiIconButton(style = Text, colors = MeloXTextButtonColors())`；选中页键 `MochiButtonStyle.Tonal` 白盘 0.86/墨色 0.88，未选 Text 白 0.90；页键 `Bounce(trigger = selected)` + `semantics { selected }`；定时键 `Pulse(isActive)`；静音键 `Bounce(trigger = volume.audible)` + `MochiBlurCrossfade(Volume2/VolumeX)`；音量最大键 `enabled = currentStep < maxStep` | `PlayerScreenNext.kt` |
| 播放/暂停 | 自写 `Icon` + 缓冲转圈 `CircularProgress` | `MochiIconButton(Text, behavior = pressScale 1f / follow 0dp，去按压弹跳)` 包 `MochiMorphIcon(PlayFilled/PauseFilled)`（与图标页「换一个」同款 magic-replace；1.2dp 播放态偏移与 morph 同弹簧）；缓冲时 `MochiMorphIcon` 保持挂载 `alpha=0`、其上叠 `MochiActivityIndicator(color = MeloXWhite)`，转圈保持到 `isPlaying` 为 true 才收起 | `PlayerScreenNext.kt`(`MeloXPlayPauseButton`) |
| 加载指示器 | `CircularProgressIndicator`/自绘环 | `MochiActivityIndicator`（播放页 2 处、浮层 QR 30dp、状态 15dp、音质徽标 10dp、变慢验证 14dp、主页/浏览/搜索/评论/歌词/续载等） | 多文件 |
| 模糊文字 | `CtBlurText` | `MochiBlurText` | `Overlays.kt`、`PlayerPanels.kt`、`SettingsScreen.kt` |
| 外观模式选中标记 | 自写勾 | `MochiSelectionCheck(selected)` | `SettingsScreen.kt` |
| 列表行/单选复选 | `CtSelectFrame`/`CtSelectRow`/`CtMenuRow` 自写 | `MochiSelectFrame`、`MochiListRow` + `MochiRadioButton`/`MochiCheckbox`/`MochiSelectionCheck` | `CtSelect.kt` |
| 模式芯片/提示切换 | 静态图标 | 模式芯片 `Bounce(trigger = mode)` | `Overlays.kt` |
| 长列表滚动指示 | 无（Mochi 默认关） | `.mochiScrollIndicator(listState)`：主页 2 处、浏览 4 处、搜索发现页、我的、详情 | `HomeScreen.kt`、`BrowseScreen.kt`、`SearchScreen.kt`、`PersonalCenter.kt`、`DetailScreen.kt` |

### 10.3 死代码清理

- 删除无引用文件 `CtTabs.kt`、`CtToast.kt`（已由 `CtMochiTabRow`/`MochiToastHost` 取代）。
- `CtComponents.kt` 删除自绘 `CtSegmented`（约 490 行，仅剩注释提及），现仅保留 `CtSpace/CtRadius/CtWarmPalette/blendCt/warmGroupedPalette/CtGroupDivider/CtIconAction`（`CtIconAction` 为 MochiButton 底座 40dp 圆键外壳）。
- `CtSelect.kt` 删除自绘 `CtSelectionMark`/`drawTick`（无调用方，已由 `MochiSelectionCheck` 取代），现仅保留 `CtSelectionMarkStyle` 枚举、`CtSelectRow`/`CtMenuRow`（MochiListRow 适配）、`CtSelectFrame`（→`MochiSelectFrame`）、`CtChip`（→`MochiChip`）。
- 遗留 `:core:designsystem` 的 `CtGlow.kt`/`CtElastic.kt`/`CtContent.kt`（含旧 `CtBlurText` 等）与 `CtPressGlow.kt` 保留但已非新代码主路径；`CtCapsuleSlider` 为 `MochiSlider` 适配。

### 10.4 仍为无酷自写（有明确理由，更新 §9.2）

- **页头大标题** `CtTabPageHeader`/`CtSubPageHeader` 标题文本：`MochiTitleBar` 居中且自带状态栏 padding，与四栏透明左对齐轻页头冲突（返回键/图标键已用 `MochiBackButton`/`MochiIconButton`）。
- **锚定 morph 浮层**（`GlassMorphOverlay`，队列/定时/音质/歌词 Aa）：从触发键原地展开的父子尺寸 morph 非 Mochi 现成件；歌曲「⋯」已是 `MochiIconDropdown`。浮层内部按钮/列表/文字已换 Mochi 件。
- **播放进度轨** `MeloXMediaRail`：需画官方高潮 start 标记并在 start±3s 磁吸，`MochiSlider` 无标记/磁吸插槽；音量滑杆已是 `MochiSlider`。
- **视觉/业务件**：`FluidBackdrop` 暖色流体背景、`MeloXGrabber`、`PlayingBars`、封面占位/`AppleArt`、迷你播放器胶囊、主页/浏览业务卡片、评论楼层、`CtGroupDivider`、`warmGroupedPalette`、`GlassButtons.kt`（MochiButton 封装）、`MochiBridge.kt`（色/材质/文案适配层）。

### 10.5 验证与证据层级（2026-12-27，仅模拟器）

- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → BUILD SUCCESSFUL in 13s；单测 44 套件 241 项，0 失败 0 错误（本轮未新增单测；`CtSegmented` 等删除后既有测试仍全过）。
- 产物：`dist/wuku-debug.apk` 105,684,155 bytes，SHA-256 `63c454c6cf410814f0eff04ba8cc832504b399c859fab9c24516230948a1220b`；`adb install -r` Success；`am start -W` Status ok TotalTime 2212ms；交互与返回后 logcat 无 FATAL EXCEPTION。
- 屏位：MuMu 虚拟屏每次重装/重启可能换位。本轮中途在 displayId 18 = mumuscreen017 `local:4619826980576867857`；最终包落在 **displayId 19 = mumuscreen018 `local:4619827204495097106`**（display 20 焦点为 null）。输入 `input -d 19`，截图 `screencap -p -d 4619827204495097106`。
- 实拍（360px 缩略图）：`r6p3_s.png`/`r6s1_s.png` 播放页头：红色心形玻璃键 + 深色「⋯」键可见；`r6menu_s.png` 播放页「⋯」展开为深色 MochiIconDropdown 菜单（从头播放这首/下一首播放/添加到喜爱的歌曲带红心/添加到歌单），仅展开后用 BACK 关闭、未点任何菜单项；`r6s2_s.png` 榜单；`r6s3_s.png` 资料库（（昵称已隐去） VIP / 1976 喜爱的歌曲）；`r6s4_s.png` 设置→播放 MochiListRow + MochiRadioButton 标准/高品质/无损；`r6s5_s.png` 设置→歌词；`r6s6_s.png` 设置→外观 `MochiSelectFrame` + `MochiSelectionCheck` 选中勾 + `MochiSegmented`；`r6s7_s.png`/`r6s8_s.png` 我的（官歌行红色 `CtHeartIcon`）；`r6s9_s.png` 退出登录 `MochiDialog`；`r6s10_s.png` 点取消后弹层关闭仍登录；`r6s12_s.png` 播放中（暂停字形 + MochiMorphIcon 切换）；`r6s13_s.png` 暂停后（播放三角）；`r6f1_s.png` 最终包主页；`r6f2_s.png` 最终包播放页（红心玻璃键 + 深色「⋯」+ MochiSlider 音量 + 页键）。
- 真实账号保护：全程未点红心/收藏/云写/确认退出/菜单写项；仅只读浏览、打开后关闭菜单、点击取消、播放/暂停、切页。无上游写请求。
- **未验证**：MochiMorphIcon/Bounce/Pulse/BlurCrossfade 的逐帧动画观感（静态截图只能确认终态图标正确）、MochiSheet 非歌曲场景、添加到歌单列表行、滚动条视觉表现、浅色/深色切换后的播放页对比、音量实拖、详情红心外观、宽屏/平板、TalkBack、触感、真机/低端帧率、系统动画缩放=0、release/minify。

## 11. 2026-12-27 第七轮：底色统一、全量 Mochi 图标、内容变换与设置页签即时高亮

### 11.1 起因与根因

用户截图（浅色日推行）指出同一行里红心圆底是淡紫灰玻璃、`⋯` 圆底是纯白实心，追问①为什么背景色不一样②整个软件图标是否全部用 Mochi③内容变换效果都没有；随后又截图设置页签（播放/外观/歌词/账号/存储/关于，「外观」短下划线）反馈「这里切换也有问题」。

- **圆底不一致根因**：红心 `GlassCircleButton` → `MochiButton(Tonal)` 容器默认 `colorScheme.secondaryContainer`（浅色淡紫、深色青灰）；`SongMenuButton` 用 `MochiIconDropdown` 默认 `iconMenuContainerColor()`，浅色为 `Color.White`、深色 `surfaceContainerHighest`。两者底材不同。
- **图标**：此前虽已大量替换，但仍有 Material `Icons.Rounded.*`/`AutoMirrored`、自建 `CtLucide` 与 `CtIcons` 手绘矢量三套并存，`material-icons-extended:1.7.8` 也仍打包。
- **内容变换**：顶层 tab、榜单分类、歌词三行、音量面板仍是 Compose `AnimatedContent`/`AnimatedVisibility` 或旧 `CtBlur*`，未走 Mochi 0.7.0 的模糊过渡族。

### 11.2 底色统一

- `SongMenu.kt`：`SongMenuButton` 新增 `buttonColor: Color? = null` 与 `iconTint: Color? = null`；`MochiDropdownDefaults.iconDropdownColors(buttonColor = buttonColor ?: MochiButtonDefaults.colors(MochiButtonStyle.Tonal).container, buttonContentColor = iconTint ?: MochiTheme.colorScheme.onSurface)`。默认即与红心同一 Tonal 容器，所有列表行/详情/搜索/我的的「⋯」与红心同底。
- 播放页 `MeloXMoreButton` 与内联 `SongMenuButton` 传 `buttonColor = MeloXWhite.copy(alpha = 0.13f)`，与播放页红心玻璃键同底材；红心为 Glass 材质带高光描边、`⋯` 为同色平底，底色一致、无描边（见 §11.6 备注）。
- 菜单项图标改字符串名：`play`/`skip-forward`/`list-plus`/`trash` + `CtHeartIcon`。

### 11.3 图标全部改用 mochi-icons

- 依赖：`app/build.gradle.kts` 新增 `implementation("io.github.feice11:mochi-icons:0.7.0")`（Maven Central，Apache-2.0，内置 Lucide ISC），删除 `material-icons-extended:1.7.8`。
- `CtIconSet.kt`：删除 `CtLucide`；`CtIcon(name, contentDescription, modifier, tint, size, style)` 包 `MochiLucideIcon`；`rememberCtIcon(name, style)` → `rememberMochiLucideIcon`（缺失时回退空 `ImageVector` 占位）；`CtHeartIcon` 用 `rememberMochiLucideIcon("heart", style = Filled/Outline)` + `MochiMorphIcon` + `Bounce(trigger = filled)`。删除 `CtIcons.kt`。
- 名称按 0.7.0 AAR 内 `lucide-index.txt`/`lucide-aliases.txt` 核对：别名可用 `circle-alert`→`circle-exclamation-point`、`history`→`rotate-ccw-clock`、`music`→`eighth-notes`；`trash-2` 在 0.7.0 不存在，统一用 `trash`。
- 全量替换文件：`SongMenu.kt`、`GlassButtons.kt`（`GlassPillButton.leadingIcon: String` + `leadingIconStyle`）、`AppleComponents.kt`、`CommentsPanel.kt`（`CommentHeaderAction` → `MochiIconButton(Text)`）、`CtSelect.kt`（`CtMenuRow`/`CtChip` 图标改 String）、`CtSwipeRow.kt`、`DailyTrackRows.kt`、`CtComponents.kt`（`CtIconAction(icon: String)`）、`DetailScreen.kt`（`DetailVisual.icon: String` + `iconFilled`、`DetailSecondaryAction`/`LocalActionPill` 图标改 String）、`HomeScreen.kt`（RecentCard 更多键 → `MochiIconButton(Text)`）、`LibraryScreen.kt`（`LibraryTile(icon: String)`）、`LiquidChrome.kt`（`TactileGlassIcon` → `MochiIconButton(Text)`；`liquidDockIconName(tab): String` → `rememberCtIcon` 供 `MochiTabItem`）、`LyricsStage.kt`、`Overlays.kt`（`SheetActionRow(icon: String)`）、`PersonalCenter.kt`（`OfficialStatCard(icon: String)`）、`PlayerPanels.kt`（`PlayerBareAction` → `MochiIconButton(Text)`）、`PlayerRules.kt`（`QueuePlaybackMode.iconName: String`/`badgeIconName`）、`PlayerScreenNext.kt`（传输 `skip-back`/`skip-forward` Filled、播放暂停 `MochiMorphIcon`、`MeloXPageButton(badge: String?)` 用 11dp 图标徽标、定时 `Pulse`）、`SearchScreen.kt`、`SettingsScreen.kt`（`SettingsInfoCard`/`AmbientIntensitySettingRow`/`SettingsIconTile`/`SettingsToggleRow`/`AboutLinkRow`/`AboutInfoRow` 图标改 String；音质 `headphones`/`audio-lines`/`crown`）。
- 残留 `material.icons` / `material3.Icon` / `CircularProgressIndicator` 已从 app 清除（仅 `CtSearch.kt` 等未用 import 一并清掉）。
- 署名：`THIRD_PARTY_NOTICES.md` 增 `mochi-icons:0.7.0`（Lucide 1.86.0 ISC）条款；设置「关于→开源组件」新增 `Mochi Icons 0.7.0（Lucide 图标集）`，Mochi Compose 行改为「组件 · 动效 · 菜单 · 导航 · 弹层」。
- 体积：`material-icons-extended` 移除后 debug APK 由 105,684,155 → **76,896,626 bytes**（约 -28.8 MB）。

### 11.4 内容变换迁 Mochi 模糊过渡族

| 位置 | 原实现 | 现行实现 |
|---|---|---|
| 顶层四栏切换 `AppleRoot.kt` | `AnimatedContent` + `shortContentSwap` | `MochiBlurCrossfade(targetState = state.tab, transition = MochiBlurTransitions.Replace, contentAlignment = Center)` |
| 榜单分类切换 `BrowseScreen.kt` | `AnimatedContent` | `MochiBlurCrossfade(targetState = activeCategory, transition = Replace, contentAlignment = TopCenter)` |
| 歌词三行轮播 `LyricsStage.kt` | `AnimatedContent` | `MochiBlurCrossfade(transition = if (animateRoll) Counter else Subtle, direction = tickerAnchor 比较方向)`；`tickerAnchor` 用 `remember { mutableIntStateOf(activeIndex) }` + `LaunchedEffect(activeIndex)` 更新，避免方向随重组抖动 |
| 播放页音量面板 `PlayerScreenNext.kt` | `AnimatedVisibility` | `MochiBlurVisibility(visible = playerPanel == VOLUME, transition = MochiBlurTransitions.Appear)` |
| 迷你播放条歌名/歌手 `LiquidChrome.kt` | 旧 `CtBlurText`/普通 Text | `MochiBlurText`（歌名保留 `onGloballyPositioned` 记录 bounds） |
| 详情 hero 标题/副标题 `DetailScreen.kt` | 旧 `CtBlurText` | `MochiBlurText(contentAlignment = Center)`，标题 `AppleType.title.copy(fontSize = 26.sp, lineHeight = 31.sp, textAlign = Center)` |

### 11.5 设置页签切换即时高亮

- **根因**：`SettingsOverlay` 原以 `pagerState.currentPage` 作为 `CtMochiTabRow(selectedIndex = …)`；点击页签走 `pagerState.animateScrollToPage(index)`，`currentPage` 要等滚动过半才切换，期间高亮/下划线停留在旧页签 → 用户看到「点了没反应/切错」。
- **修复**（`SettingsScreen.kt`）：`var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }`；`CtMochiTabRow(selectedIndex = selectedTab, onSelect = { index -> if (index != selectedTab) { selectedTab = index; tabScope.launch { pagerState.animateScrollToPage(index) } } })`；`LaunchedEffect(pagerState)` 内 `snapshotFlow { pagerState.settledPage }.collect { selectedTab = it; vm.selectSettingsTab(it) }` 负责滑动/程序切页后的回写。点击即高亮并启动滚动，停稳后以 `settledPage` 校准。
- **下划线偏短说明**：已发布 0.7.0 的 `MochiTabRow` 每个页签各自 `drawBehind` 居中画短线（`dx = size.width * 0.32f * animateFloatAsState(selected)`，`Settle` 弹簧），没有跨页签连续滑动指示条；Mochi 仓库 HEAD 已有新版滑动指示条/PagerState 重载，但 Maven Central 仅到 0.7.0（0.7.1 未发布），故不自行复制其实现，保持库内原样。

### 11.6 验证与证据层级（2026-12-27，仅模拟器）

- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → BUILD SUCCESSFUL；单测 **44 套件 241 项，0 失败 0 错误**（本轮未新增单测）。
- 产物：`dist/wuku-debug.apk` **76,896,626 bytes**，SHA-256 `3cffd2bb10ce2df5c285f3b113b20f4b877145e366cb242da38722af6e556ac9`；`adb install -r` Success；`am start -W` Status ok TotalTime 2357ms；全程 logcat 无 `FATAL EXCEPTION`/`Process: com.cleartune.music` 崩溃（仅 uiautomator 命令自身 AndroidRuntime 行）。
- 屏位：本轮最终包落在 **displayId 23 = mumuscreen022，uniqueId `local:4619826883185188630`**；输入 `input -d 23`，截图 `screencap -d 4619826883185188630 -p`。
- 实拍（360px 缩略图）：
  - 深色：`r7home_s.png` 主页（Dock 四图标 house/layout-grid/library/search 与卡片播放键为 Lucide）；`r7set_s.png` 设置→播放（headphones/audio-lines/crown、presentation/smartphone/volume-2/gem/sparkles 等 Lucide 图标 + MochiRadioButton/MochiSwitch）；`r7app_s.png` 设置→外观（点「外观」后高亮与下划线即时落在「外观」，sparkles/blend/droplet 图标、浅色/深色/跟随系统卡片 + 选中勾）；`r7daily_dark_s.png` 每日推荐详情（红心圆与「⋯」圆同为深青灰 Tonal 底）；`r7menu_dark_s.png` 首行「⋯」展开深玻璃 `MochiIconDropdown`（从左到右图标 play/skip-forward 红心/list-plus 全部渲染，仅展开后 BACK 关闭、未点写项）；`r7menu_closed_s.png` 关闭后回到详情。
  - 浅色：`r7light_now_s.png` 设置→外观（浅色选中，卡片/图标正常）；`r7back_light_s.png` 资料库（齿轮、红心/历史大图标、皇冠、chevron 为 Lucide，迷你条歌名/歌手正常）；`r7daily2_light_s.png`/`r7light_crop.png` 每日推荐详情行——**红心圆与「⋯」圆已同为淡紫 Tonal 底**（用户原截图场景已修）；`r7player_crop.png` 播放页（深色舞台，红心 Glass 键带高光描边、`⋯` 为 `MeloXWhite 13%` 平底同色底材；播放三角、切歌、页键、定时、音量为 Lucide；播放页恒为深色封面取色，即使浅色主题亦然）。
  - 还原：浅色外观验证后已切回「深色」（`r7restored_dark_s.png`），最终停在深色主页→每日推荐详情。
- 真实账号保护：全程未点红心/收藏/云写/确认退出/菜单写项；仅只读浏览、展开后 BACK 关闭菜单、外观切浅色再还原深色、切页签、截图。无上游写请求。
- **未验证（仅代码/编译层）**：`MochiBlurCrossfade`(Replace/Counter/Subtle)、`MochiBlurVisibility(Appear)`、`MochiBlurText` 的逐帧动效观感（静态截图只能确认终态正确；本轮未录屏抽帧）；搜索页/评论面板/二维码登录/队列/定时/音质/歌词 Aa 浮层的新 Lucide 图标外观；红心已收藏态的 Filled 图标；下拉刷新/滑动行/芯片/空态的新图标；release/minify；真机/低端/平板/横屏；TalkBack；系统动画缩放=0。

### 11.7 仍为无酷自写（承接 §10.4）

图标不再自绘（全部 `mochi-icons`）。其余仍自写且有理由：页头大标题（`MochiTitleBar` 居中+自带状态栏 padding 与透明轻页头冲突）、锚定 morph 浮层（`GlassMorphOverlay` 队列/定时/音质/Aa，内部控件已 Mochi 化）、高潮标记进度轨（start±3s 磁吸）、`FluidBackdrop` 暖色流体背景、`MeloXGrabber`、`PlayingBars`、封面/`AppleArt`、迷你播放器胶囊、主页/浏览业务卡片、评论楼层、`CtGroupDivider`、`warmGroupedPalette`、`GlassButtons.kt` 薄封装、`MochiBridge.kt` 适配层。`CtIcon`/`CtHeartIcon`/`rememberCtIcon` 为 `mochi-icons` 的薄适配。

---

## 12. 2026-12-27 第八轮：学习 Mochi 后全量重构页面骨架、列表、弹层与文本/圆角（不受旧框架约束）

> 用户要求：继续查看 Mochi，先学习 Mochi，再对照无酷分析「哪一点还没有使用 Mochi」，不受现有框架约束，整体重构 UI、图标、动效、页面，并分析每个页面的展示方式。本轮只借鉴 Mochi 的**组件分工、信息层级与可观察规格**，全部通过 Maven 依赖 `mochi-compose:0.7.0` / `mochi-icons:0.7.0` 或 Kotlin 代码独立接线；不复制源码/shader/素材。参考草稿 `tmp/research/refs/mochi-compose`、`tmp/research/mochi-0.7.0` 不提交、不打包。

### 12.1 本轮从 Mochi 学到的展示范式（学习要点）

| # | Mochi 范式 | 关键规格 / 源码位置（仅阅读） | 无酷如何采用 |
| --- | --- | --- | --- |
| 1 | **大标题滚动收起** `MochiLazyLargeTitleScaffold` | `navigation/MochiLargeTitle.kt`：Lazy 列表内大标题随滚动缩放并收成紧凑导航标题；`onRefresh: (suspend () -> Unit)?` 传 `null` 禁用下拉刷新；自动处理 `WindowInsets.statusBars` | 四个一级页（主页/榜单/资料库）整页改用该脚手架；`onRefresh` 仅在有数据且非加载时传入，替代自写 `CtPullRefresh` |
| 2 | **紧凑标题页** `MochiLazyCompactTitleScaffold` | 同一文件：居中标题 + `navigationIcon` + `actions` + `onRefresh`，适合二级内容页 | 详情页、收藏歌单、官方累计听歌榜改用该脚手架；返回统一 `MochiBackButton`，刷新用 `MochiBarIconButton` |
| 3 | **标准顶栏** `MochiTitleBar` | `title` / `subtitle` / `navigationIcon` / `actions` / `background`，`TitleBarRow` 自带 `statusBarsPadding()` | 设置页（暖实色底）、「我的」页（标题+副标题+返回+设置）、搜索页（透明底，因需搜索框常驻不随内容滚动）改用 `MochiTitleBar` |
| 4 | **分组列表** `MochiListSection` + `MochiListCard` + `MochiListRow` + `MochiListIconTile` + `MochiListStatusChip` | `list/`：分组头 16dp 水平内缩；卡片圆角 26dp；行高 ≥52dp、内边距 16×15、前导 15dp 间距；`leadingStyle = Tile/Symbol`、`leadingSize`、`subtitle`、`value`(右侧值)、`status`(右侧状态件)、`chevron`、`destructive`、`colors: MochiListColors`（class，不可 copy）；`trailing` 放操作圆钮 | 资料库账号条/快捷入口/歌单行；「我的」hero 卡、官方常听歌曲、本机档案；设置各页全部信息行；收藏歌单/官方榜曲目卡；详情页曲目分区；账号与权益 Sheet 行；队列行；`mochiListSection { rows(count, key) { index -> … } }` 包装每日推荐/详情曲目 |
| 5 | **状态 Chip** `MochiListStatusChip` | 右侧胶囊标签（容器色/内容色可配） | VIP 黄底黑字（`#FFD60A/#2B1E00`）；本机档案口径「无酷自己计时 · 仅本机」 |
| 6 | **空态与骨架** `MochiEmptyState` / `MochiSkeleton` | 空/错误统一组件；骨架为圆角占位块 | 主页/榜单/资料库加载骨架、热搜双列骨架；详情错误/空态、资料库空态统一 `MochiEmptyState` |
| 7 | **流式长标题** `MochiMarqueeText` | 单行溢出滚动，保留完整可读性 | 主页 FeatureTile 标题改用 `MochiMarqueeText`，不再硬裁省略 |
| 8 | **胶囊按钮族** `MochiButton(Filled/Tonal/Text)` + `MochiButtonDefaults` + `MochiIconButton` + `MochiBarIconButton` + `MochiBackButton` | 全应用统一按钮底座与按压反馈；`MochiIconButton` 承担顶栏/工具栏动作，`MochiBackButton` 承担返回 | 评论胶囊操作、歌词错误重试/回到当前、账号 Sheet 二级操作、新建歌单底部按钮、设置清除缓存/恢复默认；顶栏返回/刷新/关闭/设置统一 `MochiBackButton`/`MochiBarIconButton` |
| 9 | **分段与选择** `MochiSegmented` / `MochiRadioButton` / `MochiSwitch` / `MochiSelectFrame` + 自写 `MochiSelectionCheck` | 分段为灰轨+白拇指；单选用 Mochi 圆点；开关 64×28 绿轨白拇指；`MochiSelectFrame` 提供单选卡片外框 | 榜单分类、资料库分类、搜索分类、官方/本机切换；设置音质档位 `MochiRadioButton`、外观主题 `MochiSelectFrame`+选中勾、六个行为开关 `MochiSwitch` |
| 10 | **搜索栏与芯片** `MochiSearchBar` / `MochiChipGroup` | 搜索栏胶囊 + 清除/取消；芯片组横向排列 | 搜索页输入框走 `CtSearchField`→`MochiSearchBar`；热搜词走 `MochiChipGroup` |
| 11 | **底部抽屉与弹窗** `MochiSheet` + `MochiSheetHeader` + `rememberMochiSheetState(detents)` / `MochiTextField` / `AppleDialog`→`MochiDialog` | Sheet 分档、头部返回圆钮；文本输入带占位/支持文案/字数/错误；对话框为 Mochi 浓玻璃底座 | 账号与权益 `AccountSheet`、添加到歌单 `AddToPlaylistSheet`、歌单命名输入框；文档弹窗沿用 Mochi 底座；评论面板顶部圆角改用 `ContinuousRoundedRectangle(28,28,0,0,MochiContinuity)` 与 `systemBarsPadding()` |
| 12 | **内容变换族** `MochiBlurCrossfade`(Replace/Counter/Subtle) / `MochiBlurVisibility` / `MochiBlurText` / `MochiMorphIcon` / `MochiSymbolEffect` / `MochiCounterText` | 上一轮已接入，本轮统一文字出口 `CtText`（默认 `MochiText`，仅 `onTextLayout` 需要时退回 `BasicText(color={color})`）与数字滚轮 `CtCounterText`→`MochiCounterText` | 全应用文本默认走 Mochi 字阶（`AppleType` 对齐 iOS 字阶）；卡片/按钮圆角统一 `MochiRoundedRectangle`、胶囊 `MochiCapsule`（全局替换 `RoundedCornerShape`） |
| 13 | **底部栏与材质** `MochiTabBar` + `MochiBackdrop` / `.mochiScrollIndicator()` / `ProvideMochiOverscroll` | 展开态 Dock 为真实 `MochiTabBar`，背景取自 `rememberMochiBackdrop(colors.background)`；滚动指示器/过滚为 Mochi 件 | 沿用上一轮接入；本轮未改展开态 Dock（暖色玻璃与白盘选中态属用户偏好，保持） |

### 12.2 逐页展示方式审计（每页「如何显示」与 Mochi 覆盖度）

| 页面 / 层 | 展示方式（现行，第八轮后） | Mochi 使用 | 仍自写及理由 |
| --- | --- | --- | --- |
| 主页 `HomeScreen` | `MochiLazyLargeTitleScaffold("主页")` 大标题随滚动收起；暖色 `FluidBackdrop` 背景；上方 FeatureTile 双列（每日推荐固定当日首首真实封面、热门好歌精选官方 card_id=3 真歌曲）；下方去重「专属推荐」双列 FeatureTile（封面、左下真实播放量胶囊、标题 `MochiMarqueeText`）；加载 `HomeLoadingSkeleton`(`MochiSkeleton`)；未登录提示 `MochiListCard`+`MochiListRow`+`MochiButton(Filled,"扫码登录")` | 脚手架、标题、卡片 `MochiSurface`、标题流式、按钮、骨架、登录卡、状态栏 inset 由脚手架处理 | `FluidBackdrop` 流体暖背景、`AppleArt` 封面（Coil 3.6.3）、`PlayingBars`、业务数据编排（真实性约束：不造数据） |
| 榜单 `BrowseScreen` | `MochiLazyLargeTitleScaffold("榜单", onRefresh)`；`SectionHeader`+`MochiSegmented` 分类；`MochiBlurCrossfade(Replace)` 切换内容；两列等权 `FeatureTile`（真实封面、榜名、左下真实量）；`MochiSkeleton` 加载；`MochiEmptyState` 错误/空 | 脚手架、分段、模糊过渡、骨架、空态、FeatureTile 内 MochiSurface/Marquee/胶囊 | `FeatureTile` 作为业务卡片在 Mochi 原子件上组装；`FluidBackdrop`、封面 |
| 资料库 `LibraryScreen` | `MochiLazyLargeTitleScaffold("资料库", actions = MochiBarIconButton(设置))`；`AccountStrip`=`MochiListCard` + `MochiListRow`（ProfileAvatar 52dp Tile、VIP `MochiListStatusChip`、chevron）；快捷入口 `MochiListSection` 两行 `MochiListRow`（喜爱/最近，value=真实计数）；「我的歌单」`SectionHeader(新建歌单)`+`MochiSegmented`+`MochiListSection` 内 `MochiListRow`（AppleArt 50dp Tile、副标题、value=曲数、chevron）；空态 `MochiEmptyState` | 脚手架、顶栏动作、分组列表、状态 Chip、分段、空态 | 账号头像 `ProfileAvatar`（真实上游头像或占位）；封面 `AppleArt` |
| 搜索 `SearchScreen` | `Column` 内透明 `MochiTitleBar("搜索")` + `CtSearchField`(`MochiSearchBar`) + 热搜标题/`MochiChipGroup` + `MochiSurface(22dp)` 热搜榜双列卡（`MochiSurface(14dp)` 单元）+ `MochiSkeleton`；结果 `MochiSegmented`（综合/艺人/专辑/歌曲）+ 最佳匹配双 44dp 平行玻璃圆盘 + 歌曲结果 `MochiListCard` 包 `AppleSongRow`(MochiListRow)；搜索「…」原地 morph 紧凑小窗 | 顶栏、搜索栏、芯片组、Surface、骨架、分段、列表卡/行、模糊交叉 | 搜索状态机与防抖/历史/分页（`AppleViewModel`/`SearchRules`）；最佳匹配双圆盘业务组件；morph 小窗自写（`GlassMorph`） |
| 详情 `DetailScreen`（榜单/歌单/艺人/专辑） | `MochiLazyCompactTitleScaffold(title=visual.title, navigationIcon=MochiBackButton)`；封面 hero + `MochiBlurText` 标题/副标题；主/次胶囊按钮（播放全部/当前列表、收藏/只读已收藏）；曲目 `mochiListSection { rows(count,key) }`，行 `DailyTrackRow`/`AppleSongRow`（`MochiListRow`：44/48dp 封面 Tile、当前播放遮罩 `PlayingBars`、红心+Favorite 状态/MochiStatusIcon、时长、`…` 圆钮）；本机云歌单行外包 `MochiSwipeRow` | 紧凑标题脚手架、返回、模糊标题、分组列表、行、状态、滑动行、空态/骨架 | `AppleArt` 封面、`PlayingBars`、收藏心跳动效（`CtHeartIcon`=MochiMorphIcon）、`AppleSongRow` 为 MochiListRow 业务封装 |
| 个人中心主视图 `PersonalCenterMain` | `MochiTitleBar("我的","账号与声音档案", back, settings)`；`MeHeroCard`=`MochiListCard`+`MochiListRow`（ProfileAvatar 56dp Tile、subtitle=`accountEntitlementStatus`、VIP Chip、chevron；未登录分支 alert/user 图标 chevron）；`MochiSegmented`（官方账号/本机档案）；官方统计 `MochiListCard`+`MochiListRow`/`OfficialCountsRow`；本机 `LocalSummaryCard` 带 `MochiListStatusChip("无酷自己计时 · 仅本机")`；官方常听歌曲 `OfficialSongLine`=`MochiListRow`；「清空本机记录」「退出登录」`MochiListRow(destructive)`；脚注 | 顶栏、卡片、行、状态 Chip、分段、危险操作行 | 计数 `CtCounterText`→`MochiCounterText`；等级徽章/统计排版业务组件；真实数据来自官方 `/v3/get_my_info` 与本机 DB（口径见 `docs/personal-grade-accuracy-2026-12-20.md`） |
| 收藏歌单 `CollectedPlaylistView` | `MochiLazyCompactTitleScaffold(title=歌单名, back, refresh=MochiBarIconButton)`；脚注「来自酷狗账号的收藏 · N 首」；`ActionPill`（播放全部/随机播放）+ 曲数；`MochiListCard` 内 `AppleSongRow`；加载/错误/空占位 | 紧凑标题脚手架、列表卡/行、按钮底座 | `ActionPill`（深色玻璃业务胶囊，内部复用的玻璃表面自写） |
| 官方累计听歌榜 `OfficialRankingView` | `MochiLazyCompactTitleScaffold` + `onRefresh`；空/加载/错误占位；`ActionPill` 播放全部 + 口径说明「酷狗官方 · 共 N 首 / 按播放次数排序」；`MochiListCard` 内 `OfficialSongLine`（排名+`MochiListRow`）；「推算歌手」前 6 位 `MeCard`+脚注 | 紧凑标题脚手架、下拉刷新、列表卡/行、空态 | 排名徽标/推算逻辑属业务；`ActionPill` 同上 |
| 设置 `SettingsScreen` | 暖实色底 `MochiTitleBar("设置", MochiBackButton)`；`CtMochiTabRow`+`HorizontalPager` 六页签（本地 `selectedTab` 先高亮，`settledPage` 回写）；每页 `MochiListSection`/`MochiListCard`：播放（音质 `MochiRadioButton`、信息行、4 个 `MochiSwitch`）、外观（`MochiSelectFrame` 主题卡 + `MochiSelectionCheck`、氛围 `MochiSwitch`/`MochiSegmented`）、歌词（`MochiListIconTile` Aa、`MochiSegmented`、`MochiHorizontalDivider`、`MochiButton(Tonal,"恢复默认")`）、账号（登录 `MochiListRow` ProfileAvatar 50dp + VIP Chip + chevron / 未登录 `MochiListRow`+`AccentPillButton`+云同步 `MochiSwitch`）、存储（`MochiListRow` value 字节数、`MochiButton(Filled,"清除封面缓存")`、信息行）、关于（Hero `MochiListCard`+56dp icon+信息行、更新日志/免责声明/开源组件 `MochiListRow`） | 顶栏、返回、Tabs、列表区/卡/行/图标块、单选、开关、分段、分割线、按钮、对话框底座 | `AboutDocumentDialog` 文档弹窗内容排版（外层 AppleDialog=MochiDialog 底座）；`SettingsScreen` 业务状态持久化 |
| 账号与权益 `AccountSheet` | `AppleSheet`→`MochiSheet`；`MochiSheetHeader("账号与权益", 关闭 MochiBarIconButton)`；`MochiListSection` 内 `MochiListRow`（ProfileAvatar 50dp Tile、`subtitle = accountEntitlementSummary(...)`、VIP `MochiListStatusChip`）；`AccountInfoRow`（酷狗账号/会员权益/今日推荐）；脚注；`MochiButton`/`SecondaryPillButton`「重新登录账号」（**QA 禁止点击**） | Sheet、Header、列表区/行、状态 Chip、信息行 | `AccountInfoRow` 业务规格（label/value 左右对齐）；登录引导未登录分支文案 |
| 添加到歌单 `AddToPlaylistSheet` | `AppleSheet`+`MochiSheetHeader`+`MochiListCard` 内 `MochiListRow`+底部 `MochiButton(Tonal,"新建歌单…")` | Sheet、Header、列表卡/行、按钮 | 入参/回调业务 |
| 歌单命名对话框（`LibraryDialogHost`） | `MochiTextField`（placeholder「歌单名称」、`supportingText` 字数/40、`error`、`maxLength=40`、单行、16sp 字阶） | 文本输入框 | 外部 AppleDialog 冲突弹窗（MochiDialog 底座）与回调 |
| 播放页 `PlayerScreenNext`/`MeloXPlayerStyle` | 深色 `LocalAppleColors`+`MochiTheme` 作用域；暖色 `FluidBackdrop` 封面取色背景；`PlayerHeroLayer` 封面；三行歌词 `MochiBlurCrossfade`(Counter/Subtle)；进度轨 `MeloXMediaRail`；音质药丸；`MochiIconButton` 传输/页键/音量/定时；红心 `MochiMorphIcon`(`CtHeartIcon`)、播放暂停 `MochiMorphIcon`（缓冲时保留挂载叠转圈）；音量 `MochiSlider`；音量面板 `MochiBlurVisibility`；「…」`SongMenuButton`(`MochiIconDropdown`)；歌词页 `LyricsStage`（`MochiBlurCrossfade`、`MochiButton` 回到当前/重试） | 深色主题作用域、模糊过渡/显现、图标按钮、MorphIcon、MochiSlider、进度/文案字阶 `CtText` | `FluidBackdrop`、`PlayerMorph`（封面 morph 编排）、`MeloXMediaRail`（高潮标记+±3s 磁吸，MochiSlider 无该插槽）、`PlayerGlass`/`LiquidChrome` 玻璃材质、裸白控制台配色（用户偏好） |
| 评论面板 `CommentsPanel` | 顶部 `ContinuousRoundedRectangle(28,28,0,0,MochiContinuity)` + `systemBarsPadding()`；`CommentCapsuleAction`=`MochiButton`（accent=Tonal 18%/content accent；neutral=Text 6%/textSecondary，40dp 高、圆角 100dp）；暖渐变背景；只读分页/楼中楼 | 形状、按钮、文字 | 面板拖拽/渐隐/楼层排版业务；暖渐变用户偏好 |
| 队列/模式 `QueuePanelContent`/`QueueModeButton` | 队列行 `MochiListRow`；模式按钮 `MochiButton(Tonal, cornerRadius=100dp, minHeight=36dp, horizontal 12dp)` | 列表行、按钮 | 队列顺序/模式轮换规则（`PlayerRules`）；锚定 morph 浮层 `GlassMorphOverlay` |
| 迷你条/Dock `LiquidChrome` | 展开态 `MochiTabBar` + `MochiBackdrop`（暖色适配）；迷你条歌名/歌手 `MochiBlurText`；Dock 图标 `MochiLucideIcon`（`rememberCtIcon`） | TabBar、Backdrop、BlurText、Lucide 图标、`MochiIconButton` 播放/下一首 | 收起态紧凑胶囊/迷你条几何（`PlayerHeroGeometry` 44dp/15sp）、`TactileGlassIcon` 玻璃按压、`LiquidGlassSurface`（用户偏好保留暖色玻璃） |
| 全局出口（新增 `CtMochiUi.kt`） | `CtText` 默认 `ui.feice.mochi.basic.Text`（仅 `onTextLayout != null` 时 `BasicText(color={color})`）；`ctShape(radius)=MochiRoundedRectangle(radius)`；`CtCapsuleShape=MochiCapsule`；`CtShape8/12/16/20/28`；`CtCounterText`→`MochiCounterText` | 文字、圆角形状、数字滚轮 | 薄适配层，仅为集中出口与测试/占位兼容 |

### 12.3 本轮改动文件清单

- **新增**：`android/app/src/main/java/com/cleartune/music/apple/CtMochiUi.kt`。
- **删除（自写框架，不再需要）**：
  - `android/app/src/main/java/com/cleartune/music/apple/CtPageHeaders.kt`（自写大标题/紧凑页头，由 `MochiLazy*Scaffold`/`MochiTitleBar` 取代）
  - `android/app/src/main/java/com/cleartune/music/apple/CtPullRefresh.kt`（自写下拉刷新，由脚手架 `onRefresh` + `MochiOverscroll` 取代）
  - `android/app/src/test/java/com/cleartune/music/apple/CtPageHeadersTest.kt`（随实现删除）
- **全局替换**：app `apple/` 下 `androidx.compose.material3.Text` → `CtText`；`RoundedCornerShape(50)` → `MochiCapsule`；`RoundedCornerShape(` → `MochiRoundedRectangle(`（只保留 `CtMochiUi.kt` 注释中的历史说明）。
- **页面重构修改**：`HomeScreen.kt`（脚手架、FeatureTile MochiSurface/Marquee、骨架、FluidLoginHint、删除 `RecentCard`）、`BrowseScreen.kt`（脚手架+onRefresh、分段、MochiBlurCrossfade、骨架、空态）、`LibraryScreen.kt`（脚手架+设置动作、AccountStrip 列表卡/行、快捷入口列表区、歌单列表区/行）、`SearchScreen.kt`（透明 TitleBar、热榜 Surface/Skeleton、结果列表卡）、`DetailScreen.kt`（紧凑标题脚手架、曲目 `mochiListSection/rows`）、`DailyTrackRows.kt`（DailyTrackRow→MochiListRow、DailyTrackSectionHeader）、`AppleComponents.kt`（AppleSongRow→MochiListRow、SectionHeader inset 参数、PlaylistGridCard 去 minLines）、`SettingsScreen.kt`（TitleBar+返回、六页签列表区/卡/行/图标块）、`PersonalCenter.kt`（TitleBar、hero 列表卡/行、统计卡、清空/退出危险行、收藏歌单与官方榜紧凑脚手架、删除死代码 `OfficialStatCard`/`PersonalTopBar`/`RoundIconButton`）、`Overlays.kt`（AddToPlaylistSheet/AccountSheet= MochiSheet+Header+ListRow、队列行、QueueModeButton、MochiTextField、删除 `atLimit`、**AccountSheet 副标题保真修复**）、`CommentsPanel.kt`（MochiButton 胶囊操作、连续圆角、systemBarsPadding）、`LyricsStage.kt`（MochiButton 重试/回到当前）、`AppleTheme.kt`（`AppleType` 字号/字重对齐 Mochi iOS 字阶）。

### 12.4 保真修复：账号与权益 Sheet 对已核验有效会员误显「未核验到有效会员」

- **现象**：模拟器只读实拍（`r8c_account_sheet.png`）中账号为有效 VIP（黄色 VIP 标、酷狗账号=已连接、会员权益=VIP、今日推荐 60 首），但 Sheet 内账号行副标题显示「未核验到有效会员」；「我的」主视图同一账号却正确显示「账号已连接 · 有效会员」。违反 §2 真实性（把已核验有效会员展示成未核验）。
- **根因**：`Overlays.kt` `AccountSheet` 副标题写成 `accountIdentityCaption(verification) ?: if (account.vip.checked) "未核验到有效会员" else "权益待核验"`，`accountIdentityCaption` 在已核验（`Verified`）时返回 `null`，于是无论 VIP 是否有效都落入「未核验到有效会员」。该表达式在第八轮之前已存在，非本轮重构引入。
- **修复**（`Overlays.kt:272`）：改用已有 `AccountPresentationRules.kt:23` 的 `accountEntitlementSummary(phase = verification, vipActive = account.vip.active, vipChecked = account.vip.checked, vipError = account.vip.error)`，与「我的」hero 副标题口径一致：已核验有效会员→「账号已连接 · 有效会员」；核验中→「已保存账号 · 正在联网核验」；未核验→「已保存账号 · 会员权益暂未核验」。
- **验证**：修复后重打包安装，只读实拍 `r8d_account_sheet_fixed.png` 显示「账号已连接 · 有效会员」+ VIP Chip；关闭 Sheet 后 `r8d_player2.png` 播放页正常（`平凡之路`/`朴树`，0:25/-4:35，标准·默认，三行歌词）。

### 12.5 仍为无酷自写（有明确理由，更新 §11.7）

- 页头大标题/紧凑页头/返回栏：**本轮已迁 Mochi**（不再是自写理由）。
- 下拉刷新：**本轮已迁 Mochi 脚手架 `onRefresh`**，自写 `CtPullRefresh.kt` 已删除。
- 列表/行/卡片/状态 Chip/骨架/空态/分段/开关/单选/搜索栏/芯片/文本/圆角：**本轮已迁 Mochi**（业务封装 `AppleSongRow`/`DailyTrackRow`/`OfficialSongLine`/`AccountStrip`/`MeCard` 建立在 Mochi 件上）。
- 仍自写：`FluidBackdrop` 暖色流体背景（用户偏好 + 封面取色）；`PlayerMorph`/`AppleRoot`（封面 morph/浮层编排）；`MeloXMediaRail`（高潮标记+start±3s 磁吸，`MochiSlider` 无标记/磁吸插槽）；`LiquidChrome` 展开态已用 `MochiTabBar`，但收起态紧凑胶囊/迷你条几何与 `TactileGlassIcon` 玻璃按压自写（几何 44dp/15sp、暖色玻璃用户偏好）；`GlassMorphOverlay` 锚定 morph 浮层（队列/定时/音质/Aa，内部件已 Mochi 化）；`CommentsPanel` 面板拖拽/渐隐与楼层排版；`ActionPill`/`AccentPillButton`/`SecondaryPillButton` 玻璃胶囊业务封装；`PlayingBars`、`AppleArt` 封面加载、`MochiBridge` 暖色主题适配、`CtPressGlow`/`CtSwitches` 等设计系统遗留件。
- `MochiListSectionHeader` 自带 16dp 水平内缩为 Mochi 规格；`SectionHeader(inset)` 的大标题分区在非列表容器中显式传 `inset = 0.dp` 对齐卡片边缘。

### 12.6 验证与证据层级（2026-12-27，仅模拟器）

- **构建**：`cd /e/AI/android && '/d/android-toolchain/gradle-9.9.2/bin/gradle.bat' testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`（修复后 18s）。
- **单测**：**43 套件 238 项，0 失败 0 错误**（`grep '<testcase '` 计 238；相比上一轮 44 套件 241 项少了已删除的 `CtPageHeadersTest.kt` 3 项，本轮未新增单测）。`AccountPresentationRulesTest` 通过。
- **产物**：`dist/wuku-debug.apk` **76,896,626 bytes**，SHA-256 `8b79bc526f4601e8aba22c95ef93b7ebfe4712052ecb8dbd51a062ff882b9dbc`；`adb install -r` Success；`am force-stop` 后 `am start -W` 冷启动 Status ok TotalTime 3013ms。
- **屏位与环境**：模拟器 `emulator-5554`（MuMu 1440×3200，522dpi≈3.2625px/dp，441dp 宽，系统动画缩放 0.5）。本轮 App 落在 **Display 27 = mumuscreen026，uniqueId `4619827679833159706`**；输入 `adb shell input -d 27 tap …`，截图 `adb exec-out screencap -d 4619827679833159706 -p`（重启/重装后屏位可能重排，需重查 `dumpsys window displays | grep mCurrentFocus` 与 `dumpsys display` 的 uniqueId）。
- **只读实拍（全部经 Read 核对；修复前同一轮构建的截图单独标注）**：
  - 修复后（APK `8b79bc52…`）：`r8d_launch.png` 冷启动主页（大标题「主页」、下午好 （昵称已隐去）、每日推荐/热门好歌精选双卡 `MochiSurface`+播放圆钮、专属推荐双列、迷你条「平凡之路 朴树」+Dock 四图标）；`r8d_account_sheet_fixed.png` 账号与权益 Sheet 副标题「账号已连接 · 有效会员」、VIP Chip、酷狗账号已连接、会员权益 VIP、今日推荐「60 首 · 基础 30 + 加…」、脚注、重新登录按钮（未点）；`r8d_player2.png` 播放页（封面、平凡之路/朴树、三行歌词、0:25/-4:35、标准·默认、传输三键、音量 MochiSlider、底部评论/队列/定时图标，均正常）。
  - 修复前同轮构建（仅 AccountSheet 副标题字符串不同，其余 UI 相同）：`r8c_collected_view.png` 收藏歌单（紧凑标题、脚注、播放全部/随机播放、18 首、MochiListCard+AppleSongRow）；`r8c_search.png` 搜索页（透明 TitleBar、MochiSearchBar、热搜芯片、热搜榜双列卡、迷你条）；`r8c_search_results.png` 搜索结果（MochiSegmented、最佳匹配、艺人/专辑/歌曲分区与播放全部蓝胶囊）；`r8b_account_sheet.png`（实为「我的」主视图：TitleBar 标题+副标题+返回+设置、hero 卡 （昵称已隐去）/VIP、官方账号/本机档案分段、官方累计听歌时长 372 天 7 小时 LV.<等级> 536,152 分钟、本周 208 次/累计 45,260 次、官方常听歌曲 1-5 与播放榜单）；`r8b_lib.png` 资料库（大标题、设置圆钮、账号条、喜爱 1976/最近 80、我创建 40/我收藏 118、新建歌单、分段、歌单列表）；`r8c_account_sheet.png`（修复前 Live 证据：副标题误显「未核验到有效会员」）；`r8c_after_sheet_close.png` 关闭 Sheet 后回到「我的」；`r8b_home.png`、`r8b_search.png`、`r8b_set_play.png`、`r8b_set_appearance.png`、`r8b_set_lyrics.png`、`r8b_set_account.png`、`r8b_set_storage.png`、`r8b_set_about.png`、`r8b_set_licenses.png`、`r8b_after_settings.png`、`r8b_me_scrolled.png`、`r8b_official_ranking.png`/`r8b_official_ranking2.png`、`r8c_back_me.png`、`r8c_me_local.png`、`r8c_lib.png`、`r8c_lib_collected.png`、`r8c_local_fav.png`、`r8c_local_recent.png`；更早（前几轮）：`r8_home.png`、`r8_browse.png`、`r8_detail.png`、`r8_daily.png`、`r8_player.png`、`r8_lyrics.png`、`r8_comments.png`、`r8_queue.png`、`r8_me.png`、`r8_settings.png`、`r8_lib*.png`、`r8_search.png`。
- **崩溃检查**：修复后 `adb logcat -d | grep -E "FATAL EXCEPTION|AndroidRuntime"` 无输出。
- **真实账号保护**：全程只读浏览（主页/榜单/详情/资料库/我的/搜索/收藏歌单查看/设置各页/账号 Sheet/播放页/歌词/评论/队列），未点红心、收藏、菜单写项、新建歌单确认、退出登录、「重新登录账号」；未触发任何上游写请求；仅打开/关闭 Sheet、切页签与页面间跳转。歌词页红心紧邻 Aa 的布局约束保持。
- **MuMu 虚拟屏已知环境现象（非应用回归）**：官方累计听歌榜等在 Display 26 实拍左上返回圆钮与宿主叠加时钟「08:11」视觉重叠。核查：`dumpsys` 该虚拟屏 `mDecorInsetsInfo` 全 `nonDecorInsets=[0,0][0,0]`、`mDisplayCutout` 全 0、无状态栏窗口，系统上报 statusBars inset=0；Mochi `MochiTitleBar` 与 `MochiLazyCompactTitleScaffold` 源码均正确 `statusBarsPadding()`，本应用未提供 `LocalMochiIgnoreStatusBarInsets`。属模拟器多屏宿主环境现象，未改代码；真机/带切口的设备需实测确认。
- **未验证（仅编译/单测/静态截图/代码审查层）**：真机（含状态栏 inset/刘海/挖孔/手势导航）；逐帧动效（脚手架大标题缩放收起、MochiBlurCrossfade 歌词/榜单切换、MochiMarqueeText 滚动、MochiSheet 分档拖拽、MochiSwipeRow 滑动删除、MochiSkeleton 微光）；下拉刷新手势（Home/Browse/OfficialRanking 的 `onRefresh` 本轮未实拍下拉过程）；未登录态页面（模拟器保持真实登录态，QR 登录/登录引导/账号页未登录分支未实拍）；浅色主题（本轮修复后未重拍浅色）；宽屏/平板/横屏；TalkBack；系统动画缩放=0；高帧率/低端机/耗电；release/minify；`v6` 成功分支；评论/队列/定时/音质/Aa 浮层本轮回归未重拍。
- **既有问题登记（本轮未修，非本轮 UI 回归）**：
  1. 歌词页实拍出现制作信息行（如「后期：郑硕/祁隆」）；`KugouLyrics.kt` 过滤规则按 AGENTS §3.2 仅删首条 0..5000ms 的「曲名+歌手」或「精确曲名+媒介括号」，未覆盖此类制作行，属既有上游歌词过滤规则问题。
  2. `Overlays.kt:267` `if (authenticated && account != null)` 中 `account != null` 恒真（`authenticated = account?.authenticated == true`），编译告警 `Condition is always 'true'`，无害，既有。

### 12.7 维护规则补充

- 一级页用 `MochiLazyLargeTitleScaffold`，二级内容页用 `MochiLazyCompactTitleScaffold`，设置/我的/搜索这类需固定顶栏的页面用 `MochiTitleBar`；不要重新引入自写页头/下拉刷新。
- 文本统一 `CtText`（默认 Mochi 字阶）；圆角用 `ctShape(dp)`/`CtCapsuleShape`/`CtShape8/12/16/20/28`，不要新写 `RoundedCornerShape`。
- 列表行优先 `MochiListRow` + `MochiListCard` + `MochiListSection`（业务封装见 `AppleSongRow`/`DailyTrackRow`/`OfficialSongLine`）；空态 `MochiEmptyState`、骨架 `MochiSkeleton`。
- 新增展示文案涉及权益/会员/计数时必须与 `AccountPresentationRules`/真实上游口径一致，禁止回退到「未核验」等与已核验状态矛盾的兜底文案。

## 13. 第九轮：同类浮层/对话框/玻璃/按钮统一（2026-12-27）

用户附 8 张截图反馈：「图一玻璃效果不统一；图二、三、四、五不统一；左右喇叭相同？图六太窄了；图七图标和文字间隔太远了。……继续对比mochi，我需要做到组件、动效、文字、排版、主题都要一模一样，页面参数一样，细节都一样才行。包括我们的现有的组件，是不是同样功能却用不同组件和效果什么的？要统一组件」。

### 13.1 问题 → 根因 → 处理

| 截图问题 | 根因 | 处理（全部基于 Mochi 0.7.0 公开 API） |
| --- | --- | --- |
| 图一 迷你条玻璃 vs Dock 不统一 | `LiquidMiniPlayer` 仍用自写 `liquidGlassSurface`+深海军蓝 `miniCapsuleBodyTint`；Dock 用 `MochiTabBar`+Mochi glass | 迷你胶囊、Dock 紧凑态、搜索脱离键全部改用 `MochiGlassSurface(material = MochiTheme.materials.bar, backdrop = mochiBackdrop)`；展开 Dock 继续 `MochiTabBar(material = barMaterial, backdrop)`；`AppleRoot` 删除自写 `rawBackdrop/pageSurfaceBackdrop/pageGlass/LocalPageGlass` 采样链，只保留 `rememberMochiBackdrop` + `mochiBackdropSource` |
| 图二/三/四/五 四个播放浮层材质/布局不统一 | 队列、睡眠定时器、音质、Aa 是自写 `GlassMorphOverlay(matchMeloxButton)` 白玻璃 + 各写 padding；`⋯` 是 `MochiIconDropdown` 深玻璃 | 四个浮层迁 `MochiPopoverBox(anchor = 原触发按钮, popover = 内容)`：与 `⋯` 相同的 `GlassRole.Menu` 深玻璃面板、300dp 宽、26dp 圆角、内置 16dp contentPadding/滚动/Back/点外关闭；`PlayerQualityPanel`/`PlayerSleepTimerPanel`/`LyricAppearancePopoverContent`/`QueuePanelContent` 去掉外层 padding，统一 Mochi 字阶（navTitle/body/subhead/footnote）+ `MochiRadioButton`/`MochiSegmented`/`MochiButton(Tonal)` 恢复默认；`AppleViewModel` 互斥打开（queue/sleep/quality/Aa 同时只开一个） |
| 左右喇叭相同 | `MeloXVolumeRow` 左侧可听图标误用 `volume-2`，与右侧「调到最大音量」相同 | 左侧改 `volume-1`（静音 `volume-x`），右侧保持 `volume-2`；不可达的旧 `PlayerVolumePanel`/`PlayerPanel.VOLUME` 分支一并删除 |
| 图六 对话框太窄 | `AboutDocumentDialog` 在 `MochiDialog` 内又叠自绘标题/内边距/按钮，可用宽度只剩约 232dp，且未用原生 title/actions | `CtDialogs.kt` 的 `AppleDialog` 重写为 `MochiDialog` 原生签名（title/message/icon/actions/`dismissOnOutsideTap`）；`AppleDialogActionTone → MochiDialogActionRole`；`AboutDocumentDialog` 改用原生 title+「关闭」action，正文用 `MochiDialogScrollContent`，`ChangelogContent`/`LicensesContent` 使用 footnote/navTitle/`onSurfaceVariant`/`primary`；`ConfirmDialog`、`LibraryDialogHost`、`PlaybackAlertDialog`、`QrLoginDialog` 同步迁原生 title/message/actions（`mutableStateOf(blockDismissOnce)` 保留空名校验） |
| 图七 图标与文字间隔太远 | `MochiButton` 的 `MochiButtonContentRow` 已自带 8dp `horizontalSpacing`，`GlassPillButton`/`RetryPill`/`DetailPrimaryAction`/`LocalActionPill`/`QueueModeButton` 又在内容里手动 `Spacer(width = iconGap)`，叠加成约 22–23dp | 所有 `MochiButton` 内容删除手动 `Spacer(iconGap)` 与 `iconGap` 参数，只保留库自带的 8dp 单倍间距；`GlassPillButton` 的 `accessibilityLabel` 改写到按钮 `semantics`，图标 `contentDescription = null` |
| 搜索安卓按钮未对齐 Mochi | `SearchSongsHeader`「播放全部」为自绘胶囊；最佳匹配为自写圆形玻璃按钮 | 改为 `MochiButton(ProminentGlass, minHeight 42dp, padding horizontal 14dp)`（加载用 `MochiActivityIndicator` 16dp）+ `MochiIconButton(44dp, ProminentGlass/Glass)`，图标与文字由库统一间距 |
| 详情「播放全部/收藏」 | 同图七（`GlassPillButton` 叠加 Spacer） | 已由 `GlassPillButton` 修复覆盖，实拍确认间距为单倍 8dp |

### 13.2 死代码清理

- 删除 `GlassMorph.kt`（`GlassMorphOverlay`/`MorphPlacement`/几何函数已无调用者）、`PlayerGlass.kt`（`PlayerGlass/LocalPlayerGlass/LocalPageGlass/playerGlassSurface/playerPanelTint/dialogGlassTint/meloxPanelColors/PlayerLyricSheetOrigin/AnchoredPanelTransform` 已无调用者）、`GlassMorphRulesTest.kt`；`PlayerSecondBatchRulesTest.kt` 删除仅测 `anchoredPanelTransform` 的 2 项。
- `PlayerScreenNext.kt` 删除 `glassBackdrop`/`lyricOrigin` 参数、`LocalPlayerGlass`、`MochiBlurVisibility` 音量面板分支及其 import；`AppleRoot.kt` 删除 `playerGlassBackdrop/lyricOrigin/LocalPageGlass` 与 `liquidBackdropSource/rememberLiquidBackdrop`；`LiquidChrome.kt` 删除未用 import（`Backdrop`/`liquidGlassSurface`/`liquidTabIndicator`）。
- 保留：`LiquidGlass.kt` 设计系统公共 API、`LiquidChrome.kt` 的 `miniCapsuleBodyTint`（`GlassPolicyTest` 覆盖）、`MeloXStage` 常量。

### 13.3 构建/验证（仅模拟器）

- `cd /e/AI/android && '/d/android-toolchain/gradle-9.9.2/bin/gradle.bat' testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL in 14s`。
- 单测：**42 套件 225 项，0 失败 0 错误**（app 27 套件 135 项 + core/designsystem 4 套件 14 项 + core/data 11 套件 76 项；少掉的 13 项为已删除的 `GlassMorphRulesTest` 11 项与 `PlayerSecondBatchRulesTest` 2 项）。
- 最终产物：`dist/wuku-debug.apk` **76,896,626 bytes**，SHA-256 `03c0f5019c4fd8c41d7c6167c991f486b3231b64c61b3779f3d832a441b70527`；`adb install -r` Success；`am force-stop` + `am start -W`（TotalTime 1831ms）。`logcat` 无 `FATAL EXCEPTION`。
- 屏位：本轮实拍在 **Display 28 = mumuscreen027，uniqueId `4619827807345747227`**（`screencap -d 4619827807345747227`、`input -d 28`）；最终重装后 `am start` 落在主屏 **Display 0 = mumuscreen000，uniqueId `4619827820427265280`**。重装/重启后需重查 `dumpsys window displays | grep -E "Display: mDisplayId|mCurrentFocus"`。
- 只读实拍（全部经 Read 核对，未点红心/收藏/菜单写项/退出登录/新建/保存等写操作）：
  - `shot_lib2.png`：资料库页，Dock 胶囊与迷你条同为暖灰 Mochi 玻璃（图一统一）。
  - `shot_detail.png`：歌单详情页，首屏「播放全部」玻璃胶囊（图标+文字单倍间距）、「重命名/删除歌单」次胶囊、曲目列表。
  - `shot_search.png` / `shot_search_results.png`：搜索默认页与「love」结果，最佳匹配 44dp 青色 ProminentGlass 播放圆钮 + ⋯ 圆钮并列，歌曲区「播放全部」ProminentGlass 胶囊图标+文字间距正常。
  - 播放页：音量行左 `volume-1`、右 `volume-2`（图「左右喇叭相同」已区分）；`shot_queue.png` 队列 popover、`shot_timer*.png` 睡眠定时器 popover（点选 60 分钟后再选「关闭」还原）、`shot_quality*.png` 音质 popover —— 四个浮层与 `shot_songmenu.png` ⋯ 菜单同为 `MochiPopoverBox` 深玻璃 300dp/26dp 圆角/16dp 内边距；`shot_aa.png` Aa 歌词外观 popover（4 行分段 + 恢复默认，已点恢复默认还原）。
  - `shot_lyrics.png`：歌词页（Aa/红心/⋯、三行逐词高亮、标准·默认、裸白控制台、左 volume-1 右 volume-2）。
  - `shot_settings.png` / `shot_about.png` / `shot_changelog.png` / `shot_licenses.png`：设置关于页 native `MochiDialog` 更新日志与开源组件（明显变宽，正文 footnote，底部 48dp 全宽「关闭」，开源组件每项两行+分隔线+可滚动）。
  - `shot_final_home.png`/`shot_final_home2.png`/`shot_final_home3.png` 为对已无 App 的 Display 28 截图所得全黑（非 App 问题）；`shot_final_d0.png` 主屏冷启动主页（迷你条与 Dock 同玻璃，悬浮焦点环为鼠标 hover 态）；`shot_final_player.png` 清理死代码后重装冷启打开播放页（三行歌词、标准·默认、左 volume-1 右 volume-2、裸白控制台）。
- 未验证：真机/低端/平板/宽屏/横屏/深色主题/静态玻璃（`glass_blur` 关）/TalkBack/动画缩放 0/逐帧动效/未登录态/QR 登录对话框；`Aa` 等 popover 在宽屏双栏下的位置；release/minify；v6 成功分支。
- 未修既有问题：歌词制作行过滤（`KugouLyrics.kt`）；`CommentsPanel` 自定义暖色面板尚未迁 Mochi；`CtSelectRow`/`SongMenuButton`/`GlassButtonSurface`/`GlassCircleButton`/`AppleType` 字阶与 Mochi token 的进一步审计未做；`AppleDialog` 默认 `dismissOnOutsideTap = false`（按 Mochi 默认，原 wrapper 默认 true）。

## 第 10 轮（2026-12-27）：标题栏底色/玻璃取样源与全局背景统一
- **根因（用户截图 1 灰色齿轮、截图 2 蓝字浅绿分段）**：
  - 此前给 Mochi 脚手架/`MochiTitleBar` 传 `background = Color.Transparent`，导致 `rememberMochiBarBackdrop` 以透明为基底录制空内容；标题栏无 `mochiScrollEdgeFade` 底色、内容透在标题/返回钮后面；`MochiBarIconButton` 的 `Glass` 取样 `under` 为空时退回 `0xEBF5F5F7` 灰。
  - `MochiBridge.rememberMochiColorScheme` 曾覆盖 `MochiSegmented` 的自定义 colors（蓝字 accent + 浅绿选中底），且 `surfaceContainerLowest` 映射为 `background`（浅绿），偏离 Mochi 默认（不透明灰 track + 白/表面 thumb + 同色 SemiBold 文字 + Transparent shadow）。
- **Mochi 的做法**：页面有不透明底色 → `rememberMochiBarBackdrop(background)` 以该色为基底录制内容层；`Modifier.mochiScrollEdgeBlur(barBottom, edgeProgress)` + `Modifier.mochiBackdropSource(backdrop)`；`MochiScrollEdgeDefaults.progress(listState, 8.dp)`；`MochiTitleBar(background = barColor, backgroundProgress = edgeProgress, backdrop = backdrop)` 在 edgeProgress 0→1 时画 `mochiScrollEdgeFade(background)`，`MochiScrollEdge.Default` 为 Frosted（blur 22dp、fill 0.68/0.64、extent 20dp）+ 下沿 0.5dp hairline；栏内玻璃按钮经 `barGlass` 从同一 backdrop 取样。
- **落地**：
  - 新增 `CtPageScaffolds.kt`：`rememberCtBarBackground()` = `colors.washTop`（不透明）；`CtPageShell` 用 `rememberMochiBarBackdrop(barColor)`、`mochiBackdropSource`、`mochiScrollEdgeBlur(top = statusTop + MochiTitleBarDefaults.Height, alpha = edgeProgress)`、`MochiTitleBar(background = barColor, backgroundProgress = edgeProgress, backdrop = backdrop)`，并承接 Mochi 的 overscroll/refresh/fling/list item animation/scroll indicator。`CtCompactPageScaffold`（详情/收藏歌单/官方榜）与 `CtLargeTitlePageScaffold`（主页/榜单/资料库，largeTitle 作为首项内联滚动、滚动进度切换标题 blur reveal）。
  - `AppleTheme`：`mochiMaterials` 按 `glass_blur` 开关在 `mochiGlassMaterials(scrollEdge = MochiScrollEdge.Default)` 与 `MochiMaterials(scrollEdge = null)` 间切换；`mixColors` 提为 internal。
  - `MochiBridge`：表面色阶改为可预测单调映射（light low→highest 由白向 background 混；dark background→surface3）；`MochiSegmented` 移除自定义 colors，直接用 `MochiSegmentedControl` 默认配色（保留 compact 尺寸 behavior）。
  - `AppleRoot/FluidBackdrop`：抽 `ambientArtUrl(state)`；新增 `CtFluidBackdrop(state)`，`PersonalCenterOverlay`、`SettingsScreen` 复用，覆盖层不再透出底层页面。
  - 其它统一：`AppleColors.onGold` 固定墨色令牌 + 唯一 `CtVipStatusChip(text)`（Library 账号卡、AccountSheet、我的账号卡、设置账号卡 4 处 `0xFFFFD60A/0xFF2B1E00` 硬编码收敛）；`ProfileAvatar` 占位渐变改用主题 `accent→accentSecondary`；详情本地收藏/最近播放 hero 占位渐变改用主题 token；QR 占位图标由 `0xFF555555` 改 `Color.Black.copy(0.45f)`。
- **核实**：
  - `MochiChip` 默认选中即 `primary/onPrimary`（蓝底白字），搜索页热搜分组（`MochiChipGroup`）为 Mochi 原生默认，无需改；`CtSearchField` 已只是 `MochiSearchBar` 薄委托；`CtMochiTabRow` 已是 `MochiTabRow`；弹层为 `MochiSheet`/`MochiDialog`。
  - 实拍（emulator-5554，本轮重装后 logical display 5，uniqueId `local:4619826948029188612`）：主页大标题+Fluid 背景；资料库齿轮为浅绿玻璃圆钮（非灰）；设置页 MochiTitleBar 浅绿 washTop 实底+原生 MochiTabRow（蓝字下划线为 Mochi 默认）；滚动态 Browse/详情顶部为 Frosted 毛玻璃+hairline；`MochiSegmented` 为白 thumb+灰 track+同色粗体。
  - 构建：`gradle testDebugUnitTest assembleDebug` 成功；全模块 42 套件 225 项 0 失败（app 27/135、core:data 11/76、core:designsystem 4/14）。APK `E:\AI\dist\wuku-debug.apk` 76,896,626 bytes，SHA-256 `b77d9c973dd896d59ff945aaf04746420a95108b9a226a54b15baea95ea6d73a`，已 `adb install -r`。
  - 未验证：登录态（模拟器当前未登录，VIP 徽标未实拍）、深色主题、静态玻璃、真机；VIP 徽标 `gold/onGold` 对比度仅按主题值推导未截图。

## 第 11 轮（2026-12-27）：Dock/迷你条玻璃材质改用 Mochi 内置 Thick
- **用户反馈**（附裁切截图 `10.png`：Home 底部 Love Me/JMSN 迷你胶囊 + 展开四栏 Dock 浮在红橙/黄亮封面上）：「是不是动了液态玻璃效果？没有那么玻璃质感」。
- **排查结论**：
  - 第 10 轮没有动玻璃渲染（`LiquidChrome.kt` 自第 9 轮 15:22 后未改；`mochiMaterials` 仍为 Mochi 默认 `Regular` 8pt 模糊；`MochiGraphics` 默认 High，API 33+ `supportsShaders=true`；实拍确认模糊/折射/高光在跑，未退回纯色）。
  - 观感变化来自第 9 轮「统一成 Mochi」：迷你胶囊/紧凑 Dock 由自写白 0.62 面纱（`miniCapsuleBodyTint`，现不参与绘制、仅测试引用）改为 Mochi 原生 `MochiGlassSurface`/`MochiTabBar` + `MochiGlassDefaults.Regular`。Regular 浅色面色矩阵约 50% 白底 + 50% 背景，遇红橙黄亮封面透色强（深紫封面上显乳白）。
  - Mochi `docs/zh_CN/guide/theme.md`：Regular（8pt 模糊，标签栏/栏内按钮/搜索框/半屏面板）；Thick（16pt 模糊，保留折射/渗色/投影/边光，浅色只透 25% 背景、饱和度×1.8、提亮 10%、近白底，用于下拉菜单/上下文菜单/警告框）；Frosted（无折射 8pt 均匀模糊）。
- **用户选择**（AskUserQuestion）：改用 Mochi Thick。
- **落地**（唯一代码改动 `apple/AppleTheme.kt` `mochiMaterials`）：
  - `mochiGlassMaterials(scrollEdge = MochiScrollEdge.Default).copy(bar = MochiGlassDefaults.Thick)`；`glass_blur` 关时仍 `MochiMaterials(scrollEdge = null)` 静态回退。
  - `bar` 角色 → `LiquidChrome.kt` 迷你胶囊、Dock（`MochiTabBar`/`MochiGlassSurface`）、紧凑玻璃面、搜索脱离键全部统一 Thick；栏内 `control`（`MochiBarIconButton` 等）仍 Regular；菜单/警告框仍 Mochi 默认 Thick；sheet 仍 Regular。不复制 Mochi 源码/shader，只用公开 API 内置材质。
- **核实**：
  - `gradle testDebugUnitTest assembleDebug` 成功；42 套件 225 项 0 失败。
  - APK `E:\AI\dist\wuku-debug.apk` 76,896,626 bytes，SHA-256 `296e8c1fd5f55a7cbdb051d06e15d663957dbaa7e5cf6e740ebbaebaaca8c31a`，已 `adb -s emulator-5554 install -r` 成功，冷启动 TotalTime 1639ms。
  - 实拍（emulator-5554，重装后 App 画面在 MuMu `mumuscreen005` uniqueId `4619827203584079877`，与 `mDisplayId` 报值不一致，临时图见会话 scratchpad `thick_bottom.png`）：Home 迷你胶囊与四栏 Dock 呈乳白厚玻璃，后方亮粉/红封面仅微弱透色模糊，歌名/歌手及图标文字清晰，选中主页蓝图标与白盘正常，高光/边光仍在。
  - 未验证：真机/低端/平板/宽屏/横屏、深色主题下 Thick 深色配方（`saturate(1.5, 0.3, 32/255)`，仅按 Mochi 源码推导）、静态玻璃（`glass_blur` 关）、`MochiTabBar` 自适应亮暗切换、Frosted 备选；本轮未改动任何数据/协议/权益逻辑。

## 第 12 轮（2026-12-27）：浮动玻璃回迁自写 Backdrop，Dock 保留 MochiTabBar 透明底
- **用户反馈**：第 11 轮 Thick 实拍汇报后用户仅回复「还是没有玻璃效果」。
- **诊断**：第 11 轮切到 Mochi `Thick` 后观感仍偏乳白——`FaceThickLight` 为 75% 白底 + 16pt 模糊（Regular 为约 50% 白底 + 8pt 模糊），在暖色/亮封面上透色被压制，用户不认可 Mochi 内置 `Regular`/`Thick` 两种浮动玻璃配方。这不是渲染失败（第 11 轮实拍已见边缘高光与模糊），而是配方取向不同：项目自写 kyant Backdrop 在低模糊（3dp）下保留 vibrancy、透镜折射、色散与亮边高光，通透感明显强于 Mochi 内置玻璃。
- **方案（用户反馈驱动的、对第 9 轮「统一成 Mochi 玻璃」方向的例外）**：
  - 浮动玻璃三段——迷你胶囊、Dock 胶囊、搜索脱离键——回迁项目自有 `liquidGlassSurface`（`core:designsystem/.../LiquidGlass.kt`，kyant `backdrop:2.0.2`/`capsule:2.1.3`）：`vibrancy` + `blur(3.dp)` + `lens(refractionHeight 15.dp, refractionAmount 38.dp, chromaticAberration = true)` + `Highlight.Default(0.42/0.82)` + `drawShapeTint`；迷你胶囊用 `miniCapsuleBodyTint`（LIQUID 浅色白 0.62/深色海军蓝 0.34），Dock/搜索键用 `liquidBodyTint`（LIQUID 浅色白 0.34/深色 `0x12172A` 0.085）；`RoundedCornerShape(50)` 胶囊，迷你/Dock/搜索键 elevation 18/22/16dp。
  - Dock 展开态仍是 Mochi `MochiTabBar` 组件（选中指示胶囊、图标、标签、行为与无障碍由 Mochi 负责），改为透明底叠在 kyant 玻璃之上：`material = null`、`backdrop = null`、`colors = MochiTabBarDefaults.colors(container = Color.Transparent, shadow = Color.Transparent)`、`windowInsets = WindowInsets(0,0,0,0)`；`modifier` 链 `.liquidGlassSurface(...)` → `.clip(capsuleShape)`。
  - 根 `AppleRoot`：取样源由 `rememberMochiBackdrop`/`mochiBackdropSource` 改为 `rememberLiquidBackdrop`/`liquidBackdropSource(rawBackdrop, enabled = canGlass)`；`finish = LiquidGlassPolicy.finishFor(state.settings.glassBlur, Build.VERSION.SDK_INT)`（minSdk 34 恒 `LIQUID`，关 `glass_blur` → `STATIC` 近不透明渐变+边框回退）；`LiquidFloatingChrome(..., backdrop, finish)` 下传。
  - 不动部分：Mochi 其余材质维持默认——栏内控件/滚动边缘/sheet 仍 `Regular`，菜单/对话框仍 `Thick`（`MochiTheme.materials = mochiGlassMaterials(scrollEdge = MochiScrollEdge.Default)`，撤掉第 11 轮 `.copy(bar = MochiGlassDefaults.Thick)`）；`CtPageScaffolds` 滚动边缘仍 `mochiScrollEdgeBlur`。
- **改动文件**：`AppleRoot.kt`（根取样源与 backdrop/finish 下传）、`AppleTheme.kt`（`mochiMaterials` 回默认）、`LiquidChrome.kt`（`LiquidMiniPlayer`/`LiquidDockCapsule`/`LiquidDetachedSearchControl` 改 `liquidGlassSurface`，Dock 用 `MochiTabBar(material = null)` 叠玻璃，新增 `backdrop: Backdrop?`/`finish: GlassFinish` 参数并贯穿 `LiquidFloatingChrome`）、`AppleComponents.kt`、`SearchScreen.kt`（删除 4+3 行未用 import）。`LiquidGlass.kt` 与 `GlassPolicyTest` 未改，后者测的 `miniCapsuleBodyTint`/`liquidBodyTint` 重新进入实际绘制路径。不复制 Mochi 源码/shader。
- **核实（仅模拟器）**：
  - `gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL in 16s`；42 套件 225 项 0 失败（app 27/135、core:data 11/76、core:designsystem 4/14）。
  - APK `E:\AI\dist\wuku-debug.apk` **76,896,626 bytes**，SHA-256 `2c694ff160f27f3a74ad41cf48d10950ee92fe30bef26e27caa854fbfd3bcc29`；`adb -s emulator-5554 install -r` Success；冷启动 `am start -W` TotalTime 1276ms。
  - 实拍（emulator-5554 MuMu Android 15，运行中窗口 `mDisplayId=8`；截屏用 `screencap -a` 全屏并先清 `/sdcard/all_*.png`；临时图在会话 scratchpad `glass12/`）：
    - 主页展开态（`home_s.png`/`home_bottom.png`）：迷你胶囊与 Dock 通透，下方绿/红/白封面透出并有明显白色高光边与折射；`MochiTabBar` 选中「主页」指示胶囊与四栏图标标签正常，布局无错位。
    - 滚动收起态（`scroll1_s.png`/`scroll1_docknative.png`，上滑后）：左紧凑主页圆形玻璃键、中迷你胶囊（标题截断「BLACKPINK、SIN…」）、右搜索脱离圆形玻璃键，均通透带边光/折射。
    - 搜索页（`search1_s.png`/`search1_dock.png`）：点搜索脱离键切到搜索，Dock 展开、选中「搜索」半透明指示胶囊（背景暗色 Fluid 下显深蓝灰），迷你胶囊在上。
    - 资料库（`library1_s.png`/`library1_dock.png`）：点资料库切页，Dock 选中「资料库」半透明胶囊，页面正常。
    - 播放页（`player1_s.png`，点迷你胶囊标题进入）：封面/歌词/进度/音量/播放键正常；返回并点主页（`back_home_s.png`）回到顶部展开 Dock，玻璃透出亮绿封面。
  - `logcat -d -t 400 | grep -E "FATAL|AndroidRuntime|cleartune.*(E |Exception)"` 无输出；`/e/AI/*.png` 无残留；`AGENTS.md` 保持 ≤16 KB（16,384 bytes）。
- **未验证**：真机/低端/平板/宽屏/横屏、深色主题、`glass_blur` 关闭（STATIC 回退）、Frosted、TalkBack、动画缩放 0、未登录态登录流程、release/minify、v6 成功分支；本轮未改动数据/协议/权益/持久化逻辑。
- **方向说明**：第 9 轮曾以「统一成 Mochi 玻璃」为目标把浮动玻璃改成 Mochi `MochiGlassSurface`；第 11 轮换 Thick 仍被用户否定后，本轮只把浮动三段改回项目自有 Backdrop 光学，其余组件/滚动边缘/菜单/弹窗继续 Mochi 默认。后续如再调玻璃观感，优先在 `LiquidGlass.kt` 的 `liquidBodyTint`/`miniCapsuleBodyTint`/`liquidGlassSurface` 参数内调整，不要复制 Mochi 源码/shader。
- **同轮补充（选中指示块）**：用户附 Dock 选中「主页」裁切图「这个不是玻璃材质」。根因：Dock 以 `material = null` 走 `MochiTabBar` 非玻璃分支，未覆盖的 `indicator` 默认取 `MochiDefaults.selectedIndicator()` = 主题 `secondaryContainer`（不透明深灰蓝），压在 kyant 玻璃上呈实心块。修复（`LiquidChrome.kt` 唯一改动）：`MochiTabBarDefaults.colors(container = Color.Transparent, indicator = Color.Black.copy(alpha = if (colors.dark) 0.30f else 0.10f), shadow = Color.Transparent)`，对齐 `MochiGlassTabBar` 自身的选中块配方（自适应深浅 `Color.Black` 0.3↔0.1，静态态仅描该半透明色）；Mochi 选中块滑动/果冻/按压透镜/光晕/无障碍全部保留，`selectedContent` 仍走 Mochi 默认 `primary`。复核：`gradle testDebugUnitTest assembleDebug` 成功（42 套件 225 项 0 失败），新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `6fffaf58c8cc729244471c14ebc4711a212c6598bf24bc3c9a1815e001d1204e`，`adb -s emulator-5554 install -r` 成功，冷启 TotalTime 1344ms；实拍（本轮 `mDisplayId=9`，`all_2.png` 为 无酷 屏）主页选中「主页」与切到搜索后选中「搜索」均为半透明烟色胶囊，下方封面（红/绿）透出可见，无 FATAL（scratchpad `glass12/ind1_dock.png`、`ind2_dock.png`）。未验证同本轮前条；深色 0.30 配方仅按 Mochi 源码推导未实拍深色主题。

## 第 13 轮（2027-01-01）：迷你播放条与 Dock 玻璃统一
- **用户反馈**（附裁切截图：Home 底部迷你胶囊明显更乳白，Dock 更通透）：「上面的播放玻璃和导航栏的不统一」。
- **根因**：第 12 轮回迁自写 `liquidGlassSurface` 后，迷你胶囊仍用 `miniCapsuleBodyTint`（LIQUID 浅色白 0.62 / 深色海军蓝 0.34），Dock 与搜索脱离键用 `liquidBodyTint`（浅色白 0.34 / 深色 `0x12172A` 0.085）；其余光学参数（vibrancy、blur 3dp、lens 15/38、高光）完全相同，仅面纱浓度不同造成观感割裂。
- **改动**：`LiquidChrome.kt` 删除 `miniCapsuleBodyTint`，`LiquidMiniPlayer` 改用与 Dock/搜索键相同的 `liquidBodyTint(glassPalette, finish)`；`GlassPolicyTest` 原 `miniCapsuleVeilIsDenserThanTheDockGlass` 改为 `floatingMiniAndDockShareOneBodyTint`（断言 `liquidBodyTint` 各 finish/深浅数值及 STATIC 透明）。`LiquidGlass.kt`、玻璃光学参数与 Dock `MochiTabBar(material = null)` 均未改。
- **核实（仅模拟器）**：`gradle testDebugUnitTest assembleDebug --console=plain` 成功（163 项 0 失败）；`dist/wuku-debug.apk` 63,220,909 bytes，SHA-256 `442d61dc4277e8880d2270b1cf143b5b84003ea35c79abc6994c1ba866648f6d`；`adb -s emulator-5554 install -r` 成功，冷启 TotalTime 2030ms。实拍（MuMu `screencap -a`，`all_0` 为 无酷 屏）：主页迷你胶囊与 Dock 均透出后方红/绿/肤色封面色块并带白色高光边，浓度一致；歌名/歌手与四栏标签清晰；无 FATAL。未验证：深色主题、真机/低端/平板、`glass_blur` 关闭 STATIC 回退。
