# 榜单（原新发现）：等权两列榜单网格（2026-12-22 推翻重构）

> 版本 2.7.0 debug / versionCode 10。2026-12-20 曾交付「6 张快捷入口 + 分类折叠大卡」；2026-12-22 用户明确否决该排版——所有榜单应是平等元素，要求推翻重构并与主页 UI 统一。随后按用户反馈把播放量角标统一到左下角（与主页一致）、去掉更新频率与「有 N 首上新」提示、分类分段改为玻璃胶囊（与主页/玻璃 Dock 统一），并把一级页名与 Dock 标签由「新发现」改为「榜单」。本记录描述现行版本；旧布局已从源码删除。

## 1. 现行信息架构

- **所有榜单等权**：57 张官方榜共用同一个主页 `FeatureTile`（`HomeScreen.kt` 中改为 `internal`；`label` 与 `badge` 为可选），不再有快捷榜/精选榜/大卡层级，也不再有折叠/展开按钮。每张榜展示真实官方封面、榜名、左下角真实播放量胶囊（`play_times > 0` 时显示，与主页专属推荐角标同位）与 39dp 播放入口；48dp 点按牌面进入详情。
- **不显示更新频率与上新提示**：按 2026-12-22 用户反馈，榜单页不传 `label`（每天更新频率）也不传上新提示，`FeatureTile` 的 `status` 参数与 UI 已移除；播放量胶囊保留在左下角，与主页统一。主页仍保留自己的「今日精选 / 热门好歌精选」标签与专属推荐播放量角标。
- **两列网格**：`LazyColumn` 每行两张 `FeatureTile`，`Arrangement.spacedBy(14.dp)`、页面左右 20dp、奇数末行用 `Spacer(weight(1f))` 补位。卡片材质、28dp 圆角、1:1 官方封面、21dp 封面圆角、阴影、`FeatureTileTitle` 长标题滚动/渐隐、玻璃边框、强调色播放圆钮全部直接复用主页。
- **分类只做筛选**：复用主页/排行榜 `CtSegmented`（与 Dock 同源的真实 Backdrop 液态玻璃：轨道用 `liquidGlassSurface`、选中胶囊用 `liquidTabIndicator`，不再只是半透明渐变+描边的仿玻璃；根层单独录制 `FluidBackdrop` 供页内控件采样，经 `LocalPageGlass` 下发，选中胶囊以 Dock 同款弹簧平移，选项 `selectable` 与 Dock 一样关闭默认 ripple；`onDrawSurface` 的 tint 按形状裁剪到胶囊内，点击/滑动时不再出现矩形蒙版残影）按上游真实 `classify` 分成 星曜榜 / 地区榜 / 特色榜 / 海外榜 / 曲风榜；`RankBoardRules.sections(charts)` 按官方顺序分组并保留全部真实榜单，未知分类归「更多榜单」；每组不再截断，切换分类即展示该组全部榜单。
- **分类口径核验（2026-12-22）**：上游 `/ocean/v6/rank/list` 响应没有分类标题字段，仅返回数字 `classify`；保存的真实探针 `tmp/discover-probe.json` 57 张榜分布为 `1=15、2=7、3=11、4=9、5=15`。`classify=4` 含美国BillBoard榜、Beatport电子舞曲榜、英国单曲榜、韩国Melon音乐榜、日本公信榜、日本SS榜、小语种热歌榜、越南语榜、泰语榜，故定为「海外榜」；此前「公信榜」是把榜名「日本公信榜」误当类名。参考项目（只读观察）shiyin-music/VibeMusic/Samoyed/KuGouMusicApi 均未提供可照搬的官方分类标题映射。
- **标题与计数**：`SectionHeader("酷狗榜单", "共 ${charts.size} 张官方榜单")`，总数来自本次上游实际返回，不写死；一级页头与 Dock 标签均为「榜单」。
- **卡片文案**：仅 `chart.title`、真实封面、左下真实播放量与播放圆钮；不硬编码任何榜单名、角标或排名。

## 2. 上一版问题（为何推翻）

