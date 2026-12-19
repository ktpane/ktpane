package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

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
    val fill = when {
        selected -> colors.tint
        hovered && enabled -> colors.accent.copy(alpha = .08f)
        else -> Color.Transparent
    }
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
        Canvas(Modifier.size(18.dp).background(if (checked) colors.accent else colors.surface, shape)
            .border(1.dp, if (checked) colors.accent else colors.muted, shape)) {
            if (checked) {
                val joint = Offset(7.5.dp.toPx(), 12.dp.toPx())
                drawLine(colors.onAccent, Offset(4.5.dp.toPx(), 9.dp.toPx()), joint, 2.dp.toPx(), StrokeCap.Round)
                drawLine(colors.onAccent, joint, Offset(13.5.dp.toPx(), 6.dp.toPx()), 2.dp.toPx(), StrokeCap.Round)
            }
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
        Box(Modifier.size(36.dp, 20.dp)
            .background(if (checked) colors.accent else colors.muted, CircleShape)
            .padding(3.dp), contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(14.dp).background(if (checked) colors.onAccent else colors.surface, CircleShape))
        }
        PaneText(label, Modifier.padding(start = 9.dp))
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
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { index, label ->
            val active = selected == index
            val source = remember { MutableInteractionSource() }
            Row(Modifier.controlFrame(source, selected = active && tabs)
                .focusRequester(focus[index])
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val next = when (event.key) {
                        Key.DirectionLeft -> (index + labels.size - 1) % labels.size
                        Key.DirectionRight -> (index + 1) % labels.size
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
                if (!tabs) {
                    Box(Modifier.size(16.dp).border(1.dp, if (active) colors.accent else colors.muted, CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (active) Box(Modifier.size(9.dp).background(colors.accent, CircleShape))
                    }
                    Spacer(Modifier.width(7.dp))
                }
                PaneText(label, color = if (active) colors.accent else colors.muted,
                    weight = if (active) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}
