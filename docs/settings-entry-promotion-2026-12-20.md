# 设置入口调研与收敛记录（2026-12-20）

> 版本仍为 2.7.0 debug（UI 统一 WIP，非发布）。本轮只调整设置入口与资料库一处说明文案；不改设置页内容、分组、持久化、协议或播放链路。
> 证据边界：官方 Apple Music 7.0.3 为本地已解包 APK 的静态源码/资源阅读；其他项目为 `tmp/research/refs/`、`.research/references/` 本地快照静态阅读，均未构建、未运行、未复制代码/素材/图标/字体。工作区没有酷狗官方客户端解包，因此“官方”只指 Apple Music Android，不把对酷狗官方 App 的记忆写成事实。

## 1. 问题：设置被放进了账号路径的最深处

改动前普通用户的唯一入口在「我的」固定头右侧齿轮：

`冷启动主页 →（1）资料库 tab →（2）账号条 →（3）「我的」右上角齿轮 → 设置主页 →（4）外观模式/默认音质/歌词外观 → 二级页`

- 到设置主页 **3 次点按**；从主页到某个二级设置页 **4 次点按**。
- 「我的」本身只有资料库账号条一个一级入口（2026-12-20 去一级页头像后的既定结构），账号/档案入口的收敛顺带把全局设置也藏进了账号路径。
- 默认音质、外观模式、动态氛围、液态玻璃、歌词外观都是**应用级偏好**，不属于账号身份或听歌档案；想改全局外观却要先进账号路径，是职责错位。
- 设置页本身已是暖调实底、固定头、分组页面，不是视觉或性能问题，纯粹是入口层级问题。

## 2. 官方与参考项目怎么放设置入口

| 来源 | 入口位置 | 事实依据（静态阅读） | 可迁移结论 |
|---|---|---|---|
| **Apple Music Android 7.0.3（官方）** | 一级页顶栏溢出菜单（`⋮`）中的独立「设置」项；与账号设置分开 | `apktool/res/menu/app_bar_main.xml`：`settings` 与 `account_settings` 是两个项，`showAsAction="never"`；smali 中 `TopNavigationEpoxyFragment`、`NewTabFragment`、`LibraryComposeContentFragment`、`SearchLandingFragment`、`RadioFragment` 等一级页 inflate `app_bar_main`；`jadx/.../common/activity/BaseActivity.java` 的 `onOptionsItemSelected` 处理 `R.id.settings` → `action_settings`（`nav_graph.xml` 的 `settings2.SettingsFragment`）。 | 官方把设置放在**一级页面顶栏动作**里直接可达；账号设置（订阅/登录）另放，不把应用设置塞进个人资料。它选溢出菜单是因为官方顶部动作多，不代表必须用 `⋮`。 |
| **Samoyed Music** | 一级「资料库/我的」顶栏右上直接齿轮 | `core/navigation/TopLevelNavigation.kt` `topLevelActionsFor(Library)` 返回 Search + Settings；手机顶栏右侧 actions Row 直接渲染 36dp 圆形齿轮，`onClick=onSettings`。 | 「我的/资料库」是它的一级目的地，所以齿轮看起来在“我的”，实际是一级页头；无酷的「我的」不是一级 tab，不能照抄这个位置前提。 |
| **时音 shiyin-music** | 资料库一级页头右上直接齿轮 | `lib/ui/pages/library_page.dart`：资料库顶栏区域 `IconButton(tooltip: '设置', icon: Icons.settings_rounded, onPressed: _openSettings)`；`_openSettings()` push `SettingsPage`。 | 同样是一级页头齿轮；长设置再沉二级。 |
| **md3Music** | 一级「我的」顶栏右上直接齿轮 | `lib/modules/user/user_center_page.dart`：`AppBar` actions 首位 `AppIconButton(icon: Icon(Icons.settings), tooltip: '设置')` push `SettingsPage`；`lib/app.dart` 有 `/user` 顶级路由，桌面 `core/layout/sidebar.dart` 另有设置入口。 | 齿轮置于“我的”可行，前提是「我的」本身在一级导航里；无酷不具备这个前提。 |
| **Sonify** | 一级页顶栏右侧 `⋮` → 设置 | `ui/pages/discovery/Discovery.kt` 顶栏 `TitleBarIcon(Icons.Filled.MoreVert, onBack = openSettings)`；`ui/pages/search/SearchPage.kt` 右上 `MoreVert` → `onOpenSettings()`；`ui/pages/library/NewLibrary.kt` `rightBarIcon` 同为 `MoreVert` → `onOpenSettings`；`Library.kt`/`NewLibrary.kt` 把 `onOpenSettings` 接到 `Settings.Main`（资料库空态另有“管理/设置”文字动作）。 | 设置从多个一级页都能直接到达；入口位置与图标在所有一级页一致。 |
| **Aura Player** | 首页顶栏直接齿轮（资料库歌曲 tab 时并入工具栏菜单）；首页侧栏也留一个小齿轮 | `ui/AuraRoot.kt`：`showSettingsAction = tab == 0 || BottomNavigationTab.HOME !in navigationTabs`，`AppPage(actions = { ToolbarAction(Settings icon) { open("settings") } })`；本地歌曲 tab 用 `SongsToolbarMenu(companion = settingsAction)`；`HomeListeningSidebar.kt` 头部也有 `onClick = onOpenSettings` 的 34dp 齿轮。 | 主要页面顶栏放显式设置动作，次入口可以复用同一目标；动作多时可收进菜单，但设置仍是一级可达。 |

