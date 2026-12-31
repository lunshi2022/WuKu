# 播放页 / 歌词动效 / 页面切换对比与两轮落地（2026-12-25）

> 范围：只做静态只读对比（`tmp/research/refs/` 参考克隆，非交付），只借鉴可观察交互，不复制源码/素材/字体。落地改动为独立 Kotlin 实现。

## 1. 对比结论摘要

| 参考项目 | 借鉴点（可观察交互） | 不采用 |
| --- | --- | --- |
| MeloX-Android | 三行歌词逐词点亮、沉浸页邻行渐隐模糊、Apple Music 式封面页/歌词页切换 | GPL 源码、Apple 资产/字体 |
| QsMusic | 控制区克制、进度拖动预览与歌词联动 | 混合许可组件、复制源码 |
| Samoyed-Music | Karaoke 文本稳定分段、根级共享 hero morph | 单体结构、UI 复制 |
| Folia-rust | 按字素推进的歌词、封面飞行、页面淡入 | AGPL 源码、`.so` |
| shiyin-music | 歌词动效风格切换、外观面板 | 无许可声明的代码 |
| VibeMusic / Meliora / MoeTune | 全屏播放页布局、歌词滚动定位 | 无许可声明的代码 |

现场录屏/静态截图显示的 无酷 现状（封面页、歌词页）与 MeloX 同路线；差距集中在：浏览歌词时远处行仍带模糊、歌词列表上下边缘没有渐隐、拉丁词在 KRC 词区间内整词跳亮、拖动进度时歌词不跟随预览。

## 2. 本轮落地（第一梯队）

### A. 浏览歌词时清除远距模糊
- `LyricsStage.kt`：`meloXLyricDepth(index, activeIndex, browsing)`，`browsing = isDragged || !followEnabled || previewMs != null`。
- 浏览/拖动/进度预览时非当前行统一 α 0.55、模糊半径 0，行距保持可读；模糊过渡改为 120ms 快速收敛，回中后恢复距离梯度。
- 正常跟随时仍沿用原距离梯度（已唱行 α 0.36/0.22/0.11/0.045，未唱行 α 0.52/0.33/0.18/0.075，远行模糊 1.35–4.4dp）。

### B. 歌词列表上下边缘渐隐
- `LyricsStage.kt`：`lyricEdgeFade(topFadePx, bottomInsetPx, bottomBandPx)`，用 `drawWithContent` + `BlendMode.DstIn` 垂直渐变遮罩（离屏合成 `CompositingStrategy.Offscreen`），顶部 30dp、底部 48dp 渐隐带。
- 底部渐隐带随控制面板 `chromeProgress` 上移（`bottomFadeOverlap = MeloXControlsHeight * chromeProgress`），与 `LyricFocusShift = 42dp` 抵消，保证当前行聚焦位置不变；零尺寸视口返回安全档位（单测覆盖）。
- 静态回退：始终启用（纯绘制遮罩，不依赖模糊 API）。

### C. 拉丁词按字素（grapheme）内插
- `LyricsStage.kt`：`splitLyricGraphemes`（`BreakIterator.getCharacterInstance`，组合符/emoji 不拆散）、`lyricGraphemeSpans(startMs, endMs, count)` 在每个真实 KRC 词区间内均分，`MeloXWordLine` 对多字素词按 `pieceArrival = stageSoftStep(0f, 0.64f, meloXWordFraction(...))` 逐字素染色。
- 时长为 0 的词不伪造渐进时间（停在 `startMs`）；单字素词/中文短词仍走原整词路径。
- 单字素词（如单个汉字）仍走原整词路径；多字词（中文多字词、英文/数字）在同一真实词区间内均分点亮，歌词整词到达/抬升/字重等既有动效保持不变，不改变 KRC 词级时间权威。

