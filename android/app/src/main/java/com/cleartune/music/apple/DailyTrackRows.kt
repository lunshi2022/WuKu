package com.cleartune.music.apple

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Daily recommendation's song section header. Its rows use the shared
 * [AppleSongRow] like every other track list, so artwork size, favourite
 * toggle and the "⋯" menu are identical across the app.
 */
@Composable
internal fun DailyTrackSectionHeader(count: Int) {
    val colors = LocalAppleColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CtText(
            text = "${count}首歌曲",
            style = AppleType.section.copy(fontSize = 19.sp, lineHeight = 24.sp),
            color = colors.textPrimary,
        )
    }
}
