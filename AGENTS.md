# AGENTS.md — 无酷 项目记忆

> 核实：2027-01-01。WIP；更新见§5，调研见§6，历史见 `docs/archive/AGENTS-full-2026-12-19.md`。

## 1. 项目速览

- **产品**：无酷 (WuKu)，开发者论世先生；非官方酷狗Android客户端；Kotlin+Compose+Media3。暖色Fluid+玻璃底栏/迷你。
- **位置**：`E:\AI`；GitHub `lunshi2022/WuKu`；`android/` 客户端；`server/` 仅历史Node对照/vendored KuGouMusicApi，**App不依赖/不访问/不打包**；`dist/` 交付APK；`docs/` 开发文档(本地证据/截图不入库)；`tmp/` 草稿非交付。
- **现行链路**：`Android → AppleApi → EmbeddedBackend（进程内函数调用）→ OkHttp 直连酷狗上游`，无外置网关/监听端口。模块：`:app` + `:core:model` + `:core:designsystem` + `:core:data`。
- **身份/基线**：包名 `com.cleartune.music`（保留以兼容升级与本地数据）；versionName 2.8.0 / code 11；minSdk 34 / target 36 / compile 37.2；Compose、Media3 1.8.0、Kotlin 2.4.21。**2027-01-01 debug**：`dist/wuku-2.8.0.apk` 63,210,021 bytes，SHA-256 `bd9b18287d07f92977d151efde29f1471e15c0185a4c45a4ff90f0ba370b4377`；54套件292项全过。
- **验证边界**：实测仅模拟器；未测真机/低端/耗电/签名/音质异常/VIP写；v6成功分支未验；应用内更新下载/安装仅单测与模拟器启动，系统安装器全流程待真机/发布后实测。

## 2. 不可退让的原则

- **真实性**：只展示真实上游返回的歌曲/榜单/歌单/热搜/推荐数量与官方权益核验。不伪造会员、不用其他音源补位、不把本机档案/自有编排冒充官方全量或官方内容。日推基础30，官方核验有效会员才请求加赠，给多少显多少。上游需验证→`PLAYBACK_VERIFICATION_REQUIRED`引导登录；无权益→`PLAYBACK_NOT_ENTITLED`；无源/版权/降档如实际提示，不把试听/错误伪装完整高音质。分页未取完如实写「已载入 X / Y」。
- **证据层级**：能编译≠运行通过；带假上游的Node单测≠Kotlin 内嵌正确；模拟器≠真机；源码有调用≠线上可用；参考仓库有测试≠本轮跑过/全通过。
- **凭证/隐私**：不提交、记录、回显 token/cookie/二维码 key/登录凭证/带签名音频 URL/原始敏感回包或 `.env`。Debug 日志仅通用错误/数值码/档位;探测代码不留交付源码。上游会话仅私有 vault(AES-256-GCM,§3.3);不缓存/落盘签名 URL,播放检查点只存公开曲目快照。
- **原创/许可**：只独立借鉴产品结构、交互和可观察协议行为,使用 Kotlin 重写;不复制 AGPL/GPL 源码、`.so`、素材、字体、图标、品牌或 Apple 资产。无酷新增代码 MIT;`server/vendor/kugou-api` 为 MakcRe MIT 1.6.3 快照(HEAD `083ec6b…`)。参考源码许可/风险见 §6。

## 3. 代码地图与易踩坑

### 3.1 Android 入口/状态/UI(当前)

