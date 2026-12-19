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

// A tap activates keyboard resizing. A drag must leave focus with the editor.
@Composable
internal fun Modifier.focusDividerOnTap(): Modifier {
    val focus = remember { FocusRequester() }
    return focusRequester(focus).pointerInput(focus) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            if (waitForUpOrCancellation() != null) focus.requestFocus()
        }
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
        val interactions = remember { MutableInteractionSource() }
        val focused by interactions.collectIsFocusedAsState()
        val hovered by interactions.collectIsHoveredAsState()
        val dragging by interactions.collectIsDraggedAsState()
        val active = selectionProgress(focused || hovered || dragging)
        val handleColor = androidx.compose.ui.graphics.lerp(dividerColor, LocalPaneColors.current.accent, active)
        val space = (maxWidth - handle).coerceAtLeast(0.dp)
        val pixels = with(LocalDensity.current) { space.toPx().coerceAtLeast(1f) }
        val min = (with(LocalDensity.current) { minPaneWidth.toPx() } / pixels).coerceIn(0f, .5f)
        val ratio = fraction.coerceIn(min, 1f - min)
        var dragRatio by remember { mutableFloatStateOf(ratio) }
        val grip = rememberDraggableState { dx ->
            dragRatio = (dragRatio + dx / pixels).coerceIn(min, 1f - min)
            onFractionChange(dragRatio)
        }
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(space * ratio).fillMaxHeight(), content = start)
            Box(
                Modifier.width(handle).fillMaxHeight()
                    .semantics {
                        contentDescription = "调整左右栏宽度"
                        progressBarRangeInfo = ProgressBarRangeInfo(ratio, min..(1f - min))
                        setProgress {
                            onFractionChange(it.coerceIn(min, 1f - min))
                            true
                        }
                    }
                    .focusDividerOnTap()
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val step = when (event.key) {
                            Key.DirectionLeft -> -.05f
                            Key.DirectionRight -> .05f
                            Key.MoveHome -> -1f
                            Key.MoveEnd -> 1f
                            else -> return@onKeyEvent false
                        }
                        onFractionChange((ratio + step).coerceIn(min, 1f - min))
                        true
                    }
                    .focusable(interactionSource = interactions)
                    .hoverable(interactions)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .draggable(
                        grip, Orientation.Horizontal, interactionSource = interactions,
                        onDragStarted = { dragRatio = ratio },
                        onDragStopped = { onDragFinished(dragRatio) }
                    ),
                contentAlignment = Alignment.Center
            ) {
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
