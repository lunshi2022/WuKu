# 个人听歌档案与账号同步：实测记录（无酷 2.5.0）

> 2026-12-19 凌晨（Asia/Shanghai）。本文是 [接入可行性评估](personal-listening-feasibility.md) 的后续实测更新；原评估第 1–5 节是决策初判，其中关于「官方听歌排行不可用」「不要写入」的结论已被用户明确要求与真账号验证更新。完整脱敏数据在 [v25-personal-account-summary.json](evidence/v25-personal-account-summary.json)，最终 APK 校验在 [v25-apk-sha256.txt](evidence/v25-apk-sha256.txt)。

## 1. 最终包与自动化

- 最终 APK：`dist/wuku-debug.apk`，`versionName 2.5.0`、`versionCode 7`，24,320,646 bytes，SHA-256 `dd88ff7c7fc73c04eff5d3a7d863f8984b5d78ea3ba9cd8e580805e635b14420`。`assembleDebug` 与 `dist` 哈希一致。
- `clean testDebugUnitTest assembleDebug --no-build-cache`：`BUILD SUCCESSFUL in 1m 5s`，46 tasks executed，22 项 JVM 测试全通过（含新增本机聚合、有效播放门槛、跨日/周/月窗口、歌单 AES 往返 4 项）。构建日志 [android-build-v2.5.0.txt](evidence/android-build-v2.5.0.txt)。
- 临时 `AccountProbeActivity` 与 Manifest 项已删除；最终 APK 全 dex/资源无 `AccountProbe` 字符串。真实账号数据仅用于脱敏数值摘要，原始响应、token、cookie、账号昵称、音频 URL 未写入源码/证据。
- 最终 APK 已在隔离 API36 模拟器（1080×2340）安装为 v2.5.0，冷启动成功、无崩溃；游客资料库显示「本机已记录 0 秒 · 登录可查看官方数据」，个人中心说明本机与官方数据独立、空记录不伪造。可查看 [游客主页截图](screenshots/v25-guest-home.png) 与 [游客个人页截图](screenshots/v25-guest-personal.png)。

## 2. 官方听歌数据：有，无酷自己的会话实测可读

