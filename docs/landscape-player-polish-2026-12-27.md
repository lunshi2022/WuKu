# 横屏播放页打磨（2026-12-27）

> 依据用户提供的横屏播放页截图（3200×1440 物理屏，约 1176×529dp，密度 522，`compactWide=true`）与源码检查；本轮仅调整宽屏两栏播放页布局，不改协议、账号与播放链路。

## 1. 发现的问题

1. **底部控制台溢出**：`WideMeloXStage` 把控制台高度写死为 `214.dp`，而 compact 内容实际合计 `46 + 10 + 64 + 10 + 44 + 42 = 216dp`，最底部的评论/队列/定时一行被裁掉 2dp。
2. **封面下方信息行与封面不对齐**：信息行原为 `fillMaxWidth()`，占满左侧 42% 栏宽，标题起点在封面左缘之外，红心/更多按钮也悬出封面右缘。
3. **横屏三行歌词起始位置与进度/控制台不齐**：宽屏非全页歌词分支未加控制台同款水平内边距，左对齐时比进度轨左缘偏出 14dp。
4. **`compact` 参数未生效**：`WideMeloXStage` 接收 `compact` 却始终按 compact 渲染并使用 214dp；大屏横屏（高度 ≥560dp）也用不到 279dp 的舒展控制台。

## 2. 改动

### `PlayerRules.kt`

- `WIDE_COVER_INFO_RESERVED_DP = 86f`：封面下方给标题/艺人/操作行预留的高度。
- `WIDE_COVER_INFO_MIN_WIDTH_DP = 220f`：高度受限时信息行保持可读的最小宽度。
- `wideCoverSideDp(columnWidthDp, columnHeightDp)`：封面边长取栏宽与「栏高 − 86dp」的较小值，下限 96dp。
- `wideInfoRowWidthDp(coverSideDp, columnWidthDp)`：信息行宽度跟随封面槽位，最小 220dp（不超过栏宽）；窄栏下不会溢出。

### `PlayerScreenNext.kt`

- `WideMeloXStage`：
  - 封面 `side` 改由 `wideCoverSideDp` 计算；信息行用 `wideInfoRowWidthDp` 定宽并水平居中，与封面槽位同宽，间距 compact 10dp / 常规 12dp。
  - 非全页歌词分支外包 `Box`，水平内边距与控制台一致（compact 14dp / 常规 32dp），歌词起始线对齐进度轨与控制台。
  - 控制台传入真实 `compact` 并使用 `MeloXCompactControlsHeight = 206.dp`（compact）/ `MeloXControlsHeight = 279.dp`（常规）。
- `MeloXControlsPanel` compact 尺寸重新配平：进度块 44dp、行距 8dp、传输行 56dp（按钮 48dp、侧键图标 26dp）、播放键 48dp（图标 36dp）、底部页键 44dp；内容合计 `44+8+56+8+44+44 = 204dp`，在 206dp 内留 2dp 余量，不再裁切。

### 测试

- `PlayerSecondBatchRulesTest` 新增 `wideCoverAndInfoRowAlignOnLandscapeAndStayReadableWhenHeightConstrained`：覆盖宽栏、矮横屏、极窄栏下封面边长与信息行宽度关系。

## 3. 模拟器实测

- 设备：MuMu 模拟器 Android，逻辑显示 9（物理 `mumuscreen008`），横屏 3200×1440、density 522（`1176×529dp`，`compactWide=true`）。
- 进入方式：首页点迷你条打开全屏播放页（`AppleRoot` 在全屏播放页将 `requestedOrientation` 设为 `FULL_USER`，主界面仍为竖屏锁定），再设 `user_rotation=1`。
- 真实曲目：Tegan and Sara《I Was a Fool》（真实网易/酷狗上游歌词与官方中文翻译）。
- 结果（截图人工核对）：
  - 播放态封面占满左栏槽位，标题「I Was a Fool」左缘、艺人左缘与封面左缘对齐，红心与「⋯」右缘止于封面右缘，不再超出。
  - 控制台底部评论/队列/定时一行完整可见，进度轨、传输键、音量条、底部页键均在屏幕内，无裁切。
  - 右侧三行歌词起始位置与进度条左缘对齐；官方翻译显示在激活行下方。
  - 点击封面进入全页歌词后，左侧封面与信息行保留，右栏显示官方译文（激活行及译文清晰），与底部控制台无重叠。
  - 暂停态封面按既有动画缩至 0.74×，信息行对齐的是封面槽位而非缩小后的画面，避免播放/暂停切换时文字与按钮跳动。
