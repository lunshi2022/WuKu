# 无酷 UI 统一与新播放器进展（2026-12-20）

> 状态：第一阶段与播放器 P0 主切片已落地，仍在继续全站迁移。基线仍为 2.7.0 debug；不把本轮当作全站统一完成或发布验收。规范见 [UI 设计标准](ui-design-standard.md)，审计见 [动效审计](ui-motion-audit-2026-12-20.md)。

## 1. 本轮已落地

### 1.1 公共设计基元与设置页

- `apple/CtComponents.kt`：显式间距/圆角/暖调分组调色板，新增 `CtSettingGroup/CtGroupDivider/CtSettingRow/CtToggleRow/CtRadioRow/CtSegmented/CtSegmentedRow/CtSwitchVisual/CtIconAction/CtPageTopBar`。材质角色仍是主题适配层，未复制任何参考仓代码或资产。
- `apple/SettingsScreen.kt`：设置从原生不透明底部弹层改为正常全屏推入页；固定返回顶栏、最大约 680dp 的居中暖调实底页面、分组实底卡、行内开关、二级单选页。路由为 `SettingsPage.MAIN/QUALITY/APPEARANCE/LYRIC_STYLE/ABOUT`；主列表滚动状态提升，系统 Back 与顶栏返回共用出口。
- 默认音质、外观模式进入单选子页，保存后即时更新；歌词外观进入设置自己的子页，不再销毁设置跳到播放器浮层。关于嵌套保留。移除 `openLyricAppearanceFromSettings` 错误跳转。
- 播放器的 Aa 浮层改用同一 `CtSegmentedRow` 控件；设置和播放器仍各有宿主语境，但控件/取值/持久化只有一份。
- 模拟器已在深/浅暖色下验证设置主页、音质页、外观页、切换与返回。截图在 `tmp/ui/settings-main.png`、`settings-main-light.png`、`settings-quality.png`、`settings-light.png`。

### 1.2 新播放器骨架

- `AppleRoot` 已改挂 `NowPlayingScreenNext`（`apple/PlayerScreenNext.kt`）。旧的 `PlayerScreen.kt` 暂留作历史/测试参考，已不在现行根树；迁移完需清理，不再往旧播放器增加入口。
- 骨架固定为收起键、内容舞台、固定传输层。歌曲级喜爱/更多在常态、全歌词、宽屏都保留；常态不再放 Aa 或歌手行后的音质芯片。
- 一级功能带为等距裸图标：评论 · 沉浸歌词 · 音量 · 队列；歌词为持久入口并显示激活态。随机/循环移入队列头部，队列图标仅用小状态点提示。主播放键是唯一实心 accent，上一首/下一首不再套玻璃圆；收起键保留唯一常驻轻玻璃。
- `PlayerMorph.kt` 的单一封面/标题 hero 保留。沉浸歌词静止或播放器浮层开启时，根层 hero 随状态让位，避免画到弹层/评论之上。
- 模拟器已看：新常态、音量浮层、音质浮层、评论、全歌词可见/静止/唤回；截图在 `tmp/ui/player-next.png`、`player-volume.png`、`player-quality-fixed.png`、`player-comments.png`、`player-lyrics-rest2.png`、`player-lyrics-woken.png`。

### 1.3 真实系统媒体音量

- `SystemVolumeState` 与 `AppleViewModel` 通过 `AudioManager.STREAM_MUSIC` 读取真实 min/max/current/fixed；浮层可见时随既有同步节奏观察系统变化，写入后回读，不以动画假值回显。
- `PlayerVolumePanel` + `CtCapsuleSlider`：辅助带可见入口；浮层含百分比、低/高喇叭、静音/恢复与最大音量操作。滑杆 0..1 映射系统离散档位，拖动有本地草稿；`isVolumeFixed`/不可用时禁用并说明。轨道/拇指按下增厚，触控带 48dp，带 Slider/TalkBack 语义。
- 旧 `controller.volume`/检查点软件增益保留原用途，不冒充系统媒体音量；新浮层只写系统媒体流。
- 模拟器实测 `cmd media_session volume --stream 3 --get`：100 → 点滑杆后 50 → 面板最大按钮恢复 100；另行点静音/恢复：100 → 0（面板回读“已静音”）→ 100；App 文案与系统一致。系统路由固定/蓝牙/真机音量键同步仍需真机验证。

### 1.4 唯一真实音质入口与切换事务

- 进度行时间之间为唯一常驻档位入口，`qualityBadgeLabel` 区分真实实际档、解析中/切换中和未核验的“默认档位”，不再把请求值直接标作实际值；无歌曲经验证时不写“无损实际”。
- `PlayerQualityPanel` 列出当前真实白名单三档，显示“当前播放：实际/尚未核验”和“默认选择”；点击即对当前歌曲调用 `switchCurrentQuality`。
- `PlaybackSession` 在进程内存暂存一次已核验的取流结果供替换同一首使用，不日志、不落盘；`buildMediaItem` 可带一次性的目标档位。`AppleViewModel.switchCurrentQuality` 先预检实际档是否满足请求，原音频在预检期间继续；通过后保存默认、保留队列索引/位置/播放意图替换当前媒体项并 prepare；失败不改默认，提交后异常回滚偏好并清暂存。
- 纯规则 `QualityRules.kt` 已单测：降档/未知/缺失不满足高阶请求，`high` 报告可作为无损及以上成功，UI 永不把请求标签冒充实际。
- 模拟器同一首《只是路过》实测 标准→高品质：日志脱敏回报 requested=320 actual=320 mp3 320kbps，浮层显示“当前播放：高品质 / 默认选择：高品质”；再切回标准显示 actual=128。未完成：实际起播中切换全程听感、拒绝/无权益/降档回滚、真机输出链。

### 1.5 真实只读评论

- `core:data/.../embedded/EmbeddedComments.kt`：直连 `POST /mcomment/v1/cmtlist`，标准 profile、歌曲 `audioId` 作 mixsongid、歌曲评论池 code；不打印原始回包。`AppleApi.songComments` 严格解析真实 id/正文/用户/时间/赞数/回复数及真实总数，过滤隐藏/下架空正文行；未知总数保持 null。
- `AppleUiState.comments/CommentsUi` + ViewModel generation/取消：首载、错误重试、空、不可用、追加中、追加失败保已载列表；切歌旧响应不能覆盖新歌。只读，无点赞/回复/删除/写入假交互，赞数与回复数仅显示真实字段作元信息。
- `CommentsPanel.kt`：播放器内第二内容层；手机底部约 86% 暖调不透明面板，宽屏右侧 pane（≤600dp）；固定标题+真实总数、真实歌曲名、长文 4 行展开/收起、首载/空/错/不可用状态、近底预取与显式加载更多/重试。
- 模拟器实测《只是路过》加载真实评论并显示“34.6万条”，可见真实作者、正文、日期、赞/回复数；滚动后继续出现后续行，长文展开点击已做；追加失败/切歌并发/空评论仅代码与单测层面准备，未做假夹具上线。回复楼中楼与登录后写入属于后续批次，当前界面不伪装可点。

### 1.6 沉浸歌词 v1

- `LyricsStage.kt` 提供 `rememberPlaybackClock`、`LyricFollower`、`LyricsPreviewStage`、`LyricsStageHost`。播放器主进度、预览、全歌词共用一个时钟；控制器快照停止推进超过 1.5s 时冻结外推。预览是单一连续视窗，一个带速度继承的阻尼跟随器驱动去重后的行位置，不再三槽独立 `AnimatedContent`。
- 全歌词每行共用稳定 Text 结构（不再活动行切 FlowRow 重测），行高/焦点只改图形层；视口中心由实际高度计算并扣除 LazyColumn contentPadding，当前句稳定居中；逐字行按行时长用羽化水平渐变表现已唱/未唱，未唱也先可读。保留拖动暂停跟随 + 2.5s 回中/“回到当前”/点句 seek 的路径。
- 沉浸歌词默认由辅助带或预览进入。竖屏播放中静置 5s 后头部/进度/传输/辅助带以淡出+纵向收缩让出底部空间；暂停、面板、错误、按住或拖动时不隐藏；任何触控唤回并重置计时（根 pointerInput 观察 Press/Release）。隐藏态不接隐藏按钮点击，返回先回歌曲舞台；隐藏时读屏焦点是“歌词：当前句。轻点显示播放控件”。
- 模拟器实测：播放进入全歌词，控件可见 → 5s 后全部退让，根 hero 退场、歌词向下伸展；活动句经修正后居中显示；“此刻/不必再回首…”由真实时钟推进；点空白唤回头部 Aa/喜爱/更多、进度、传输与四项辅助带，未误触跳句；系统 Back 从歌词返回普通歌曲舞台。尚未完成真机帧率、长音词级强调回归、手动拖动/快速 seeks/减弱动效实拍。