协议依据：[MakcRe/KuGouMusicApi](https://github.com/MakcRe/KuGouMusicApi) 当前 `main` 提交仍为 `083ec6b189037e35ec402830fa3d31d7089c85fb`，与本地 `server/vendor/kugou-api` 一致。它是 Node.js 网关，不能直接运行在纯 Kotlin APK；2.5.0 把所需协议独立实现进 `apple/embedded/`，不增加电脑或服务器依赖。

| 项目 | 无酷真实登录态实测 |
| --- | --- |
| 官方累计听歌时长、等级 | `/user/grade/info`：`status=1/error_code=0`，`d_sec=<秒数>`、`p_grade=<n>`、`p_current_point=<成长值>`、`p_next_grade_point=<下级成长值>`、`p_next_grade=<n>`。个人页显示 `<累计时长> · LV.<等级>`、成长值 `<成长值> / <下级成长值>`。 |
| 官方本周听歌排行 | `/user/listen` `type=0`：120 首真实曲目，`total_week=359`、`total_history=45177`、`listen_total=359`。前 120 首 `listen_count` 合计 259、最大 30，和全账号总量不同。 |
| 官方累计听歌排行 | `/user/listen` `type=1`：120 首真实曲目，`listen_total=45177`；前 120 首 `listen_count` 合计 8525、最大 288。UI 用官方 total 字段展示总量，常听歌曲/歌手只展示并播放该榜单前 6，并标注排行只含前 120。 |
| 账号歌单结构 | `/user/playlist`：元数据 `list_count=178`、`collect_count=137`、`album_count=19`、`total_ver=2945`；第一页 100 条 `type=0` 4 / `type=1` 96，`is_def=1` 一条、`is_def=2` 一条（其余缺失）。完整分页归一后 178 行，其中可编辑自建 39 行。 |
| 「我喜欢」与歌单曲目 | 按 `is_def==2` 定位系统「我喜欢」，不按昵称/同名。`/playlist/track/all/new` 分页读取归一后 1972 首；真实字段包含 `hash/mixsongid/fileid/album_id/sort/collecttime`。 |
| 官方播放历史只读诊断 | `/playhistory/v1/get_songs` 第一页 100 条，100 条带 `ot` 和 `pc`；用于确认协议形状，2.5.0 没有新增官方历史列表页面。 |

注意：`d_sec`、等级与排行是服务器当时返回的快照。23:53 左右再读等级字段相同，只能说明接口可读，不能证明在无酷里播放会实时增长它。md3Music/Sonify 的注释和本账号的实测可以不同，故以本账号真实响应为准，同时不夸大稳定性或口径完整性。

## 3. 官方写入：真实账号可逆验证

临时探针直接调用与正式 App 相同的 `EmbeddedAccount` 函数。在现有可编辑歌单里选一首本账号歌曲，创建随机名称私有临时歌单，全程回读确认并还原，未留下测试歌单或红心。

| 步骤 | 结果（均为真实上游业务成功/回读） |
| --- | --- |
| 基线 | 列表 178 行、可编辑自建 39 行；定位到系统「我喜欢」，1972 首 |
| 新建私有云歌单 | `status=1/error_code=0`；列表 178→179，下一次回读出现新条目 |
| 向新建云歌单加歌 | 成功；列表从空变成 1 首并回读可见 |
| 向账号「我喜欢」加歌 | 成功；1972→1973，回读可见该曲记录与真实 `fileid` |
| 从「我喜欢」移除 | 成功；1973→1972，回读该曲不在列表 |
| 从临时歌单删歌 | 成功；回读为空 |
| 删除临时私有歌单 | 成功；179→178，回读无此条目；早前失败尝试留下的临时条也已清理消失 |

协议落地：`EmbeddedAccount.kt` 实现标准 profile 的 `/user/playlist`、歌单曲目、排行、等级查询、`/cloudlist.service/v5/add_list`、`/cloudlist.service/v6/add_song`、`/cloudlist.service/v4/delete_songs` 与 AES 加密 `/v2/delete_list`。`accountRemoveTrack` 优先用刚读取的 `fileid`，缓存只驻留内存并按账号列表隔离；没有凭证或原始载荷日志。

## 4. 保存如何同步、有哪些未验证边界

- **登录后保存直写官方**：点红心→先确认在系统「我喜欢」添加/移除成功，再更新本机显示；云歌单加歌/删歌、创建/删除私有云歌单同理，失败如实提示、不伪报成功。新增私有云歌单默认私有，不公开传播。未登录继续本机保存。
- **旧本机数据首登迁移**：`cloud_sync` 默认开启；检测到尚未 official hydrate 时，把仅在本机的红心及曲目身份完整的自建歌单逐项写入官方，再以官方回读列表为准。若某首缺少 `albumId/mixsongId` 无法写，不臆造身份；非完整歌单保留本地待后续处理。
- **浏览页收藏他人歌单**：详情页提供「收藏到酷狗」，逻辑在 `AppleApi.cloudCollectPlaylist` / `accountAddPlaylist(type=1,source=1,...)`；该动作本次没有在有效会话下真写验证，属于已编译、待重新登录复验。
- **未做**：云歌单改名（界面说明请用官方 App）、取消收藏歌单、云端封面/排序管理、已收藏专辑详情页（只展示账号保留的专辑数量提示）、撤回已提交的历史记录。

### 会话到期，必须由用户重新扫码

首轮成功验证后，23:08 左右原扫码会话在普通账号接口收到 `20017/20018`，之后歌单、排行不可用，连取流也不能再成功；时长/等级仍能返回原快照。我按 KuGouMusicApi 的 `login_token.js` 实现了标准 `/v5/login_by_token` 续期并真账号请求，但原扫码会话没有可用 `t1`，返回 `20018`，不能无凭据续期。最终 App 在个人页显示「酷狗登录已过期，请重新扫码登录后再同步账号资料」；不自动清本机档案、不伪造官方数据。**需要用户用官方酷狗 App 重新扫码后，才能完成最终 UI 写入、历史实际上报与续期成功分支验收。**

## 5. 本机真实听歌档案与上报

- `PlaybackService` 内挂 `ListeningPlaybackTracker`，按 `SystemClock.elapsedRealtime` 累计仅 `isPlaying==true` 的出声时间，暂停/缓冲不计；切歌/暂停/结束先结算上一段。初版在进程被杀时最多丢未结算的当前小段；不做后台每秒写盘。
- 达标播放段写入 App 私有 SQLite `cleartune_listening_v1.db`，保留最近 20000 段；与官方账号数据完全分开。个人页显示本机累计、今日/本周/本月、有效播放次数、活跃天数、按本机时长聚合的常听歌曲/歌手；可清空本机记录，不影响官方。
- 在真机模拟器实际运行期间的数据库审计：3 段，`played_ms=[228949, 239990, 255000]`，总 `723939 ms`，UI 格式 `12分3秒`；3 段均达有效播放门槛。带该实现的 v2.5.0 工作构建同时显示官方 `<累计时长> · LV.<等级>` 与独立本机 `12分3秒`，证明没有把本机时间冒充官方累计。最终无缓存包因共享真账号模拟器随后离线，改成隔离游客实例冷启动/UI 检查；未在最终哈希上重录真实音频。
- **有效播放段上报**：`cloud_sync` 开且已登录时，对达到门槛、带正整数官方 `mixsongid` 的播放段，在后台调用 `/playhistory/v1/upload_songs`：`mxid`、真实段起始秒 `ot`、`pc=1`。同进程同一媒体条目至多上报一次，失败只写通用码、不阻断本机记录或播放。**已完成代码与开关实测，尚未取得有效会话下服务器接受并回读入账的实据。**
- **听歌时长/等级差量上报未启用**：等级查询已实测，`diff_sec` 记账不可靠，不把未验证的自动涨级承诺给用户。UI 开关文案仅承诺红心/歌单/播放历史，关闭后说明本机记录仍正常。

## 6. 仍需完成

1. 用户重新扫码后，在最终包上走一遍：登录→资料库 hydrate→红心添加/取消→新建云歌单/加歌/删歌/删歌单→收藏他人歌单，逐项回读官方。
2. 有效会话下播放至少一首达标曲目，确认 `/playhistory/v1/upload_songs` 实际接受并从账号历史/客户端回读侧面核验；同时观察 `/user/grade/info` 是否变化，若变化才有据扩大时长同步承诺。
3. 实体真机后台锁屏/进程被杀/多账号切换的长时计时与上报稳定性；最终哈希包在真账号设备的截图验收。
