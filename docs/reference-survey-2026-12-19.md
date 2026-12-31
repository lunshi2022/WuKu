# 酷狗音源与第三方音乐客户端参考调研

> 调研日期：2026-12-19（Asia/Shanghai）。对象：用户列出的 11 个 GitHub 仓库，以及所附 Samoyed Music 致谢截图。
>
> **取证口径**：逐仓库浅克隆到 `tmp/research/refs/<owner>__<repo>`，只读核对源码与 README，未构建、未运行测试、未向酷狗或任何外部服务发请求。下文“实现/覆盖”只表示当前快照有对应代码路径，不表示线上当前可用、权益一定成功或测试通过。本文是技术选型参考，不是法律意见；未转录任何令牌、Cookie、签名盐或完整签名 URL。

## 0. 一页结论

1. **同技术栈里最直接的同行是 Samoyed Music。** 它和无酷一样是原生 Kotlin + Compose + Media3、进程内 OkHttp 直连酷狗、无外置网关，但功能面明显更宽：Standard/Lite 双服务、评论、MV、云盘上传、本地 MediaStore、下载发布事务、听歌识曲、DSP/HRTF/Freeverb 都有源码。它是单 Gradle `:app` 模块，约 1,380 个 Kotlin 文件、675 个测试文件，体量与维护成本远高于无酷。
2. **功能宽度最突出的另外两类**：时音（Flutter + Rust 本地引擎，跨 Android/桌面/车机取向，下载续传、标签、本地库、识曲、歌词舞台很全，但总体无开源许可证、多处分叉维护、凭证落盘）；VibeMusic（C#/.NET 11 + Avalonia，UI 与 SDK 分层、跨平台取向、评论/MV/云盘/下载齐全，但整仓无根 LICENSE，且有自动领取活动权益与风控试探逻辑）。
3. **其余仓库不能都当“完整酷狗客户端”比较。** MakcRe / NightDreamCN 是 Node/TS API 代理；Aurora-Nasa-1 是给 KMP/CPPlayer 用的 Rust 原生音源模块；QPlayer 与 Lazer 是纯 JS/Lua 插件；Mineradio 是已停更的 Electron 多源桌面播放器，酷狗只是一路源；Meliora 是本地优先的 Rust/GPUI 桌面播放器，在线侧只做了一部分；MoeTune 是自用型 Flutter 客户端，存在明确的凭证与权益反面模式。
4. **和酷狗官方的差距是结构性的，不是“少抄几个端点”。** 官方是服务与内容权利运营方，第三方只是调用可观察上游接口。第三方可以接近目录、歌单、歌词、播放、评论、MV 的表面体验，却拿不到官方推荐模型、版权供给承诺、权益稳定性、客户端长期兼容契约。部分参考项目的“自动领 VIP/升级/领奖”只是调用活动接口，不能当作稳定权益；无酷不应将其产品化为“永久 VIP”或绕过验证。
5. **和无酷相比，对方强在功能广度与部分工程深度，无酷强在模块边界、凭证边界、真实性规则与特定播放/歌词策略。** 无酷已有 4 个模块、Keystore 加密会话、不持久化签名 URL、冷恢复保持暂停、明确播放失败分类、KRC 整句可访问性。本次源码地图未见无酷有完整下载管理、本地音频扫描/标签库、评论、MV、云盘上传、独立 DSP/HRTF/EQ、识曲或跨端。最值得借鉴的不是某个源码文件，而是 **Samoyed 的协议/失败状态工程纪律**；最先该补的是对自研取流边界的脱敏回归，而不是继续加页面。
6. **两条必须先记住的红线**：Lazer 参考仓库的 `test/` 有疑似真实账号 token/userid 字面量，且运行时失败日志可能落盘含签名 URL/凭证的请求；MoeTune 源码内有固定设备/会话种子并绕过权益查询猜档。只作反面清单，不复制、不引用值；若那些是有效凭证，应由对应仓库维护者轮换并从历史清除。

## 1. 总览矩阵

