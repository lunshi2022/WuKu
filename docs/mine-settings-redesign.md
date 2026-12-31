# 「我的」与「设置」重设计记录

> 当前设计：**2026-12-22 推翻重做**（仍为 2.7.0 debug，在 v272 播放页精修之上）。只改「我的」页与设置页及其共享组件/ViewModel 状态；主页（`ListenNowScreen` + `FluidBackdrop` + 原排版）、液态底栏/迷你播放器、播放页、资料库、协议/端点/鉴权/持久化结构均未动。
> 模拟器截图与 UI dump 留在 `tmp/ui/mypage_v2/`（真实登录态，不写昵称/头像地址/歌单内容/凭证），**不复制进 docs，不作为交付素材**。2026-12-19 的上一版设计已被本轮推翻，仅作历史附录保留。

## 1. 2026-12-22 重做：信息架构

上一版（12-19）的问题：把「账号与权益」留在底部弹层、设置仍是一张混排长 sheet（外观/音质/开关/说明书叠在一起）、「我的」仍是单一滚动长页，官方数据与本机档案从上到下堆在同一列，个人页与账号弹层仍是两层入口。

本轮参考同行产品的通用结构（见 §3），整体推翻为：

### 1.1 「我的」= 固定顶栏 + 单列滚动（身份卡随内容滚走）+ 吸顶分段 Tab

`PersonalCenterOverlay`（整页覆盖层，自绘不透明 `washTop/washMid/washBottom` 渐变底；`openCollection != null` 时仍走 `CollectedPlaylistView`）：

- **`MeTopBar`**：返回（`vm::closePersonalCenter`）、眉题「账号与声音档案」+ 大标题「我的」、齿轮 → `vm::openSettings`。**2026-12-22 按用户反馈移除右上刷新按钮**：打开「我的」已由 `openPersonalCenter` 自动触发官方资料/云歌单刷新，出错时官方页有 `OfficialErrorCard` 重试、收藏歌单/排行子页有下拉刷新，顶栏手动刷新属重复入口。
- **`MeHeroCard`**：
  - 已登录：70dp 带环头像 + 昵称（空则「酷狗用户」）+ 黄色 VIP 徽章（官方 labels）+「权益已核验」/「未核验到有效会员」/「权益待核验」；分隔线下是「账号与权益」行，副标题由 `accountEntitlementStatus(account)` 给出（有效会员 / 权益待核验 / 核验暂不可用 / 未核验到有效会员），整卡可点 → `vm::openAccountDetail`（打开二级 `AccountSheet`）。
  - 未登录：**2026-12-22 再按用户反馈改为紧凑可点卡片**——56dp 人形图标圆 +「未登录酷狗账号」+「点击扫码登录，同步官方每日推荐、会员权益与云歌单」+ 右侧 chevron，整卡可点 → `vm::openQrLogin`；不再放大按钮，唯一主按钮只留在 `OfficialLoginGate`。
  - **登录过期（`personal.sessionExpired`）**：不再展示缓存的头像/昵称/「已连接」，改用警示图标 +「酷狗登录已过期」+「登录状态已失效，点击重新扫码登录」+ chevron（同样整卡可点）；`OfficialLoginGate(expired = true)` 标题「重新登录后查看官方听歌数据」、按钮「重新扫码登录」——全页唯一主按钮，消除「两个重新扫码」。数据层首次遇到 `SESSION_EXPIRED`/`UNAUTHENTICATED`/HTTP 401（如账号接口返回 20017/20018 且 token 续期失败）时，`AppleViewModel.expireAccountSession()` 清空账号与官方缓存、登出后端并清除 vault 会话、按游客重载日推，只保留 `sessionExpired = true` 作为一次性提示；重新扫码确认或退出登录后复位。
