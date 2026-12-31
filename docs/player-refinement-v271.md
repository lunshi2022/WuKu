# 播放页精修 v271（工作区，未发版）

日期：2026-12-19 19:35（Asia/Shanghai）
基线：无酷 2.7.0（versionCode 10，仍为 2.7.0 debug，不提升版本号）
交付包：`dist/wuku-debug.apk`（77,949,908 bytes）
SHA-256：`ae698a4c2a76eb7bfef258c545e36f7b2ddfe4a5a1595df33ef70c1abfde2e77`

## 1. 范围与边界

本次只做播放页 UI/动效与进度条交互草稿，不改数据层、协议、登录/权益、播放管线、检查点或持久化格式，不改主页。

改动文件：

- `android/app/src/main/java/com/cleartune/music/apple/PlayerScreen.kt`
- `android/app/src/main/java/com/cleartune/music/apple/PlayerMorph.kt`
- `android/app/src/main/java/com/cleartune/music/apple/AppleRoot.kt`
- `android/app/src/main/java/com/cleartune/music/apple/FluidBackdrop.kt`
- 新增 `android/app/src/test/java/com/cleartune/music/apple/PlayerDismissRulesTest.kt`
- 新增 `android/app/src/test/java/com/cleartune/music/apple/PlayerGlassContinuityTest.kt`

未改：`AppleViewModel.kt`、`PlaybackService.kt`、`LiquidChrome.kt`、`AppleTheme.kt`、`core:data`、`core:designsystem`。没有新增/修改版本号、没有 git 提交。

共享边界：

- `FluidBackdrop` 新增 `crossfade: Boolean = false`。根层/主页调用不传该参数，仍走原来的加载即切换路径；只有 `NowPlayingScreen` 传 `crossfade = true`。
- 主页动态背景、底栏、迷你播放器的外观与交互未改；`AppleColors`、`AppleType`、design system 玻璃令牌未改。
- 播放页的 wash 压暗和主色辉光只在 `NowPlayingScreen`/`ArtworkStage` 内部生效。

## 2. 实施内容

### 2.1 动态背景（仅播放页）

- **切歌不黑闪**：`FluidBackdrop(crossfade = true)` 保留旧的低清柔化封面作为底层，新图解码完成后以 460ms 淡入覆盖；动画结束清掉旧层。`motion = false`（系统移除动画或关闭动态氛围）时立即切换，无过渡。
- 背景动效本身仍是原来的低清软封面 + 三层旋转/呼吸（120/90/70s），未改共享实现参数。
- 播放页深色 wash 由 `0.20 / 0.42` 降到 `0.12 / 0.30`（浅色 0.12/0.30 微调为 0.10/0.26），让封面本身的蓝青透出来。
- `ArtworkStage` 增加封面主色 `accent` 的径向柔光（Canvas radial gradient；深色峰值 0.34，浅色 0.22），替代原来的氛围断层。

### 2.2 封面舞台去“套娃”

- 删除 `ArtworkStage` 里两张反向旋转的灰玻璃 sheet。
- 由根层 `PlayerHeroLayer` 画**一张随真实封面尺寸变化的玻璃托板**：比封面每边大 `11dp × morphProgress`、圆角 `coverCorner + 0.9 × pad`，填充主题 surface、1dp glassBorder 细边；`lyricsOpen` 的紧凑标题头图不画托板。
- 封面仍由单一 `PlayerHeroLayer` 绘制，保留原有 1.0 / 0.95 / 0.86 缩放、28/20/16dp 阴影与播放时 -0.8° 倾斜。

### 2.3 收起态三行歌词预览

- 原单行 `activeLine` 替换为 `LyricPreviewPane`：上一句（16sp Normal，透明度 0.42）/ 当前句（21sp Bold，0.97；前奏未到首句时降为 18sp Medium、0.62）/ 下一句（16sp Normal，0.42），均单行省略居中。
- 固定 `100dp` 槽高：加载中、空歌词、失败与就绪状态高度一致，切歌/加载不会让封面与控件跳动；状态文案为“正在获取歌词…”/“歌词加载失败，点按查看”/“暂无歌词”。
- 整块可点，仍调用 `vm.toggleLyrics` 打开全歌词；语义节点合并为 Button + 整块描述 + `onClick("打开歌词")`。
- 平滑时钟拆成 `rememberSmoothPositionState`（State<Long>）；预览通过 `derivedStateOf` 只监听活动句索引，索引变化才重组三行文本。原全歌词 `rememberSmoothPosition` 保留为取 `.value` 的兼容包装。

