# 本机十段均衡器与歌单封面排查（2026-12-27）

> 范围：设置新增「音效」分类与本机十段均衡器；歌单封面字段对照与回退修复。未改取流、权益、播放 URL 或账号协议。

## 1. 能否使用酷狗的音效 / 均衡器

**结论：不能用酷狗官方蝰蛇音效，改做本机十段均衡器。**

- `server/vendor/kugou-api/module/effects_match.js`、`effects_brand.js`、`effects_brand_detail.js`、`effects_artist.js`、`effects_car_brand*.js`、`get_mode_info.js`、`get_model.js` 是酷狗「音效」接口。
- 匿名探测（无账号 cookie，仅虚拟设备标识）`effects_match`、`effects_brand_detail`、`effects_artist`、`get_mode_info` 均返回 `status=1`：条目包含 `id/name/icon/privilege/sound/sound_bk/vpf/vpf_bk`。`sound`/`sound_bk` 指向 `.irs` 脉冲响应，`vpf`/`vpf_bk` 指向 `.vpf` 资产；没有均衡器频段中心频率或增益数组等可本地应用的 DSP 参数。
- `.irs`/`.vpf` 需要酷狗客户端专用音效引擎与授权；按项目原则不下载、不复制、不逆向这些资产，也不把本机均衡器命名为「蝰蛇音效」或冒充官方音效。
- 本地实现同样不复制参考项目代码：参考 MeloX / PEACE 的系统 Equalizer 与软件处理器思路后，用 Kotlin 独立编写 RBJ peaking biquad 十段 DSP。

## 2. 本机均衡器实现

- **模型/持久化**：`core:data/.../AppleModels.kt` 新增 `EqualizerPreset`（原声/流行/摇滚/古典/人声/电子/低音增强/高音增强/自定义）、`EQUALIZER_BAND_COUNT=10`、`EQUALIZER_MAX_GAIN_DB=12f`、`sanitizeEqualizerGain/Bands`、`parse/formatEqualizerBands`，`AppleSettings` 增加 `equalizerEnabled/equalizerPreset/equalizerBands`；`AppleStore` 在 `cleartune_apple_v2` 保存 `equalizer_enabled/equalizer_preset/equalizer_bands`（默认关闭、原声、全 0，非法值夹取补齐）。
- **DSP**：`app/.../AudioEqualizer.kt`
  - `EqualizerCurve` 提供十段中心频率 `31/62/125/250/500/1k/2k/4k/8k/16k Hz`、预设曲线、半量自动 preamp（按最大提升的一半衰减，降低削波）与 `PlaybackEqualizer` 进程内 `@Volatile` 快照。
  - `EqualizerDsp` 纯 Kotlin 浮点 biquad 级联（Q=1.41，-12..+12 dB；关闭/全 0 完全直通；输出夹在 ±1）；测试友好。
  - `EqualizerAudioProcessor` 继承 Media3 `BaseAudioProcessor`：只接管 16-bit mono/stereo PCM，其它格式 `onConfigure` 返回 `NOT_SET` 直通；关闭时内部 bypass，不重建音频链；`onFlush`/`onReset` 清滤波器记忆。
  - `EqualizerRenderersFactory` 覆盖 `DefaultRenderersFactory.buildAudioSink`，通过 `DefaultAudioSink.Builder.setAudioProcessors(...)` 挂载处理器，强制 `enableFloatOutput=false` 以保证 PCM16 路径一致。
- **播放服务**：`PlaybackService.onCreate` 读取设置并 `PlaybackEqualizer.apply(settings)`，以 `EqualizerRenderersFactory` 创建 `ExoPlayer`；不改 `FadingPlayer`、音质切换、淡入淡出、睡眠定时。
- **ViewModel**：`init` 应用快照；`setEqualizerEnabled`、`setEqualizerPreset`、`setEqualizerBand`（0.5 dB 量化，拖动自动切「自定义」并开启）、`resetEqualizerBands` 同步持久化与 `PlaybackEqualizer` 实时生效。
- **设置 UI**：`SettingsScreen.kt` 增加第 7 个分类「音效」（7 栏时 `CtMochiTabRow` 启用 `scrollable`）。页内为「均衡器」开关、9 个预设单选行、自定义十段 `CtCapsuleSlider`（复用播放页音量滑杆）+ 重置行；全部走现有 Mochi 组件，文案明确「本机处理、不改变官方音源，也不使用酷狗蝰蛇音效」。

## 3. 歌单封面缺失排查

### 3.1 对照结论（其他项目与接口字段）

| 来源 / 端点 | 封面字段 | 创作者头像字段 | 本项目旧行为 | 本轮处理 |
| --- | --- | --- | --- | --- |
| 推荐歌单 `/v2/special_recommend` → `special_list` | `imgurl`、`flexible_cover`（实测同值） | `pic`（`kugouicon/165/...`） | `imgurl/flexible_cover/pic/cover` 依次取，`imgurl` 非法时可能错用头像 | 推荐场景 `includePicFallback=false`，不拿 `pic` 当封面 |
| 远端歌单详情 `/pubsongs/v2/get_other_list_file_nofilt` → `list_info` | `pic`（`c1.kgimg.com/custom/...` 或 `imge...`） | `create_user_pic` | 可取到 `pic` | 保留 `pic` 回退，并补别名；详情 hero/环境取色在 meta/route 缺失时回退首曲封面 |
| 账号歌单 `/v7/get_all_list` | `pic`（也可 `imgurl/cover`） | `list_create_username` 等无独立头像封面键 | `pic/imgurl/cover/...` | 改为逐别名校验 `http(s)`，补 `flexible_cover/coverUrl` |

