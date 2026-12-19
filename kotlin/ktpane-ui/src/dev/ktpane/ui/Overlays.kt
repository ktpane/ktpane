package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay

private class NextToAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
            else anchorBounds.right - popupContentSize.width
        val below = anchorBounds.bottom + gap
        val y = if (below + popupContentSize.height <= windowSize.height) below
            else anchorBounds.top - gap - popupContentSize.height
        return IntOffset(
            x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        )
    }
}

@Composable
internal fun nextToAnchor(): PopupPositionProvider {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    return remember(gap) { NextToAnchor(gap) }
}

/** Use for small option sets. The focused item can be selected with Enter or Space. */
@Composable
fun PaneSelect(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (Int) -> Unit,
) {
    require(selected in options.indices) { "Expected a selected item from the supplied options" }
    var expanded by remember(enabled) { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val trigger = remember { FocusRequester() }
    val choices = remember(options.size) { List(options.size) { FocusRequester() } }
    val density = LocalDensity.current
    fun close() {
        expanded = false
        trigger.requestFocus()
    }
    Box(modifier.onSizeChanged { width = it.width }) {
        val colors = LocalPaneColors.current
        val source = remember { MutableInteractionSource() }
        val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
        Row(Modifier.fillMaxWidth().focusRequester(trigger)
            .semantics { stateDescription = options[selected] }
            .onPreviewKeyEvent {
                if (enabled && it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) {
                    expanded = true
                    true
                } else false
            }
            .background(colors.surface, shape).border(1.dp, colors.line, shape)
            .controlFrame(source, enabled)
            .clickable(source, indication = null, enabled = enabled, role = Role.DropdownList) { expanded = true }
            .padding(horizontal = 12.dp, vertical = LocalPaneMetrics.current.gap),
            verticalAlignment = Alignment.CenterVertically) {
            PaneText(options[selected], Modifier.weight(1f), maxLines = 1)
            Canvas(Modifier.size(11.dp, 7.dp)) {
                val joint = androidx.compose.ui.geometry.Offset(size.width / 2, size.height - 1f)
                drawLine(colors.muted, androidx.compose.ui.geometry.Offset.Zero, joint, 1.5.dp.toPx())
                drawLine(colors.muted, joint, androidx.compose.ui.geometry.Offset(size.width, 0f), 1.5.dp.toPx())
            }
        }
        if (expanded) {
            Popup(nextToAnchor(), onDismissRequest = ::close, properties = PopupProperties(focusable = true)) {
                PaneCard(Modifier.width(with(density) { width.toDp() }).heightIn(max = 240.dp), padding = 4.dp) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        options.forEachIndexed { index, option ->
                            PaneListItem(option, index == selected, Modifier.focusRequester(choices[index])
                                .onPreviewKeyEvent { key ->
                                    if (key.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (key.key) {
                                        Key.DirectionDown -> choices[(index + 1) % choices.size].requestFocus()
                                        Key.DirectionUp -> choices[(index + choices.size - 1) % choices.size].requestFocus()
                                        Key.Escape -> close()
                                        else -> return@onPreviewKeyEvent false
                                    }
                                    true
                                }) {
                                close()
                                onSelect(index)
                            }
                        }
                    }
                }
                LaunchedEffect(choices) { choices[selected].requestFocus() }
            }
        }
    }
}

@Composable
fun PaneTooltip(
    text: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(hovered, focused) {
        show = false
        if (hovered || focused) {
            delay(400)
            show = true
        }
    }
    Box(modifier.hoverable(source).onFocusChanged { focused = it.hasFocus }) {
        content()
        if (show) Popup(nextToAnchor()) {
            val colors = LocalPaneColors.current
            Box(Modifier.widthIn(max = 300.dp).background(colors.ink, RoundedCornerShape(7.dp))
                .padding(horizontal = 12.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp))) {
                PaneText(text, color = colors.surface, size = 13.sp)
            }
        }
    }
}

@Composable
fun PaneDialog(
    title: String,
    onDismissRequest: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        // A close request can originate outside the WebView. Give the modal
        // a neutral focus target so Enter never defaults to a destructive action.
        val focus = remember { FocusRequester() }
        PaneCard(Modifier.widthIn(max = 420.dp).fillMaxWidth()
            .onKeyEvent { event ->
                if (event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                    onDismissRequest()
                    true
                } else false
            }
            .focusRequester(focus).focusable()) {
            PaneText(title, Modifier.semantics { heading() }, size = 19.sp, weight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                content = actions)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

@Stable
class PaneToastState {
    var message by mutableStateOf<String?>(null)
        private set
    internal var generation by mutableIntStateOf(0)
        private set

    fun show(text: String) {
        message = text
        generation++
    }

    fun dismiss() { message = null }
}

@Composable
fun rememberPaneToastState(): PaneToastState = remember { PaneToastState() }

/** Place as the last child in a Box. Showing a new message resets the timeout. */
@Composable
fun PaneToastHost(
    state: PaneToastState,
    modifier: Modifier = Modifier,
    durationMillis: Long = 3200,
) {
    val message = state.message ?: return
    val colors = LocalPaneColors.current
    LaunchedEffect(state, state.generation, durationMillis) {
        delay(durationMillis)
        state.dismiss()
    }
    Box(modifier.widthIn(max = 420.dp).background(colors.ink, RoundedCornerShape(10.dp))
        .semantics { liveRegion = LiveRegionMode.Polite }
        .clickable(onClick = state::dismiss).padding(horizontal = 18.dp, vertical = 11.dp)) {
        PaneText(message, color = colors.surface, maxLines = 3)
    }
}