- **`SegmentedPillTabs`**：`MeTab.OFFICIAL("官方账号")` / `MeTab.LOCAL("本机档案")`。**2026-12-22 再按用户反馈撤掉 `HorizontalPager` 与「固定身份头」**：原结构上滑时 hero + tabs 约占半屏固定不动，内容区偏小；现 `PersonalCenterMain` 为单个 `LazyColumn`（`rememberLazyListState`），仅 `MeTopBar` 固定，`MeHeroCard` 作为首项随内容滚走，`stickyHeader` 承载 `SegmentedPillTabs` 吸顶，`derivedStateOf { listState.firstVisibleItemIndex > 0 }` 时切为 `colors.washTop` 实底，避免内容从半透明下透出。`LogoutConfirmDialog` / `ClearLocalConfirmDialog` 提升到 `PersonalCenterMain` 层。
- **官方账号页 `OfficialTab`**：
  - 未登录：`OfficialLoginGate`（说明 + 扫码登录按钮）+ 口径脚注，不展示任何官方数据。
  - 已登录：加载中 `AppleLoadingState`；`OfficialGradeCard`（官方累计听歌时长 `dSec`、LV 徽章、成长值/下一级、进度条、服务器时间、无等级时的错误卡）；`OfficialCountsRow`（本周/累计官方次数小卡 `OfficialStatCard`）；`OfficialTopSongsCard`（官方常听歌曲，带红心状态，可点播，错误/空态覆盖）；`OfficialTopArtistsCard`（本地聚合官方常听歌手 `officialArtists`）；排行错误走 `OfficialErrorCard` 重试；口径脚注；**底部 `LogoutRow`** → `LogoutConfirmDialog` → `vm.logout()`。
- **本机档案页 `LocalTab`**：
  - 无记录：`LocalEmptyCard`（说明真实出声才计数）；有别走：`LocalSummaryCard`（累计时长 + `LocalUsageBar` + `LocalMiniStat` 小格：次数/歌曲数/歌手数等）+ `LocalTopSongsCard` + `LocalTopArtistsCard`（`ArtistRankMark` 排名徽记）+ `ClearLocalRow` → `ClearLocalConfirmDialog` → `vm.clearLocalListeningArchive()`。
  - 底部仅 `MeFootnote` 说明本机档案只统计本设备真实出声片段，与官方统计独立。**2026-12-22 按用户再次反馈删除 `MeMusicEntry`「我的音乐」入口**：该行只是关闭「我的」并切回 `AppleTab.LIBRARY`（即打开「我的」的上一页），返回箭头与底栏已承担；与 2026-12-20 16:24 的删除结论一致，本轮合并曾将其重新带回，现再次物理删除。
  - 未登录也能看本机档案（不设登录门）。
  - **本机常听歌曲封面（2026-12-22 按用户反馈修复）**：并非加载失败，而是本机档案 SQLite 从未保存封面地址，`LocalSongStat.coverUrl` 恒为空，`LocalTopSongsCard` 一直渲染渐变+音符占位。现 `ListeningArchive` DB 升到 version 2（`plays.cover_url`，`onUpgrade` 内 `ALTER TABLE`，旧库不丢数据）：`LocalPlayRecord.coverUrl` / `ListeningPlaybackTracker.Active.coverUrl` 落库，`PlaybackService.buildMediaItem` 写入公开封面到 `EXTRA_COVER_URL`（仅在 `http(s)` 时）；`LocalListeningAggregator.summarize` 取该曲首个公开封面，新增 `attachCovers(summary, covers)` 用 `AppleStore.loadLibrary()` 的最近播放/收藏/云歌单公开封面按大写 hash 仅补空缺、不覆盖已有；`AppleViewModel.refreshLocalArchive()` 先 `summarize` 再 `attachCovers`。旧记录无封面且不在本地资料库时仍显示占位，不伪造。

### 1.2 「设置」= 整页 + 顶部分段 Tab + 分页容器

`SettingsOverlay`（新文件 `SettingsScreen.kt`，整页覆盖层、同款不透明 wash 渐变底）：

