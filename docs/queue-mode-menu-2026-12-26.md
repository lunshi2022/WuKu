# 队列播放模式：单键胶囊直接轮换 + 队列键角标（2026-12-26）

> 起因：队列面板头部原有两个独立圆形键（随机、循环，循环三态），用户询问功能并希望合并为一个按钮；首版做成「单键 + 锚定菜单」，用户试用后要求点按直接切换（去掉弹窗再点击），并指出播放页底部队列键的角标不随模式变化。参考项目只做静态只读对比（`tmp/research/refs/`，非交付），未复制源码/素材。

## 1. 参考项目处理方式（只读）

- **MeloX**：同胶囊内分列随机 / 循环 / 自动播放 / 自动混音等独立键，随机与循环可任意叠加。
- **PEACE-MUSIC**：随机与循环为分开的键，播放模式互斥。
- **QsMusic**：单个模式键 + 弹出菜单选择 4 种模式。
- **Samoyed**：单个键单击轮转 顺序→随机→单曲循环 三个状态。
- **VibeMusic**：两个独立键；**meliora**：仅有随机键。

最终取 Samoyed 式「单键单击轮换」的交互，但保留 4 个模式并延续 `QueuePlaybackMode` 枚举。

## 2. 采用方案与行为

枚举 `QueuePlaybackMode`（`PlayerRules.kt`）把 Media3 的 `shuffleModeEnabled × repeatMode` 归并为 4 个用户可理解模式，单选即同时写入两者：

| 模式 | 图标 | Media3 映射 | 播放页队列键角标 |
| --- | --- | --- | --- |
| 顺序播放 | PlaylistPlay | shuffle=false，REPEAT_MODE_OFF | 无 |
| 列表循环 | Repeat | shuffle=false，REPEAT_MODE_ALL | Repeat |
| 单曲循环 | RepeatOne | shuffle=false，REPEAT_MODE_ONE | RepeatOne |
| 随机播放 | Shuffle | shuffle=true，REPEAT_MODE_ALL | Shuffle |

- **点按直接切换**：`QueueModeButton` 单击调用 `AppleViewModel.cycleQueuePlaybackMode()`，读取控制器实时 `(shuffleModeEnabled, repeatMode)` 映射为当前模式，取 `next()` 后同步写回播放器；点击顺序固定为 顺序播放 → 列表循环 → 单曲循环 → 随机播放 → 顺序播放，不再弹出任何菜单/弹层（首版的锚定浓玻璃菜单、`queueModeAnchor` 状态、`QueueModeMorphHost` 与 `GlassMorphOverlay.panelTint` 覆盖均已删除）。
- 兼容旧状态：只要 `shuffleModeEnabled=true`（无论旧 repeatMode 为 OFF/ONE/ALL）一律显示为「随机播放」；再次轮入该模式会规范化为 shuffle + 列表循环。
- **行为变化**：旧版随机与循环相互独立（可出现随机+单曲循环等 6 种组合）；新版四态互斥，随机播放默认循环整个（随机后的）列表。
- 队列面板头部为 36dp 玻璃胶囊：图标 + 当前模式文案，按压缩放 0.90；**四种模式统一使用 accent 浅底 + accent 图标/文字**（暗 0.16 / 亮 0.12，按压 0.24 / 0.18），无中性/无底状态。语义描述为「播放模式 · 当前模式」，操作名「切换播放模式」。
- **播放页队列键角标**：`MeloXPageButton.badge` 由布尔改为 `ImageVector?`，取 `QueuePlaybackMode.badgeIcon`；顺序播放不显示角标，其余三态在白色圆盘上显示对应 11dp 图标，随模式实时变化。队列键 content description 非顺序播放时追加模式名（如「播放队列 · N 首 · 随机播放」）。

## 3. 改动文件

- `android/core/data/.../apple/AppleModels.kt`：移除 `AppleUiState.queueModeAnchor`。
- `android/app/.../apple/PlayerRules.kt`：`QueuePlaybackMode` 枚举（public，含 `label/shuffle/repeatMode/next()`）与 `queuePlaybackMode(shuffle, repeatMode)` 映射、`icon` 与 `badgeIcon`。
- `android/app/.../apple/AppleViewModel.kt`：移除旧 `toggleShuffle/cycleRepeat` 及菜单开关方法，改为 `cycleQueuePlaybackMode()` 直接轮换并写回实时 Media3 状态（监听回调仍同步 `shuffle/repeatMode`）。
- `android/app/.../apple/Overlays.kt`：`QueuePanelContent` 用 `QueueModeButton(mode, onClick = vm::cycleQueuePlaybackMode)`；删除 `QueuePlaybackModePanel`、`QueueModeMorphHost` 及 `AppleOverlays` 中的挂载。
- `android/app/.../apple/GlassMorph.kt`：撤回试作期的 `panelTint` 参数，恢复原 `playerPanelTint` 逻辑。
- `android/app/.../apple/PlayerScreenNext.kt`：队列键 `badge = playbackMode.badgeIcon`，非顺序模式补充模式文案；`MeloXPageButton.badge: ImageVector?`。
- `android/app/src/test/.../QueuePlaybackModeRulesTest.kt`：4 项单测（轮换顺序与回绕、映射、四态互斥、随机循环/顺序线性参数）。

## 4. 验证

- JVM：`gradle testDebugUnitTest assembleDebug --console=plain` 通过；37 套件 205 项，0 失败 0 错误。
- APK：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `0017ab71f717e818cd1638df58ce607bed87435bd1711aa74ddb3e27bc7fb714`，已 `adb install -r` 至 emulator-5554。
- 模拟器实测（仅模拟器，非真机，MuMu Display #10）：
  - 连续 8 次单点胶囊中心（920,1255），每次通过 `uiautomator dump` 读取语义描述：随机 → 顺序 → 列表循环 → 单曲循环 → 随机 → 顺序 → 列表循环 → 单曲循环 → 随机，与 `next()` 完全一致，单击只走一步，全程无菜单弹出。
  - 胶囊外观：单曲循环等各模式均为 accent 浅底 + accent 图标文字（截图片区核对）。
  - 队列键角标随模式变化并逐态截图核对：顺序播放无角标；列表循环显示 Repeat；单曲循环显示 RepeatOne；随机播放显示 Shuffle；content description 同步显示模式名（顺序模式不追加）。
- 未测：真机/低端机/宽屏、播放到列表末尾的实际切歌/到尾停止（依赖 Media3 原生语义，未端到端跑到尾）、重启后的模式持久化（未做持久化，随控制器默认状态）。
- 排查记录：前一轮连点截图后回看时，观察到的模式顺序与 `next()` 不一致；本轮改为每点一次立即 dump 语义描述逐次确认，实际轮换顺序与 `next()` 单测完全一致、单击只走一步，未改代码。