**共同规律**

1. 设置应作为**一级页面动作**直接可达，不依赖“先成为账号/先进个人中心”。
2. 直接齿轮（Samoyed、时音、md3Music、Aura）更适合顶部动作少的页面；固定位置 `⋮`（Apple 官方、Sonify）适合动作拥挤的页面。
3. 账号/身份与全局设置分开：Apple 官方把 Account Settings 与 Settings 分列；其他项目把齿轮放在一级页头而不是档案内容深处。
4. 图标和语义全站一致：统一系统齿轮与「设置」名称，不把同一目标包装成多个不同名字。

## 3. 最终决定（按用户 2026-12-20 17:30 收敛）

第一版曾把设置齿轮同时加到主页/新发现/资料库/搜索，并保留「我的」内齿轮作为第二入口。用户随后明确收敛为：

> 「我的」里的齿轮保留为第二入口：**删除**。
> 在主页、新发现、资料库、搜索四个一级页头固定最右放统一设置齿轮：**只留资料库页面的**。

因此最终信息架构：

- **唯一常规设置入口**：资料库一级页头右上角的设置齿轮。
  - 使用 `CtIconAction(Icons.Rounded.Settings, contentDescription = "设置", onClick = vm::openSettings)`：48dp 命中，22dp 图标，主文字色，与普通刷新裸图标同级。
  - 这是资料库 `CtBlurredTabHost` 的 `actions`；玻璃开/关均可用。账号条、快捷入口、歌单列表与底部 Dock 均未改动。
- **主页、新发现**：页头只保留原来的刷新裸图标，删除上一轮加入的设置齿轮与相关 import；恢复为单 refresh 动作、右缘对齐。
- **搜索**：`CtTabPageHeader(title = "搜索")` 恢复无尾动作；不占搜索输入区，不增加额外 chrome。
- **「我的」**：`CtSubPageHeader` 只保留 `刷新档案`，删除设置齿轮及 `Icons.Rounded.Settings` import；「我的」只承担身份、权益、声音档案与退出。
- **保留的上下文恢复动作**：播放失败弹窗里 `打开音质设置` / `音质设置`（`PlaybackAlertDialog`、`PlayerScreenNext` 的 `onSettings`）仍进入设置页。它们是针对播放失败的纠错按钮，不是常规页面入口，不在本轮删除范围。
- **为什么不是 `⋮`**：资料库页头没有其他溢出项，直接齿轮零菜单层级，对应 Samoyed/时音的一级资料库页头做法。
- 资料库已登录 footer 同步改为“音质、外观与云同步开关可在**本页右上角**设置里调整”，避免旧文案把用户引去已删除的「我的」齿轮。

**层级变化（最终）**

| 路径 | 改动前 | 最终 |
|---|---|---|
| 冷启动主页 → 设置主页 | 3 次点按（资料库 → 账号条 → 我的齿轮） | **2 次点按**（资料库 → 本页齿轮） |
| 已在资料库 → 设置主页 | 1 次点按（我的齿轮） | **1 次点按**（本页齿轮） |
| 主页 → 默认音质/外观模式/歌词外观二级页 | 4 次点按 | **3 次点按**（资料库 → 齿轮 → 目标行） |
| 设置 → Back | 回「我的」 | 回打开它的页面（资料库常规入口即回资料库原位置；播放失败恢复入口回原播放上下文） |