- **`SettingsTopBar`**：返回（`vm::closeSettings`）、眉题「偏好设置」+ 大标题「设置」、右侧版本胶囊 `v${BuildConfig.VERSION_NAME}`（`BuildConfig.VERSION_NAME`，不硬编码）。
- **`SegmentedPillTabs`**（`AppleComponents.kt` 新增的共享组件：46dp 胶囊、选中项动画药丸、`selectable(role = Role.Tab)`；动效随 `LocalSystemAnimationScale` 开/关）承载 5 个 `SettingsCategory`：**播放 / 外观 / 歌词 / 账号 / 关于**。
- **`HorizontalPager`（`key = { tabs[it].name }`）**，每页是 `SettingsPageContainer`（`navigationBarsPadding` + `verticalScroll`）。`initialPage = state.settingsTab`，`snapshotFlow { pagerState.settledPage }` 回写 `vm.selectSettingsTab(it)`，使「从设置打开歌词外观 → 完成」后回到原分类而不是跳回第一页。
- 各页：
  - **播放** `PlaybackSettingsPage`：`SettingsCard` 内三行 `QualityOptionRow`（标准 128 kbps / 高品质 320 kbps / 无损 FLAC，`Role.RadioButton`、选中高亮+`CheckCircle`）→ `vm.setQuality`；提示「改档后重新播放当前歌曲生效 · 无损需账号具备对应权益…」；`SettingsInfoCard`「真实档位」说明不会把试听/降档伪装成高音质。点击后仍由既有逻辑弹 toast「播放音质已设为「…」」并持久化。
  - **外观** `AppearanceSettingsPage`：三张 `AppearanceModeCard`（浅色暖色 wash 预览 / 深色 wash 预览 / 跟随系统半浅半深预览；`AppleAppearance.FLUID/DUSK/SYSTEM`，显示名仍为浅色/深色/跟随系统）→ `vm.setAppearance`；「氛围与玻璃」卡片：动态氛围开关（`vm.setLiveMotion`；`LocalSystemAnimationScale <= 0f` 时副标题提示系统已移除动画、偏好保留）、液态玻璃开关（`GlassPolicy.realtimeBlurEnabled(enabled = true, sdkInt = Build.VERSION.SDK_INT)` 为 false 时禁用并显示「当前系统以静态半透明呈现」，否则 `vm.setGlassBlur`）；底部提示动效遵守系统移除动画。
  - **歌词** `LyricsSettingsPage`：「播放页歌词」卡片——Aa 图标块、「歌词外观」、说明「字号、字重与对齐只影响排版，不改动时间轴」、三个 `LyricSummaryChip`（字号/字重/对齐 当前值）、主按钮「打开歌词外观」→ `vm::openLyricAppearanceFromSettings`；提示「可在播放页直接用 Aa 实时预览逐字歌词；从设置打开会暂时关闭设置页，完成后再返回」。
  - **账号** `AccountSettingsPage`：「酷狗账号」卡片——已登录显示头像+昵称+VIP 徽章+`accountEntitlementStatus`+chevron，整行点击 `vm.closeSettings(); vm.openAccountDetail()`（打开二级 `AccountSheet` 账号与权益）；未登录显示「未登录酷狗账号」+ 扫码登录按钮；「同步」卡片——播放历史云同步 `SettingsToggleRow`（`vm::setCloudSync`，副标题区分开/关）；底部口径提示云同步与无酷本机档案相互独立。
  - **关于** `AboutSettingsPage`：渐变 App 卡（「澄」字标 + 无酷 + 版本 + 非官方酷狗音乐客户端）；「数据来源与凭证」卡（端内直连 / 本机凭证 AES / 真实呈现三段 `AboutInfoRow`）；「产品说明」卡；MIT / Media3 / Compose / Backdrop 许可脚注。

### 1.3 二级 `AccountSheet`（账号与权益）

