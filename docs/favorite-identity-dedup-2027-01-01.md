# 喜爱歌曲身份匹配与重复条目修复（2027-01-01）

## 现象

- 「我的 · 本机常听」等入口播放后，播放页 / 迷你条红心显示未收藏，但「喜爱的歌曲」中实际已有该曲。
- 点击红心后「喜爱的歌曲」出现同一首歌的两条记录。

## 根因

- 本机收听档案重建的队列歌曲使用合成 ID `local_<HASH>`（`PersonalArchiveRules.localArchivePlayableSong`），云端 / 资料库收藏使用纯 hash 作为 ID。
- 红心判断、乐观更新、云同步合并、批量收藏、历史同步迁移此前只比较 `song.id`，把同一首曲目当作两首歌。
- 云同步合并按 `id` 去重，本地 `local_<HASH>` 写入会与云端 hash 条目并存；启动加载也不清理历史重复。
- 模拟器实测：本地 `library_v1` 的 1983 条收藏中有 `local_35273921D405302290C9B1BDEA1AECEB` 与 `35273921D405302290C9B1BDEA1AECEB` 两条《I Was a Fool》，hash 相同。

## 修复

- 新增 `FavoriteRules.kt`：`favoriteSongKey` 以曲目 hash 为收藏身份（无 hash 时退回 id），`sameFavoriteSong` 同时按 id 与 hash 匹配；`dedupeFavoriteSongs` 合并重复项、保留首次位置与元数据更完整的条目；`preferFavoriteEntry` 供同步合并优先保留云端完整条目。
- `AppleViewModel`：`isFavorite`、单曲 / 批量收藏、撤销回滚、待同步键、本地写入记录、`mergeSyncedFavorites`、首次账号迁移与 `applyFavoriteState` 全部改用统一身份；启动加载时调用 `sanitizeFavoriteLibrary` 自动清理并回写历史重复。
- 所有红心状态与 `favoritePendingIds` 读取（详情、搜索、播放页、迷你条、歌曲菜单、个人中心、通知栏）统一调用 `isFavoriteSong` / `favoriteSongKey`。

## 验证

- 新增 `FavoriteIdentityRulesTest` 7 项：`local_` 重建与正式条目匹配、无 hash 退回 id、去重保留完整条目、历史重复清理、同步合并去重 / 取消 / 升级。
- 全模块 `testDebugUnitTest assembleDebug` 通过（60 个测试结果文件、331 项，0 失败）。
- 模拟器安装后冷启动：收藏数 1983 → 1982，`I Was a Fool` 仅保留 `id = hash`、带 `audioId / albumId / durationMs` 的完整条目。
