package com.cleartune.music.apple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Shared list footer for paged content. The row keeps one 56dp footprint so
 * switching between loading / error / end never shifts the list. A fast page
 * that finishes within 280ms never flashes a spinner; once a spinner has
 * appeared it stays for at least 500ms.
 */
@Composable
internal fun CtLoadMoreFooter(
    loading: Boolean,
    error: String?,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    loadingText: String = "正在加载更多…",
    errorText: String? = error,
    errorRetryLabel: String = "重试",
    loadLabel: String? = null,
    endText: String? = null,
    idleAutoTrigger: Boolean = false,
) {
    val colors = LocalAppleColors.current
    var spinnerVisible by remember { mutableStateOf(false) }
    var shownAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(loading) {
        if (loading) {
            delay(280)
            if (loading) {
                spinnerVisible = true
                shownAt = System.currentTimeMillis()
            }
        } else if (spinnerVisible) {
            val elapsed = System.currentTimeMillis() - shownAt
            if (elapsed < 500L) delay(500L - elapsed)
            spinnerVisible = false
        }
    }
    if (idleAutoTrigger && hasMore && !loading && error == null) {
        LaunchedEffect(hasMore) { onLoadMore() }
    }
    if (!loading && error == null && !hasMore && endText == null) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            loading -> if (spinnerVisible) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ui.feice.mochi.basic.MochiActivityIndicator(
                        color = colors.accent,
                        size = 18.dp,
                        modifier = Modifier.size(18.dp),
                        )
                    Spacer(Modifier.width(9.dp))
                    CtText(
                        text = loadingText,
                        style = AppleType.caption.copy(fontSize = 13.sp),
                        color = colors.textSecondary,
                    )
                }
            }
            error != null -> {
                CtText(
                    text = errorText ?: error,
                    style = AppleType.caption.copy(fontSize = 13.sp),
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                RetryPill(onClick = onLoadMore, label = errorRetryLabel)
            }
            hasMore -> {
                if (loadLabel != null) {
                    GlassPillButton(
                        label = loadLabel,
                        onClick = onLoadMore,
                        primary = false,
                        height = 44.dp,
                        horizontalPadding = 20.dp,
                        textStyle = AppleType.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        elevation = 6.dp,
                    )
                }
            }
            endText != null -> {
                CtText(
                    text = endText,
                    style = AppleType.caption.copy(fontSize = 12.sp),
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