`Overlays.kt` 中既有 `AccountSheet` 保留为唯一二级权益弹层：头卡、酷狗账号/会员权益/今日推荐数量（实际展示官方返回，如真实账号为 60 首 · 基础 30 + 加赠 30，只有官方核验有效会员才请求加赠）、说明、次级描边按钮「重新扫码验证账号」（`SecondaryPillButton`）；未登录态给主按钮「使用酷狗 App 扫码登录」。退出登录**不在**此弹层，只在「我的 → 官方账号」页底部的 `LogoutRow`（警示色 + 二次确认）。

### 1.4 歌词外观面板往返

- 播放页 `Aa` → `vm.openLyricAppearance()`（`lyricSheetReturnToSettings = false`）：面板关闭后仅回播放页。
- 设置 → 歌词 → 「打开歌词外观」→ `vm.openLyricAppearanceFromSettings()`：置 `settingsOpen = false, lyricSheetOpen = true, lyricSheetReturnToSettings = true`。
- `LyricAppearanceOverlay` 的「完成」/背景/系统返回都走 `vm.closeLyricAppearance()`：若 `lyricSheetOpen && lyricSheetReturnToSettings` 则置 `settingsOpen = true` 并清标志，否则仅关闭。`SettingsOverlay` 以 `state.settingsTab` 作为 `initialPage`，所以返回后仍停在「歌词」页（已实测，见 §4）。

## 2. 改动落点

| 文件 | 改动 |
| --- | --- |
| `app/.../apple/PersonalCenter.kt` | 重写（约 1245 行）：`PersonalCenterOverlay`（覆盖层 wash 渐变底 / `CollectedPlaylistView`）、`MeTab`、`MeTopBar`、`MeHeroCard`、`accountEntitlementStatus`（internal，供设置页账号卡复用）、`OfficialLoginGate`、`OfficialTab` 及其 `OfficialGradeCard`/`OfficialCountsRow`/`OfficialStatCard`/`OfficialTopSongsCard`/`OfficialTopArtistsCard`/`OfficialErrorCard`/`officialArtists`/`OfficialSongLine`、`LocalTab` 及其 `LocalEmptyCard`/`LocalSummaryCard`/`LocalMiniStat`/`LocalTopSongsCard`/`LocalTopArtistsCard`/`ArtistRankMark`/`LocalUsageBar`/`ClearLocalRow`、`MeMusicEntry`、`LogoutRow`、`MeFootnote`、`LogoutConfirmDialog`、`ClearLocalConfirmDialog`、`PersonalTopBar`、`CollectedPlaylistView`、`MeCard`/`ActionPill` 与格式化函数。删去上一版的单一滚动主页面 `PersonalCenterMain` 旧实现与旧头卡/状态条组件。 |
| `app/.../apple/SettingsScreen.kt`（新文件，约 687 行） | `SettingsOverlay`、`SettingsCategory` 5 分类、`SettingsTopBar`、`SettingsPageContainer`、五个分类页与 `QualityOptionRow`/`AppearanceModeCard`/`LyricSummaryChip`/`SettingsToggleRow`/`AboutInfoRow` 等页内组件。 |
| `app/.../apple/AppleComponents.kt` | 新增共享 `SegmentedPillTabs`（胶囊分段 Tab，含选中药丸动画与系统动效开关门控），「我的」与「设置」共用。 |
| `app/.../apple/Overlays.kt` | 删除旧的 sheet 版设置（`SettingsSheet`/`SettingsMainContent`/`SettingsAboutContent`/`SettingsLabel`/`SettingsDivider`/`qualityHint`/旧 `SettingToggleRow`）；`AppleOverlays` 改为 `if (state.settingsOpen) SettingsOverlay(state, vm)`；`SecondaryPillButton`/`AccentPillButton` 改为 `internal` 供 `PersonalCenter.kt`/`SettingsScreen.kt` 复用；`AccountSheet`、`LyricAppearanceOverlay` 保留。 |
| `app/.../apple/AppleViewModel.kt` | 新增/调整：`openSettings()`（`settingsOpen = true, accountSheetOpen = false, settingsTab = 0`）、`closeSettings()`、`selectSettingsTab(index)`、`openLyricAppearance()`（置 `lyricSheetReturnToSettings = false`）、`openLyricAppearanceFromSettings()`（关设置页、开面板、置返回标志）、`closeLyricAppearance()`（按返回标志恢复 `settingsOpen` 并清标志）。既有的 `setQuality`/`setAppearance`/`setLiveMotion`/`setGlassBlur`/`setCloudSync`/`clearLocalListeningArchive`/`logout`/`openAccountDetail`/`openPersonalCenter` 等语义未改。 |
| `core/data/.../apple/AppleModels.kt` | `AppleUiState` 在 `settingsOpen` 旁新增 `settingsTab: Int = 0`（设置分类持久于状态，歌词面板往返后回到原分类）与 `lyricSheetReturnToSettings: Boolean = false`（面板是否由设置打开）。其余模型未动。 |

