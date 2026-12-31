# 旧 UI / 网关代码清理（2026-12-22）

> 只记录本轮实际删除与验证范围。未联网、未替换 `dist/` APK、未在模拟器/真机重装。

## 删除内容

清理由 `MainActivity → ClearTuneAppleRoot` 现行链路完全不可达的 2.0 遗留源码：

- `android/app/src/main/java/com/cleartune/music/ui/`（7 个文件：`Components.kt`、`DailyScreen.kt`、`HomeScreen.kt`、`Overlays.kt`、`ProfileScreen.kt`、`SearchScreen.kt`、`theme/CtTheme.kt`）
- `android/app/src/main/java/com/cleartune/music/AppViewModel.kt`
- `android/app/src/main/java/com/cleartune/music/data/ApiClient.kt`（依赖电脑网关 `http://10.0.2.2:8787/api/...` 的旧客户端）

删除前已确认现行 `apple/`、`MainActivity` 对上述文件零引用，测试亦未覆盖这些文件。

## 同步收紧

- `core:data/.../data/Preferences.kt`：仅保留 `PreferencesStore.installId`（`cleartune_prefs` 稳定安装标识，供现行虚拟设备 Cookie 使用）；删除旧 `UiStyle/ThemeMode/AppPreferences` 与旧 `load/save/session*` 方法（旧 `cleartune_session` 读写路径不再经过此类）。
- `core:model/.../data/Models.kt`：删除仅被旧 `ApiClient.health()` 使用的 `HealthInfo`；其余模型仍被 `AppleApi/AppleModels/AppleStore` 使用。
- `MainActivity.kt` 注释更新为现行入口说明。
- `AppleStore` 的 `sessionToken/saveSession/clearSession` 仍被现行 `AppleViewModel` 调用，本次未改其行为（`cleartune_session` 仍仅历史用途）。

## 验证

- `cd android && gradle testDebugUnitTest assembleDebug --console=plain --offline`：`BUILD SUCCESSFUL`，**62 项 JVM 测试全部通过**（0 失败 0 跳过），debug APK 构建成功。
- 全仓检索确认 `UiStyle/ThemeMode/AppPreferences/DEFAULT_BACKEND_URL/HealthInfo` 及旧 `/api/` 网关路径在源码与测试中已无引用。
- 构建产物未复制到 `dist/`，未安装到模拟器/真机；本轮为死代码删除与数据类裁剪，无运行时行为变化，但尚未做实机冒烟。
