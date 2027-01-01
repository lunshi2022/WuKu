package com.cleartune.music.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cleartune.music.BuildConfig
import kotlin.math.roundToInt
import ui.feice.mochi.theme.MochiTheme

/**
 * In-app update dialog: shows the remote version and release notes, then
 * downloads the public release APK and hands it to the system installer.
 */
@Composable
internal fun AppUpdateDialog(update: AppUpdateUi, vm: AppleViewModel) {
    val info = update.info ?: return
    val colors = LocalAppleColors.current
    val cs = MochiTheme.colorScheme
    val downloading = update.downloadState == UpdateDownloadState.DOWNLOADING
    val ready = update.downloadState == UpdateDownloadState.READY
    val failed = update.downloadState == UpdateDownloadState.FAILED

    val actions = buildList {
        add(
            AppleDialogActionSpec(
                text = if (downloading) "后台下载" else "稍后",
                onClick = vm::skipUpdateVersion,
                tone = AppleDialogActionTone.Cancel,
            ),
        )
        when {
            downloading -> Unit
            ready -> add(
                AppleDialogActionSpec(
                    text = "安装更新",
                    onClick = vm::installDownloadedUpdate,
                    tone = AppleDialogActionTone.Primary,
                ),
            )
            failed || update.error != null -> add(
                AppleDialogActionSpec(
                    text = "重试",
                    onClick = vm::startUpdate,
                    tone = AppleDialogActionTone.Primary,
                ),
            )
            info.apkUrl.isNullOrBlank() -> add(
                AppleDialogActionSpec(
                    text = "前往下载",
                    onClick = vm::startUpdate,
                    tone = AppleDialogActionTone.Primary,
                ),
            )
            else -> add(
                AppleDialogActionSpec(
                    text = "立即更新",
                    onClick = vm::startUpdate,
                    tone = AppleDialogActionTone.Primary,
                ),
            )
        }
    }

    AppleDialog(
        onDismiss = vm::dismissUpdateDialog,
        title = "发现新版本 v${info.versionName}",
        actions = actions,
    ) {
        ui.feice.mochi.basic.MochiDialogScrollContent {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CtText(
                        "当前 v${BuildConfig.VERSION_NAME}",
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    CtIcon("chevron-right", contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                    CtText(
                        "新版本 v${info.versionName}",
                        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.primary,
                    )
                }
                info.apkSizeBytes?.takeIf { it > 0L }?.let { size ->
                    CtText(
                        "安装包 ${formatUpdateSize(size)}",
                        style = MochiTheme.textStyles.footnote,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (info.releaseNotes.isNotEmpty()) {
                    CtText(
                        "更新内容",
                        style = MochiTheme.textStyles.navTitle,
                        color = cs.onSurface,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    info.releaseNotes.forEach { note ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                            CtText("·", style = MochiTheme.textStyles.footnote, color = cs.primary)
                            Spacer(Modifier.width(7.dp))
                            CtText(
                                note,
                                style = MochiTheme.textStyles.footnote,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                when {
                    downloading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CtCapsuleShape)
                                .background(cs.surfaceVariant),
                        ) {
                            if (update.progress > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(update.progress.coerceIn(0f, 1f))
                                        .fillMaxHeight()
                                        .background(cs.primary),
                                )
                            }
                        }
                        val percent = (update.progress * 100f).roundToInt().coerceIn(0, 100)
                        val downloaded = formatUpdateSize(update.downloadedBytes)
                        val total = info.apkSizeBytes?.let(::formatUpdateSize).orEmpty()
                        val detail = when {
                            total.isNotEmpty() && downloaded.isNotEmpty() -> "$downloaded / $total"
                            downloaded.isNotEmpty() -> downloaded
                            else -> ""
                        }
                        CtText(
                            buildString {
                                append(if (update.progress > 0f) "正在下载 $percent%" else "正在下载…")
                                if (detail.isNotEmpty()) append(" · $detail")
                            },
                            style = MochiTheme.textStyles.footnote.copy(fontFeatureSettings = "tnum"),
                            color = cs.onSurfaceVariant,
                        )
                    }
                    ready -> {
                        DocBody(
                            text = "安装包已下载完成，点击「安装更新」并允许本应用安装未知应用即可完成升级。",
                        )
                    }
                    failed || update.error != null -> {
                        val message = update.error ?: "下载失败，请稍后重试"
                        CtText(
                            message,
                            style = MochiTheme.textStyles.footnote,
                            color = colors.favorite,
                        )
                        CtText(
                            "下载失败？前往 GitHub Releases 手动下载",
                            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                            color = cs.primary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .clickable(onClick = vm::openUpdateReleasePage),
                        )
                    }
                }
                if (info.apkUrl.isNullOrBlank()) {
                    DocBody(text = "当前更新没有可直接下载的安装包，将打开 GitHub 发布页。")
                }
            }
        }
    }
}

@Composable
private fun DocBody(text: String) {
    CtText(
        text = text,
        style = MochiTheme.textStyles.footnote.copy(fontSize = 13.sp),
        color = MochiTheme.colorScheme.onSurfaceVariant,
    )
}