- **其他项目对照**：
  - MakcRe `top_playlist.js`（`/v2/special_recommend`）、`playlist_track_all.js`（`/pubsongs/v2/get_other_list_file_nofilt`）、`user_playlist.js`（`/v7/get_all_list`）与本项目现行端点一致。
  - Samoyed：推荐歌单只读 `imgurl`（`flexible_cover` 兼容项目亦有）；详情/账号歌单读 `pic`；`normalizeKugouImageUrl` 拒绝猜测相对文件名，只把酷狗域名的 http 升为 https。
  - MeloX：`kugouArtworkUrl` 递归查找 `imgurl/img_url/sizable_cover/cover/cover_url/pic/...`，账号与推荐共用；不影响字段优先级结论。
  - PEACE：推荐/社区歌单按 `imgurl/flexible_cover/cover/pic` 取封面，并注明 `/top/playlist` 的 `songcount` 常缺失；`pic` 仅在无 `imgurl/flexible_cover` 时兜底。
  - 时音（shiyin）：推荐歌单 schema `RecommendPlaylistItem` 只有 `flexible_cover`；搜索歌单为 `img`；账号歌单 `UserPlaylistItem.pic`。
  - Moetune / QsMusic：账号歌单按 `pic → cover → imgurl`；与扩展后的本项目一致。
- **其他项目未发现的额外封面字段**：无。本轮是补齐别名与避免把创作者头像误认成推荐歌单封面，并让非法首别名继续尝试后续有效值。

### 3.2 酷狗链接核验

- `normalizeCover` 统一：`//`→`https://`、`http://`→`https://`、`{size}`（忽略大小写）→`400`；`KugouArtworkSizePolicy` 对 ≤200px 显示面再降到 150px，带签名参数的 URL 不改写。
- 2026-12-27 用 `curl` 匿名验证公开 CDN HTTPS：
  - `c1.kgimg.com/custom/{150,400}/...jpg` → 200 image/jpeg
  - `imge.kugou.com/soft/collection/{150,400}/...jpg` → 200
  - `imge.kugou.com/mcommon/{150,400}/...jpg` → 200
  - `imge.kugou.com/stdmusic/{150,400}/...jpg` → 200
  - `singerimg.kugou.com/uploadpic/softhead/{150,400}/...jpg` → 200
- 因此现有公开封面链接与尺寸重写策略是有效的；未触碰任何带签名的播放 URL。
- **仍可能「没有封面」的真实情况**：
  - 用户新建的云歌单在官方侧尚未设置自定义封面（`pic` 为空）：本机行回退为首曲封面或渐变+图标占位，不伪造封面。
  - 上游只给相对文件名（如 `custom/xxx.jpg` / `stdmusic/xxx.jpg`）时当前不猜测拼接，显示真实占位；参考项目 Samoyed 同样拒绝猜测。若后续真实回包证明出现该形态，再按官方上传返回格式补前缀。
- **改动文件**：`KugouNormalize.kt`（新增 `firstNormalizedCover`、扩展别名、`normalizePlaylist(includePicFallback)`，各归一化改用逐别名校验）、`EmbeddedCatalog.kt`（推荐歌单传 `includePicFallback=false`）、`EmbeddedAccount.kt`（账号歌单封面别名）、`DetailScreen.kt` / `AppleRoot.kt`（远端歌单封面缺失回退首曲封面）；历史 Node 网关 `server/src/normalize.js`、`server/src/upstream.js` 同步语义（尺寸仍 320，保留测试兼容）。

## 4. 验证与证据层级

- **Node**：`cd server && node --test test/*.test.js` → **29 项全过**（新增 1 项歌单封面测试）。
- **Android**：`cd android && gradle.bat testDebugUnitTest assembleDebug --console=plain` → **BUILD SUCCESSFUL**；**45 套件 237 项，0 失败 0 错误**。新增：
  - `android/app/.../AudioEqualizerTest`（4 项）：频段/预设契约、关闭与全 0 直通、1 kHz 提升/衰减响应、输出夹取、reset 清状态。
  - `core:data/.../EqualizerSettingsTest`（3 项）：默认值、序列化往返、脏数据夹取。
  - `core:data/.../embedded/PlaylistNormalizeTest`（5 项）：推荐封面不取头像、头像不当封面、详情 `pic` 封面、非法首别名回退、别名/大小写占位兼容。
- **产物**：`dist/wuku-debug.apk`，**76,896,626 bytes**，SHA-256 `3f9beed11b71261c5ecc89b1b294e6e45211e3e74a59fca3652ca50227d9a64e`（已由 `app/build/outputs/apk/debug/app-debug.apk` 复制）。
- **未验证**：
  - 本轮全程无在线模拟器（`adb devices` 为空），**未安装、未启动、未实机试听**；均衡器在 ExoPlayer 音频链中的实际听感、切歌/暂停/seek 时是否断流、空口/耳机/蓝牙输出表现、设置页「音效」UI 布局截图均未实测。
  - 真机/低端/平板/宽屏/TalkBack/系统动画缩放 0 未测；EQ 处理器为 16-bit mono/stereo 路径，其他格式直接直通（不能承诺 hi-res 浮点或环绕声均衡）。
  - 歌单封面修复仅基于源码对照、已有脱敏回包与公开 CDN 探测；未登录真实账号复测「我收藏」列表。
