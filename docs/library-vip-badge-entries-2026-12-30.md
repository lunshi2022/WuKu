# 资料库入口与 VIP 徽标改版（2026-12-30）

## 改动

- **VIP 徽标**：`CtVipStatusChip` 改为自绘三尖珠宝皇冠 + 金色竖向渐变胶囊（上浅/中金/下深，0.6dp 顶部高光描边），保留官方 `labels` 文本（缺省 VIP）。资料库账号条 `AccountStrip` 用 `MochiListRow.titleTrailing` 把徽标放在昵称后（不再占行尾 status 位），副标题仍为真实会员有效期；「我的」页头像卡徽标同步换新样式。
- **我的歌单入口**：资料库主页面原段落标题 + 分段 + 列表撤下，改为与「喜爱的歌曲 / 最近播放」同款 `MochiListSection` 入口行：`list-music` 图标 +「我的歌单」+ 行尾真实总数（已登录为创建+收藏总数，未登录为歌单数）+ chevron。点按进入独立子页 `LibrarySubPage.PLAYLISTS`：`CtCompactPageScaffold` 标题「我的歌单」、副标题「我创建 N 张 · 我收藏 M 张」、返回按钮、右上「+」新建歌单；内容保留原有「我创建的 / 我收藏的」分段、列表、骨架/空态/错误态，真实数据与分页逻辑不变。
- **收藏的专辑入口**：仅已登录显示，`disc-3` 图标 +「收藏的专辑」+ 行尾真实张数 + chevron。点按进入 `LibrarySubPage.COLLECTED_ALBUMS` 子页：标题「收藏的专辑」、副标题「N 张」、返回按钮，列表/骨架/空态/错误态沿用原有真实 `collectedAlbums`。
- **导航**：`AppleUiState.librarySubPage` 瞬态字段；`AppleViewModel.openLibraryPlaylists/openLibraryAlbums/closeLibrarySubPage`；`AppleRoot` 在 `detailRoute` 与四栏之间渲染子页、注册返回键、子页期间隐藏 Dock 并禁止折叠；`LiquidChrome.showDock` 同步排除子页；退出登录清空、会话过期关闭收藏专辑页。从子页进入歌单/专辑详情后返回回到对应子页。

## 追加：合并卡片、官方排序、回到顶部（同日第二轮）

- **合为一个卡片**：资料库主页面单张 `MochiListSection` 卡内依次为「喜爱的歌曲 / 最近播放 / 我的歌单 / 收藏的专辑」，不再分成两张卡。
- **官方顺序核实**：`EmbeddedAccount.accountPlaylists` 按页拉取 `/v7/get_all_list` 原始 `info` 顺序追加去重，`normaliseAccountPlaylist` 未重排；ViewModel 对 `owned`（我创建的）、`isCollectedPlaylist`（我收藏的歌单）、`isCollectedAlbum`（收藏的专辑）只做过滤，顺序与酷狗账号接口返回一致，没有按名称/时间/数量本地重排。唯一例外：仅在无酷本机创建、尚未同步到酷狗账号的歌单追加在「我创建的」末尾（非官方数据）。
- **回到顶部**：新增 `CtScrollToTop.kt`（`shouldShowScrollToTop` / `ScrollToTopOverlay`，`arrow-up` Mochi 图标，44dp 强调色圆钮，淡入缩放），阈值=首个可见项索引 ≥3 或首项内滚动偏移 ≥1200px；点按 `animateScrollToItem(0)`。接入 `CtPageScaffolds` 的 `CtPageShell`，覆盖主页、榜单、资料库主页面、我的歌单/收藏的专辑子页、各类详情页（歌单/榜单/艺人/专辑/喜爱/最近）、官方累计听歌榜；另接入搜索发现/结果列表与「我的」页面。按钮悬浮在右下角，避让 Dock/迷你条（`LocalGlassBottomInset`）与导航栏。

## 验证（仅模拟器，真实账号登录态（昵称已隐去），只读浏览）

- `gradle testDebugUnitTest assembleDebug --console=plain`：BUILD SUCCESSFUL；47 套件 256 项全过，0 失败 0 错误（新增 `CtScrollToTopTest` 3 项）。
- 产物：`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `6737014263a239b1552ce593f39f872e46f7163edd65ee08ba4c6285f88d3daf`；`adb -s emulator-5554 install -r` Success；`am start -W` ok，TotalTime 1693ms。
- 第二轮实拍（logical display 4）：资料库主页面四行合为一张卡；我的歌单子页下滑后右下出现回到顶部圆钮，点按回到列表顶部且按钮消失；歌单详情页下滑同样出现按钮；「我的」页布局正常；logcat 无 FATAL EXCEPTION。
- 实拍（logical display 3，`screencap -a` 抓取）：资料库页显示昵称后新皇冠 VIP 徽标、「我的歌单 <n> >」「收藏的专辑 19 >」与喜爱/最近同款卡片；点击我的歌单进入子页（标题「我的歌单」、副标题「我创建 40 张 · 我收藏 118 张」、分段与真实歌单列表、右上 +）；返回后点收藏的专辑进入子页（「19 张」与真实专辑列表）；点首张专辑进入专辑详情，返回键回到收藏专辑子页，再返回回到资料库主页面；全程 logcat 无 FATAL EXCEPTION，未点任何收藏/云写/退出登录。
- **未验证**：未登录游客态入口/空态实拍、会话过期回退、窄屏/深色/平板、TalkBack、真机。
