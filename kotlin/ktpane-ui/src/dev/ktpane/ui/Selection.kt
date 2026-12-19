package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection

@Composable
internal fun Modifier.controlFrame(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    selected: Boolean = false,
): Modifier {
    val colors = LocalPaneColors.current
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    val target = when {
        selected -> colors.tint
        hovered && enabled -> colors.accent.copy(alpha = .08f)
        else -> colors.accent.copy(alpha = 0f)
    }
    val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    return alpha(if (enabled) 1f else .45f)
        .clip(shape).background(fill)
        .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
}

@Composable
fun PaneCheckbox(
    checked: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    Row(modifier.controlFrame(source, enabled)
        .toggleable(checked, source, null, enabled, Role.Checkbox, onCheckedChange)
        .padding(LocalPaneMetrics.current.gap), verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(5.dp)
        val progress = selectionProgress(checked)
        Canvas(Modifier.size(18.dp).background(lerp(colors.surface, colors.accent, progress), shape)
            .border(1.dp, lerp(colors.muted, colors.accent, progress), shape)) {
            if (progress <= 0f) return@Canvas
            val unit = size.minDimension / 18f
            val start = center + Offset(-4.5f, 0f) * unit
            val joint = center + Offset(-1.5f, 3f) * unit
            val end = center + Offset(4.5f, -3f) * unit
            val stroke = progress * 3
            drawLine(colors.onAccent, start, start + (joint - start) * stroke.coerceAtMost(1f), 2.dp.toPx(), StrokeCap.Round)
            if (stroke > 1f) drawLine(colors.onAccent, joint, joint + (end - joint) * ((stroke - 1f) / 2f),
                2.dp.toPx(), StrokeCap.Round)
        }
        PaneText(label, Modifier.padding(start = 9.dp))
    }
}

@Composable
fun PaneSwitch(
    checked: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    Row(modifier.controlFrame(source, enabled)
        .toggleable(checked, source, null, enabled, Role.Switch, onCheckedChange)
        .padding(LocalPaneMetrics.current.gap), verticalAlignment = Alignment.CenterVertically) {
        val progress = selectionProgress(checked)
        Canvas(Modifier.size(36.dp, 20.dp)) {
            val track = size.height / 2f
            val travel = (size.width - size.height).coerceAtLeast(0f)
            val fraction = if (layoutDirection == LayoutDirection.Rtl) 1f - progress else progress
            drawRoundRect(lerp(colors.muted, colors.accent, progress), cornerRadius = CornerRadius(track))
            drawCircle(lerp(colors.surface, colors.onAccent, progress), track * .7f,
                Offset(center.x + travel * (fraction - .5f), center.y))
        }
        PaneText(label, Modifier.padding(start = 9.dp))
    }
}

/** One draw origin for the ring and the thumb, including odd pixel sizes during a tween. */
@Composable
internal fun RadioIndicator(progress: Float) {
    val colors = LocalPaneColors.current
    Canvas(Modifier.size(16.dp)) {
        val radius = size.minDimension / 2f
        val stroke = 1.dp.toPx().coerceAtLeast(1f)
        drawCircle(lerp(colors.muted, colors.accent, progress), (radius - stroke / 2).coerceAtLeast(0f),
            center, style = Stroke(stroke))
        if (progress > 0f) drawCircle(colors.accent, radius * .5625f * progress, center)
    }
}

/** Scrolls horizontally on narrow screens. Arrow keys change both focus and selection. */
@Composable
fun PaneTabs(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) = ChoiceRow(labels, selected, modifier, tabs = true, onSelect)

@Composable
fun PaneRadioGroup(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) = ChoiceRow(labels, selected, modifier, tabs = false, onSelect)

@Composable
private fun ChoiceRow(
    labels: List<String>,
    selected: Int,
    modifier: Modifier,
    tabs: Boolean,
    onSelect: (Int) -> Unit,
) {
    require(selected in labels.indices) { "Expected a selected item from the supplied labels" }
    val colors = LocalPaneColors.current
    val focus = remember(labels.size) { List(labels.size) { FocusRequester() } }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slots = remember(labels.size) { mutableStateMapOf<Int, Pair<Float, Int>>() }
    val marker = if (tabs) slots[selected] else null
    val background = if (marker == null) Modifier else {
        val radius = LocalPaneMetrics.current.radius
        val reduce = paneReduceMotion()
        val x = if (reduce) marker.first else animateFloatAsState(marker.first, tween(PaneMotion.Selection)).value
        val width = if (reduce) marker.second.toFloat() else animateFloatAsState(marker.second.toFloat(), tween(PaneMotion.Selection)).value
        Modifier.drawBehind {
            drawRoundRect(colors.tint, Offset(x, 0f), Size(width, size.height), CornerRadius(radius.toPx()))
        }
    }
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup().then(background),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            val source = remember { MutableInteractionSource() }
            // Store coordinates relative to the scrolling row, so dragging the strip never moves
            // the marker independently of the tab it belongs to.
            val cell = if (!tabs) Modifier else Modifier.onPlaced {
                slots[index] = it.positionInParent().x to it.size.width
            }
            Row(cell.controlFrame(source)
                .focusRequester(focus[index])
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val next = when (event.key) {
                        Key.DirectionLeft -> (index + labels.size + if (rtl) 1 else -1) % labels.size
                        Key.DirectionRight -> (index + labels.size + if (rtl) -1 else 1) % labels.size
                        Key.MoveHome -> 0
                        Key.MoveEnd -> labels.lastIndex
                        else -> return@onPreviewKeyEvent false
                    }
                    focus[next].requestFocus()
                    onSelect(next)
                    true
                }
                .selectable(active, source, null, role = if (tabs) Role.Tab else Role.RadioButton) {
                    onSelect(index)
                }
                .padding(horizontal = if (tabs) 12.dp else 8.dp, vertical = LocalPaneMetrics.current.gap),
                verticalAlignment = Alignment.CenterVertically) {
                val progress = selectionProgress(active)
                val color = lerp(colors.muted, colors.accent, progress)
                if (!tabs) {
                    RadioIndicator(progress)
                    Spacer(Modifier.width(7.dp))
                }
                PaneText(label, color = color,
                    weight = if (active) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}
