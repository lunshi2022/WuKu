package com.cleartune.music.apple

import ui.feice.mochi.shape.MochiRoundedRectangle
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.cleartune.music.data.Song
import com.cleartune.music.designsystem.LocalCtBlurEnabled
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val COMMENT_SORTS = listOf(CommentSort.HOT to "热门", CommentSort.LATEST to "最新")

private data class CommentImageViewerState(val images: List<CommentImageUi>, val index: Int)

/**
 * The player's second, dense content layer. Read-only comments use a
 * cover-tinted dark opaque glass sheet (no live refraction inside the dense
 * list, no ghosting of player controls; flat neutral ink fallback when glass
 * is off): an 86% bottom panel on phones, a right-hand pane on wide screens.
 *
 * Layout follows the Samoyed/Sonify read-only contract: fixed header with real
 * total, real avatars with a letter fallback, four-line clamp, read-only
 * like/reply metadata, explicit append/error/empty/unavailable states, and a
 * separate floor-reply pane.
 */
@Composable
internal fun PlayerCommentsPanel(
    state: AppleUiState,
    vm: AppleViewModel,
    song: Song,
    onClose: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val surface = commentSheetSurface(colors, glassEnabled = LocalCtBlurEnabled.current)
    val wideLayout = LocalConfiguration.current.screenWidthDp >= 600
    LaunchedEffect(song.id) { vm.loadComments(song) }
    val comments = state.comments.takeIf { it.songId == song.id }
        ?: CommentsUi(songId = song.id, loading = true)
    val meta = state.commentMeta.takeIf { it.songId == song.id }
    val replies = state.commentReplies.takeIf { it.songId == song.id && it.parentId.isNotBlank() }
    val replyOpen = replies != null
    val parentComment = replies?.let { r -> comments.comments.firstOrNull { it.id == r.parentId } }
    // Each query (sort + filter) keeps its own scroll position; returning from replies restores it.
    val commentsListState = key(song.id, comments.sort, comments.filter) { rememberLazyListState() }
    var imageViewer by remember(song.id) { mutableStateOf<CommentImageViewerState?>(null) }
    val openImages: (List<CommentImageUi>, Int) -> Unit = { images, index ->
        if (images.isNotEmpty()) {
            imageViewer = CommentImageViewerState(images, index.coerceIn(0, images.lastIndex))
        }
    }
    BackHandler(enabled = replyOpen) { vm.closeCommentReplies() }

    val motionOn = LocalSystemAnimationScale.current > 0f
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val enterProgress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = if (motionOn) 220 else 0),
        label = "commentsPanelEnter",
    )
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissDistancePx = with(density) { COMMENT_DISMISS_DISTANCE_DP.dp.toPx() }
    val flingVelocityPx = with(density) { COMMENT_DISMISS_FLING_VELOCITY_DP.dp.toPx() }
    val flingMinTravelPx = with(density) { COMMENT_DISMISS_FLING_MIN_TRAVEL_DP.dp.toPx() }
    // Sheet pull state: dragOffsetPx is the live translation while the handle
    // or header is dragged; closing latches so X and a drag-flick cannot race.
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var closing by remember { mutableStateOf(false) }
    var settleJob by remember { mutableStateOf<Job?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(
                top = if (wideLayout) 10.dp else 0.dp,
                bottom = if (wideLayout) 10.dp else 0.dp,
                end = if (wideLayout) 12.dp else 0.dp,
            ),
        contentAlignment = if (wideLayout) Alignment.CenterEnd else Alignment.BottomCenter,
    ) {
        val wide = maxWidth >= 600.dp
        val shape = if (wide) MochiRoundedRectangle(28.dp) else com.kyant.capsule.ContinuousRoundedRectangle(28.dp, 28.dp, 0.dp, 0.dp, ui.feice.mochi.shape.MochiContinuity)
        val paneWidth = if (wide) minOf(maxWidth * 0.44f, 600.dp) else maxWidth
        val panelTravelPx = constraints.maxHeight.toFloat() + with(density) { 28.dp.toPx() }

        fun finishClose() {
            if (closing) return
            closing = true
            settleJob?.cancel()
            settleJob = null
            scope.launch {
                if (motionOn) {
                    animate(
                        initialValue = dragOffsetPx,
                        targetValue = panelTravelPx,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    ) { value, _ -> dragOffsetPx = value }
                }
                onClose()
            }
        }
        fun dragBy(deltaPx: Float) {
            if (closing) return
            settleJob?.cancel()
            settleJob = null
            dragOffsetPx = commentPanelDragOffset(dragOffsetPx, deltaPx)
        }
        fun settleDrag(velocityPxPerSec: Float) {
            if (closing) return
            if (shouldDismissCommentPanel(
                    distancePx = dragOffsetPx,
                    dismissDistancePx = dismissDistancePx,
                    releaseVelocityPxPerSec = velocityPxPerSec,
                    flingVelocityPxPerSec = flingVelocityPx,
                    flingMinTravelPx = flingMinTravelPx,
                )
            ) {
                finishClose()
                return
            }
            if (dragOffsetPx <= 0f) return
            if (!motionOn) {
                dragOffsetPx = 0f
                return
            }
            settleJob?.cancel()
            settleJob = scope.launch {
                animate(
                    initialValue = dragOffsetPx,
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 620f),
                ) { value, _ -> dragOffsetPx = value }
            }
        }
        val dragState = rememberDraggableState { delta -> dragBy(delta) }
        val dragModifier = Modifier.draggable(
            state = dragState,
            enabled = !wide && !closing,
            orientation = Orientation.Vertical,
            onDragStopped = { velocity -> settleDrag(velocity) },
        )
        val topTint = surface.top
        val bottomTint = surface.bottom
        val rimTop = surface.rimTop
        val rimEdge = surface.rimEdge
        val sheen = surface.sheen

        val title = if (replyOpen) "回复" else "评论"
        val count = if (replyOpen) {
            replyHeaderCount(
                parentReplyCount = parentComment?.replyCount,
                repliesLoaded = replies.loaded,
                repliesError = replies.error,
                repliesTotal = replies.totalCount,
            )
        } else {
            commentHeaderCount(
                totalCount = comments.totalCount,
                loaded = comments.loaded,
                error = comments.error,
                available = comments.available,
            )
        }
        val subtitle = if (replyOpen) {
            parentComment?.authorName?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { "回复 @$it" }
                ?: commentSongSubtitle(song.title, song.artist)
        } else {
            commentSongSubtitle(song.title, song.artist)
        }

        Box(
            modifier = Modifier
                .width(paneWidth)
                .then(if (wide) Modifier.fillMaxHeight() else Modifier.fillMaxHeight(0.86f))
                .graphicsLayer {
                    translationY = (1f - enterProgress) * 26.dp.toPx() + dragOffsetPx
                    alpha = 0.55f + 0.45f * enterProgress
                }
                .clip(shape)
                .background(Brush.verticalGradient(0f to topTint, 0.30f to surface.page, 1f to bottomTint))
                .border(0.8.dp, Brush.verticalGradient(listOf(rimTop, rimEdge, rimEdge)), shape),
        ) {
            // Static glass sheen pooling under the top rim: layered surface depth
            // without sampling the live player backdrop inside its capture tree.
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(0f to sheen, 0.26f to Color.Transparent, 1f to Color.Transparent),
                ),
            )
            Column(Modifier.fillMaxSize()) {
                if (!wide) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .then(dragModifier)
                            .clearAndSetSemantics { },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = 38.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(colors.textTertiary.copy(alpha = if (dragOffsetPx > 0f) 0.62f else 0.42f)),
                        )
                    }
                }
                CommentHeader(
                    title = title,
                    count = count,
                    subtitle = subtitle,
                    onBack = if (replyOpen) vm::closeCommentReplies else null,
                    onClose = { finishClose() },
                    dragModifier = if (wide) Modifier else dragModifier,
                )
                if (!replyOpen && comments.available) {
                    val hotWordActive = comments.filter is CommentFilter.HotWord
                    if (!hotWordActive) {
                        MochiSegmented(
                            options = COMMENT_SORTS,
                            selected = comments.sort,
                            onSelect = { sort -> if (sort != comments.sort) vm.selectCommentSort(sort) },
                            compact = true,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    if (meta != null && (meta.classifies.isNotEmpty() || meta.hotWords.isNotEmpty())) {
                        CommentFilterRow(
                            meta = meta,
                            selected = comments.filter,
                            onSelect = vm::selectCommentFilter,
                        )
                        Spacer(Modifier.height(8.dp))
                    } else if (hotWordActive) {
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(0.6.dp).background(
                        Brush.horizontalGradient(
                            0f to Color.Transparent,
                            0.10f to colors.divider,
                            0.90f to colors.divider,
                            1f to Color.Transparent,
                        ),
                    ),
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        replyOpen -> CommentRepliesBody(
                            replies = replies,
                            parent = parentComment,
                            vm = vm,
                            onOpenImages = openImages,
                        )
                        !comments.available -> CommentUnavailable(comments.unavailableReason)
                        comments.loading || (!comments.loaded && comments.error == null) -> CommentLoadingSkeleton()
                        !comments.loaded && comments.error != null -> CommentError(comments.error.orEmpty(), vm::retryComments)
                        comments.loaded && comments.comments.isEmpty() -> CommentEmpty(commentEmptyMessage(comments.filter))
                        else -> CommentList(
                            comments = comments,
                            vm = vm,
                            listState = commentsListState,
                            onOpenImages = openImages,
                        )
                    }
                }
            }
        }
    }
    imageViewer?.let { viewer ->
        CommentImageViewerDialog(viewer, onDismiss = { imageViewer = null })
    }
}