### 1.7 第二批：通用大面板与「我的」氛围

- `Overlays.kt` 的 `AppleSheet` 已去掉原生不透明 M3 `ModalBottomSheet`：现为根层内的统一暖调近实色大面板，最大宽 680dp 居中、顶部 28dp 圆角、短拖柄、轻量遮罩、淡入+22dp 上移/170ms 收回，Back/点外同一出口，底栏安全区由面板统一处理。歌曲菜单、加歌单、账号权益、播放队列四处共用；队列随机/循环已在该面板头部。模拟器打开“账号与权益”核对：真实权益/今日推荐充数正常显示，面板不再像另一款 M3 App；截图 `tmp/ui/account-sheet.png`。
- `PersonalCenter.kt` 不再用静止不透明 wash。它覆盖 tab/dock/mini，因此自带同源 `FluidBackdrop` 实时氛围（遵循 liveMotion），既遮住底层页面不外漏，也不冻结为平色；顺带统一「我的」及收藏歌单子页的顶栏按钮为 `CtIconAction` 48dp 裸图标。首次仅删除底色导致底层透出，实拍后已改为自有动态氛围并复验正常；截图 `tmp/ui/personal-fluid2.png`。官方档案本轮偶发“暂不可用”，属上游实时核验状态，未用旧数冒充。

### 1.8 第三批：统一 Dialog 家族

- 新增根层 `CtDialogs.kt` 的 `AppleDialog`：与 AppleSheet 同源暖调不透明纸面、28dp 圆角、轻量遮罩、淡入与 0.955→1 短缩放/轻上移、140ms 收回，Back/点外同一出口；不再创建平台 `Dialog` 窗口。面板最大宽约 420dp，点击面板本体消费事件不穿透。
- 已迁移四处：官方扫码登录（原全屏黑 72% 自绘层并入统一遮罩/纸面，白底二维码区保留功能需要；关闭键换 48dp `CtIconAction`）、播放错误/权益说明、新建/重命名/删除歌单输入确认、退出登录危险确认；取消/主/危险按钮命中高度统一到 48dp，危险仍用独立 warning 色，不伪装普通 accent。
- 模拟器经「我的→账号与权益→重新扫码验证账号」打开真实二维码并截图 `tmp/ui/qr-dialog.png`；系统 Back 只关闭对话框回到「我的」，再返回主页正常；AndroidRuntime 无崩溃。播放错误/歌单增删/退出确认共用同一 `AppleDialog`，未逐一构造线上异常或执行危险动作。

### 1.9 第四批：资料库与一级页头收口

- `LibraryScreen.kt` 标题移出滚动列表，固定为一级页头（Accent 眉题 + LargeTitle + 40dp 头像）；列表只在剩余高度滚动，不再把「资料库」当第一项滚走。主页刷新从 36dp 旧圆钮换为 48dp `PlayerBareAction`/21dp 图标，和资料库/我的裸图标页头一致。
- 登录后的“我创建/我收藏”从两块实心 accent 大砖换成统一 `CtSegmented` 中性轨+柔色选中；模拟器已看真实 39 张创建/118 张收藏的分段与选中态。
- 账号条改为暖调半透明 MATTE + 细分隔边；快捷卡从随机白/色渐变与 `glassBorder` 改为同源 `surface` MATTE、24dp 圆角、细分隔边，彩色只留小图标底座与低α装饰；不冒称实时玻璃。
- 本机/云歌单与账号收藏歌单原先两套壳，现共用 `LibraryPlaylistRow`：同一 18dp 圆角行底、50dp/13dp 封面、标题 16sp、辅助 13sp、单一尾部 chevron；真实封面/渐变占位同半径。模拟器截图 `tmp/ui/library-new.png` 与 UI 树确认固定页头、真实歌单封面/数量/同步说明、迷你条与 Dock 正常，无崩溃。

### 1.10 第五批：排行榜/详情收口与旧控件清理

- `BrowseScreen.kt` 刷新改 48dp 裸图标 `PlayerBareAction`；分类筛选从 `ChoiceSegment` 实心 accent 块换统一 `CtSegmented`，五个真实分类等宽、字号克制、选中为柔色底+accent 文字；展开/收起胶囊改 48dp 高、细分隔边，不再用亮 `glassBorder`。模拟器实拍真实热门榜/分类筛选/榜单卡/迷你条正常，截图 `tmp/ui/browse-new.png`，无崩溃。
- `DetailScreen.kt` 顶部返回改 `CtIconAction + AutoMirrored.Rounded.ArrowBack` 48dp；AddToPlaylistSheet/AccountSheet 关闭键同样换 `CtIconAction`。
- 删除已无引用的旧 `ChoiceSegment`、`SettingToggleRow`、`RoundIconButton`，避免两套控件标准并存；保留底层 `GlassBackdrop` 仅因既有策略测试/历史引用，现行 Dock/迷你/播放器转型使用 LiquidBackdrop。

### 1.11 第六批：删除旧播放器主实现

- 将旧 `PlayerScreen.kt` 中仍被新实现与测试使用的纯规则/常量（下拉阻尼 offset/inverse、dismiss 判定、横屏判定、歌词外观映射、实际档位白名单、`PLAYER_DISMISS_*`）独立迁到 `PlayerRules.kt`，不改变行为。
- 删除整个旧 `PlayerScreen.kt`（约 1,800 行、80KB 源码）：旧三槽 `AnimatedContent` 预览、旧 KRC FlowRow、旧整卡缩放 Aa 使用方、旧进度轮询/旧排列式传输层全部退场，现行只保留 `PlayerScreenNext + LyricsStage + PlayerPanels/PlayerMorph` 一条播放器路径。
- 编译、全部 JVM 测试通过；安装后冷启动回主页、真实每日/专属推荐正常、AndroidRuntime 无崩溃。APK 由 78,831,332 缩为 78,521,256 bytes，确认死实现不再打包。
- 仍保留但不再被根树调用的 legacy `MiniPlayer/BottomDock` 与 `GlassBackdropState` 适配，以及部分旧 Overlays 无用 import；下一步继续删除，不能把“已不调用”写成物理文件已删净。

### 1.12 第七批：删净旧迷你条/底栏与旧玻璃记录

- 从 `Overlays.kt` 物理删除不再被调用的旧 `MiniPlayer`、`BottomDock` 与 `dockIcon` 映射；当前根只走 `LiquidChrome.kt` 的玻璃 Dock/迷你，不保留第二套静态玻璃外壳。
- `GlassBackdrop.kt` 删除旧 `GlassBackdropState/rememberGlassBackdropState/glassBackdropSource/localGlassBackdrop` 与图形层抽样实现，只保留滚动页避让用的 `LocalGlassBottomInset` 与仍被测的纯 API 策略 `GlassPolicy`；实时折射只走 LiquidBackdrop 一条路径。
- 编译与 58 项 JVM 测试通过，包含 `GlassPolicyTest`；安装模拟器冷启动回主页，真实每日/专属推荐正常、AndroidRuntime 无崩溃。APK 再缩至 78,468,396 bytes。

### 1.13 第八批：我的/详情/广播/搜索细节收口

- 「我的」身份卡、官方数据高级卡、统计卡全部去掉 accent 渐变或玻璃亮边，改统一暖调 `surface` MATTE、细分隔边；官方等级/排行真实数据仍正常。实拍 `tmp/ui/personal-flat.png`。
- 详情页随机按钮与重命名/删除/收藏胶囊改用 `surface + 细 divider`，胶囊统一 48dp 高；不再用亮 `glassBorder` 冒充玻璃。广播/搜索头像统一 40dp；广播实时小圆点使用语义 `success`；搜索清空按钮视觉圆仍 24dp，但点击盒扩到 48dp。
- 广播矿色艺术卡与详情封面取色 hero 保留为装饰艺术层（白字对比由自身深色渐变保证），不把它们误判成普通内容卡。首页已认可的双卡/Dock/迷你未改。

### 1.14 第九批：搜索交互命中与结果卡材质

- 搜索最近词胶囊固定 48dp 高；趋势行上下留白提高，命中高度达 48dp；最佳匹配卡中“更多”按钮视觉图标仍紧凑，但点击盒扩到 48dp，与同列主播放键对齐。
- 最佳匹配卡去掉非封面来源的随机 `artPalette` 渐变，改暖调 `surface` + 细分隔边，真实封面仍是唯一强色彩来源；搜索发现/结果仍由真实热搜、真实搜索返回驱动。模拟器实拍搜索页/热搜正常，截图 `tmp/ui/search-new.png`，无崩溃。

