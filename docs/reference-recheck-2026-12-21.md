# MeloX-Android、Folia-rust、QsMusic 复评（2026-12-21）

> 对象：用户本轮指定的三个公开仓库。对照基线：本工作区无酷 2.7.0（含未完成的 UI 统一 WIP；只把 `AGENTS.md` 作为项目事实，不把 WIP 当发布）。
>
> 方法：固定 `main` 提交后浅克隆到 `tmp/research/refs/`，只读源码、构建脚本、许可与发布元数据。**没有编译、安装、运行参考项目，没有向音乐平台发请求或使用任何账号，也没有复制其源码、着色器、素材或凭证。** 下文的测试数字是静态注解计数，不是通过数；产品可用性、真机性能、线上接口真值均未实测。

## 0. 一页结论

| 项目 | 审查基线 | 实际定位与许可 | 工程成熟度 | 对无酷的价值 |
|---|---|---|---|---|
| **MeloX-Third/MeloX-Android** | `70661ca67e3fdd393dc878c6afbce5b54277ed63`；0.8.1；2026-12-19 | Android 原生 Kotlin + Compose + Media3，多源播放器；**GPL-3.0** | 三者中 Android 成品最深、功能与测试最厚；同时是大型单体，原生依赖和分支注释很多 | **专题研究与功能标杆价值最高**：AutoMix、歌词管线、概念版授权流程值得读；不适合作为无酷基座或代码来源 |
| **Techuouo520/Folia-rust** | `8ad439f92a635ad1873e3f676951f774e2a85279`；工作区 0.1.4；提交 2026-12-04 | **桌面** Rust 原生重写：iced + wgpu；`AGPL-3.0-only` | 模块边界认真、歌词数据层有设计、CI 有格式/lint/核心测试；UI、音频效果、视觉模块沉重，CI 只跑核心子集 | **不是 Android 候选**。只值得研究歌词解析、译轨对齐、字素级进度这三类思路，独立用 Kotlin 实现 |
| **Qiersee/QsMusic** | `09121929edcb01a3da9066f851d24f535ecb6f1f`；0.1.5.b15；2026-12-20 | Android Kotlin + Compose + Media3，多音源聚合播放器；根许可 **MIT**，随附组件与参考实现许可混合 | 三者中最年轻：仓库创建于 2026-12-13，迭代很快，模块清晰，纯逻辑测试有针对性；缺少可见 CI 与设备级自动化证据 | **最值得看轻量模块化与播放状态测试的写法**；v6 授权代码可当待验证线索。当前版本只宜参考，不宜当稳定依赖、直接搬运或替换无酷 |

**一句话决策：三个都继续作为“只读同行”，不并入无酷、不 fork 当底座。** 当前主线仍是 v6 成功分支、真实账号写操作/续期、最终包与真机/发布验证；这三仓都没有替无酷完成这些证明。短期最值得落地的是从 MeloX 学 KRC 解压上限，从 QsMusic 学授权组合的合成测试设计，从 Folia-rust 选一个译轨/字素级歌词的小实验。

## 1. MeloX-Android：最强 Android 同行，但只适合挑专题看

### 1.1 体量与真实含金量