| 项目（快照 HEAD 短哈希） | 真正形态 / 技术栈 | 酷狗怎么接 | 相对无酷的主要领先面 | 主要硬边界 / 不照搬 |
|---|---|---|---|---|
| VibeMusic `6bf0a42` | C# .NET 11 + Avalonia 跨平台完整客户端 | 进程内 `KuGouLiteSdk` 直连；概念版参数固定，签名/设备注册/取流在 SDK | 评论读写、MV、云盘/收藏/关注、歌单管理、下载与缓存、TinyDb 历史；SDK/UI 分层清楚 | 根目录无 LICENSE（仅 SDK 的第三方说明提 MIT 来源）；自动领 VIP、风控试探、Cookie 明文入 `music.db`、下载未复用加密流解密 |
| kugouMusic-api-cpplayer `0f7907e` | 给 KMP/CPPlayer 的 Rust `cdylib` 音源模块，不是播放器 | 进程内 JNI/类型化 Wire，宿主传会话，`ureq` 直连酷狗 | 类型化能力/错误/质量自述、设备标识落盘与失败节流、~211 个 Rust 测试声明 | 无 UI/播放器/下载/本地库；默认自动领取每日 VIP；由 md3Music Rust 提取改造；清单声明 MIT 但无根 LICENSE |
| MakcRe/KuGouMusicApi `083ec6b` | Node.js/CommonJS + Express API 代理，257 个公开模块 | Axios 直接访问公开/逆向协议端；调用方传 token/cookie | 端点字典、签名/设备辅助、评论/云盘/MV 等协议样本最全 | 不是客户端；部分日志/缓存/CORS 设计不适合接入生产；v5/v6 只透传原始响应，权益/试听/质量由调用方判 |
| NightDreamCN/KuGouMusicApi `206d98f` | MakcRe 的 TS/ESM/Hono/txiki.js 衍生重构，253 个公开模块 | 与 MakcRe 同源协议；目标无 Node 的单文件运行 | 静态注册表、GET-only 200 缓存、纯 JS/WASM 等运行时兼容思路 | 是 MakcRe 子集，缺 4 个最新评论模块；无新取流算法；`strict:false`、大量 `@ts-nocheck`；未逐接口联调 |
| 时音 ShiYin `36cfade` | Flutter UI + FRB Rust 本地引擎，多端完整客户端 | Flutter→FRB→Rust `reqwest` 直连；另有回环临时端口给音频适配器 | 曲库/榜单/FM/电台/歌单外链导入、KRC 三轨、识曲、EQ、下载 206 续传与标签、本地库 | 根无整体许可证（仅“学习、不商用”声明）；会话/令牌明文；外部歌单会访问网易云/QQ；自动领奖；大量 vendored fork；Rust 解压无上限 |
| QPlayer kugou plugin `312122e` | 运行在 QPlayer 的 JS 音源插件 | 宿主 `qplayer.call` 发 HTTP/加签/存凭据，直连酷狗 | 小体量直连、登录先校验再保存、KRC 长音/零时长/双语罗马音细节 | MIT；无独立 UI/播放器/下载/评论写入；单文件大、吞异常、部分明文 HTTP；版权署名与 publisher 不同 |
| Mineradio `649c787` | Windows Electron 桌面多源播放器，已声明长期停更 | Electron 内 Node 回环服务中的 `kugou-api.js` 直连；官网弹窗/Cookie | 会员核验 fail-closed、试听显式标记、账号隔离缓存回退测试、桌面沉浸体验 | GPL-3.0-only；KRC 未接（只有 LRC）；Cookie 明文文件、缓存签名播放地址；酷狗写操作很少；停更；不移植其源码 |
| lazer-plugin-kugou `64e4902` | 给 Lazer 的 Lua 插件，不是官方客户端 | 纯 Lua 自建签名直连酷狗网关，依赖宿主 http/crypto/storage | 搜索/推荐/FM/评论/收藏面宽、KRC→YRC 逐字与翻译模型分离 | README 写 MIT 但检出无 LICENSE 文件；测试脚本含疑似真实 token/userid；运行时日志落盘签名 URL/响应/请求；质量字段固定推断、宽松成功语义；不可复制 |
| Samoyed Music `37321b7` | 原生 Kotlin + Compose + Media3 Android 完整客户端 | 进程内 OkHttp 直连；Standard 与 Lite 分离建模，Keystore 会话 | 双后端、评论/MV、云盘上传、本地扫描、下载校验/MediaStore 定稿、DSP/HRTF/Freeverb、识曲、大量测试 | 仍是单 `:app`、16 万行级；原创代码 Apache-2.0，但品牌素材例外、包含 LGPL/GPL 依赖/移植；未跑测试不知现况；会员界面尚未接入；不是实时折射液态玻璃 |
| MoeTune `8f636d6` | 自用型 Flutter 客户端，约 41 Dart 文件 | Dio 直连；签名/AES/RSA 纯 Dart | FLAC STREAMINFO 校真实位深/采样率、CDN `backupUrl` 回退、音质诊断 | 根无整体许可证；硬编码固定设备/会话种子，登录与播放身份分离；移除 VIP 凭证并按档猜可取流、含网页通道；SharedPreferences 明文 token、允许 HTTP 明文；无 KRC、测试/功能少；只作反面清单 |
| Meliora `d536f5d` | Rust + GPUI 本地优先桌面播放器（前身 hummingbird） | 纯 Rust `meliora-core` 直连；默认纯本地构建，发布工作流开 `kugou` feature | 本地 SQLite/标签/封面/监听、Symphonia/CPAL/设备 EQ、HTTP Range 流播与预取缓存、KRC 解压 4MB 上限、LRC 回退 | 根 Apache-2.0 但 README 又写“禁止商用/仅供学习”，范围有张力；会话明文且签名 URL 会持久化；自动每日领奖/升级；在线仅扫码、歌曲搜索/榜单/日推/云歌单等部分；无评论/MV/云盘；gpui 非官方 shim + git 钉死 |

## 2. 分项目实现拆解与可借鉴点

### 2.1 VibeMusic（j4587698/VibeMusic）