### D. 拖动进度条时歌词同步预览
- `PlayerScreenNext.kt`：`NowPlayingScreenNext` 新增按 `song.id` 复位的 `scrubPreviewMs`，传给 `PortraitMeloXStage` / `WideMeloXStage` → 三行歌词/沉浸歌词/进度块。
- `MeloXProgressBlock`：`onDragStart`/`onValueChange` 发布预览毫秒，`onDragEnd`/点击定位前清空；拖动时歌词按预览时间显示当前行与点亮进度，并强制滚动到该行（弹簧 480/0.92，较跟随态更跟手）；松手后由正常播放进度接管。
- 预览期间 `browsing = true`（远距模糊清除，只保留当前行高亮）。

## 3. 测试与验证

- `MeloXPlayerMotionTest` 新增 5 项：浏览态去模糊、字素区间落在真实词区间内、零时长词不伪造渐进、字素不拆散组合字符/emoji、边缘渐隐停靠控制面板与零视口安全值。后续跟随弹簧变化不再破坏既有运动规则断言。
- JVM（第一梯队完成时）：`testDebugUnitTest` 35 套件 190 项全过，0 失败；含第二轮后的最终全量见 §4.D。
- 构建（第一梯队最终包，已被 §4.D 的 `c45f4834…` 替代）：`assembleDebug` 成功；`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `0fbcb206defa2f51bdbbb4abd4b95414f7d0074910aa4014a1f07a5e1a9d51f5`。此前的中间包 SHA-256 为 `902f1f62…`（登录前）、`671c0b78…`（首轮落地），均已被替代。
- 模拟器（MuMu，emulator-5554，1440x3200，登录后真实曲目播放）：安装成功、冷启动主页正常、无崩溃；本轮 4 项效果已实测，另发现并修复 2 项交互缺陷（见 §3.1）。

### 3.1 登录后模拟器实测（真实曲目与歌词）

实测流程：主页 → 迷你播放器进入播放页 → 封面页 ↔ 歌词页切换 → 控件自动隐藏/唤回 → 手动浏览歌词/回到当前 → 进度条点按与拖动预览 → 下拉关闭 → 切歌。

- 封面页：真实封面、标题/歌手、三行歌词块随真实播放进度推进（当前行逐字点亮，并在下一行开始时自然切换）；播放/暂停键显示为播放中状态，进度时间随真实进度推进。
- 歌词页跟随态：当前行加粗居中并逐词部分点亮（字素级；实测拉丁词「Whispers in the dark」前两词已亮、末词未亮，中文行同样逐字部分点亮），邻行按距离梯度模糊，上下缘渐隐；自动切到下一曲时歌词页保持打开并加载新曲歌词。
- 控件自动隐藏：播放中 5s 无操作后标题栏与控制台淡出，仅保留抓手与歌词（最终包已实测隐藏/唤回）；暂停、报错、面板打开时不隐藏为代码条件，未逐项实测。
- 隐藏态点击安全（最终包实测）：点隐藏播放键位置 → 只唤回控件，播放不暂停；点隐藏「…」位置 → 只唤回，不弹菜单；点隐藏红心位置 → 只唤回，收藏状态不变（红心保持已收藏）。点歌词行只唤回不跳转在较早中间包实测，最终包未复测。
- 手动浏览：歌词页上滑进入浏览，远距模糊清除（非当前行统一 α 0.55 清晰显示）、出现「回到当前」胶囊；停止操作约 2.5s 后自动回中并恢复跟随与模糊梯度，随后控件仍按 5s 自动隐藏（最终包复验，LyricsStage 修复生效）；点「回到当前」立即回中并恢复跟随，进度连续（无跳转）。
- 进度条：点按直接定位（实测 3:59 → 0:59）；按住拖动期间时间改为预览时间（实测 1:53 → 2:34，拖动按按下点为锚点做相对位移，进度条不跳）、歌词列表随预览时间滚动（截到的帧里为清晰统一行、显示「回到当前」；预览段落的当前行高亮因弹簧跟随滞后未出现在这两帧内，未逐帧核对）；松手后跳转到拖动目标（约 3:20，松手后媒体会话位置 3:22）并立即恢复跟随高亮。
- 下拉关闭：封面页下拉直接关闭回主页，迷你播放器继续播放；歌词页列表位于顶部时下拉/快速下滑关闭；列表位于曲中时下拉先滚动回上一条歌词，回到顶部后再下拉才关闭（嵌套滚动设计，非缺陷）。
- 其它路径：长行自动换行、纯音乐提示（「此歌曲为没有填词的纯音乐，请您欣赏」）、空歌词（「暂无歌词」+「重新匹配」）、下一首切歌等已在较早的中间包上实测；本最终包复验了上面列出的条目，未在最终包上重复跑长行换行/纯音乐/空歌词分支；控件可见时点歌词行跳转未单独实测。

### 3.2 实测发现并修复的缺陷（已包含在最终包）

1. 隐藏控件时误触：控件隐藏后原布局仍可被点击（隐藏的播放键/更多/红心/抓手位置直接命中或拖动关闭）。修复：`PlayerScreenNext.kt` 隐藏态标题栏按钮与抓手禁用，底部仅保留与控制台等高的透明点击层，点按只唤回控件不穿透；根手势 Press 也会先唤回控件。
2. 浏览后控件不再自动隐藏：`LyricsStage.kt` 在 `!followEnabled` 时用 `snapshotFlow { isScrollInProgress }.collect` 监听滚动并持续回调 `onUserInteraction()`，导致自动回中后的程序滚动不断重置 5s 计时。修复：释放滚动惯性后单次等待 `LYRIC_AUTO_RESUME_DELAY_MS` 再恢复跟随，不再监听后续程序滚动。

### 3.3 观察项与未验证边界

- 观察（未改）：控件可见时「回到当前」胶囊会与紧贴控制台上缘的半露歌词行部分重叠；浏览时顶部歌词行会滑入半透明标题栏下方。
- 观察（未改）：控件隐藏时「回到当前」距底 16dp 的布局未在实测中稳定出现（任何触摸都先唤回控件），仅代码路径存在。
- 未验证：真机；宽屏双栏（`WideMeloXStage`）；低端机/高刷下的模糊与弹簧手感；逐字素点亮节奏仅从静态帧确认「部分点亮」（中文与拉丁词均见），未逐帧核对节奏，emoji 未实测；屏幕阅读器对隐藏态点击层的语义播报。
- 证据层级：上述均为模拟器实测 + JVM 单测，不代表真机表现。

## 4. 第二轮落地（第二梯队）与 Aa 面板改造

### 4.A Aa 歌词外观面板改为与「…」一致的锚定 morph 小窗
- `Overlays.kt` `LyricAppearanceOverlay`：播放页 Aa 打开时 `anchored = controlAnchor != null`，`MorphPlacement.Anchored(maxWidthDp = LYRIC_POPOVER_WIDTH_DP)`、`denseTint = true`、`estimatedHeightDp = LYRIC_POPOVER_ESTIMATED_HEIGHT_DP (228f)`、遮罩上限 0.18。（第三轮起设置页的「打开歌词外观」入口与居中面板已移除，见 §4.E.9；仅保留 Aa 锚定小窗。）
- `LyricAppearancePopoverContent`：四行 `PopoverSegmentedRow`（字号 小/标准/大、字重 常规/加粗、对齐 居中/左对齐、动效 逐字/整行）+ 恢复默认。
- 状态：`AppleViewModel.openLyricAppearance()`（播放页 Aa）/`closeLyricAppearance()`；`AppleRoot` 的 BackHandler 与 `collapseAllowed` 纳入 `lyricSheetOpen`；播放页沉浸隐藏条件含 `!state.lyricSheetOpen`，面板打开时控件保持可见。
- `LyricsStage.kt`：外层 `BoxWithConstraints(modifier = modifier.clipToBounds())`，修复视口边界外的近邻行仍可命中点击的问题。

### 4.B 歌词动效风格（逐字 / 整行）
- `AppleModels.kt`：`LyricMotionStyle { WORD("逐字"), LINE("整行") }`，`AppleSettings.lyricMotionStyle`，默认 `WORD`；持久化 `cleartune_apple_v2` 的 `lyric_style`（`AppleStore.kt`）；恢复默认回到 `WORD`。
- `PlayerRules.kt`：`LyricAppearance.lineReveal`；`LyricsStage.kt`：`MeloXLineReveal { WORD_TOKENS, SENTENCE_SWEEP, WHOLE_LINE }`、`meloXLineReveal(lineReveal, hasWordTokens)`。`WHOLE_LINE` 时当前行以整行白色 `Text` 渲染（不再逐词染色），仍按真实行时间切换；不改时间轴、不改滚动与「回到当前」逻辑。

### 4.C 睡眠定时器（真实暂停）
- 模式：`SleepTimerMode { OFF, MIN_15, MIN_30, MIN_60, END_OF_TRACK }`、`SleepTimerUi(mode, remainingMs)`；仅本次运行，不落盘，强停/重启即关闭。
- 分钟档：`AppleViewModel.setSleepTimer` 启动协程循环，以 `SystemClock.elapsedRealtime()` 计 deadline；到点 `controller?.pause()`（真实暂停），状态清零。
- 播完当前曲：经 `MediaController.sendCustomCommand` 发送 `com.cleartune.music.PAUSE_AT_END_OF_ITEM` → `PlaybackService.onCustomCommand` → `FadingPlayer.setPauseAtEndOfMediaItems(true)`；Media3 1.8.0 在曲目结束时置 `playWhenReady=false`（reason `PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM`），`onPlayWhenReadyChanged` 识别该 reason → `completeSleepTimerAtTrackEnd()` 并 `syncFromController()`；随后再按播放从下一首继续。
- **易踩坑**：`MediaController` 只能发送会话在 `onConnect` 时声明的自定义会话命令。`PlaybackService` 的 `MediaSession.Callback.onConnect` 用 `AcceptedResultBuilder.setAvailableSessionCommands(DEFAULT_SESSION_COMMANDS.buildUpon().add(SessionCommand(ACTION_PAUSE_AT_END_OF_ITEM, Bundle.EMPTY)).build())` 声明；未声明时 logcat 报 `MCImplBase: Controller isn't allowed to call custom session command:…` 且命令被丢弃（定时看似开启但曲末不暂停）。
- 重新连接时 `applyPauseAtEndOfItem(sleepTimerArmsPauseAtEnd(_state.value.sleepTimer.mode))` 同步服务端标志；关闭定时即复位为 false。
- UI：`PlayerScreenNext.kt` 控制台第四个按钮（`Icons.Rounded.Timer`，`contentDescription = sleepTimerButtonDescription(state.sleepTimer)`，激活时 9dp 圆点）；`PlayerPanels.kt` `PlayerSleepTimerPanel`（标题、剩余时间、5 个 `CtRadioRow`、底部说明「定时仅在本次运行期间有效；到点执行的是真实暂停，可在播放键或进度条处继续播放。」）；第三轮起该面板改为根级锚定浓玻璃 morph 小窗（`Overlays.kt` `SleepTimerMorphHost`，见 §4.E.5），旧底部 `PlayerPanel.SLEEP` 浮层已移除；开启/关闭有提示条。
- `PlayerRules.kt`：`sleepTimerDurationMs / formatSleepTimerRemaining / sleepTimerStatusLabel / sleepTimerButtonDescription / sleepTimerEndOfTrackCompleted / sleepTimerArmsPauseAtEnd`。

