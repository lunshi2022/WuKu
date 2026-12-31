package com.cleartune.music.apple

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.basic.Text as MochiText
import ui.feice.mochi.shape.MochiCapsule
import ui.feice.mochi.shape.MochiRoundedRectangle
import ui.feice.mochi.theme.MochiTheme

/**
 * 无酷 的文字出口：默认样式取 MochiTheme 的 iOS 字阶（body 17/22），
 * 渲染走 Mochi 的 Text（单行缩字、主题 LocalContentColor），只有调用方需要
 * `textAlign` / `onTextLayout` 时才在本地补一层，不再直接引用 Material Text。
 */
@Composable
internal fun CtText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = MochiTheme.textStyles.body,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val resolvedStyle = if (textAlign != null) style.copy(textAlign = textAlign) else style
    if (onTextLayout != null) {
        BasicText(
            text = text,
            modifier = modifier,
            style = resolvedStyle,
            color = { color },
            maxLines = maxLines,
            overflow = overflow,
            softWrap = softWrap,
            onTextLayout = onTextLayout,
        )
    } else {
        MochiText(
            text = text,
            modifier = modifier,
            color = color,
            style = resolvedStyle,
            maxLines = maxLines,
            overflow = overflow,
            softWrap = softWrap,
        )
    }
}

/** Mochi G2 连续曲率圆角（替代 foundation 的 RoundedCornerShape）。 */
internal fun ctShape(radius: Dp) = MochiRoundedRectangle(radius)

/** Mochi 胶囊形状（替代 RoundedCornerShape(50)）。 */
internal val CtCapsuleShape = MochiCapsule

internal val CtShape8 = MochiRoundedRectangle(8.dp)
internal val CtShape12 = MochiRoundedRectangle(12.dp)
internal val CtShape16 = MochiRoundedRectangle(16.dp)
internal val CtShape20 = MochiRoundedRectangle(20.dp)
internal val CtShape28 = MochiRoundedRectangle(28.dp)

/** 数字滚轮文字：委托 Mochi 的 MochiCounterText（逐位滚动 + 模糊）。 */
@Composable
internal fun CtCounterText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    ui.feice.mochi.effect.content.MochiCounterText(
        text = text,
        direction = 0,
        modifier = modifier,
        color = color,
        style = style,
    )
}