### 1.15 第十批：进度拖动 PendingSeek 防回跳

- `PlaybackUi` 新增瞬态 `pendingSeekMs`；`AppleViewModel.seekTo` 发 seek 后保留乐观目标，`syncFromController` 在真实位置距目标超过 1.2s 时继续显示草稿，确认进入容差/换曲才释放；2.2s 超时回退真实控制器位置，避免永久冻结在未确认目标。
- 检查点仍存控制器真实位置而非未确认草稿；主进度与歌词继续共用 `positionMs`，因此松手后歌词/时间预览立刻向前并等待真实确认，不闪回旧秒数。
- 新增 `PlayerSeekRulesTest` 覆盖旧快照不回盖、进入容差结算、双向/负值边界。模拟器暂停态实际点按进度：`2:23 / 3:44` → 约 1 秒后 `2:44 / 3:44`，未回跳，无崩溃。真机快速连续 seek / 失败超时回退尚未实拍。

### 1.16 第十一批：真实评论楼中楼只读

- 主评论响应保留官方 `childrenid` 资源标识；新增 `EmbeddedBackend.songCommentRepliesRaw` 对 `/mcomment/v1/hot_replylist` 的只读请求（mixsongid + childrenid + tid + 真实分页），`AppleApi.songCommentReplies` 复用严格行解析、过滤隐藏/空正文并保留被回复用户名。没有写入/点赞/删除接口。
- `CommentRepliesUi` + 独立 generation/job：打开某条回复、首载/错/空、更多回复分页、追加失败保留已载项、关闭/换歌旧响应失效。楼内回复只显示真实作者/正文/时间/赞数，不再把主楼的“回复数”伪装成楼内可继续展开按钮。
- 主评论列表的真实“回复 N”元信息升级为 48dp 可点入口；面板进入独立回复详情，标题总数优先采用主楼官方回复数，返回先回主评论列表，再返回歌曲。实测真实主评论 7.4万条，点首条“回复 470”进入楼中楼，加载到真实作者/正文/日期/赞数，标题显示“回复 · 470 条”；系统 Back 回主评论列表且总数保持，无崩溃。未误把接口返回的当前子集 count=20 当“全部已载完”；只有短页/空页才判结束。继续连续上滑后，可见回复从首屏的 12-15 条目延伸到更新日期 12-20 的真实内容，说明 p 分页确实追加而非只重复首批；未滚到最终页，追加失败/空尾页仍只靠代码路径。

### 1.17 第十二批：修复下一首预加载抹掉当前实际档 + 起播中切换实测

- 实测发现 Media3 会预加载下一项，旧 `PlaybackSession` 只有一个全局 resolved hash/quality 槽；下一项 resolve 时清全局，当前正在唱的高品质 badge 会退回“尚未核验/默认”。改为 `ConcurrentHashMap<hash, actualQuality>` 按曲目保存，resolve 某首只清该 hash；当前报告不会被下一首预加载擦除。映射仅进程内存，无 URL、无凭证、不落盘。
- 复验：默认高品质真实起播并稳定显示“音质，当前播放高品质，默认高品质”（此前 4.2s 后曾丢失）；播放中切回标准，日志 requested=128 actual=128 mp3 128kbps，关闭面板后仍在播且进度继续到 1:17 / 3:49，badge 为“当前播放标准，默认标准”；随后暂停，已恢复用户原默认标准。
- 当时尚未实机测无损/高解析权益分支；无损随后在 §1.19 补测。高解析、无权益/降档拒绝、提交后二次失败回滚与输出设备听感仍未实机测。

### 1.18 第十三批：系统动画尺度 0 的沉浸歌词实拍

- 将模拟器三组系统动画尺度临时设为 0，强停冷启，真实播放进入沉浸歌词：6.2s 后控件按静置规则退让，根 hero 不再绘制，活动句仍居中、高亮、静止可读；背景保留封面取色/氛围但停掉动态，无崩溃。截图 `tmp/ui/lyrics-reduced-motion.png`，读屏静止节点含当前句与“轻点显示播放控件”。
- 点按后控件立即恢复（无缩放/淡入停留），暂停、收起、Aa、音质/音量状态均回树；随后暂停并退回主页，三组动画尺度已恢复原值 0.5。低端真机性能、系统大字号与横屏/分屏仍未测。

### 1.19 第十四批：真实无损权益/FLAC 与真实起播实测

- 已登录账号、暂停态从标准选无损：预检真实流日志 `requested=flac actual=flac format=flac bitRate=779411`，面板显示“当前播放：无损 / 默认选择：无损”，未把高品质误标无损。随后同歌曲真实起播约 3.4s，仍为 playing、进度前进到 `0:49 / 4:09`，badge “音质，当前播放无损，默认无损”。这只证明该账号/该曲无损档真实可用，不泛化成全曲库。
- 暂停后切回标准：真实日志 `requested=128 actual=128 mp3`，面板回读“当前播放：标准 / 默认选择：标准”，已恢复用户原默认并暂停；无崩溃。无权益/降档拒绝、提交后/起播中二次失败回滚、真机输出设备听感仍未实拍。

### 1.20 第十五批：系统大字号 1.3 与档位范围复核

- 模拟器系统 `font_scale=1.3` 冷启后打开播放器：歌曲标题/歌手、三行预览歌词、时间、实际/默认档位 badge、主传输与四枚 48dp 裸图标仍可辨识且未叠压；截图 `tmp/ui/player-font130.png`，AndroidRuntime 无崩溃。未逐一实拍大字号下所有二级面板/弹层/设置子页，仍需继续。
- 面板与 `PlaybackQuality` 复核：当前产品只暴露标准 128、高品质 320、无损 FLAC 三档；没有高解析/24bit 入口。此前进展中把“高解析成功”列为待测不够准确：它不属于当前档位契约，后续验收焦点应是三档真实权益、拒绝/降档和失败回滚。
- 测试后恢复系统字号 1.0、强停冷启并回主页；无应用数据清理。

### 1.21 第十六批：Overlays/Search 无用导入清理

- 按实际符号引用计数从 `Overlays.kt` 移除 26 条旧设置面板、旧迷你/底栏、旧 M3 BottomSheet/Dialog 遗留导入；保留 `getValue/setValue` 等 `by` 委托隐式所需导入，构建确认未误删。`SearchScreen.kt` 同步移除已不再使用的旧渐变 `Brush` 导入。
- 仅源码卫生，不改运行路径/样式。全量 61 项 JVM 测试通过；安装后冷启主页、真实每日/专属推荐正常、AndroidRuntime 无崩溃。APK 78,516,628 bytes；仍保留的 deprecated 图标/BasicTextField 调用属于实际功能代码，后续单独安全迁移，不算死导入。

### 1.22 第十七批：屏幕方向契约核实

- 尝试模拟器横屏时发现 `AndroidManifest.xml` 的 Activity 明确 `android:screenOrientation="portrait"`；`wm user-rotation lock` 后系统仍 ROTATION_0/1440x3200，证明当前手机产品只支持竖屏，不能用“手机横屏未测”暗示已有横屏入口。`isWidePlayerLayout` 仍服务未来/平板宽窗口或测试调用，当前模拟器 w441dp 不触发；宽双栏真机/平板仍未验收。
- 已恢复模拟器自动旋转与原设置（accelerometer_rotation=1、user_rotation=0），退回主页，真实每日/专属推荐正常、无崩溃。若未来要支持手机横屏，需产品明确方向并新做真实布局验收，本轮不擅自解除锁定。

### 1.23 第十八批：系统字号 1.3 的设置与歌词外观子页

- 从真实主页头像进「我的」→ 设置，在 font_scale=1.3 下实拍：固定标题、播放与音质/外观与动效/歌词/账号分组、行内开关和说明文字正常换行，右侧当前值与箭头未被挤出；底部内容可继续纵向滚动。截图 `tmp/ui/settings-font130.png`。
- 点开独立「歌词外观」子页：字号三段（小/标准/大）、字重两段（常规/加粗）、对齐两段（居中/左对齐）文字完整不挤，真实选中项仍为标准/加粗/左对齐；说明与“恢复默认排版”可读，未修改用户偏好。截图 `tmp/ui/lyric-style-font130.png`，AndroidRuntime 无崩溃。
- 恢复系统字号 1.0、强停冷启回主页。其余子页（默认音质/外观模式）、账号弹层/扫码/编辑弹窗、队列/评论在 font_scale 1.3 下尚未逐一实拍，不据此宣称全应用大字号验收完成。