- **怎么实现**：Avalonia XAML + CommunityToolkit.Mvvm；App 只负责页面/VM/本地库，业务经进程内 C# `KuGouLiteSdk`。SDK 是 KuGouMusicApi 概念版链路的 C# 抽取，不启动 Express；`KugouLiteClient` 合并设备与登录 Cookie、按 Android/Web/Register 签名，`HttpClient` 直发；账户接口需登录，取流前会自动注册设备。
- **覆盖深度**：扫码/短信/密码/微信/刷新等登录入口都有 UI/VM 调用；搜索、推荐、榜单、歌单、专辑、歌手、关注、评论读写、MV、云盘、收藏/歌单写操作、下载与边播缓存、TinyDb 历史/收藏。下载是按真实字节写文件，但未复用加密流解密，遇加密链接可能落盘不可播。
- **特别值得看**：SDK 与 UI/ViewModel 可独立测试、DTO 保留 Raw、登录异常先向服务端刷新确认且带冷却、缓存分层。自动测试主要是 SDK 的无网络假 handler 请求形状测试，App 本身没有自动化套件。
- **对无酷**：产品面比无酷宽，尤其评论/MV/云盘/跨平台；但整仓许可不明，且有自动领取概念 VIP、空验证码/模拟指纹试探风控、Cookie 明文入 SQLite 等实现。只独立借鉴 SDK 边界与失败确认语义，源码、素材、默认自动化副作用都不采用。

### 2.2 kugouMusic-api-cpplayer（Aurora-Nasa-1/kugouMusic-api-cpplayer）

- **怎么实现**：Rust 库，不是 C++ 播放器；以 JNI 暴露给实现了 KMP `kmp-sdk-v1` 的宿主。新版走 `NativeSession` 类型化 Wire，旧扁平 JSON/HTTP 只是兼容调试层。`src/request.rs` 直连 `gateway.kugou.com`，设备 dfid 懒注册后写 `device_info.json`，凭证由宿主会话传入，不落登录 Cookie。
- **覆盖深度**：类型化接口有目录搜索/详情/榜单/FM/相似/心动、歌单/云盘/喜欢写入、评论读和楼层/发表/删除、扫码/短信/密码登录；播放取 `/v5/url` 并实测档位，无 URL/需购买返回 403 或 502；类型化歌词主要回 LRC。旧模块可解 KRC，但类型化层未返回逐字字段，模块本身不播放。
- **对无酷**：比无酷数据层多的是“类型化能力与错误是契约”的纪律、质量真实验证、宿主/音源分离思想。它默认 `auto_daily_vip` 为真，查询账号会尝试上报听歌/领取升级；此副作用、旧新接口混堆和未实测移植规则不学。模块无 UI/下载/本地库；无酷端内完整链路更完整。

### 2.3 MakcRe/KuGouMusicApi

- **怎么实现**：`module/` 261 个 JS，其中 4 个内部文件，共 257 个公开模块；`server.js` 动态扫描注册 Express 路由。`util/helper.js` 集中各平台签名盐/参数排序/MD5，`util/request.js` 统一合并 cookie/设备参数、签名、请求；SM/设备注册等还使用 RSA AES 会话与模拟轨迹。
- **取流重点**：`/v5/url` 将 hash 小写，用通用签名与 encryptKey，`free_part` 只是上游试听语义；`/v6/priv_url` 用 tracker 参数、`vip_token`，其算法按原始 hash 与独立 tracker key 计算，经 gateway + x-router。两模块只返回原始回包，不负责权益、试听辨别或降档。另有 `song_auth*` 实验路径。
- **覆盖与风险**：端点字典极广，包含账号/概念版/评论/云盘上传分片/MV/长音频/AI/场景等，远超无酷当前 UI 所需。无法直接当质量真值：统一 HTTP 层把 status=0/error_code 非零笼统变 502；有 `ssa-code` 模拟行为指纹；CORS 放行带凭证 Origin，日志会记 URL/错误体，默认缓存范围过宽，避免直接暴露到公网。
- **对无酷**：本地 `server/vendor/kugou-api` 已与它当前 HEAD 一致，**没有新的 vendored 补丁可合并**；后续扩评论/云盘/MV时优先查该 MIT 字典，再独立 Kotlin 实现。尤其需要借此复核无酷自研 v6 差异，见 §4。

### 2.4 NightDreamCN/KuGouMusicApi

- **怎么实现**：明确基于 MakcRe 1.6.3 的 TS/ESM/Hono 移植，253 个公开模块，是 MakcRe 的真子集，只少了最新 PR 的 4 个评论模块，无 NightDream 独有的新增公开路由。静态生成注册表，内嵌依赖/静态页，面向 txiki.js 单文件运行；签名算法与密钥体系仍来自 MakcRe。
- **价值**：Hono 精确路由、仅缓存 GET 最终 200 的 120 秒内存缓存、无 Node 单文件运行、cookie 多值/响应兼容性记录，可作工程语义参照。TS 类型约束并未落实（`strict:false`、不少 `@ts-nocheck`），作者也只对拍代表接口/原语；没有新播放协议或线上可用性证明。
- **对无酷**：它不提供新的取流算法，不能替代内嵌 Kotlin，更不应作为运行时依赖。可用来对照跨运行时行为、看其兼容性文档；无酷已有更明确的试听拒绝、9 档索引与错误映射，反倒是自研分支需要核对参考语义。

### 2.5 时音 ShiYin（bamboostrip/shiyin-music）