- `app/.../MainActivity.kt`挂`apple.ClearTuneAppleRoot`;旧`ui/`、`AppViewModel.kt`不可达;勿把`data/ApiClient.kt`当现行。Root四栏`LISTEN_NOW/BROWSE/LIBRARY/SEARCH`,叠Dock/迷你、播放页morph、个人中心、弹层;四栏见`CtPageScaffolds`,无头像,账号进「我的」。
- `apple/AppleViewModel.kt`：`MutableStateFlow<AppleUiState>` 单一状态；搜索防抖/任务取消；`PlaybackSession.error=PlaybackFailure(code,message)`；`PlaybackCheckpointStore` 首帧前回填上次队列。`restoreIntoController` 只 `setMediaItems`，不自动 `prepare()/play()`；冷恢复 IDLE+paused，`resumeAfterSeek` 只由用户播放/切歌/队列点播触发；`syncFromController` 仅 restoredIdle 用快照进度，不被 0 覆盖；约1.5s落盘+`onCleared`；退后台服务仍在则直接接管现场。
- 页面仍在`:app`（HomeScreen/DetailScreen/Overlays/PersonalCenter等）。主页暖色Fluid+玻璃Dock/迷你：左日推固定当日首张真实封面播整队;右官方card_id=3整批真歌;下方去重真「专属推荐」,无最近/假猜你喜欢/加赠/轮换封面/省略号硬裁,长标题渐隐/关动画两行,见`docs/home-popular-picks-v278.md`。榜单BrowseScreen用FeatureTile等权网格,含封面/榜名/左下量;见`docs/discover-rank-page-2026-12-20.md`
- **计数与分页审计**：艺人/专辑整卡进真详情；榜单、远端歌单、艺人、专辑统一触底续页+去重，界面只显上游总数（共N首），不露已载入分子；搜索相关歌曲用上游total。见 `docs/catalog-pagination-audit-2026-12-20.md`。
- **搜索**：分组热搜+双列榜卡；无取消，tab按综合序(仅有数据项，续页不重置)；歌曲续页；播放全部=MochiButton ProminentGlass(42dp/16dp加载)；最佳匹配44dp MochiIconButton双圆盘；防抖不清屏、记历史。详情LRU(12键,空不缓存)+202dp预热+路由URL优先+同步内存首帧真图；分类/滚动恢复。见`docs/search-page-redesign-2026-12-23.md`。
- `core:designsystem/.../LiquidGlass.kt`:GlassPalette/GlassFinish/GlassPolicy及玻璃表面;`LiquidChrome.kt`只适配主题,`PlayerHeroGeometry` 44dp/15sp。玻璃两栈:迷你/Dock/紧凑键/搜索脱离键=自写Backdrop`liquidGlassSurface`(vibrancy+blur3dp+lens15/38色散+高光),Dock展开=`MochiTabBar`(透明底)叠其上;栏控件/滚动边缘/菜单/弹窗=`mochiMaterials`默认(bar/control/sheet Regular,menu/alert Thick);`glass_blur`关静态回退。`:core:data` public data模型跨模块不可smart-cast,用局部非空/`orEmpty()`;embedded `internal`,外部只走`AppleStore/AppleApi`。
- **封面加载 Coil 3.6.3**：`ClearTuneApplication`共享`SingletonImageLoader`(内存22%/盘160MB/并发96/32/180ms);`AppleArt`按尺寸采样、变体URL分键缓存,渐变+音符占位;基线400,白名单CDN≤200px改150(不碰签名,失败回退);`AppleArtLoader`去重预热+`PlayerHeroLayer`读内存;缺封面按歌名/歌手/时长严配官方搜索真实补齐(队列/详情/库仅内存缓存),本机歌单回退首曲;仅缓存公开封面。见`docs/cover-*.md`。
- **动效/歌词（MeloX式）**：已核验URL仅内存;PlayerScreenNext+LyricsStage+MeloXPlayerStyle+PlayerMorph。暂停0.74↔播放1.0弹簧,三行逐词点亮;沉浸页72dp缩略头、邻行渐隐模糊、5s退控件唤回、2.5s回中。浏览去模糊/上下缘渐隐/拉丁词内插/拖进度预览;播放页背景同首页FluidBackdrop(深色封面取色),控制台透明无遮罩/底板,歌名纯白、迷你条墨色(`playerHeroTitleWhiteFraction`),迷你胶囊同自写Backdrop玻璃且艺人加深;浮层=MochiPopoverBox;对齐/字重生效、动效逐字/整行(`lyric_style`);官方译文见`docs/lyrics-translation-2026-12-27.md`;15/30/60分/播完当前曲、单键轮换见`docs/queue-mode-menu-2026-12-26.md`;控制台/传输/音量裸白(仅选中页键白盘)。**歌词页切换**：竖屏点封面/三行进、头/Back回;宽屏三行、播放无操作5s自动瀑布、点按回三行;底部仅评论/队列/定时;隐藏态首点只唤回,`.pointerInput(song.id)`防旧委托;见`docs/player-lyrics-*.md`;横屏5s沉浸(见`docs/landscape-player-polish-2026-12-27.md`),真机/大屏未验。
- **设置/共享组件**：依赖Mochi 0.7.0+mochi-icons(`MochiBridge.kt`暖色适配,根包`MochiTheme`);歌曲「⋯」唯一`SongMenuButton`(深玻璃)。设置实底`MochiTitleBar`,仅资料库齿轮=设置;AppleDialog→MochiDialog。详情hero仅返回栏/无随机,主胶囊按范围播音(全部/当前列表),次胶囊收藏/只读已收藏。按钮`GlassButtons.kt`;页面壳`CtPageScaffolds.kt`:washTop+`mochiScrollEdgeBlur` 8dp Frosted+hairline;四栏大标题内联滚动,详情/收藏/榜紧凑,设置/我的/搜索=MochiTitleBar。`MochiBridge`色阶单调+`MochiSegmented`默认白thumb;VIP徽标`CtVipStatusChip`(自绘皇冠/金渐变,紧随昵称);列表/卡/行/状态Chip/图标=MochiList*,刷新=脚手架`onRefresh`,开关/分段/页签/Toast/搜索/芯片/复选/滑动行/滑杆/空态骨架/返回=Mochi件(播放页深色`LocalAppleColors`+`MochiTheme`);播放/传输/页键/音量=MochiIconButton,播放暂停/红心=MochiMorphIcon(`CtHeartIcon`),加载=MochiActivityIndicator,符号=MochiSymbolEffect,变换=MochiBlur*,长列表`.mochiScrollIndicator`。自写:高潮进度轨/Fluid/封面/迷你条收起态/业务卡/评论。
- **播放能力**：裸白播放键收缩换字回弹;音量无滑块胶囊轨直滑回读`STREAM_MUSIC`,固定路由禁用。进度行唯一档位,实际/默认/切换中分开;`switchCurrentQuality`预检、原位替换、失败或降档不改默认。评论: 热门(`topliked`)/最新(`newest`)真排序+每查询缓存、行重构/骨架屏、播页真数角标(§5),见`docs/comments-*.md`;浮层隐藏根hero,设置实色。**高潮**：官方`/v1/audio_climax/audio`按hash取start/end(同曲异hash回退);进度轨仅画start标记,点/拖轨道在start±3s磁吸到官方start;无数据不画不伪造。见`docs/player-climax-and-lyrics-2026-12-26.md`。
- **应用内更新(2.8.0)**：`AppUpdate.kt`/`AppUpdater.kt`/`AppUpdateDialog.kt`；`vm.update`独立StateFlow，关于页「检查更新」+启动自动检查(12h)；清单`update/version.json`→GitHub Releases API→发布页；下载到`cacheDir/updates`并校验size/SHA-256，FileProvider调系统安装器需`REQUEST_INSTALL_PACKAGES`；仓库`lunshi2022/WuKu`，详见`docs/app-update-2027-01-01.md`。

