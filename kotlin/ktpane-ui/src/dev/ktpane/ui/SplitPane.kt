package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Keep unit conversions in the container. A tap enables keyboard resizing,
// while a completed drag restores the input that was active on pointer down.
@Composable
internal fun PaneDivider(
    modifier: Modifier,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unitsPerPixel: Float,
    onChange: (Float) -> Unit,
    vertical: Boolean = false,
    reverse: Boolean = false,
    keyStep: Float = 12f,
    onFinished: (Float) -> Unit = {},
    grip: @Composable (active: Float) -> Unit,
) {
    val focus = remember { FocusRequester() }
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val dragging by source.collectIsDraggedAsState()
    val active = selectionProgress(focused || hovered || dragging)
    val direction = if (reverse) -1 else 1
    var target by remember { mutableFloatStateOf(value) }
    val state = rememberDraggableState { delta ->
        target = (target + delta * unitsPerPixel * direction).coerceIn(range)
        onChange(target)
    }
    Box(modifier.semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo(value, range)
        setProgress { onChange(it.coerceIn(range)); true }
    }.focusRequester(focus).pointerInput(focus) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            if (waitForUpOrCancellation() != null) focus.requestFocus()
        }
    }.onKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
        val next = when (it.key) {
            if (vertical) Key.DirectionUp else Key.DirectionLeft -> value - keyStep * direction
            if (vertical) Key.DirectionDown else Key.DirectionRight -> value + keyStep * direction
            Key.MoveHome -> range.start
            Key.MoveEnd -> range.endInclusive
            else -> return@onKeyEvent false
        }
        onChange(next.coerceIn(range))
        true
    }.focusable(interactionSource = source).hoverable(source).pointerHoverIcon(PointerIcon.Hand)
        .draggable(state, if (vertical) Orientation.Vertical else Orientation.Horizontal,
            interactionSource = source, onDragStarted = { target = value }, onDragStopped = {
                restorePaneCaret()
                onFinished(target)
            }),
        contentAlignment = Alignment.Center) {
        val line = LocalPaneColors.current.line
        Spacer((if (vertical) Modifier.fillMaxWidth().height(1.dp)
            else Modifier.fillMaxHeight().width(1.dp)).background(line))
        grip(active)
    }
}

/** A controlled two-pane layout. Resizing the parent never overwrites the preferred split. */
@Composable
fun SplitPane(
    fraction: Float,
    onFractionChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    minPaneWidth: Dp = 220.dp,
    dividerColor: Color = Color(0xff94aaa4),
    onDragFinished: (Float) -> Unit = {},
    start: @Composable BoxScope.() -> Unit,
    end: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        require(constraints.hasBoundedWidth) { "SplitPane needs a bounded width" }
        val handle = minOf(28.dp, maxWidth)
        val space = paneBudget(maxWidth, handle, 0.dp)
        val pixels = with(LocalDensity.current) { space.toPx().coerceAtLeast(1f) }
        val min = (with(LocalDensity.current) { minPaneWidth.toPx() } / pixels).coerceIn(0f, .5f)
        val ratio = fraction.coerceIn(min, 1f - min)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(space * ratio).fillMaxHeight(), content = start)
            PaneDivider(Modifier.width(handle).fillMaxHeight(), "调整左右栏宽度", ratio,
                min..(1f - min), 1f / pixels, onFractionChange, keyStep = .05f,
                onFinished = onDragFinished) { active ->
                val handleColor = androidx.compose.ui.graphics.lerp(dividerColor, LocalPaneColors.current.accent, active)
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(2) {
                        Box(Modifier.size(2.dp, 28.dp + 12.dp * active).background(handleColor, RoundedCornerShape(1.dp)))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), content = end)
        }
    }
}