### 1.24 第十九批（验证中断事故记录）：断网失败路径未完成，原登录模拟器失联

- 为验证“音质预检网络失败时旧播放/默认档不被改写”，尝试临时断网并选择无损；`cmd connectivity airplane-mode` 后原 `emulator-5554` 的 shell 全部挂起，ADB 重连后设备 offline、宿主已无原模拟器进程。**该断网场景没有得到失败结果，不能记为通过或已回滚**；崩溃前的日志没有可引用的音质失败回报。
- 使用既有 `android-verify-36` AVD 冷启可得到一台可用的替代模拟器，但它在 `emulator-5556`、1080×2340/440dpi、`Android SDK built for x86_64`，是游客态，不是此前 shennong/1440×3200 且已登录的 QA 模拟器。此前登录 vault 随原实例不可恢复；没有从参考仓/文件寻找或恢复用户凭证。替代实例已安装最终 APK 并冷启成功：游客主页、每日推荐、热门好歌精选、专属推荐、扫码登录入口正常，AndroidRuntime 无崩溃，dump `tmp/ui/replacement-smoke.xml`。
- 此后依赖原登录态/原设备尺寸的追加实测（评论写入、无损权益复测、二维码登录、原环境截图）不可直接继续；已记录的既往证据仍有效，但必须注明来自失联的原实例。不得把替代游客冒烟当原实例复验，也不得将其较低分辨率/440dpi 当原 hw441dp/522dpi 的同条件回归。

### 1.25 第二十批：用户反馈跟进——离线缓存身份不冒充实时核验，登录弹窗对齐

- 用户恢复原 QA 实例并重新登录后，`emulator-5554` 已重新在线；此前“失联”为当时状态，不再代表当前。确认用户截图中的飞机图标来自测试临时断网；现 `airplane_mode_on=0`，官方二维码实测正常生成（替代实例截图 `tmp/ui/qr-new.png`），登录无网络不是应用凭据错误。
- 未登录与缓存身份澄清：账号显示昵称时本机仍保存官方会话 vault，不是游客模式假造信息；离线期间官方等级失败、本机档案仍是真数据。但旧界面把缓存 VIP 继续写成“有效会员/权益已核验”，不够诚实。
- 「我的」身份卡/权益行与账号面板统一按 `personal.official.grade != null` 判定本次联网核验成功：已核验才显示黄色 VIP 与绿色有效会员；核验中写“账号凭据已保存·正在核验”；核验失败写“离线缓存·会员权益待联网核验”；官方累计时长仍如实显示暂不可用/网络失败。账号面板身份卡同时改为 `surface + divider`。原实例安装新包后在线验证：（昵称已隐去）、VIP、账号已连接·有效会员、LV.<等级>/<成长值> 真正回读；离线缓存标注只走代码/编译路径，未再次冒险断网原实例。
- 登录弹窗统一：扫码登录从独立左对齐大标题改为与播放错误/歌单编辑/退出确认相同的居中 19sp 卡标题、居中说明、统一正文色；保留右上关闭按钮与最大 420dp/28dp 圆角暖实底。替代游客实例实拍真实二维码生成/等待扫码正常，弹窗居中不与关闭按钮叠压；AndroidRuntime 无崩溃。其余弹窗结构性统一仍可继续加强，未假称所有尺寸/字号全部复验。

### 1.26 第二十一批：弹窗标题/正文/动作共用组件

- `CtDialogs.kt` 新增 `AppleDialogTitle`、`AppleDialogMessage`、`AppleDialogAction`（Primary/Neutral/Destructive）：全部使用同一 19sp 卡标题、13sp/19sp 居中正文、48dp 圆形动作、相同主/次/危险色语义。
- 扫码登录、播放失败/权益/会话提示、歌单新建/重命名/删除、退出登录确认全部改为调用这组组件，不再各自手写文字样式与按钮盒。删除歌单的确认键改为危险语义，与退出登录一致；取消始终 Neutral，主确认始终 Primary。保留各自必要的业务内容和布局（二维码、输入框、横/纵动作排布）。
- 新包已安装到恢复的原在线实例并冷启主页正常；61 项 JVM 测试过、AndroidRuntime 无崩溃。仅公共组件替换与已编译验证，未逐个重新截图每个业务弹窗；离线缓存失败提示的实际显示也仍待可安全复现的断网环境。

### 1.27 第二十二批：账号核验状态抽成纯规则并补回归

- 新增 `AccountPresentationRules.kt`：把“本次官方等级联网核验成功 / 正在核验 / 未核验”与账号页身份说明、权益摘要、账号面板两行值集中为纯函数；缓存 VIP 永远不能生成“有效会员/权益已核验”，只有 Verified 且真实 vipActive 才能。失败态不再武断宣称“离线”，改准确的“已保存账号·会员权益暂未核验 / 待实时核验”，因为具体失败也可能来自服务而非设备离线。
- `AccountPresentationRulesTest` 覆盖缓存 VIP 不冒充核验、在线 VIP 真标签、加载中与已核验非会员。JVM 总数由 61 增至 **64，全过**。
- 新包实装原在线实例，回读昵称/VIP/“账号已连接·有效会员”、官方 LV.<等级> 与成长值 <成长值> / <下级成长值>，AndroidRuntime 无崩溃。未再次断网；缓存/失败文案由规则测试保证，仍缺该分支的实机截图。

### 1.28 第二十三批：详情页去掉自拟说明，只保留真实元数据

- 用户指出歌单详情的「pop · 官方专属推荐」和「热门好歌精选」详情红框里的「官方单曲推荐 · 本次实际返回 30 首」及来源解释像官方文案。核对源码：`creator`、歌单标题/简介是上游真实元数据；「官方专属推荐」「官方单曲推荐」「本次实际返回」以及两张详情里的来源解释均是本应用自己拼写的界面文案，不是上游字段，也不是从官方 App 引用的固定文案。v273 曾把前者从「精选歌单」改成「官方专属推荐」；热门好歌精选详情则是 v278 为解释透明取数新写的，这次一并撤回。官方 App 是否另有自己的说明未做全量 UI 核对，不据这些自拟字符串推断其页面内容。
- `DetailScreen.kt`：推荐歌单副标题只显示真实创建者，不再追加任何称号；不渲染作者以外的自拟标签。热门好歌精选详情不再有副标题/来源说明；保留官方卡名、真实封面、真实批次歌曲和曲目区的真实数量，不再重复播报“本次实际返回 N 首”。`DetailHero` 对空副标题不再留空行，说明仍仅在非空时渲染。`AppleViewModel.openPopularPicks` 清空对应 `detailDescription`，源头不再生成该说明；榜单/日推/电台及上游歌单简介不受影响。
- 构建 `testDebugUnitTest assembleDebug` 成功：12 个测试套件共 **64 项，0 failures / 0 errors**。最终包 `dist/wuku-debug.apk` **78,516,700 bytes**，SHA-256 `7C734F727F6E27A2E7A2C8E129E85A002C2F0256C7C9BDDAD76A283442708F24`；覆盖安装现有 `emulator-5554` 后冷启成功。
- 模拟器在线实测：主页右卡热门好歌精选「枕边人」、真实 30 首；进入详情 UI 树仅「热门好歌精选 → 曲目 → 30 首 → 歌曲」，四个旧自拟短语命中 0，截图 `tmp/ui/detail-copy-picks.png`。返回后打开真实推荐歌单「经典老歌400首｜8090最美好的青春回响」，副标题仅真实创建者「皮卡一只丘」，随后是真实简介、收藏/歌曲，无称号后缀，截图 `tmp/ui/detail-copy-playlist.png`；UI 树旧文案命中 0，AndroidRuntime / ClearTunePopularPicks 无错误。`tmp` 截图仅内部验证，不当作交付物。未逐页核对官方 App 的其他自拟文案，本批只处理用户指出的两处。

### 1.29 第二十四批：主页顶区像大标题导航一样滚动折叠

> **本批已撤回（14:18）**：用户认为苹果式居中标题与高密度顶栏不好看，要求改成全站统一方案；见 §1.32。以下仅留历史。

