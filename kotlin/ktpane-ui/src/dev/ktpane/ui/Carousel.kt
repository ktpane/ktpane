package dev.ktpane.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

/** Vertical pages use a bounded viewport even in scrolling documents. Zero disables auto-advance. */
@Immutable
data class PaneCarouselOptions(
    val pageSpacing: Dp = 8.dp,
    val pagePeek: Dp = 0.dp,
    val showIndicators: Boolean = true,
    val vertical: Boolean = false,
    val viewportHeight: Dp = 160.dp,
    val previousIcon: ImageVector = if (vertical) PaneIcons.Up else PaneIcons.Back,
    val nextIcon: ImageVector = if (vertical) PaneIcons.Down else PaneIcons.Forward,
    val autoPlayMillis: Long = 0L,
) {
    init {
        require(pageSpacing.value.isFinite() && pageSpacing >= 0.dp)
        require(pagePeek.value.isFinite() && pagePeek >= 0.dp)
        require(viewportHeight.value.isFinite() && viewportHeight > 0.dp)
        require(autoPlayMillis >= 0L)
    }
}

@Composable
fun PaneCarousel(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    loop: Boolean = false,
    previousLabel: String = "上一页",
    nextLabel: String = "下一页",
    content: @Composable BoxScope.(Int) -> Unit,
) = PaneCarousel(count, current, onSelect, PaneCarouselOptions(), modifier, loop, previousLabel, nextLabel, content)

// A new release must snap back even if the caller rejects it or the index did not change.
private class CarouselRequest(val page: Int)