- `KugouCrypto.kt`：MD5、Android/Web/Register参数签名、`paramsKey/signKey/trackerKey`、虚拟设备MID(MD5→十进制)、随机标识/Base64、RSA、KRC Base64→跳4字节→循环XOR→zlib。**标准profile=appid 1005/clientver 20489/标准Android盐;md3Music/cpplayer用概念版3116/11440/不同盐,不可混用。** `SecureRandom`。
- `KugouTransport.kt`：OkHttp 直连实现，默认 dfid/mid/uuid/appid/clientver/clienttime、登录 token/userid；按 `encryptKey` 加 key、排序签名、GET query/POST JSON、设备头与显式 x-router/kg-tid/UA、Set-Cookie 合并；**无 CookieJar/端口/请求 URL 日志**。`assertOk` 拒绝空体/status=0/error_code≠0；取流读原始错误分类例外。`notSign:true` 是 vendor 拼错键，实查 `options.notSignature`；`clearDefaultParams=true` 仍须 Android 签名。
- `KugouNormalize.kt`：cleanText/toSafeLong/truthy/pick；归一歌曲/资料/艺人/专辑/榜单/歌单/热搜；hash 取 `pick(item,"hash","FileHash") ?: audio_info.hash_128 ?: deprecated.hash`，URL 仅保留 HTTPS 等。云歌单`name`=文件名经`SongDisplayText`清歌名/歌手，`timelen=0`不补。
- `KugouLyrics.kt`：`TimedWord/TimedLine`；KRC 词文本拼回整行、LRC 解析、过滤制作/推广行。`isLeadingMetadataLine/displayableForTrack` 只删首条0..5000ms的曲名+歌手/影视OST或精确曲名括号；普通提及/晚于5s/非首行/Live保留。KRC `[language:]` 只取type=1译文按原时间行1:1，同文/谐音/版权头过滤，不齐则弃；LRC同时间戳不同文并入翻译。
- `EmbeddedBackend.kt`：`get(store)/forget()` 单例；QR `/v2/qrcode` + `/v2/get_userinfo_qrcode`（TTL10min），确认后核验资料/会员并存 vault；VIP 缓存 2min；冷恢复/过期报真实错误。设备 cookie 由 installId 派生并合并 guest+登录。日推基础接口+有效会员 `/everyday/api/v1/more`。
- `resolveSongUrl`：接受根/`data`；仅 `vip_token` 非空先试 `/v6/priv_url`，检查 `priv_status=0`/非空 `fail_process`/<200KB/试听并拒绝；随后 `/v5/url`（encryptKey、小写 hash），读根 `url/backupUrl`；`fail_process:buy` 非标准档重试 128；`qualityFromBitrate` 用 fileSize/timeLength 推实际档，`playbackFailureFrom` 分验证/权益/通用。**v5已验；真实vip_token的v6成功分支未验；差异见`docs/reference-survey-2026-12-19.md`§4.3。**
- `EmbeddedCatalog.kt`：搜索保留`data.total`;`artistCatalog/artistSongsPage`(`/kmr/v3/author`+`/kmr/v1/audio_group/author` 100/页)、`albumCatalog/albumTracksPage`(`/kmr/v2/albums`+`/v1/album_audio/lite` 50/页)、`chart`(`/openapi/kmr/v2/rank/audio` 100/页)、`playlist`(`/pubsongs/v2/get_other_list_file_nofilt` 200/页、`begin_idx`绝对偏移)供详情续页;歌词`/v1/search`候选按分降序逐个试(≤5),`/download` KRC优/LRC退并过滤标题卡;无时间轴contenttype=2跳过。
- `EmbeddedAccount.kt`：Standard+Lite、AES/RSA、云歌单、官听排行、红心/历史与写操作；含续期/写确认。**等级/时长取标准 `/v3/get_my_info` 的 `p_grade`/`duration`（分钟），不用滞后 lite v2 成长值。** `PersonalCenter.kt` 分列官方与本机档案；详 [等级口径](docs/personal-grade-accuracy-2026-12-20.md)。