- **怎么实现**：Dart UI 经 `RustApiClient`/FRB 调本地 Rust `kugou_engine`，Rust 内 `reqwest` + 会话直接签名请求；Android 播放用 just_audio/audio_service，桌面用修补版 media_kit/libmpv，部分播放适配器会开 127.0.0.1 临时回环端口给 `audio_service` 桥接。没有外置远程网关，但“无后端”不等于全进程零本地端口。
- **覆盖深度**：歌曲/艺人/专辑/歌单/热搜/联想、日推/FM/推荐卡/新歌/榜单/电台、歌单 CRUD、歌词 KRC/LRC、下载三并发 `.part` + 206 续传、校验后按编码写 ID3v2.3/FLAC Vorbis/封面、桌面本地库与车机蓝牙歌词、PCM 识曲、均衡器。评论只有读，MV 与云盘上传/删除未在用户侧实证。
- **风险与取舍**：根无 LICENSE，只准学习交流的声明不是开源许可；会话 token/t1/session 写 SharedPreferences 和 Rust JSON 明文；KRC 解压无上限；歌单外链会直连网易云/QQ；多处分叉和 vendored 包；自动领奖励并依赖活动资格。对无酷可借 KRC 模型/下载事务/本地库思路，不能复制代码或带入这些副作用与第三方隐私面。

### 2.6 QPlayer 酷狗音源插件（Ink-Stained-Clouds/qplayer-kugou-plugin）

- **怎么实现**：小型 MIT JS 插件，依赖 QPlayer 宿主的 `qplayer.call` 网络/加签/存储/凭据接口；无内置 SDK、代理或浏览器。搜索/专辑/歌手/榜单用公开 HTTP 域名，取流优先签名 `/v5/url`；扫码后轮询，Token 登录先请求云歌单验证再 `credentials.put`，退出清除。
- **覆盖**：歌曲/专辑搜索和详情、歌单/歌手、推荐、个人云歌单/资料、KRC/LRC；VIP 无权限会返回试听并标记 `trial`（未线上实测）。无歌单写、评论、FM、短信登录或离线下载。`src/krc.js` 对长音、零时长词、双语/罗马音的逐字合成较细。
- **对无酷**：可独立借鉴“先验证后保存”和 KRC 多轨词处理细节；已有原生 Kotlin 数据层无需引入宿主/RPC/插件架构。注意 MIT 文件版权署名与清单 publisher 不同、大文件吞异常、旧明文 HTTP，不直接搬运。

### 2.7 Mineradio（XxHuberrr/Mineradio-paused）

- **怎么实现**：Electron + Node 桌面多源播放器，主进程加载自己的 Node 服务并绑回环；酷狗只是 `kugou-api.js` 适配源。H5 `/play/songinfo`、移动 `getSongInfo`、网关 `/v5/url` 多路尝试，先查 `vip.kugou.com` 再查网关；登录用酷狗官网弹窗隔离分区取 Cookie 或手填，本地回环接口把 Cookie 写纯文本文件。
- **覆盖与边界**：搜索、猜你喜欢、云歌单/红心/加歌、会员校验、多档取流/Range 代理；未见歌单建删、离线下载，KRC 没接，歌词只有标准 LRC。会员判断 fail-closed、试听显式标记、按账号隔离缓存的回退测试值得读；Cookie 明文、签名 URL 短期缓存、GPL 代码和停更 Electron 栈都不适合照搬到 Android。仓库还保留仿冒官网提醒，我们已在记忆里沿用其“只认官方入口”的警示。

### 2.8 Lazer 酷狗插件（VincentZyu233/lazer-plugin-kugou）

- **怎么实现**：纯 Lua、给 Lazer 宿主用的第三方音源插件；自建签名直连网关，用宿主 http/crypto/storage。扫码状态机与短信验证码登录俱全，会话写宿主 `kg_session`；支持搜索/推荐/榜单/FM/用户歌单/红心收藏/评论读取/KRC。
- **关键风险**：README 宣称 MIT 但检出树没有 LICENSE 文件；6 个已跟踪 Python 探针脚本含同一套疑似真实 token/userid 字面量，测试加密 JS 也有复制样例。应用失败时日志包含完整签名 URL、请求体或含凭证响应，写入可持久化 `debug_logs`，退出只清会话不清日志。取流偏宽松：有地址就按固定码率标档，未验证试听/会员字段；部分收藏调用失败仍可能返回成功。
- **对无酷**：只能把推荐/FM/评论/OpenAPI 路径作为待独立验证的线索；不复制源码/探针/密钥，不接短信登录，不采用“有 URL 即成功”的弱语义。其代码也提醒我们：日志与埋点必须在入口脱敏，调试开关不能落盘敏感响应。

### 2.9 Samoyed Music（Samoyed0107/Samoyed-Music）