/** A controlled pager. The content slot can be composed for both neighbours before a drag starts. */
@Composable
fun PaneCarousel(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    options: PaneCarouselOptions,
    modifier: Modifier = Modifier,
    loop: Boolean = false,
    previousLabel: String = "上一页",
    nextLabel: String = "下一页",
    content: @Composable BoxScope.(Int) -> Unit,
) {
    require(count > 0 && current in 0 until count)
    val cyclic = loop && count > 1
    val vertical = options.vertical
    val axis = if (vertical) Orientation.Vertical else Orientation.Horizontal
    val direction = if (vertical || LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val reduced = paneReduceMotion()
    val colors = LocalPaneColors.current
    val density = LocalDensity.current
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val dragging by interactions.collectIsDraggedAsState()
    val pageFocused by interactions.collectIsFocusedAsState()
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val emit by rememberUpdatedState(onSelect)
    // Extra pages keep the neighbour visible even at a wrap with side previews enabled.
    val padding = if (cyclic) 2 else 0
    val anchor = current + padding
    fun index(page: Int) = (page - padding).mod(count)
    key(count, cyclic, vertical) {
        val pager = rememberPagerState(initialPage = anchor) { count + padding * 2 }
        var request by remember { mutableStateOf<CarouselRequest?>(null) }
        fun select(page: Int) {
            val target = if (cyclic) page else page.coerceIn(0, count - 1)
            request = CarouselRequest(target)
            val next = index(target)
            if (next != current) emit(next)
        }
        LaunchedEffect(current, request, reduced) {
            val target = request?.page?.takeIf { index(it) == current } ?: anchor
            if (!reduced) pager.animateScrollToPage(target, animationSpec = tween(PaneMotion.Navigation))
            // The duplicate and its real page have identical neighbours. Rebase without motion.
            if (reduced || target != anchor) pager.scrollToPage(anchor)
            request = null
        }
        val pause = reduced || hovered || focused || dragging || count == 1
        LaunchedEffect(current, options.autoPlayMillis, pause) {
            if (!pause && options.autoPlayMillis > 0 && (cyclic || current < count - 1)) {
                delay(options.autoPlayMillis)
                select(anchor + 1)
            }
        }
        // Feed mouse and touch drags through one recognizer. Pager owns measurement, clipping and
        // animated settling. Keep a single drag within one page of the controlled position.
        val drag = rememberDraggableState { delta ->
            val stride = pager.layoutInfo.pageSize + pager.layoutInfo.pageSpacing
            val offset = (pager.currentPage - anchor + pager.currentPageOffsetFraction) * stride
            val next = (offset - direction * delta).coerceIn(-stride.toFloat(), stride.toFloat())
            pager.dispatchRawDelta(next - offset)
        }
        // Let embedded controls such as text fields handle their own arrows first.
        val previousKey = if (vertical) Key.DirectionUp else Key.DirectionLeft
        val nextKey = if (vertical) Key.DirectionDown else Key.DirectionRight
        val keys = Modifier.onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown || count == 1) return@onKeyEvent false
            when (event.key) {
                previousKey -> select(anchor - direction)
                nextKey -> select(anchor + direction)
                Key.MoveHome -> select(padding)
                Key.MoveEnd -> select(padding + count - 1)
                else -> return@onKeyEvent false
            }
            true
        }
        BoxWithConstraints(modifier.fillMaxWidth().hoverable(interactions)
            .onFocusChanged { focused = it.hasFocus }.focusGroup()) {
            val compact = maxWidth < 340.dp
            val size = if (compact) 32.dp else 36.dp
            val gap = if (compact) 6.dp else 12.dp
            val length = if (vertical) options.viewportHeight else maxWidth - (size + gap) * 2
            val peek = options.pagePeek.coerceAtMost((length / 4).coerceAtLeast(0.dp))
            val arrow = keys.size(size).clip(CircleShape).background(colors.surface).border(1.dp, colors.line, CircleShape)
            val ring = RoundedCornerShape(LocalPaneMetrics.current.radius)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    PaneIconButton(options.previousIcon, previousLabel, arrow, cyclic || current > 0) {
                        focus.requestFocus()
                        select(anchor - 1)
                    }
                    val track = Modifier.weight(1f).then(keys).focusRequester(focus)
                        .focusable(enabled = count > 1, interactionSource = interactions)
                        .then(if (pageFocused && !options.showIndicators) Modifier.border(2.dp, colors.accent, ring) else Modifier)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            stateDescription = "${current + 1} / $count"
                        }
                        .draggable(drag, axis, enabled = count > 1,
                            interactionSource = interactions,
                            onDragStarted = { pager.stopScroll() },
                            onDragStopped = { velocity ->
                                val travel = pager.currentPage - anchor + pager.currentPageOffsetFraction
                                val speed = -velocity * direction
                                val threshold = with(density) { 520.dp.toPx() }
                                val step = when {
                                    speed > threshold -> 1
                                    speed < -threshold -> -1
                                    travel >= .2f -> 1
                                    travel <= -.2f -> -1
                                    else -> 0
                                }
                                select(anchor + step)
                            })
                    val neighbours = if (count > 1) 1 else 0
                    val slide: @Composable PagerScope.(Int) -> Unit = { page ->
                        val bounds = if (vertical) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
                        val preview = if (page == anchor) bounds else bounds
                            .focusProperties { canFocus = false }.clearAndSetSemantics {}
                        Box(preview, contentAlignment = Alignment.Center) {
                            content(index(page))
                        }
                    }
                    if (vertical) {
                        VerticalPager(pager, track.height(options.viewportHeight),
                            contentPadding = PaddingValues(vertical = peek), pageSpacing = options.pageSpacing,
                            userScrollEnabled = false, beyondViewportPageCount = neighbours, pageContent = slide)
                    } else {
                        HorizontalPager(pager, track,
                            contentPadding = PaddingValues(horizontal = peek), pageSpacing = options.pageSpacing,
                            userScrollEnabled = false, beyondViewportPageCount = neighbours, pageContent = slide)
                    }
                    PaneIconButton(options.nextIcon, nextLabel, arrow, cyclic || current < count - 1) {
                        focus.requestFocus()
                        select(anchor + 1)
                    }
                }
                if (options.showIndicators && count > 1) {
                    val visible = minOf(count, if (compact) 5 else 7)
                    val first = (current - visible / 2).coerceIn(0, count - visible)
                    Row(keys.padding(top = 4.dp).selectableGroup()) {
                        for (i in first until first + visible) key(i) {
                            val source = remember { MutableInteractionSource() }
                            val active = i == current
                            val progress by animateFloatAsState(if (active) 1f else 0f, tween(if (reduced) 0 else PaneMotion.Selection))
                            Box(Modifier.size(26.dp).controlFrame(source)
                                .then(if (pageFocused && active) Modifier.border(1.dp, colors.accent, ring) else Modifier)
                                .semantics { contentDescription = "${i + 1} / $count" }
                                .selectable(active, source, null, role = Role.RadioButton) {
                                    focus.requestFocus()
                                    select(padding + i)
                                }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(7.dp + 11.dp * progress, 7.dp)
                                    .background(if (active) colors.accent else colors.muted.copy(alpha = .42f), CircleShape))
                            }
                        }
                    }
                }
            }
        }
    }
}
