# 播放页：去掉独立歌词切换键，改由封面 / 三行歌词 / 紧凑头切换（2026-12-26）

> 起因：用户截图底部白色圆形「歌词」页切换键，要求「能不能不用该按钮切换，参考一下其他项目」。目标是移除播放页底部唯一的歌词页切换键，改用参考项目可观察到的入口：点封面或三行歌词预览进入歌词页，点歌词页顶部紧凑封面/歌名艺人或系统返回回到封面页，宽屏双栏点大封面切换右栏。参考项目只做静态只读审阅（`tmp/research/refs/`，非交付），未复制源码/素材/字体/图标。

## 1. 参考项目处理方式（只读静态）

- **Samoyed**（Kotlin/Compose，`feature/player/phone/apple/`）：底部工具行没有歌词键。`PhoneAppleLyricsPreview`（三行歌词预览）整块 `clickable(onClickLabel = "打开沉浸歌词")` 进入沉浸歌词；沉浸页顶栏 `Row`（小封面 + 歌名/艺人）整行 `clickable(onClickLabel = "收起沉浸歌词")` 回到普通播放页；普通播放页的大封面本身不可点。
- **QsMusic**（`feature/player/.../NowPlaying.kt`）：仍保留底部 `PlayerAction.Lyrics` 键在 `Mode.Art ↔ Mode.Lyrics` 间切换；另有点击封面 `clickable { if (mode != Mode.Art) mode = Mode.Art }` 与 `BackHandler(enabled = mode != Mode.Art) { mode = Mode.Art }` 回到封面页。只借鉴「点封面/系统返回可回封面页」，不取保留歌词键的部分。
- **moeTune**（Flutter，`lib/pages/full_player_page.dart`）：封面/歌词为横向跟手拖拽翻页（`_offset`，过半或横向速度阈值 ±350 翻页），顶部圆点指示器可点按直达；横屏是左右双栏、右侧歌词常驻。横向翻页与现有上下歌词滚动/下拉关闭手势冲突，本轮不采用；横屏双栏现状保留。
- **MeloX-Android**（GPL，仅沿用其视觉骨架）：页面切换为 `MeloXNowPlayingPage.Lyrics` 页面枚举，未见可借鉴的无按钮入口；视觉与动效维持既有实现。

结论：取 **Samoyed 式「三行歌词预览点按进入 + 沉浸页紧凑头点按收起」**，再补 **大封面点按切换**（直觉入口，也是用户去掉独立键后的主要进入方式）与既有 **系统 Back 回封面页**；宽屏点左栏大封面切换右栏歌词/三行预览。

## 2. 采用方案与行为（`PlayerScreenNext.kt`）

- **移除底部歌词键**：`MeloXPageSelector` 不再渲染 `Icons.Rounded.Lyrics` 的 `MeloXPageButton`；底部行仅剩三枚玻璃工具键：评论、播放队列（带播放模式角标，规则见 `docs/queue-mode-menu-2026-12-26.md`）、睡眠定时器（激活圆点）。`MeloXPageButton` 的双态白盘/弹簧逻辑由三键统一使用（评论、队列、定时展开/选中态均为白盘+墨色图标+回弹；队列键此前误写死 `selected = false`，2026-12-28 已修正）。
- **竖屏封面页**：
  - 大封面透明测量槽 `MeloXArtworkPage` 增加 `clickable(onClickLabel = "打开沉浸歌词")`，语义 `contentDescription = "查看歌词：${song.title}"`，点击走 `onPanel(NONE); onWake(); vm.toggleLyrics()`。
  - 三行歌词 `MeloXThreeLineLyrics` 维持既有 `clickable(onClickLabel = "打开沉浸歌词")`，走同一 `onOpenLyrics`。
- **竖屏歌词页**：
  - 顶部紧凑身份 `Row`（72dp 缩略封面测量槽 + 歌名/艺人占位，实际图/文字仍由根 `PlayerHeroLayer` 绘制）整行 `clickable(enabled = chromeVisible, onClickLabel = "收起歌词，返回歌曲舞台")`，点击 `onUserInteraction(); if (chromeActiveAtPress()) vm.closeLyrics()`。
  - 右侧 Aa（歌词外观）、红心、⋯ 按钮改为 `enabled = chromeVisible` 且点击内再检查 `chromeActiveAtPress()`；`MeloXMoreButton` 增加 `enabled` 与 `allowClick` 参数。
  - `MeloXGrabber(onDismiss = { if (chromeActiveAtPress()) onClose() })` 并传 `enabled = !(playback.lyricsOpen && !chromeVisible)`：静默隐藏时抓杆不可下拉误关。