- 用户问苹果音乐上滑时怎么处理顶区后明确要求修改。主页不再用固定 `Column` 把问候语/大标题顶在列表外：`ListenNowScreen` 的 hero 成为全屏 `LazyColumn` 第一项，列表加载/空/错也共用该结构；问候语先退场，大标题随内容上移淡出，刷新与头像作为唯一一组节点从展开高度上提 `16dp` 进入状态栏下 `48dp` 的紧凑栏，小号 `主页` 在约 `56dp` 真实滚动行程内淡入。规则集中在 `HomeHeaderMotion.kt`，完全由 `LazyListState` 偏移驱动，可逆、无手势开关；不复制任何 Apple 代码或资产。
- 顶栏是自有无实时模糊的密集暖色材质：折叠中先作向透明溶解的 scrim，收束后才形成有淡分隔线的紧凑表面；不取会滞后换色的 `washTop`，改中性暖白/暖黑，最终包已消除封面字样从半透明条里穿帮。它只消费自身覆盖区的触摸，被盖卡片不误点，刷新/头像继续可点。
- 最终 `:app:testDebugUnitTest` 70/70（新增 `HomeHeaderMotionTest` 6 项），仓库现有 JVM 结果合计 89、0 failures / 0 errors；app 构建成功。最终包 **78,546,408 bytes**，SHA-256 `73DD26A2F18BE5DF98A0AB1AAED959AA4739CF0ADDBFF8665DC3E3509127CC11`。在 `emulator-5556` 最终包实测展开→中段→收起→回顶，及条带拦截、头像打开「我的」、Back 返回，AndroidRuntime 无本批错误。详见[主页顶区折叠](home-header-collapse-2026-12-20.md)；未测真机帧耗/实时背景模糊。

### 1.30 第二十五批：用户决定撤除广播页与一级页右上角头像入口

- 用户反馈“广播页不要了，删除；右上角入口删除”。产品决定优先于此前五栏/右上角头像的统一规范：一级导航只保留 **主页、新发现、资料库、搜索** 四栏，Dock 的胶囊、折射、选中胶囊移动、滚动收缩和独立搜索键配方保留，格宽/命中按 `AppleTab.entries.size` 与当前 ordinal 计算，不写死五格。
- 物理删除 `app/.../apple/RadioScreen.kt`；`AppleModels.kt` 删除 `AppleTab.RADIO`、`RadioStation/RadioIcon/RadioStations` 与 `DetailRoute.Radio`；`AppleViewModel` 删除 `openRadio` 及电台详情加载/描述分支；`DetailScreen` 删除电台 hero 分支；`HomeFeedRules` 删除 `RadioFallback`，无真实次卡来源时返回 `null` 而不复活电台；`HomeScreen` 删除“漫游模式/主题电台”兜底卡与 `radioIconFor` 依赖。设置、账户、日推、榜单、搜索、歌单与真实播放链路未改。
- `HomeScreen`、`BrowseScreen`、`LibraryScreen`、`SearchScreen` 的一级页头不再渲染 `ProfileAvatar`（广播页已整体删除）。主页右侧只剩 48dp 刷新，主页大标题右侧避让从 108dp 收到 64dp；新发现保留刷新；搜索/资料库页头只保留眉题+标题。资料库账号条左侧头像保留为身份展示与整行入口的一部分，不是右上角按钮；资料库文案改为“点上方账号条进入「我的」”。`ProfileAvatar` 只留在账号条、个人中心身份卡、账号弹层/扫码弹层；账号、会员核验、设置入口仍通过资料库账号条到达。
- `HomeFeedRulesTest` 改为断言上游无真实次卡时 `secondary == null`，移除电台标题/副标题断言；新增 `TopLevelNavigationTest` 锁定四栏标签顺序。`testDebugUnitTest assembleDebug` 成功，本轮 `:app` 与 `:core:data` 结果 XML 合计 **17 套件 / 86 项，0 failures / 0 errors / 0 skipped**；最终包 **78,479,868 bytes**，SHA-256 `7CBF1CC06EEE7CC0684F45CD2361A2E462FD0E91A0A08A447DA381075451D1AE`，已复制 `dist/wuku-debug.apk`。
- 原在线 `emulator-5554` 覆盖安装并强停冷启成功（已登录账号（昵称已隐去），保留原播放检查点；模拟器实测，非真机）。逐页实拍/树核对：主页、新发现、搜索 `content-desc="个人头像"` 计数为 0；资料库唯一头像 bounds `[114,430][284,600]` 位于账号条内；主页右上仅刷新。四栏等宽且选中正常；资料库向下滚动后左胶囊显示 `资料库，展开导航栏`，搜索键独立留在右侧，无越界/崩溃。点资料库账号条后真实打开「我的」（刷新档案/设置/声音档案/账号与权益/（昵称已隐去） 均在树），系统 Back 返回资料库。AndroidRuntime 无本批崩溃；截图/树见 `tmp/ui/after-remove-*.png/xml`（内部证据）。
- **合并说明**：并行落地的 §1.31 搜索/艺人/专辑详情随后进入同一工作区和交付构建，最终 `dist/wuku-debug.apk` 以 §1.31 的 78,488,468 bytes / SHA-256 `75C8E9DB0E4099E1542D85FD199D933A4D41A71DEE4964B2337AD33240AD30A4` 为准；本批四栏与无右上角头像改动在最终源码/包中完整保留。

### 1.31 第二十六批：搜索里的艺人/专辑点按改为真实详情页（首版；分页/简介已由 1.34 升级）

- 用户指出搜索页点艺人或专辑“又搜索、又循环当前页面”。根因是旧卡片把点击接成 `submitSearch(artist.name)` / `submitSearch("${album.title} ${album.artist}")`：清空旧结果、改写输入框并留在搜索 tab，没有导航目的地。现整张卡片改为 `vm.openArtist(artist)` / `vm.openAlbum(album)`，新增 `DetailRoute.Artist` / `DetailRoute.Album` 与独立 `detailArtist` / `detailAlbum` 状态；不再调用搜索，原查询与结果保留，返回直接回原搜索页。
- 新增内嵌真实读取：艺人 `POST /kmr/v3/author` + `/kmr/v1/audio_group/author` 热门首屏；专辑 `POST /kmr/v2/albums` + `/v1/album_audio/lite` 有序曲目。艺人页显示圆头像、姓名、真实歌曲/专辑数、简介、热门歌曲；专辑页显示封面、歌手、发行日期、真实曲目数、简介与曲目。`KugouNormalize` 补艺人行 `audio_name`/`union_cover`、资料字段及 lite 曲目 `base/audio_info/album_info` 拍平；每页只加载 30 首，标题如实写 `显示 30 / 1829 首`，不冒充全量。
- JVM 现 **19 套件 / 93 项，0 失败/0 错误**（新增 `CatalogDetailNormalizeTest` 4 项）；最终 debug 包 **78,488,468 bytes**，SHA-256 `75C8E9DB0E4099E1542D85FD199D933A4D41A71DEE4964B2337AD33240AD30A4`，已更新 `dist/wuku-debug.apk`。`emulator-5554` 覆盖安装冷启后实测：搜索“一眼万年” → 点“林俊杰”见真实头像/`1829 首歌曲 · 88 张专辑`/简介/热门曲目；Back 回同一结果；点“一眼万年（小时姑娘）”见真实封面/`2025-06-19`/2 首曲目（含伴奏）；艺人热门曲与专辑曲分别点播均切换迷你播放器到对应歌曲并进入播放，AndroidRuntime 无新崩溃。截图 `docs/screenshots/search-artist-detail.png`、`search-album-detail.png`；详见[搜索艺人/专辑详情导航](search-artist-album-navigation-2026-12-20.md)。未测真机/弱网错误实拍/翻页。

### 1.32 第二十七批：全站统一「固定轻页头＋内容内开场」

- 用户追问其它项目后明确要求改掉苹果式折叠并统一全软件。新增 `CtPageHeaders.kt` 的 `CtTabPageHeader`：主页/新发现/资料库/搜索在状态栏下共用 `56dp` 无底板单行，标题 `28sp Bold` 左对齐、固定透出暖 Fluid，不跟滚动变化；只保留必要尾操作（主页/新发现刷新）。四个装饰眉题删去，主页问候语移进 `LazyColumn` 第一项自然滚走，不再有第二套大标题、折叠状态、材质带或居中接管。`HomeHeaderMotion.kt` 与其旧测试删除。
- 新增 `CtSubPageHeader`：`56dp` 固定栏，`48dp` 返回 + `22sp SemiBold` 左对齐省略标题 + 必要尾操作。「我的」、收藏歌单从滚动头部改为固定栏，保留刷新/设置入口，收藏来源与数量作事实说明放在内容开头；全部详情页接入，封面不再自行让状态栏/旧返回浮在头图上，并移除与新栏形成横向色差的局部 `artBackdrop` 水洗，根 Fluid 从页头连续铺到内容。设置沿用暖纸张实底，但 `CtPageTopBar` 统一委托同一栏规格。播放页/歌词、Sheet、Dialog 保持例外，不套页头。
- 最终 `:app:testDebugUnitTest` app 70/70、0 failures / 0 errors（新 `CtPageHeadersTest` 3 项）；仓库现有 21 套件结果合计 98 项、0 failures / 0 errors。合并并行「我的」信息结构收口后的最终包 **78,547,112 bytes**，SHA-256 `22C74E45062A90CCD09E18A67F81A44D39CEDF3FC59AFF7B0580AABDE6604336`，已复制 `dist/wuku-debug.apk`；`CtSubPageHeader` 仍在最新「我的」页头中。含本页头系统的构建在 `emulator-5556` 覆盖安装冷启主页浅色正常，无 AndroidRuntime:E。
- 紧邻同源构建在 `emulator-5556` 逐页实拍浅色：主页上滑后标题/刷新完全原位、无硬条无叠字，新发现/资料库/搜索、我的、设置、每日推荐详情；再用系统深色核对主页与详情，文字/图标对比正常、详情无接缝，测后还原系统浅色。截图见 `tmp/ui/headers-v2/`；详见[固定轻页头系统](page-header-system-2026-12-20.md)。模拟器非真机；未测大字号/平板/低端帧耗。

