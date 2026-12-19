package dev.ktpane.ui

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
import androidx.compose.ui.graphics.SolidColor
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
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val filled = style == PaneButtonStyle.Primary
    val foreground = when (style) {
        PaneButtonStyle.Primary -> colors.onAccent
        PaneButtonStyle.Danger -> colors.danger
        else -> colors.ink
    }
    val fill = when {
        filled -> colors.accent
        enabled && (hovered || pressed) -> colors.tint
        style == PaneButtonStyle.Secondary -> colors.surface
        else -> Color.Transparent
    }
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    val outline = when {
        focused && enabled -> Modifier.border(2.dp, if (filled) colors.ink else colors.accent, shape)
        style == PaneButtonStyle.Secondary -> Modifier.border(1.dp, colors.line, shape)
        else -> Modifier
    }
    Box(
        modifier.defaultMinSize(minWidth = 36.dp, minHeight = LocalPaneMetrics.current.controlHeight)
            .alpha(when {
                !enabled -> .45f
                pressed -> .74f
                hovered && filled -> .88f
                else -> 1f
            })
            .clip(shape).background(fill).then(outline)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp)),
        contentAlignment = Alignment.Center
    ) {
        PaneText(text, color = foreground, weight = FontWeight.Medium, maxLines = 1)
    }
}

/** Preferred state-based editor. It retains selection, undo, and IME composition. */
@Composable
fun PaneTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    enabled: Boolean = true,
    label: String = placeholder,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    BasicTextField(
        state = state,
        modifier = modifier.fieldStyle(source, enabled, label),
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
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    BasicTextField(
        value = value, onValueChange = onValueChange,
        modifier = modifier.fieldStyle(source, enabled, label),
        interactionSource = source, singleLine = true, enabled = enabled,
        cursorBrush = SolidColor(colors.accent),
        textStyle = LocalTextStyle.current.copy(color = colors.ink),
        decorationBox = { input -> FieldContents(value.isEmpty(), placeholder, input) }
    )
}

@Composable
internal fun Modifier.fieldStyle(source: InteractionSource, enabled: Boolean, label: String): Modifier {
    val colors = LocalPaneColors.current
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    val focused by source.collectIsFocusedAsState()
    return defaultMinSize(minHeight = LocalPaneMetrics.current.controlHeight)
        .semantics { if (label.isNotEmpty()) contentDescription = label }
        .alpha(if (enabled) 1f else .5f)
        .background(colors.surface, shape)
        .border(1.dp, if (focused) colors.accent else colors.line, shape)
        .padding(horizontal = 12.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp))
}

@Composable
internal fun FieldContents(empty: Boolean, placeholder: String, input: @Composable () -> Unit) {
    Box(contentAlignment = Alignment.CenterStart) {
        if (empty) PaneText(placeholder, color = LocalPaneColors.current.muted, maxLines = 1)
        input()
    }
}