未改：`AppleRoot.kt`（既有的 `BackHandler` 顺序已满足：`settingsOpen` → `closeSettings`、`accountSheetOpen` → `closeAccount`、`lyricSheetOpen` → `closeLyricAppearance`，个人层返回在设置/账号弹层打开时不触发）、`LibraryScreen.kt`（12-19 的账号条→「我的」、收藏歌单分段保留）、协议/端点/鉴权/缓存/播放链路/持久化结构。

## 3. 参考项目取向（只做结构借鉴）

只静态阅读本地快照 `tmp/research/refs/`（或此前调研记录），未构建、未复制/运行其源码、素材、字体与图标；新代码均为 Kotlin 独立实现（MIT）。

- **Samoyed-Music**（Apache-2.0 原创代码）`feature/profile/ProfileScreen.kt`：固定顶部 + 身份 hero 卡 + 分段 Tab + Pager 的个人页骨架；`feature/settings/SettingsScreen.kt`：设置按类别分页、顶部类别 Tab。本轮采用其**「hero + 分段页」个人页结构**与**「顶部分类 Tab + 分页」设置结构**。**2026-12-22 二次复核**：Samoyed `feature/library/LibraryScreen.kt` + `MyLoggedOutContent.kt` 的「我的」实为单个 `LazyColumn`，身份头随列表滚走，未登录/重授权时用紧凑可点身份行 + chevron（不给大按钮），播放列表门禁卡内才是唯一登录按钮；`feature/profile/ProfileScreen.kt` 未登录/需重授权时直接隐藏头部与 Tab，只留居中 `AccountCapabilityGate`。MeloX-Android `ProviderAccountHomeScreen.kt` 为固定顶栏 + 可滚动 hero；QsMusic `LibraryScreens.kt` 同为单列 `LazyColumn`。据此把无酷「我的」从 Pager 改为**单 `LazyColumn` + hero 滚走 + 吸顶分段 Tab**，并把未登录/过期 hero 改为紧凑可点行，主按钮只留 `OfficialLoginGate`。
- **时音 shiyin-music**（无整体许可，仅观察交互结构）设置目录与二级页拆分思路；未复制代码/文案。
- **VibeMusic**（无根 LICENSE，仅参考此前调研中的设置分组/卡片形式）：设置按组卡片呈现。
- 未引入任何参考项目的配色、组件、文案或素材；视觉全部沿用无酷自己的 `AppleColors`/`AppleType`/`LocalAppleColors`/wash 渐变/圆角表面/黄色 VIP 徽章/强调色药丸按钮。

## 4. 最终包与模拟器实测（emulator-5554，1440×3200，debug）

构建：`gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`；JVM 报告 42 项 `tests=42 failures=0 skipped=0`（`GlassPolicyTest` 2、`MotionPolicyTest` 3、`PlaybackRestoreRulesTest` 4、`PlayerDismissRulesTest` 5、`PlayerGlassContinuityTest` 5、`PlayerSecondBatchRulesTest` 7、`ListeningArchiveLogicTest` 4、`KugouLyricsTest` 9、`LiquidGlassPolicyTest` 3）；本轮无新增/修改测试，也**没有为本轮 Compose UI 新增单元测试**；编译无 `e:` 错误，`PersonalCenter.kt` 仅余库自带的 `Icons.Rounded.*` 弃用告警。

