# 评论资源标识缺失时的官方解析与可见行口径（2026-12-30）

## 1. 现象

- 用户截图：「相见恨晚 · 彭佳慧」评论面板显示「评论暂不可用 — 这首歌缺少可用的评论资源标识。」，询问是否真的没有评论。
- 设备核对（`emulator-5554`，`cleartune_playback_v1` / `cleartune_apple_v2`）：该曲目来自持久化歌单/队列，`hash=FF35719CB558578A9DE36567DDC59FDD`、`audioId=""`、`albumId="0"`。ViewModel 的 `commentsAvailable` 因 `audioId` 为空直接进入不可用态，从未请求上游。

## 2. 上游核实（合成游客剖析，只记数值/状态，不存凭证与原始回包）

- 以该曲 hash 调官方媒体库 `POST https://gateway.kugou.com/v2/get_res_privilege/lite`（`x-router: media.store.kugou.com`，标准 1005/20489 Android 签名，`resource=[{type:audio, hash, album_id:0}]`），返回同一 hash 行：`album_audio_id=576303815`、`duration=255034`、`album_id=0`。
- 用 `mixsongid=576303815` + `hash` 调 `/r/v1/rank/topliked` 与 `/r/v1/rank/newest`：`count=19`，`list=18` 行，`childrenid=302587569`，`status=1`。
- 该音频资源的 18 行均为真实评论（正文非空、`status=1`、`is_hidden_cmt=0`），但全部 `is_publish=0`。对照官方搜索首条的「相见恨晚 / 彭佳慧 / 敲敲我的头」（hash `01214FB8…`、`mixsongid=32195964`）同接口 `count=133017`、行 `is_publish=1`；差异是不同音频版本各自的真实评论数，未跨版本合并。
- 结论：**不是没有评论**。该 hash 对应真实官方音频资源有 19 条评论；应用此前因缺少 `audioId` 未发起请求，且旧过滤规则误把 `is_publish=0` 的真实行全部丢弃（即便请求成功也会显示「暂无评论」）。

## 3. 改动

- 新增 `core:data/.../embedded/CommentResourceLookup.kt`：`buildRequest` 生成 `/v2/get_res_privilege/lite` POST（`x-router: media.store.kugou.com`，body 含 `appid/clientver/area_code/behavior/resource/qualities`）；`parseMixSongId` 从 `data[]` 取 `album_audio_id`（兼容 `info.album_audio_id`、`mixsongid`、字符串/数字），优先精确 hash 行，单行异 hash 作为规范版本回退，0/空丢弃。
- `EmbeddedComments.kt`：新增进程内 `commentAudioId(song)` 解析器——优先歌曲已有 `audioId`，缺失时按 hash 经上述接口解析并缓存（含已确认未命中，上限 512）；排序评论、旧列表、分类、热词、楼中楼回复全部使用解析后的 `mixsongid`。网络异常/服务错误按原错误文案抛出，不伪造。
- `CommentParsing.kt`：`isHiddenCommentRow` 仅按 `is_hidden_cmt=1`、`status<0` 判隐藏；移除 `is_publish=0` 过滤（真实可见旧/替代音频行会带该值），空正文/缺 id 仍丢弃。
- `AppleViewModel.kt`：`commentsAvailable(song)` 改为 `song.hash.isNotBlank()`（评论接口按 hash 解析资源标识，不再要求行内已有 `audioId`）。
- 新增 `CommentResourceLookupTest`（7 项，合成数据）：请求形状/哈希规范化、精确行优先、字符串与嵌套 id、规范回退与 0/空拒绝、id 校验；更新 `CommentParsingTest.hiddenRowsAndBlankIdentityAreSkipped` 断言 `is_publish=0` 可见行保留。

## 4. 测试与实测

- `gradle testDebugUnitTest assembleDebug --console=plain` → `BUILD SUCCESSFUL`；JVM **49 套件 267 项**全过（0 失败/跳过/错误）。
- 交付 APK：`dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `901703ebd9f63d754bfec8f534d13246f8b9774c0f1a331362ad9d1fa7426f63`；`adb install -r` 到 `emulator-5554`，冷启动 `TotalTime: 2160ms`。
- 模拟器实测（保留旧数据覆盖安装）：主页迷你条仍为「相见恨晚 / 彭佳慧」→ 进入播放页，评论角标显示 **19** → 打开评论面板标题「评论 19条」，热门/最新 tab 下真实评论行（含歌手/属地/等级/赞数与「回复 1」）正常渲染；点「回复 1」进入回复页显示 1 条真实回复。全程只读，未触发任何写操作。
- 说明：该曲当前版本对应的是 19 条评论的音频资源（用户评论也提到「这歌没人?」「评论都有限制了吗」），并非搜索首条另一版本（133,017 条）；未把不同版本评论混在一起。

## 5. 边界

- 仅模拟器实测、只读评论；未测真机/低端/断网失败文案清屏；解析缓存仅进程内存，不落盘凭证或签名 URL。`/mcomment/v1/cmtlist` 等旧接口在游客直接访问时返回 `Access Deny !!!`，本次主要走已验证的 `/r/v1/rank/*`（热门/最新）。