### 1.33 第二十八批：「我的」声音档案去重分级：身份合卡、口径分段、摘要上首屏、长榜单进二级

- 用户以「我的」全景截图要求参考其他项目处理信息与排版。只读本地快照：Samoyed 的 `ProfileScreen/ProfileModels/ListeningRankScreen` 把听歌排行前三预览留在个人页、完整榜单另开页，并用分段区分数据类型；时音 `library_page/playback_stats_page` 把 VIP 内联到头像昵称旁、核心入口紧跟身份、统计总览合成一张分组卡、清空需确认。只借信息层级与交互结构，不借其白蓝/高饱和渐变视觉或源码，未整段复用其 UI；md3Music 此快照只有服务端目录，不能作页面参照。
- `PersonalCenter.kt` 重排为：统一固定 `CtSubPageHeader` → 身份与权益一卡（昵称旁只在校验有效会员时显示黄标，下一条真实权益摘要，整卡进账号与权益）→「我的音乐」一行上移（游客也显示）→ 唯一「声音档案」分区+`CtSegmented`「酷狗官方／本机记录」→ 官方/本机各自总览卡+榜单卡→口径脚注→退出。官方三张等权小卡合成一张总览：累计时长 32sp 主数字、只能出现一次的 `LV.<等级>` 金色胶囊、成长值+带真实比例的语义进度条、分隔线下本周/累计两列等宽 tnum 数字、底部仅一次「官方统计·服务器时间」；等级/排行缺失仍各自如实显示错误。移除页内「播放历史云同步」，唯一开关仍设置→账号与同步。
- 官方 120 条已加载榜单单列：主页只保留前 3 首可播预览（点行从该首播、统一中性「播放全部」次按钮）与整行「查看完整榜单·全部 120 首」；点入二级整页 `OfficialRankingView` 顶部固定标题+刷新，一枚 accent「播放全部」，全部真实名次/封面/次数，系统 Back 先回「我的」。原「常听歌手」从首屏移入该页末尾，标题直接写「由榜单推算／不是酷狗官方的歌手统计」，展示前6并说明一歌多歌手分别计入的口径。新增 `PersonalArchiveRules.kt` 纯规则与 `PersonalArchiveRulesTest` 3项（预览前3顺序、游客只本机、推算聚合不造数）；`PersonalUiState.officialRankingOpen` 仅展示路由，`AppleViewModel.openOfficialRanking/closeOfficialRanking` 零新网络请求，`AppleRoot` Back 三级出口。
- 本机记录镜像成一张总览（累计时长主数字/有效播放/今日本周本月/活跃天数起始日）+沿用真实归档的常听歌曲、歌手；两口径共用 `RankedSongLine`（官方行可播、本机行静态，缺图走 `AppleArt` 占位）。来源长总说明拆成各口径末尾一行；「清空本机记录」保留在本机页末尾并加 `AppleDialog` 二次确认（说明仅删本机、官方不受影响、不可恢复）。`CollectedPlaylistView` 同时接入统一固定 header，来源/数量移入内容开头，`ActionPill` 统一 48dp。详见[「我的」声音档案重排](mine-archive-redesign-2026-12-20.md)。
- 验证：`gradle testDebugUnitTest assembleDebug --console=plain` 成功，全部模块现有 XML **21 套件 / 98 项，0 failures / 0 errors / 0 skipped**。最终包（含本批+并行统一页头）**78,547,112 bytes，SHA-256 `22C74E45062A90CCD09E18A67F81A44D39CEDF3FC59AFF7B0580AABDE6604336`**，已更新 `dist/wuku-debug.apk`。`emulator-5554` 最终包冷启实拍/树：官方总览真回读累计时长/LV.<等级>/成长值/本周/累计/服务器时间；前3预览与完整榜单 1..120 名、推算前6及口径可见，Back 回头页；切本机见独立真实总览与带占位封面歌曲/歌手，清空确认可开且取消后数据未动；收藏歌单固定头+来源说明正常。截图/树在 `tmp/ui/redesign/`，含真实账号数据未进 docs。此前同等内容布局在 `font_scale=1.3` 实拍通过；最终22C包只复测默认字号，系统字号已还原1.0。未测真机/浅色全套/在线错误态/大字号二级页/点播与云同步行为回归，不冒充已完成。

### 1.34 第二十九批：艺人/专辑真分页与长简介折叠卡片（计数展示由 1.35 简化）

- 用户红框指出专辑头图下整段制作名单，并问 `显示 30 / 1829 首` 是不是只能 30 首。确认 1829 是上游真实 total，30 是上一轮写死 `page=1,pagesize=30` 的自造上限；该专辑 `intro` 原文是广播剧插曲的制作名单，不是摘要。
- 只读参考源码：MakcRe 接口文档标艺人单曲 `pagesize` 默认30/上限100；Samoyed 歌手页按100/页带“加载更多歌曲”和重试，介绍在独立详情页签默认3行可展开；时音歌手先30/页并触底/渐进续页，`ExpandableIntro` 只在真实溢出时给详细/收起，专辑按50/页循环取全。官方客户端源码不在本仓，以上仅作协议与开源先例，不冒充官方 UI 事实。详见[搜索艺人/专辑详情导航](search-artist-album-navigation-2026-12-20.md)。
- 实网只读探测：艺人旧 `POST /kmr/v1/audio_group/author` 支持 `pagesize=100`，林俊杰 total1829，第1–18页各100、第19页29、第20页空，前3页无重复；专辑 `/v1/album_audio/lite` 上限50（100报 `error_code=20010`），多曲目专辑 `175757673` total9300 的前3页各50且150条互不重复。
- 实现：`EmbeddedCatalog` 拆 `artistSongsPage/albumTracksPage`，`CatalogPagingRules.catalogPageHasMore` 按上游 total×请求偏移判断末页（无 total 时用原始页长回退，过滤无 hash 行不会造成假无限）；`AppleApi.artistSongs/albumTracks` 与 `AppleViewModel.loadMoreDetail` 下一页才推进页码、按歌曲身份去重、失败保留原页可重试、旧路由响应不回写新页。艺人首屏100、专辑50；`DetailScreen` 触底自动续页 + 页脚加载更多/加载中/重试/已全部载入；未取全时播放按钮的无障碍标签改“播放已载入的 X 首”，不冒充全量队列；未做一次性后台取完全部再起播。
- 简介从头图移到独立 `ExpandableDetailIntro` 卡片：歌手默认3行、专辑2行，`hasVisualOverflow` 只有实际溢出才显示“展开”；可展开完整保留段落的原文并“收起”，短文本不多挂按钮。`KugouNormalize.multiLineText` 保留换行并清理空白，不删改上游文字。
- JVM：新增/更新 `CatalogDetailNormalizeTest`（5项，含段落保留）与 `CatalogPagingRulesTest`（4项）；仓库合计 **21 套件 / 98 项，0 failures / 0 errors**。最终交付包 **78,547,112 bytes**，SHA-256 `22C74E45062A90CCD09E18A67F81A44D39CEDF3FC59AFF7B0580AABDE6604336`。
- 独立冷启模拟器 `emulator-5558`（新建自有 AVD `ct-verify`、1080×1920、游客，非真机）安装最终包实测：林俊杰页首屏显示 `已载入 100 / 1829 首` 和默认折叠/展开的简介卡；滚到尾部自动追加后回顶读取 `已载入 200 / 1829 首`，播放按钮标签随之变“播放已载入的 200 首”；小时姑娘专辑头图下只保留真实封面/`小时姑娘 · 2025-06-19 · 2 首歌曲`/操作，专辑简介为独立2行折叠卡带展开，曲目 `已载入 2 首`。AndroidRuntime/ClearTuneEmbedded 无本批错误。最终截图覆盖 `docs/screenshots/search-artist-detail.png`、`search-album-detail.png`。未在 UI 逐页滚完1829首，未做弱网逐页错误实拍/真机/全量预取队列。

