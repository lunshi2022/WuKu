package com.cleartune.music.apple

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ui.feice.mochi.effect.content.MochiMorphIcon
import ui.feice.mochi.effect.symbol.MochiSymbolEffect
import ui.feice.mochi.effect.symbol.mochiSymbolEffect
import ui.feice.mochi.icons.MochiIconStyle
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.icons.rememberMochiLucideIcon
import ui.feice.mochi.theme.LocalContentColor

/**
 * All 无酷 icons render through Mochi's own icon pack
 * (`io.github.feice11:mochi-icons`, Apache-2.0; Lucide 1.86.0 under ISC).
 * Stroke weight, optical sizing, theme tint and the icon draw-in that Mochi
 * components use all come from the library, so no Material icon font or
 * hand-built vector subset remains in the app.
 */
@Composable
internal fun CtIcon(
    name: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
    style: MochiIconStyle = MochiIconStyle.Outline,
) {
    MochiLucideIcon(
        name = name,
        modifier = modifier,
        style = style,
        tint = tint,
        size = size,
        contentDescription = contentDescription,
    )
}

/**
 * In-place morph between two Mochi vectors using the same magic-replace
 * effect as the icon demo's "换一个" ([MochiMorphIcon]): contour-paired spring
 * plus a mid-transition blur. Keep the call site stable when [name] or [style]
 * changes (same composition slot) so the morph has a previous shape to leave.
 * Callers own semantics and the click target.
 */
@Composable
internal fun CtMorphIcon(
    name: String,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    style: MochiIconStyle = MochiIconStyle.Outline,
) {
    val vector = rememberCtIcon(name = name, style = style)
    MochiMorphIcon(
        icon = vector,
        tint = tint,
        size = size,
        modifier = modifier,
    )
}

/**
 * Heart that morphs between Mochi's outline and filled "heart" vectors with
 * the magic-replace icon effect (contour-paired spring + mid-blur) and plays
 * Mochi's symbol bounce when it becomes filled. The caller keeps the click
 * target and semantics.
 */
@Composable
internal fun CtHeartIcon(
    filled: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val a11y = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    val vector = rememberMochiLucideIcon(
        name = "heart",
        style = if (filled) MochiIconStyle.Filled else MochiIconStyle.Outline,
    )
    Box(
        modifier = modifier
            .size(size)
            .then(a11y)
            .mochiSymbolEffect(MochiSymbolEffect.Bounce(), trigger = filled),
        contentAlignment = Alignment.Center,
    ) {
        if (vector != null) {
            MochiMorphIcon(
                icon = vector,
                tint = tint,
                size = size,
            )
        }
    }
}

private val EmptyIconVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "ct-empty",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).build()
}

/** Resolves one of Mochi's Lucide vectors for APIs that require an [ImageVector] (tab bar items, morph targets). */
@Composable
internal fun rememberCtIcon(name: String, style: MochiIconStyle = MochiIconStyle.Outline): ImageVector =
    rememberMochiLucideIcon(name = name, style = style) ?: EmptyIconVector
