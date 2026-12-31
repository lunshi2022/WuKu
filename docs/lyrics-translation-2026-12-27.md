# 歌词官方翻译（歌声翻译）— 2026-12-27

## 结论

无酷在歌词页、封面页三行歌词与设置中显示**酷狗官方歌词自带的翻译**，不做机器翻译、不伪造译文：

- 数据源：KRC 明文中的 `[language:<base64>]` 变体轨（`content[].type == 1` 为翻译；`type == 0` 是罗马音/音译，不取）。
- LRC 回退：同一时间戳连续两行、文本不同且均可显示时，第二行并入第一行作为官方译文（兼容双语 LRC）。
- 没有官方译文时 UI 不显示任何翻译控件/占位，不提示"翻译中"或"暂无翻译"。
- 开关：设置 → 歌词 →「翻译」显示/隐藏（`lyric_translation`，默认开启）；播放页 Aa 浮层仅在当前歌词确实有译文时出现「翻译」行；「恢复默认」重置为开启。

## 上游协议证据（只参考可观察行为，Kotlin 独立实现）

| 参考仓库 | 文件 | 结论 |
| --- | --- | --- |
| Samoyed0107/Samoyed-Music | `KugouLyricsProvider.kt`（`parseLanguageExtensions`、`alignLanguageExtensions`）+ 单测 | `type=1` 翻译、`type=0` 罗马音；按原始 KRC 行序对齐；partial null 行保留；尾随空行容忍；内部空行不位移 |
| bamboostrip/shiyin-music | `music_api_lyric_parser.dart`、`test/services/lyric_parser_test.dart`、`lyric_variant_alignment_test.dart` | 变体轨与原始 KRC 时间标签行 1:1（空行/纯音乐段占位保留）；`[时间,文本]` 定时行按时间戳；插入的声明/版权头行剔除后对齐；支持 URL-safe 无填充 Base64 |
| li-ming1/meliora | `src/ui/lyrics/krc.rs` | `type=1` 翻译、`type=0` 音译；按行索引；坏块静默忽略 |
| Techuouo520/Folia-rust | `crates/folia-lyrics/src/tagged.rs` | `type=0` romanization、`type=1` translation；无填充 Base64 |
| Ink-Stained-Clouds/qplayer-kugou-plugin | `src/krc.js` | `type=1` 翻译 / `type=0` 音译；按原始定时行索引 |
| VincentZyu233/lazer-plugin-kugou | `kgm/krc.lua`、`docs/plan/...KRC歌词原理调研...md` | 给出真实 JSON 示例：`type=1` 每行翻译（单元素数组）、`type=0` 逐字罗马音；`type=1` 才提取 |
| md3Music | `tmp/research/md3_kugou_api_client.dart` | 指出"翻译只在 KRC `[language:]`，LRC 接口无翻译"；其 `language` 字段说明与其他实现有冲突，未采用；但其"多元素行按空格拼/空行占位/按时间合成 LRC"可作为旁证 |

真实载荷示例（来自 lazer-plugin-kugou 调研文档）：
`{"content":[{"type":1,"lyricContent":[["翻译一"],["翻译二"]]},{"type":0,"lyricContent":[["gua","feng"]]}]}`。

本轮曾尝试用 Node 匿名调 `lyrics.kugou.com/v1/search` 拉真实 KRC 验证，上游返回 403，未取得实时样本；协议结论来自上述多个独立实现与合成测试。

**2026-12-27 模拟器实测（已通过）**：安装交付 APK 后在 MuMu 模拟器（`127.0.0.1:16384`，display 7）播放一首英文歌曲并打开全页歌词；截图确认每行英文下方显示酷狗官方中文译文（例如 "Then you disappeared for weeks to pout" 下方为「然后你就消失了数周」），当前行译文高亮、邻行随主歌词渐隐，对齐与行距正常；logcat 无崩溃。该验证覆盖竖屏全页歌词；后续横屏打磨（同文件 §3 与 `docs/landscape-player-polish-2026-12-27.md`）又在 3200×1440 横屏播放页实测了右栏三行歌词当前行译文与横屏全页歌词译文，显示正常、无裁切。

## 实现

数据层（`core/data/.../embedded/KugouLyrics.kt`，全部 internal）：

- `parseKrc` 先收集原始 KRC 定时行（含 `[2000,1000]` 这类空文本占位行），再解码 `[language:]`：
  - Base64 兼容 URL-safe（`-`/`_`）与缺少 `=` 填充；
  - 取首个 `type == 1` 且 `lyricContent` 非空的轨；`type == 0` 忽略；
  - 行内 `null`、空数组 `[]` 保留为空占位；
  - 多单元格去重、trim 后以换行连接；空单元格丢弃。