- 验证后已暂停播放，恢复 `accelerometer_rotation=1`、`user_rotation=0` 并回到竖屏主界面；未触发任何收藏/云写操作。
- 构建：`gradle testDebugUnitTest assembleDebug` 通过（45 套件 244 项，0 失败 0 错误）；`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `b4f177be204916627913d6f96d4b25f48b5766dcddce18d8a77f7fa122659493`（后续修改后的最终基线见 §5）。

## 4. 未验证

- 非 compact 大屏横屏（`heightDp ≥ 560dp`，如 1280×800 平板）的 279dp 控制台实际渲染。
- 真机、折叠屏、异形屏/挖孔、不同手势导航高度与横屏旋转过渡帧。
- 主界面及非播放页仍锁定竖屏（仅全屏播放页允许旋转）；横屏外页面未做专门适配。

## 5. 后续打磨（同日晚）：音量滑块去头 + 宽屏 5s 沉浸

- **音量去头**：`CtCapsuleSlider`（`PlayerPanels.kt`）新增 `showThumb` 参数，播放页音量行传 `false`，走自写 `FlatCapsuleSlider`：只画 6dp 胶囊轨（未填充底轨 + accent 填充），整条轨道按绝对横坐标点按/拖动直改值，不再绘制 Mochi 的 38×24 白色滑块头；固定路由禁用时轨道透明 0.38。其余调用方仍走原 MochiSlider。
- **宽屏 5s 沉浸**：`autoHideChrome = playback.lyricsOpen || wideLayout`。宽屏在播放中（无错误、无打开面板/弹层、无按住）5s 后隐藏抓杆、封面下信息行（歌名/艺人/红心/更多）与底部控制台；右栏三行歌词或全页歌词保留；根 `PlayerHeroLayer` 宽屏沉浸态只淡出歌名标题（`targetTitleAlpha`），左侧封面保留。暂停/缓冲/错误/浮层时立即显示。隐藏态全屏首次点按只唤回，`chromeActiveAtPress` 阻挡隐藏按钮误触；宽屏全页歌词宽屏下的隐藏态尚待实拍。
- **模拟器实测**（MuMu，横屏 3200×1440，`compactWide=true`；当前逻辑屏 11 / 物理 `mumuscreen010` unique `4619826876442645002`）：
  - 音量条无白色滑块头；点按到 30%（`volume is 30 in range [0..100]`）、拖动到 75%、点右端最大音量键回 100；系统 `STREAM_MUSIC` 同步。
  - 播放态等待 7s：控制台、抓杆、信息行与左下根标题全部退场，仅留左侧大封面与右侧歌词；点按非控件区域后控件与标题立即唤回；暂停态控件常显。
  - 隐藏态点按原播放键位置只唤回、不暂停；唤回后再点播放键才生效。
- **构建/交付**：`gradle testDebugUnitTest assembleDebug` 通过（45 套件 244 项，0 失败 0 错误）；`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `3c97cd4a04813d48511ac172a64cea4c01d99b7daada7397ecbac241dafedb9d`；已安装模拟器；验证后暂停播放、回竖屏并恢复 `accelerometer_rotation=1`/`user_rotation=0`；未触发收藏/云写。
- **未验证**：真机、大屏非 compact 宽屏、宽屏全页歌词沉浸态、系统自动旋转与旋转过渡帧、静音键实际点按。

## 6. 最终形态（同日晚）：左封面不变 + 右栏三行 → 多行瀑布歌词

用户反馈：横屏播放时要「左封面保持原样，右侧三行歌词变化为多行瀑布歌词」，此前尝试过的「左栏控制台 + 右栏歌词」与「整页歌词替换整个横屏舞台」均被否决。最终实现如下。