- 顶部 6 张矿色渐变块只有文字/图标，无真实封面与数据，看起来像占位入口，且与下方真实玻璃大卡视觉割裂。
- 榜单被人为分成「快捷 6 张」与「其余 51 张」，并藏在「分类 + 前 4 张 + 展开」之后，违背用户「所有榜单是平等的元素」的要求。
- 大卡内 3 条预览行占用高度、歌手信息易截断，封面有偏移衬底观感；主入口 32dp 小于 48dp 触控目标。
- 首版等权网格曾把播放量胶囊放在左上并带「每天 / 有 N 首上新」提示；用户要求提示不要、播放量位置与主页统一，故移至左下并去掉更新频率/上新提示。
- 其他参考项目（只读静态观察，未复制源码/素材）：shiyin-music 榜单页以全量等权卡片+真实封面的最简列表呈现；VibeMusic 除顶部精选外仍以「全部榜单」等权行列出；MeloX/Samoyed 多以共享卡片与真实详情为主。综合后选择无酷自己的方案：直接复用主页 `FeatureTile` 做等权两列网格，与主页形成同一套视觉语言。

## 3. 真实数据与行为

- 数据链路未改：`Android → AppleApi → EmbeddedBackend → OkHttp` 直连酷狗标准 profile `GET /ocean/v6/rank/list?plat=2&withsong=1&parentid=0`；访客实测当次返回 57 张榜。`Chart` 仍只装真实字段（封面、`play_times`、`update_frequency`、`extra.resp.rank_tag[].desc`、`songinfo` 等）；本轮不再展示 `songinfo` 预览行或提示角标，详情页与点播仍走既有真实链路。
- 点牌面进真实详情 `/openapi/kmr/v2/rank/audio`（触底续页、去重保持不变）；点强调色播放圆钮走 `playChart → api.chart → playQueue`，由 `playbackIntentGeneration` 防旧请求抢播。
- 加载/错误/下拉刷新、透明页头与根暖色 `FluidBackdrop`、底部避让 Dock/迷你播放器保持原样。

## 4. 代码改动

| 文件 | 改动 |
| --- | --- |
| `app/.../BrowseScreen.kt` | 重写 `RankContent` 为统一 `SectionHeader` + `CtSegmented` + 两列 `FeatureTile` `LazyColumn`；删除顶部渐变快捷卡、精选网格、大卡 `RankBoardCard`、预览行、展开切换及相关导入；不传 `label`/上新提示，`badge` 传真实播放量；页面头改「榜单」。 |
| `app/.../RankBoardRules.kt` | 删除 `FEATURED_LIMIT`、`COLLAPSED_LIMIT`、`featured()`、`excludeIds`；`sections(charts)` 只按官方分类分组、保持上游顺序、空组省略、未知分类归「更多榜单」；`classify=4` 类名由「公信榜」更正为「海外榜」。 |
| `app/.../HomeScreen.kt` | `FeatureTile` 改 `internal` 供榜单页复用；`label` 改为可选并在为空时省略标签行；删除 `status` 参数；`badge` 胶囊位置由左上改左下（`Alignment.BottomStart`、9dp 内边距），与主页统一。 |
| `app/.../CtComponents.kt` | `CtSegmented` 改用与 Dock 相同的 `liquidGlassSurface` 轨道与 `liquidTabIndicator` 滑动选中胶囊（Backdrop 光学、镜面高光、折射、阴影与弹簧），选项 `selectable` 传 `interactionSource = null, indication = null` 取消默认 ripple，与 Dock 一致；供榜单/资料库/歌词快捷面板共用。2026-12-22 二修：用户反馈点击切换「胶囊直接闪现」。根因是旧实现用 `animateFloatAsState` 驱动胶囊、每个标签各自 `animateColorAsState` 交叉渐变，墨色与胶囊位置互不同步；现完整沿用 Dock `LiquidDockCapsule` 的驱动——`Animatable(selectedIndex.toFloat())` + `LaunchedEffect(selectedIndex)` 在系统动画开启时 `spring(dampingRatio = 0.76f, stiffness = 360f)`（关闭则 `snapTo`），胶囊 `translationX` 直接取 `indicator.value * cellWidthPx`；标签墨色按 `inside = (1f - abs(position - index)).coerceIn(0f, 1f)` 用 `lerp(textSecondary, accent, inside)` 连续插值，不再双标签同时高亮。 |
| `core/designsystem/.../LiquidGlass.kt` | 新增 `drawShapeTint`：Backdrop 的 `onDrawSurface` 在形状裁剪的特效层之外执行，原先直接 `drawRect` 会让选中胶囊的 accent tint 漏成整格矩形暗块；现按 `Shape.createOutline` 生成路径并 `clipPath` 后再绘制（轨道与胶囊共用），修复点击/滑动时的矩形蒙版。 |
| `app/.../AppleRoot.kt`、`PlayerGlass.kt` | 新增仅录制 `FluidBackdrop` 的 `pageSurfaceBackdrop` 与 `LocalPageGlass`，让页内玻璃控件折射实时背景且不采样包含自身的页面层。 |
| `core/data/.../AppleModels.kt` | `AppleTab.BROWSE` 标签由「新发现」改为「榜单」。 |
| `app/src/test/.../RankBoardRulesTest.kt` | 4 项：官方分组顺序与全量保留（含海外榜类名）、空组/空输入处理、每榜恰好出现一次且星曜榜顺序保持、`Chart` 元数据默认值。 |
| `docs/ui-design-standard.md` | §6.2 榜单页最低要求更新为「等权两列 FeatureTile 网格 + 封面/榜名/左下播放量 + 玻璃胶囊 CtSegmented 按官方分类筛选」。 |

