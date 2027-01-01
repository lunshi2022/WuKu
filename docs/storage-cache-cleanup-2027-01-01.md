# 存储占用审计与封面缓存卡片优化（2027-01-01）

## 1. 现象与实测拆解

模拟器系统「存储空间」显示无酷 2.8.0：应用大小 63.29 MB、用户数据 2.66 MB、缓存 267 MB、总计 333 MB；而应用内设置只显示封面缓存 159.8 MB / 上限 160.0 MB。`run-as com.cleartune.music` 实测目录：

| 位置 | 大小 | 结论 |
| --- | --- | --- |
| `cache/image_cache` | 160.1 MB 实际字节（`du` 185 MB，7507 个文件） | Coil 封面缓存，设置里显示的是 journal 统计的 159.8 MB；每条缓存为 `.0`+`.1` 两个文件，小文件按 4 KB 块占盘，系统按块统计多约 20 MB，属正常 |
| `cache/artwork-v1` | 68.4 MB 实际字节（`du` 74 MB，1992 个文件，mtime 2026-12-21） | **遗留**：2.7.5 自研 `AppleArtLoader` 的磁盘缓存，改用 Coil 后不再读写，原「清除封面缓存」只清 Coil 缓存，从不清理也不统计它 |
| `shared_prefs/glass_backup_mumu.xml` | 1.0 MB | 2026-12-19 遗留的备份 pref，代码无引用 |
| 其余 `shared_prefs` + `databases` | ~1.4 MB + 120 KB | `cleartune_apple_v2.xml`（设置 + `library_v1`）、播放检查点、加密 vault、本机听歌档案，属真实用户数据 |
| 应用大小 | 63.29 MB | debug APK 本体 |

系统「清除缓存」会连带清掉 `artwork-v1`，但应用内清除按钮清不掉，且会把旧目录计入占用。

## 2. 参考项目做法（静态阅读）

- QsMusic：Coil 3 `image_cache` 固定 150 MB 自动 LRU；设置页只展示音频缓存「已用 / 上限」，一键清除 + Toast。
- PEACE-MUSIC（对齐 Sonify）：图片缓存默认 512 MB、可调 256MB–10GB/无限制，下次启动按 mtime LRU 删到上限；展示「已用 / 上限」或「无限制」，清除有确认弹窗。
- MeloX：图片缓存用 Coil 默认，合并进「网络缓存」只显示用量；清缓存需弹窗确认。
- meliora：封面磁盘缓存 256 MB + 30 天 TTL，写 64 次触发清扫、删到 90% 低水位。
- 共同点：**达上限后后台自动 LRU 淘汰，不让用户手动救**；多数只显示已用或「已用 / 上限」；不把“上限/命中率”等技术参数当主信息。

## 3. 改动

- `apple/ArtworkCacheManager.kt`
  - 记录遗留目录 `artwork-v1`（`LEGACY_DIR_NAME`）与旧 pref `glass_backup_mumu`（`LEGACY_PREFS`）；
  - `diskBytes()` = Coil 磁盘缓存 + 遗留目录实际字节，读数不再漏计；
  - `clear()` 同时删除遗留目录；
  - 新增 `cleanupLegacyAsync()`：单线程后台删除 `cache/artwork-v1` 并 `deleteSharedPreferences("glass_backup_mumu")`。
- `ClearTuneApplication.kt`：`onCreate` 调 `ArtworkCacheManager.cleanupLegacyAsync(this)` 做一次性启动清理。
- `PlayerRules.kt`：`formatCacheBytes` 的 GB 由两位小数改为一位；新增 `formatCacheUsage(used, max)` 输出「已用 / 上限」。
- `SettingsScreen.kt` 存储页卡片文案（去掉面向开发的措辞）：
  - 分组头「存储空间」；标题「封面缓存」；值「159.9 MB / 160.0 MB」；
  - 副标题「封面与背景图片」；
  - 脚注改为「仅清除本机封面缓存，不影响登录、收藏与听歌记录；歌曲边播边加载，不缓存音频文件。」
- `AppleViewModel.kt`：清除后 Toast 带释放量——「已清除封面缓存，释放 159.9 MB」，释放为 0 时只说「已清除封面缓存」。
- 单测：`SettingsBehaviorRulesTest` 更新 GB 期望并新增 `cacheUsageShowsUsedOverLimit`。

## 4. 验证（2027-01-01，emulator-5554）

- `gradle testDebugUnitTest assembleDebug --console=plain`：BUILD SUCCESSFUL；**298 项测试，0 失败 0 错误 0 跳过**。
- `dist/wuku-debug.apk`：63,280,244 bytes，SHA-256 `71c82f0869fb5bde387fb19f1c5e6b75dfd79c4af25caed908d839e0fbeae6b1`；`adb install -r emulator-5554` 成功，冷启 `TotalTime: 1753ms`。
- 启动清理实测：冷启后 `cache/` 只剩 `image_cache`（`artwork-v1` 已删），`shared_prefs/glass_backup_mumu.xml` 已消失；其余 pref/database 未动（登录 vault 仍在）。
- 设置 → 存储截图（1440×3200 物理像素）：卡片显示「封面缓存 / 159.9 MB / 160.0 MB」，副标题「封面与背景图片」，单行不折；点「清除封面缓存」后值变「0 B / 160.0 MB」，顶部胶囊提示「已清除封面缓存，释放 159.9 MB」，`cache/` 降至 876 KB。
- 未验：真机/其他 ROM 的系统存储统计口径；`wuku-2.8.0.apk` 与 `update/version.json` 未改动（仍为正式发布基线）。