### 2.4 进度条拖动草稿

- `FluidSlider` 增加内部 `dragging` 状态、拖动回调（`onDragStateChange` / `onDragCancel`）与拇指按压放大（1.4×，140ms）。
- `ProgressBlock` 拖动中只更新本地 `scrubFraction`：拇指位置和左侧时间都读草稿，不调用 `vm.seekTo`；松手只提交一次最终位置；手势取消丢弃草稿。点按仍立即 seek。
- 暂停状态不变：`seekTo` 本身只 seek，不触发 play/resume。实测从 0:49 拖到 3:20 后仍为暂停（播放图标），歌词预览随新位置更新。
- 进度激活段改用 `colors.accent`，轨道 5dp，拇指 4dp。

### 2.5 整页下滑收起

- `PlayerScreen` 根 Box 上组合 `draggable(vertical)` 与 `nestedScroll`：普通区域由 `draggable` 处理；全歌词 `LazyColumn` 优先消费纵向滚动，只有滚到顶后的剩余下拉进入 `onPostScroll`，抬手由 `onPostFling` 结算。
- 阻尼映射：`offset = maxDrag × tanh(distance / maxDrag)`，`maxDrag = 148dp`；反函数用于重新抓取时与回弹中的位置无缝衔接。
- 判定：下拉原始位移 `> 72dp`，或松手向下速度 `> 950dp/s` 且位移 `> 24dp`，即调用 `vm.closePlayer()`（与返回键/左上箭头同一路径）；否则用 `spring(dampingRatio = 0.82, stiffness = 560)` 回弹到 0；系统移除动画时直接归零。
- 偏移由 `AppleRoot` 的 `PlayerDismissState` 持有；`NowPlayingScreen` 的整列内容通过 `graphicsLayer.translationY` 跟随；封面和标题由根层 `PlayerHeroLayer` 通过占位 `boundsInRoot` 跟随。
- **关键坑（已修）**：`boundsInRoot` 已经包含 Column 的平移，最初又在 `PlayerHeroLayer` 里加了一次偏移，导致拖动时封面和标题移动了 2 倍、标题压到歌手上。现在 hero 不再叠加偏移，只在拖动期间把目标动画切换为 0ms，使根层 hero 与页面严格同帧对齐；普通播放/暂停的封面缩放仍使用 300ms 曲线。`AppleRoot` 在 `playerScenePresent` 变 false（收起 morph 结束或瞬间收起）时清零偏移，保证下次打开从 0 开始。
- 提交收起时保留当前偏移不单独回弹，让 morph 从手指放开的位置自然收向迷你播放器。

### 2.6 控件分层

- 主播放/暂停键：76dp 玻璃圆 → 84dp `colors.accent` 实心圆，图标 48dp、`colors.onAccent`；带同色调阴影与细白高光描边；缓冲圈也使用 `onAccent`。
- 上一首/下一首：图标 43dp → 38dp、透明度 0.88，间距 30dp → 36dp，退为副层。
- 音量行：整体透明度 0.72，滑杆 176dp → 132dp，激活色/拇指降为 `textSecondary`，图标 18dp；仍是连续调音量，不改变原有行为。
- 底部四工具：移除常态边框与填充，仅 active（随机、非关闭循环、歌词打开）时显示 accent 半透明胶囊 + 描边；图标 22dp；队列数量改为右上角 surface2 小胶囊徽标。功能与无障碍描述不变。

### 2.7 收放过渡：底栏/迷你播放器保持真实玻璃（用户反馈修正）

**反馈**：切回主页时迷你播放器与底栏颜色不连贯，先出现一块发灰的底，闪一下才变成玻璃。

