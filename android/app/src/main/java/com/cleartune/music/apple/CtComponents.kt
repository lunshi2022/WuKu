package com.cleartune.music.apple

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ui.feice.mochi.shape.MochiCapsule

/** Spacing and radius roles from the 无酷 UI standard. */
internal object CtSpace {
    val pageHorizontal: Dp = 20.dp
    val groupHorizontal: Dp = 18.dp
    val groupVertical: Dp = 12.dp
    val labelTop: Dp = 24.dp
}

internal object CtRadius {
    val group = 18.dp
    val inner = 13.dp
    val capsule = 999.dp
}

/**
 * Single member-status badge used by Library, account sheet, Personal Center
 * and Settings, placed right after the nickname. Redesigned as a gold-gradient
 * capsule carrying an in-house jeweled-crown mark and the official label text.
 */
@Composable
internal fun CtVipStatusChip(text: String, modifier: Modifier = Modifier) {
    val colors = LocalAppleColors.current
    val gold = colors.gold
    val ink = colors.onGold
    val shape = MochiCapsule
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        lerp(gold, Color.White, 0.36f),
                        gold,
                        lerp(gold, Color.Black, 0.16f),
                    ),
                ),
            )
            .border(
                width = 0.6.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.70f), Color.White.copy(alpha = 0.06f)),
                ),
                shape = shape,
            )
            .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VipCrownMark(tint = ink, modifier = Modifier.size(13.dp))
        CtText(
            text = text,
            style = AppleType.badge.copy(letterSpacing = 0.4.sp),
            color = ink,
            maxLines = 1,
        )
    }
}

/** Three-point jeweled crown mark drawn in-house for the member badge. */
@Composable
private fun VipCrownMark(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val body = Path().apply {
            moveTo(w * 0.13f, h * 0.74f)
            lineTo(w * 0.07f, h * 0.34f)
            lineTo(w * 0.31f, h * 0.53f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.69f, h * 0.53f)
            lineTo(w * 0.93f, h * 0.34f)
            lineTo(w * 0.87f, h * 0.74f)
            close()
        }
        drawPath(body, tint)
        drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.085f, h * 0.295f))
        drawCircle(tint, radius = w * 0.095f, center = Offset(w * 0.50f, h * 0.105f))
        drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.915f, h * 0.295f))
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.13f, h * 0.82f),
            size = Size(w * 0.74f, h * 0.14f),
            cornerRadius = CornerRadius(w * 0.07f, w * 0.07f),
        )
    }
}

@Composable
internal fun CtGroupDivider() {
    val colors = LocalAppleColors.current
    Box(
        Modifier
            .padding(horizontal = CtSpace.groupHorizontal)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(colors.divider),
    )
}

@Composable
internal fun CtIconAction(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    enabled: Boolean = true,
) {
    val colors = LocalAppleColors.current
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        GlassButtonSurface(
            shape = CircleShape,
            primary = false,
            onClick = onClick,
            modifier = Modifier.size(40.dp),
            enabled = enabled,
            pressedScale = 0.92f,
            elevation = 6.dp,
        ) {
            CtIcon(
                name = icon,
                contentDescription = contentDescription,
                tint = (tint ?: colors.textPrimary).copy(alpha = if (enabled) 1f else 0.38f),
                modifier = Modifier.size(21.dp),
            )
        }
    }
}
