# v272 播放页第二批 + 歌词/玻璃交互重做

> 2026-12-19 22:08（上海）。仍为 `com.cleartune.music` 2.7.0 debug；只记录本轮实际改动、证据与未覆盖范围。参考仓库仅静态观察交互，不复制源码/素材。

## 1. 交付物

- APK：[`dist/wuku-debug.apk`](../dist/wuku-debug.apk)，SHA-256 `c63a9a68d6edd9a10ecc92462898793f2d0f77102f8b7bbb94402cd95757766a`，78,100,484 bytes。
- `gradle testDebugUnitTest assembleDebug --console=plain --offline` 通过；**42 项 JVM 测试，0 失败**：原有 35 + 第二批规则 5 + 本轮锚定几何 2。
- 模拟器 `emulator-5554`，Android 15 / API 35，1440×3200；`animator_duration_scale=0.5`。最终 APK 已安装、冷启动、真实播放、旋转和返回首页复验；无 `AndroidRuntime:E` 崩溃。

## 2. 第二批功能（保留）

1. **歌词外观**：`LyricSize(SMALL .88 / STANDARD 1 / LARGE 1.15)`、`LyricWeight(REGULAR / BOLD)`、`LyricAlignment(CENTER / START)`；`cleartune_apple_v2` 键 `lyric_size / lyric_weight / lyric_alignment`，缺失或坏值回默认。只改排版，不改时间轴。
2. **实际音质**：`PlaybackSession` 按 song hash 记录 resolver 实际返回档，跨曲/失败/重新解析清理；`PlaybackUi.resolvedQuality` 仅 hash 匹配时显示，白名单 `128→标准、320→高品质、flac→无损、high→高解析`，未知不猜。最终包实播日志 `playback ready: requested=128 actual=128 format=mp3`，顶部/歌曲信息音质芯片显示「标准音质」。
3. **收藏 pending**：`favoritePendingIds` transient，单飞 guard，按钮语义/禁用/文案；不改云端成功/失败提示。真实账号红心写入具有外部副作用，本轮不点真实云收藏，仅单测 guard。
4. **横屏宽屏**：`isWidePlayerLayout(widthDp>=600 && widthDp>heightDp)`；仅 full player `SCREEN_ORIENTATION_FULL_USER`，关闭恢复纵向；宽屏左封面/信息，右歌词/进度/控制。最终包在 `user_rotation=1` 下打开/旋转、全歌词收起均正常；关闭播放页回首页自动恢复竖屏。设备设置已恢复 `accelerometer_rotation=1,user_rotation=0`。
5. **KRC 逐字**：Canvas draw 阶段读帧时钟，逐词 Sweep 填充/轻抬/发光，离开重组；最终包实际播放截图可见活动句由左向右填充。

## 3. 本轮反馈后的重做

### 3.1 信息层级/图标位置（参考 Samoyed Phone Apple、时音 player controls / lyric bottom bar、Meliora Equalizer）

- **顶栏只留左上玻璃收起键**；移除右上并排的 `Aa` 与「标准音质」两块灰胶囊。
- **歌曲信息行成为唯一动作组**：标题/歌手左对齐；歌手后跟紧凑**玻璃音质芯片**（显示实际档，点击进入音质默认设置）；右侧同一组三个 38dp 玻璃圆键 `Aa`（歌词外观）/ 红心 / 更多。长标题/歌手正常省略，pending 红心保持禁用。
- **不重复的播放面**：上一首/下一首改玻璃圆键；主播放键保留 accent 实心大圆 + 触感缩放；底部只留随机 / 循环 / 队列三枚玻璃圆键，队列角标内嵌。
  - 去掉底部重复的「显示/收起歌词」工具键：收起态点歌词预览开全歌词；全歌词用紧凑头部（竖屏）或右列右上角 accent 玻璃键（横屏）收起。
  - 去掉播放页低对比度应用内音量条；音量交给系统媒体键，与参考主播放器一致。
- 所有圆键使用 Material Rounded 填充族、统一光学尺寸，按下 `0.90~0.94` 触感缩放；不再混用裸 `IconButton` 与低对比小图标。
- 歌词外观不再直接铺在总设置：总设置保留一行「歌词外观 →」入口（摘要「标准字 · 加粗 · 居中 · 在播放页实时调节」），点它关闭总设置并打开播放页的同一玻璃面板。

### 3.2 真玻璃材质与锚定开合

