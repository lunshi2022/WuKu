# 歌曲高潮标记与歌词候选回退（2026-12-26）

## 1. 歌曲高潮（官方接口，仅真实数据）

- **数据源**：酷狗官方 `GET https://expendablekmrcdn.kugou.com/v1/audio_climax/audio?data=[{"hash":"..."}]`，标准 Android 参数签名（`KugouTransport`，appid 1005 / clientver 20489）。仅在 32 位十六进制音频 hash 合法时请求；解析 `data` 数组或根数组，取 `start_time`/`end_time`（毫秒）且要求 `start >= 0 && end > start`。
- **同曲不同版本 hash**：上游会按请求 hash 解析到同一首歌的规范音频版本，并返回另一个 `hash` 的行。例如《星河之下》请求 hash `A740…`，上游返回同曲行（`audio_name=星河之下`，hash `A14D…`，`start_time=78700`、`end_time=108800`）。解析时优先精确 hash 行，否则接受上游返回的首个有效区间行；参考实现（时音等）同样不按 hash 丢弃返回行。此前严格丢弃不同 hash 行导致《星河之下》误判无高潮。
- **进度轨标记**：`PlayerRules.climaxStartFraction` 把官方 `startMs/totalMs` 映射为 0..1；`MeloXMediaRail` 仅在进度轨有效时于已播放段下方画一枚小圆角竖标（起点位置）。已播进度覆盖后自然不可见，与参考项目一致；无官方区间时不画任何估算标记。
- **点击/拖动吸附**：`PlayerRules.snapToClimaxStart` 在手指点击或拖动落在官方起点 ±3000ms 磁吸区内时，把预览时间与最终 seek 目标吸附到精确的官方 `startMs`；超出磁吸区保持线性定位。拖动中的时间文字和歌词预览同步使用吸附后的位置。
- **已移除「试听高潮」**：播放页 `⋯` 菜单不再提供试听高潮入口，也不再自动跳播/在 `endMs` 暂停；`playClimaxPreview`/`completeClimaxPreviewIfNeeded` 与相关状态均已删除。
- **无数据行为**：官方无区间、hash 非法或请求失败时不伪造、不画标记。
- **参考项目做法**：时音（shiyin-music）用 `ClimaxSliderTrackShape` 仅在 Slider 轨道内绘制起点标记，`onChanged`/`onChangeEnd` 按线性 `value` 直接 seek，没有吸附；其 Slider 触控 overlay 半径 10–14（紧凑 10），标记本身不单独响应点击。md3Music/Aurora 等只封装了 `/v1/audio_climax/audio`，未做标记 UI。因此吸附是本项目额外增加的交互，不复制参考代码。
- **边界**：官方数据仅覆盖已收录歌曲；未对全部曲库做覆盖率统计；真机/低端未验。

## 2. 歌词「暂无歌词」排查与修复

### 问题
《星河之下》在官方 App 有歌词，本应用显示「暂无歌词」。

### 根因
`/v1/search` 多次返回同名的多个候选。旧 `pickLyricCandidate` 只取评分最高的单个候选：
- 第 1/2 候选歌手名与曲目元数据**完全一致**（含 `卡修Rui` 等），评分 105，但 `/download` 返回 `contenttype=2` 的无时间轴文本，KRC/LRC 解析均 0 行；
- 真正带时间轴 KRC 的候选（歌手串含 `卡修`，与元数据差一个声部）评分 92，被丢弃；
- 因此 `lyricsFor` 直接返回 `EMPTY`，UI 显示「暂无歌词」。

### 修复
- 将 `pickLyricCandidate` 改为 `rankLyricCandidates`：返回按分数降序排列的全部合格候选（同分保持上游顺序，`id`/`accesskey` 缺失或标题不匹配者剔除）。
- `lyricsFor` 对每次搜索的排名前 5 候选逐个尝试：先 `/download?fmt=krc`（词级时间轴），失败或无可用行再试 `fmt=lrc`；只有拿到可解析的带时间轴行才 `available=true`。无时间轴文本（`contenttype=2`）仍不展示为同步歌词；全部失败时保留首个失败原因。
- 新增合成测试 `LyricCandidateRankingTest`：验证完全匹配候选排前但保留后备候选、过滤无效候选、同分保持上游顺序。

### 验证（模拟器，真实账号与真实上游）
- 修复后同一首歌进入播放页直接显示逐词歌词（含 KRC 词级时间轴），不再出现「暂无歌词」。
- 诊断期间临时加的日志/探测测试均已移除；交付 APK 不含 `LyricProbe` 符号。

## 3. 验证记录
- 单元测试：`testDebugUnitTest assembleDebug` 全过，共 40 套件 224 项 0 失败。
  - `KugouClimaxTest`：响应解析、规范版本回退、精确 hash 优先、非法区间忽略、请求形状、非法 hash 拒绝。
  - `ClimaxRulesTest`：起点比例映射、无效区间、±3s 磁吸区内吸附/区外保持/边界与无效输入。
  - `LyricCandidateRankingTest`：歌词候选排序/过滤。
- 模拟器端到端：
  - 有高潮数据曲目（《Paraglider》）：进度轨在官方起点约 0:42 显示标记。
  - 《星河之下》：修复规范版本回退后，进度轨在约 1:18（78.7s/228s ≈ 34.5%）显示标记；点击进度轨高潮标记左右约 1s 处均吸附并 seek 到 78,706ms；点击偏离约 3.1s（区外）按线性位置跳到约 81.8s，不吸附。
  - 播放页 `⋯` 菜单已无「试听高潮」，仅保留从头播放/下一首播放/收藏/添加歌单。
  - 《星河之下》歌词修复后正常显示，候选回退生效。
  - 无官方数据的曲目不画标记。
- APK：`dist/wuku-debug.apk`，94,006,790 bytes，SHA-256 `31c57f2c480908ed8b217d680c7b9b6a7ae79e8744627569b7163774cce44d9b`。
- 未验证：真机、低端性能/耗电、全曲库高潮覆盖率、宽屏/平板。
