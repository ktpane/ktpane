package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*

enum class PaneSize { Compact, Medium, Expanded }

/** Breakpoints use the space this component received, even inside a resizable pane. */
@Composable
fun AdaptivePane(
    modifier: Modifier = Modifier,
    mediumAt: Dp = 600.dp,
    expandedAt: Dp = 960.dp,
    content: @Composable BoxScope.(PaneSize) -> Unit,
) {
    require(mediumAt >= 0.dp && expandedAt > mediumAt)
    BoxWithConstraints(modifier) {
        require(constraints.hasBoundedWidth) { "AdaptivePane needs a bounded width" }
        content(when {
            maxWidth >= expandedAt -> PaneSize.Expanded
            maxWidth >= mediumAt -> PaneSize.Medium
            else -> PaneSize.Compact
        })
    }
}

@Stable
class PaneWidths(navigation: Dp, details: Dp) {
    var navigation by mutableStateOf(navigation)
    var details by mutableStateOf(details)
}

@Composable
fun rememberPaneWidths(navigation: Dp = 220.dp, details: Dp = 240.dp): PaneWidths =
    remember { PaneWidths(navigation, details) }

/**
 * Three-column desktop layout. At medium width the navigation becomes a rail.
 * At compact width the side panels collapse, leaving the same content composition
 * mounted throughout. Clamping at a smaller window width preserves both preferences.
 */
@Composable
fun PaneScaffold(
    modifier: Modifier = Modifier,
    widths: PaneWidths = rememberPaneWidths(),
    onResizeFinished: () -> Unit = {},
    navigation: @Composable BoxScope.() -> Unit,
    rail: @Composable BoxScope.() -> Unit,
    details: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    AdaptivePane(modifier, mediumAt = 680.dp, expandedAt = 920.dp) { size ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val navMin = 168.dp
            val detailMin = 196.dp
            val handle = 16.dp
            val full = size == PaneSize.Expanded
            val space = maxWidth - handle * 2 - 320.dp
            val nav = if (full) widths.navigation.coerceIn(navMin, space - detailMin) else 56.dp
            val inspector = if (size != PaneSize.Compact) widths.details.coerceIn(detailMin, space - nav) else 0.dp
            val tint = LocalPaneColors.current.muted
            Row(Modifier.fillMaxSize()) {
                if (size != PaneSize.Compact) {
                    Box(Modifier.width(nav).fillMaxHeight(), content = if (full) navigation else rail)
                    if (full) {
                        ResizeHandle("调整导航栏宽度", nav, navMin, space - inspector, handle, tint,
                            onResizeFinished = onResizeFinished) { widths.navigation = it }
                    } else {
                        Spacer(Modifier.width(handle))
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), content = content)
                if (size != PaneSize.Compact) {
                    ResizeHandle("调整详情栏宽度", inspector, detailMin, space - nav, handle, tint,
                        reverse = true, onResizeFinished = onResizeFinished) { widths.details = it }
                    Box(Modifier.width(inspector).fillMaxHeight(), content = details)
                }
            }
        }
    }
}

@Composable
private fun ResizeHandle(
    label: String, width: Dp, minWidth: Dp, maxWidth: Dp, handle: Dp, tint: Color,
    reverse: Boolean = false,
    onResizeFinished: () -> Unit, change: (Dp) -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    var dragWidth by remember { mutableStateOf(width) }
    val direction = if (reverse) -1 else 1
    val drag = rememberDraggableState { dx ->
        dragWidth = (dragWidth + with(density) { dx.toDp() } * direction).coerceIn(minWidth, maxWidth)
        change(dragWidth)
    }
    val source = remember { MutableInteractionSource() }
    val dragging by source.collectIsDraggedAsState()
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val active = selectionProgress(dragging || focused || hovered)
    Box(Modifier.width(handle).fillMaxHeight().focusDividerOnTap().hoverable(source)
        .semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(width.value, minWidth.value..maxWidth.value)
            setProgress { value -> change(value.dp.coerceIn(minWidth, maxWidth)); true }
        }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val step = when (event.key) {
                Key.DirectionLeft -> -12
                Key.DirectionRight -> 12
                else -> return@onKeyEvent false
            }
            change((width + (step * direction).dp).coerceIn(minWidth, maxWidth))
            true
        }
        .focusable(interactionSource = source)
        .pointerHoverIcon(PointerIcon.Hand)
        .draggable(drag, Orientation.Horizontal, interactionSource = source,
            onDragStarted = { dragWidth = width },
            onDragStopped = { onResizeFinished() }),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.width(2.dp).height(28.dp + 10.dp * active).background(tint.copy(alpha = .45f + .55f * active)))
    }
}
