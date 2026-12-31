# 播放页四处 UI 修正（2026-12-26）

> 范围：播放页标题截断、进度行音质角标居中、音质弹层居中、播放队列无封面紧凑化。不改取流/权益/队列逻辑。

## 1. 歌名显示不全

- 现象：`Paraglider` 在封面页标题槽显示为 `Paraglid...`。
- 根因：根 hero 标题按字重 700 绘制，但 `HeroTitlePlaceholder` 用 SemiBold(600) 撑宽度，占位固有宽度小于实际测量宽度，`Text` 误判溢出并省略；同时长标题此前只有单行省略。
- 实现（`PlayerMorph.kt` `PlayerHeroLayer`）：
  - 占位 `HeroTitlePlaceholder` 增加 `maxLines`；封面页与紧凑歌词头占位字重改为 `FontWeight.Bold`（700），紧凑头字距对齐 -0.2sp，消除宽度失配。
  - 稳定态（`p >= 0.999`）用 `rememberTextMeasurer` 以同样式单行测量，仅当宽度 > `titleWidth + 1px` 才视为溢出。
  - 溢出且系统动画开启：`basicMarquee` 单行缓慢滚动（30dp/秒，等 900ms 起播、1400ms 回环），左右 24dp 边缘渐隐（Offscreen + DstIn）。
  - 溢出且系统动画关闭：允许 2 行完整显示；未溢出仍单行省略。
- 结果：`Paraglider` 单行完整显示，不再截断；超长歌名自动滚动/两行兜底。迷你条保持单行省略。

## 2. 进度行音质角标上下不居中

- 根因：角标文案 `Text` 默认包含字体上下留白（`includeFontPadding`），在固定小胶囊内视觉偏下约 2dp。
- 修正（`PlayerScreenNext.kt` 进度行角标、`PlayerPanels.kt` `QualityStatusChip`）：
  - 文案样式加 `PlatformTextStyle(includeFontPadding = false)` 与 `LineHeightStyle(Alignment.Center, Trim.None)`。
  - 角标 `Row` 固定高度 18/20dp，只保留左右内边距，移除上下 padding。
- 实测：胶囊中心 y=2418，文字中心 y=2415.5，基本居中。

## 3. 音质弹层水平居中并贴近角标

- `GlassMorph.kt`：`MorphPlacement` 新增 `AnchoredCentered(maxWidthDp)`，配纯函数 `anchoredCenteredMenuTarget`：水平方向按视口与边距居中，垂直方向按 `anchoredMenuTarget` 的翻边规则贴靠触发控件（下屏向上、上屏向下，放不下翻边，留 8dp 间隙），超出时钳制到边距内；morph 仍从角标原地展开。
- 曾短暂改为 `MorphPlacement.Centered` 屏幕正中，用户反馈「离按钮太远」，故改为水平居中 + 垂直贴靠角标上方；`Centered`/`centeredPanelTarget` 保留但播放页不再使用。
- `Overlays.kt` `QualityMorphHost`：`placement = MorphPlacement.AnchoredCentered(maxWidthDp = 280f)`。
- 单测：`GlassMorphRulesTest.anchoredCenteredPanelCentersHorizontallyAndSitsAboveTrigger`（底中角标 160..340×840..868、280×300 → x 66..346、bottom 832 = 角标 top-8；顶部角标开在下方；超尺寸钳制 12..400×12..688）；`centeredPanelSitsInTheMiddleAndClampsToMargins` 保留。
- 实测（1440×3200）：面板水平居中 x≈266..1174，底边紧邻「标准 · 默认」角标上方 8dp，角标完整露出。

## 4. 播放队列去封面、缩小

- `Overlays.kt` `QueuePanelContent` / `QueueMorphHost`：
  - 行内移除 44dp 封面与间距；仅保留歌名/歌手、时长，当前播放行以 `GraphicEq` 图标标识；行内边距横向 18dp、纵向 7dp。
  - 头部收紧：`padding(start 18, end 16, top 10, bottom 8)`，标题 20sp，副标题 2dp 间距；保留单键模式按钮。
  - 面板宽 340→300dp（`MorphPlacement.Anchored(maxWidthDp = 300f)`），`estimatedHeightDp` 430→300，列表 `heightIn(max = 300.dp)`、底部 6dp + 外层 10dp 内边距；圆角 28dp 不变。
- 实测：面板无封面、宽约 300dp、高度明显缩小，列表内滚动正常，底部圆角完整；当前曲图标/时长正常显示。

### 4.1 行首序号（同日追加）

- 每行最左新增 1 起的序号：24dp 定宽、右对齐、13sp 数字等宽（`fontFeatureSettings = "tnum"`）；当前播放行序号用 accent 半粗，其余 `textTertiary` 中等字重；序号后 10dp 接歌名/歌手列。当前曲行右侧 `GraphicEq` 图标保留。
- 实测：队列从 1 开始依次编号，与歌名左缘对齐，当前行序号高亮。

## 5. 验证

- `gradle testDebugUnitTest assembleDebug --console=plain`：BUILD SUCCESSFUL；37 套件 209 项 JVM 测试全过（app 27/142，core:data 9/64，core:designsystem 1/3）。
- 产物：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `c55b9a9828e597a3a82e237d467b5d44da03f7e443e13d6500e21aeea3e45fb5`。
- MuMu 模拟器（emulator-5554）实测：`Paraglider` 标题完整；音质角标文字居中；音质弹层居中；队列无封面紧凑面板。真机/宽屏/横屏未测。
- 注：模拟器多屏偶发启动在非活动物理屏，需 `am display move-stack <rootTaskId> 0` 后以活动物理屏 `screencap -d` 截图。