### 4.D 测试与验证（第二轮，最终包）
- 单测：`PlayerSecondBatchRulesTest`、`MeloXPlayerMotionTest.lyricRevealStyleOnlyChoosesBetweenRealWordTimingAndWholeLine`、`SleepTimerRulesTest`（6 项）；全量 `testDebugUnitTest` 36 套件 197 项全过，0 失败 0 错误。
- 最终包：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `c45f4834db789dea077f1c075eaa3db9d74af2284cf4c31f10b08a4c2d77d549`（第一梯队 + 第二轮 + Aa 改造；替代 §3 中的 `0fbcb206…`）。
- 模拟器实测（MuMu，emulator-5554，1440x3200，登录后真实曲目）：
  - Aa：播放页点 Aa 在按钮下方弹出浓玻璃锚定小窗（与「…」菜单同 morph 风格，点外部关闭）；选「整行」后当前行整行白色点亮、随真实行时间切换；切回「逐字」恢复逐词/句内推进；「恢复默认」把 字号/字重/对齐/动效 复位为 标准/加粗/居中/逐字；整行设置经强停+重启仍保留；设置→歌词页显示动效行，点「打开歌词外观」仍为居中面板（含动效行），「完成」返回设置页。
  - 睡眠定时：面板为浓玻璃（封面/歌词不再透出干扰）；选「15 分钟」后标题显示「剩余 14:59」、说明行「剩余 14:59 后自动暂停播放」、控制台按钮出现圆点、提示条「已开启睡眠定时：15:00 后自动暂停」；选「关闭」后恢复默认文案、提示「睡眠定时器已关闭」、圆点消失。
  - 播完当前曲：播放中到曲末自动暂停在同一曲 4:04 / -0:00，不自动切下一首，定时圆点清除；之后按播放恢复并进入下一首（较早中间包实测；最终包复验了 Aa 面板、15 分钟开启/关闭与设置入口，未重跑播完当前曲到曲末）。
  - 控件隐藏态：点隐藏的 Aa 位置只唤回控件（不弹面板）。
