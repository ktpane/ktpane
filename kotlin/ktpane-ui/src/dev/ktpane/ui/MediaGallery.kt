@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlinx.coroutines.launch

private val picturesIcon by lazy {
    ImageVector.Builder("Pictures", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
            moveTo(2f, 7f)
            lineTo(2f, 19f)
            curveTo(2f, 21f, 3f, 22f, 5f, 22f)
            lineTo(17f, 22f)
            moveTo(8f, 2f)
            lineTo(20f, 2f)
            curveTo(21.2f, 2f, 22f, 2.8f, 22f, 4f)
            lineTo(22f, 16f)
            curveTo(22f, 17.2f, 21.2f, 18f, 20f, 18f)
            lineTo(8f, 18f)
            curveTo(6.8f, 18f, 6f, 17.2f, 6f, 16f)
            lineTo(6f, 4f)
            curveTo(6f, 2.8f, 6.8f, 2f, 8f, 2f)
            close()
            moveTo(6f, 15f)
            lineTo(10f, 11f)
            lineTo(13f, 14f)
            lineTo(18f, 9f)
            lineTo(22f, 13f)
            moveTo(10f, 6f)
            lineTo(10.5f, 6f)
        }
    }.build()
}

/**
 * [visible] is owned by the caller. The hidden branch never composes [content],
 * including during transitions. [onReveal] is a request, not a persistent grant.
 */
@Composable
fun PaneDeferredContent(
    visible: Boolean,
    onReveal: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = picturesIcon,
    content: @Composable () -> Unit,
) {
    require(label.isNotBlank())
    if (visible) {
        Box(modifier) { content() }
        return
    }
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    Row(modifier.fillMaxWidth().heightIn(min = 38.dp)
        .background(colors.muted.copy(alpha = .05f), shape).border(1.dp, colors.line, shape)
        .controlFrame(source).clickable(source, null, role = Role.Button, onClick = onReveal)
        .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) PaneIcon(icon, size = 16.dp, tint = colors.muted)
        PaneText(label, color = colors.muted, maxLines = 1)
    }
}

/**
 * The viewport and [maxHeight] cap the image height. A strip reserves its
 * common height from metadata, then refines widths after decode. The navigation
 * row may reserve an additional 28 dp when the strip overflows or lacks sizes.
 * [allowedOrigins] grants the same HTTPS origins to inline images and viewer.
 * Supply [onOpen] to route a local index and its focus handle to a shared
 * viewer across groups. Otherwise [enableViewer] controls the built-in viewer.
 */
@Composable
fun PaneMediaGallery(
    items: List<PanePicture>,
    modifier: Modifier = Modifier,
    allowedOrigins: List<String> = emptyList(),
    enableViewer: Boolean = true,
    maxHeight: Dp = 350.dp,
    onOpen: ((index: Int, trigger: FocusRequester) -> Unit)? = null,
) {
    require(maxHeight.value.isFinite() && maxHeight > 0.dp)
    if (items.isEmpty()) return
    val origins = allowedOrigins.toList()
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val screenWidth = with(density) { window.width.toDp() }
    val screenHeight = with(density) { window.height.toDp() }
    val stripMax = maxHeight
    key(items.map { it.source }, origins, enableViewer, onOpen != null) {
        var opened by remember { mutableIntStateOf(-1) }
        var trigger by remember { mutableStateOf<FocusRequester?>(null) }
        val open = onOpen ?: if (!enableViewer) null else { index: Int, focus: FocusRequester ->
            trigger = focus
            opened = index
        }
        BoxWithConstraints(modifier.fillMaxWidth()) {
            val width = if (constraints.hasBoundedWidth) maxWidth else screenWidth
            if (width <= 0.dp || screenHeight <= 0.dp) return@BoxWithConstraints
            if (this.maxHeight < 1.dp) return@BoxWithConstraints
            if (items.size == 1) {
                val cap = minOf(stripMax, this.maxHeight, screenHeight * (if (screenWidth < 640.dp) .8f else .5f))
                GalleryPhoto(items.first(), 0, width, cap, false, origins, open)
            } else {
                // Size estimates are stable even while the items below the fold are loading.
                val widest = items.maxOf { if (it.hasRatio) it.ratio else 2f }.coerceIn(.5f, 3f)
                val heightLimit = minOf(stripMax, this.maxHeight, screenHeight * .5f)
                val height = minOf(heightLimit, maxOf(96.dp, width * .85f / widest))
                GalleryStrip(items, width, height, origins, open)
            }
        }
        if (opened in items.indices) PaneImageViewer(items, opened, { opened = it }, {
            opened = -1
        }, trigger, allowedOrigins = origins)
    }
}

