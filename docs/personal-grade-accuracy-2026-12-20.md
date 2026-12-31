# 听歌等级与累计时长口径修正（2026-12-20）

## 1. 用户反馈

「我的 → 声音档案 → 酷狗官方」显示了 `<累计时长>`、`LV.<等级>`、`成长值 <成长值> / <下级成长值>` 和一条进度条，但累计听歌时长/成长值与酷狗官方 App 不一致。

## 2. 根因与实测

无酷 2.5.0 起把概念版(lite) `/v2/get_grade_info` 的返回值直接标成官方当前等级/时长/成长值。该旧接口在本次账号上返回固定快照：即使服务器时间刷新、其他官方统计变化，`d_sec` 和各项积分仍不变。

2026-12-20 17:53–17:55 在模拟器已登录会话上做了只读、脱敏探测（临时日志仅输出下列数值，未记录 URL 参数、token、cookie 或原始包；探测代码已全部删除，交付 APK 的 dex 扫描无残留）：

| 官方只读来源 | 返回的关键数值 |
| --- | --- |
| lite `/v2/get_grade_info`，clientver 11440 | `d_sec=<秒数>`、`duration=<分钟值>`、`p_grade=<n>`、`p_current_point=<成长值>`、`p_grade_point=<本级成长值>`、`p_next_grade=<n>`、`p_next_grade_point=<下级成长值>`、`p_speed=2` |
| lite 同端点，clientver 10597 | 与上一行逐项相同，排除仅是请求版本号写错 |
| 标准登录态 `/v3/get_my_info` | `data.duration=535333`（分钟）、`data.p_grade=<n>`；没有 `p_current_point` 等成长值字段 |

- 两种官方口径直接对比：`535333 × 60 = 32,119,980 秒`，旧 lite `d_sec=30,761,543 秒`，相差 `1,358,437 秒`，约 15 天 17 小时。旧口径已明显滞后。
- 对设备上官方酷狗音乐 22.0.0 的静态核对：`GuestUserInfoDelegate` 用账号资料的 `p_grade` 显示 `LV.%d`，用资料 `duration` 显示「听歌时长：N分钟」；新版账号资料使用 `userinfoservice.kugou.com/v4/get_grade_info`，其响应模型另有当前成长值、下一等级门槛、 `p_speed_info` 等字段，不能由旧 lite 快照冒充。
- 模拟器上的官方 App 当时停在登录页，未复用或提取其凭证，因此本次没有同屏截取官方 App 的数值；准确值以同一官方服务器在本账号标准登录态下返回的账号资料为准。

## 3. 修复

1. `EmbeddedAccount.accountGrade()` 改读标准 `/v3/get_my_info` 的 `p_grade` 与 `duration`（分钟），再换算为秒供现有格式化显示。`userDetail` 与档案读取共用 `accountMyInfoRaw`；继续处理会话过期后的 token 续期，并以同口径展示错误。旧的 lite 等级查询已移除。
2. `OfficialGrade` 只保留官方账号资料确实提供的累计秒数、累计分钟数和等级。删除旧 lite 的当前成长值、当前级门槛、下一级门槛与派生进度条，避免继续展示滞后的伪官方进度。
3. 官方总览保留「官方累计听歌时长」大数字与 LV 胶囊；不再显示成长值行/进度条。口径脚注写明：等级与累计时长取自酷狗账号资料，旧版成长值快照可能滞后，因而未展示。
4. 官方排行接口的 `servertime` 可能为 Unix 秒（也可能已是格式化字符串）。新增纯函数 `officialServerTimeLabel`：保留已有文本，数字按酷狗服务器时区 `Asia/Shanghai` 渲染为 `yyyy-MM-dd HH:mm:ss`，避免页脚出现 `1797760941` 这类原值；补 JVM 单测覆盖秒、毫秒、旧文本、空值。

## 4. 验证

- `testDebugUnitTest assembleDebug`：`BUILD SUCCESSFUL`。本轮独立清点两份 XML 报告为 22 个套件 / 114 项，0 failures / 0 errors / 0 skipped（含新增的 1 项服务器时间规则测试）。
- 交付包：`dist/wuku-debug.apk`，79,384,184 bytes，SHA-256 `FB688EBAC905153AEB5EF87C4D09FE56A195C385EA46FA242EF1878C8FB54A6C`。已扫描全部 dex：无 `ClearTuneGradeProbe`、`v4-plain-fail`、`v2-11440-fail`、`accountGradeInfoRaw` 等探测残留，且包含新增的口径脚注。
- 模拟器 `emulator-5554` 实装最终包并进入「我的 → 酷狗官方」：显示 `LV.<等级>`、`<累计时长>`（由官方资料 535,333 分钟换算，旧页为 `<累计时长>`）；旧的 `<成长值> / <下级成长值>` 成长值与进度条已消失；页脚为格式化后的 `官方统计 · 服务器时间 2026-12-20 18:11:04`，并实际显示新增的「旧版成长值快照可能滞后，未展示」口径脚注。最终包实拍/树在 `tmp/grade_probe/grade_final_fb68c.png`、`ui_final_fb68c.xml`（仅草稿证据，非交付）。
- 未验证范围：未在真机/未登录官方 App 上做 UI 对照；播放是否实时/延迟入账由酷狗服务器决定，本次未新增或伪装任何上报。无酷只展示读取到的官方资料值与官方排行，不把它们与本机收听时长相加。

## 5. 2026-12-29 复核与我的页改版

