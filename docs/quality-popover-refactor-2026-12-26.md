# 音质弹层重构（2026-12-26）

> 范围：播放页进度行「音质」入口。沿用 `docs/player-lyrics-motion-upgrade-2026-12-25.md` 的锚定浓玻璃 morph 体系，不改取流/权益核验口径。

## 1. 问题

旧实现为底部 `AnimatedVisibility` 面板，`tintOverride = playerPanelTint(..., dense = false)` 半透明玻璃叠在播放页上：歌词与爱心/「…」按钮透出并与面板文字重叠，状态与档位混排、难读。

## 2. 参考项目做法（仅只读源码对照）

| 项目 | 位置 | 可借鉴点 |
| --- | --- | --- |
| MeloX-Android | `MeloXQualitySelectionOverlay.kt` | 明确展示当前档位、请求档位与来源；修改偏好归设置 |
| Samoyed-Music | `PlayerMoreSurfaces.kt` `PlayerQualityInformationSurface` | 强玻璃表面；标题/当前/权益说明 + 可选档位列表；窄屏底部弹层、宽屏对话框 |
| PEACE-MUSIC | `IosGlassMenu.kt` `QualityMenuCard`、`SettingsScreens.kt` `DefaultQualitySheet` | 从胶囊锚定弹出的玻璃菜单；行内含副标题/标记/选中对勾 |
| QsMusic | `PlayerToolsSheet.kt` `qualityMenu` | 从音质标签锚定 morph 菜单；真实可用档位 + 码率；加载时角标降暗 |

结论：采用与 Aa/定时/队列一致的**锚定浓玻璃 morph 浮层**，锚定音质角标；不再使用底部半透明面板；用紧凑状态胶囊 + 逐行档位替代大段堆叠头部。

## 3. 实现

- 状态：`AppleUiState.qualityAnchor`（`Rect?`，null=关闭）；`AppleViewModel.toggleQualityPanel(anchor)` / `closeQualityPanel()`；切歌、打开队列/定时、退出播放页时收起。
- 入口：`PlayerScreenNext.kt` 进度行音质角标经 `onGloballyPositioned` 记录根坐标传给 `toggleQualityPanel`；展开时 `immersiveEligible` 排除、底部面板收起。
- 浮层：`Overlays.kt` `QualityMorphHost` 使用 `GlassMorphOverlay`（原 `MorphPlacement.Anchored(maxWidthDp = 280f)`；2026-12-26 后续按用户要求改为 `MorphPlacement.AnchoredCentered(maxWidthDp = 280f)`：水平居中、垂直贴近角标上方，仍从角标原地 morph 展开，见 `docs/player-ui-fixes-2026-12-26.md`；`denseTint = true`、`cornerDp = 24f`、`scrimMaxAlpha = 0.18f`），内容为 `PlayerQualityPanel`。
- 内容：
  - 标题「音质」；切换验证中显示转圈 +「正在验证 X…」。
  - 双状态胶囊：`当前播放`（仅已核验实际档位，否则「尚未核验」；与默认一致时高亮）与 `默认档位`。
  - 档位行（`PlaybackQuality.entries`，`compact = true`）：标准/高品质/无损及码率说明；已核验且正在播放的行带「正在播放」标签；验证中的目标行显示行内转圈并禁用其余行；失败或降档不改默认。
  - 底部说明精简为两行：切换即验证并更新默认档位；可用档位由音源与账号权益决定，失败或降档不计成功。
- 组件：`CtSettingText`/`CtRadioRow` 增加可选 `tag`、`busy`、`compact` 参数，不影响设置页与睡眠定时调用方。
- 规则：`qualityRowState` / `qualityPlayingMatchesDefault`（`PlayerScreenNext.kt`）配 `QualityRulesTest` 单测。

### 3.1 尺寸与遮挡修正（同日追加）

- 体积：弹层最大宽度 320 → 280dp，头部/行/底部说明收紧，`estimatedHeightDp` 360 → 300；`CtRadioRow(compact = true)` 行最小高 68 → 52dp、标题 15sp/说明 12sp。
- 遮挡根因：`anchoredMenuTarget` 原先把弹层边缘与触发控件边缘对齐（`target.right = anchor.right`、`target.bottom = anchor.bottom`），所以所有锚定弹层静止后都压在触发按钮上。
- 修正：`anchoredMenuTarget` 增加 `gap`（`GlassMorphOverlay` 传 8dp），面板放在触发控件旁边而非其上；首选朝屏幕中心一侧，放不下时翻到另一侧，再按边距钳制。作用于音质、睡眠定时、队列、Aa、⋯ 歌曲菜单全部锚定浮层；动画仍从控件原地 morph 展开。

## 4. 验证

- `gradle testDebugUnitTest assembleDebug`：BUILD SUCCESSFUL；36 套件 201 项 JVM 测试全过（app 26/134，core:data 9/64，core:designsystem 1/3）。`GlassMorphRulesTest` 更新间距/翻边断言并新增翻边用例。
- 产物：`dist/wuku-debug.apk` 94,006,790 bytes，SHA-256 `ae7a759adfba565eb06abf1d9f8550e6b5a8d631a5716d314c72691ac097eb3f`。
- MuMu 模拟器（emulator-5554）实测：
  - 点按进度行音质角标：280dp 紧凑浓玻璃浮层出现在角标上方，角标「标准 · 默认」完整露出且不被遮挡，歌词/爱心不再与面板文字重叠；
  - 待播/冷恢复状态显示「当前播放 尚未核验」「默认档位 标准」，三档行与底部说明完整可读；
  - 切到高品质：验证中显示「正在验证 高品质…」、行内转圈、其余行禁用、旧默认胶囊不虚高；完成后双胶囊均为高品质、该行带「正在播放」与选中态；切回标准后浮层关闭，角标恢复；
  - ⋯ 歌曲菜单出现在 ⋯ 下方偏左，「…」按钮完整露出；睡眠定时面板出现在定时按钮上方偏左，定时按钮完整露出。
- 未测：真机/宽屏、无权益账号触发失败/降档提示的本次回归（沿用既有核验口径）。
