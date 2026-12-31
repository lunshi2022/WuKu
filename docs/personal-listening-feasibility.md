# 无酷 接入个人听歌档案与账号收藏的可行性评估

> 评估日期：2026-12-18 晚（Asia/Shanghai）。范围：评估参考项目里已经出现的「听歌时长／听歌统计／个人听歌档案」和「我喜欢／收藏的歌单」哪些能接进无酷、应该接哪一层、代价与风险是什么。**本文第 1–5 节是当天的可行性初判；第 6 节是 2026-12-19 凌晨补充的真实账号实测与最终实现范围，结论以第 6 节和脱敏证据为准。**

> 实测更新：无酷 2.5.0 已接入本机真实听歌档案、官方时长/等级/排行只读、账号歌单与红心读写、云歌单新建/删除/加删歌曲，以及有效播放段的历史上报代码。重要修正：在无酷自己的真实登录态下，官方 `/user/listen` 本次实际返回周榜/总榜，并非初判依赖的「恒空」；官方 `/user/grade/info` 也能读到累计时长与等级。实测结果、最终范围与边界见 [个人听歌档案与账号同步实测记录](personal-listening-verification.md)；下面第 1–5 节保留为决策当时的初判。

## 1. 结论先行

| 想接入的能力 | 建议 | 可行性与主要理由 |
| --- | --- | --- |
| **本机听歌时长、播放次数、常听歌手／歌曲、周／月／累计趋势** | **优先做，第一批交付** | **高，低风险。** 不依赖新上游协议，只统计无酷自己真实播放的时间；可离线、游客可用。必须叫「本机记录」，不能叫酷狗官方累计。参考实现是 AuraPlayer/AliveSmusic 的本地听歌档案和 md3Music 的本地 SQLite 统计。 |
| **酷狗账号的「我喜欢」歌曲列表** | **第二批，只读接入** | **参考实现可行，无酷待实测。** `/user/playlist` 能返回系统歌单，其中 `is_def == 2` 是「我喜欢」的可靠定位；再用该账号歌单的 `listid` 拉歌曲。只读取不会改动账号，但真实登录身份是无酷自己的标准版 profile，必须先用真实登录做只读探针。 |
| **账号自建歌单与收藏（订阅）的歌单，只读取并播放** | **第二批，与上项一并做** | **参考实现可行，无酷待实测。** 同一个 `/user/playlist` 返回自建、收藏和系统歌单，需要完整分页并正确区分 `type/source/is_def`；取歌走 `/playlist/track/all/new`（按 `listid`），不能拿展示用 `specialid` 或本地 UUID 去请求。播放仍走现有 `/v5/url`，不绕过权益或验证。 |
| **酷狗账号累计听歌时长、等级、成长值** | **可做小范围只读验证；不建议放入第一批，更不能承诺准确或实时** | **中，依赖特殊身份与脆弱端点。** 参考项目读取 `/user/grade/info` 的 lite v2 字段 `d_sec/p_grade/p_current_point/...`，它使用概念版/lite 的签名参数，不是无酷现行 1005/20489 标准 profile。另一项目的真机注释记录：`diff_sec` 上报返回成功但服务端时长不涨，只有官方 CSCC 播放事件才被记账且有延迟、判重。只读值可以如实展示为「服务器此刻返回的累计值」，不能由它推算本次在无酷听了多久。 |
| **周榜／总榜等账号听歌排行** | **不建议作为正式能力接入 `/user/listen`** | md3Music 作者注释记录该端点周榜恒空、总榜停在旧快照且客户端上传不进入其口径，因此其统计已放弃该端点，改为从有限页的播放历史派生「TOP N 合计」；那不是完整账号累计。本机统计可提供可靠的本地排行。 |
| **在无酷里直接红心写入账号「我喜欢」、增删歌、建／删／改收藏** | **暂缓，另立专项** | **工程与行为风险都高，不是读接口的顺手扩展。** 写接口有加密体、记录 `fileid`、歌曲身份校准、云端 5–8 秒传播延迟、请求超时但服务端可能已生效等对账问题；更关键的是无酷现有喜爱和歌单明确是本地私有数据，静默上传会改变用户预期。先只读，保留本机资料库不动。 |
| **把无酷播放时长／历史／红心上报酷狗账号** | **默认不做；如未来要做，独立明确授权、默认关闭** | 不是显示统计所必需；涉及模拟官方播放上报、设备参数与账号风控，且参考项目自己的实测表明第三方的等级上报并不被记账。收益低、维护与隐私代价高。 |

