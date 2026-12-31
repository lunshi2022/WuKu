# 接口审计与对齐边界（2026-12-22）

本轮起因是封面加载慢与整体接口正确性核查。审计为**静态源码对照 + 无凭证公开 CDN 探测**，未使用任何真实账号、token、cookie 或签名播放 URL，未运行参考项目。

## 1. 审计范围与结论

- 现行数据层：`android/core/data/src/main/java/com/cleartune/music/apple/embedded/`（`EmbeddedBackend`/`EmbeddedCatalog`/`EmbeddedAccount`/`EmbeddedPlayback`/`EmbeddedComments`/`EmbeddedPopularPicks` 等），App 通过 `AppleApi` → `EmbeddedBackend` 进程内直连酷狗上游，不访问 `server/`。
- 对照对象：`server/vendor/kugou-api`（MakcRe MIT 1.6.3 快照）、`server/src` 历史 Node 网关，以及静态审阅过的参考客户端（Samoyed / MeloX / QsMusic）。参考仓库只作可观察协议与交互对照，不复制源码或素材。
- 结论：目录、搜索、歌单、评论、二维码登录、设备 cookie 等绝大多数端点与既有对照实现及现行可用路径一致，**无需大规模换接口**；本轮只优化了并发取数、归一化别名与封面尺寸链路，没有改动鉴权、播放、会员或写操作协议。
- 历史上 Kotlin 迁移时少数组合请求回退成串行（`browse`、`searchExplore`、艺人/专辑详情+首批、日推+VIP），历史 Node 网关使用的是并行；本轮已恢复并行，但请求路径、参数与错误语义保持不变。

## 2. 现行端点清单（源码核对）

- 浏览/发现：`/ocean/v6/rank/list`、`/v2/special_recommend`、`/singlecardrec.service/v1/single_card_recommend`、`/api/v3/search/hot_tab`、`/v2/search/song`、`/v1/search/{type}`。
- 目录分页：`/openapi/kmr/v2/rank/audio`、`/kmr/v3/author`、`/kmr/v1/audio_group/author`、`/kmr/v2/albums`、`/v1/album_audio/lite`、`/pubsongs/v2/get_other_list_file_nofilt`。
- 日推/歌单：`/everyday_song_recommend`、`/everyday/api/v1/more`（仅官方核验有效会员）、`/v7/get_all_list`、`/v4/get_list_all_file_v3`（新版优先，保留旧 `/v4/get_list_all_file` 诊断回退）、`/v2/get_list`、`/cloudlist.service/v5/add_list`、`/cloudlist.service/v6/add_song`、`/cloudlist.service/v4/delete_songs`、`/v2/delete_list`。
- 账号/登录：`/v2/qrcode`、`/v2/get_userinfo_qrcode`、`/v3/get_my_info`（等级 `p_grade`、时长 `duration` 口径）、`/v1/get_union_vip`、`/v5/login_by_token`、`/playhistory/v1/get_songs`、`/playhistory/v1/upload_songs`。
- 歌词/评论/播放：`/v1/search`、`/download`（KRC 优先，LRC 回退）、`/mcomment/v1/cmtlist`、`/mcomment/v1/hot_replylist`、`/v5/url`、`/v6/priv_url`（仅在存在 `vip_token` 时优先尝试）。

## 3. 已知差异与未改项

- **`/v6/priv_url`**：与 MakcRe 的 tracker 分支仍有差异（tracker host、是否走 gateway/`x-router`、resource/trackerKey 的 hash 大小写、`vip=6` 回退、随机 dfid 覆盖等，详见 `docs/reference-survey-2026-12-19.md` §4.3）。真实 `vip_token` 的成功分支从未验证；按项目原则不盲目改协议，留待真账号脱敏回归后对齐。
- **待真实会话验证**：`/v5/login_by_token` 成功分支、`/playhistory/v1/upload_songs` 落库接受度、云歌单收藏/取消/删除（含 `type=1`）、听歌排行 v2 与 Samoyed v3 路径的兼容性。以上均未在本地用真实凭证外发探测，因此保持现状。
- **无需对齐**：公开 CDN 封面 URL 的尺寸变体（150/400 等）已独立验证可用；MeloX/Samoyed 的拦截器/缓存做法只借鉴思路并用 Kotlin 独立实现，未引用其代码。
- **封面相关**：归一化封面基线 320→400，小图由 `KugouArtworkSizeInterceptor` 按请求尺寸降到 150；仅影响公开封面 URL，不涉及受签名保护的播放 URL（带签名参数 URL 不改写、不落盘）。

## 4. 本轮验证事实

- 构建与测试：`gradle testDebugUnitTest assembleDebug --console=plain` 成功；31 套件 166 项 JVM 测试全过（app 22 套件 104 项，core 9 套件 62 项）。
- 交付 APK：`dist/wuku-debug.apk` 77,650,940 bytes，SHA-256 `96a4f9761e9ba5ad1ddd2770910d8966285cf7164760eda1b8847da33e1dc65b`；已安装并启动于 `emulator-5554`（模拟器，非真机），无崩溃且主页真实封面正常。
- 边界：以上仅验证模拟器启动展示与单元测试，不代表真机、低端机或线上所有接口在真实登录态下全部可用；封面加载细节见 `docs/cover-loading-coil-2026-12-22.md`。
