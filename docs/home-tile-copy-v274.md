# v274 主页双卡文案微调（2026-12-20）

> 后续变更：v274 当时仅把右卡标签改为「猜你喜欢」，数据仍是官方歌单；用户指出猜你喜欢应当是真实推荐。现行实现已改为真实上游推荐歌曲、稳定每日封面与长标题渐隐滚动，见 [主页真实猜你喜欢与显示逻辑](home-guess-like-daily-cover.md)。本文件只保留 v274 的历史记录。

> 版本仍为 2.7.0 debug / versionCode 10（内部迭代号 v274）。本轮只动主页首行双卡的展示层：去掉左卡的会员加赠角标，把右卡标签改为「猜你喜欢」。未改上游端点、推荐来源、日推队列、权益核验、播放/授权、其他页面或持久化。

## 1. 用户反馈

用户附上主页首行双卡截图，要求：

1. 删除左卡封面左上角的「会员加赠 +30 首」字样；
2. 右边卡片的标签改为「猜你喜欢」。

截图中的会员加赠文字是 v273 加入的金色角标。v274 按新反馈从主页移除这一整块营销字样，而不是只删数字或只隐藏某一会员档位。

## 2. 改动

| 位置 | 改动 |
| --- | --- |
| `android/app/src/main/java/com/cleartune/music/apple/HomeFeedRules.kt` | `HomeDailyFeature` 删除 `bonusBadge` 字段；`HomeFeedRules.plan` 不再计算额外首数或生成加赠角标文案。`queue` 仍是上游实际返回的完整 `daily.items`，不截断基础 30 首，也不丢弃已核验会员的加赠歌曲。 |
| `android/app/src/main/java/com/cleartune/music/apple/HomeScreen.kt` | 左卡 `FeatureTile` 不再传 `badge`，因此封面左上角不渲染任何会员加赠胶囊。通用 `FeatureTile` 删除不再使用的金色高亮分支，`badge` 只保留歌单真实播放量的深色半透明胶囊。右卡正常显示时标签由「专属推荐」改为「猜你喜欢」；加载占位 `FeatureTileLoading` 的标签同步改为「猜你喜欢」，避免加载完成前后跳字。 |
| `android/app/src/test/java/com/cleartune/music/apple/HomeFeedRulesTest.kt` | 删除加赠角标断言，改为验证：会员实际返回的 60 首全部留在播放队列；只有基础 30 首时为 30；返回 35 首时为 35；无额外歌曲或权益声明不再参与主页投影。其余卡片互斥、去重、回退、最近播放与电台命名测试保留。 |

### 2.1 明确保留的范围

- **右卡只改标签，不改推荐来源和交互。** 加载成功后仍展示官方推荐歌单首张的真实封面、真实标题和真实播放量（`formatCount(playCount)`，`playCount <= 0` 不显示）；点卡进歌单详情，点播放键按需取歌单并起播。此处没有新增算法、接口或「猜你喜欢」专用数据源，也不声称该歌单是实时个性化结果。
- **加载占位标签**为「猜你喜欢」+「正在同步…」；歌单不可用而回退到真实主题电台时仍是「漫游模式」与电台标题，不把电台伪装成猜你喜欢。
- **下方两列歌单网格的栏目标题仍是「专属推荐」**，副标题仍为「来自酷狗音乐官方推荐歌单」，首张仍从网格中剔除。本次只改右侧单张 FeatureTile 的标签，未重命名整个栏目。
- **其他页面的会员加赠信息保留。** 每日推荐详情页的加赠筛选/提示、个人中心的会员加赠说明、数据层的核验与提示文案均未改；主页不显示角标不等于取消权益或隐藏真实歌曲。左卡点击入详情与播放键整队列播放 60 首的行为未改。
- 暖色 FluidBackdrop、玻璃圆角双卡尺寸、播放键、液态底栏/迷你播放器未改。

## 3. 验证

### 3.1 构建与 JVM 测试

```
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain
```

- `BUILD SUCCESSFUL in 52s`，无新增编译警告。
- 汇总各模块 `build/test-results/testDebugUnitTest/TEST-*.xml`：49 项、0 failures、0 errors、0 skipped；本次实际重新执行的 `HomeFeedRulesTest` 7 项全部通过。

### 3.2 交付包

- 来源：`android/app/build/outputs/apk/debug/app-debug.apk` → `dist/wuku-debug.apk`。
- 大小：**78,117,420 bytes**（约 74.5 MiB）。
- SHA-256：`1965c43e07f60102efc7a40557f99e066374df07e195bd4bc06299076acb2539`。
- `versionName 2.7.0`、`versionCode 10`、minSdk 34 / targetSdk 36；Debug 签名。

### 3.3 模拟器实测（emulator-5554，1440×3200）

1. `adb install -r dist/wuku-debug.apk` 成功，重新安装时间 2026-12-20 07:33:50；`am force-stop` 后 `am start -W` 冷启成功（COLD，TotalTime 1343 ms），焦点在 `com.cleartune.music/.MainActivity`，`AndroidRuntime:E` 无崩溃。
2. 等待 12 秒数据加载后截屏并 `uiautomator dump`（内部证据 `tmp/ui/home-copy/home.png`、`home-window.xml`；含账号昵称/最近播放，仅留 tmp，不进仓库）。
3. **左卡**：可见文本为「今日精选」「每日推荐」，封面左上无金色胶囊、无其他角标文字；播放按钮描述仍为「播放每日推荐，共 60 首」，说明会员账号实际返回的 60 首仍完整保留。整份 UI dump 的 text/content-desc 均不含「会员加赠」，也不含「+30」。
4. **右卡**：可见标签为「猜你喜欢」，仍是同一张真实官方歌单：截屏时标题「8090经典老歌400首丨叫醒那时的青春记忆」、播放量胶囊「1304.1万」。`专属推荐` 字样仅剩下方网格栏目标题一处，首张歌单仍不在网格中重复。
5. 本轮只改 Compose 文案与角标字段并核对首屏；未重新点播，未重测音质/整首授权/真机/深色或静态回退。标题与播放量随上游返回会变化，以上数值是本轮实测快照。
