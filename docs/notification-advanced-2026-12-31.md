# 播放通知栏进阶版（2026-12-31）

> 仅模拟器实测；真实账号写操作、真机/锁屏/蓝牙与系统媒体卡片上的按钮点按尚未逐项验证。

## 1. 借鉴范围

只借鉴可观察交互，独立用 Kotlin 实现，不复制参考项目代码/图标：

- QsMusic：`setSessionActivity` 点击通知回 App；`setMediaButtonPreferences` + custom command 发布收藏按钮。
- MeloX：左右两个自定义槽位（播放模式/收藏），图标与文案随实时状态变化。
- 时音：`MediaButtonReceiver` 声明、渠道重要性只创建不覆盖。
- MoeTune/时音：中文渠道名、白色单色小图标。

## 2. 实现内容

- **渠道**：`PlaybackService.createPlaybackNotificationChannel()` 创建 `cleartune_playback`（“正在播放”，`IMPORTANCE_LOW`，无声音/震动/灯，无角标，锁屏公开）；启动时删除旧的 Media3 `default_channel_id`，避免设置里出现重复条目。字符串在 `app/src/main/res/values/strings.xml`。
- **通知模板**：`DefaultMediaNotificationProvider.Builder` 指定新渠道与中文渠道名；小图标用自有白色单色音符矢量 `R.drawable.ic_music`，不是 Media3 默认圆形播放图标。
- **点击通知**：`MediaSession.Builder.setSessionActivity(PendingIntent)` 带 `PlaybackSession.ACTION_OPEN_PLAYER` 启动 `MainActivity`；`MainActivity` 改为 `singleTop`，`onCreate`（仅首次）与 `onNewIntent` 交给 `AppleViewModel.handleOpenPlayerIntent`——关闭设置/个人中心/歌曲菜单/弹窗等覆盖层后打开全屏播放页，无队列时无操作。
- **媒体按键**：Manifest 注册 `androidx.media3.session.MediaButtonReceiver`（`MEDIA_BUTTON`）。
- **通知按钮（固定两枚，不做槽位自定义设置）**：
  - 播放模式：`SLOT_BACK_SECONDARY` + `SLOT_OVERFLOW`，图标随真实 shuffle/repeat 状态映射（顺序=自绘 `ic_notification_order`、列表循环=RepeatAll、单曲循环=RepeatOne、随机=Shuffle），点按按同一顺序轮换并写真实的 `shuffleModeEnabled/repeatMode`。**顺序播放不使用 Media3 `ICON_REPEAT_OFF`**：该内置资源 `fillAlpha=.3`，作为默认模式会呈现成灰暗的“禁用”态；改为 `ICON_UNDEFINED + setCustomIconResId` 的自绘不透明白色“列表+播放箭头”图标。
  - 喜爱：`SLOT_FORWARD_SECONDARY` + `SLOT_OVERFLOW`，空心/实心爱心与文案随已确认的收藏状态变化；点按调用 ViewModel 的 `toggleFavorite`（沿用登录态官方同步/未登录本机保存与 pending 防重入），不另写旁路。
  - UI 不在线（ViewModel 已清理）时隐藏喜爱按钮，只保留播放模式；不猜测收藏状态。
- **纯规则**：`NotificationButtonRules.kt` 负责从“有无当前曲目/收藏桥是否就绪/是否已收藏/当前模式”生成按钮规格，`PlaybackService` 负责映射为 Media3 `CommandButton`。
- **桥接**：`PlaybackSession` 增加通知动作常量、ViewModel 收藏查询/切换闭包与刷新回调；`syncFromController`（300ms ticker）和收藏写成功后都会请求服务刷新按钮，服务侧比对规格后仅变化时调用 `setMediaButtonPreferences`。
- **封面**：沿用 `buildMediaItem` 已设的公开 `artworkUri`，Media3 默认通知自己加载大图；未新增缓存/签名 URL 逻辑。

## 3. 文件

- `android/app/src/main/java/com/cleartune/music/apple/NotificationButtonRules.kt`（新增）
- `android/app/src/main/java/com/cleartune/music/apple/PlaybackService.kt`
- `android/app/src/main/java/com/cleartune/music/apple/AppleViewModel.kt`
- `android/app/src/main/java/com/cleartune/music/MainActivity.kt`
- `android/app/src/main/AndroidManifest.xml`
- `android/app/src/main/res/values/strings.xml`
- `android/app/src/test/java/com/cleartune/music/apple/NotificationButtonRulesTest.kt`（新增 4 项）

## 4. 验证

- `gradle testDebugUnitTest assembleDebug` 成功；**50 套件 272 项全过**（0 失败/0 跳过）。
- 产物 `dist/wuku-debug.apk`：62,429,339 bytes，SHA-256 `585565f2829dcefb1eac18c5520e6908a91922847c25070cd194c49b980cd2ec`；`adb -s emulator-5554 install -r` 成功，冷启无崩溃。
- 模拟器（MuMu Android 16 多虚拟屏）实测：
  - `dumpsys notification`：`cleartune_playback` 存在，`mName=正在播放`、`mImportance=2`、`mSound=null`、`mVibrationEnabled=false`、`mShowBadge=false`；旧 `default_channel_id` 已 `mDeleted=true`。
  - 播放 3 秒再暂停：通知记录 `channel=cleartune_playback`、`flags=ONLY_ALERT_ONCE|NO_CLEAR|FOREGROUND_SERVICE`、`category=transport`、`actions=5`、`vis=PUBLIC`、小图标为本应用 `ic_music` 资源、标题/歌手正确、`largeIcon` 为 157×157 封面位图；暂停后通知保留（NO_CLEAR）。
  - `dumpsys media_session`：自定义动作显示为 `播放模式：顺序播放`、`添加到喜爱的歌曲`/`取消喜爱`；顺序播放的 `mIcon=2130968595` 对应本应用 `drawable/ic_notification_order`（不再指向 Media3 `repeat_off`）；会话有 `launchIntent=PendingIntent`（sessionActivity），`MediaButtonReceiver` 已注册。
  - 截图：`docs/screenshots/notification-shade-2026-12-31.png`（系统媒体卡片：音符小图标、标题/歌手、上一首/进度/下一首、自绘不透明顺序播放图标、爱心）；`docs/screenshots/notification-open-player-2026-12-31.png`（`ACTION_OPEN_PLAYER` 触发的全屏播放页）。顺序播放图标与爱心同为不透明白色，修复前 30% 透明度的灰暗观感已消失。
  - 通过 `am start -a com.cleartune.music.OPEN_PLAYER -n com.cleartune.music/.MainActivity` 验证 `onNewIntent` 打开播放页。

## 5. 未验证/边界

- 未点击真实通知按钮（MuMu 多虚拟屏 `input -d` 未命中通知栏卡片坐标；只读核对了自定义动作与图标已发布）。收藏按钮未做真实账号点击，避免触发官方云写入；播放模式轮换同样未做端到端点击。
- 进程被杀后点击通知冷启、锁屏媒体面板、蓝牙/耳机实体按键、真机/低端机/耗电未测。
- 未实现通知按钮左右槽位/显示开关的用户设置项（当前固定：播放模式 + 喜爱）；无 Android Auto/OEM 歌词通知。
