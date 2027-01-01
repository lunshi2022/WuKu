# 应用内更新清单

`version.json` 由无酷客户端通过 HTTPS 直接读取（公开文件，不含任何账号或隐私信息）。

字段说明：

- `versionCode`：递增整数，必须大于当前安装版本的 `versionCode` 才会提示更新。
- `versionName`：展示用版本号。
- `apkUrl`：GitHub Release 的 APK 直链（仅 `https://`）。
- `sizeBytes`：APK 字节数，用于下载进度与大小校验（可选）。
- `sha256`：APK 的 SHA-256，用于下载完整性校验（可选，建议填写）。
- `releasePageUrl`：发布页地址。
- `releaseNotes`：更新说明字符串数组，最大展示 12 条。

回退顺序：本清单 → GitHub Releases API（`releases/latest`）→ 打开发布页。

GitHub 直连失败时，客户端按顺序尝试公开镜像前缀 `https://ghproxy.net/` 与 `https://gh-proxy.org/`；下载按 2 MB HTTP Range 分段并支持断点续传，临时文件按 `sha256` 前缀隔离，完成后校验大小与 SHA-256。

发布新版本步骤：

1. 更新 `android/app/build.gradle.kts` 的 `versionCode` / `versionName` 与 `CHANGELOG.md`。
2. 构建 APK 并上传到 GitHub Release（标签 `vX.Y.Z`，附件命名 `wuku-X.Y.Z.apk`）。
3. 重新计算 `sizeBytes` 与 `sha256`，更新本目录 `version.json` 并推送。