## 4. 改动落点（最终状态）

| 文件 | 最终状态 |
|---|---|
| `android/.../apple/LibraryScreen.kt` | **唯一保留**：资料库 `CtBlurredTabHost` 的 `actions` 内设置齿轮；已登录 footer 改为“本页右上角”。 |
| `android/.../apple/HomeScreen.kt` | 上一轮齿轮与 `Settings` import 已删除；页头仅原刷新动作。 |
| `android/.../apple/BrowseScreen.kt` | 同上，仅刷新动作。 |
| `android/.../apple/SearchScreen.kt` | 恢复 `CtTabPageHeader(title = "搜索")`，无 actions；删除齿轮与 import。 |
| `android/.../apple/PersonalCenter.kt` | 「我的」固定头仅保留 `刷新档案`；删除设置齿轮与 import。 |
| `docs/ui-design-standard.md` | §6.1/§6.3 改为“设置齿轮只在资料库一级页头、我的无齿轮、主页/新发现/搜索不加”。 |
| `AGENTS.md` | 入口备忘改为“仅资料库头齿轮=设置”。 |

未改 `SettingsScreen.kt`、`AppleViewModel.openSettings/closeSettings`、`AppleRoot` 返回逻辑或其它功能。设置仍由 `settingsOpen` 控制为全屏实底覆盖层。

## 5. 验证

### 5.1 构建与单测

```powershell
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain --rerun-tasks --no-build-cache
```

- 本轮收敛后重跑：`BUILD SUCCESSFUL in 35s`，`150 actionable tasks: 150 executed`。
- 21 个 JUnit XML 套件：`tests=102 failures=0 errors=0 skipped=0`（app、core:data、core:designsystem）。
- 首次并行构建（上一轮）曾遇 `NoSuchFileException ...\in-progress-results-generic.bin` 测试结果文件层瞬态错误，非断言失败；随后重跑已通过，本轮收敛后再次全量通过。

### 5.2 交付包

- `dist/wuku-debug.apk`，最终大小：**79,352,508 bytes**
- SHA-256：**`7D681691FF499925AC92F8392041BAD1248AD2E98A1DBD64B3937185E7B705B4`**
- 说明：本轮 17:33 构建产物为 76,895,959 bytes（sha256 `8FC4...`）；随后并行会话在 17:33:49 更新 `CtPageHeaders.kt` 并于 17:34:40 重建，最终 dist 为上述 79,352,508 bytes 构建，包含本轮全部入口收敛。该最终构建在模拟器上安装在 17:36–17:37 完成下述复测；并行会话记录其 102 项测试同样通过。

### 5.3 模拟器实测（emulator-5554，1440×3200，最终交付包）

- 冷启后主页页头 uiautomator：`刷新每日推荐 [1218,91][1375,248]`，**`设置` 节点数 0**；刷新单动作回到右侧。
- 切到资料库：页头 `资料库 [65,104][1218,236]`、`设置 [1261,134][1333,206]`。
- 点资料库齿轮（1297,170）→ 设置页出现：`设置 [196,119][1414,221]`、`播放与音质 [78,339][291,400]`、`默认音质 [124,493][333,568]`、`外观与动效 [78,806][291,867]`；Back 回到资料库。
- 资料库点账号条进入「我的」：页头为 `我的 [196,119][1257,221]`、`刷新档案 [1300,134][1372,206]`；整棵 UI 树 **`设置` 节点数 0**，确认齿轮已从「我的」删除。随后 Back 关闭「我的」。
- 源码检查：`apple/` 下 `Icons.Rounded.Settings` 仅出现在 `LibraryScreen.kt`；`vm::openSettings`/`openSettings()` 仅剩 `LibraryScreen.kt`、`Overlays.kt`（播放失败弹窗恢复按钮）、`PlayerScreenNext.kt`（错误恢复回调）及 ViewModel 定义本身，主页/新发现/搜索/我的均无调用。
- 未验证的范围：未做真机、平板/横屏或系统字体放大专项回归；设置页内部行为未改，不重复宣称本轮验证。
- 截图仅保存在 `tmp/ui/settings-entry/`（可能含真实账号昵称、头像与歌单，**不复制进 docs/dist，不作交付素材**）。