- `PlayerGlass.kt`：`PlayerGlass(backdrop, finish)`；`NowPlayingScreen` 用 `rememberLiquidBackdrop + liquidBackdropSource` 仅录制**播放页自身**动态封面 wash（不是隐藏主页内容），`finish != STATIC` 时启用。所有播放页圆键、音质芯片、歌词面板统一走 `liquidGlassSurface`（同主页底栏/迷你播放器的 GlassPalette、lens/vibrancy/rim 与静态回退）。
- 歌词面板为紧凑半透明光学卡：光学暖/冷底随封面 wash 变，正文保持可读；不再手写白色渐变假玻璃。
- `PlayerLyricSheetOrigin` 保存实际 `Aa` 键 `boundsInRoot`；`anchoredPanelTransform(origin,target,progress)`：
  - 起点：卡片中心对齐被点 `Aa` 圆心，等比例缩到该键大小；
  - 过程：以卡片最终中心为轴，scale 从 `min(origin.w/target.w, origin.h/target.h)`（夹在 0.10–0.50）连续到 1，同时 translation 从 `originCenter-targetCenter` 回到 0；透明度同步淡入；
  - 关闭：反向收回同一 `Aa`；无测量源时（无播放页）退化为 0.94→1 轻升淡入；
  - 展开 360ms、收起 240ms，FastOutSlowIn；受系统动画尺度约 0.5 折半。`final-anim.mp4` 30fps 抽帧见 `screenshots/v272-panel-open-frames.png`。
- 面板位置：竖屏底部留预览/歌手信息在身后；横屏浮在左封面/标题侧上方（不挡右侧活动歌词），宽 340dp。

### 3.3 歌词滚动的画面与动效

- **三行预览**：`AnimatedContent` 按槽位内容变化；前进时三槽一起自下而上滚一行，旧字上行淡出、新字从下进入；后退整体反向；滚动 340ms / 淡入 230ms / 离场 270ms（`FastOutSlowIn`）。`animateRoll = motionEnabled`，关闭动态效果时直接切静态三行，不强行动画。
- **全歌词（参考时音 Apple Lyrics 的失焦/尺度聚焦 + Samoyed 520ms FastOutSlowIn 跟随节奏）**：
  - 所有行用同一基准字号 `27sp×外观倍率`、行高 `39sp×倍率`、同一字重（加粗→Bold，常规→Normal），活动句不再瞬间换字号/字重导致整行测量跳动。
  - 焦点由动画驱动：inactive scale `0.88` → active `1.0`（spring 260Hz/0.80）；alpha 渐变；活动句上浮 `-3dp`；景深模糊 `0.8 / 1.6 / 2.6dp` 随距离渐深，360ms FastOutSlowIn；活动 KRC 保留逐词 sweep/glow。
  - 跟随滚动：活动句已在屏幕内时用 `animateScrollBy` 520ms FastOutSlowIn，修正 `LazyListItemInfo.offset` 与 contentPadding 的坐标差，目标为视口光学中心；远跳/关闭动态效果时直接就位。手动拖动暂停跟随、释放 2500ms 后恢复、点句 seek 的逻辑保留。
  - 实测播放中连续换句后活动句保持屏幕中部（如「都藏心里」/「谁歌谁哭…」居中），上下句失焦、模糊和渐小；最终包 0:58 暂停时活动句居中，播到 1:04/1:08 后三行预览已换到下一组，8 秒内实际进度/歌词推进正常。

## 4. 本轮实测与限制

- **最终 APK 实测**：安装/冷启、竖屏播放页、玻璃面板开合录屏、默认外观恢复（标准/加粗/居中）、横屏播放页、横屏全歌词与右上角收起、横屏回竖屏、关闭回首页、实际 128k 流播放和进度推进；无崩溃。
- **证据图**：`screenshots/v272-playing-player.png`（最终包实播）、`v272-glass-panel.png`（竖屏玻璃面板）、`v272-full-lyrics.png`（景深+居中+逐词）、`v272-wide-player.png`、`v272-wide-lyrics.png`、`v272-panel-open-frames.png`（锚定动画帧）、`v272-preview-roll-frame.png`。
- 三行滚动的逐帧录屏 `roll3.mp4`（21:40）拍自同一滚动实现的相邻构建；最终包只复验了交换后的三行内容、实播推进与静态画面，未再次录到换行瞬间。全歌词未保存完整逐帧录屏，只验证最终/相邻构建的播放中居中、景深帧和自动跟随坐标日志。
- 最终包为 128k 普通实际档；未在最终包重测 320/flac 实流或真实 VIP 整首、未写真实云收藏、未验证 dark 主题下的新玻璃/纯静态玻璃回退、未在真机/低端测模糊与本地 Backdrop 录制耗电。系统动画尺度在本轮为 0.5，因此录屏中动效比默认设备快约一倍。
- 只改 `:app` 播放页与其玻璃/歌词组件、状态/规则测试和文档；未改主页暖色背景与排版，未触碰服务端/上游协议。