### 结构（`PlayerScreenNext.kt` `WideMeloXStage`）

- **左栏固定**：大封面（`wideCoverSideDp`）与下方信息行（`wideInfoRowWidthDp`，歌名/艺人/红心/⋯）在 `lyricsOpen` 两种状态下都保留，不再切到整页歌词页；`PlayerMorph.kt` 的紧凑头条件改为 `compactLyricsHeader = lyricsOpen && !wideLayout`，宽屏始终按大封面/大标题槽位绘制。5s 沉浸时仅信息行随 `chromeProgress` 淡出、封面保留。
- **右栏同位置交叉淡变**：`pageProgress`（`lyricsOpen ? 1 : 0`，tween 360ms）驱动三行 `MeloXTicker`（`alpha = 1 - pageProgress`）与完整 `MeloXLyricsStageHost`（`alpha = pageProgress`，`fillMaxSize`）叠放；两者共用右栏底部 `MeloXControlsPanel`（宽屏传 `pageProgress = 1f, chromeAlpha = chromeProgress`，仍为透明无底板/无遮罩）。点大封面或三行歌词调用 `openLyrics`，隐藏态首次点按只唤回控件（`chromeActiveAtPress`），再点才切换。
- **激活行避开控制台**（`LyricsStage.kt` `MeloXSyncedLyrics`）：短横屏视口底部有控制台渐隐遮罩（`bottomFadeOverlap`）时，在基础 `LyricFocusShift = 42dp` 上计算 `effectiveFocusShiftPx`：`baseCenterPx = viewportPx/2 - focusShiftPx`，`maxCenterPx = viewportPx - overlapPx - halfActivePx - 16dp`，取 `shift + (baseCenter - maxCenter).coerceAtLeast(0)`，让聚焦行保持在遮罩上缘之上；竖屏高视口不触发，保持原居中偏移。
- **交互沿用歌词舞台**：逐词点亮/整行两模式、邻行深度模糊、官方 KRC 译文（无官方译文不显示）、行点按 seek（`linesClickable = chromeProgress > 0.6f && error == null` 且 `seekGuard` 检查按压时控件已可见）、手动滚动后「回到当前」与 2.5s 自动回中、`resumeBannerBottom` 随控件可见性避开控制台；全部通过 `MeloXLyricsStageHost` 原有逻辑，未另写假数据或降级路径。
- **系统 Back**（`AppleRoot.kt`）：`playerOpen` 时 `if (lyricsOpen) vm.closeLyrics() else vm.closePlayer()`；横屏歌词态按返回先回到三行舞台（播放页不关），再按一次才关闭播放页回竖屏主页；竖屏歌词页同理先回封面页。
- 清理：删除旧 `WideArtworkStage` / `WideLyricsStage` 及 `wideStackedCoverSideDp` / `wideCompactCoverSideDp` / `WIDE_COVER_CONTROLS_GAP_DP`；`PlayerSecondBatchRulesTest` 删除旧的左栏控件槽测试，保留 `widePlayerIsOnlyForLandscapeLikeWindows` 与 `wideCoverAndInfoRowAlignOnLandscapeAndStayReadableWhenHeightConstrained`。

### 模拟器实测

