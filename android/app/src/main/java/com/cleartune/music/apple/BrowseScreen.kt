package com.cleartune.music.apple

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import ui.feice.mochi.basic.MochiSkeleton
import ui.feice.mochi.effect.content.MochiBlurCrossfade
import ui.feice.mochi.effect.content.MochiBlurTransitions
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.shape.MochiRoundedRectangle

/*
 * 榜单（Mochi 大标题懒加载页）：
 *  - 大标题「榜单」随滚动收起，下拉刷新走 Mochi 原生 refresh（browseRefreshing 结束收起）
 *  - 榜单分类筛选 MochiSegmentedControl；分类切换用 MochiBlurCrossfade
 *  - 每张榜单仍为与主页一致的大卡（FeatureTile），封面/播放量只取真实上游
 *  - 加载态用 MochiSkeleton，失败/空态用 MochiEmptyState
 */

@Composable
fun BrowseScreen(state: AppleUiState, vm: AppleViewModel) {
    val glassInset = LocalGlassBottomInset.current
    val data = state.browse
    val listState = rememberLazyListState()
    LaunchedEffect(data?.charts) {
        AppleArtLoader.prefetch(data?.charts.orEmpty().take(10).map { it.coverUrl })
    }
    CtLargeTitlePageScaffold(
        title = "榜单",
        listState = listState,
        modifier = Modifier.fillMaxSize(),
        onRefresh = if (data != null && data.charts.isNotEmpty() && !state.browseLoading) {
            {
                vm.refreshBrowse()
                vm.state.first { !it.browseLoading && !it.browseRefreshing }
            }
        } else {
            null
        },
    ) {
        when {
            data != null && data.charts.isNotEmpty() -> item(key = "rank_content") {
                RankContent(
                    charts = data.charts,
                    onOpen = vm::openChart,
                    onPlay = vm::playChart,
                )
            }
            data == null && state.browseError != null -> item(key = "browse_error") {
                AppleErrorState(
                    state.browseError.orEmpty(),
                    onRetry = vm::refreshBrowse,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            data != null -> item(key = "browse_empty") {
                AppleErrorState(
                    state.browseError ?: "排行榜暂时没有返回内容，请稍后刷新。",
                    onRetry = vm::refreshBrowse,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
            else -> item(key = "browse_loading") {
                BrowseLoadingSkeleton()
            }
        }
        item(key = "browse_bottom_spacer") {
            Spacer(Modifier.height(30.dp + glassInset))
        }
    }
}

@Composable
private fun RankContent(
    charts: List<Chart>,
    onOpen: (Chart) -> Unit,
    onPlay: (Chart) -> Unit,
) {
    val sections = remember(charts) { RankBoardRules.sections(charts) }
    var selectedCategory by rememberSaveable(charts) {
        mutableIntStateOf(sections.firstOrNull()?.category ?: 0)
    }
    val activeCategory = sections.firstOrNull { it.category == selectedCategory }?.category
        ?: sections.firstOrNull()?.category
    Column(modifier = Modifier.fillMaxWidth()) {
        if (activeCategory != null) {
            SectionHeader(
                title = "酷狗榜单",
                subtitle = "共 ${charts.size} 张官方榜单",
                inset = 0.dp,
            )
            MochiSegmented(
                options = sections.map { it.category to it.title },
                selected = activeCategory,
                onSelect = { selectedCategory = it },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            MochiBlurCrossfade(
                targetState = activeCategory,
                modifier = Modifier.fillMaxWidth(),
                transition = MochiBlurTransitions.Replace,
                contentAlignment = Alignment.TopCenter,
            ) { category ->
                val section = sections.firstOrNull { it.category == category }
                val gridRows = remember(section) { section?.charts.orEmpty().chunked(2) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    gridRows.forEachIndexed { index, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(bottom = if (index == gridRows.lastIndex) 0.dp else 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            pair.forEach { chart ->
                                FeatureTile(
                                    title = chart.title,
                                    coverUrl = chart.coverUrl,
                                    artKey = "rank_chart_${chart.id}",
                                    badge = chart.playCount.takeIf { it > 0 }?.let(::formatCount),
                                    playContentDescription = "播放${chart.title}",
                                    modifier = Modifier.weight(1f),
                                    onClick = { onOpen(chart) },
                                    onPlay = { onPlay(chart) },
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowseLoadingSkeleton() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MochiSkeleton(
            loading = true,
            modifier = Modifier.fillMaxWidth().height(36.dp),
            shape = MochiRoundedRectangle(18.dp),
        ) {}
        repeat(3) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(2) {
                    MochiSkeleton(
                        loading = true,
                        modifier = Modifier.weight(1f).height(202.dp),
                        shape = MochiRoundedRectangle(28.dp),
                    ) {}
                }
            }
        }
    }
}
