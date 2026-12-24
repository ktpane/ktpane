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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

internal data class ControlInteraction(val hovered: Boolean, val focused: Boolean, val pressed: Boolean)

/** Only subscribe to press events for controls that actually draw a pressed state. */
@Composable
internal fun InteractionSource.controlInteraction(enabled: Boolean, trackPress: Boolean = true): ControlInteraction {
    val hover = collectIsHoveredAsState().value
    val focus = collectIsFocusedAsState().value
    val press = trackPress && collectIsPressedAsState().value
    return ControlInteraction(enabled && hover, enabled && focus, enabled && press)
}

/** Draw-only inner ring: never changes measurement, and stays inside clip(shape). */
internal fun Modifier.focusRing(
    focused: Boolean,
    color: Color,
    shape: Shape,
    width: Dp = 2.dp,
): Modifier {
    if (!focused || width <= 0.dp) return this
    return drawWithContent {
        drawContent()
        val stroke = width.toPx()
        val innerWidth = (size.width - stroke).coerceAtLeast(0f)
        val innerHeight = (size.height - stroke).coerceAtLeast(0f)
        if (innerWidth > 0f && innerHeight > 0f) {
            val outline = shape.createOutline(Size(innerWidth, innerHeight), layoutDirection, this)
            translate(stroke / 2f, stroke / 2f) {
                drawOutline(outline, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
internal fun Modifier.controlFrame(
    source: MutableInteractionSource,
    enabled: Boolean = true,
    selected: Boolean = false,
    shape: Shape = RoundedCornerShape(LocalPaneMetrics.current.radius),
    focusWidth: Dp = 2.dp,
): Modifier {
    val colors = LocalPaneColors.current
    val (hovered, focused) = source.controlInteraction(enabled, trackPress = false)
    val target = when {
        selected -> colors.tint
        hovered -> colors.accent.copy(alpha = .08f)
        else -> colors.accent.copy(alpha = 0f)
    }
    val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    return alpha(if (enabled) 1f else .45f)
        .clip(shape).background(fill)
        .focusRing(focused, colors.accent, shape, focusWidth)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
}

@Composable
fun PaneCheckbox(
    checked: Boolean,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) = PaneCheckbox(checked, label, modifier, enabled, remember { MutableInteractionSource() }, onCheckedChange)

@Composable
fun PaneCheckbox(
    checked: Boolean,
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    interactionSource: MutableInteractionSource,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalPaneColors.current
    Row(modifier.controlFrame(interactionSource, enabled)
        .toggleable(checked, interactionSource, null, enabled, Role.Checkbox, onCheckedChange)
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
) = PaneSwitch(checked, label, modifier, enabled, remember { MutableInteractionSource() }, onCheckedChange)

@Composable
fun PaneSwitch(
    checked: Boolean,
    label: String,
    modifier: Modifier,
    enabled: Boolean,
    interactionSource: MutableInteractionSource,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = LocalPaneColors.current
    Row(modifier.controlFrame(interactionSource, enabled)
        .toggleable(checked, interactionSource, null, enabled, Role.Switch, onCheckedChange)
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

enum class PaneTabActivation { Automatic, Manual }

/** Keep the standard marker and choose whether moving focus also selects a tab. */
@Composable
fun PaneTabs(
    labels: List<String>,
    selected: Int,
    activation: PaneTabActivation,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) = ChoiceRow(labels, selected, modifier, true, onSelect, activation)

/** Content supplies the visuals only. The row owns focus, tab semantics and activation. */
@Composable
fun PaneTabs(
    labels: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    activation: PaneTabActivation = PaneTabActivation.Automatic,
    content: @Composable (label: String, selected: Boolean) -> Unit,
    onSelect: (Int) -> Unit,
) = ChoiceRow(labels, selected, modifier, true, onSelect, activation, content)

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
    activation: PaneTabActivation = PaneTabActivation.Automatic,
    content: (@Composable (String, Boolean) -> Unit)? = null,
) {
    require(selected in labels.indices) { "Expected a selected item from the supplied labels" }
    val colors = LocalPaneColors.current
    val scope = rememberGroupFocusScope()
    val itemKeys = remember(labels) {
        if (labels.toSet().size == labels.size) labels.toList() else labels.mapIndexed { i, _ -> i }
    }
    val slots = remember { mutableStateMapOf<Any, Pair<Float, Int>>() }
    val marker = if (tabs && content == null) slots[itemKeys[selected]] else null
    val background = if (marker == null) Modifier else {
        val radius = LocalPaneMetrics.current.radius
        val reduce = paneReduceMotion()
        val x = if (reduce) marker.first else animateFloatAsState(marker.first, tween(PaneMotion.Selection)).value
        val width = if (reduce) marker.second.toFloat() else animateFloatAsState(marker.second.toFloat(), tween(PaneMotion.Selection)).value
        Modifier.drawBehind {
            drawRoundRect(colors.tint, Offset(x, 0f), Size(width, size.height), CornerRadius(radius.toPx()))
        }
    }
    LaunchedEffect(itemKeys) {
        slots.keys.filter { it !in itemKeys }.toList().forEach { slots.remove(it) }
    }
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup().then(background),
        horizontalArrangement = Arrangement.spacedBy(if (content == null) 4.dp else 0.dp)) {
        labels.forEachIndexed { index, label ->
            val itemKey = itemKeys[index]
            key(itemKey) {
                val active = selected == index
                val source = remember { MutableInteractionSource() }
                // Store coordinates relative to the scrolling row, so dragging the strip never moves
                // the marker independently of the tab it belongs to.
                val cell = if (!tabs || content != null) Modifier else Modifier.onPlaced {
                    slots[itemKey] = it.positionInParent().x to it.size.width
                }
                val focusMod = Modifier.groupItemFocus(scope, itemKey)
                    .moveInGroup(scope, itemKeys, itemKey, vertical = false,
                        onMove = if (activation == PaneTabActivation.Automatic) ({ next: Any ->
                            itemKeys.indexOf(next).takeIf { it >= 0 }?.let(onSelect)
                        }) else null)
                Row(cell.then(focusMod).controlFrame(source)
                    .selectable(active, source, null, role = if (tabs) Role.Tab else Role.RadioButton) {
                        onSelect(index)
                    }
                    .then(if (content != null) Modifier else Modifier.padding(
                        horizontal = if (tabs) 12.dp else 8.dp, vertical = LocalPaneMetrics.current.gap)),
                    verticalAlignment = Alignment.CenterVertically) cellContent@ {
                    if (content != null) {
                        content(label, active)
                        return@cellContent
                    }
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
}