@Composable
private fun CommentHeader(
    title: String,
    count: Int?,
    subtitle: String,
    onBack: (() -> Unit)?,
    onClose: () -> Unit,
    dragModifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val badge = commentCountBadge(count)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 8.dp else 20.dp, end = 8.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            CommentHeaderAction(
                icon = "arrow-left",
                contentDescription = "返回评论列表",
                onClick = onBack,
            )
        }
        Column(Modifier.weight(1f).then(dragModifier)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CtText(
                    text = title,
                    style = AppleType.title.copy(fontSize = 23.sp, lineHeight = 29.sp),
                    color = colors.textPrimary,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    CountBadge(badge)
                }
            }
            Spacer(Modifier.height(2.dp))
            CtText(
                text = subtitle,
                style = AppleType.caption.copy(fontSize = 13.sp),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CommentHeaderAction(
            icon = "x",
            contentDescription = "关闭评论",
            onClick = onClose,
        )
    }
}

@Composable
private fun CountBadge(text: String) {
    val colors = LocalAppleColors.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.accent.copy(alpha = if (colors.dark) 0.20f else 0.11f))
            .border(
                0.7.dp,
                colors.accent.copy(alpha = if (colors.dark) 0.34f else 0.22f),
                CircleShape,
            )
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        CtText(
            text = text,
            style = AppleType.caption.copy(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = colors.accent,
            maxLines = 1,
        )
    }
}

