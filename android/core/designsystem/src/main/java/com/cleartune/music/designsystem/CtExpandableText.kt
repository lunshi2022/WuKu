package com.cleartune.music.designsystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Collapsible long text with an inline text action instead of a pill button.
 * The collapsed last line fades out at its trailing edge; the toggle only
 * appears when the real text overflows or is expanded.
 */
@Composable
fun CtExpandableText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    collapsedLines: Int = 3,
    expandLabel: String = "展开",
    collapseLabel: String = "收起",
    actionColor: Color = color,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    var internalExpanded by remember(text) { mutableStateOf(false) }
    val isExpanded = expanded ?: internalExpanded
    var overflows by remember(text, collapsedLines) { mutableStateOf(false) }
    val density = LocalDensity.current
    val fadeWidth = with(density) { 44.dp.toPx() }
    val lineHeightPx = with(density) { style.lineHeight.toPx() }
    val toggle: (Boolean) -> Unit = { next ->
        if (expanded == null) internalExpanded = next
        onExpandedChange?.invoke(next)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        BasicText(
            text = text,
            style = style.copy(color = color),
            maxLines = if (isExpanded) Int.MAX_VALUE else collapsedLines,
            overflow = if (isExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (!isExpanded) overflows = result.hasVisualOverflow
            },
            modifier = Modifier
                .fillMaxWidth()
                // DstOut must stay inside this text's own offscreen layer;
                // without it the fade blends against the window and leaves a
                // dark smear over the Fluid background.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (!isExpanded && overflows) {
                        val top = (size.height - lineHeightPx).coerceAtLeast(0f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = size.width - fadeWidth,
                                endX = size.width,
                            ),
                            topLeft = Offset(size.width - fadeWidth, top),
                            size = Size(fadeWidth, size.height - top),
                            blendMode = BlendMode.DstOut,
                        )
                    }
                },
        )
        if (overflows || isExpanded) {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(
                    text = if (isExpanded) collapseLabel else expandLabel,
                    style = style.copy(color = actionColor),
                    modifier = Modifier
                        .padding(vertical = 8.dp, horizontal = 2.dp)
                        .clickable(role = Role.Button) { toggle(!isExpanded) },
                )
            }
        }
    }
}
