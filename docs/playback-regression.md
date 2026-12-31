# 播放取流与权益分类回归夹具（2026-12-22）

> 只记录本轮实际改动与验证范围。仍为 2.7.0 debug 源码；未联网、未使用真实账号、未替换 `dist/` APK、未在模拟器/真机重装验证。

## 1. 为什么改

`core:data/.../embedded/EmbeddedBackend.kt` 同时承担会话、二维码登录、日推、取流和权益文案，取流与权益判断为 `private`，JVM 单测无法在不触碰 Android 存储/网络的情况下覆盖。本轮只做行为不变的提取，让脱敏合成夹具直接验证分支；不改协议、不改请求形状、不改错误文案。

- 新增 [`EmbeddedPlayback.kt`](../android/core/data/src/main/java/com/cleartune/music/apple/embedded/EmbeddedPlayback.kt)：`PlaybackResolver(call, cookieProvider)`，原样搬移 `resolveSongUrl`、v6 索引选取/试听拒绝、v5 请求、`fail_process: buy` 降档重试、按码率/体积反推实际档位、错误分类与 URL 提取；`EmbeddedBackend.resolveSongUrl` 仅委托。
- 新增 [`EmbeddedEntitlement.kt`](../android/core/data/src/main/java/com/cleartune/music/apple/embedded/EmbeddedEntitlement.kt)：`EntitlementPolicy.classify`，原样搬移日推权益状态机（guest/unverified/not_member/加赠齐全/部分/失败/缺失）。
- `core/data` 测试配置：`unitTests.isReturnDefaultValues = true`（使 `android.util.Log` 在 JVM 单测为空操作）；`testImplementation("org.json:json:20240303")` 提供真实 `JSONObject`（仅测试类路径，不进 APK）。

## 2. 新增测试（20 项）

全部使用合成/脱敏夹具：保留域名 `.invalid`、固定测试 token 文案，不含真实凭证、Cookie、二维码、签名 URL 或原始上游回包。

- `PlaybackResolverTest`（14 项）
  - v5 根对象/`data` 包装、HTTPS 优先、`backup_url` 回退；请求参数（`hash` 小写、`quality`、`album_id`/`album_audio_id`、`x-router`、`encryptKey`）；按 `fileSize/timeLength/extName` 反推实际档位（128/320）。
  - 非 HTTP(S) 链接被拒绝，不交给播放器。
  - 请求 320 且 `fail_process:["buy"]` 时只重试 128，返回标准档真实 URL，绝不返回试听链接；128 仍返回 `buy` 时报错不返回 URL。
  - 错误映射：20028/“需要验证” → `PLAYBACK_VERIFICATION_REQUIRED` 403；30010/30011/30012/“购买”/“会员权益不足” → `PLAYBACK_NOT_ENTITLED` 403；其余 → `PLAYBACK_SOURCE_UNAVAILABLE` 502。
  - v6 路径：有 `vip_token` 时 `POST https://tracker.kugou.com/v6/priv_url`；请求体 `qualities` 九档顺序、hash 小写、`vip` 缺省补 6、已有非零 `vip_type` 原样携带、`tracker_param.viptoken/key` 与 `token/userid` 形状；索引数组取档；单 URL 时按码率反推实际档位。
  - v6 试听三类拒绝条件（`priv_status=0`、非空 `fail_process`、`fileSize` 小于 200KB）均回退 v5；v6 网络失败回退 v5；v6 与 v5 都失败时保留 v6 分类。
  - 非法 hash 不发请求；未知音质归一为 128。
- `EntitlementPolicyTest`（6 项）
  - 游客、已登录未核验/未检查/无状态、已核验但无有效会员、有效会员加赠齐全/部分/缺失/失败（仅安全错误码回显）、负数/零总数夹紧；任何分支都不虚增曲目、不把未核验账号标成会员。

## 3. 验证

- 命令：`cd android && gradle testDebugUnitTest assembleDebug --console=plain --offline`
- 结果：`BUILD SUCCESSFUL`；JVM 测试 **62 项，0 失败 0 跳过**（原 42 + 新增 20）；debug APK 构建成功。
- `EmbeddedBackend.kt` 仍有一处原有编译警告（`memberEligible && session != null` 条件恒真），本轮未改行为。

## 4. 未验证 / 边界

- 夹具替换的是 `PlaybackResolver` 的 `call` 回调，未经过 `KugouTransport` 的实际签名与 OkHttp 层，也不代表线上 v5/v6 可用。
- 未执行真实账号登录、真实 `vip_token` v6 成功分支、320/flac 整首试听或真实云收藏写入；此前 v272 的验证边界仍适用。
- 构建产物未复制到 `dist/`，未安装到模拟器/真机；本轮无 UI/协议/持久化行为变化，不需要重新录制截图或改 `v272` APK 记录。