@Composable
private fun CommentHeaderAction(
    icon: String,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val colors = LocalAppleColors.current
    val buttonColors = ui.feice.mochi.basic.MochiButtonDefaults.colors(ui.feice.mochi.basic.MochiButtonStyle.Text).copy(
        container = Color.Transparent,
        content = colors.textSecondary,
        pressedContainer = colors.textPrimary.copy(alpha = 0.08f),
        glow = colors.textPrimary.copy(alpha = 0.12f),
    )
    ui.feice.mochi.basic.MochiIconButton(
        onClick = onClick,
        modifier = Modifier.semantics { this.contentDescription = contentDescription },
        style = ui.feice.mochi.basic.MochiButtonStyle.Text,
        colors = buttonColors,
        size = 44.dp,
    ) {
        CtIcon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
    }
}

/**
 * Dense-surface capsule action (expand/collapse, reply thread, retry, load
 * more). Static tint + hairline instead of live glass sampling, so a long
 * comment list never nests refraction inside the warm modal surface.
 */
@Composable
private fun CommentCapsuleAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = true,
    icon: String? = null,
    morphIcon: Boolean = false,
    onClickLabel: String? = null,
) {
    val colors = LocalAppleColors.current
    val style = if (accent) ui.feice.mochi.basic.MochiButtonStyle.Tonal else ui.feice.mochi.basic.MochiButtonStyle.Text
    val base = ui.feice.mochi.basic.MochiButtonDefaults.colors(style)
    val tint = if (accent) colors.accent else colors.textSecondary
    val tinted = base.copy(
        container = if (accent) {
            colors.accent.copy(alpha = if (colors.dark) 0.18f else 0.12f)
        } else {
            colors.textPrimary.copy(alpha = 0.06f)
        },
        content = tint,
        pressedContainer = if (accent) {
            colors.accent.copy(alpha = 0.26f)
        } else {
            colors.textPrimary.copy(alpha = 0.12f)
        },
    )
    ui.feice.mochi.basic.MochiButton(
        onClick = onClick,
        modifier = modifier.height(40.dp),
        style = style,
        colors = tinted,
        cornerRadius = 100.dp,
        contentPadding = PaddingValues(horizontal = 12.dp),
        minHeight = 30.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                if (morphIcon) {
                    CtMorphIcon(name = icon, tint = tinted.content, size = 13.dp)
                } else {
                    CtIcon(icon, contentDescription = null, tint = tinted.content, modifier = Modifier.size(13.dp))
                }
                Spacer(Modifier.width(4.dp))
            }
            CtText(
                text = label,
                style = AppleType.caption.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
                color = tinted.content,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CommentList(
    comments: CommentsUi,
    vm: AppleViewModel,
    listState: LazyListState,
    onOpenImages: (List<CommentImageUi>, Int) -> Unit,
) {
    CommentLoadMoreEffect(
        listState = listState,
        itemCount = comments.comments.size,
        prefetchDistance = 3,
        endReached = comments.endReached,
        loadingMore = comments.loadingMore,
        appendError = comments.appendError,
        onLoadMore = vm::loadMoreComments,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
    ) {
        items(comments.comments, key = { it.id }) { comment ->
            CommentRow(
                comment = comment,
                onOpenImages = onOpenImages,
                onReplies = if (comment.replyCount > 0) {
                    { vm.openCommentReplies(comment) }
                } else null,
            )
            CommentRowDivider()
        }
        item(key = "comments-footer-${comments.songId}") {
            CtLoadMoreFooter(
                loading = comments.loadingMore,
                error = comments.appendError,
                hasMore = !comments.endReached,
                onLoadMore = vm::loadMoreComments,
                loadingText = "正在加载更多评论…",
                errorRetryLabel = "重试加载更多",
                loadLabel = if (!comments.endReached) "加载更多" else null,
                endText = if (comments.endReached && comments.comments.isNotEmpty()) "已经到底了" else null,
            )
        }
    }
}

@Composable
private fun CommentRepliesBody(
    replies: CommentRepliesUi,
    parent: SongCommentUi?,
    vm: AppleViewModel,
    onOpenImages: (List<CommentImageUi>, Int) -> Unit,
) {
    val errorText = replies.error
    Column(Modifier.fillMaxSize()) {
        if (parent != null) ReplyParentCard(parent, onOpenImages)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                replies.loading || (!replies.loaded && errorText == null) -> CommentLoading("正在加载回复…")
                !replies.loaded && errorText != null -> CommentError(errorText, vm::retryCommentReplies, "回复加载失败")
                replies.loaded && replies.replies.isEmpty() -> CommentEmpty("这条评论暂时没有可显示的回复。")
                else -> ReplyList(
                    replies = replies,
                    vm = vm,
                    onOpenImages = onOpenImages,
                )
            }
        }
    }
}

