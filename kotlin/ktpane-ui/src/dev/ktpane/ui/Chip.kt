package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A filter, a removable value, or both. Selection and removal are sibling focus targets. */
@Composable
fun PaneChip(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    removeLabel: String = "移除 $label",
    leadingIcon: (@Composable () -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
) = PaneChip(label, selected, modifier, enabled, remember { MutableInteractionSource() },
    removeLabel, leadingIcon, onRemove, onSelectedChange)

@Composable
fun PaneChip(
    label: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource,
    removeLabel: String = "移除 $label",
    leadingIcon: (@Composable () -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    onSelectedChange: ((Boolean) -> Unit)? = null,
) {
    require(onRemove == null || removeLabel.isNotBlank())
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val height = (metrics.controlHeight - 4.dp).coerceAtLeast(28.dp)
    val body = interactionSource
    val (hovered, focused, pressed) = body.controlInteraction(enabled)
    val active = selectionProgress(selected)
    val hover = selectionProgress(enabled && hovered, PaneMotion.Hover)
    val press = selectionProgress(enabled && pressed, PaneMotion.Press)
    val ink = lerp(colors.ink, colors.accent, active)
    val fill = lerp(lerp(colors.surface, colors.tint, active), colors.accent, .06f * hover + .07f * press)
    val outline = lerp(colors.line, colors.accent, .38f * hover + .24f * active)
    Row(modifier.alpha(if (enabled) 1f else .45f).clip(CircleShape).background(fill)
        .border(1.dp, outline, CircleShape)
        .focusRing(focused, colors.accent, CircleShape, 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val toggle = if (onSelectedChange == null) Modifier else Modifier
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .toggleable(selected, body, null, enabled, Role.Checkbox, onSelectedChange)
        Row(Modifier.weight(1f, fill = false).then(toggle).heightIn(min = height)
            .padding(start = 10.dp, end = if (onRemove == null) 10.dp else 0.dp, top = 3.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (leadingIcon != null) {
                Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) { leadingIcon() }
            } else if (onSelectedChange != null) {
                // Keep the check's footprint stable so changing a filter cannot wrap its neighbours.
                CenteredGlyph(PaneIcons.Check, colors.onAccent.copy(alpha = active), 12.dp,
                    Modifier.size(16.dp).background(lerp(colors.line, colors.accent, active), CircleShape),
                    scale = .55f + .45f * active)
            }
            PaneText(label, color = ink, weight = FontWeight.Medium, maxLines = 1)
        }
        if (onRemove != null) {
            val focus = LocalFocusManager.current
            val remove = remember { MutableInteractionSource() }
            val (over, hasFocus, down) = remove.controlInteraction(enabled)
            val emphasis = selectionProgress(enabled && (over || hasFocus), PaneMotion.Hover)
            val push = selectionProgress(enabled && down, PaneMotion.Press)
            fun dismiss() {
                if (hasFocus && !focus.moveFocus(FocusDirection.Next)) focus.moveFocus(FocusDirection.Previous)
                onRemove()
            }
            Box(Modifier.size(width = height - 4.dp, height = height)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .semantics { contentDescription = removeLabel }
                .onPreviewKeyEvent {
                    if (enabled && it.isPaneKeyDown() && (it.key == Key.Delete || it.key == Key.Backspace)) {
                        dismiss()
                        true
                    } else false
                }
                .clickable(remove, null, enabled, role = Role.Button, onClick = ::dismiss),
                contentAlignment = Alignment.Center) {
                CenteredGlyph(PaneIcons.Close, lerp(colors.muted, ink, emphasis), 14.dp,
                    Modifier.matchParentSize().drawBehind {
                        val radius = minOf(size.minDimension / 2, 10.5.dp.toPx())
                        drawCircle(ink.copy(alpha = .11f * emphasis), radius, center)
                        if (hasFocus) drawCircle(colors.accent, radius, center, style = Stroke(1.dp.toPx()))
                    }, scale = 1f - .18f * push)
            }
        }
    }
}

/** Preserve calls passing the original callback as the fifth positional argument. */
@Composable
fun PaneChip(
    label: String, selected: Boolean, modifier: Modifier, enabled: Boolean, onSelectedChange: (Boolean) -> Unit,
) = PaneChip(label, selected, modifier, enabled, onRemove = null, onSelectedChange = onSelectedChange)