- 同栈：[README](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/README.md#L52-L64) 说明原生 Android 移植、Kotlin/Compose/Media3、GPLv3；[app 构建脚本](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/build.gradle.kts#L147-L181) 为 0.8.1、`minSdk 24`、`targetSdk 37`。它有约 660 个 `:app` 主源码 Kotlin 文件，另有 `:innertube`、隐藏 API 编译桩、Baseline Profile 等；不是“照 settings 多拆几个模块”就能搬的轻量工程。
- 发布与测试不是空壳：GitHub 当前有 0.8.1（2026-12-19）等正式 Release；源码静态可见约 **218 个单元测试文件、1,091 处 `@Test` 标注**，另有 18 个 `androidTest` 文件。数量只说明投入与覆盖面，不代表本轮验证了它们的正确性或线上稳定性。

### 1.2 真正领先的地方

**（1）AutoMix 是实际实现的本地音频系统，不是换歌时套一个淡入淡出。**

- [MeloXAutoMix.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/playback/MeloXAutoMix.kt#L56-L75) 定义智能/固定、拍数、尾切、提前预载、等功率/平滑/线性曲线、速度匹配、置信度阈值和退路。
- [MeloXAutoMixAudioAnalyzer.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/playback/MeloXAutoMixAudioAnalyzer.kt#L96-L150) 显示它用 `MediaExtractor + MediaCodec` 解码 PCM、接 BeatNet 分析，并有并发上限、同曲单飞、内存与可选持久缓存。
- 对无酷最有价值的不是立刻做 AutoMix，而是其边界：**分析取流与播放取流分开，分析请求标准档只服务算法，播放仍按用户真实选档并显示实际档。** 如果将来做频谱、波形、节拍或离线分析，这条纪律可以直接独立实现；不宜让分析流量污染播放档位或账号授权状态。

**（2）歌词是系统性产品能力，不只是 KRC 解码。**

- [KugouKrcLyricsParser.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/lyrics/KugouKrcLyricsParser.kt#L8-L32) 把解码后歌词硬限制在 **4 MiB**；[对应测试](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/test/kotlin/com/lladlam/melox/core/lyrics/KugouKrcLyricsParserTest.kt#L11-L27) 专门构造高压缩比膨胀数据验证上限。词时间仍按 KRC 的相对偏移换算成绝对毫秒。
- 仓库还可见逐字面板、翻译/罗马音对齐、平滑位置、HDR、悬浮/系统歌词、本地 ONNX 的 AutoSync 等大量实现与测试。已有 UI 动效调研读过其沉浸/拖动路径，这里不重复那些结论；本轮新确认的是它的基础解码防御、分层和质量意识较扎实。
- **可直接改进无酷的一点：** 无酷现行 [`KugouCrypto.kt`](../android/core/data/src/main/java/com/cleartune/music/apple/embedded/KugouCrypto.kt#L162-L191) 循环 `Inflater.inflate` 写入 `ByteArrayOutputStream`，尚未见解压总量上限。宜用独立 Kotlin 实现加 4 MiB 左右的硬上限（计的是累计实际解压字节，不只初始容量），超限立即结束并返回空/受控错误，再补高压缩比合成测试。这是防御性加固思路，不复制对方源码。

**（3）酷狗普通版与概念版是两套认真实现。**

- 两套登录态分开存储，经 [KugouSessionStore.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/provider/kugou/KugouSessionStore.kt#L288-L300) 走 `SecureSessionPreferences`；后者确实以 Android Keystore `MasterKey` 和 AES-GCM 加密（[实现](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/account/SecureSessionPreferences.kt#L74-L85)）。在凭证保护上，它比 QsMusic 明显更认真，与无酷方向一致。
- [KugouLiteApiClient.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/provider/kugou/KugouLiteApiClient.kt#L430-L463) 有先 `user_verify` 得授权、再逐曲 `authorization`、带签取 `/v5/url` 的流程，说明概念版授权并不只是一条固定 v5 请求。对无酷是值得对照的协议线索；是否与当前上游真实行为一致，仍要靠自己的脱敏响应与合成测试证明。

### 1.3 不适合照搬的部分

- **许可：** GPL-3.0。无酷采用 MIT 发布，直接抄 Kotlin、原生代码、着色器或素材会把整个分发带入强 copyleft 义务，且与项目“只独立借鉴、用 Kotlin 重写”的既定边界冲突。结论是**只读设计**。
- **体积与维护成本：** ONNX Runtime、Jellyfin FFmpeg 解码器、本地定制 Glasmio AAR、QuickJS、Shizuku/hidden API 等同时存在；代码里可见大量设备/移植适配注释。它的功能优势来自长期堆投入，不适合整体移植到当前清晰、较小的四模块工程。
- **自动领奖仍在当前版本且默认开启：** [KugouLiteDailyReward.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/provider/kugou/KugouLiteDailyReward.kt#L9-L11) 的 `autoEnabled` 默认 `true`；同文件 [L69-L78、L127-L128](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/provider/kugou/KugouLiteDailyReward.kt#L69-L128) 明确串联领取畅听 VIP 与升级概念 VIP；[MeloXApp.kt](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/ui/MeloXApp.kt#L502-L510) 在冷启动后自动调用。**这是无酷明确不采用的行为，不把领到的权益或账号状态当稳定事实。**
- **权益/完整度判定比无酷宽松：** 同一 Lite 实现里 [L693-L708](https://github.com/MeloX-Third/MeloX-Android/blob/70661ca67e3fdd393dc878c6afbce5b54277ed63/android/app/src/main/kotlin/com/lladlam/melox/core/provider/kugou/KugouLiteApiClient.kt#L693-L708) 用 `is_full_audio` 正负判定，缺失时看 URL 的试听路径标记，再不命中便默认为完整。另有匿名 tracker、登录失败后匿名/旧接口回退，以及带合成机型字段的设备注册。静态上这不是无酷“真实回包+时长/大小/试听拦截+明确失败码”的严格模型，不宜拿来升级无酷的授权真值。
- 它的 README 也提示导出日志可能带账号状态、曲目或请求地址；若借鉴诊断分层，只借“结构化数值码与分阶段”，日志字段继续按无酷脱敏纪律收敛。

**MeloX 结论：** 作为 Android 产品与高级播放实验室，它是三仓中最强、最值得定期回访的；作为无酷代码来源或架构模板，成本与风险都过高。优先专题：① KRC 资源上限；② 分析流与播放流隔离；③ 歌词工程化；④ 未来可选 AutoMix。概念版协议只读线索，自动领奖和宽松完整度判定直接略过。

## 2. Folia-rust：优秀的桌面歌词播放器重写，不是 Android 方案

### 2.1 先校准预期

- [README](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/README.md#L11-L31) 明说它是 Electron 原版 Folia 的**纯原生 Rust 桌面重写**，单个桌面二进制、iced + wgpu、WGSL、平台协议在进程内完成；Android 指向另一仓 `Folia-rust-android`，并称其为独立维护、开发中的精简移动端 Rust 核心。本轮用户给的是 `Folia-rust`，不应把另一仓进度算在它头上。
- [Cargo 工作区](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/Cargo.toml#L1-L11) 版本 0.1.4、edition 2024、Rust 1.99、`AGPL-3.0-only`。依赖是 iced/wgpu、cpal/symphonia、rusqlite、keyring、librespot 等，没有 Android/JNI 构建目标。
- [构建 workflow](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/.github/workflows/build.yml#L18-L31) 只列 Windows/Linux/macOS 六个桌面目标。README 还说明运行需同目录 `assets/` 与模型/声学运行资源；这不是可直接嵌入 APK 的库。

### 2.2 工程质量：模块化认真，README 的宣传仍需打折

- Rust 工作区拆得很细：歌词、播放器、存储、渲染、可视器、音源、UI、声学、音频分析、AI 等各自成 crate。源码规模呈明显哑铃：`folia-ui` 约 5.2 万行、`folia-visualizer` 约 3.4 万行，而 `folia-lyrics` 约 2,400 行、`folia-player` 约 2,200 行。核心数据层相对紧凑，视觉与 UI 才是主战场。
- [CI](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/.github/workflows/ci.yml#L38-L57) 有格式、Clippy 与独立测试工作区，质量门槛设置认真。静态另有 **434 处 `#[test]`**、64 个测试 `.rs` 文件；但默认 `check` 只跑 core/store/i18n/lyrics/omni/library/player，另有独立 media job，并未在 CI 中跑全部 UI、render、visualizer、analysis、acoustics 等测试。README 路线图也仍把视觉回归等列为未完成项。**能看出作者在测什么，不等于全仓所有效果已稳定。**

### 2.3 真正值得拿走的三个歌词思路

**（1）统一歌词中间模型与格式检测。**
[folia-lyrics/lib.rs](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/crates/folia-lyrics/src/lib.rs#L33-L88) 把 LRC、增强 LRC、VTT、TTML、YRC、QRC、KRC 归一到同一 `Lyrics`，解析器只负责格式，跟随/布局/渲染消费统一结果。无酷已有 `TimedWord/TimedLine`，方向一致，无需引入 Rust；值得借鉴的是新增格式时先补统一模型与合成测试，避免每个 UI 各自解析。

**（2）单独的翻译、罗马音轨，而不是硬塞进逐字主轨。**
[tagged.rs](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/crates/folia-lyrics/src/tagged.rs#L25-L43) 解码 KRC `[language:…]` 中的轨数据，类型 0 归罗马音、类型 1 归翻译，并与主线词时间并存；[align.rs](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/crates/folia-lyrics/src/align.rs#L17-L55) 对独立字幕轨按时间近邻、一对一、先配最近差值的规则归并，容差 ±1 秒。无酷当前 [`KugouLyrics.kt`](../android/core/data/src/main/java/com/cleartune/music/apple/embedded/KugouLyrics.kt#L7-L14) 的模型只有正文行与词时间，如以后做原文/翻译/罗马音三行显示，这是很有价值的参考；逐行对应仍应确认上游真实字段和样本来避免错配。

**（3）字素级均匀插值，不把单词当不可分的进度块。**
[graphemes.rs](https://github.com/Techuouo520/Folia-rust/blob/8ad439f92a635ad1873e3f676951f774e2a85279/crates/folia-lyrics/src/graphemes.rs#L23-L66) 用 ICU 字素簇切分，再把一个词的时间按字素均匀分配；无词时间时才整句均分。它改善的是拉丁歌词逐字母填充的连续性，不凭空提高 KRC 原有时间精度。无酷若做字母级扫光，可独立实现同样“词是权威、字素只是词内插值”的规则，并保留 CJK、组合变音符、emoji 不拆坏的测试。

**不要盲搬的细节：** 静态审阅注意到 `tagged.rs` 先把主线按时间排序，再把内嵌译轨按数组下标赋给排序后的行；如上游主行本来无序，可能错配。这说明它适合启发模型与测试，仍须用无酷自己的真实/合成夹具验证。另有副歌范围推断、WGSL 多风格、GPU 音频分析等，均超出无酷当前主线，AGPL 也排除了直接复制。

**Folia-rust 结论：** 它是一个有技术追求、结构也不差的桌面专项项目；但对无酷的 Android 实现适配度最低。没有必要为它引入 Rust、WGPU 或新运行时。把时间花在上面的唯一理由是选一个很小的歌词数据层实验，而不是搭新播放器。其 AGPL 与技术栈双重边界非常清楚。

## 3. QsMusic：最轻、最像现代多模块样板，也最不成熟

### 3.1 为什么它值得看

- [settings.gradle.kts](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/settings.gradle.kts#L24-L35) 显示清晰边界：`:app`、`:core:model`、`:core:recommend`、`:core:data`、`:core:designsystem`，功能另拆 `home/library/search/settings/player/artist`，并 vendored 一个 `glasmio-ui`。全仓约 261 个 Kotlin 文件、五百余文件；与 MeloX 的 1,500+ 文件相比，阅读成本低得多，适合用作“边界怎样切”的样板。
- 采用 Hilt 注入、Provider 适配器、独立 `core:data`；主 Kotlin 约 4.8 万行（另有约 1.6 万行 vendored glasmio-ui），小而功能野心大。界面玻璃组件、功能模块组织对无酷有参考性，但已完成的 Liquid 路线以无酷自己的设计和实现为准，无需重做。
- [认证声明](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/THIRD_PARTY_NOTICES.md#L3-L20) 比较诚实细分，附了 AndroidLiquidGlass、Glasmio、jump3r、Material Icons 等许可/修改说明，工程卫生意识高于“根放一个 MIT 就全算 MIT”的常见做法。

### 3.2 最值得无酷研究的两个设计

**（1）稳定队列标识与短时取流解耦。**
[StreamResolver.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/player/StreamResolver.kt#L16-L54) 让队列里的 MediaItem 只带 `qsmusic://<source>/<id>`，真正加载时由 `ResolvingDataSource` 再取短时 URL。它和无酷“检查点只存公开曲目快照、签名 URL 仅在进程内按需解析”的原则同向，是一个清楚的分层示例。无酷已有同类边界，不必为形式重写。

**（2）将授权/VIP 状态做成可测试的纯逻辑。**
[KugouRewardsTest.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/test/kotlin/app/qsmusic/core/data/KugouRewardsTest.kt#L12-L64) 值得读的不是“领奖”功能，而是这些用例表达的不变量：

- 日期边界按明确时区换算；
- 最终状态由服务端响应决定，不用本地猜测冒充成功；
- 已过期产品与仍有效的畅听产品并存时，各自 active 状态分别计算；
- 两种产品同时有效时，不混用 ticket；状态为正但没有可信 ticket 时，不构造特权授权载荷。

这套“状态组合矩阵 + 不伪造凭证”的测试思路，对无酷 v6 `vip_token` 成功分支的合成测试很合适：有效/过期、缺失/存在、响应异常、未确认完整音频等都应成为显式契约。**只借测试不变量，不搬它的协议常量、代码或自动领取。**

[PlaybackPlan.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/player/PlaybackPlan.kt#L10-L25) 与 [PlayerController.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/player/PlayerController.kt#L172-L244) 还展示播放恢复的显式状态：预载、缓冲超时、可跳过范围、失败原因等。两者默认开关都是关闭，说明作者知道自动换源/跳过风险；无酷的“失败就如实报，不拿别源补位”仍是更严格的产品承诺。

### 3.3 为什么现在不宜押注或照搬

- **太年轻。** GitHub 元数据创建于 2026-12-13，本轮基线是 12 月 20 日的 `0.1.5.b15`。发布记录可见 12 月 18–20 日连续多个 b 版本，12 月 19 日 b14 还在新增自动领奖/授权，次日出 b15 又新增预加载、自动换源、自动跳过、交叉淡化、常亮等一大批功能。这是高速试错的 beta 节奏，不是经过多版本沉淀的稳定内核。
- **测试有亮点但证据层级有限。** 静态约 30 个测试文件、115 处 `@Test`，主要为解析、计划、恢复规则、设置等纯逻辑，仓库未见 `.github/workflows` 或 `androidTest`。本轮没有运行这些测试；即便全过，也不等于多源登录、真实取流、Media3 音频焦点、后台与不同厂商设备都可靠。相比之下 MeloX 的测试/设备工程厚度高一档。
- **凭证保护弱于无酷。** 例如 [KugouApi.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/kugou/KugouApi.kt#L67-L105) 把 `token` 等直接写入普通私有 `SharedPreferences("kugou_auth")`；其他平台适配器也能看到同类普通 prefs。它仍是应用私有目录，不应夸大成公网泄露，但明显没有无酷 Keystore AES-GCM vault 的静态保护；不应学这种落盘方式。
- **自动领奖是明确新增功能，虽然默认关闭。** [KugouApi.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/kugou/KugouApi.kt#L224-L318) 中 `automatic` 默认 `false`，用户可启用自动，且有手动领取路径及重试/阻断状态。这比 MeloX 默认启动即领更克制，但功能本身仍与无酷原则不合；只观察它怎样建模资格状态，不接领取端点和触发逻辑。
- **多源自动换源与无酷相反。** `autoSwitchSource`、`autoSkipUnavailable` 默认关闭、可显式启用；启用后按标题、首位艺人、时长差 ≤2.5 秒匹配别源并替换，另有缓冲 30 秒后恢复/跳歌逻辑。作为通用多源产品很合理，作为无酷功能则直接违背“不用其他音源补位、失败如实展示”。即便默认关闭，也不进入无酷路线图。
- **试听/档位证明不比无酷强。** [ConceptPlayback.kt](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/kugou/ConceptPlayback.kt#L66-L114) 会从有效产品中选带 `vip_token` 的票据，构造 `/v6/priv_url` 的 tracker 参数；这部分可作为协议对照线索。但其回复归类主要看错误码/购买标记并取可用 URL，未见无酷那样的试听时长/大小/URL 标记二次拦截；Kugou 歌词路径仍请求普通 `fmt=lrc`（[KugouApi.kt L667-L692](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/core/data/src/main/kotlin/app/qsmusic/core/data/kugou/KugouApi.kt#L667-L692)），也没有比无酷更强的 KRC 能力。它只证明“有人这样写”，不证明这条成功路径线上可用，更不证明返回媒体必为完整曲目/真实档位。
- **MIT 根许可不等于全树可随意取用。** [THIRD_PARTY_NOTICES.md](https://github.com/Qiersee/QsMusic/blob/09121929edcb01a3da9066f851d24f535ecb6f1f/THIRD_PARTY_NOTICES.md#L3-L34) 保留 Apache、LGPL 等随附组件，并把酷狗概念版播放/每日领取的实现参考列为 **AGPL-3.0 的 myMusic**，酷狗其他部分还参考 GPL 项目。参考不等于逐行复制，仅凭根 MIT 尚不足以判断每个协议片段的来源与可移植性；按无酷既定原则，全部只独立重写。

**QsMusic 结论：** 它不是“小号 MeloX”，而是更轻、更敢快速铺功能的多源 beta。看模块边界、稳定 ID/延迟解析、授权状态单测很有价值；做无酷基座、直接粘代码、跟随其多源补位或自动领奖都不合适。若把它当协议线索，优先只验证 v6 票据选择和完整度分类，仍走无酷自己的脱敏实测。

## 4. 对照无酷：建议怎么用这三个项目

### 4.1 不做的三件事

1. **不因 MeloX 功能多就整体照搬或改架构。** 现有 `:app + :core:model + :core:data + :core:designsystem` 与进程内边界已经匹配无酷；GPL、体积、自动领奖、宽松授权都会反向拉高成本。
2. **不因 Folia-rust 是“纯 Rust、GPU、单二进制”就把它当 Android 下一代播放内核。** 它当前是桌面程序，真正 Android 兄弟仓另算且未纳入本轮审查；AGPL 与语言边界也排除直接集成。
3. **不因 QsMusic 根 MIT、模块漂亮就 fork 成主线。** 九天 beta、缺可见 CI/设备证据、普通 SharedPreferences 与多源补位，会破坏无酷已经建立的真实性、隐私和聚焦。它值得借的是可读的边界与测试习惯，不是整套产品方向。

### 4.2 接下来可按性价比做的小事

| 优先级 | 来源与动作 | 为什么现在值得 | 验收边界 |
|---|---|---|---|
| **先做，成本小** | 从 MeloX 的测试思路给无酷 KRC 解码加累计解压上限与超限测试 | 现行 `KugouCrypto.decodeKrcBase64` 对解压输出无显式上限；改动局限数据层纯函数，影响可独立验证 | 高压缩比小输入被拦截；正常 KRC/LRC 回归；超限按坏歌词受控返回，不崩溃、不拖死刷新/歌词加载；本轮评估未改源码 |
| **先做，成本小** | 从 QsMusic 的单测不变量扩无酷 v6 合成契约 | 无酷最缺的是 v6 成功分支真实证据，新增合成矩阵至少能防“票据缺失/过期/混型仍构造特权载荷”“把试听当完整”的回归 | 区分真实账号实测与合成测试；未得到真实有效会员回包前，文档继续写 v6 成功分支未验 |
| **可选体验实验** | 从 Folia-rust 借“独立译轨/罗马音轨 + 近邻一对一归并 + 字素内均匀插值” | 与现有 `TimedLine/TimedWord` 演进兼容，可明显丰富歌词体验，无需 Rust/GPU | 先确认真实 KRC 样本含对应轨；词时间是权威，字素只作插值；组合字符/emoji/CJK 测试；不引入伪时间精度 |
| **以后再做** | 把 MeloX AutoMix/本地分析当 R&D 标杆；若做分析，先立“分析档位与播放档位隔离” | 是最能拉开产品体验差距的技术，但需要原生音频、性能和功耗验证，优先级低于当前授权真实性/交付 | 默认关闭或明确用户选择；失败退化普通切歌；不因分析改变用户实际播放档或日志边界 |

### 4.3 回到当前主线

这三仓都替代不了无酷自己的 P0：真实有效凭证下 v6 成功分支、真实登录最终包的写操作/续期、实体机/低端/耗电、最终发布签名。它们能做的是提供思路与对照，不应成为继续推迟这些证据的新理由。本轮最确定的直接收获是：**KRC 解压需要有界；授权状态组合应像 QsMusic 那样被单测钉住不变量；歌词可沿 Folia-rust 的统一模型深化；AutoMix 若启动，MeloX 是最值得读的实现。**

## 5. 审查边界与快照

- MeloX：GitHub API 元数据约 527 stars / 47 forks；最新可见正式版本 0.8.1；main 固定于 `70661ca67e3fdd393dc878c6afbce5b54277ed63`。本地只读快照 `tmp/research/refs/MeloX-Third__MeloX-Android/`（忽略目录）。
- Folia-rust：约 106 stars / 9 forks；最新可见版本 v0.1.4；main 固定于 `8ad439f92a635ad1873e3f676951f774e2a85279`。本地只读快照 `tmp/research/refs/Techuouo520__Folia-rust/`。
- QsMusic：约 17 stars / 1 fork；最新可见版本 0.1.5.b15；main 固定于 `09121929edcb01a3da9066f851d24f535ecb6f1f`。本地只读快照 `tmp/research/refs/Qiersee__QsMusic/`。
- stars/forks 只作社区信号，不参与质量结论。测试标注计数为文本检索结果；没有运行任一参考仓测试、没有构建 APK/桌面二进制、没有安装、没有线上取样。所有“较强/较弱/值得借”均为针对无酷当前阶段的主观工程判断。
- 本报告只新增调研记录，没有修改无酷业务源码，没有创建提交，也没有向三个参考仓写入。