- **怎么实现**：单个 `:app` Gradle 模块内按 `core/data/feature/playback` 分层，原生 Compose/Media3；同一进程对 Standard 与 Lite 分别设请求配置/签名/授权策略。请求档案声明 appid/clientver/签名 profile，会话用 Android Keystore AES-GCM 保存。播放取流并非“一个 `/v5/url` 函数”：Standard 登录态有 `/v1/user_verify → /v1/authorization → /v5/url` 的逐曲授权、失败/重授权/会话代际处理；Lite 有独立免费、VIP、短路径解析。
- **功能深度**：生产主页并行拉专辑/新歌/今日歌曲/推荐歌单；歌曲/歌手/专辑/歌单/视频搜索和详情、榜单、评论楼层、MV 多编码与下载、本地 MediaStore、下载分片事务/校验/MediaStore 定稿、私有云盘读与上传、KRC/LRC、DSP/HRTF/Freeverb、KGM 随机读、识曲均有代码。**注意**：会员资料/绑定页写着“会员状态未接入”，与底层权限解析是两回事；测试/真实响应证据存在，但本次没有运行，不能称全量稳定。
- **工程取舍**：优势是协议变体、失败状态、脱敏回包回归和播放/下载状态机做得重；代价是约 680 个主源码文件/16.7 万行、巨型导航与数百测试，长线维护/交接成本高。原创代码 Apache-2.0，但品牌素材另有范围、部分 OEM 歌词与通知代码是 LGPL/GPL 体系或移植；不能把“整仓 Apache”理解成素材/依赖都可随意搬。界面是 Soft Material/乳白浮层/抽取封面色调的渐变，不等同无酷的 Backdrop 实时折射。
- **对无酷**：最值得学的是**把权限、档位、错误、会话代际建模成明确契约，并用脱敏真实回包测试**，以及下载“私有暂存→校验→系统媒体库发布”。不建议学 16 万行单体或复制 UI/素材/许可复杂代码；无酷当前多模块、冷恢复策略、隐私边界与既定主页美学更聚焦，但功能与测试厚度确实落后。

### 2.10 MoeTune（3884634611-cloud/moetune）

- **怎么实现**：约 41 个 Dart 文件、9,500 行的小型自用 Flutter 客户端；Dio 直连，签名 MD5、AES-CBC、裸 RSA/OAEP 纯 Dart 实现。根无 LICENSE，仅 vendored audio_service 有 MIT。
- **严重反面模式**：`lib/net/kugou_signed.dart` 硬编码固定设备/会话种子（含用户标识、令牌类数据），未登录也回退；`bestURL` 明言不查权益，按 Hi-Res→FLAC→320→128→试听/网页猜档，VIP 凭证在持久化前被移除；token/userid 以普通 SharedPreferences 保存、清单允许明文流量。它所谓 Hi-Res 24bit 并非已核实权益，只按回包 hash/FLAC 头修正展示/诊断，不可据此称可合法取高解析音质。
- **可看的技术点**：FLAC STREAMINFO 真实位深/采样率二次校正、`backupUrl` 失败换 CDN、音质诊断卡片、横屏沉浸布局只是 UI 细节。功能缺 KRC、评论、MV、识曲、云盘、歌手/专辑详情；所谓本地库没有扫描设备音频；测试为空；更新器会拉 GitHub release APK 并引导安装未知应用。
- **对无酷**：这是反向检查清单：绝不能有内置固定会话种子、权益绕道或明文凭据。若要吸收，仅独立实现“按真实回包/文件头纠正实际档位并诊断”，且仍以官方权益核验为前置。

### 2.11 Meliora（li-ming1/meliora）

- **怎么实现**：Rust workspace + GPUI 桌面前端；`meliora-core` 的在线源 trait 注册酷狗，`KugouClient` 用 `reqwest` 直发，支持 Android/Web 签、随机新设备身份、QR 登录。默认可纯本地构建，发布 workflow 开 `kugou` feature。
- **强项**：本地 SQLite 索引、lofty 标签与封面、notify 监听、Symphonia/CPAL/Rubato EQ/ReplayGain、HTTP Range 流播与预取/LRU 磁盘缓存、KRC 解压上限 4MB、LRC/侧车优先和字级高亮。下载三并发 `.part`、校验后写标签/封面/LRC。
- **边界**：声明 Apache-2.0 但 README 写禁止商用/仅供学习，解释有张力；在线只扫码，能力集中于歌曲搜索、榜单、日推和账号云歌单/红心/下载，未见在线评论、MV、云盘。会话明文写 `kugou_session.json`，**签名音频直链还会写 `kugou_stream_map.json`**；早期请求错误日志有原始 URL 路径；登录/启动自动调用每日 VIP 领取和升级，30 分钟内存 URL 缓存虽短，磁盘 map 仍违反无酷不存签名 URL 的边界。
- **对无酷**：最值得借鉴本地库/标签/DSP/Range 预取架构和 KRC 解压限额/回退设计（独立实现，不搬 GPUI/Rust）；不要采用自动领奖、签名直链落盘、明文会话。

### 2.12 关于所附截图

截图对应 Samoyed README 的 **Open Source / Development & Design Tools / AI-assisted Development** 致谢段，当前仓库 README:207-268 与 `THIRD_PARTY_NOTICES.md` 更完整。它说明：