- 用户反馈：酷狗 App 显示 `<官方分钟数> 分钟`，无酷显示 `<分钟数> 分钟`；图一需重新设计并移除服务器时间；图二需显示会员有效期（2030-01-01）。
- 真账号只读探测（仅日志数值码，探测代码最终已全部删除、dex 无残留）：
  - 标准 `/v3/get_my_info` 返回 `data.duration=<分钟数>`、`p_grade=<n>`、`servertime`、`logintime`；资料内无其他时长字段（无 `r_duration`/`dura_With_M`）。`su_vip_end_time` 为空串，`vip_type=6`、`svip_level=5`。
  - 概念版 `/v2/get_grade_info`（3116/11440 与 3116/10597）仍返回固定旧快照：`d_sec=<秒数>`、`duration=<分钟值>`、`p_grade=<n>`、`p_current_point=<成长值>`，未采用。
  - 尝试 `userinfoservice.kugou.com/v4/get_grade_info`（标准 1005/20489 与概念 3116/11440、多种签名/公钥/网关/设备注册 dfid 组合）全部被拒：标准返回 `status=0,error_code=20006`，概念返回 `20018`；`/v1/get_my_userinfo` 同样 `20006/20018`；标准 v2 返回 `20006`。因此当前二维码登录会话无法读取 v4 实时时长。
  - 结论：无酷展示的 `<分钟数>` 是账号资料接口真实返回值；与官方 App 的 `<官方分钟数>` 相差 97 分钟，可能来自官方 App 的本机未入账/实时流式统计（v4 不可达，未实证）。不改用旧快照也不伪造差值；官方页脚已注明账号资料口径可能较酷狗 App 实时统计有延迟。
  - 会员有效期已真实存在于 `/v1/get_union_vip` 的 `expiresAt`（本次为 `2030-01-01 00:00:00`），无需新增接口。
- UI：`OfficialGradeCard` 主数字改为官方分钟数 `<分钟数>` + 单位「分钟」，下方「折合 <累计时长>」，保留 LV 胶囊，删除「服务器时间」行与重复 `LV.<等级> · 累计…` 行；`accountEntitlementStatus` 对有效会员追加「有效期至 yyyy-MM-dd」，账号页「会员权益」同步显示；新增 `vipExpiryDate` 纯函数与 JVM 单测。
- 验证：`testDebugUnitTest assembleDebug` 通过，46 套件 256 项全过；新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `ee2df44821178189123f55563b1d6d2eb4774cb843fb92e9095f38dd5a841e36`；dex 扫描无 `ClearTuneGradeProbe`/`probeV4Variant` 等残留；模拟器真账号「我的」实测显示「<分钟数> 分钟 / 折合 <累计时长> / LV14」与「有效会员 · 有效期至 2030-01-01」。
- 2026-12-29 追加：按用户要求删除「账号与权益」弹层（`AccountSheet`）及其 `accountSheetOpen` 状态/返回键处理/无用展示函数与测试；「我的」页账号卡改为纯展示（无 chevron/点击），有效期保留在副标题。`testDebugUnitTest assembleDebug` 46 套件 253 项全过；新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `09c285b91276c7aee544a167b022731b308a118150c6d4c5ab74d758aeddb62b`；模拟器真账号点击「我的」账号卡不再弹层、无崩溃。
- 2026-12-29 追加2：按用户反馈调整「我的」页：①「退出登录」移入顶部账号卡第二行（红色 destructive 行，副标题「切回游客模式，本机听歌记录保留」），移除底部条目；②「官方常听歌曲」重排为固定列：左排名 22dp（前三强调色）→封面 44dp→标题/歌手（单行省略）→右侧定宽次数→统一 32dp 爱心收藏按钮（所有行均有，可点 `vm.toggleFavorite`），列表页与完整榜单共用；③删除「官方常听歌手」卡片及本地 `officialArtists` 聚合（完整榜单页内自有推算歌手区不受影响）。`testDebugUnitTest assembleDebug` 46 套件 253 项全过；新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `ce22ce79c6ea4a07b14921b45ee8335eb1aeea9d5c4f300c4a08e84d625d4e47`；模拟器真账号实测顶部退出登录与六首歌行对齐、无歌手卡（未点收藏键，遵守 QA 禁止账号写）。
- 2026-12-29 追加3：删除完整榜单页的「常听歌手 · 由榜单推算」卡片/脚注及 `officialArtistAggregates` 引用；「官方常听歌曲」卡片内容统一左右内边距 12dp（标题、歌曲行、底部「查看完整榜单」按钮与卡片圆角边缘留出间距）。`testDebugUnitTest assembleDebug` 46 套件 253 项全过；新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `112c3a7e34e407ecf78ed9cb3da1f46850f23b037b04cc38b34818a81161583b`；模拟器实测卡片边距与完整榜单（120 首结束、无推算歌手卡）正常。
- 2026-12-29 追加4：「我的」账号卡改为自绘头部行，VIP 徽标紧跟昵称后（原最右 status 槽），副标题仍为「有效会员 · 有效期至 yyyy-MM-dd」并保留分隔线与退出登录行；资料库账号卡（`LibraryScreen.AccountStrip`）同步显示「有效会员 · 有效期至 yyyy-MM-dd」（无有效期回退「官方权益已核验」）。`testDebugUnitTest assembleDebug` 46 套件 253 项全过；新包 `dist/wuku-debug.apk` 76,896,626 bytes，SHA-256 `8d631041439006fec73f5ef790df74149a024bbb31068a0edbcd1a75e2a4c9eb`；模拟器实测两卡显示正常。
