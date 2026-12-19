package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog

/**
 * A modal side panel. Keep the call mounted while [open] changes to allow an
 * interrupted transition. Set [scrollBody] for long forms. Lists and editors
 * that own their scroll state receive a finite viewport by default.
 */
@Composable
fun PaneDrawer(
    title: String,
    open: Boolean,
    onDismissRequest: () -> Unit,
    end: Boolean = false,
    width: Dp = 304.dp,
    returnFocus: FocusRequester? = null,
    closeLabel: String = "关闭",
    description: String = "",
    icon: ImageVector? = null,
    scrollBody: Boolean = false,
    footer: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(width > 0.dp && width.value.isFinite())
    val progress = overlayProgress(open, returnFocus) ?: return
    val close = remember { FocusRequester() }
    val dismiss = { if (open) onDismissRequest() }
    Dialog(dismiss, properties = panelDialogProperties()) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val inset = metrics.inset.coerceIn(12.dp, 18.dp)
        val trailingRight = LocalLayoutDirection.current == LayoutDirection.Ltr
        val sign = if (end == trailingRight) 1f else -1f
        val corner = metrics.radius + 6.dp
        val shape = if (end) RoundedCornerShape(topStart = corner, bottomStart = corner)
            else RoundedCornerShape(topEnd = corner, bottomEnd = corner)
        BoxWithConstraints(Modifier.fillMaxSize().overlayInput(open)
            .drawBehind { drawRect(Color.Black.copy(alpha = .36f * progress.value)) }
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                    dismiss()
                    true
                } else false
            }) {
            val panelWidth = minOf(width, maxWidth - minOf(24.dp, maxWidth * .1f))
            Row(Modifier.fillMaxSize()) {
                val outside = Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics {}
                    .focusProperties { canFocus = false }.clickable(onClick = dismiss)
                if (end) Spacer(outside)
                Column(Modifier.width(panelWidth).fillMaxHeight()
                    .graphicsLayer { translationX = sign * (size.width + 16.dp.toPx()) * (1f - progress.value) }
                    .shadow(12.dp, shape).background(colors.surface).border(1.dp, colors.line, shape)
                    .semantics { paneTitle = title }) {
                    Box(Modifier.padding(start = inset, end = inset / 2, top = 12.dp, bottom = 12.dp)) {
                        PanelHeading(title, closeLabel, close, dismiss, description, icon)
                    }
                    PaneSeparator()
                    val scroll = if (scrollBody) Modifier.verticalScroll(rememberScrollState()) else Modifier
                    Column(Modifier.weight(1f).fillMaxWidth().then(scroll).padding(inset),
                        verticalArrangement = Arrangement.spacedBy(metrics.gap), content = content)
                    if (footer != null) {
                        PaneSeparator()
                        Row(Modifier.fillMaxWidth().background(colors.canvas)
                            .padding(horizontal = inset, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(metrics.gap, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically, content = footer)
                    }
                }
                if (!end) Spacer(outside)
            }
        }
        LaunchedEffect(open) { if (open) close.requestFocus() }
    }
}

/** Keep the original positional content argument when no header or footer is supplied. */
@Composable
fun PaneDrawer(
    title: String, open: Boolean, onDismissRequest: () -> Unit, end: Boolean, width: Dp,
    returnFocus: FocusRequester?, closeLabel: String, content: @Composable ColumnScope.() -> Unit,
) = PaneDrawer(title, open, onDismissRequest, end, width, returnFocus, closeLabel,
    description = "", content = content)

/** In compact mode the caller owns the back action and item selection. */
@Composable
fun PaneMasterDetail(
    showDetail: Boolean,
    modifier: Modifier = Modifier,
    breakpoint: Dp = 640.dp,
    listWidth: Dp = 256.dp,
    list: @Composable BoxScope.() -> Unit,
    detail: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        require(constraints.hasBoundedWidth)
        val wide = maxWidth >= breakpoint
        val side = minOf(maxWidth * .5f, listWidth)
        Row(Modifier.fillMaxSize()) {
            if (wide || !showDetail) {
                Box(if (wide) Modifier.width(side).fillMaxHeight() else Modifier.fillMaxSize(), content = list)
            }
            if (wide) Spacer(Modifier.width(1.dp).fillMaxHeight().background(LocalPaneColors.current.line))
            if (wide || showDetail) Box(Modifier.weight(1f).fillMaxHeight(), content = detail)
        }
    }
}