- 不是“宣称接入 11 个参考项目”；被致谢的 KuGouMusicApi、KugouMusic.NET、TuneWeave、kugouapi 等是协议/实现研究参考；SuperLyricApi、ColorOS providers、HyperNotification 等有实际代码/依赖关系，且许可各异；WebCodex/Figwright 是开发工具不随 APK 分发。
- 公开承认 ChatGPT/Codex 与 Gemini 参与架构、UI、功能、测试和审查，由人工负责产品决策与验收。这解释了它为何体量与测试量特别大，也提醒我们：**只能按源码、测试与线上证据判断，不能按工具品牌或代码量背书质量**。其开放署名/许可清单做法值得无酷文档学习。

## 3. 与酷狗音乐官方客户端的差距

以下按结构比较，不声称覆盖酷狗当前每个版本的全部功能；官方产品迭代会变化，第三方接口也会随风控/版本失效。

| 维度 | 官方酷狗客户端 | 这些第三方项目 / 无酷所处位置 |
|---|---|---|
| 服务与权利来源 | 自有账号、支付、会员权益、广告/活动、推荐、版权授权一体 | 全是非官方消费者；账号仍由官方核验。仓库自称“官方插件”不能证明合作；Samoyed/无酷等均应保留非官方声明 |
| 曲库与推荐质量 | 服务端掌握完整曝光、排序、画像、AB 与商业化策略 | 第三方只能镜像若干榜单/日推/推荐卡端点；拿不到官方主推荐模型与全量实验，内容可能缺、变或需登录 |
| 播放与音质 | 权益与客户端/设备协同，全链路可调 | 第三方依赖 `/v5/url`、tracker/v6、授权接口等可观察协议。能播的档位取决于账号/版权/风控；项目中的“领奖/升级”不是稳定会员，猜档/网页兜底更不可靠。无酷只展示真实核验结果 |
| 内容与社交生态 | 评论、歌单、云盘、电台、视频/MV、演出/商城等完整闭环 | 头部参考已覆盖评论、MV、云盘上传、识曲等很多表面能力，功能可以接近；但同步可靠性、治理与长期兼容无法等同官方。无酷目前只做其中一部分 |
| 音频体验 | 官方可整合平台音效/设备生态，量产调优与资源充足 | Meliora/Samoyed 证明个人项目也能做 DSP/HRTF/混响/本地库；无酷目前没有这类实现，UI/动效是另一条独立优势，不能拿动效替代音频能力 |
| 稳定性和安全 | 官方客户端与接口共同发布，有账号安全/恢复/支付体系 | 第三方依赖逆向或公开旧接口，随时改签名/风控/字段。各参考内部也会留下自动领奖、风控对抗、明文落盘等债，不能以“能取流”当可持续产品能力 |

**结论**：在“曲库供给、权益可靠、平台整合、跨端连续性”上，任何第三方与官方都有代际差；在“原生轻量、特定交互、可定制歌词/本地库、无外置网关”上，第三方可以做出官方未必提供的局部体验。无酷应追求“真实、精炼、可信的第三方客户端”，不是宣称替代官方或靠活动脚本伪造完整会员。

## 4. 与无酷 2.7.0 的差距、优势与优先级

### 4.1 无酷已确认的现有筹码（据项目记忆与本地源码）

- **架构**：`:app` + `:core:model` + `:core:data` + `:core:designsystem` 四模块，`minSdk 34`；数据层的 `EmbeddedBackend` 对外只经 `AppleStore/API/ListeningArchive`，没有外置网关/端口。相对 Samoyed 单模块、VibeMusic 整仓许可不明、时音 vendored 分叉，无酷的边界更清晰。
- **数据真实性**：日推基础 30、只有有效会员核验才请求加赠，给多少展示多少；播放失败拆 `PLAYBACK_VERIFICATION_REQUIRED`、`PLAYBACK_NOT_ENTITLED`、通用源不可用等；不绕过验证/权益（`EmbeddedBackend.kt` 错误分类及解析）。历史 2.2.0 真实账号验证过 128/320/flac `/v5/url` 完整文件，本轮未重新联网。
- **隐私/持久化**：`cleartune_upstream_vault` 由 AndroidKeyStore AES-256-GCM 加密；播放检查点不保存签名 URL，2.5.1 起冷恢复一律暂停，只重建队列，用户点播放才重新授权。对比 VibeMusic/Meliora/MoeTune/QPlayer/Lazer 的明文或直链落盘，这是应坚持的差异点。
- **界面与歌词**：原暖色 FluidBackdrop + 五栏 + 新液态底栏/迷你播放器，保留用户明确要求的原主页；KRC/LRC、逐词舞台、拖动暂停跟随/点句 seek、整句可访问性语义、首行错误标题卡过滤、系统移除动画优先于 App 开关。Samoyed 虽也有 KRC，但不是相同 Backdrop 交互；不要因对方功能多而重启被否决的夜幕主页。
- **个人档案**：`EmbeddedAccount`/`PersonalCenter` 已有官方等级/听歌时长/排行与本地真实出声档案分区、云歌单创建/加删/收藏同步等，不把本机统计冒充官方全量。不要周知 Samoyed 功能列表后误以为无酷没有个人听歌档案。

### 4.2 无酷当前明显落后或空缺的面

