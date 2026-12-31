# 可行性与协议研究记录

> **最终更新（2026-12-17 晚）：已用真实 VIP 账号、按用户实际安装的官方 APK 11.3.2 核对并跑通 60 首。** 最终结论以本文「8. 实机复测与最终根因」为准。第 1–7 节保留了早期调研与当时尚未拿到真实账号时的判断；其中曾把另一条 `KG-Scene: vip` 推荐当成会员加赠，后经用户提供的官方 60 首截图逐首比对发现不符，已废弃并更正。

日期：2026-12-17（Asia/Shanghai）。范围：判断“登录会员后每日推荐显示 60 首而不是 30 首”能否实现，以及本 MVP 如何诚实处理。

## 1. 用户目标拆解

1. 原生 Android 酷狗第三方客户端，简洁、高颜值、可自定义，参考现有开源项目；
2. 不牺牲 UI，但不要像部分项目那样“功能堆叠”或外观固定；
3. 已登录且有会员时，每日推荐应比基础 30 首多拿到官方额外 30 首，而不是被第三方客户端限制在 30；
4. 不伪造会员/绕过付费（本项目约束）。

## 2. 参考项目观察

| 项目 | 定位 | 与本需求相关的发现 |
| --- | --- | --- |
| [MakcRe/KuGouMusicApi](https://github.com/MakcRe/KuGouMusicApi)（MIT，内置提交 `083ec6b…`，2026-12-17 查询仍是 main 最新） | Node.js 非官方 API | `everyday_recommend.js` 只向公开 `/everyday_song_recommend` 传 `platform` 与 cookie，没有会员加赠分支；其模块目录里有 `everyday_history` 等，但未实现 v11 官方客户端的“多听30首”特权流程 |
| [MoeKoeMusic](https://github.com/MoeKoeMusic/MoeKoeMusic) | Vue/Electron 客户端 | [issue #650](https://github.com/MoeKoeMusic/MoeKoeMusic/issues/650) 提到每日推荐只有 30 首；维护者在 #293 等说明推荐与切换来自官方手机版相关接口，但公开实现仍只取基础批次 |
| [BreezeMusic-Android](https://github.com/reneryi7/BreezeMusic-Android) | Kotlin Compose | README 写“完整 30 首桌面端对齐”；`HomeViewModel.kt` 注释“保持酷狗官方下发的完整 30 首原貌”，属于只实现公开批次的第三方参考 |
| [E-cells-Music](https://github.com/e-cells/E-cells-Music)、[Samoyed-Music](https://github.com/Samoyed0107/Samoyed-Music)、[KugouMusic.NET](https://github.com/Linsxyx/KugouMusic.NET) 等 | 其他第三方客户端 | 调研时未见可复用的“每日推荐+30首”会员特权协议文档；这也是最初误以为官方没有该能力的背景 |
| [kgka_Music_hl#64](https://github.com/umr-xiaomai/kgka_Music_hl/issues/64)、[AnhePlayer-Mobile#9](https://github.com/raclen/AnhePlayer-Mobile/issues/9) | 需求/问题讨论 | 用户希望额外加 30 首；另一个客户端曾只取 24 首后恢复到公开 30 首。均不是官方加赠协议文档 |

## 3. 早期本地游客探测

### 3.1 游客公开接口

2026-12-17 用内置 KuGouMusicApi 1.6.3 实测游客 `GET /api/daily`：`declaredCount=30,totalCount=30`，见 [live-guest-daily.sample.json](evidence/live-guest-daily.sample.json)。

### 3.2 只改分页/数量参数不会让公开接口变 60

对公开接口试过 `pagesize=60`、`page_size=60`、`page=2`、`limit=60`、`count=60`、`offset=30` 等游客参数，均仍为 `song_list_size=30,len(song_list)=30`。说明加赠不是公开接口的分页参数，而是另一条会员特权业务；当时没有真实登录态，无法继续确认。

### 3.3 登录与 VIP 核验

- 网关经官方二维码登录换取账号 cookie → 服务端不透明会话，App 不保存酷狗 token。
- 官方 `GET https://kugouvip.kugou.com/v1/get_union_vip?busi_type=concept` 返回顶层 `is_vip/vip_type/m_type` 与 `busi_vip[]`。本项目解析所有 `is_vip=1` 的有效产品；已过期产品不算，顶层 `is_vip=1` 且无有效产品时按真实 VIP 识别。

## 4–6. 早期阶段性方案（已被最终实现取代）

最初在“公开协议没有会员分支、未拿到真实会员登录”的限制下，项目实现了“上游实际返回多少就展示多少，不截断也不伪造”的状态机。真实 VIP 登录后复现出只返回 30 的问题，证明仅保证客户端不截断不够，必须找到官方加赠所走的真实业务接口。

> 保留的教训：不能因为公开开源实现没有某能力，就推断官方 App 也没有；也不能把“某个带 VIP 字样的其他推荐列表”直接当作官方每日推荐的加赠，必须用官方实际页面逐首核对。

## 7. 早期证据索引

- [server-tests.txt](evidence/server-tests.txt)：最终 17/17 通过（已更新为最终版）；
- [android-build.txt](evidence/android-build.txt)：最终构建记录（已更新）；
- [live-guest-daily.sample.json](evidence/live-guest-daily.sample.json)：早期游客公开日推响应；
- [apk-sha256.txt](evidence/apk-sha256.txt)：最终 APK 校验（已更新）；
- 最终真实会员证据见下节及 [live-member-daily-summary.json](evidence/live-member-daily-summary.json)、[screenshots/](screenshots/)。

## 8. 实机复测与最终根因（最终结果）

### 8.1 真实账号登录后的复现

用户本人在模拟器内用官方 App 扫码确认后，网关真实账号态：

- 官方 `/v1/get_union_vip` 原始数据：`is_vip=1`、`vip_type=6`、`m_type=1`、`user_type=13`、`user_y_type=13`，到期时间 2027-01-07。`busi_vip` 中概念版 `tvip/svip` 的 `is_vip=0`（已过期），当前有效的是标准 VIP。
- 旧网关 `GET /api/daily`：`totalCount=30, declaredCount=30, entitlement.status=member_bonus_missing`，界面“已核验 VIP，但上游只返回 30 首”。真实账号确认了问题存在。

### 8.2 以用户实际安装的官方 APK 为准

用户提供了实际使用的官方安装包 `base.apk`：`com.kugou.android`，**versionName 11.3.2，versionCode 11320**，SHA-256 `764fe7b295ecb6d51bcf1471589aa17337a5fa8a9c11a355a53b0c57e0efe9ca`。本地反编译仅做协议阅读，关键代码：

- `com.kugou.android.netmusic.discovery.dailybills.DailyBillFragment`
  - 公开 30 首之后，在列表底部提供会员权益入口：`this.av.setText("VIP尊享多听30首歌，点击添加")`；
  - 点击处理 `v()`：若当前特权页数据已多于 1 页，则提示“您已享受特权，明天再来吧”；否则调用 `new com.kugou.android.netmusic.discovery.dailybills.protocol.c().a(context, songIds)`；
  - 传入的 `songIds` 是当前列表 `((KGSong) arrayList.get(i)).h()` 的 long 值；对公开接口原始 JSON 核对为每首歌的 `mixsongid`（与 `album_audio_id` 相同，不是 hash，也不是较小的 `songid`）；
  - 响应成功后加入特权页并提示“添加成功，已尊享多听30首歌曲特权”，界面提示“您已尊享多听额外30首推荐歌曲的会员特权”，底部统计“共有60首歌曲”。
- `...dailybills.protocol.c`（及其父类 `...bills.special.superior.f.a`）
  - 请求 URL 配置默认 `http://everydayrec.service.kugou.com/everyday/api/v1/more`，POST JSON；
  - 请求体字段：`appid`、`clientver`、`platform="android"`、`clienttime`、`key`、`userid`、`mid`、`area_code`、`fakem`、`current_lists: [{ "songid": <公开30首的 mixsongid> }, ...]`，另有可选的 `client_playlist`；
  - `key = MD5(appid + appkey + clientver + clienttime)`；我们实测使用 `appid=1005`、`clientver=11320`、标准客户端 appkey 计算，官方接受并返回真实数据；
  - 响应解析：`status==1` 后读取 `data.song_list`，用与公开日推相同的 KGSong 解析，返回另一组 30 首。

### 8.3 真实账号受控对照

仅用用户本人已登录会话在内存中请求，不把 token/cookie 写入磁盘或输出：

| 请求 | 结果 |
| --- | --- |
| 公开 `everyday_recommend`（platform ios/android 等） | 30 首：Tonight、等一个晴天、别再等我…星空下的剪影，与官方截图前 30 首一致 |
| POST `http://everydayrec.service.kugou.com/everyday/api/v1/more`，`current_lists` = 这 30 首的 `mixsongid` | **30 首**：I Didn't Mean To、再一次拥抱、Wasted Love、雪中花、霞光、梦里白、Loving You、一曲水墨、碎梦一场、每当天空下起雨、勇敢的幸福、你的名字我的后半生、戏语花、未到来期、我们不谈亏欠、End of The World、铭记、奉送、逃、我们相遇没有错 (错的是我认真了)、至少吧、잠시 안녕처럼 (就像暂时分手)、如诗一般、小镇河畔、我爱的人走了、明明还爱着你、寒原轻舞 (大提琴)、一个人的城、失语记、彩色粉笔 |
| 对照用户提供的官方 App 60 首截图 | 后 30 首歌名、顺序 **全部一致**；底部“共有60首歌曲”；当前播放高亮《雪中花》也在该批次第 4 首 |
| 同账号同日再次 POST `/more` | 仍返回同一批 30 首、同一响应 `sign=e815438a9297513ad301a5ed4ed337e7`，对当天结果幂等 |
| 合并 | 公开 30 + `/more` 加赠 30 = **60 首，按 id 去重后仍 60，交集 0** |

**被废弃的错误尝试：** 曾从另一版本官方包（V22.0.0）的 `MemberEveryDaySongHelper` 找到 `KG-Scene: vip`，对同一推荐服务请求后得到另一组 30 首（道友 山高路远…夜阑灯花）。它在游客态也会返回泛推荐，并非用户官方每日推荐页的加赠列表；官方截图第二批实际是《I Didn't Mean To》等，两者完全不同。因此该方案及对应文案、截图、证据均已从交付中移除或替换，最终实现不再发送 `KG-Scene: vip`。

### 8.4 最终实现

- [server/src/upstream.js](../server/src/upstream.js)
  - `dailyRecommend` 保留公开接口原始响应中的 30 个 `mixsongid` 为 `moreSongIds`（仅服务端使用）；
  - `memberDailyRecommend(songIds, cookie)` 按 v11.3.2 `protocol.c` 构造 POST `/everyday/api/v1/more`：JSON 体含 `appid=1005`、`clientver=11320`、`platform=android`、`clienttime`、`key=MD5(...)`、真实 `userid/mid`、`area_code=1`、`fakem=""`、`current_lists=[{songid}]`；只标准化上游实际返回的 `data.song_list`，不生成歌曲。
- [server/src/app.js](../server/src/app.js)
  - `/api/daily` 先取公开 30 首并核验 VIP；只有 `verified && active` 才用当天公开 id 请求官方 `/more`；
  - 合并顺序：公开 30 首在前，`/more` 返回中与公开批次或彼此重复的歌曲去除后追加在后；
  - 响应 `memberBonus` 记录 `requested/delivered/declaredCount/date/source/error`；成功 `source="kugou-official-daily-more"`；
  - `/more` 失败时仍返回公开 30 首并标记 `member_bonus_unavailable`，可重试；若返回 0 首或少于 30 首分别落到 `member_bonus_missing/partial`，绝不用其他源补位。
- [server/src/entitlement.js](../server/src/entitlement.js)：成功/部分成功文案明确为“官方基础推荐 30 首 + 官方会员特权加赠 30 首”；新增 `member_bonus_unavailable` 与 `bonusError`。
- Android：首页/每日/我的同步为“会员特权加赠”并保留可重试的不可用状态；重建覆盖安装 APK，登录态保留。

### 8.5 最终实测结果与边界

- 最终运行网关 `GET /api/daily`（并 `refresh=1`）返回：`declaredCount=60,totalCount=60,items=60,uniqueSongIds=60,entitlement.status=member_bonus_received,baseReceived=30,bonusReceived=30,memberBonus.source=kugou-official-daily-more,error=null`。脱敏记录：[live-member-daily-summary.json](evidence/live-member-daily-summary.json)。
- 实机截图：[每日推荐 60 首](screenshots/daily-member-60.png)、[会员加赠筛选（官方那 30 首）](screenshots/daily-member-bonus-filter.png)、[权益卡](screenshots/member-entitlement-card.png)。
- 自动测试：`server` 17/17 通过，新增校验有效会员时把公开批次 30 个 id 传给加赠接口、正确分成基础/加赠、失败可重试、非会员/未核验/游客不调用 `/more`。
- 边界：官方 App 的特权入口需要用户点击一次“点击添加”；本 App 在官方核验有效会员后自动请求同一接口（同账号同日重复请求返回同一批，不重复领取不同内容）。只实测一个标准 VIP；其他会员产品能否/能拿多少以官方返回为准。若官方调整协议，界面会诚实显示不可用/缺失，不保证永久稳定。
