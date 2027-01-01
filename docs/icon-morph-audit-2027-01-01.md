# 全应用图标 morph 效果审计（2027-01-01）

范围：`android/app` + `core/designsystem` 全部图标渲染点（`CtIcon`/`MochiLucideIcon`/`rememberCtIcon`/`CtHeartIcon`/`MochiMorphIcon`）。目标是把「同一位置、随状态在两个/多个图标间切换」的图标统一到图标页「换一个」的 magic-replace 效果（`MochiMorphIcon`，轮廓配对 + 中途微模糊）。只读静态图标、加载占位、系统通知栏图标与由 Mochi 控件自带动画承担的状态不在此列。

## 已接入 morph

| 位置 | 状态切换 | 实现 |
|---|---|---|
| 播放页播放/暂停 | `play` ↔ `pause`（Play/Pause Filled） | `PlayerScreenNext.kt` `MeloXPlayPauseButton`：`MochiMorphIcon` 常驻挂载，缓冲时 `alpha=0` 叠 `MochiActivityIndicator`（`spinnerLatched` 到 `isPlaying` 才收）；1.2dp 光学偏移与 morph 同弹簧；`MochiIconButton` 按压关掉放大/跟手回弹 |
| 迷你条播放/暂停 | `play` ↔ `pause` | `LiquidChrome.kt` 新增 `MiniPlayPauseButton`，与播放页同一套常驻 morph + 缓冲锁存 + 无按压弹跳（原实现在缓冲时直接卸载图标、恢复时瞬间弹出） |
| 播放页静音/恢复 | `volume-1` ↔ `volume-x` | `PlayerScreenNext.kt` `MeloXVolumeRow` 由 `MochiBlurCrossfade`+`Bounce` 改为 `CtMorphIcon`（仅 morph，不再额外弹一下） |
| 队列面板播放模式 | `list-music` ↔ `repeat` ↔ `repeat-1` ↔ `shuffle` | `Overlays.kt` `QueueToolbarButton` 用 `CtMorphIcon` 替换静态 `CtIcon`，去掉旧 `Bounce` 叠加 |
| 播放页队列键角标 | 模式角标 `repeat` / `repeat-1` / `shuffle`（顺序播放无角标） | `PlayerScreenNext.kt` `MeloXPageButton` 的 badge 用 `CtMorphIcon`（11dp） |
| 详情页 收藏/已收藏 | `heart` Outline ↔ Filled | `DetailScreen.kt` `DetailSecondaryAction` 对 heart 传 `leadingIconVector = rememberCtIcon(...)`，`GlassPillButton` 新增可选 `leadingIconVector`：用 `MochiMorphIcon` 并保留挂载（loading 时 `alpha=0` 叠转圈），收藏确认后 morph |
| 详情页 关注/已关注 | `user` Outline ↔ Filled | 同上（icon="user"） |
| 评论 展开/收起 | `chevron-down` ↔ `chevron-up` | `CommentsPanel.kt` `CommentCapsuleAction(morphIcon = true)` 用 `CtMorphIcon(13dp)` |
| 所有红心 | outline ↔ filled | 既有 `CtHeartIcon`（`MochiMorphIcon` + `Bounce(trigger=filled)`）已覆盖播放页/歌词/歌曲菜单/已喜爱标记/我的官歌/详情空态/列表行 |

公共入口：`CtIconSet.kt` 新增 `CtMorphIcon(name, tint, modifier, size, style)`（内部 `rememberCtIcon` → `MochiMorphIcon`，调用点保持稳定槽位即可 morph）。

## 审计后保持原样

- **静态单态图标**（大量）：Dock 四栏图标、列表/设置/个人中心/搜索的入口图标、播放主按钮（首页卡片/搜索结果/详情主胶囊均为静态 `play`，没有播放↔暂停切换）、专辑/歌单封面占位图标、返回/搜索/清空/复制等。
- **图标与自绘动画切换**：`AppleComponents.kt` 当前曲封面上的 `PlayingBars` ↔ `audio-lines`（一边是自绘均衡器动画而非 Mochi 矢量，morph 不适用）。
- **选中态不变图标**：播放页评论/队列/定时页键图标本身不换，仅选中白盘 + `MochiSymbolEffect.Bounce`；定时键 `Pulse`；Dock `MochiTabBar` 的 `selectedIcon == icon`，选中果冻/指示器由库承担。
- **加载占位**：搜索「播放全部」的 `play` ↔ `MochiActivityIndicator` 是同一槽位的 loading 占位，非两图标互换，保留旋转指示。
- **设置/列表选项**：音质/外观选项每行有各自固定图标，选中只换颜色/单选，不是原位换图标；开关/分段/复选由 Mochi 控件自带动画。
- **系统通知栏**：`NotificationButtonRules.kt` 的播放模式/红心图标映射到 Media3 `CommandButton` 资源，由系统 RemoteViews 每次重建，无法在通知栏内播放 Compose morph。

## 验证

- `gradle testDebugUnitTest assembleDebug` 通过；`dist/wuku-debug.apk`（SHA-256 `854f79ae03ccd22702fae8a6b06588bd924b74b0321b08ae7394fe00e6bda2c5`）已 `install -r` 到 `emulator-5554` 与 `127.0.0.1:16384`。
- 模拟器（实际渲染屏 display 15）实测：
  - 迷你条播放键：`gdigrab` 60fps 抽帧（动画缩放 1.0）确认 播放 → 缓冲转圈 → play→pause `MochiMorphIcon` 变形 → 暂停竖条，字形尺寸全程不放大/弹回。
  - 播放页静音键：点按后 `volume-1` → `volume-x`、音量条归零；再点恢复 `volume-1` 与原音量。
  - 播放队列：模式按钮从「顺序播放(`list-music`)」切到「列表循环(`repeat`)」图标正常显示，再循环 3 次恢复「顺序播放」。
  - 播放/暂停已暂停、动画缩放已恢复 0.5。
- 未实测：评论展开 chevron、详情收藏/关注 morph（真账号保护：不点收藏/关注写入，仅代码与编译验证）；真机/低端机帧率。
