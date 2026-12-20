package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*

/** Reserve the main track first. Width preferences never change during a window resize. */
internal fun paneBudget(extent: Dp, handles: Dp, reserved: Dp): Dp {
    require(extent.value.isFinite() && handles >= 0.dp && reserved >= 0.dp)
    return (extent - handles - reserved).coerceAtLeast(0.dp)
}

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
            val space = paneBudget(maxWidth, handle * 2, 320.dp)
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
    PaneDivider(Modifier.width(handle).fillMaxHeight(), label, width.value, minWidth.value..maxWidth.value,
        1f / density.density, { change(it.dp) }, reverse = reverse,
        onFinished = { onResizeFinished() }) { active ->
        Box(Modifier.width(2.dp).height(28.dp + 10.dp * active).background(tint.copy(alpha = .45f + .55f * active)))
    }
}

/**
 * A controlled desktop layout. Keep navigation preferences and per-route state
 * with the caller. A hidden panel has no focus targets after the exit transition.
 * Only visibility changes animate, a dragged edge follows the pointer directly.
 */
@Composable
fun PaneWorkspace(
    modifier: Modifier = Modifier,
    navigationWidth: Dp,
    detailsWidth: Dp,
    navigation: @Composable BoxScope.() -> Unit,
    details: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    require(navigationWidth >= 0.dp && detailsWidth >= 0.dp && navigationWidth.value.isFinite() && detailsWidth.value.isFinite())
    BoxWithConstraints(modifier.fillMaxSize()) {
        require(constraints.hasBoundedWidth && constraints.hasBoundedHeight)
        // Keep the editor usable even if a saved preference exceeds the new
        // window. Never give focus to controls hidden behind a clipped panel.
        val available = paneBudget(maxWidth, 0.dp, minOf(240.dp, maxWidth * .75f))
        val nav = panelWidth(navigationWidth, available)
        val detail = panelWidth(detailsWidth, available - nav)
        Row(Modifier.fillMaxSize()) {
            if (nav > 0.dp) WorkspacePanel(nav, navigationWidth, available, true, navigation)
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds(), content = content)
            if (detail > 0.dp) WorkspacePanel(detail, detailsWidth, available - nav, false, details)
        }
    }
}

@Composable
private fun panelWidth(target: Dp, budget: Dp): Dp {
    var last by remember { mutableStateOf(target) }
    if (target > 0.dp) SideEffect { last = target }
    return ((if (target > 0.dp) target else last) *
        selectionProgress(target > 0.dp, PaneMotion.Expand)).coerceIn(0.dp, budget.coerceAtLeast(0.dp))
}

@Composable
private fun WorkspacePanel(width: Dp, target: Dp, limit: Dp, left: Boolean, content: @Composable BoxScope.() -> Unit) {
    var last by remember { mutableStateOf(target) }
    if (target > 0.dp) SideEffect { last = target }
    val preferred = if (target > 0.dp) target else last
    // Preserve target width during reveal, but constrain a permanently clamped
    // panel at rest. Sharing the progress prevents a second animation clock.
    val intrinsic = maxOf(width, preferred.coerceAtMost(limit))
    val edge = if (left) Alignment.CenterEnd else Alignment.CenterStart
    Box(Modifier.width(width).fillMaxHeight().clipToBounds(), contentAlignment = edge) {
        Box(Modifier.wrapContentWidth(align = if (left) Alignment.End else Alignment.Start, unbounded = true)
            .width(intrinsic).fillMaxHeight().alpha((width / intrinsic).coerceIn(0f, 1f)), content = content)
        Box(Modifier.fillMaxHeight().width(1.dp).background(LocalPaneColors.current.line))
    }
}