### 3.3 持久化/边界

`cleartune_prefs`(稳定install_id);`cleartune_apple_v2`(quality/appearance/live_motion/lyric_style/lyric_translation/equalizer_*/library_v1);旧`cleartune_session`仅历史无鉴权;`cleartune_upstream_vault` AES-GCM密文,KeyStore别名`cleartune_upstream_session_key`,logout清内存+密文;`cleartune_playback_v1`仅队列/index/位置/时长/名称/shuffle/repeat/volume;`wuku_app_update_v1`仅上次检查时间/跳过版本;`cacheDir/image_cache`仅公开封面图(Coil盘,可清),`cacheDir/updates`仅更新APK;`AppleStore/ListeningArchive` DB统计只含真实播放,不计其他设备/官方App。

## 4. 常用命令

```powershell
cd E:\AI\android
& 'D:\android-toolchain\gradle-9.9.2\bin\gradle.bat' testDebugUnitTest assembleDebug --console=plain
$adb='D:\android-toolchain\sdk\platform-tools\adb.exe'
& $adb devices -l
& $adb -s emulator-5554 install -r E:\AI\dist\wuku-debug.apk
& $adb -s emulator-5554 shell am start -W -n com.cleartune.music/.MainActivity
```

- Gradle 产物 `app/build/outputs/apk/debug/app-debug.apk`，交付复制到 `dist/wuku-2.8.0.apk` / `dist/wuku-debug.apk` 重算 SHA 并同步 `update/version.json`。其余见归档§4；Node 测试非App。调试/测试勿写真实凭证到docs/logs。

