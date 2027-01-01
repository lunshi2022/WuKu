# 详情页批量多选改版（2027-01-01）

> 仅 UI/交互与本机规则调整，不改上游协议；真实账号收藏写未点击验证。

## 1. 参考项目做法

- **时音**（`tmp/research/refs/bamboostrip__shiyin-music/lib/ui/pages/playlist_detail_page.dart`）：多选态不再用页内大卡片；顶部/粘性条只放「全选 · 已选计数 · 完成」，返回箭头即退出选择；批量动作在页面底部固定浮条 `_SelectionBottomBar`（圆角卡片、等宽 4 列图标+文字，删除只在可编辑歌单出现）。选中集合支持「逻辑全选」。
- **Samoyed Music**（`feature/library/components/LibraryCollectionSelection.kt`、`CollectionSelectionPolicy.kt`）：顶部浮动选择头（全选 | 已选 N 项 | 完成）+ 底部浮动操作条；动作按集合类型配置，例如收藏列表是「移出收藏」destructive。
- **MeloX**（`ui/library/LibraryScreen.kt` 下载页）：选择态用文本「全选/取消」与行尾勾选，批量操作与选择分离。
- **共同点**：选择控制与批量动作分离；「收藏」随选中集合的收藏状态切换为「取消收藏」。

## 2. 现行实现（2027-01-01 迭代后）

- `DetailScreen.kt`：
  - hero 操作行（图五）：非选择态显示 `播放全部 / 收藏(已收藏) / 多选`；点击「多选」后整行通过 `AnimatedContent` 原地替换为单行紧凑胶囊 `全选(取消全选) / 收藏(取消收藏) / 加入歌单 / 完成`（歌单页的 `从歌单移除` 位于「完成」之前），选择态隐藏播放与合集收藏按钮；选择/取消按钮用 14dp 内边距纯文字胶囊，最长标签组合在 360dp 宽也保持一行，hero 副标题临时换成「已选 N 首」。
  - 正常态 hero 底部间距收紧（原 Column 16dp + Box 20dp 底部留白改为 8dp），选择态与正常态操作行同高（52dp）且使用同一底部间距，下方「60首歌曲」与曲目列表不再下移/跳动。标题栏保持原页面标题；返回键与系统返回键在选择态先退出选择（`BackHandler`），再次返回才关闭详情。
  - 批量收藏不再退出多选：点击后保持选择与选中集合，标签/目标由 `selectionFavoritePlan` 随最新收藏状态重算；全选已收藏时显示「取消收藏」，再点即批量取消；混合选择首次「收藏」补齐，随后变为「取消收藏」；同步中禁用。
- `DetailSelectionRules.kt`：纯规则 `selectionFavoritePlan(selectedCount, allSelectedFavorite)` → `favorite: Boolean` + `label: String`。
- `AppleViewModel.kt`：批量收藏 toast 文案对齐按钮：「已收藏 N 首 / 已取消收藏 N 首 / 所选歌曲均已收藏 / 所选歌曲均未收藏 / 批量收藏同步失败」；单曲红心与通知栏仍保留既有「喜爱」语义。
- `DetailSelectionRulesTest.kt`：3 项（空选择/未全收藏→收藏；全收藏→取消收藏）。
- 每日推荐 hero 收藏胶囊可逆：`DetailScreen.kt` 中 Daily 已收藏且非 `dailyCollecting` 时 `onCollect` 指向 `vm.uncollectDailyPlaylist()`；`AppleViewModel.uncollectDailyPlaylist()` 按当天标题与完整命中定位已收藏歌单——访客删除本机歌单，登录账号用既有已验证 `cloudDeletePlaylist` 删除私有云歌单并移除本机镜像，成功后才更新状态并提示「已取消收藏」，失败保留并在 `dailyCollecting` 期间防重复点击。
- 每日推荐收藏命名对齐酷狗既有日推歌单：`dailyCollectionTitle` → `每日歌曲推荐YYYYMMDD`（无效日期回退「每日歌曲推荐今日」）；旧命名 `每日推荐 · YYYY年M月D日` 通过 `dailyCollectionPlaylist` 继续识别，避免已收藏状态丢失或重复建单。
- **歌曲行红心点击修复**（图一）：`GlassButtons.kt` `GlassCircleButton` 在 `size < 44dp` 分支里外层 44dp Box 可点、内层 34dp `GlassButtonSurface/MochiButton` 也自带点击且原回调是空 `{}` / `handleClick=false`，导致点在红心图形本体上没有反应，只有圆外窄环可点。现内层按钮改为执行真实 `onClick`，外层 44dp 仍补足热区；同时修复首页播放圆键、个人中心红心等所有小号圆按钮。

## 3. 验证

- `gradle testDebugUnitTest assembleDebug` 成功；55 套件 297 项全过（新增 3 项多选规则 + 1 项旧日推命名兼容）。
- 模拟器（`emulator-5554`，display 2/3）：每日推荐点击「多选」后 hero 原地变为「播放全部/收藏/全选/完成」，副标题切为「已选 N 首」，压缩版「收藏/加入歌单」chips 在按钮下方淡入，下方「60首歌曲」与首行曲目位置与普通态一致（不随选择态下移）；首页卡片小圆播放键（与行红心同为修复后的 `GlassCircleButton` 34-39dp 分支）实测点击后迷你播放器切到「Yesterday (氛围版)」并播放，确认小圆键中心点击已恢复。
- 期间一次测试误开模拟器飞行模式导致主页断网，恢复网络后「重试」加载正常；与 App 本身无关。
- 真实账号登录态下按安全约定未点击任何收藏/云写按钮，批量收藏/取消收藏与每日推荐取消收藏的实际落库沿用既有写路径，仅由规则测试与渲染验证。
