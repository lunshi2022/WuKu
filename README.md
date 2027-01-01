# 无酷 WuKu

> 非官方酷狗音乐第三方 Android 客户端 · Kotlin + Jetpack Compose + Media3
>
> **开发者：论世先生**

[![Version](https://img.shields.io/badge/version-2.8.1-blue.svg)](https://github.com/lunshi2022/WuKu/releases)
[![Android](https://img.shields.io/badge/Android-14%2B-3DDC84.svg)](https://developer.android.com)
[![License](https://img.shields.io/badge/license-MIT-green.svg)](LICENSE)

无酷是一款保留暖色动态背景与液态玻璃质感的 Android 音乐客户端：暖色 Fluid 流体背景、液态玻璃 Dock 与迷你播放器、沉浸逐词歌词、十段均衡器与应用内更新。

> 本项目为非官方第三方客户端，与酷狗音乐及其关联公司无隶属、合作或授权关系。歌曲、榜单、歌单、歌词、封面与账号数据均来自酷狗官方服务接口，仅供个人学习、研究与技术交流；不提供破解付费权益、伪造会员或绕过授权的功能，请支持正版音乐。

## 下载与安装

- 最新版本请前往 [GitHub Releases](https://github.com/lunshi2022/WuKu/releases) 下载 APK。
- 当前基线：`versionName 2.8.1` / `versionCode 12`，最低 Android 14（API 34），Debug 签名；Release APK `wuku-2.8.1.apk` 60,773,495 bytes，SHA-256 `cf86a0abd7187e7f8f32b0eb51603ef260481603e38d2398cfc3e6048dc6069e`。
- 首次安装需在系统设置中允许浏览器或文件管理器「安装未知应用」；覆盖安装需使用同一签名。
- 应用内部包名保留 `com.cleartune.music`，用于兼容已有安装与本地数据（资料库、播放检查点、设置）的升级迁移。

## 应用内更新

设置 → 关于 → 检查更新，或启动后自动检查（默认 12 小时一次）：

1. 读取仓库公开清单 [`update/version.json`](update/version.json)，失败时回退到 GitHub Releases API。
2. 对比 `versionCode` / 版本号，发现新版本时展示版本说明与安装包大小。
3. 点击「立即更新」下载公开 Release APK，显示下载进度；直连 GitHub 失败时自动尝试公开镜像（`ghproxy.net` / `gh-proxy.org`），按 2 MB 分段下载并支持断点续传；完成后校验大小与 SHA-256。
4. 点击「安装更新」调起系统安装器；首次会引导开启「安装未知应用」权限，返回后继续安装。
5. 无 APK 资源或需要手动下载时，可前往 GitHub Releases 页面。

更新检查与下载只请求公开的 GitHub 文件、Releases 接口与上述公开镜像，不上传账号、Cookie、播放记录或任何本地数据。

## 主要功能

- **主页与发现**：暖色 FluidBackdrop、液态玻璃底栏 / 迷你播放器；四栏导航「主页 / 新发现 / 资料库 / 搜索」；每日推荐、官方「热门好歌精选」与「专属推荐」；排行榜与热搜。
- **播放**：Media3 ExoPlayer + MediaSessionService；后台与通知栏播放控制；播放检查点冷恢复（仅恢复暂停态，不自动出声）；睡眠定时与音量直滑。
- **歌词**：KRC 逐词歌词、官方歌词译文、歌词偏移、双语 / 字重 / 对齐 / 动效设置；高潮标记与进度轨吸附。
- **搜索与目录**：搜索分组热搜、双列榜单卡、歌曲 / 艺人 / 专辑 / 歌单 / 榜单详情、触底续页与去重。
- **账号与资料库**：酷狗扫码登录（仅本地加密 vault 保存会话）、会员权益官方核验、个人听歌档案、本机资料库、收藏 / 歌单、官方云歌单同步。
- **音效与外观**：十段均衡器、浅色 / 深色 / 跟随系统、液态玻璃与静态回退、封面配色氛围、动态效果适配。
- **评论**：热门 / 最新排序、分页加载、图片与 IP 属地展示（只读）。
- **其他**：封面加载优化与缓存管理、本地播放统计、队列编辑、最近播放单删撤销等。

## 技术栈

- Kotlin 2.4.21、Jetpack Compose、AndroidX Media3 1.8.0
- Coil 3.6.3（封面加载与缓存）、OkHttp 4.12.0
- Mochi Compose / Mochi Icons 0.7.0、Backdrop / Capsule
- 模块：`:app`、`:core:model`、`:core:designsystem`、`:core:data`

## 构建

```powershell
cd android
./gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

产物位于 `android/app/build/outputs/apk/debug/app-debug.apk`。需要 Android SDK（compileSdk 37.2、JDK 17）与 Gradle 9.9.2。

## 更新清单格式

`update/version.json`：

```json
{
  "versionCode": 12,
  "versionName": "2.8.1",
  "apkUrl": "https://github.com/lunshi2022/WuKu/releases/download/v2.8.1/wuku-2.8.1.apk",
  "sizeBytes": 60773495,
  "sha256": "cf86a0abd7187e7f8f32b0eb51603ef260481603e38d2398cfc3e6048dc6069e",
  "releasePageUrl": "https://github.com/lunshi2022/WuKu/releases/tag/v2.8.1",
  "releaseNotes": ["更新说明一", "更新说明二"]
}
```

发布新版本时：构建 APK → 上传到对应 GitHub Release → 更新清单中的 `versionCode`、`versionName`、`apkUrl`、`sizeBytes`、`sha256` 与 `releaseNotes`。

## 文档与仓库结构

- `docs/`：开发与验证文档（设计、协议、功能记录）；历史截图与本地验证证据不随仓库发布。
- `update/`：应用内更新清单。
- `android/`：Android 客户端源码与单元测试。
- `server/`：早期 Node 对照与 vendored `KuGouMusicApi` 调研快照，**App 不依赖、不访问、不打包**。
- `CHANGELOG.md`：版本更新日志。
- `THIRD_PARTY_NOTICES.md`：第三方组件与许可说明。

## 更新日志

见 [CHANGELOG.md](CHANGELOG.md)。当前版本 **v2.8.1**：全新桌面图标与暖色启动页、详情多选改版、本机常听点播与收藏，并修复喜爱歌曲重复条目与红心状态不一致问题。

## 许可

本项目新增代码采用 [MIT License](LICENSE)，Copyright (c) 2026 论世先生 (WuKu / 无酷)。第三方组件与协议参考许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
