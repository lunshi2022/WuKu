# 「我的 · 本机档案」对齐官方账号版式（2027-01-01）

范围：仅 `PersonalCenter.kt` 本机分段与 `PersonalArchiveRules.kt` 的本机曲目重建；不改上游协议、账号/云写、本机统计口径与持久化。

## 版式（与「官方账号」同结构）

- **总览卡**：与官方等级卡同几何（`MochiListCard` + 18dp 内距，34sp 主数字）：标题「本机累计听歌时长」、大号分钟数 + 单位（不足 1 分钟显示秒）、「折合 X」副行、右侧 56dp 圆角耳机徽标；底部一行「有效播放 N 次 · 活跃 N 天 · 自日期 起在本机记录」。
- **时段卡**：取代原三枚小方块，改用官方计数卡同款 `MochiListRow`：今日收听 / 本周收听 / 本月收听（`clock` / `trending-up` / `calendar-days` 强调色图标 + 右侧等宽时长）。
- **本机常听歌曲**：与官方常听歌曲卡一致的表头（标题 + 强调色胶囊「播放常听」）与行模板：名次（前 3 强调色）+ 44dp 封面（真实封面或渐变音符占位）+ 歌名/歌手 + 右侧等宽「N 次」+ 32dp 玻璃圆收藏红心（与官方行同一 `CtHeartIcon` 逻辑，切换调用 `vm.toggleFavorite`）。行本身仍可点击起播（仅真实 hash）。排序按有效播放次数降序，次数相同再按收听时长降序。收藏目标优先取本机库中同 hash 的完整 `Song`（带官方云写需要的 album/audio 身份且与收藏 id 一致），否则回退到本机重建 `Song`。
- **本机常听歌手**：已从本机页移除（`topArtists` 数据与聚合保留，不再展示）。
- **次数口径**：时段卡改为「今日播放 / 本周播放 / 本月播放」并显示有效播放次数（`LocalArchiveSummary` 新增 `todayPlays/weekPlays/monthPlays`，与 `totalPlays` 同为达标播放段计数）；歌曲行右侧由收听时长改为 `playCount` 次数，与官方页计数一致。总览卡保留累计听歌时长（与官方总览同口径）。
- **清空本机记录**：末尾整宽胶囊按钮改为**长按 5 秒清空**（短按仅提示「长按 5 秒清空本机记录」，按住时按钮内部从左向右填充进度条，满 5 秒触发触感并清除；不足 5 秒松手立即归零取消，去掉二次确认弹窗）。清空后进入「已清空」态：空态卡切换为勾选图标 +「已清空本机收听记录」+ 从零重新记录的说明，按钮变为不可点的「已清空」状态胶囊；有新真实播放（`totalMs > 0`）时自动恢复完整统计与长按按钮；离开重进仍为空则回到普通「还没有本机收听记录」空态。
- **封面补齐**：本机旧记录缺 `cover_url` 时（模拟器实测 top6 中 4 首为空），`refreshLocalArchive()` 触发 `backfillLocalArchiveCovers()`，复用 `AppleApi.resolveMissingCovers` 官方搜索严格匹配；命中后 `ListeningArchive.updateCover()` 写回本机库对应 `song_key` 的公开 HTTPS 封面并刷新页面/预热，不伪造封面。
- 空态 `LocalEmptyCard` 默认仍为「还没有本机收听记录」。

## 交互

- 本机常听歌曲现在可点播：`localArchivePlayableSong()` 仅接受 32 位十六进制真实 hash（记录来自播放器 `EXTRA_HASH`），重建 `Song` 后走既有 `vm.playCollectedPlaylist("本机常听歌曲", …)`；封面仅接受 HTTPS。无真实 hash 的回退记录保持纯展示、不显示播放键。不改红心/云写。

## 验证

- `gradle testDebugUnitTest assembleDebug` 成功；57 套件 312 项全过（`ListeningArchiveLogicTest` 增加今日/本周/本月播放次数与按次数优先排序用例；`PersonalArchiveRulesTest` 增加收藏目标优先完整库曲目用例）。
- `dist/wuku-debug.apk` 63,397,776 bytes，SHA-256 `5d982a0320bd4c4ae25c96f2d118dd03062dd90d0ae0f05cb42ed625a81de768`；已 `install -r` 到 `emulator-5554` 与 `127.0.0.1:16384`。
- MuMu 实拍（真实账号，仅导航/按住清空/截图，未点播/收藏/云写）：按钮文案「长按 5 秒清空本机记录」；按住约 2.8s 时截图可见按钮内进度条已填充过半，约 5s 后自动清空并切到「已清空本机收听记录」卡 + 不可点「已清空」胶囊（深色可读），Toast 同步提示。验证后已恢复测试前的模拟器本机库备份并重启。
- 封面前次已确认 top6 全部显示真实封面，`cleartune_listening_v1.db` 对应 `song_key` 行写入 HTTPS `cover_url`。
- 未验证：浅色主题实拍、播放键真实起播（避免触发播放历史上传）、收藏红心点击云端写入（遵守模拟器不云写）、无 hash 行降级实拍、真机。