- **宽屏双栏 `WideMeloXStage`**：左栏大封面与信息行固定不变（`clickable` 切换 `vm.toggleLyrics()`，`onClickLabel` / `contentDescription` 随 `lyricsOpen` 在「打开沉浸歌词／查看歌词：曲名」与「收起歌词，返回歌曲舞台」间切换）；右栏在同一位置由三行歌词预览与完整歌词舞台交叉淡变（`pageProgress`），三行预览同样可点按进入（12-27 晚最终形态，见 `docs/landscape-player-polish-2026-12-27.md` §6）。宽屏播放态启用 5s 静默隐藏，见同文档 §5/§6。
- **系统 Back**：沿用 `AppleRoot.kt`：`state.playback.playerOpen` 时 `if (lyricsOpen) vm.closeLyrics() else vm.closePlayer()`；浮动面板打开时由 `PlayerScreenNext` 内 `BackHandler(enabled = playerPanel != PlayerPanel.NONE) { playerPanel = PlayerPanel.NONE }` 先收起面板。
- **静默隐藏（沉浸页 5s 自动退控件）与按压锁存**：
  - 根 `Box` 的 Initial-pass 指针监听在 Press 时记录 `chromeActiveAtPress = chromeVisible`、置 `pointerDown = true`、调用 `wakeChrome()`；Release/Exit 清 `pointerDown` 并 `wakeChrome()`。
  - 隐藏态下顶部任何点按只唤回控件：控件 `enabled = chromeVisible`，且 `chromeActiveAtPress()` 为假时 Aa/红心/⋯/紧凑头都不执行动作。
  - 隐藏态底部 279dp 透明覆盖层 `clickable(onClick = wakeChrome)`、语义「轻点显示播放控件」，拦截不可见的传输/进度/音量键，第一次点按只唤回。歌词场本身仍可滚动浏览（行点按仅在 `chromeProgress > 0.6` 生效）。
- **缺陷与修复（切歌后顶部唤回失效）**：根 `.pointerInput(Unit)` 协程捕获的是首次组合时 `remember(song.id) { ... }` 创建的 `MutableState` 委托对象（`chromeVisible`、`chromeActiveAtPress`、`interactionNonce`/`wakeChrome`）。自动下一首/切歌后 `song.id` 变化重建了新的委托，而 `pointerInput(Unit)` 协程仍读写旧委托 → 新曲隐藏态下点顶部既不唤回也不触发按钮（底部覆盖层每次重组新建因此正常）。修复为 `.pointerInput(song.id)` 并在代码中留注释：切换歌曲时重启监听，始终读写当前歌曲的委托。临时 `android.util.Log` 探针已在最终构建前全部移除（grep 确认无残留）。

## 3. 改动文件

- `android/app/src/main/java/com/cleartune/music/apple/PlayerScreenNext.kt`：顶部注释、`MeloXPageSelector` 去掉歌词键、`MeloXArtworkPage` 封面可点、`MeloXLyricsPage` 紧凑头可点与控件 `enabled`/按压锁存、`MeloXMoreButton` 参数、隐藏态覆盖层、`WideMeloXStage` 封面切换、根 `.pointerInput(song.id)` 修复。
- `docs/player-lyrics-switch-gestures-2026-12-26.md`（本文）、`AGENTS.md` §1/§3.1/§5 同步与瘦身。
- 未改：`AppleRoot.kt`、`PlayerMorph.kt`、`LyricsStage.kt`、`AppleViewModel.kt`（`toggleLyrics/closeLyrics` 既有）、播放/协议/持久化。工作区其余未提交改动属 2.7.0 既有 WIP，不是本次改动。

## 4. 验证

- **JVM**：`gradle testDebugUnitTest assembleDebug --console=plain` BUILD SUCCESSFUL；37 套件 207 项（`:app` 27/140，`:core:designsystem` 1/3，`:core:data` 9/64），0 失败 0 错误。
- **APK**：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `df6326320587505634e8c6be2d2718b0ffb3be10ec9c9667c1914374d3403a21`；`adb install -r` 至 emulator-5554 成功。
- **模拟器实测**（仅 MuMu `emulator-5554`，非真机；竖屏 1440×3200，宽屏临时旋转 3200×1440 后已还原）：
  - 主页迷你条进入播放页 → 封面页（底部仅评论/队列/定时三键）。点大封面 → 歌词页（紧凑头 + 歌词 + 控件）。点三行歌词 → 歌词页（0.5s 与 1.5s 截图均含紧凑头与控件）。点紧凑头 → 回到封面页。歌词页（无面板）按系统 Back → 封面页。
  - 播放 5s 后进入静默隐藏（仅剩歌词）。隐藏态点紧凑头区域：第一下只唤回控件、歌词页仍打开；第二下回到封面页。
  - 隐藏态 Aa / ⋯：第一下只唤回不弹窗，第二下打开歌词外观面板（字号/字重/对齐/动效/恢复默认）与歌曲菜单（从头播放这首歌/下一首播放/添加到喜爱的歌曲/添加到歌单）；该两项在带探针的同一逻辑构建上核对，最终构建复核了顶部唤回/二次关闭与下述切歌场景。
  - 切歌（下一首）后新曲隐藏态：点顶部→唤回且仍在歌词页，再点→回封面页（校验 `pointerInput(song.id)` 修复；新曲为「风起时你在哪 / 阿美呀」）。
  - 歌词页底部三键：评论打开「评论 · 136 条 · 风起时你在哪」真实评论列表；队列打开「播放队列 · 每日推荐 · 60 首 · 顺序播放」；定时打开「睡眠定时器」（关闭/15/30/60/播完当前曲，关闭选中）。Back 均先收起面板。
  - 宽屏（横屏双栏）：左大封面 + 右歌词；点左大封面在完整歌词舞台与三行歌词预览间切换，再点切回；随后已恢复竖屏与自动旋转。
- **未验证**：真机/低端机/平板；隐藏态红心单独点按（与 Aa/⋯ 共用同一锁存路径，未单独截图）；无障碍 TalkBack 实际读屏。
- 排查备注：点三行歌词后立即截取的一帧（约 1.3s 前）曾见无紧凑头，复测 0.5s 与 1.5s 两帧均正常显示紧凑头，判定为过渡帧截图时机，不改代码。