### 1.35 第三十批：艺人/专辑只显示总数，不露分页分子

- 用户 16:17 明确“那直接显示总数就行了”。`DetailScreen` 对艺人/专辑标题右侧只显示上游总数 `共 N 首`（林俊杰 `共 1829 首`、专辑《一眼万年》`共 2 首`）；移除页脚“已载入 X / Y 首”行、全部载入后的“已全部载入 · N 首”尾注以及分页结束时的空占位。仍有下一页时保留“加载更多歌曲/曲目”按钮，加载中/失败重试照旧；自动触底续页、去重和总数内部状态不变。未取全时播放/随机按钮无障碍标签改为“播放当前列表”/“随机播放当前列表”，不带分子也不冒充全量。
- `gradle testDebugUnitTest assembleDebug --console=plain` 成功；**21 套件 / 98 项，0 failures / 0 errors**。简化版先构建为 78,546,676 bytes，随后并行工作合并重建，最新交付包 **78,536,412 bytes**，SHA-256 `AE76FA686CF22A382C1F06D7971B4C00F57146F73F5574554406E56A5325735A`，`dist/wuku-debug.apk` 与构建产物哈希一致。`emulator-5554` 覆盖安装冷启后真实在线路径（搜索→一眼万年→林俊杰）核对 Android 无障碍树：`热门歌曲` 同行右侧为 `共 1829 首`，界面无“已载入/已全部载入”，播放/随机 content-desc 为“播放当前列表/随机播放当前列表”，AndroidRuntime 无新崩溃；截图 `docs/screenshots/search-artist-detail.png`。模拟器非真机。

### 1.36 第三十一批：「我的」删除重复的「我的音乐」入口

- 用户 16:20 截图圈出「我的音乐」卡并指出“删掉，点击我的音乐，就是上一页”。这行只是关闭「我的」再切回资料库，和返回箭头/底栏重复；前批把它上移并常驻的判断被用户明确否决。`PersonalCenter.kt` 的 `PersonalCenterMain` 删除 `me_music_entry` item，物理删除私有 `MeMusicEntry` composable；身份权益卡后 `Spacer(20.dp)` 直接进「声音档案」。未改 `AppleTab.LIBRARY`、资料库内容、底栏或返回逻辑；`QueueMusic` 仍用于收藏歌单空态。
- `gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL in 27s`（150 tasks / 8 executed）、无新增告警；仓库现有结果 **21 套件 / 98 项，0 failures / 0 errors / 0 skipped**。最终包 **78,536,412 bytes**，SHA-256 `AE76FA686CF22A382C1F06D7971B4C00F57146F73F5574554406E56A5325735A`，`app-debug.apk` 与 `dist/wuku-debug.apk` 一致。
- `emulator-5554` 覆盖最终包、强停冷启，经资料库账号条打开「我的」实拍/树：`我的音乐`及副标题节点计数 **0**，顺序为身份卡→声音档案副标题/双分段→官方总览→官方常听前三与完整榜单入口→口径说明；首屏露出全部三首预览，官方真实数据正常回读（16:24:10 快照）。截图/树 `tmp/ui/redesign/final_no_mymusic.png`、`final_no_mymusic.xml`，`AndroidRuntime:E` 最近300行无本轮错误。前批二级页/本机确认逻辑未改，本轮未重复逐项点播回归；真机/大字号仍未覆盖。详见[「我的」声音档案重排](mine-archive-redesign-2026-12-20.md) §7。

### 1.37 第三十二批：横向审计全部分页，榜单/远端歌单/搜索一并只显上游总数

- 用户给出 `显示 60 / 208 首` 的远端歌单详情并要求别只改一处。横向审计可达页面和数据层后确认还有两处同类问题：排行榜详情写死 `pagesize=30,page=1`；搜索只取Top24并把24显示成“找到24首”。云端账号歌单/收藏曲目原本已循环取全，评论原本只显示总数并支持加载更多，日推/热门精选返回完整实际批次，无需同类修改。
- `EmbeddedCatalog`：榜单 `/kmr/v2/rank/audio` 改100/页（实测TOP500 total500，pagesize100正常翻页）；远端推荐歌单 `/pubsongs/v2/get_other_list_file_nofilt` 改200/页并按 `(page-1)*200` 传绝对 `begin_idx`（实测523首歌单三批200/200/123、共523条无重复）；搜索保留上游 `data.total`（“一眼万年”实测480），副标题改 `共 480 首相关歌曲`。四类详情共用 `supportsIncrementalPaging` 与 `catalogPageHasMore`、统一 `loadMoreDetail` 自动/手动续页、去重、失败重试。
- UI：`DetailScreen` 不再存在“显示 X / Y”或“已全部载入 · N 首”分支；所有分页详情只显示 `共 上游总数 首`，加载中/失败重试/加载更多仅在需要时出现，结束后不占位。未取全时主胶囊语义为“播放当前列表”，取全后恢复“播放全部”；并行UI收口删掉随机胶囊不影响该规则。
- 验证：`testDebugUnitTest assembleDebug` 成功，**21 套件 / 102 项，0 failures / 0 errors**（`CatalogPagingRulesTest` 增至6项：TOP500五页边界、歌单208/523末页）。独立冷启自有AVD游客模拟器实测远端523首歌单：界面 `共 523 首`，滚动尾部出现“正在加载下一页…”，追加后继续显示新曲目，三批滚完后回到顶部主语义恢复“播放全部”，全程无已载入比例；最新合并包 `7A0BC2DD…` 在另一自有冷启会话实测TOP500 `曲目 · 共 500 首`、主按钮“播放当前列表”，截图 `docs/screenshots/chart-total-only.png`，AndroidRuntime无新崩溃。详见[目录分页全站审计](catalog-pagination-audit-2026-12-20.md)。
- 交付：最新合并 `dist/wuku-debug.apk` **76,895,959 bytes**，SHA-256 `7A0BC2DD7B8DA36C5D5398EB5E1038FE044E0D32F121005D7C803D6EEDFABA84`。边界：搜索只显示真实总数，仍为Top24预览；分页详情按需取，不后台一次性预取全库；真机/全量滚完耗时/弱网各页重试实拍仍待。

### 1.38 第三十三批：一级页头真实模糊试点：由透明度渐隐升级为真渐变模糊