- 设备：MuMu Android 15，`dumpsys window displays` 聚焦屏为 display 17 / `mumuscreen016`（uniqueId `4619827210700952848`）；安装/重启后显示映射与逻辑编号会变，以聚焦屏与截图实际尺寸为准。横屏 3200×1440、density 522（`981×441dp`，`compactWide = true`）。真实曲目《生死劫》五音Jw、银临（真实上游 KRC 歌词与官方译文）。
- 截图核对：
  - 默认（暂停）：左大封面 + 歌名/艺人/红心/⋯，右三行歌词，右下控制台完整（`l0`）。
  - 点封面后：左封面与信息行不变，右栏变为多行瀑布歌词，激活行「你我之间有太多羁绊」抬升至进度/控制台上方（`l1`）；播放态另见官方译文「化成心口的伤痕」在激活行下（`w16`）。
  - 播放态 5s 沉浸：左仅留大封面（信息行/抓杆淡出），右多行瀑布歌词（上下邻行渐隐模糊、激活行清晰），见 `w4`/`w9`/`w12`。
  - 隐藏态首次点按歌词/封面只唤回控件，不 seek/不切换（`w15`）；唤回后点上方歌词行 seek 生效（`w6` → `w7`，位置 72.9s → 68.4s，激活行切换）。
  - 右栏歌词上滑浏览后出现「回到当前」胶囊（`w10`/`w11`），约 2.5s 自动回到当前激活行（`w12`）。
  - Back：横屏歌词态 → 三行舞台（`l2` 与默认 `l0` 像素同帧），播放页保留；再按 Back → 关闭播放页回竖屏主页（`l3`）。竖屏：封面页（`p1`）→ 点封面进歌词页（`p2`）→ Back 回封面页（`p3`，与 `p1` 同帧）→ Back 回主页（`p4`），竖屏结构未受影响。
- 交付：`gradle testDebugUnitTest assembleDebug` 通过（45 套件 244 项，0 失败 0 错误）；`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `c093ea78301d5f3566eb91b25c26c3ce563c0f573d99c452897237176d66f593`；已安装模拟器。验证后播放保持暂停（《生死劫》3:47），回竖屏主页，恢复 `accelerometer_rotation=1`/`user_rotation=0`；未触发任何收藏/云写。
- 未验证：真机、非 compact 大屏横屏（`heightDp ≥ 560dp`）、系统自动旋转/旋转过渡帧、低端性能与耗电；仅模拟器 981×441dp 一档实测。

## 7. 12-28 调整：点击封面不再切换，播放静默自动转多行瀑布

用户反馈（附横屏三张截图）：取消「三行歌词点击封面变成多行」的手动切换；点击封面不再变成多行；改为播放过程中数秒无操作时自动进入多行瀑布歌词（即静默沉浸态）。

改动：
- `PlayerScreenNext.kt`
  - 移除 `WideMeloXStage` 大封面与三行歌词的点击切换（`openLyrics` / 封面 `clickable` / 语义入口删除），宽屏不再调用 `vm.toggleLyrics()`。
  - 宽屏 `pageProgress` 不再由 `playback.lyricsOpen` 控制，改由 `wideWaterfall = wideLayout && !chromeVisible`（进入 5s 静默隐藏时自动 360ms 交叉淡变为多行瀑布；点按唤回控件即回三行）。
  - 从竖屏歌词页旋入宽屏时自动 `vm.closeLyrics()` 清掉旧标志，系统 Back 直接关闭播放页，避免残留「先回三行」状态。
  - 竖屏封面/三行点击进入歌词页行为保持不变。
- `LyricsStage.kt`：`MeloXThreeLineLyrics` 的 `onOpen` 改为可空；为 `null` 时不加 clickable/Button 语义与「点击打开」文案，宽屏传 `null`。

模拟器实测（MuMu Android 15，display 4 / `mumuscreen003`，横屏 3200×1440 / 981×441dp compactWide，曲目《生死劫》真实上游歌词）：
- 默认暂停横屏：左大封面 + 信息行，右三行歌词 + 完整控制台。
- 点击大封面：画面保持三行歌词 + 控制台，不再切多行（`l1` → `l2` 同帧）。
- 点播放并等待 7s：控件/信息行/抓杆淡出，左封面按播放态 1.0 放大，右栏自动变为多行瀑布歌词（激活行清晰、邻行渐隐模糊），即用户图三。
- 再点按屏幕：控件与信息行唤回，右栏自动回三行歌词；竖屏封面页/三行显示未受影响。
- 验证后已暂停播放并恢复竖屏（`accelerometer_rotation=1`、`user_rotation=0`）；未触发收藏/云写。

构建/交付：`gradle testDebugUnitTest assembleDebug` 通过；`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `d79009e1511ee2b96a1586aaa7de8a2d625a366e8cdff44fce9259de9d69ae37`；已安装模拟器。未验证：非 compact 大屏横屏、真机、系统自动旋转过渡帧、歌词不可用时的沉浸态外观。