`Overlays.kt` 的工作区既有改动未触碰；不提交、不打包任何参考仓库内容。

## 5. 构建与模拟器验收

- `gradle testDebugUnitTest assembleDebug --console=plain`：`BUILD SUCCESSFUL`；全模块 32 套件 **165 项 JVM 测试，0 失败/错误**。
- `dist/wuku-debug.apk` 已覆盖安装至 `emulator-5554`：**94,006,790 bytes**，SHA-256 `d32cf6c9859e93de27bb9cec526f16b493af96d59b419006c751257b46bf8d7b`。
- 模拟器实测（最后一次重启后 MuMu 可见画面为 `mumuscreen041` 物理显示 `4619827206730490921`，输入逻辑显示 `-d 42`，截图/录屏存 `tmp/ui/`）：
  - `seg5.mp4` / `seg5_tile.png`：正常动画速度（模拟器 `animator_duration_scale=0.5`）从星曜榜点「海外榜」，抽帧可见选中胶囊连续经过星曜榜→地区榜→特色榜→海外榜的中间位置，标签墨色随胶囊位置连续过渡，没有旧版双标签同时高亮/直接闪现。
  - `seg4.mp4` / `seg4_tile0.png`：临时将模拟器动画调至 5x 慢放逐帧复核同一段过渡，胶囊沿途每格平滑插值、墨色与位置一致；测后已恢复 `animator_duration_scale=0.5`。
  - `seg_final.png`：过渡后在「海外榜」的静止态截图，胶囊独立浮起、圆角外无矩形蒙版或残影。
  - `glass-browse.png`：榜单首屏，真实 Backdrop 玻璃轨道与选中胶囊已生效（可见折射/镜面高光/阴影，质感与 Dock 同源）；两列等权卡片、左下真实播放量与五段分类（星曜榜选中）。
  - `glass-browse-overseas.png`：点「海外榜」后选中胶囊滑到该段，显示美国BillBoard榜、Beatport电子舞曲榜、英国单曲榜、韩国Melon音乐榜等真实海外榜。
  - `segfix-mid2-crop.png`：点「星曜榜」过渡中截图，滑动胶囊边缘干净、无矩形暗块蒙版与 ripple；`segfix-curve-crop.png`：切到「曲风榜」静止态，胶囊独立浮起，圆角外无漏出的 tint 矩形。
  - `app-browse-final.png` / `app-browse-overseas.png` 为首版仿玻璃对照截图。
  - `app-home-clean-check.png`：主页回归正常，双卡标签（今日精选/热门好歌精选）、登录条、专属推荐封面播放量角标、迷你播放器与四栏 Dock 未受 `FeatureTile` 改动影响。
- 验证边界：仅模拟器实测，未做真机/低端/耗电/发布签名/VIP 写操作测试。
