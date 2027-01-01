# 2027-01-01 UI 细节修复与收藏即时反馈

范围：主页/详情等 `CtPageShell` 页面、搜索历史、播放页、收藏/歌单收藏链路。未改协议/签名/凭证。

## 修改

- **顶栏点击穿透**：`CtPageScaffolds.kt` 在 `MochiTitleBar` 下、列表上增加与状态栏+50dp 顶栏等高的透明触摸屏蔽层（`PointerEventPass.Main` 消费事件），防止标题栏空白区点击/拖动落到下方滚过的卡片；顶栏自身按钮在其之上仍可点击。
- **回到顶部**：`CtScrollToTop.kt` 改为 40dp 静态磨砂玻璃圆盘（`liquidGlassSurface`，与 Dock 同一材质族；44dp 触摸区）+ `arrow-up-to-line` 图标 + 按压缩放；位置统一为右边距 16dp、底栏上方 12dp（`ScrollToTopEndInset`/`ScrollToTopChromeGap`，主页/详情/搜索/我的共用）。
- **最近搜索**：`SearchScreen.kt` 按钮文案「清除」→「全部清除」，行为不变。
- **音量条**：`PlayerPanels.kt` `CtCapsuleSlider` 增加可选 `activeColor`/`inactiveColor`；播放页音量条改为白色 96% / 22%（与进度轨一致）。
- **播放页按钮统一**：`PlayerScreenNext.kt` `MeloXCircleActionButton`（红心/Aa）由 Glass 材质改为与 `SongMenuButton`「⋯」相同的 Tonal + 13% 白底圆形；收藏同步中不再把红心压暗到 42%。
- **单曲红心即时反馈**：`AppleViewModel.toggleFavorite` 已登录时先乐观更新红心并落盘（`favoritePendingIds` 单飞），后台用缓存的「我喜欢」歌单 id（`resolveLikedListId`，`syncAccountLibrary`/`refreshAccountCollections` 会刷新缓存，登录/登出/过期清空）只发一次写请求；失败回滚本地状态并提示。批量收藏同样先应用再逐首写入，仅回滚未确认曲目。
- **歌单收藏**：
  - 远端歌单：新增 `AppleUiState.collectPendingGids` 单飞；提交后立即短退避轮询收藏列表（去掉固定 1.2s 等待与全量 `syncAccountLibrary`），确认后更新 `personal.collected`；详情页按钮期间显示「收藏中…」+ 加载指示。
  - 每日推荐：`DetailHero` 显示「收藏中…/取消中…」+ 加载指示，不再隐藏按钮；云歌单创建轮询 300ms 起步/600ms 间隔；`addDailyTracks` 以 4 路并发执行单曲写请求（仍为逐首真实确认，失败曲目保留待重试，镜像顺序按原歌单）。

## 验证

- `gradle testDebugUnitTest`：通过（app + core:data 共 51 套件 283 项，0 失败）。
- `gradle assembleDebug` 成功，产物复制到 `dist/wuku-debug.apk`（SHA-256 `27cb2c89cafcdbfa54710ce2aa4015c8bfdea1335c5ac787acf76bc76a0203fb`）并安装到两个在线 MuMu 实例。
- MuMu（display 9）实测：主页滚动后点标题栏空白区不触发下方卡片；回到顶部新样式可点击并滚回顶部；搜索页显示「全部清除」；播放页音量条白色、红心与「⋯」同底色圆形。
- 未做真实账号云写测试（遵守模拟器不收藏/不云写）；乐观回滚、并发加歌与收藏轮询仅编译/单测覆盖，待真机真实账号验证。

## 后续：播放页按钮底色统一与播放/暂停过渡

- **按钮背景色不统一（根因）**：`MochiIconDropdown` 在 `mochiStyle()` 里把半透明 `buttonColor` 合成到 `panelColor` 上变成不透明色（`opaqueButtonColor`），播放页传入的 `MeloXWhite 13%` 被合成为深灰绿色实心圆；相邻红心/Aa 走 `MochiIconButton`，保持 13% 白叠在实时 Fluid 背景上呈浅暖色，两者肉眼可见不一致。
- **修复**：`SongMenu.kt` `SongMenuButton` 检测到传入 `buttonColor` 为半透明（`0 < alpha < 1`）时，由外层 `Box` 自绘同色圆形底（`background(triggerColor, CircleShape)`），传给 `MochiIconDropdown` 的 `buttonColor` 改为 `Color.Transparent`，避免被合成；图标、菜单、按压光与 morph 仍由 Mochi 承担。不透明/默认 Tonal 的其它页面路径不变。播放页红心/Aa/`⋯` 统一使用 `MeloXStage.actionFillAlpha`（0.125）作圆底。
- **播放/暂停变换不流畅**：用户确认希望沿用 Mochi 图标页「换一个」的 magic-replace 变形（`MochiMorphIcon`）。录屏抽帧定位到真正原因：① 旧实现在缓冲时用 `if (buffering) MochiActivityIndicator else MochiMorphIcon`，播放/缓冲切换把 `MochiMorphIcon` 卸载重建，morph 状态丢失，恢复播放时直接弹出暂停字形而不是 play→pause 变形；② 1.2dp 播放态光学偏移是普通 `graphicsLayer` 即时切换，morph 开始时整层横跳；③ 点击时 `MochiIconButton` 默认按压手感（`pressScale = 1.08` + `follow = 4dp` + 0.6 阻尼回弹）让图标先放大/跟手再弹回，表现为点击暂停键「弹一下」。修复：`PlayerScreenNext.kt` `MeloXPlayPauseButton` 让 `MochiMorphIcon` 始终挂载，缓冲时用 `graphicsLayer { alpha = 0 }` 隐藏并在其上叠 `MochiActivityIndicator`；`spinnerLatched` 把缓冲转圈保持到 `isPlaying` 真正变为 true（或出错）才收起，避免 Ready→Playing 两次回调之间闪出播放三角；播放态偏移改用与 morph 同弹簧的 `animateFloatAsState`（`MochiMorphIconDefaults.Spring`）平滑过渡；`MochiIconButton` 传 `behavior = MochiButtonDefaults.behavior(pressScale = 1f, follow = 0.dp)`，去掉按压放大/跟手回弹，仅保留按压高光与触感。最终恢复为 MochiMorphIcon（与图标页「换一个」同一效果）。
- **验证**：`gradle testDebugUnitTest assembleDebug` 通过；`dist/wuku-debug.apk`（SHA-256 `86484cf11ac8146d27d128f4a73f92febfe7418e88b5a90c4d15b80ef2a4441b`）已 `install -r` 到 `emulator-5554` 与 `127.0.0.1:16384`。模拟器实拍：红心圆内部像素 `120,118,101`、「⋯」圆内部 `121,117,101`（背景 `100,97,79`，均等于 12.5% 白叠加），二者已统一；「⋯」菜单展开正常。宿主 `gdigrab` 录屏抽帧（系统动画缩放 1.0）：点击播放 → 缓冲转圈 → 到 `isPlaying` 后直接做 play→pause `MochiMorphIcon` 变形（约 15 帧弹簧过渡）→ 暂停字形成型，无卸载重建/空白帧；点击暂停 → pause→play 变形，抽帧确认暂停竖条尺寸全程不变（无按压放大/弹回）后平滑变形为播放三角，终态正确。测试后已恢复动画缩放 0.5 并暂停播放。未做真机/低端机帧率验证。