/** The outside fractions are preferences. Narrow containers only clamp the rendered sizes. */
@Composable
fun PaneMultiSplit(
    first: Float,
    last: Float,
    onResize: (Float, Float) -> Unit,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    minSize: Dp = 96.dp,
    start: @Composable BoxScope.() -> Unit,
    center: @Composable BoxScope.() -> Unit,
    end: @Composable BoxScope.() -> Unit,
) {
    require(first.isFinite() && last.isFinite() && minSize >= 0.dp)
    BoxWithConstraints(modifier) {
        require(constraints.hasBoundedHeight && constraints.hasBoundedWidth)
        val hasStart = first > 0f
        val hasEnd = last > 0f
        val count = 1 + (if (hasStart) 1 else 0) + (if (hasEnd) 1 else 0)
        val total = if (vertical) maxHeight else maxWidth
        val grip = minOf(16.dp, total / (2 * count))
        val usable = (total - grip * (count - 1)).coerceAtLeast(0.dp)
        val limit = minOf(minSize, usable / count)
        val reserved = if (hasEnd) limit else 0.dp
        val a = if (!hasStart) 0.dp else (usable * first.coerceAtMost(1f))
            .coerceIn(limit, maxOf(limit, usable - limit - reserved))
        val b = if (!hasEnd) 0.dp else (usable * last.coerceAtMost(1f))
            .coerceIn(limit, maxOf(limit, usable - limit - a))
        val middle = (usable - a - b).coerceAtLeast(0.dp)
        val denominator = usable.value.coerceAtLeast(1f)
        @Composable
        fun panels() {
            fun slice(size: Dp) = if (vertical) Modifier.fillMaxWidth().height(size)
                else Modifier.fillMaxHeight().width(size)
            if (hasStart) {
                Box(slice(a), content = start)
                SplitGrip("调整首栏", vertical, slice(grip), a, limit, a + middle - limit) {
                    onResize(it.value / denominator, b.value / denominator)
                }
            }
            Box(slice(middle), content = center)
            if (hasEnd) {
                SplitGrip("调整末栏", vertical, slice(grip), b, limit, b + middle - limit, true) {
                    onResize(a.value / denominator, it.value / denominator)
                }
                Box(slice(b), content = end)
            }
        }
        if (vertical) Column(Modifier.fillMaxSize()) { panels() }
        else Row(Modifier.fillMaxSize()) { panels() }
    }
}

@Composable
private fun SplitGrip(
    label: String, vertical: Boolean, modifier: Modifier, value: Dp, low: Dp, upper: Dp,
    reverse: Boolean = false, update: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val high = maxOf(low, upper)
    val sign = if (reverse) -1 else 1
    var target by remember { mutableStateOf(value) }
    var focus by remember { mutableStateOf(false) }
    val state = rememberDraggableState { delta ->
        target = (target + with(density) { delta.toDp() } * sign).coerceIn(low, high)
        update(target)
    }
    val colors = LocalPaneColors.current
    Box(modifier.focusDividerOnTap().semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo(value.value, low.value..high.value)
        setProgress { update(it.dp.coerceIn(low, high)); true }
    }.onFocusChanged { focus = it.isFocused }.onKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
        val step = when (it.key) {
            if (vertical) Key.DirectionUp else Key.DirectionLeft -> -12
            if (vertical) Key.DirectionDown else Key.DirectionRight -> 12
            else -> return@onKeyEvent false
        }
        update((value + (step * sign).dp).coerceIn(low, high))
        true
    }.focusable().pointerHoverIcon(PointerIcon.Hand)
        .draggable(state, if (vertical) Orientation.Vertical else Orientation.Horizontal,
            onDragStarted = { target = value }, onDragStopped = { restorePaneCaret() }),
        contentAlignment = Alignment.Center) {
        val mark = if (vertical) Modifier.size(38.dp, 3.dp) else Modifier.size(3.dp, 38.dp)
        Spacer(mark.background(if (focus) colors.accent else colors.muted))
    }
}