@Composable
private fun GalleryStrip(
    items: List<PanePicture>,
    width: Dp,
    height: Dp,
    origins: List<String>,
    open: ((Int, FocusRequester) -> Unit)?,
) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = paneReduceMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val direction = CarouselMath.directionSign(false, rtl)
    val interactions = remember { MutableInteractionSource() }
    val hover by interactions.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var requested by remember { mutableIntStateOf(0) }
    val active by remember {
        derivedStateOf {
            val layout = state.layoutInfo
            val visible = layout.visibleItemsInfo
            // Compare reachable scroll positions. A short trailing picture can
            // never reach the leading edge, and several can share one target.
            val end = visible.lastOrNull()?.takeIf { it.index == layout.totalItemsCount - 1 }
                ?.let { (it.offset + it.size - layout.viewportEndOffset).coerceAtLeast(0) } ?: Int.MAX_VALUE
            var closest = visible.firstOrNull { it.index == requested } ?: visible.firstOrNull()
            var distance = closest?.let { abs(minOf(it.offset, end)) } ?: Int.MAX_VALUE
            for (item in visible) {
                val candidate = abs(minOf(item.offset, end))
                if (candidate < distance - 1) {
                    closest = item
                    distance = candidate
                }
            }
            closest?.index ?: 0
        }
    }
    fun select(index: Int) {
        if (index !in items.indices) return
        requested = index
        scope.launch {
            if (reduced) state.scrollToItem(index) else state.animateScrollToItem(index)
        }
    }
    fun step(delta: Int) {
        val visible = state.layoutInfo.visibleItemsInfo
        if (delta > 0 && state.canScrollForward) {
            select(visible.firstOrNull { it.offset > 1 }?.index ?: (state.firstVisibleItemIndex + 1))
        } else if (delta < 0 && state.canScrollBackward) {
            select(visible.lastOrNull { it.offset < -1 }?.index ?: (state.firstVisibleItemIndex - 1))
        }
    }
    val overflow = state.canScrollBackward || state.canScrollForward
    val drag = rememberDraggableState { state.dispatchRawDelta(-direction * it) }
    Column(Modifier.width(width).hoverable(interactions).onFocusChanged { focused = it.hasFocus }
        .onPreviewKeyEvent { event ->
            if (!event.isPaneKeyDown() || !overflow) return@onPreviewKeyEvent false
            val stepDelta = CarouselMath.keyStep(event.key, false, rtl)
            when {
                stepDelta != null -> step(stepDelta)
                event.key == Key.MoveHome -> select(0)
                event.key == Key.MoveEnd -> select(items.lastIndex)
                else -> return@onPreviewKeyEvent false
            }
            true
        }.focusGroup(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(height)) {
            LazyRow(Modifier.fillMaxSize().draggable(drag, Orientation.Horizontal, enabled = overflow,
                onDragStarted = { state.stopScroll() }), state = state,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items.size, key = { i -> i to items[i].source }) { i ->
                    GalleryPhoto(items[i], i, width, height, true, origins, open)
                }
            }
            val show = hover || focused
            val opacity = selectionProgress(show, PaneMotion.Hover)
            if (show && state.canScrollBackward) {
                GalleryArrow(PaneIcons.Back, "上一张图片",
                    Modifier.align(Alignment.CenterStart).padding(start = 12.dp), opacity) { step(-1) }
            }
            if (show && state.canScrollForward) {
                GalleryArrow(PaneIcons.Forward, "下一张图片",
                    Modifier.align(Alignment.CenterEnd).padding(end = 12.dp), opacity) { step(1) }
            }
        }
        if (overflow) {
            GalleryIndicators(items.size, active, ::select)
        } else if (items.any { !it.hasRatio }) {
            // A delayed natural width can make a previously short strip scrollable.
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun GalleryArrow(icon: ImageVector, label: String, modifier: Modifier, opacity: Float, step: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val hover by interactions.collectIsHoveredAsState()
    val focus by interactions.collectIsFocusedAsState()
    val ring = if (focus) Modifier.border(2.dp, LocalPaneColors.current.accent, CircleShape) else Modifier
    Box(modifier.size(36.dp).graphicsLayer { alpha = opacity }
        .clip(CircleShape).background(Color.Black.copy(alpha = if (hover) .85f else .65f)).then(ring)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(interactions, null, role = Role.Button, onClick = step),
        contentAlignment = Alignment.Center) {
        PaneIcon(icon, description = label, size = 16.dp, tint = Color.White)
    }
}

@Composable
private fun GalleryIndicators(count: Int, current: Int, select: (Int) -> Unit) {
    val colors = LocalPaneColors.current
    val window = CarouselMath.indicatorWindow(count, current, 9)
    val safeCurrent = if (count > 0) current.coerceIn(0, count - 1) else 0
    Row(Modifier.height(28.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in window) key(i) {
            val active = i == current
            val progress = selectionProgress(active)
            val source = remember { MutableInteractionSource() }
            Box(Modifier.size(16.dp, 24.dp).controlFrame(source)
                .semantics {
                    contentDescription = "转到第 ${i + 1} 张图片，共 $count 张"
                    selected = active
                }
                .clickable(source, null, role = Role.Button) { select(i) },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(6.dp + 2.dp * progress)
                    .background(lerp(colors.muted.copy(alpha = .4f), colors.ink, progress), CircleShape))
            }
        }
        if (!window.isEmpty() && count > window.last - window.first + 1) PaneText("${safeCurrent + 1} / $count", Modifier.padding(start = 8.dp),
            colors.muted, size = 12.sp, maxLines = 1)
    }
}