| 缺口 | 对照项目 | 价值判断 / 建议 |
|---|---|---|
| 没有受管的离线下载：`.part`/续传、校验、标签/封面、Android MediaStore 定稿/失败恢复 | Samoyed 最完整，时音/Meliora 可看续传与标签 | 若产品要离线，优先学 Samoyed 的事务边界与时音/Meliora 的字节校验；只在真实权益允许范围内，下载与解密/标签分层，不存直链、不学 Vibe 直接落盘密文 |
| 无本地音频扫描/导入/标签/内嵌封面歌词库 | Samoyed MediaStore、时音、Meliora、VibeMusic | 与无酷“在线优先”路线不同，是可独立立项的大功能；先定隐私权限、标签解析和歌单合并规则 |
| 无评论读写、MV 播放/下载/收藏 | Samoyed、VibeMusic、Lazer/QPlayer（只读评论）、Meliora 缺 | 端点字典可看 MakcRe/Samoyed，先做只读评论/MV，再评估写入的账号副作用、审核与降级；不要照搬 Lazer 宽松成功 |
| 无云盘上传/删除/分片 | Samoyed、MakcRe 协议完整，Vibe 部分，Meliora/时音缺用户侧上传 | 属重写操作与存储/凭证风险，优先级应低于取流/离线；如做必须有明确用户确认、取消/恢复、脱敏日志 |
| 无独立标准/Lite 双后端切换与逐曲授权状态机 | Samoyed；无酷已有部分 Lite 账号端点，但主 profile 是标准 1005 | 不急着做模式切换；先把同类“授权证据—当前会话代际—可播放档位—错误”结构化，避免散落字符串分支 |
| 无 DSP/HRTF/混响/EQ、识曲、KGM 随机读取等 | Samoyed、Meliora、时音、VibeMusic | 这些是另一个能力面；若要扩展，先选一项并核对数据/算法许可、音频管线兼容与耗电；不因对手功能表长而全景铺开 |
| 自动化与协议回归厚度不足 | Samoyed 675 测试文件、cpplayer ~211 Rust 测试声明；无酷 v2.7.0 为 25 项 JVM 测试 | 数量不是目标，但应按“真实脱敏回包→解析/失败/权益→resolve→队列/恢复→隐私不落盘”补关键回归。本轮未运行任何参考测试 |
| 页面仍在 `:app`，尚无 `feature:*`；只有 Android 4 模块，无平板/桌面/车机 | 时音/VibeMusic/Meliora 跨平台；Samoyed 也是单模块 | 无酷的多模块已领先于不少对象，下一步按收益拆 feature，而非为对齐别人重写跨端或采用 Flutter/Rust/Electron |

### 4.3 最优先的协议核对项：自研 v6 分支与 MakcRe/NightDreamCN 不等价

本轮静态对照发现，无酷 `android/core/data/.../EmbeddedBackend.kt` 的 tracker 分支与 MakcRe/NightDreamCN 公开语义有差异：

- 参考 `v6` 输入使用原 hash 计算资源与 tracker key、经 `gateway.kugou.com` 加 `x-router`；无酷在进入 tracker 前先小写并在 resource/trackerKey 沿用。
- 无酷在存在 `vip_token` 但 `vip_type` 为空/0 时补 `vip=6`；参考默认 0。
- 无酷直连 `tracker.kugou.com/v6/priv_url`，并对随机 dfid 的覆盖策略也与参考 cookie 优先不同。

项目记忆已记录：**带真实 `vip_token` 的 v6 成功分支一直未实测**，当前稳定证据是标准 profile `/v5/url`。因此这里不是“立刻改成参考”，而是把它列为后续真实权益账号（只记数值/阶段）回归的最高优先核对项；继续拒绝试听/验证/权益异常，不打印签名 URL、token、cookie。其余 /v5 降档、实际码位反推、错误映射比参考库的透传层更完整，不应降回弱语义。

## 5. 建议的复用次序与禁区

### 5.1 可以花时间的方向

1. **先精进可信播放与测试**：参考 Samoyed `KugouRequestProfile`/授权策略和 cpplayer 的类型化失败边界，给无酷现有 resolver 做数据驱动 JVM 回归夹具（全部脱敏合成/公开结构，不放真凭证）。核对 v6 差异，记录可复现错误码/档位/是否试听，保持隐私。
2. **如要追赶功能，按用户价值排**：离线下载/校验/本地库 → 只读评论/MV → 音质诊断/真实位深展示 → DSP/EQ/识曲 → 云盘写入。每项独立设计、独立验收，不照抄别人产品结构或视觉；Samoyed 只作行为/测试参考，不搬品牌素材、Soft Material/夜幕封面墙或 LGPL/GPL 代码。
3. **协议扩展查字典**：先查已是 MIT 的 MakcRe 模块和公开结构，再用独立 Kotlin+kotlinx/org.json 现有栈实现并做真实/脱敏验证；NightDreamCN 只借工程边界，cpplayer 只借类型化契约思想，不需要引入 JS/Rust 运行时或宿主插件机制。
4. **隐私/错误体验可倒逼横向改进**：Lazer/MoeTune/Meliora/VibeMusic 的教训可作为测试：签名直链不得进 SharedPreferences/JSON/DB/日志/崩溃报告；调试日志统一脱敏；错误不能伪装空成功；只展示已核验权益与真实码率。
5. **文档与过程**：学 Samoyed 在 README/THIRD_PARTY_NOTICES 区分“运行依赖、源码移植、仅协议参考、开发工具、AI 辅助范围”，比截图里的笼统致谢更可审计；无酷已有 AGENTS、证据目录与许可证，以后新增参考继续登记快照和取舍。

