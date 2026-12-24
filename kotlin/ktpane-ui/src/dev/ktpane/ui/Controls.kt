package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
fun PaneText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalPaneColors.current.ink,
    size: TextUnit = LocalPaneMetrics.current.body,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text, modifier, style = LocalTextStyle.current.copy(
            color = color, fontSize = size, fontWeight = weight, lineHeight = size * 1.45f
        ),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun PaneCard(
    modifier: Modifier = Modifier,
    padding: Dp = LocalPaneMetrics.current.inset,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPaneColors.current
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius + 4.dp)
    Column(modifier.clip(shape).background(colors.surface)
        .border(1.dp, colors.line, shape).padding(padding), content = content)
}

enum class PaneButtonStyle { Primary, Secondary, Quiet, Danger }

@Composable
fun PaneButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: PaneButtonStyle = PaneButtonStyle.Primary,
    onClick: () -> Unit,
) = PaneButton(text, modifier, enabled, style, remember { MutableInteractionSource() }, onClick)

@Composable
fun PaneButton(
    text: String,
    modifier: Modifier,
    enabled: Boolean,
    style: PaneButtonStyle,
    interactionSource: MutableInteractionSource,
    onClick: () -> Unit,
) {
    val colors = LocalPaneColors.current
    val foreground = when (style) {
        PaneButtonStyle.Primary -> colors.onAccent
        PaneButtonStyle.Danger -> colors.danger
        else -> colors.ink
    }
    ButtonSurface(modifier, enabled, style, interactionSource, onClick = onClick) {
        PaneText(text, color = foreground, weight = FontWeight.Medium, maxLines = 1)
    }
}

/**
 * Icon, count, or composite label button sharing the standard button press, focus and disabled
 * surface. [label] is the exact accessible name so counts or icons do not corrupt it.
 */
@Composable
fun PaneButton(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: PaneButtonStyle = PaneButtonStyle.Quiet,
    minHeight: Dp = LocalPaneMetrics.current.controlHeight,
    minWidth: Dp = 36.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
    shape: Shape = RoundedCornerShape(LocalPaneMetrics.current.radius),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    ButtonSurface(modifier.semantics(mergeDescendants = true) {
        contentDescription = label
        if (selected) this.selected = true
    }, enabled, style, interactionSource, shape, minHeight, minWidth, contentPadding, onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            content()
        }
    }
}

@Composable
private fun ButtonSurface(
    modifier: Modifier,
    enabled: Boolean,
    style: PaneButtonStyle,
    interactionSource: MutableInteractionSource,
    shape: Shape = RoundedCornerShape(LocalPaneMetrics.current.radius),
    minHeight: Dp = LocalPaneMetrics.current.controlHeight,
    minWidth: Dp = 36.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 13.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp)),
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LocalPaneColors.current
    val (hovered, focused, pressed) = interactionSource.controlInteraction(enabled)
    val filled = style == PaneButtonStyle.Primary
    val target = when {
        filled -> colors.accent
        enabled && (hovered || pressed) -> colors.tint
        style == PaneButtonStyle.Secondary -> colors.surface
        else -> colors.tint.copy(alpha = 0f)
    }
    val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    val press = selectionProgress(enabled && pressed, PaneMotion.Press)
    val hover = selectionProgress(enabled && hovered && filled, PaneMotion.Hover)
    val compression = if (paneReduceMotion()) 0f else press
    Box(
        modifier.defaultMinSize(minWidth = minWidth, minHeight = minHeight)
            .graphicsLayer {
                alpha = if (!enabled) .45f else 1f - .12f * hover - .14f * press
                scaleX = 1f - .018f * compression
                scaleY = 1f - .032f * compression
            }
            .clip(shape).background(fill)
            .then(if (style == PaneButtonStyle.Secondary) Modifier.border(1.dp, colors.line, shape) else Modifier)
            .focusRing(focused, if (filled) colors.ink else colors.accent, shape)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(interactionSource, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

/** Preferred state-based editor. It retains selection, undo, and IME composition. */
@Composable
fun PaneTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    label: String = placeholder,
    error: String? = null,
    shape: Shape? = null,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    BasicTextField(
        state = state,
        modifier = modifier.fieldStyle(source, enabled, label, error, shape),
        interactionSource = source, enabled = enabled,
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.accent),
        textStyle = LocalTextStyle.current.copy(color = colors.ink),
        decorator = { input -> FieldContents(state.text.isEmpty(), placeholder, input) }
    )
}

/** Compatibility for value-based state hoisting. Prefer TextFieldState for new editors. */
@Suppress("DEPRECATION")
@Composable
fun PaneTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    label: String = placeholder,
    error: String? = null,
    shape: Shape? = null,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier.fieldStyle(source, enabled, label, error, shape),
        interactionSource = source, singleLine = true, enabled = enabled,
        cursorBrush = SolidColor(colors.accent),
        textStyle = LocalTextStyle.current.copy(color = colors.ink),
        decorationBox = { input -> FieldContents(value.isEmpty(), placeholder, input) }
    )
}

@Composable
internal fun Modifier.fieldStyle(
    source: InteractionSource,
    enabled: Boolean,
    label: String,
    error: String? = null,
    shape: Shape? = null,
): Modifier {
    val colors = LocalPaneColors.current
    val fieldShape = shape ?: RoundedCornerShape(LocalPaneMetrics.current.radius)
    val focused by source.collectIsFocusedAsState()
    val lineColor = when {
        error != null -> colors.danger
        focused -> colors.accent
        else -> colors.line
    }
    return defaultMinSize(minHeight = LocalPaneMetrics.current.controlHeight)
        .semantics {
            if (label.isNotEmpty()) contentDescription = label
            if (!error.isNullOrBlank()) this.error(error)
        }
        .alpha(if (enabled) 1f else .5f)
        .clip(fieldShape)
        .background(colors.surface)
        .border(1.dp, lineColor, fieldShape)
        .padding(horizontal = 12.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp))
}

@Composable
internal fun FieldContents(
    empty: Boolean, placeholder: String, input: @Composable () -> Unit,
    alignment: Alignment = Alignment.CenterStart,
) {
    Box(contentAlignment = alignment) {
        if (empty) PaneText(placeholder, color = LocalPaneColors.current.muted, maxLines = 1)
        input()
    }
}
