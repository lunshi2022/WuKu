# P1 纯本地增强（2026-12-31）

> 不改上游协议；仅模拟器冒烟，未做真实账号批量写与逐项点击验收。

## 1. 播放队列可编辑

- `Overlays.kt` `QueuePanelContent`/`QueuePanelRow`：表头新增「只留当前」「清空队列」；每行尾部新增上移/下移/移除三个紧凑按钮，副标题合并显示歌手 · 时长。
- `AppleViewModel.kt`：`moveQueueItem`（`player.moveMediaItem` + 当前曲索引换算）、`removeQueueItem`（移除当前曲时前进到下一首真实条目、最后一首移除即清空）、`keepOnlyCurrentInQueue`（从高到低移除其它条目）、`clearQueue`（`clearMediaItems` + `stop` + 清 `PlaybackCheckpointStore` + 复位睡眠定时/歌词/通知按钮）。
- 纯索引规则在 `QueueEditRules.kt`，新增 `QueueEditRulesTest` 2 项（移动/移除后当前曲索引）。

## 2. 「最近播放」管理

- `AppleViewModel.kt`：`removeRecent(song)`、`clearRecents()`，均带撤销 toast（恢复原记录列表）。
- `SongMenu.kt`：新增 `fromRecents` 参数，在最近播放列表显示「从最近播放中移除」。
- `DetailScreen.kt`：最近播放 hero 操作行新增「清空最近播放」图标键。

## 3. 歌单批量多选

- `DetailScreen.kt`：非分页列表（我的歌单/云歌单镜像、喜爱、最近播放、每日推荐等）hero 新增「多选歌曲」；进入后行尾显示 `MochiCheckbox`，底部悬浮选择栏显示已选数量、全选/取消全选、完成、喜爱/取消喜爱、加入歌单、从歌单移除（仅歌单页且云歌单需已登录）。
- `AppleViewModel.kt`：`setFavoriteForSongs`（访客写本机；登录后按首串行写官方「我喜欢」，仅回读确认成功的曲目，失败保留已成功部分）、`requestAddSongsToPlaylist`/`addSongsToPlaylist`（单曲入口复用之；云歌单逐首添加并镜像成功项）、`removeSongsFromPlaylist`（本机一次更新；登录云歌单逐首删除并镜像；均带撤销）。
- `AppleModels.kt`：`AppleUiState.addToSongs`、`LibraryDialog.Create.addSongs`；`Overlays.kt` 添加歌单面板支持多首与新建议文案（新建云/本机歌单可一次带入所选歌曲）。

## 4. 歌词偏移与制作行过滤

- `core/data/.../LyricOffsetRules.kt`：`normalizeLyricOffsetMs`（±1.0s、0.5s 步进）、`lyricDisplayPositionMs`（正偏移延后歌词）、`lyricSeekTargetMs`（点歌词行 seek 时抵消偏移）、`formatLyricOffsetMs`；`LyricOffsetRulesTest` 3 项。
- `AppleSettings.lyricOffsetMs` + `AppleStore` `lyric_offset_ms` 持久化；设置→歌词新增「偏移」分段（-1.0/-0.5/0/+0.5/+1.0），「恢复默认」归零；`AppleViewModel.setLyricOffsetMs`。
- `PlayerScreenNext.kt`：竖屏封面页三行、全屏歌词页、宽屏右栏都使用偏移后的歌词时钟与拖动预览；进度轨/音量仍用原始时钟；点击歌词行 `seekTo(lineTime + offset)`。氛围/进度未被偏移。
- `KugouLyrics.kt`：`creditKeywords` 补「后期」；`KugouLyricsTest` 增加「后期：郑硕/祁隆」「后期制作：示例工作室」过滤断言。

## 5. 验证

- `gradle testDebugUnitTest assembleDebug` 成功；**52 套件 277 项全过**（原 50/272 + LyricOffsetRulesTest 3 + QueueEditRulesTest 2）。
- APK `dist/wuku-debug.apk`：62,542,067 bytes，SHA-256 `f62558431ea9d02e9e0692807dea812ce6aaa7eac556a21b38d8302b8943abac`；`adb -s emulator-5554 install -r` 成功；冷启 2378ms，无 FATAL。
- 模拟器冒烟：主页 → 点击迷你播放器进入播放页 → 点击队列键，队列面板实际显示表头「只留当前 / 清空队列」与每行「↑ / ↓ / ×」；截图 `docs/screenshots/queue-edit-2026-12-31.png`。

## 6. 未验证/边界

- 未实拍/点按多选选择栏、最近播放清空、设置歌词偏移分段；逻辑与编译通过。
- 真实账号的批量喜爱/批量加歌单/云歌单批量移除会逐首调用官方写接口，未在本轮用真实账号点击验证；仅复用既有单曲写路径与本地镜像逻辑。
- 批量多选仅对非分页列表开放（远端歌单/榜单/艺人/专辑详情仍为单曲 `⋯` 菜单 + 触底续页）；队列排序用上移/下移按钮，未做拖拽。
- 批量移除的撤销会把歌曲追加到歌单末尾（不恢复原相对位置）；歌词偏移只影响本机显示，不改官方时间轴。