@Composable
private fun GalleryPhoto(
    picture: PanePicture,
    index: Int,
    available: Dp,
    heightLimit: Dp,
    strip: Boolean,
    origins: List<String>,
    open: ((Int, FocusRequester) -> Unit)?,
) {
    val colors = LocalPaneColors.current
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    var dimensions by remember(picture.source) { mutableStateOf(IntSize.Zero) }
    val ratio = when {
        picture.hasRatio -> picture.ratio
        dimensions.height > 0 -> dimensions.width.toFloat() / dimensions.height
        strip -> 1.2f
        else -> 1.6f
    }
    val natural = dimensions.width.dp
    val width = if (strip) {
        minOf(available * .85f, maxOf(44.dp, heightLimit * ratio))
    } else {
        val fitted = when {
            dimensions.width == 0 || natural >= available * .8f -> available
            else -> maxOf(480.dp, natural)
        }
        minOf(available, fitted, heightLimit * ratio)
    }.coerceAtLeast(1.dp)
    val height = if (strip) heightLimit else minOf((width / ratio).coerceAtLeast(1.dp), heightLimit)
    val shape = RoundedCornerShape(12.dp)
    val button = if (open == null) Modifier else Modifier.focusRequester(focus)
        .pointerHoverIcon(PointerIcon.Hand)
        .clickable(source, null, role = Role.Button, onClickLabel = "打开图片") { open(index, focus) }
    val label = picture.description.ifBlank { "图片 ${index + 1}" }
    val frame = Modifier.size(width, height).clip(shape)
        .border(if (focused) 2.dp else 1.dp, if (focused) colors.accent else colors.line, shape)
        .then(button)
    PaneAsyncImage(picture.source to origins, width / height,
        load = { loadPicture(picture.source, it.width, origins) }, modifier = frame,
        placeholder = {
            Box(Modifier.matchParentSize().background(colors.line.copy(alpha = .6f))
                .semantics { contentDescription = label })
        },
        failure = { _, retry ->
            Box(Modifier.matchParentSize().background(colors.canvas), contentAlignment = Alignment.Center) {
                PaneIconButton(PaneIcons.Refresh, "重新加载 · $label", onClick = retry)
            }
        }) { image ->
        if (image.naturalSize != dimensions) SideEffect { dimensions = image.naturalSize }
        Image(image.bitmap, label, Modifier.fillMaxSize(),
            contentScale = if (strip) ContentScale.Crop else ContentScale.Fit)
    }
}