- 对齐规则（保守，避免错位显示错误译文）：
  - 标准索引模式：变体行数 == 原始定时行数时 1:1 直挂；多出尾随空行允许；少行仅当剩余主歌词行均为空占位且非空译文不落在空主行上时允许；否则尝试剔除变体声明/版权头行再对齐；仍不匹配则整轨译文丢弃，保留原文。
  - 定时行模式：严格 `[number, text]` 双元素行按时间戳匹配；无时间的行按顺序补给未命中行；多列数字开头行不被误判为定时行。
- 过滤：空白译文、与原文忽略大小写/标点后相同的文本、含"谐音标注"或同时含"著作权"+"享有"的声明行均不展示；占位仍保留以维持对齐。
- LRC：同时间戳相邻行合并，第二行文本与首行不同且均可显示时作为译文；同时间戳声明头行直接丢弃；同文重复行保留原文行、不当作译文。
- 输出：`TimedLine.translation` → `lineToJson` 的 `translation` 字段（仅非空时写入）。

模型/状态：

- `AppleModels.kt`：`LyricLine.translation: String?`；`LyricsUi.hasTranslation`（只有真实存在非空译文才为 true）；`AppleSettings.lyricTranslation = true`。
- `AppleStore.kt`：`cleartune_apple_v2` 读写 `lyric_translation`。
- `AppleApi.kt`：解析 `translation` 字段进 `LyricLine`。
- `PlayerRules.kt`：`LyricAppearance.showTranslation` 由设置映射；该设置只影响呈现，不改时间轴/取流。
- `AppleViewModel.kt`：`setLyricTranslation`；`resetLyricAppearance` 同时恢复默认开启。

UI：

- 全页歌词（`LyricsStage.kt` `MeloXSyncedLyrics`）：主行下方显示译文，字号约 0.48×主行（最小 12sp），颜色随当前行亮度变化，跟随对齐与滚动；无译文的行不占额外文字。无障碍描述包含译文。
- 封面页三行歌词（`MeloXThreeLineLyrics`/`TickerCurrent`）：当前行下方显示单行译文（超出省略）；存在可显示译文时三行容器高度增加 `22dp × 字号缩放`，`MeloXArtworkPage` 的 `contentAfterArt` 使用同一 `meloXThreeLineHeight()` 计算，封面尺寸/位置不会与译文重叠；上一行/下一行保持三行结构只显示原文。
- Aa 浮层（`Overlays.kt`）：`state.lyrics?.hasTranslation == true` 时显示「翻译：显示/隐藏」分段。
- 设置 → 歌词（`SettingsScreen.kt`）：外观四行下新增「翻译」显示/隐藏；说明文案明确"仅显示酷狗官方歌词自带的译文；没有官方翻译时不显示，不做机器翻译或伪造"。

## 测试与构建

- `KugouLyricsTest` 新增 6 项（`krcLanguageTrackAlignsTranslationsToRawTimedRowsIncludingBlankLines`、`krcTranslationToleratesTrailingBlankRowsButDiscardsMismatch`、`krcTranslationDropsSameTextVariantHeadersAndJoinsMultipleCells`、`krcTranslationFiltersCopyrightHeaderInPlaceOrDropsAnInsertedHeaderRow`、`krcTranslationSupportsTimedRowsAndTrailingBlankMainLines`、`lrcSameTimestampSecondLineBecomesOfficialTranslation`），覆盖：URL-safe 无填充 Base64、空行/纯音乐段占位、尾随空行、行数不齐丢弃、type=0 忽略、同文过滤、谐音/版权声明过滤、多单元格去重、插入头行、定时行、主歌词尾空行、LRC 同时间戳合并/同文/声明行。
- `SettingsBehaviorRulesTest`：默认开启、设置映射、`hasTranslation` 只有在真实译文存在时为 true。
- 构建：`testDebugUnitTest assembleDebug` 通过，45 套件 / 244 项全过（0 失败 0 错误）。
- 交付：`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `b4f177be204916627913d6f96d4b25f48b5766dcddce18d8a77f7fa122659493`（含横屏打磨；后续音量去头/宽屏沉浸修改后的最终包见 `docs/landscape-player-polish-2026-12-27.md` §5）；已 `adb install -r` 到 MuMu 模拟器（127.0.0.1:16384）并成功冷启动，logcat 无 FATAL。

## 未验证 / 边界

- 未在真机验证；竖屏全页歌词与横屏播放页（compact 三行歌词/全页歌词）已在模拟器用真实带官方译文歌曲实测通过；竖屏封面页三行歌词的译文高度与排版尚未单独截图复核。
- 翻译仅来自酷狗官方 KRC/LRC；对没有官方译文的歌曲（包括绝大多数中文歌）不会显示翻译，不会调用任何在线/离线机器翻译。
- 未实现罗马音/音译显示（type=0 明确忽略，避免与翻译竞态或中罗混排）；如后续需要应作为独立开关和独立字段。
