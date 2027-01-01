package com.cleartune.music.apple

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.MochiCheckbox
import ui.feice.mochi.basic.MochiDialogDefaults
import ui.feice.mochi.basic.MochiDialogScrollContent
import ui.feice.mochi.basic.MochiHoldButton
import ui.feice.mochi.basic.MochiHoldButtonDefaults
import ui.feice.mochi.theme.MochiTheme

/**
 * 首次启动免责声明：一次性的「先知道，再使用」提示。
 * 按住关闭 = 确认已阅读；未勾选「不再提示」则下次冷启动继续出现。
 * 返回键/根布局关闭只关掉本次，不落盘。完整声明仍常驻设置 → 关于 → 免责声明。
 */
internal object DisclaimerPrefs {
    /** 声明正文实质修改时递增，让所有用户重新看到首次提示。 */
    const val REVISION = 1

    private const val PREFS_NAME = "cleartune_prefs"
    private const val KEY_SEEN_REVISION = "disclaimer_seen_revision"

    fun isSeen(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SEEN_REVISION, 0) >= REVISION

    fun markSeen(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SEEN_REVISION, REVISION)
            .apply()
    }
}

private const val FIRST_RUN_DISCLAIMER_SUMMARY =
    "无酷是非官方第三方酷狗音乐客户端，与酷狗音乐无隶属或授权关系。" +
        "仅供个人学习研究，不提供破解权益或伪造会员；内容版权归原权利人，请支持正版。"

/** 首次声明的「按住关闭」需要连续按住这么久才确认，防止一眼扫过直接关闭。 */
private const val FIRST_RUN_DISCLAIMER_HOLD_MILLIS = 5_000

@Composable
internal fun FirstRunDisclaimer() {
    val context = LocalContext.current
    var visible by rememberSaveable { mutableStateOf(!DisclaimerPrefs.isSeen(context)) }
    if (!visible) return
    var showFull by rememberSaveable { mutableStateOf(false) }
    var dontShowAgain by rememberSaveable { mutableStateOf(true) }
    val cs = MochiTheme.colorScheme
    val dialogColors = MochiDialogDefaults.colors()
    AppleDialog(
        onDismiss = { visible = false },
        title = "免责声明",
        message = FIRST_RUN_DISCLAIMER_SUMMARY,
        actions = emptyList(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(CtCapsuleShape)
                    .clickable(onClickLabel = "查看完整免责声明") { showFull = true }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CtText(
                    "查看完整免责声明",
                    style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = cs.primary,
                )
                CtIcon(
                    "chevron-right",
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CtCapsuleShape)
                    .toggleable(
                        value = dontShowAgain,
                        role = Role.Checkbox,
                        onValueChange = { dontShowAgain = it },
                    )
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochiCheckbox(checked = dontShowAgain, onCheckedChange = null)
                Spacer(Modifier.width(12.dp))
                CtText(
                    "不再提示",
                    style = MochiTheme.textStyles.body,
                    color = cs.onSurface,
                )
            }
            // MochiDialogAction 的 holdToConfirm 固定 1.2s，无法自定义时长；
            // 这里直接用 MochiHoldButton 的 holdMillis，外观沿用主色胶囊按钮。
            MochiHoldButton(
                onConfirm = {
                    if (dontShowAgain) DisclaimerPrefs.markSeen(context)
                    visible = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(MochiDialogDefaults.ButtonHeight),
                holdMillis = FIRST_RUN_DISCLAIMER_HOLD_MILLIS,
                colors = MochiHoldButtonDefaults.colors(
                    container = dialogColors.primary,
                    content = dialogColors.onPrimary,
                    progress = dialogColors.onPrimary.copy(alpha = 0.24f),
                ),
            ) {
                CtText(
                    "按住关闭",
                    style = MochiTheme.textStyles.navTitle,
                    color = dialogColors.onPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
        }
    }
    if (showFull) {
        DisclaimerDocumentDialog(onDismiss = { showFull = false })
    }
}

@Composable
internal fun DisclaimerDocumentDialog(onDismiss: () -> Unit) {
    AppleDialog(
        onDismiss = onDismiss,
        title = "免责声明",
        actions = listOf(AppleDialogActionSpec(text = "关闭", tone = AppleDialogActionTone.Cancel)),
    ) {
        MochiDialogScrollContent {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DisclaimerDocumentBody()
            }
        }
    }
}

internal val WUKU_DISCLAIMER = listOf(
    "无酷是非官方第三方酷狗音乐客户端，由论世先生开发与维护，与酷狗音乐及其关联公司无隶属、合作或授权关系。",
    "歌曲、榜单、歌单、歌词、封面、热搜与账号数据均来自酷狗官方服务接口，权利归原权利人所有。",
    "仅供个人学习、研究与技术交流，不提供破解付费权益、伪造会员或绕过授权的功能；请支持正版音乐。",
    "使用本应用产生的直接或间接损失由使用者自行承担；如权利方认为内容不当，请联系开发者处理。",
    "新增代码采用 MIT 许可；开源组件遵循各自许可，详见「开源组件」。",
)

@Composable
internal fun DisclaimerDocumentBody() {
    WUKU_DISCLAIMER.forEach { text ->
        CtText(
            text,
            style = MochiTheme.textStyles.footnote,
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
    }
}