### 5.2 明确不采用的模式

- 不用自动每日领取 VIP/升级/上报听歌来制造“扫码即 VIP/长期完整音质”；不把活动结果当核验权益，不绕过播放验证、不伪造票据。
- 不做验证码/设备指纹绕过、空验证码试探、批量随机设备；不把风控对抗、SSO 模拟轨迹、硬编码会话种子/固定账号凭证放入 App。
- 不落盘明文 Cookie/token、签名音频 URL、含凭证请求体/完整响应；不将签名 URL 短期缓存当可忽略（无酷规则是永不持久化/不记录/不回显）。
- 不照搬 VibeMusic（许可不明）、时音（无整体许可/多处分叉）、MoeTune（无许可/权益绕道）、Mineradio（GPL/停更）、Lazer（无 LICENSE 文件/疑似真实凭证）。Samoyed 是 Apache 原创代码但品牌素材/第三方依赖要逐项看 NOTICE；MakcRe/NightDreamCN 是 MIT，仍保留版权声明并独立适配；QPlayer 是 MIT 但署名归属需厘清。
- 不给无酷引入电脑网关、外部 API 服务、Flutter/Rust/Electron 重写或用户未要求的夜幕主页改版。

## 6. 快照与证据索引

本地浅克隆位于 `tmp/research/refs/`（研究草稿，不是交付物；含第三方源码/测试夹具，不打包、不提交其中任何凭证）。需要复核时以以下提交为准：

| 本地目录 | 上游 | 提交 | 作者标注提交日期 | 许可证据 |
|---|---|---|---|---|
| `j4587698__VibeMusic` | j4587698/VibeMusic | `6bf0a42b569f8d0eeab08eab716e26c8b4eaf645` | 2026-12-19 | 根无 LICENSE；仅 `KuGouLiteSdk/THIRD-PARTY-NOTICES.txt` 说 SDK 移植来源 MIT |
| `Aurora-Nasa-1__kugouMusic-api-cpplayer` | Aurora-Nasa-1/kugouMusic-api-cpplayer | `0f7907e9e92230799c403b2a1b8b654471f956f9` | 2026-12-17 | `Cargo.toml` 声明 MIT；检出无根 LICENSE |
| `MakcRe__KuGouMusicApi` | MakcRe/KuGouMusicApi | `083ec6b189037e35ec402830fa3d31d7089c85fb` | 2026-12-17 | MIT `LICENSE`；版本 1.6.3 |
| `NightDreamCN__KuGouMusicApi` | NightDreamCN/KuGouMusicApi | `206d98f5121b6bebbac2a9edf98f3a7c32349584` | 2026-12-15 | MIT `LICENSE`（MakcRe + NightDreamCN 版权）；包私有 |
| `bamboostrip__shiyin-music` | bamboostrip/shiyin-music | `36cfaded4a4fb0e33724a0a1c5afe2a60e9b0985` | 2026-12-15 | 根无 LICENSE；README 非正式“仅供学习、勿商用”；部分 bundled package 各有许可 |
| `Ink-Stained-Clouds__qplayer-kugou-plugin` | Ink-Stained-Clouds/qplayer-kugou-plugin | `312122eec3b0fa954379fccdd938b0ce74cbdb71` | 2026-12-15 | MIT `LICENSE`，署名 TIMER-err |
| `XxHuberrr__Mineradio-paused` | XxHuberrr/Mineradio-paused | `649c787d22fd283b5431899eca3ee6a509319247` | 2026-11-09 | `package.json` GPL-3.0-only；README 长期停更；`NOTICE.md` 另有 GPL 衍生说明 |
| `VincentZyu233__lazer-plugin-kugou` | VincentZyu233/lazer-plugin-kugou | `64e4902184893c13eb7f84b9233815b008d45e39` | 2026-12-05 | README 声明 MIT；检出无 LICENSE 文件；测试探针含疑似凭证（不引用） |
| `Samoyed0107__Samoyed-Music` | Samoyed0107/Samoyed-Music | `37321b7c144be10c07975fc55e1f753b3f1a352e` | 2026-12-03 | 原创代码 Apache-2.0；品牌素材另有 `BRAND_ASSETS.md`；`THIRD_PARTY_NOTICES.md` 列 LGPL/GPL/其他 |
| `3884634611-cloud__moetune` | 3884634611-cloud/moetune | `8f636d6817155eb4ca56523065e8f0b5445ed165` | 2026-12-06 | 根无整体 LICENSE；仅 vendored 第三方包许可；源码含硬编码会话种子（不引用） |
| `li-ming1__meliora` | li-ming1/meliora | `d536f5d405ef69b8b800bfb32e76700fbb10d9e4` | 2026-12-01 | 根 Apache-2.0；README 禁商用声明与许可范围有张力 |

无酷基线证据来自本仓库源码及 `AGENTS.md` 记载的 2.7.0 验证；本轮只做参考仓库静态调研，没有重新构建/安装/实测无酷，也没有给参考仓库做线上可用性背书。