- 观察项（未改，非本轮引入）：冷恢复暂停且流未解析时在进度条 seek，界面显示目标时间但按播放仍从检查点开始；播放中 seek 正常。暂停状态下歌词页当前行呈灰色（播放中为白色），未进一步排查。
- 未验证：真机、宽屏/平板（`WideMeloXStage`）、低端机；15/30/60 分钟真实到点仅代码路径 + 单测覆盖（实测只到 14:59 倒计时显示与关闭），未等满 15 分钟；队列最后一首的「播完当前曲」（STATE_ENDED）后再按播放的行为未实测；分钟档到点与播完档在息屏/后台/服务被杀场景下的表现未实测；屏幕阅读器播报。

### 4.E 第三轮：九项截图反馈修正（最终包）

用户附 9 张模拟器截图逐项反馈，全部落地并在模拟器复验（MuMu，emulator-5554，1440x3200，displayId 13；登录态真实曲目「温柔的海啸」）。

1. **Aa「对齐」切换无反应（图一）**：根因是 `LyricsStage.kt` 的 `MeloXSyncedLyrics` 写死 `TextAlign.Start`，三行 ticker 行用 `Alignment.CenterStart` / `centered = false`，完全忽略 `appearance.alignStart`（字重本身生效）。修复：`MeloXThreeLineLyrics` 读取 `appearance.alignStart` 并传给 `TickerRow(previous/next)`、`TickerCurrent`；`TickerRow` / `TickerCurrent` 的 Box 内容对齐、`Text` 的 `textAlign` 与 `fillMaxWidth()` 均按 `alignStart` 切换；`MeloXWordLine(centered = !alignStart)`、`MeloXSyncedLyrics` 的 `lineAlign` 同步。实测：选「左对齐」后三行与整行/逐字当前行全部左对齐，点「居中」恢复居中。
2. **封面页标题/歌手显示不全（图二）**：封面页标题行原固定 `.height(48.dp)`，24sp 标题 + 1dp 分隔 + 22sp 歌手两行超出被裁。改为 `Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 32.dp)`，并同步 `contentAfterArt` 估算（16+54+8+96dp）。实测「温柔的海啸 / 解语花」两行完整显示。
3. **音质角标缺「· 默认」（图三）**：`qualityBadgeLabel` 原来仅在 `actualQuality != requested` 时显示默认后缀（甚至反了）。改为：`pending != null → "切换中…"`；`actualQuality == requested.label → "$actualQuality · 默认"`；`actualQuality != null → "$actualQuality"`；`else → "${requested.label} · 默认"`。同时角标垂直 padding 由 4dp 改 3dp（紧凑 2dp）以适配 20dp 父行。实测显示「标准 · 默认」。`QualityRulesTest` 新增 `badgeKeepsDefaultSuffixWhenActualMatchesRequestedTier`（标准·默认 / 无损·默认 / 实际低于请求只显实际档）。
4. **圆圈轮廓过多（图四）**：对照 MeloX 静态只读结论（`MeloXNowPlayingCoreControls.kt`）：`SceneTransportButton` 是裸白字形，`clip(CircleShape)` 只做点击区，无背景/描边；`ScenePlayPauseButton` 裸白；`ScenePageButton` 未选中是裸字形（白 α0.72），无圆盘/描边，只有选中项才画白色玻璃圆盘（α0.85 + 0.6dp 描边 α0.9）+ 深色字形。按此改造 `PlayerScreenNext.kt`：`MeloXRawTransportButton` 去掉白色圆形背景与描边（保留 `clip(CircleShape)` 点击区、按压缩放 0.90、语义）；`MeloXVolumeRow` 静音/最大音量按钮去掉圆形背景与描边（保留点击区与图标）；`MeloXPageButton` 未选中不再画圆盘（裸图标白 α0.88，按下 1.0），仅选中项保留白盘 + 细描边 + 深色图标；角标/激活圆点保留。
5. **睡眠定时改为锚定浓玻璃 morph 小窗（图五）**：`AppleModels.kt` 新增 `AppleUiState.sleepTimerAnchor: Rect?`；`AppleViewModel.toggleSleepTimerPanel(anchor)` / `closeSleepTimerPanel()`；`openQueue`、`closePlayer`、`startQueue`、`jumpToQueueIndex` 均清空该锚点。`PlayerScreenNext.kt`：`immersiveEligible` 增加 `sleepTimerAnchor == null`（小窗打开时控件保持可见）；底部 `PlayerPanel` 浮层只保留 VOLUME/QUALITY（移除 `PlayerPanel.SLEEP` 与旧 SLEEP 分支）；`MeloXPageSelector` 定时按钮外包 `onGloballyPositioned` 记录 `PlayerPanelOrigin.anchor` 并 `onWake()` 后打开。`Overlays.kt` 新增 `SleepTimerMorphHost`（挂在 `AppleOverlays` 内、`QueueMorphHost` 之后）：`GlassMorphOverlay(anchor, MorphPlacement.Anchored(maxWidthDp = 320f), cornerDp = 24f, scrimMaxAlpha = 0.18f, elevation = 24.dp, estimatedHeightDp = 470f, denseTint = true)`，内容复用 `PlayerSleepTimerPanel`。实测：点定时按钮在按钮左上方弹出浓玻璃小窗（不再半透明悬浮在封面上），选 15 分钟状态行「剩余 14:5x」、按钮出现圆点；点「关闭」恢复并提示「睡眠定时器已关闭」。
6. **队列小窗太透明（图六）**：`QueueMorphHost` 增加 `denseTint = true`，与 Aa/⋯/睡眠定时同属浓玻璃（LIQUID 暗 0.88/亮 0.94；FROSTED 暗 0.90/亮 0.95；原非浓为 0.42/0.50/0.56/0.58）。实测队列小窗背景基本不透字。
7. **队列随机/循环合并为一个按钮（图七）**：`Overlays.kt` `QueuePanelContent` 头部两个 `PlayerBareAction` 圆形按钮换成一个胶囊容器（`clip(CircleShape)` + 淡底 `textPrimary` 8%/6% + 0.75dp `divider` 描边 + 3dp 内边距 + 2dp 间距），内含两个 `QueueModeKey`（36dp 点击区、按压缩放 0.88 弹簧、激活色 `colors.accent` + 激活底 18%/12%、未激活 `textSecondary`、`clearAndSetSemantics` Button + 描述）。实测随机与列表循环同时激活时两项均 accent 高亮。**（2026-12-26 已被单键播放模式胶囊+锚定菜单取代，见 `docs/queue-mode-menu-2026-12-26.md`。）**
8. **评论面板质感（图八）**：`CommentsPanel.kt` 面板表面由单色改为暖色纵向渐变（顶部向暖白/白提亮 7%/55%、底部向深棕/暖米压暗 24%/32%）+ 渐变描边（顶部高光 0.24/0.95 → 边线）+ 顶部 26% 高度的柔光 sheen；头部分隔线改为两端透明的水平渐变；头部关闭/返回改用新 `CommentHeaderAction`（44dp 裸图标、按压缩放 0.90 弹簧、按下淡底，不再画圆形描边）；评论头像改为纵向渐变 + 0.6dp 同色系描边。
9. **设置「打开歌词外观」无用入口（图九）**：该按钮只是把设置页里已经内联的同样四项（字号/字重/对齐/动效）再用居中浮层展示一遍，属重复入口。移除 `SettingsScreen.kt` 的按钮（保留「恢复默认」胶囊）、`CtComponents.kt` 不再使用的 `CtSegmentedRow`、`Overlays.kt` 的居中 `LyricAppearanceContent`、`AppleViewModel.openLyricAppearanceFromSettings()` 与 `AppleUiState.lyricSheetReturnToSettings`；设置页提示更新为「也可在播放页直接用 Aa 实时预览歌词外观；逐字按真实词级时间点亮，整行在当前行切换时整行点亮。」实测：歌词栏只剩内联四项 + 恢复默认 + 提示；点恢复默认回到 标准/加粗/居中/逐字。

