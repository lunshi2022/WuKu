# 页面顶栏系统：固定轻页头＋内容内开场（2026-12-20）

> **主页已退出本系统（19:34）**：用户明确“回到这里才对”，恢复[主页顶区滚动折叠](home-header-collapse-2026-12-20.md)。固定轻页头仍用于搜索、次级返回页、设置等；新发现/资料库保留普通 `CtTabPageHeader`，不再有雾面覆盖。17:16 起的[页头雾面试点](header-frosted-veil-2026-12-20.md)及变焦实验均已停用，本文中涉及主页/雾面的现行描述让位于恢复记录。

> 取代苹果式大标题折叠。用户反馈居中内联标题＋高密度磨砂带不好看，随后要求把顶部处理统一到整个软件。本批只改页面顶区与随之产生的衔接，不改数据、音源、播放逻辑、底栏/迷你玻璃、设置控件或弹层内容。

## 1. 最终规则

### 一级四栏：`CtTabPageHeader`

适用主页、新发现、资料库、搜索。四栏共用 [CtPageHeaders.kt](../android/app/src/main/java/com/cleartune/music/apple/CtPageHeaders.kt) 的一个无底板页头：

- 状态栏下固定 `56dp` 单行；左对齐标题 `28sp / 36sp / Bold`，左右 `20dp`，每栏只保留一个核心尾操作：主页刷新、新发现刷新，资料库与搜索为空。一级页没有头像。
- 页头直接透出根层暖色 `FluidBackdrop`，没有磨砂、实色带、阴影、分隔线，也不做“是否离开顶部”的材质显隐。页头在列表之外，列表从它下面开始并只滚动自己的区域，内容不会从标题或图标背后穿过，因此没有 ghost、遮挡与实时采样成本。
- 标题不随滚动淡出、缩小、上提或换位。没有第二套内联标题、没有中心对齐接管、没有方向/位置驱动的折叠状态。
- 主页的 `下午好，<账号昵称>` 从页头移到 `LazyColumn` 第一项 `home_greeting`，作为有温度的内容自然滚走；大标题不再重复。新发现/资料库/搜索移除装饰小标语「发现好音乐」「你的音乐，都在这里」「找到下一首循环」。
- 搜索框仍在搜索页标题下固定，输入与结果区在下方；资料库账号条、新发现快捷榜、主页双卡都从统一页头下开始。

### 次级 Fluid 页面：`CtSubPageHeader`

适用详情页（每日推荐、歌单、榜单、热门好歌、歌手、专辑、本机喜爱/最近/歌单）、「我的」覆盖层与收藏歌单子页。

- 状态栏下固定 `56dp`；前导 `48dp` 返回命中区，后接 `22sp / 28sp / SemiBold` 单行省略标题；尾部只保留必要动作，如「我的」刷新/设置、收藏歌单刷新。仍然透明叠在各自 `FluidBackdrop` 上。
- 「我的」和收藏歌单的旧大标题滚动项及 `PersonalTopBar` 已移除；标题、返回、刷新、设置真正固定，内容在其下滚动。收藏歌单的“来自酷狗账号的收藏 · N 首”作为事实性说明留在内容开头，不再塞进栏内第二行。
- 详情页旧“返回圆钮浮在头图上＋头部内容自己留状态栏”的结构改为同一 `CtSubPageHeader`；`DetailHero` 不再自行加 `statusBarsPadding()`/`top=54dp`，封面从头下的 `8dp` 开始。旧 `DetailHero` 的局部纵向 `artBackdrop` 水洗已移除：页头现在位于其外，若保留该局部水洗会在新栏底形成一条横向色差边；根 Fluid 已提供连续氛围。头图下的内容大标题保留为内容身份，不是第二条常驻导航栏。

### 暖实底工具页：保留材质，只统一规格

设置首页与默认音质/外观模式/歌词外观/关于子页继续使用暖纸张实底，`CtPageTopBar` 现仅委托 `CtSubPageHeader`，所以它们与返回栈其它页共用 56dp 高度、48dp 返回和 22sp 字号；不因是工具页而另起一套标题尺度。

### 例外

播放页/沉浸歌词不使用页面页头，保留自己的舞台控制与静置退让；Sheet、Dialog 无页面顶部，不套用本系统。广播页与相关入口已由并行工作删除；本批没有恢复它们或一级页头像。

## 2. 为什么这样选

- 暖色流体是无酷的氛围主角，底部液态玻璃 Dock/迷你已有强材质。顶部再放实色/高密度条会割裂氛围并抢材质。
- 要获得接近苹果收起后的空间，不必复制苹果的两套标题：`status + 56dp` 的固定轻页头已经足够矮，同时永远无需在下方内容上遮字。
- 全站相同阅读轴：一级 `28sp Bold`、次级 `22sp SemiBold`，都从左侧开始；用户每页只需认一次结构。

## 3. 改动文件

- 新增 `CtPageHeaders.kt`、`CtPageHeadersTest.kt`；`CtComponents.kt` 的 `CtPageTopBar` 改为共用次级栏。
- `HomeScreen.kt`：删除折叠 hero/紧凑栏/材质绘制，固定 `CtTabPageHeader`，问候语入列表；删除 `HomeHeaderMotion.kt` 与其 6 项旧测试。
- `BrowseScreen.kt`、`LibraryScreen.kt`、`SearchScreen.kt`：迁入 `CtTabPageHeader`，去掉小标语。
- `PersonalCenter.kt`、`DetailScreen.kt`：迁入 `CtSubPageHeader`，正文列表移到固定栏下；设置由共用组件自动统一。

## 4. 验证与边界

- 最终 `:app:testDebugUnitTest`：`app` 70/70、0 failures / 0 errors（含新页头规格 3 项；旧折叠 6 项随实现删除）。仓库现有 JVM 结果合计：app 70、core:data 25、core:designsystem 3，共 **98 项、0 failures / 0 errors**。`assembleDebug` 成功。
- 交付 `dist/wuku-debug.apk`（合并并行「我的」信息结构收口后的最终包）：**78,547,112 bytes**，SHA-256 `22C74E45062A90CCD09E18A67F81A44D39CEDF3FC59AFF7B0580AABDE6604336`。含本页头系统的构建在 `emulator-5556` 覆盖安装并冷启，主页实拍正常，`AndroidRuntime:E` 无本批崩溃。
- 同源紧邻构建在 `emulator-5556`（1080×2340 / 440dpi，浅色游客）逐页核对：主页展开态与上滑后（标题/刷新原位、问候语滚走、无底板无叠字）、新发现、资料库、搜索、我的、设置、每日推荐详情；浅色实拍在 `tmp/ui/headers-v2/` 的 `home-light.png`、`home-light-scrolled.png`、`browse-light.png`、`library-light.png`、`search-light.png`、`me-light.png`、`settings-light.png`、`detail-light.png`。
- 用系统深色模式另核对主页与每日推荐详情：Fluid 上白字/青色刷新/问候保持对比，详情移除局部水洗后顶部到内容无接缝；实拍 `home-dark.png`、`detail-dark.png`。最终测试后已把模拟器 `cmd uimode night no` 还原。
- 边界：模拟器非真机；未测平板/横屏（应用主页仍竖屏）、系统大字号、极长账号/歌单名的逐像素边界。此批固定轻页头本身不含模糊；后续三栏雾面试点及性能记录另见[一级页头雾面试点](header-frosted-veil-2026-12-20.md)。浅色逐页图来自删除未用 import 前一个紧邻构建；最终包仅清理 import 并重跑主页浅色冷启，核心布局/色值未再变。
