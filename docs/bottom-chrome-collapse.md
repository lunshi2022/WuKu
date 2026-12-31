# 底栏滚动收缩（2026-12-20）

参考项目只读结论：AM-plus-plus 的 `GlassBarCollapsePolicy` / `GlassNavigation`、Sonify 的 `BottomChromeState` / `SonifyDemoBottomBar` 都做了“页面向前滚动时底栏收成紧凑行”，GlowMusic 则直接用 SwiftUI 原生 `.tabBarMinimizeBehavior(.onScrollDown)`。无酷按其可观察行为独立实现 Kotlin/Compose 版本，未复制其源码、素材或依赖。

## 行为

- **展开态**：与 v275 一致，迷你播放器在上、五栏液态玻璃 Dock 在下；Dock 选中高亮滑动、整条横向拖拽、按压缩放、静态玻璃回退全部保留。
- **收起触发**：仅在顶层页面、Dock 可见且存在当前歌曲时启用。手指向上滑、页面实际向末尾滚动超过 touch slop 后，Dock 与迷你播放器共用一条弹簧收起。
- **紧凑态**（手机竖屏，dp 逻辑尺寸）：
  - 左侧 56dp 圆钮：Dock 背板从整条收成圆钮，保留最近一次非搜索 Tab 的图标；当前正停在该 Tab 时用强调色。无文字。
  - 中间：同一个实时迷你播放器从全宽 64dp 胶囊缩为 56dp 高、左右各留出控制钮与 6dp 间距，下沉到底栏基线；封面、标题、歌手、播放/暂停、下一首、进度条、长按形变与左右切歌手势都不变，不另造一个“假播放器”。
  - 右侧 56dp 圆钮：搜索从 Dock 末尾窄化成独立玻璃圆钮；搜索被选中时用强调色。
  - 背板与搜索钮都走 `liquidGlassSurface`，跟随 `glassBlur` 的真实折射或静态毛玻璃回退。
- **展开触发**：反向滑动（页面向开头滚动超过 slop）；点左圆钮；点右搜索钮（同时切到搜索并展开）；切 Tab、进入详情、打开全屏播放器/队列/设置/个人中心/账号弹层、清空当前歌曲或进入不可见场景时复位为展开。
- **手势边界**：只看页面级可滚动容器实际消费的 `UserInput` 位移，惯性 `SideEffect` 不驱动；首次移动锁定主轴，横向轮播不会误收；反向量从旧方向的极值点算起，抖动不会翻转；每次按下重新开始方向记忆。
- **动效降级**：系统动画尺度为 0 时，收起/展开直接 `snapTo`，无弹簧中间帧；迷你播放器原有点击/切歌手势与静态玻璃照旧。
- **占位稳定**：收起的弹簧期间外框仍报告展开态高度，`LocalGlassBottomInset` 不会随每帧改写各页 LazyColumn 的底部 padding；收藏/详情页原有的迷你播放器布局也保留。

## 代码落点

- `android/app/src/main/java/com/cleartune/music/apple/BottomChromeCollapse.kt`
  - `BottomChromeScrollIntent`：纯 Kotlin 手势方向/反向判定，可 JVM 单测。
  - `BottomChromeCollapseState`：唯一 `Animatable(0f..1f)`，0 展开、1 收起；可中断改向。
  - `rememberBottomChromeCollapseState()` / `Modifier.bottomChromeCollapseSource(...)`：页面 NestedScrollConnection + 手势开始清空方向记忆。
- `android/app/src/main/java/com/cleartune/music/apple/LiquidChrome.kt`
  - `LiquidMiniPlayer(..., collapse)`：外框插值宽度由父级给，内部插值高度 64→56、水平留白 14→0、垂直留白 6→0。
  - `LiquidFloatingChrome`：统一摆放收起主胶囊、右侧搜索钮、迷你播放器；展开态几何与旧布局一致。
  - `LiquidDockCapsule`：背板宽度/高度插值、五栏固定展开宽度淡出、紧凑图标淡入；跨过 0.5 才在整排与紧凑钮之间交接触摸与无障碍语义。
  - `LiquidDetachedSearchControl`：搜索钮右对齐窄化与淡入。
- `android/app/src/main/java/com/cleartune/music/apple/AppleRoot.kt`
  - `collapseAllowed` 门控与复位 `LaunchedEffect`；顶层页面容器挂 `bottomChromeCollapseSource`；底部浮层改调 `LiquidFloatingChrome`。
- `android/app/src/test/java/com/cleartune/music/apple/BottomChromeCollapseTest.kt`：7 项纯规则测试。

## 验证（仅模拟器 emulator-5554，非真机）

- JVM：`testDebugUnitTest` 全绿，共 **50 项**（含本功能 **7 项**）；`assembleDebug` 成功。
- 最终 APK：`dist/wuku-debug.apk`，78,292,300 bytes，SHA-256 `5021ADA7109B49180CB8DAB2DC1DA31EB2E7794A55834444D6C5A4FEBAE964F9`，已安装 emulator-5554 并冷启进程存活。
- 最终包收起实测：在可滚动的新发现/榜单页向上滑后，uiautomator 仅剩紧凑语义——左 `[52,2988][235,3171]`（“资料库/主页等，展开导航栏”）、右搜索 `[1205,2988][1388,3171]`、迷你播放器“下一首”可见；展开态五个 Tab 的原语义边界仍为 `2949..3171`，无位置回归。几何为 56dp 圆钮，左右底边对齐同一行。
- 同一实现迭代包上的交互实测：上滑收起、下滑恢复五栏、收起时左钮点击恢复五栏、右搜索钮点击切到搜索页并恢复五栏；当前为搜索时紧凑态左钮保留上一非搜索 Tab 图标；浅色/深色主题截屏均正常；无本功能相关崩溃。
- 截图/XML 含本机账号与歌单信息，仅留 `tmp/ui/dock-inspect/`，不纳入交付。关键图：`collapsed2.png`（向下浏览后紧凑态）、`expanded_after_down.png`（反向滑动恢复）、`after_searchtap.png`（右钮切搜索并展开）、`collapsed_on_search.png`（搜索页紧凑态）、`final_collapsed_ok.png`（最终迭代包榜单页收起）；最终重建包证据 `final_check.xml`。

## 未测边界

未做真机/平板/横屏专项；未做无当前歌曲、详情页迷你播放器、系统“移除动画”开关打开时的运行时专项（代码路径已保留）；未逐项重测玻璃关闭静态回退与真实播放取流/权益。本轮不提交 git。