- 单测：全量 `testDebugUnitTest` 36 套件 198 项全过（较 §4.D 新增 1 项音质角标测试），0 失败。
- 最终包：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `62bcb41862e4a49e38001df3e5c44a915832e774e24d8cda29b5decb8b6ec7b5`（含第三轮；替代 §4.D 的 `c45f4834…`），已 `adb install -r` 到 emulator-5554。
- 模拟器实测截图对应：封面页（标题/歌手完整、角标「标准 · 默认」、裸白传输/音量/未选中页键、选中歌词页白盘）→ 歌词页 Aa 左对齐/居中 → 睡眠定时锚定小窗（开/关）→ 队列浓玻璃 + 合并胶囊键 → 评论面板 → 设置歌词栏（无「打开歌词外观」、恢复默认）。
- 测试后已把模拟器上的歌词外观恢复默认（标准/加粗/居中/逐字）并关闭测试时开启的 15 分钟睡眠定时。
- 未验证：真机/宽屏；图四改造后的按压/无障碍播报未逐项实测；评论面板仅静态截图确认，未滚动长列表/楼中楼复查；睡眠定时小窗在横屏/小屏的锚定位置未测。

## 5. 未做（候选，等确认）

- 歌词页内翻译/罗马音（需真实翻译数据源，不伪造）。
- 音效面板（无真实 DSP/均衡器管线，不伪造）。
- 下一首试听提示（语义与数据来源未定，暂不做）。
- 页面切换：封面→歌词的共享轴 hero 已由 `PlayerMorph` 实现；参考项目的根级共享容器在 Compose 下需重排根布局，收益有限，暂不动。
