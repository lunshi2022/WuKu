# 云歌单曲目把本地文件名当歌名（2026-12-20）

## 现象与复现

- 用户截图：某歌曲详情列表整页标题带 `.mp3`，如「南方的灯照不亮北方的夜.mp3」「Counting the Days.mp3」；部分带「歌手 - 歌名.mp3」前缀；「炫迈妹 - 带走我的心啊.mp3」的歌手显示「未知歌手」；个别行没有时长；底部迷你播放器同样是 `Vk、游九州音乐企划 - 望洞庭.mp3` 一类文件名。
- 模拟器 `emulator-5554`（非真机，已登录账号（昵称已隐去））在资料库 →「每日歌曲推荐20211025」的私有云歌单复现到同一批数据（见 `tmp/songfix-now.png` / `tmp/songfix-now.xml`，仅内部取证）。
- 结论：**是真实数据解析问题，不是 UI 截断/字体问题**。问题集中在账号云歌单接口 `/v4/get_list_all_file_v3` 的曲目行。

## 真实字段形状（只在调试包内临时打字段名/类型，已移除）

对 `EmbeddedAccount.accountPlaylistTracks` 的 `data.info[]` 行做了逐行字段探针（只输出 key、类型、长度、是否含后缀/数值是否为 0，不输出歌名、token、cookie 或原始响应）。实测该接口每行：

| 字段 | 含义 | 备注 |
| --- | --- | --- |
| `name` | 收藏时的音频**文件名**，如 `歌手 - 歌名.mp3`、`歌名.mp3` | 没有 `songname`/`audio_name`/`author_name` 等常规字段 |
| `singerinfo[]` | 歌手数组 `{name,...}` | 已下架/失效行可能 `name` 为空串 |
| `timelen` | 时长（毫秒，Number） | 部分行上游直接返回 `0` |
| `hash` / `fileid` / `mixsongid` | 曲目/云文件身份 | `audio_id` 常为 0，`mixsongid` 可用作展示用 audioId |
| `albuminfo.{name,id}`、`cover` | 专辑名与封面 | `albuminfo` 已在旧解析的兜底内 |
| `sort` / `collecttime` | 排序、收藏时间 | 不变 |

旧 `KugouNormalize.normalizeSong` 的 `name` 原本作为普通歌名候选直接采用；`artistFromRaw` 对 `singerinfo` 只取非空 `name`，取不到时只检查 `filename` 键（该接口没有），所以拦截不到 `name` 里的文件名前缀。

## 修复

1. 新增 `core:data/.../apple/SongDisplayText.kt` 纯文本规则（不依赖 Android）：
   - 仅当标题以音频扩展名结尾（`.mp3/.flac/.m4a/.aac/.wav/.ogg/.oga/.ape/.wma/.wv/.opus/.aiff?/.dsf/.dff/.alac`，忽略大小写）才视为文件名并去掉扩展名；普通歌名不受影响。
   - 去掉扩展名后按第一个 `" - "` 拆为前缀/歌名：
     - `singerinfo` 有可用歌手、且前缀按分隔符归一后与歌手匹配（`、` / `/` / `,` / `&` / `;` / `+` / `×` / `and` / `feat.` 等，忽略空格与常见标点、大小写）→ 去掉前缀，歌手保持 `singerinfo`（多歌手仍用 ` / ` 连接）。
     - `singerinfo` 无有效歌手（`未知歌手`）→ 前缀作为歌手，后半段作为歌名。
     - 歌手已知但前缀不匹配 → 仅去扩展名，保留整个标题，避免把 `Love - Story.mp3` 这类歌名误拆。
2. `KugouNormalize.normalizeSong` 改调用该规则；其余接口的普通标题/旧有前缀剥离逻辑保留。
3. 旧缓存自愈（只改展示字符串，不改 id/hash/专辑/时长/进度，不编造数据）：
   - `PlaybackCheckpointStore.decode`：旧播放检查点队列里的歌曲标题/歌手在恢复时清理，避免更新后迷你播放器和播放页仍显示 `.mp3`。
   - `AppleStore.libraryFromJson`：喜爱、最近播放、本地/云歌单缓存曲目在读取时清理。
   - `ListeningArchive.rows` 与 `LocalListeningAggregator.summarize`：历史本机播放记录的展示标题/歌手清理，播放时长统计口径不变；不改官方数据。
4. 时长：`timelen` 本就在旧取值键内；探针确认个别行 `timelen=0` 是上游真实返回值。无时长时保持不显示（不估算、不伪造）。`timelen` 非 0 的行照常显示（4:42、3:55、3:23 等）。

## 测试与验证

- 新增 `CloudPlaylistNormalizeTest`（8 项）：纯文件名/多歌手归一/空歌手名回退前缀/顿号与斜杠匹配/歌名中 ` - ` 保留/上游 0 时长保持未知/大写扩展名/普通带短横歌名不动；同时断言真实字段 `timelen`、`albuminfo.name`、`cover`、`hash`、`mixsongid`、`album_id` 的映射。
- 新增 `SongDisplayTextTest`（5 项）：旧检查点/旧缓存 `mp3` 标题的两种清理、`未知歌手` 从文件名前缀恢复、干净歌曲与普通带短横标题原样返回。
- `gradle testDebugUnitTest assembleDebug --console=plain`：**23 套件 / 117 项，0 failures / 0 errors / 0 skipped**（含并行工作区其他改动；其中 `CloudPlaylistNormalizeTest` 8/8、`SongDisplayTextTest` 5/5）。
- 最终 debug 包安装到 `emulator-5554`（覆盖安装保留真实登录会话与旧检查点）：
  - 冷启后旧检查点迷你播放器由「想你.mp3」恢复为「想你 / 艾辰」。
  - 打开资料库 →「每日歌曲推荐20211025」（30 首，真实云歌单）界面文本：`不舍你走 / 诗晴 / 4:42`、`明明我们才是最相爱的人 / 贝拉`（上游无时长）、`别输了年轻的心 / 杨优秀 / 魏佳艺 / 3:55`、`带走我的心啊 / 炫迈妹 / 3:23`、`缘续 / 赵方婧 / 4:37`、`所有失去都是为了遇见 / 四川雨泽 / 4:21`；下滑后「天地为笼 / 伦桑」「Always Mine / Thomas Bergersen / Merethe Soltvedt」等带前缀或空歌手的行也不再出现 `.mp3`/`未知歌手`。截图 `docs/screenshots/cloud-playlist-filename-fix.png`，界面树内部取证 `tmp/songfix-final-list*.xml`。
- 交付包：`dist/wuku-debug.apk`，79,384,184 bytes，SHA-256 `FB688EBAC905153AEB5EF87C4D09FE56A195C385EA46FA242EF1878C8FB54A6C`（与 `android/app/build/outputs/apk/debug/app-debug.apk` 一致）。该包还包含同一工作区并行完成的官方听歌等级口径等 UI 改动；本修复自身涉及 `SongDisplayText.kt`、`KugouNormalize.kt`、`AppleStore.kt`、`ListeningArchive.kt`、`PlaybackCheckpoint.kt` 及两组新增测试。

## 边界

- 模拟器实测，非真机；本轮未改 UI 布局、播放链路、权益、凭证或任何写接口。临时字段探针已从源码移除（`grep ClearTuneSongProbe` 无命中）。
- 未逐一滚动全部 1972 首喜爱/云歌单，但同走 `accountPlaylistTracks` → `normalizeSong`；旧缓存与历史记录仅做同一纯规则清理。`timelen=0` 的真实行仍无时长；不会为补齐显示而编造时长。
