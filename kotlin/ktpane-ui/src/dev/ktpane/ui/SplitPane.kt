package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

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
        val handle = 28.dp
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
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val step = when (event.key) {
                            Key.DirectionLeft -> -.05f
                            Key.DirectionRight -> .05f
                            else -> return@onKeyEvent false
                        }
                        onFractionChange((ratio + step).coerceIn(min, 1f - min))
                        true
                    }
                    .focusable()
                    .pointerHoverIcon(PointerIcon.Hand)
                    .draggable(
                        grip, Orientation.Horizontal,
                        onDragStarted = { dragRatio = ratio },
                        onDragStopped = { onDragFinished(dragRatio) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(2) {
                        Box(Modifier.size(2.dp, 28.dp).background(dividerColor, RoundedCornerShape(1.dp)))
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxHeight(), content = end)
        }
    }
}