最终 `dist/wuku-debug.apk`：**78,742,728 bytes**，SHA-256 `1d826fc8c1b290f4df197ccd9792e863565e8c1d12fafda7f98c404a3177ee0b`（替换此前 v272 的 78,100,484 / `c63a9a68…`）。已 `adb -s emulator-5554 install -r -d` 到模拟器。

实测环境注意：

- 同一模拟器上有并行会话反复覆盖安装其自有构建（位数 79,969,867 / 76,388,055）。本轮所有最终验证都以「模拟器上 `com.cleartune.music` 已安装 base.apk = 78,742,728 bytes」为前后夹逼确认；被覆盖后重新 `install -r -d dist/wuku-debug.apk`、`am force-stop`、`am start -W` 重来。
- 截图工具在该模拟器上常滞后一拍；最终交互断言改用 `uiautomator dump` 的节点文本，结果确定。截图只作版面参考。

已验证（真实登录态，未记录昵称/头像地址/歌单内容/token/cookie/签名 URL/二维码 key）：

- 主页冷启 `v_home.png`：仍为原暖色动态主页 + 液态底栏/迷你播放器，未改。
- 「我的」新布局：`v_mine.png`、`mine_official.png`、`mine_official_bottom.png`（官方账号 Tab：等级卡、官方次数、官方常听歌曲/歌手、口径脚注、底部退出登录）、`mine_local.png`、`mine_local_bottom.png`（本机档案 Tab：累计时长/小格/常听歌曲/歌手、清空本机记录、「我的音乐」入口、口径脚注）、`local_clear_dialog.png`（清空确认框）。
- 返回栈（dump 断言）：我的 → 齿轮 → 设置（默认停「播放」、标准已选）；设置返回箭头 → 我的；我的头卡（账号与权益行）→ `AccountSheet`（「账号与权益 | 酷狗账号 已连接 | 会员权益 VIP | 今日推荐 60 首 · 基础 30 + 加赠 30 …」）；系统返回 → 我的；我的返回箭头 → 主页。
- 设置五个分类页：播放（`q1_settings.png`/`v_settings_playback.png`：三档音质行、提示、真实档位卡）；外观（`v_settings_appearance.png` 深色；切「浅色」→ 浅色 wash 生效、`r1_appearance_dark.png`；切回「深色」→ 深色恢复，`r2/r3`，最终状态回到原「深色」）；歌词（`q2_lyrics_tab.png`：Aa 卡、三枚当前值 chip、打开歌词外观按钮、提示）；账号（dump 验证账号卡与云同步行渲染）；关于（`v_settings_about.png`：App 卡、数据来源与凭证三段、产品说明、许可脚注）。
- 音质选择：点「高品质」→ toast「播放音质已设为「高品质」」，单选行切换；随后点回「标准」，重启后 dump 确认仍为「标准」（已还原测试前的状态）。
- 歌词外观往返：设置 → 歌词 →「打开歌词外观」→ 面板（`Aa | 歌词外观 | 实时预览 · 仅调整排版，不改时间轴 | 字号 小/标准/大 | 字重 常规/加粗 | 对齐 居中/左对齐 | 恢复默认 | 完成`）→「完成」→ 回到设置且仍在「歌词」页（dump：「偏好设置 | 设置 | v2.7.0 | … | 播放页歌词 | Aa | 歌词外观 | 字号 标准 | 字重 加粗 | 对齐 居中 | 打开歌词外观 …」）——验证了 `lyricSheetReturnToSettings` 与 `settingsTab` 两处修正。
- 日志：`logcat -d -s AndroidRuntime:E` 为空；crash buffer 末尾 12:59:56 有一条本机原生 `DEBUG` backtrace（`__libc_init`/`exit` 的 native 调试转储，非 Kotlin `AndroidRuntime`、来源进程不明），未进一步追查。