## 5. 当前验证与维护备忘 v280

- **设置/均衡器**：同时播放、常亮、淡入淡出、音质角标、氛围、封面缓存统计+清除、十段EQ(`PlaybackEqualizer`,prefs `equalizer_*`)；歌词官方翻译仅KRC type=1、歌词偏移±1s；评论只读(P0真排序/P1图·属地·热词)；通知栏两枚按钮；P1队列编辑/最近播放撤销/详情多选。分别见`docs/equalizer-*`、`lyrics-translation-*`、`comments-*`、`notification-*`、`p1-local-enhancements-*`。
- **更名/更新(2027-01-01)**：应用与文档更名「无酷」，开发者论世先生；2.8.0新增应用内检查更新/下载/安装(清单`update/version.json`，只读公开GitHub文件/Releases)；`docs/evidence`、`docs/screenshots`仅本地不入库。见`docs/app-update-2027-01-01.md`。
- **待做**：v6/MakcRe差异脱敏回归、真登录最终包写/续期、更新下载安装真机实测、实体机/低端/平板/耗电、发布签名；不恢复动态封面抓取/手机号登录/夜幕主页重做。

## 6. 用户分享的参考项目

### 6.1 2026-12-18 早期清单

早期10仓清单见归档§6.1；md3Music仍为取流参考(`tmp/research/refs/md3Music`)。
- **用户偏好**：液态玻璃底栏/迷你；暖色背景、无夜幕封面墙；主页去重、猜你喜欢须官方真实；无广播/漫游兜底/一级页头像。

### 6.2 2026-12-19 新增 11 仓深调研

- **详见 `docs/reference-survey-2026-12-19.md`**（`tmp/research/refs/`草稿勿提交/打包）。
- **核心结论**：Samoyed只借协议/授权/下载事务；**MakcRe 257模块MIT已vendor，v6 tracker未实测**；时音等仅静态参考；更新功能只读参考QsMusic/Samoyed/MeloX。
- **红线**：参考仓存在许可空白/明文会话等风险；只借可观察行为，**不引用/复制/运行凭证、日志、源码或绕权益模式**。

### 6.3 2026-12-27 Mochi 组件库对照

依赖Mochi 0.7.0；`tmp/research/mochi-*`勿交付/打包，不复制源码/素材；见组件库§8起。

## 7. 维护规则

- **方案A**：统一在`E:\AI`单目录开发/构建,禁用worktree,产物只写`E:\AI\dist`。
- 开工先读本文件；改 UI/协议/歌词/权益/持久化前读源码与最新证据，以实测更新本文件。`AGENTS.md` **保持 ≤16 KB**，长历史留 `docs/archive/`；原则写§2，细节写§3/§5，参考写§6/调研。
- 改协议/歌词/权益对照`server/src`与`embedded`；新端点先核对签名/错误/试听分类。