**根因**：`AppleRoot` 之前用 `canGlass = finish != STATIC && !playerScenePresent` 控制根页面采样与 `backdrop` 传参。`playerScenePresent` 直到收起 morph 结束（`morphProgress <= 0.0005`）才变 false，而 `FullPlayerChrome` 在 `progress < 0.325` 就开始淡出。因此主页已透出来的那段时间，迷你播放器/底栏拿不到 `backdrop`，只能画 `liquidGlassSurface` 的不透明静态底漆（浅色近白 0.93–0.955，深色不透明 elevated）；等 morph 结束才一秒切到真折射玻璃，形成“静态底 → 真玻璃”的闪跳。

**修复**：

- 新增纯规则 `isPlayerChromeOpaque(fullPlayerVisible, progress)`（仅 `fullPlayerVisible && progress >= 0.325f` 为真，与 `FullPlayerChrome` 达到 alpha=1 的阈值一致）与 `isLiveBackdropRequested(finish, chromeOpaque)`（非 STATIC 且 chrome 未完全遮住时请求采样）。
- `canGlass` 改为由 `isLiveBackdropRequested` 决定。效果：
  - 回主页（收起）一开始 `fullPlayerVisible=false`，立即重新启用 `liquidBackdropSource` 并给迷你播放器/底栏传 `backdrop`；此时播放器页仍完全遮挡约 2/3 过程，有足够时间录制首帧，等 `FullPlayerChrome` 开始淡出时，底下的迷你播放器/底栏已是真玻璃，并一直保持到主页静止，不再切换。
  - 打开播放页时，在 `progress < 0.325`（chrome 正在淡入、底栏/迷你播放器仍可能透出）期间继续采样，避免开场的静态底闪现；`progress >= 0.325` 后播放页完全遮住，停止采样并把 `backdrop` 置空（隐藏静态底），不增加全屏播放期间的每帧采样开销。
- 未改 `LiquidGlass.kt`、`LiquidChrome.kt` 或任何颜色/玻璃材质参数；主页正常停留时的真实玻璃外观完全没变。

## 3. 验证与证据

### 3.1 构建与单测

```
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain --offline
```

- BUILD SUCCESSFUL；`testDebugUnitTest assembleDebug`。
- JVM 测试共 35 项全部通过：app 19 项（其中新增 `PlayerDismissRulesTest` 5 项、`PlayerGlassContinuityTest` 5 项）、core:data 13 项、core:designsystem 3 项；0 failures / 0 skipped。
- 新增测试覆盖：阻尼小位移近似 1:1、单调且有上限 148dp、向上拖动不贡献偏移、反函数往返、距离阈值单独可收起、fling 需速度与最小位移同时满足、轻点噪声速度不触发、向上 fling 不收起。
- `PlayerGlassContinuityTest` 覆盖：主页始终请求实时玻璃（LIQUID/FROSTED）；STATIC 永不采样；收起开始瞬间（`fullPlayerVisible=false`、`progress=1`）仍保持采样；打开前期 `progress<0.325` 保持采样；`progress>=0.325` 且播放页可见时 chrome 不透明、释放采样用于性能；阈值 0.325 边界。

### 3.2 模拟器实测（`emulator-5554`，1440×3200，Android 15/API 35，debug 包）

测试使用模拟器已有登录态与缓存曲目“青衫 / 彭思文”，与基线相同；未做真实登录或取流回归。

