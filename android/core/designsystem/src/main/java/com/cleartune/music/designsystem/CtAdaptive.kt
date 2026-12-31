package com.cleartune.music.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Shared layout defaults for adaptive windows. */
object CtDefaults {
    /** Widest comfortable reading/control column for single-column pages. */
    val maxContentWidth: Dp = 640.dp

    /** Width at which a second pane or wider grid may be considered. */
    val mediumWidth: Dp = 600.dp

    /** Width at which expanded (tablet/large foldable) layouts apply. */
    val expandedWidth: Dp = 840.dp
}

enum class CtWidthClass {
    Compact,
    Medium,
    Expanded,
    ;

    companion object {
        fun fromWidth(widthDp: Int): CtWidthClass = when {
            widthDp >= 840 -> Expanded
            widthDp >= 600 -> Medium
            else -> Compact
        }
    }
}

@Composable
fun ctWidthClass(): CtWidthClass =
    CtWidthClass.fromWidth(LocalConfiguration.current.screenWidthDp)
