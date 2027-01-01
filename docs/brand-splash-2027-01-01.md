# 无酷启动页优化（2027-01-01）

## 问题

- 旧 `themes.xml` 只有 `windowBackground=#090D1B`（旧深蓝），无 Android 12+ `windowSplashScreen*` 属性、无 `values-night`。`minSdk 34` 下系统始终走 SplashScreen，退化用默认深色背景 + 系统自适应图标，模拟器上表现为**纯黑底 + 孤立蜜桃图标**。
- App 默认外观 `SYSTEM`，浅色系统下主页是暖色 Fluid 浅底；黑 → 暖浅硬切，图标与黑底也不搭。

## 决定（参考项目只借原则）

- **MeloX**：系统 splash 背景随 `values/values-night` 走；系统图标设透明（避开平台对图标的缩放/圆角遮罩发糊），首帧起 Compose 同色品牌层自绘清晰前景，事件驱动揭开、返回前台不重放。
- **Samoyed**：只用 `savedInstanceState == null` 判定真冷启动，品牌层为 overlay，不碰导航/会话/播放，Activity 重建不重放。
- **Folia**：退出绑定真实就绪而非固定时长；180ms 内就绪则 logo 根本不出现；淡出期不拦点击。
- **VibeMusic / moeten**：仅基础 splash 配色；Mineradio WebGL 粒子特效过重，不采用。
- 自定：系统启动窗只铺 `@color/splash_background`（浅 `#FFE9D5` 取自 `ic_launcher_background.png` 角部，深 `#2E201B` 暖深底）；`windowBackground` 同色；`values` / `values-night` 分别切 `windowLightStatusBar` 极性。`Theme.ClearTune.Base` 放公共属性，`Theme.ClearTune` 仅按昼夜覆盖状态栏极性。

## 实现

- `res/values/colors.xml`、`res/values-night/colors.xml`：`splash_background/wash_top/wash_bottom/glow/ink`。
- `res/values/themes.xml`、`res/values-night/themes.xml`：`windowSplashScreenBackground`、`windowSplashScreenAnimatedIcon=@android:color/transparent`、`windowSplashScreenIconBackgroundColor=transparent`、`windowSplashScreenAnimationDuration=0`。
- `apple/BrandSplash.kt`：
  - `BrandSplashPolicy`（纯规则，可单测）：`shouldShow(freshLaunch, animationsOn)`；`FAST_PATH_MS=180`；`LOGO_FADE_IN_MS=260`、`LOGO_HOLD_MS=120`、`EXIT_FADE_MS=240`、`MAX_READY_WAIT_MS=1000`；`usesFastPath`；`exitStartMs`。
  - `CtBrandSplash(homeReady, onFinished)`：同色纵向渐变（浅暖奶油 / 深暖深底）+ 暖光晕 + `ic_launcher_foreground`（200dp，0.92→1 + 淡入）+「无酷」字标；不透明阶段消费全部触摸，开始淡出不拦截。
  - 退出时机：首帧起按真实帧探测 180ms 快路径；`homeReady = !state.dailyLoading`（日推已落定，数据或错误均可）；普通路径等就绪且至少 `260+120ms`，上限 `1000ms` 强制退出；淡出 240ms。
- `MainActivity.kt`：`brandSplash = savedInstanceState == null && intent?.action != ACTION_OPEN_PLAYER`（Activity 重建、后台返回、通知直达播放页均不走品牌层）。
- `AppleRoot.kt`：`rememberSaveable` 记录已完成；`systemAnimationScale <= 0` 不显示品牌层；作为根 Box 最上层 overlay 挂在 `AppleOverlays` 之后。

## 验证（2027-01-01）

- `gradle testDebugUnitTest assembleDebug`：BUILD SUCCESSFUL；全模块 304 tests / 0 failures / 0 errors（新增 `BrandSplashPolicyTest` 6 项）。
- 编译产物核对：`aapt2 dump resources` 确认 `Theme.ClearTune` 昼夜 `windowLightStatusBar` 分别为 true/false，Base 含 8 项 splash 属性。
- MuMu 模拟器（Android 15，`127.0.0.1:16384`）：该模拟器每次启动会新建虚拟屏，故改用 `tmp/brand-splash/capall.sh` 遍历非主屏抓帧；全部为本地证据不入库。
  - **夜间系统模式**（App 手动 FLUID 浅色）：冷启录屏 `splash2.mp4` 帧序列：暖深底(system) → 暖深渐变+W+无酷淡入 → 就绪后整屏淡出到主页；无黑屏。
  - **日间系统模式**：`lcap*.png` 命中快路径：仅暖奶油渐变背景约 0.3s 淡出到主页，logo 未出现。
  - **慢网（系统代理指向黑洞 + 日间）**：`all/m_04_*.png` 亮色完整 W+无酷；下一帧进入主页骨架，上限强制退出生效。
  - **关闭系统动画**（`animator_duration_scale=0` + 慢网）：无品牌层，直达主页骨架（`all/m_03_*.png`）；验证后已恢复 `animator_duration_scale=1`、`http_proxy=:0`。
- 未在真机/其他 ROM 验证：系统 splash 属性实际呈现、圆形/方圆形图标遮罩差异、返回前台/重建不重放的设备级复现（逻辑与单测覆盖）。
- 已知边界：App 手动设 FLUID/DUSK 而系统相反时，系统 splash/品牌层跟系统昼夜、主页跟手动外观，淡出时会有一层颜色过渡（默认 `SYSTEM` 无此问题）。

## 交付

- `dist/wuku-debug.apk` 已更新：63,357,632 bytes，SHA-256 `add8bf3781c926e8058a94500cbf78729ec78616c1012509c1436820f501e59f`。
- `dist/wuku-2.8.0.apk`、`update/version.json` 未改动（正式发布需升版本号重出）。