| 场景 | 结果 | 证据 |
|---|---|---|
| 浅色播放页（收起重构后） | 三行歌词预览（上一句/当前句/下一句）；单层玻璃托板；主键 accent；底部工具仅图标；进度/时间正常；背景更贴封面蓝青 | `docs/screenshots/v271-player-light.png` |
| 深色播放页 | 同上；主键亮青 + 深色图标、进度激活段亮青；文字与背景可读 | `docs/screenshots/v271-player-dark.png` |
| 点歌词预览 | 打开全歌词，头部变为紧凑封面（不画托板），底部歌词按钮显示 active 胶囊 | 实测（可复现：点预览区域） |
| 全歌词拖动 | 在歌词列表内上下拖：浏览歌词并出现“回到当前”，播放页未被收起；点“回到当前”恢复跟随；点工具歌词按钮折叠回三行预览 | 实测 |
| 进度条拖动 | 0:49 拖至 3:20，松手后位置与歌词更新，仍为暂停（未自动播放），未触发下滑收起 | 实测（p5 阶段截图） |
| 短慢拖 150px | 未收起，回弹恢复 | `v271-player-dark-rebound.png`（回弹后） |
| 快速小甩 40px | 速度大但位移不足，未收起 | 实测 |
| 长拖 400px @2.6s | 提交收起；中途截图可见背景固定、内容与 hero 封面/标题/歌手/歌词/进度/主键一起下移且对齐 | `v271-player-dark-drag.png` → 松手后回首页 |
| 下滑后重新打开 | 偏移已清零，布局正常无残留位移 | 实测 |
| 全歌词在列表顶继续下拉 | 快速连续向下拉时先滚歌词；到达顶端后再次下拉触发收起（第二轮后回到首页） | 实测（rr1 仍在歌词浏览，rr2 已回首页） |
| 全宽下滑 / 左上箭头 / 系统返回 | 下滑与左上箭头均回首页（箭头实测）；系统返回沿用 `AppleRoot` 原 `BackHandler(vm.closePlayer)` 同路径 | 实测 + 源码核对 |
| 主页 | 前后布局、双卡、推荐列表、液态底栏、迷你播放器、暖色动态背景默认路径均未变 | `v271-home-before.png` / `v271-home-after.png` |
| 外观持久化 | 测试中切到深色再切回浅色；模拟器最终恢复浅色 | 实测 |
| 深色回主页过渡（修复后） | 临时把系统动画尺度调到 20 慢放并逐步直采 `screencap`：播放器仍遮挡时底栏/迷你播放器已切到实时玻璃；`FullPlayerChrome` 淡出时露出的即是带折射/彩色边缘的真玻璃，与落地主页一致，没有末尾静态底闪跳 | `v271-dark-return-midfade.png`（淡出中段直采：底栏高光/折射/内容透出已生效） |
| 浅色回主页过渡（修复后） | 同样慢放并直采：淡出中段底栏/迷你播放器为实时玻璃；恢复常速后回主页正常 | 实测 |

### 3.3 已知限制 / 未覆盖

- 本工作区未发版、未做发布签名、未做实体机/低端机/平板/横屏。
- 未重新做真实账号登录、VIP 取流或整首播放回归；本轮只复用模拟器既有状态做 UI 冒烟。
- `FluidBackdrop.crossfade` 与三行预览跨曲切换逻辑已实现并通过编译/静态核对，但本轮没有在播放中切歌，因此“真实切歌时的 460ms 背景交叉淡入”尚未逐帧实测；`motion=false` 的立即切换分支同样未在真机点验，只做了代码路径核对。
- 进度条拖动草稿通过最终 UI 位置/暂停状态验证（松手一次提交），未抓取 Media3 内部 seek 调用次数。
- 系统“移除动画”/动态氛围关闭时的新增回弹降级仅做代码路径核对，未单独在模拟器切换系统动画尺度实测。
- 全歌词顶部继续下拉依赖嵌套滚动剩余量；快速连拉可触发，未做极慢拖动的边界曲线测量。
- 最终 `dist/wuku-debug.apk`（含玻璃连续性修复）已重新构建；构建产物与 dist SHA-256 一致。修复前一轮的安装冷启动也验证主页正常；慢放录制后已把模拟器 `animator_duration_scale` 恢复为原值 0.5，并把外观恢复为浅色（`v271-home-restored-light.png`）。
- 最终修复后的源码变更只在 `AppleRoot` 玻璃采样判定与新增纯规则/单测，`PlayerScreen`/`PlayerMorph` 视觉逻辑未再改动。

## 4. 后续

v271 为第一批 UI/动效；第二批（歌词外观设置、横屏/平板双栏、收藏 pending 与按钮状态语义、实际音质档位展示、逐字绘制离开重组）尚未实施，亦未进入本包。