@Composable
private fun ReplyParentCard(
    parent: SongCommentUi,
    onOpenImages: (List<CommentImageUi>, Int) -> Unit,
) {
    val colors = LocalAppleColors.current
    val shape = MochiRoundedRectangle(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 20.dp, top = 10.dp, bottom = 6.dp),
    ) {
        CtText(
            text = "原评论",
            style = AppleType.micro.copy(fontSize = 11.sp, letterSpacing = 0.6.sp),
            color = colors.textTertiary,
            modifier = Modifier.padding(start = 4.dp),
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.accent.copy(alpha = if (colors.dark) 0.12f else 0.07f))
                .border(0.8.dp, colors.accent.copy(alpha = if (colors.dark) 0.24f else 0.16f), shape)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                CommentAvatar(parent, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    CommentAuthorLine(parent, nameSize = 13.sp)
                    Spacer(Modifier.height(3.dp))
                    CtText(
                        text = parent.content,
                        style = AppleType.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = colors.textPrimary,
                        maxLines = COMMENT_COLLAPSED_MAX_LINES,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (parent.images.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        CommentImageGrid(parent.images, onOpenImages)
                    }
                    val likeLabel = commentLikeLabel(parent.likeCount)
                    if (likeLabel != null) {
                        Spacer(Modifier.height(4.dp))
                        CtText(
                            text = likeLabel,
                            style = AppleType.caption.copy(fontSize = 12.sp),
                            color = colors.textTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReplyList(
    replies: CommentRepliesUi,
    vm: AppleViewModel,
    onOpenImages: (List<CommentImageUi>, Int) -> Unit,
) {
    val listState = rememberLazyListState()
    CommentLoadMoreEffect(
        listState = listState,
        itemCount = replies.replies.size,
        prefetchDistance = 2,
        endReached = replies.endReached,
        loadingMore = replies.loadingMore,
        appendError = replies.appendError,
        onLoadMore = vm::loadMoreCommentReplies,
    )
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 2.dp, bottom = 20.dp),
    ) {
        items(replies.replies, key = { it.id }) { reply ->
            CommentRow(
                comment = reply,
                onOpenImages = onOpenImages,
                showReplyCount = false,
            )
            CommentRowDivider()
        }
        item(key = "replies-footer-${replies.parentId}") {
            CtLoadMoreFooter(
                loading = replies.loadingMore,
                error = replies.appendError,
                hasMore = !replies.endReached,
                onLoadMore = vm::loadMoreCommentReplies,
                loadingText = "正在加载更多回复…",
                errorRetryLabel = "重试加载更多",
                loadLabel = if (!replies.endReached) "加载更多" else null,
                endText = if (replies.endReached && replies.replies.isNotEmpty()) "已经到底了" else null,
            )
        }
    }
}

@Composable
private fun CommentLoadMoreEffect(
    listState: LazyListState,
    itemCount: Int,
    prefetchDistance: Int,
    endReached: Boolean,
    loadingMore: Boolean,
    appendError: String?,
    onLoadMore: () -> Unit,
) {
    val lastIndex = itemCount - 1
    LaunchedEffect(listState, itemCount, endReached, loadingMore, appendError) {
        if (lastIndex < 0 || endReached || loadingMore || appendError != null) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .distinctUntilChanged()
            .collect { visibleLast ->
                if (visibleLast >= lastIndex - prefetchDistance) {
                    onLoadMore()
                }
            }
    }
}

@Composable
private fun CommentRow(
    comment: SongCommentUi,
    onOpenImages: (List<CommentImageUi>, Int) -> Unit,
    onReplies: (() -> Unit)? = null,
    showReplyCount: Boolean = true,
) {
    val colors = LocalAppleColors.current
    var expanded by remember(comment.id) { mutableStateOf(false) }
    var overflowed by remember(comment.id) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        CommentAvatar(comment)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            CommentAuthorLine(comment)
            val replyTarget = commentReplyTarget(comment.replyToName)
            if (replyTarget != null) {
                Spacer(Modifier.height(3.dp))
                CtText(
                    text = replyTarget,
                    style = AppleType.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(4.dp))
            CtText(
                text = comment.content,
                style = AppleType.body.copy(fontSize = 15.sp, lineHeight = 23.sp),
                color = colors.textPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else COMMENT_COLLAPSED_MAX_LINES,
                overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) overflowed = it.hasVisualOverflow },
            )
            if (overflowed || expanded) {
                Spacer(Modifier.height(4.dp))
                CommentCapsuleAction(
                    label = if (expanded) "收起" else "展开",
                    onClick = { expanded = !expanded },
                    accent = false,
                    icon = if (expanded) "chevron-up" else "chevron-down",
                    morphIcon = true,
                    onClickLabel = if (expanded) "收起评论" else "展开评论",
                )
            }
            if (comment.images.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                CommentImageGrid(comment.images, onOpenImages)
            }
            if (comment.replyPreviews.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                CommentReplyPreviewBlock(
                    parentAuthorName = comment.authorName,
                    previews = comment.replyPreviews,
                    replyCount = comment.replyCount,
                    onOpenReplies = if (showReplyCount) onReplies else null,
                )
            }
            val likeLabel = commentLikeLabel(comment.likeCount)
            val replyLabel = if (showReplyCount && onReplies != null && comment.replyPreviews.isEmpty()) {
                commentReplyActionLabel(comment.replyCount)
            } else {
                null
            }
            if (likeLabel != null || replyLabel != null) {
                Spacer(Modifier.height(4.dp))
                val hasCapsule = replyLabel != null
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (hasCapsule) 40.dp else 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (likeLabel != null) {
                        Row(
                            modifier = Modifier.padding(start = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CtIcon(
                                "thumbs-up",
                                contentDescription = null,
                                tint = colors.textTertiary,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            CtText(
                                text = likeLabel,
                                style = AppleType.caption.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
                                color = colors.textTertiary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (replyLabel != null && onReplies != null) {
                        CommentCapsuleAction(
                            label = replyLabel,
                            onClick = onReplies,
                            accent = true,
                            icon = "message-circle",
                            onClickLabel = "查看回复",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentAuthorLine(comment: SongCommentUi, nameSize: TextUnit = 14.sp) {
    val colors = LocalAppleColors.current
    val medal = comment.medal?.trim()?.takeIf { it.isNotEmpty() }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CtText(
                text = comment.authorName,
                style = AppleType.caption.copy(fontSize = nameSize, fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val metaText = commentMetaLine(comment.timeText, comment.location)
            if (metaText.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                CtText(
                    text = metaText,
                    style = AppleType.caption.copy(fontSize = 12.sp),
                    color = colors.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 132.dp),
                )
            }
        }
        if (comment.vip || medal != null) {
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (comment.vip) {
                    CommentBadge(
                        text = "VIP",
                        tint = colors.gold,
                    )
                }
                if (medal != null) {
                    CommentBadge(
                        text = medal,
                        tint = colors.textSecondary,
                        modifier = Modifier.widthIn(max = 148.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentBadge(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val shape = MochiRoundedRectangle(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tint.copy(alpha = if (colors.dark) 0.14f else 0.10f))
            .border(0.5.dp, tint.copy(alpha = if (colors.dark) 0.32f else 0.22f), shape)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        CtText(
            text = text,
            style = AppleType.micro.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CommentFilterRow(
    meta: CommentMetaUi,
    selected: CommentFilter,
    onSelect: (CommentFilter) -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "comment-filter-all") {
            CommentFilterChip(
                label = "全部",
                selected = selected == CommentFilter.All,
                onClick = { if (selected != CommentFilter.All) onSelect(CommentFilter.All) },
            )
        }
        items(meta.classifies, key = { "comment-filter-classify-${it.id}" }) { item ->
            val filter = CommentFilter.Classify(item.id, item.label)
            CommentFilterChip(
                label = commentChipLabel(item.label, item.count),
                selected = selected == filter,
                onClick = { if (selected != filter) onSelect(filter) },
            )
        }
        items(meta.hotWords, key = { "comment-filter-hotword-${it.content}" }) { item ->
            val filter = CommentFilter.HotWord(item.content)
            CommentFilterChip(
                label = commentHotWordChipLabel(item.content, item.count),
                selected = selected == filter,
                onClick = { if (selected != filter) onSelect(filter) },
                hotWord = true,
            )
        }
    }
}

@Composable
private fun CommentFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    hotWord: Boolean = false,
) {
    val colors = LocalAppleColors.current
    val style = if (selected) {
        ui.feice.mochi.basic.MochiButtonStyle.Tonal
    } else {
        ui.feice.mochi.basic.MochiButtonStyle.Text
    }
    val base = ui.feice.mochi.basic.MochiButtonDefaults.colors(style)
    val container = when {
        selected -> colors.accent.copy(alpha = if (colors.dark) 0.24f else 0.14f)
        hotWord -> colors.textPrimary.copy(alpha = if (colors.dark) 0.09f else 0.06f)
        else -> colors.textPrimary.copy(alpha = if (colors.dark) 0.06f else 0.04f)
    }
    val content = if (selected) colors.accent else colors.textSecondary
    val tinted = base.copy(
        container = container,
        content = content,
        pressedContainer = colors.accent.copy(alpha = if (colors.dark) 0.30f else 0.18f),
    )
    ui.feice.mochi.basic.MochiButton(
        onClick = onClick,
        modifier = Modifier.height(34.dp),
        style = style,
        colors = tinted,
        cornerRadius = 100.dp,
        contentPadding = PaddingValues(horizontal = 12.dp),
        minHeight = 28.dp,
    ) {
        CtText(
            text = label,
            style = AppleType.caption.copy(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun CommentImageGrid(
    images: List<CommentImageUi>,
    onOpen: (List<CommentImageUi>, Int) -> Unit,
) {
    if (images.isEmpty()) return
    val columns = commentImageColumns(images.size)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        images.chunked(columns).forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEachIndexed { columnIndex, image ->
                    val index = rowIndex * columns + columnIndex
                    CommentImageThumb(
                        image = image,
                        single = columns == 1,
                        contentDescription = "查看评论图片 ${index + 1} / ${images.size}",
                        modifier = if (columns == 1) Modifier else Modifier.weight(1f),
                        onClick = { onOpen(images, index) },
                    )
                }
                repeat(columns - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CommentImageThumb(
    image: CommentImageUi,
    single: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAppleColors.current
    val motionOn = LocalSystemAnimationScale.current > 0f
    val context = LocalContext.current
    val shape = MochiRoundedRectangle(12.dp)
    val request = remember(image.url, motionOn) {
        val builder = ImageRequest.Builder(context.applicationContext).data(image.url)
        if (motionOn) builder.crossfade(140) else builder.crossfade(false)
        builder.build()
    }
    val sizeModifier = if (single) {
        Modifier
            .width(210.dp)
            .aspectRatio(commentImageAspectRatio(image.width, image.height))
    } else {
        Modifier.aspectRatio(1f)
    }
    Box(
        modifier = modifier
            .then(sizeModifier)
            .clip(shape)
            .background(colors.textPrimary.copy(alpha = if (colors.dark) 0.08f else 0.05f))
            .border(0.5.dp, colors.divider, shape)
            .clickable(onClickLabel = "查看大图", onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().clip(shape),
        )
    }
}

@Composable
private fun CommentReplyPreviewBlock(
    parentAuthorName: String,
    previews: List<CommentReplyPreviewUi>,
    replyCount: Int,
    onOpenReplies: (() -> Unit)?,
) {
    val colors = LocalAppleColors.current
    val shape = MochiRoundedRectangle(12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.textPrimary.copy(alpha = if (colors.dark) 0.06f else 0.04f))
            .border(0.5.dp, colors.divider.copy(alpha = 0.75f), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        previews.forEach { preview ->
            CtText(
                text = commentReplyPreviewLine(parentAuthorName, preview),
                style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (replyCount > 0 && onOpenReplies != null) {
            Row(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clip(MochiRoundedRectangle(8.dp))
                    .clickable(onClickLabel = "查看全部回复", onClick = onOpenReplies)
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CtText(
                    text = "共 ${formatCommentCount(replyCount)} 条回复",
                    style = AppleType.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                    maxLines = 1,
                )
                Spacer(Modifier.width(2.dp))
                CtIcon("chevron-right", contentDescription = null, tint = colors.accent, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun CommentImageViewerDialog(
    viewer: CommentImageViewerState,
    onDismiss: () -> Unit,
) {
    val images = viewer.images
    if (images.isEmpty()) return
    val startIndex = viewer.index.coerceIn(0, images.lastIndex)
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { images.size })
    val motionOn = LocalSystemAnimationScale.current > 0f
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF050608))
                .systemBarsPadding(),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { images[it].url },
            ) { page ->
                val url = images[page].url
                val request = remember(url, motionOn) {
                    val builder = ImageRequest.Builder(context.applicationContext).data(url)
                    if (motionOn) builder.crossfade(140) else builder.crossfade(false)
                    builder.build()
                }
                Box(
                    modifier = Modifier.fillMaxSize().padding(top = 56.dp, bottom = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = "评论图片 ${page + 1} / ${images.size}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(start = 20.dp, end = 12.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CtText(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    style = AppleType.caption.copy(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White.copy(alpha = 0.86f),
                    modifier = Modifier.weight(1f),
                )
                val buttonColors = ui.feice.mochi.basic.MochiButtonDefaults
                    .colors(ui.feice.mochi.basic.MochiButtonStyle.Text)
                    .copy(
                        container = Color.White.copy(alpha = 0.10f),
                        content = Color.White,
                        pressedContainer = Color.White.copy(alpha = 0.18f),
                        glow = Color.White.copy(alpha = 0.16f),
                    )
                ui.feice.mochi.basic.MochiIconButton(
                    onClick = onDismiss,
                    modifier = Modifier.semantics { contentDescription = "关闭图片" },
                    style = ui.feice.mochi.basic.MochiButtonStyle.Text,
                    colors = buttonColors,
                    size = 44.dp,
                ) {
                    CtIcon("x", contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun CommentAvatar(comment: SongCommentUi, size: Dp = 38.dp) {
    val colors = LocalAppleColors.current
    val avatarUrl = comment.avatarUrl?.trim().orEmpty()
    val hasRemote = avatarUrl.startsWith("https://") || avatarUrl.startsWith("http://")
    val motionOn = LocalSystemAnimationScale.current > 0f
    val context = LocalContext.current
    val request = remember(avatarUrl, motionOn) {
        if (!hasRemote) {
            null
        } else {
            val builder = ImageRequest.Builder(context.applicationContext).data(avatarUrl)
            if (motionOn) builder.crossfade(140) else builder.crossfade(false)
            builder.build()
        }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.accent.copy(alpha = if (colors.dark) 0.30f else 0.18f),
                        colors.accent.copy(alpha = if (colors.dark) 0.16f else 0.08f),
                    ),
                ),
            )
            .border(0.6.dp, colors.accent.copy(alpha = if (colors.dark) 0.32f else 0.20f), CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        // Letter fallback stays underneath the real avatar: a missing or
        // failed image still leaves a readable, warm initial.
        CtText(
            text = commentInitial(comment.authorName),
            style = AppleType.caption.copy(fontSize = (size.value * 0.40f).sp, fontWeight = FontWeight.Bold),
            color = colors.accent,
        )
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().clip(CircleShape),
            )
        }
    }
}

@Composable
private fun CommentRowDivider() {
    val colors = LocalAppleColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 68.dp, end = 18.dp)
            .height(0.5.dp)
            .background(colors.divider),
    )
}

@Composable
private fun CommentLoadingSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clearAndSetSemantics { contentDescription = "正在加载评论…" },
    ) {
        repeat(5) {
            CommentSkeletonRow()
            CommentRowDivider()
        }
    }
}

@Composable
private fun CommentSkeletonRow() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        ui.feice.mochi.basic.MochiSkeleton(
            loading = true,
            modifier = Modifier.size(38.dp),
            shape = CircleShape,
        ) {}
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ui.feice.mochi.basic.MochiSkeleton(
                    loading = true,
                    modifier = Modifier.width(84.dp).height(13.dp),
                    shape = MochiRoundedRectangle(6.dp),
                ) {}
                Spacer(Modifier.weight(1f))
                ui.feice.mochi.basic.MochiSkeleton(
                    loading = true,
                    modifier = Modifier.width(52.dp).height(11.dp),
                    shape = MochiRoundedRectangle(5.dp),
                ) {}
            }
            Spacer(Modifier.height(9.dp))
            ui.feice.mochi.basic.MochiSkeleton(
                loading = true,
                modifier = Modifier.fillMaxWidth().height(14.dp),
                shape = MochiRoundedRectangle(6.dp),
            ) {}
            Spacer(Modifier.height(6.dp))
            ui.feice.mochi.basic.MochiSkeleton(
                loading = true,
                modifier = Modifier.fillMaxWidth(0.72f).height(14.dp),
                shape = MochiRoundedRectangle(6.dp),
            ) {}
            Spacer(Modifier.height(11.dp))
            ui.feice.mochi.basic.MochiSkeleton(
                loading = true,
                modifier = Modifier.width(46.dp).height(11.dp),
                shape = MochiRoundedRectangle(5.dp),
            ) {}
        }
    }
}

@Composable
private fun CommentLoading(text: String = "正在加载评论…") {
    val colors = LocalAppleColors.current
    Column(
        modifier = Modifier.fillMaxSize().padding(vertical = 54.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ui.feice.mochi.basic.MochiActivityIndicator(color = colors.accent, size = 26.dp, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(13.dp))
        CtText(text, style = AppleType.caption.copy(fontSize = 14.sp), color = colors.textSecondary)
    }
}

@Composable
private fun CommentUnavailable(reason: String?) = CommentMessageState(
    icon = "message-circle",
    title = "评论暂不可用",
    message = reason ?: "这首歌暂时没有评论。",
)

@Composable
private fun CommentEmpty(message: String = "这首歌还没有评论内容。") = CommentMessageState(
    icon = "message-circle",
    title = "暂无评论",
    message = message,
)

@Composable
private fun CommentError(message: String, onRetry: () -> Unit, title: String = "评论加载失败") {
    val colors = LocalAppleColors.current
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CommentStateArt("circle-alert")
        Spacer(Modifier.height(14.dp))
        CtText(title, style = AppleType.cardTitle.copy(fontSize = 18.sp), color = colors.textPrimary)
        Spacer(Modifier.height(6.dp))
        CtText(message, style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = colors.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        CommentCapsuleAction(label = "重试", onClick = onRetry, onClickLabel = "重试")
    }
}

@Composable
private fun CommentMessageState(
    icon: String,
    title: String,
    message: String,
) {
    val colors = LocalAppleColors.current
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CommentStateArt(icon)
        Spacer(Modifier.height(14.dp))
        CtText(title, style = AppleType.cardTitle.copy(fontSize = 18.sp), color = colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        CtText(message, style = AppleType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = colors.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CommentStateArt(icon: String) {
    val colors = LocalAppleColors.current
    Box(
        modifier = Modifier.size(58.dp).clip(CircleShape).background(colors.accent.copy(alpha = if (colors.dark) 0.16f else 0.09f)),
        contentAlignment = Alignment.Center,
    ) {
        CtIcon(icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(27.dp))
    }
}