- 用户评估后同意试点。`LiquidGlass.kt` 新增 blur-only `liquidFrostedVeil`（`vibrancy`＋`blur(12dp)`、无 lens/亮边/阴影）；`CtPageHeaders.kt` 新增 `CtBlurredTabHost`，给主页/新发现/资料库各自建立**页头局部** `LayerBackdrop`：只捕获列表内容，页头叠在捕获源之外，避免自采样。顶部静止透明，列表首项留出状态栏＋56dp；真实滚动经过内容后起雾；标题与图标始终清晰、位置不变，页头覆盖区拦触摸，overhang 可穿透。开启条件 `glassBlur && !playerOpen`；关闭玻璃不装捕获/实时模糊，回退静态暖雾（α0.985）避免叠字，设置开关文案同步说明。搜索、次级返回栏、设置、播放器未纳入。
- 用户看图反馈“过渡能更自然吗”后重调：亮色 tint 降为 `α0.66`、深色 `α0.55` 减少整块压暗；overhang `14→36dp`，从页头底上方 `10dp` 开始用 smoothstep 反曲线 `1→.844→.5→.156→0` 溶解真实模糊和 tint，不再是短线性尾；显现行程 `24→40dp`；新增 `180ms FastOutSlowIn` 短惯性只追随绘制层 alpha，让快拖/回顶余雾自然追上或散去，不触发布局/文字动效。静止仍完全透明。
- 用户追问“和渐变模糊一样吗”后确认上面仍是透明度混合，批准继续试真渐变模糊。`liquidFrostedVeil` 替换为 `liquidProgressiveBlurVeil`：自写 AGSL 可分离高斯，两轴各17 taps（中心＋每侧8），sigma 在顶部保持最大 `12dp`，从页头底上方 `8dp` 沿余弦曲线按每像素 Y 降到 `0`（到下方 `28dp`）；tint 独立竖向羽化，不再用 `DstIn` 乘模糊副本，实时路径去掉 `vibrancy` 与离屏整层。背景只有一份连续变焦图，不是清晰图与固定模糊图重叠。
- 排障两条真问题：Backdrop 的 `padding=3×sigma` 会扩大 shader 坐标系，加入 `uPadding` 后先减 padding 再把半径曲线对准可见页头；材质恰在 sigma 归零行结束有 3–5/255 细横缝，追加 `32dp` identity-only skirt（半径已0、tint已0，只输出原图）后消失。静态玻璃关闭仍用同羽化位置暖雾渐变，不运行 AGSL。
- 最终运行证据：`emulator-5554` 最终运行时代码覆盖安装/冷启，主页高对比封面与随后资料库上滑实拍 `tmp/ui/headers-blur/progressive3d-scroll.png`、`progressive3d-top-crop.png`：标题/齿轮清晰，背后账号/卡片顶部明显柔焦、往下连续变清，无硬底板/横缝；前两张排障图不作交付。无酷进程存活；日志唯一AndroidRuntime崩为并行uiautomator的UiAutomationService冲突。共享设备上未完整重跑浅色/三栏新光学与帧耗。
- **18:12 用户实拍重影**：滚动后“资料库”下可见背后灰字“我的歌单／新建歌单”。根因是整体 alpha 的180ms时间追赶滞后于惯性滚动，清晰原图与模糊图交叉叠出；不是AGSL半径/染色。删除alpha动画，直接由滚动驱动；显现行程40→8dp，到标题字形前已完全不透明，避免透明叠字。真渐变半径/tint/静态回退未改。
- 修复测试：`CtPageHeadersTest` 6项（含 tint 在 skirt 前归零不重显），app **74项全过**；仓库现有 **23套件 / 117项，0 failures / 0 errors**。修复交付 `dist/wuku-debug.apk` **79,383,908 bytes**，SHA-256 `6ED0A60E483A2C1325373342BB20F569985B16EED12E765C874D95F2ADD992E1`，与同次app-debug一致。共享模拟器被并行广告/页面占用，只读复测实例安装后掉线，修复后的干净实拍未取得；不把编译/逻辑修复说成已在故障场景视觉复验。性能边界：旧固定blur/透明度版在专用模拟器的 gfxinfo（透明172帧中位89ms，旧版109帧中位133ms）不能代表新AGSL；新路径每像素34次采样理论上更重，未取得可信真机/专用帧数据，故不扩全站，保留液态玻璃开关硬降级到静态暖雾。详见[页头渐变模糊试点](header-frosted-veil-2026-12-20.md)。
- **18:55 用户明确停止渐变模糊，恢复此前的渐变透明度**：18:35实拍的条带/棋盘是稀疏AGSL手采样定义伪影；尽管继续修padding/边界，用户决定不再尝试逐像素变焦。现版完全移除该AGSL、`runtimeShaderEffect`及相关测试；恢复固定 `blur(12)+vibrancy`、`DstIn`整材质平滑渐隐和36dp尾。并查清透明度不更新：derived `reveal.value` 仅在 `graphicsLayer` lambda读取时停留在初始值，改为在 composition 读取并捕获；仍无时间追赶，8dp直接显现。最终实拍 `tmp/ui/headers-blur/restored-final.png` 已见正常暖色半透明材质（大标题下原文字仍可透过，属透明度方案特性）。JVM验证 **24套件 / 118项全过**（app75，`CtPageHeadersTest`5）；最终 `dist/wuku-debug.apk` **79,473,804 bytes**，SHA-256 `5E454085A81B852F9ECD59A730B275BDF720C2440BF0F941A44C11B46821FBF0`，已安装冷启并上滑冒烟。详见[页头雾面试点](header-frosted-veil-2026-12-20.md)。

### 1.39 第三十四批：回到主页滚动折叠，撤回全站雾面方向

- 用户引用本文件 §1.29 的完成说明并明确“回到这里才对”：停止在固定轻页头/渐变透明度上继续打磨，主页恢复“问候语＋大标题随列表连续折叠为紧凑导航栏”。当前四栏、已登录头像、搜索分页、资料库/我的数据等后续产品成果保留；不重新引入广播或第五栏。
- 新建 `HomeHeaderMotion.kt`：`homeHeaderFold(offsetPx,density)` 在 56dp 真实滚动内给六通道——问候语快退、44sp 大标题淡出、22sp 居中标题后段进入、暖色材质浓度、底部收束、右侧按钮上提16dp；两套大标题不同时高可见。`HomeScreen.kt` 全屏 `Box` 内单 `LazyColumn`，首项 `home_hero` 复用于有内容/加载/错误，hero 替代 `CtBlurredTabHost`；一组刷新+40dp头像覆盖并随折叠上移，头像仍开「我的」。材质是中性暖白/暖黑高密度渐变，收起后带淡 divider，不采样 Backdrop、不快照、不做高斯/AGSL。
- 新发现/资料库退出 `CtBlurredTabHost`：普通 `Column(statusBarsPadding)`＋`CtTabPageHeader`＋内容，资料库齿轮保留；搜索与次级栏未动。`CtBlurredTabHost` 与 `liquidFrostedVeil` 标 `@Deprecated` 且零调用，AGSL已删；此前渐变透明度也不再用于主页。
- 模拟器 `emulator-5554` 最终运行包冷启实测：展开（`tmp/ui/home-header/restored-expanded.png`）问候语/大标题/刷新/头像正常；中段（`restored-mid.png`）问候语已退，大标题灰淡，刷新/头像上提且材质渐显；持续上滑收起（`restored-collapsed.png`）居中主页、暖深色紧凑栏、下线与清晰卡片正常，AndroidRuntime无新错。`HomeHeaderMotionTest` 6项全过；最终 25套件 / 125项、0 failures / 0 errors。最终包 `dist/wuku-debug.apk` **94,047,456 bytes**，SHA-256 `3AD316058E0AA193B4390C7B38375626204C11EECD69F2694ED99D756366DF3D`。详见[主页顶区折叠恢复](home-header-collapse-2026-12-20.md) §5。

## 2. 验证记录

- 调试构建：`gradlew testDebugUnitTest assembleDebug --console=plain` 成功；JVM 64 项，0 失败。交付 `dist/wuku-debug.apk`，78,516,700 bytes，SHA-256 `7C734F727F6E27A2E7A2C8E129E85A002C2F0256C7C9BDDAD76A283442708F24`。
- 设备：现有 API 35 本地模拟器 `emulator-5554`，非实体机。检查过 AndroidRuntime 无本轮崩溃；真实网络评论/取流/系统音量操作均在本机模拟器进行。
- 测试后已恢复默认音质=标准、系统媒体音量=100%、退出播放页回到主页；应用偏好原为深色外观，测试中切回深色保留。

## 3. 还没做完，不冒充完成

1. **其余页面迁移**：资料库、排行榜、我的/详情主按钮/搜索基础控件已收口；搜索历史/结果卡局部材质、站内转场、其余细节仍需继续统一。手机方向由 Manifest 锁竖屏，横屏不是现状入口。
2. **遗留清理续项**：旧 `PlayerScreen.kt` 已删且规则独立成 `PlayerRules.kt`；旧 `MiniPlayer/BottomDock`、`GlassBackdropState` 实现与 Overlays/Search 无用导入已清，仅留 `LocalGlassBottomInset`/`GlassPolicy`。不改变用户认可 Dock/迷你/暖氛围。
3. **玻璃说明**：新音量/音质浮层已换暖色玻璃外观与可读阴影，但仍采样播放器 wash，不是完整内容层折射；设置/评论按标准为实色。后续若继续打磨真实折射需重做 Backdrop 源和性能预算，不宣称已完全达到参考质感。
4. **质量/进度**：进度草稿已接单一平滑时钟、时间等宽与 PendingSeek（真实位置确认/超时），仍无真实缓冲层显示；品质标准↔高品质已实测暂停与真实起播中切换，结果按 hash 保留不被预加载清空；无损已实测暂停切换与真实 FLAC 起播（单账号单曲）；当前只有三档，不含高解析入口。真机听感、拒绝/降档及全部异常分支仍待。
5. **评论后续**：真实主列表与楼中楼只读已可用；楼中楼多页滚动实测/更多真实排序（需官方排序核验）、登录后写入/审核/失败草稿、真机长列表性能仍待。写操作没有假 UI。
6. **全量验收**：真机/低端/平板（含可能触发宽布局的窗口）/耗电/发布签名未测；模拟器系统动画尺度 0 的沉浸退让/唤回、播放器主界面及设置主页/歌词外观子页 font_scale 1.3 已实拍，但默认 1.0 连续录屏、其余大字号面板/弹层与真机帧数据未补；这些仍是最终 DoD 门槛。