### 4.1 2026-12-22 追加修复（按用户三轮反馈）

- 删除「我的音乐」入口（§1.1 `LocalTab`）；移除顶栏刷新按钮（§1.1 `MeTopBar`）；过期态清缓存身份并显示过期 UI（§1.1 `MeHeroCard` / `AppleViewModel.expireAccountSession()`）。
- 第三轮：未登录/过期 hero 改为紧凑可点行 + 唯一主按钮留在 `OfficialLoginGate`；「我的」改单 `LazyColumn` + 吸顶 Tab；本机档案 DB v2 持久化封面 + `attachCovers` 回填。
- 构建：`gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`（`ListeningArchiveLogicTest` 新增 2 项：封面首值/非 http 忽略、`attachCovers` 仅补缺不覆盖）；APK **80,596,102 bytes**，SHA-256 `e01783cbf3c8af49f64503b69b7cb0cd75aac3461e4ef2c6251470bf75514d47`，已安装到 emulator-5554。
- 模拟器实测（当前为未登录态，display 13）：官方 Tab 仅一个主按钮（`s23`）；本机档案 6 首常听歌曲全部显示真实专辑封面（`s24`）；上滑后 hero 滚走、Tab 吸顶且 `washTop` 实底、内容从下方滚动经过（`s25`）；切回官方 Tab 正常、无崩溃（`s26`，`logcat -d -s AndroidRuntime:E` 为空）。已登录态 hero 与过期态重授权流程本轮未重新真机/模拟器复验（代码路径结构相同）。

未验证 / 边界：

- **未主动退出登录**：`LogoutConfirmDialog` 仅验证弹出与取消；未验证 `vm.logout()` 后的未登录版「我的」/设置账号页/官方登录门（登录门与未登录头卡仅代码审阅）。
- 未切换「播放历史云同步」「动态氛围」「液态玻璃」开关（只验证渲染与当前值）；未验证系统关闭动画（`LocalSystemAnimationScale <= 0f`）下的快照回退、静态玻璃回退、深色/浅色之外的系统主题跟随。
- 未从设置内点击「账号」页账号行跳 `AccountSheet` 的单独回归（同一 `AccountSheet` 已由「我的」头卡进入验证）；未验证歌词外观面板的背景/返回键关闭路径（只验「完成」）。
- 未测横屏/平板/折叠屏、实体机、低端性能/耗电，也未做真实播放/取流回归（本轮未改播放链路）。
- 并行会话可能随时覆盖模拟器上的安装包；最终交付以 `dist/wuku-debug.apk` 文件为准。

## 5. 后续可选

- 为未登录态、云同步/氛围/玻璃开关持久化与歌词面板各关闭路径补充 Compose/状态层测试；实体机复核玻璃毛玻璃与分页滑动性能。
- 若需在「我的」两个分段内再加分组折叠/锚点、或在设置增加分类搜索，按新交互单独设计，不影响当前功能。

---

## 附录：2026-12-19 上一版（已被 2026-12-22 推翻）

上一版把「我的」做成单列滚动长页（旧头卡 → 账号状态条 → 官方/本机档案 → 我的音乐 → 字号/退出），设置是底部 `SettingsSheet`（四组：播放/外观/账号与同步/关于，关于为 sheet 内二级页），`openAccount()` 转发到 `openPersonalCenter()`，资料库页新增「我创建的 / 我收藏的」分段与 `CollectedPlaylistView`。该版当时随 v272（78,100,484 bytes / `c63a9a68d6edd9a10ecc92462898793f2d0f77102f8b7bbb94402cd95757766a`）交付并在模拟器实测；其「我的」长页与 sheet 设置在本轮被整页分段式设计与整页分类设置取代。资料库的收藏分段与 `AccountSheet` 二级权益弹层保留沿用。旧截图在 `tmp/ui/mypage/`（scratch，不入文档）。