**一句话建议：先做「无酷自己的真实本地听歌档案」，再做「只读的酷狗账号歌单区」；官方累计时长仅作为标注来源的实验性只读卡片，账号写入与播放上报不进入本轮。**

## 2. 参考项目到底做了什么

### 2.1 md3Music：云端统计的数据源已经被作者降级过

- Flutter 侧 [ListenStatsProvider](../.research/references/md3music/lib/providers/listen_stats_provider.dart#L15-L21) 的注释直接说明了取舍：`/user/listen`（listenservice）不被 `/playhistory/upload` 的上传消费，周榜恒空，总榜像旧快照且 `listen_count` 均为 1；同一账号的 `/user/history` 才有带 `pc` 累计次数与 `ot` 时间的记录。因此页面虽标「云端」，排行和统计实际上由播放历史客户端聚合，最多翻 `3 × 100` 条（[L60-L64](../.research/references/md3music/lib/providers/listen_stats_provider.dart#L60-L64)）。默认读取源还是概念版 `/youth/playhistory/get`，标准 `/user/history` 只是可选源（[L8-L21](../.research/references/md3music/lib/providers/listen_stats_provider.dart#L8-L21)）。
- 页面上的「累计听歌」取的是 `grade.dSec ?? grade.duration`，副标题写「来自云端账号累计」；「本周播放／累计播放」是 `TOP120` 播放次数合计（[listen_stats_page.dart L252-L309](../.research/references/md3music/lib/modules/user/listen_stats_page.dart#L252-L309)）。这证明它展示的是**服务端当前值＋有限样本派生值**，不是对本机所有收听的精确实时统计。
- 用户中心的 LV／累计时长来自 `KugouGradeInfo` 对 `/user/grade/info` 的解析，字段包括 `d_sec/p_grade/p_current_point/p_next_grade_point`（[kugou_models.dart L2506-L2559](../.research/references/md3music/lib/services/kugou_api/kugou_models.dart#L2506-L2559)）。[ListeningGradeService](../.research/references/md3music/lib/core/services/listening_grade_service.dart#L10-L16) 用 30 秒心跳、每 60 秒发 `d_sec/diff_sec`，并有多重基准对齐与失败重试。连参考项目自己都在用户中心移除了容易误导的「未上报时长」展示（[user_center_page.dart L553-L602](../.research/references/md3music/lib/modules/user/user_center_page.dart#L553-L602)）。
- 云端「我收藏」页的产品模型更完整：分组显示「我创建的歌单／我收藏的歌单」，把「我喜欢」单独当默认心选歌单，并用 `/user/playlist` 的结果识别系统歌单；收藏还区分歌单、专辑、歌手（[favorites_page.dart L304-L307](../.research/references/md3music/lib/modules/user/favorites_page.dart#L304-L307)、[L460-L466](../.research/references/md3music/lib/modules/user/favorites_page.dart#L460-L466)）。其服务端协议实现位于 [playlist.rs](../tmp/research/refs/md3Music/kugou_api_server/rust/src/modules/playlist.rs) 与 [user.rs](../tmp/research/refs/md3Music/kugou_api_server/rust/src/modules/user.rs)。**注意该 Rust 默认是概念版/lite（3116/11440）体系，不是无酷的 1005/20489。**

> 上述「恒空／旧快照」是参考作者在注释中记录的实机观察，并非本报告独立复现；也提醒我们不能把开源项目已有的接口名当成长期稳定的官方 API。

### 2.2 Sonify：与无酷同为 Kotlin/Compose/Media3，踩过的坑最有参考价值

- [ListenReportService.kt L44-L66](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/ListenReportService.kt#L44-L66) 记录 2026-11-08 真机对照：`/user/grade/info` 的 `diff_sec` 连发 10 次都 `status=1 err=0`，但服务器 `d_sec` 完全不变（作者记录为 4385943 恒定）；CSCC 的 `end.duration` 才会延迟约 14 分钟反映到 `d_sec`，而 start 被判 `duplicate:true` 的段不入账。其结论是心跳差量对服务端的时长「没有作用，只用于本地记账与展示」。
- [ListeningGradeTracker.kt L23-L33](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/ListeningGradeTracker.kt#L23-L33) 还记录了本地基准只升不降导致显示差额永远清不掉的修正。这些是**该项目的单账号、特定版本观察**，不能外推为所有账号的永久规则；但足以说明「接入官方时长并靠客户端上报让它准确增长」不是一个可诚实承诺的产品能力。
- Sonify 的 [KugouRepository.kt](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt) 对歌单读取/写入做了大量防御，是评估工程量的最好样本：
  - `is_def == 2` 才是系统「我喜欢」的可靠标识，不按名称匹配，以免同名普通歌单误伤（[L82-L86](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L82-L86)、[L2344-L2358](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L2344-L2358)）。`is_def == 1` 是「默认收藏」，`source == 2` 是收藏的专辑，不应混入普通歌单。
  - `global_collection_id` 是字符串集合串，`specialid` 仅展示；拿错 ID 会得到上游业务错误（[L69-L86](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L69-L86)）。读取账号歌单用 `listid`；收藏的订阅版本 `listid` 与原始来源不同。
  - `/playlist/track/all/new` 返回的数组顺序并不等于官方排序，需按响应里的 `sort`；`collecttime` 只是并列参考。缺 `sort` 时才退回系统歌单反转（[L4076-L4088](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L4076-L4088)、[L4129-L4137](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L4129-L4137)）。
  - 写入是独立硬骨头：收藏需要 `歌名|hash|albumId|mixsongid`，身份缺失时服务端可能按 hash 绑到错误曲目，项目为此加了回查；取消收藏要用歌单记录 `fileid`；创建/删除后有 5–8 秒云端传播延迟，需要挂起操作与回读对账（[L2338-L2340](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L2338-L2340)、[L2408-L2431](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L2408-L2431)、[L3857-L3860](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L3857-L3860)、[L3965-L3969](../.research/references/sonify/app/src/main/java/yos/music/player/data/repositories/KugouRepository.kt#L3965-L3969)）。Sonify 为了写收藏还额外维护了 `SongIdentity(albumId, mixsongId, fileId)` 身份表；无酷现有 `Song` 并未为此建模。

### 2.3 AuraPlayer / AliveSmusic：个人听歌档案是本地日志，不是酷狗云统计

- [ListeningProfileTracker.kt L10-L13](../.research/references/alive-smusic/app/src/main/java/btm/m/auraplayer/playback/ListeningProfileTracker.kt#L10-L13) 位于 `PlaybackService`，自己计时所有来源的真实收听；进入 `isPlaying` 才走表，暂停结算累计，切歌或停止结算，按歌曲总时长做上限与有效播放门槛，再写入本地 store。它是**本机遥测**，没有向上游读取账号时长来拼排行。
- [ListeningProfileStore.kt L256-L305](../.research/references/alive-smusic/app/src/main/java/btm/m/auraplayer/data/ListeningProfileStore.kt#L256-L305) 用这些本地记录派生日／周／月／全部的总时长、播放次数、去重曲目数、高峰时段、热力图、常听歌曲和专辑。md3Music 也有一套独立的本地路径：[ListenStatsRecordService](../.research/references/md3music/lib/core/services/listen_stats_record_service.dart#L8-L15) 以扣除暂停／seek 的净时长写入 SQLite，[ListenStatsDb](../.research/references/md3music/lib/data/db/listen_stats_db.dart#L33-L39) 按账号隔离并保留 `valid` 标志。两者共同说明：**可靠且可控的个人听歌档案来自自己的播放计时，不来自私有云接口。**
- 许可边界：参考项目只用于观察产品结构、交互与可观察协议行为，不复制其源码、素材或数据库实现；协议与解析在无酷内独立编写。

## 3. 对无酷现行架构意味着什么

1. **本地统计应挂在播放服务，而不是 UI 轮询。** 当前真正持有 ExoPlayer 的是 [PlaybackService.kt](../android/app/src/main/java/com/cleartune/music/apple/PlaybackService.kt)，播放器状态只在 `AppleViewModel` 的 `playerListener` 与 300ms ticker 中同步到 UI。ViewModel 可能随界面销毁，继续依赖它会计漏后台／锁屏播放；应在 `PlaybackService` 的 ExoPlayer 上直接挂 `Player.Listener`（或自建会话器），按 `elapsedRealtime` 只累计 `isPlaying == true` 的真实墙钟，缓冲、暂停、焦点失去、错误不计，切歌先结算上一段，进程被杀最多丢一个短心跳。需处理切账号、单曲循环、自然结束与 seek。
2. **区分「真实收听时长」与「有效播放次数」。** 总时长可以是实际出声的净毫秒；排行榜若用「有效播放」门槛，应单独记录合格标志，并在界面解释口径，避免用次数×整首时长冒充真实时长。AuraPlayer 只把合格播放记入档案；md3Music 则所有段入库再按 `valid` 汇总，两者取舍不同，无酷应明确自己的口径而不是混合。
3. **现有「最近播放」不够做统计。** `LibraryData.recents` 只在开始出声时记一次时间与次数，最多 80 条，存于 `SharedPreferences` 的 `library_v1`，没有每段时长、播放区间或跨天分布。可继续保留它作为 UI 快捷列表，但新统计要用独立、可增长的本地存储（SQLite/独立文件），按日聚合或按段落盘，并设置保留策略和「清空听歌记录／不记录本机统计」开关。不要在每次 300ms tick 写盘。
4. **账号歌单必须和本机资料库分域。** 当前 `LocalPlaylist`/favorites 是设备本地 UUID 和本地数据，[LibraryScreen.kt](../android/app/src/main/java/com/cleartune/music/apple/LibraryScreen.kt) 明确写「资料库保存在此设备…不会上传到酷狗云端」。因此云歌单应是新的 `Remote AccountPlaylist` 类模型与新 UI 区（如资料库内「本机资料库」与「酷狗账号」两区，或独立个人页），**不能把 `LocalPlaylist.id` 发给上游，也不能把云列表悄悄写回 `library_v1`**。分期只读时，云歌曲上的本地红心仍只代表本机喜爱；若不展示云端收藏状态，就不要把本地红心伪装成已同步。
5. **读取层工作量中等，卡点只在身份与字段。** [KugouTransport.kt](../android/app/src/main/java/com/cleartune/music/apple/embedded/KugouTransport.kt) 已有标准版 Android 签名、默认参数、Cookie 与会话合并；[EmbeddedBackend.kt](../android/app/src/main/java/com/cleartune/music/apple/embedded/EmbeddedBackend.kt) 提供加密恢复的登录会话、`requestCookie()`、`call()`、统一失败映射；[KugouNormalize.kt](../android/app/src/main/java/com/cleartune/music/apple/embedded/KugouNormalize.kt) 可复用文本、封面 `{size}` 归一。只读歌单所需的是新的账号端点、独立模型和解析器，不需要照搬参考项目的 Rust/Flutter 服务。相反 `user/grade/info` 需要 lite 的独立 appid/签名/RSA 公钥及 `text/plain` 请求形状，CSCC 更是多段会话加密上报，均非现有签名器直接可得。
6. **歌单写入的隐性成本远高于读取。** 除新端点外，需引入歌曲身份表（当前 `Song.audioId` 在归一化时会在 `album_audio_id/mixsongid/audio_id` 间取第一个，不足以承担写协议；也不保存歌单记录 `fileid`）、乐观锁／版本、挂起操作日志、幂等键、超时未知结果的回读对账、跨设备并发失败提示、删除保护和云端延迟期间的乐观 UI。参考项目这些代码体量与注释反复修 bug 的程度说明它应是独立专项，不能作为「接个收藏页」的附带赠品。

## 4. 建议的分期与验收口径

### 第 0 阶段：只读协议探针（先验证，后写 UI）

用无酷当前真实登录会话、在临时探针内按标准 profile 只读调用，不记录原始响应体、token、cookie、签名 URL，只落脱敏数值／字段存在性：

1. `/user/playlist`（完整翻页）：是否返回 `data.info`、条数、`total_ver`；确认 `is_def`、`type`、`source`、`listid`、`global_collection_id` 的实际取值与系统「我喜欢」定位。无酷专用身份是否接受是**未验证项**，不能用 md3Music/Sonify 的成功代替。
2. 以系统「我喜欢」的 `listid` 请求 `/playlist/track/all/new`：确认 `count/info/sort/fileid/mixsongid/album_id/hash/timelen` 等字段能映射到现有 `Song`，分页是否完整、排序如何、无版权歌曲是否仍出现在列表中。只读列表与能否播放是两件事，播放仍由现有取流权益决定。
3. `/user/grade/info`（仅查询，不带 `d_sec/diff_sec`）：在 lite v2 签名下是否能拿到 `d_sec/p_grade/p_current_point/...`，以及失败时是什么业务码。若身份不兼容、字段缺失或值恒零，就如实不展示这类卡片，不改造 token、不绕过。
4. 可选诊断 `/user/history` 与 `/user/listen`，只用于确认本账号是否也存在空／旧快照；不作为第一批依赖。

探针只读、可丢弃，不进入交付源码和最终 APK；真实账号数据只在内存中用于脱敏计数，若形成证据只保存白名单摘要。

### 第 1 阶段：本机听歌档案（推荐先做）

- 播放服务内计时并持久化；初期只存统计必需字段（时间、歌曲稳定标识、曲名／歌手／专辑、实际播放毫秒、完成标志），不保存音频 URL。
- 首版 UI 控制在少数高价值指标：今日／本周／本月真实听歌时长、有效播放次数、常听歌曲与歌手，以及「自 YYYY-MM-DD 起在本机记录」说明。热力图、时段偏好、月度报告可在数据积累后加，避免为动效堆功能。
- 游客与离线可用；登录切换不清除本机历史，若需按账号查看则明确归属。提供关闭记录、清空本机统计；数据仅存在 App 私有目录。统计功能失败绝不影响播放。
- 验收：暂停／缓冲／seek／切歌／单曲循环／后台锁屏／进程被杀各有可复现口径；数值一致性用纯函数单测与合成时钟夹具；设备实测后可显示「本机记录」，不得显示「官方累计」。

### 第 2 阶段：酷狗账号歌单只读区

- 完整分页读取，不把第一页当全部；若未取完，明确显示「已载入 X / Y」，Y 缺失时只报已载入数量。
- 分组建议：「我喜欢」（系统 `is_def == 2`）、「我创建的歌单」（`type == 0` 且排除系统与专辑）、「我收藏的歌单」（`type == 1` 且 `source != 2`）。收藏的专辑与歌手可后续另设区，不混进歌单计数。
- 点击歌单再按其 `listid` 懒加载全部曲目，保持上游 `sort`；播放直接喂现有 `playQueue`，每首仍由现有链路核验权益／验证并取流。列表里的歌若无权播放、无地址或版权受限，按现有真实失败提示，不用别的音源补位。
- 缓存先仅内存且按账号隔离，退出登录／切换账号立即清空；不写明文个人歌单到 `library_v1`。错误、空列表、未登录、过期分别呈现，网络失败不能回退成本机数据冒充云端。
- 本阶段红心保持本地含义；更稳妥的是云歌单页不放会误导的同步红心按钮，待写入专项再统一。
- 验收：系统歌单按 `is_def` 不按名字；收藏与自建不混；专辑不混；订阅版用账号 `listid`；分页完整；排序按 `sort`；账号隔离；播放失败不绕过；脱敏单测夹具覆盖字段缺失／类型漂移。

### 第 3 阶段：可选写入与上报（本轮不建议承诺）

- 若用户明确要「无酷里点红心＝酷狗账号红心」，先决定本机喜爱是否保留双模式，并提供显式迁移/确认，绝不自动把历史本地喜爱上传。
- 写路径先只做一个最小且可回读验证的动作（例如向已有自建歌单加歌），不先做删除、改封面、排序等破坏性操作；必须建立挂起操作与云端回读对账，超时不能直接重试造成重复。
- 听歌时长上报单独立项并默认关闭；其稳定性不由客户端控制，不能承诺用户等级增长。任何设备标识／网络信息只用于必要协议且不落日志。

## 5. 最终判断

**值得做，而且产品价值最高的部分恰好也是最稳的部分：无酷自己的真实听歌档案。** 它直接满足「个人听歌时长、常听内容」的需求，不依赖私有接口，还能形成 Apple Music 式「为你精选」以外的个人记忆点。账号的「我喜欢」与收藏歌单则适合作为**第二个只读数据源**接入，让登录价值从会员核验、每日推荐扩展到账号资料库；但必须先用自己的登录态证明 `/user/playlist`、`/playlist/track/all/new` 与可选的 `/user/grade/info` 可用。官方等级／累计时长可以做克制、带来源与时点的只读展示，不应成为第一批的卖点或数据基础；账号写入与播放上报留到有明确产品需求的独立阶段。
