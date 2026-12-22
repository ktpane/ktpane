package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

/** A focusable anchored surface. Keep edited values outside it if they should survive dismissal. */
@Composable
fun PanePopover(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    width: Dp = 280.dp,
    content: @Composable ColumnScope.(() -> Unit) -> Unit,
) {
    require(width > 0.dp)
    ActionPopup(label, modifier, enabled, width, padding = LocalPaneMetrics.current.gap * 2) { _, close ->
        val focus = remember { FocusRequester() }
        Column(Modifier.fillMaxWidth().focusRequester(focus).focusable(),
            verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
            content(close)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }
}

// The first or last entry is focused according to the arrow used to open the menu.
@Composable
internal fun ActionPopup(
    label: String, modifier: Modifier, enabled: Boolean, width: Dp, padding: Dp,
    icon: ImageVector? = null,
    content: @Composable (Boolean, () -> Unit) -> Unit,
) {
    var open by remember(enabled) { mutableStateOf(false) }
    var fromEnd by remember { mutableStateOf(false) }
    val trigger = remember { FocusRequester() }
    fun close() { open = false }
    val progress = overlayProgress(open, trigger.takeIf { enabled }, PaneMotion.Selection)
    Box {
        val anchor = modifier.focusRequester(trigger).onPreviewKeyEvent { event ->
            if (enabled && event.type == KeyEventType.KeyDown &&
                (event.key == Key.DirectionUp || event.key == Key.DirectionDown)) {
                fromEnd = event.key == Key.DirectionUp
                open = true
                true
            } else false
        }
        val show = { fromEnd = false; open = true }
        if (icon == null) PaneButton(label, anchor, enabled, PaneButtonStyle.Secondary, show)
        else PaneIconButton(icon, label, anchor, enabled = enabled, onClick = show)
        if (enabled && progress != null) {
            Popup(nextToAnchor(), onDismissRequest = ::close, properties = PopupProperties(focusable = true)) {
                PaneCard(Modifier.width(width).heightIn(max = 320.dp).popupMotion(open, progress).onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        close()
                        true
                    } else false
                }, padding = padding) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        content(fromEnd, ::close)
                    }
                }
            }
        }
    }
}

/** Action indices always refer to options. Shortcut labels are hints, not registrations. */
@Composable
fun PaneMenu(
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabled: Set<Int> = emptySet(),
    groups: Map<Int, String> = emptyMap(),
    shortcuts: Map<Int, String> = emptyMap(),
    danger: Set<Int> = emptySet(),
    onSelect: (Int) -> Unit,
) {
    MenuActions(label, options, modifier, enabled, disabled, groups, shortcuts, danger, null, emptyMap(), onSelect)
}

/** Icon-only anchor with a spoken action label. Row indices include disabled items. */
@Composable
fun PaneIconMenu(
    icon: ImageVector,
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    disabled: Set<Int> = emptySet(),
    groups: Map<Int, String> = emptyMap(),
    shortcuts: Map<Int, String> = emptyMap(),
    danger: Set<Int> = emptySet(),
    icons: Map<Int, ImageVector> = emptyMap(),
    onSelect: (Int) -> Unit,
) {
    require(label.isNotBlank())
    MenuActions(label, options, modifier, enabled, disabled, groups, shortcuts, danger, icon, icons, onSelect)
}

@Composable
private fun MenuActions(
    label: String, options: List<String>, modifier: Modifier, enabled: Boolean, disabled: Set<Int>,
    groups: Map<Int, String>, shortcuts: Map<Int, String>, danger: Set<Int>, icon: ImageVector?,
    icons: Map<Int, ImageVector>, onSelect: (Int) -> Unit,
) {
    val active = options.indices.filterNot { it in disabled }
    ActionPopup(label, modifier, enabled && active.isNotEmpty(), 264.dp, LocalPaneMetrics.current.gap, icon) { fromEnd, close ->
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val focus = remember(options.size) { List(options.size) { FocusRequester() } }
        LaunchedEffect(active) {
            focus[if (fromEnd) active.last() else active.first()].requestFocus()
        }
        options.forEachIndexed { index, text ->
            groups[index]?.let { title ->
                if (index > 0) Spacer(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(colors.line))
                PaneText(title, Modifier.semantics { heading() }.padding(horizontal = 10.dp, vertical = 6.dp),
                    color = colors.muted, size = metrics.caption, weight = FontWeight.SemiBold)
            }
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val available = index !in disabled
            Row(Modifier.fillMaxWidth().heightIn(min = metrics.controlHeight)
                .controlFrame(source, enabled = available, selected = focused)
                .focusRequester(focus[index])
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val position = active.indexOf(index)
                    val target = when (event.key) {
                        Key.DirectionDown -> active[(position + 1) % active.size]
                        Key.DirectionUp -> active[(position + active.size - 1) % active.size]
                        Key.MoveHome -> active.first()
                        Key.MoveEnd -> active.last()
                        Key.Tab -> {
                            close()
                            return@onPreviewKeyEvent true
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                    focus[target].requestFocus()
                    true
                }
                .clickable(source, indication = null, enabled = available, role = Role.Button) {
                    close()
                    onSelect(index)
                }.padding(horizontal = 10.dp, vertical = metrics.gap),
                verticalAlignment = Alignment.CenterVertically) {
                val tint = if (index in danger) colors.danger else colors.ink
                if (icons.isNotEmpty()) {
                    Box(Modifier.width(26.dp)) {
                        icons[index]?.let { PaneIcon(it, size = 17.dp, tint = tint) }
                    }
                }
                PaneText(text, Modifier.weight(1f), color = tint, maxLines = 1)
                shortcuts[index]?.let {
                    val shape = RoundedCornerShape(metrics.radius * .65f)
                    PaneText(it, Modifier.widthIn(max = 104.dp).padding(start = 8.dp)
                        .background(colors.canvas, shape).border(1.dp, colors.line, shape)
                        .padding(horizontal = 6.dp, vertical = 2.dp), color = colors.muted,
                        size = metrics.caption, weight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
}

/** Use an external open state to connect an application shortcut without binding a global key here. */
@Composable
fun PaneCommand(
    label: String,
    commands: List<String>,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索命令",
    emptyText: String = "没有匹配的命令",
    open: Boolean? = null,
    onOpenChange: (Boolean) -> Unit = {},
    onSelect: (Int) -> Unit,
) {
    var local by remember { mutableStateOf(false) }
    val trigger = remember { FocusRequester() }
    fun change(next: Boolean) {
        if (open == null) local = next
        if (!next) trigger.requestFocus()
        onOpenChange(next)
    }
    PaneButton(label, modifier.focusRequester(trigger), style = PaneButtonStyle.Secondary) { change(true) }
    if (!(open ?: local)) return

    val query = remember { TextFieldState() }
    val input = remember { FocusRequester() }
    val search = query.text.toString().trim()
    val matches = remember(commands, search) {
        val words = search.split(Regex("\\s+")).filter { it.isNotEmpty() }
        commands.indices.filter { index -> words.all { commands[index].contains(it, ignoreCase = true) } }
    }
    var current by remember(matches) { mutableIntStateOf(0) }
    val scroll = rememberLazyListState()
    fun run(index: Int) {
        if (query.composition == null) {
            change(false)
            onSelect(index)
        }
    }
    Dialog(
        onDismissRequest = { if (query.composition == null) change(false) },
        properties = DialogProperties(dismissOnBackPress = false, usePlatformDefaultWidth = false)
    ) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val inset = metrics.gap + 4.dp
        PaneCard(Modifier.padding(10.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 392.dp)
            .overlayEntrance(12.dp).semantics { paneTitle = label }
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && query.composition == null) {
                    change(false)
                    true
                } else false
            }, padding = 0.dp) {
            PaneTextField(query, Modifier.fillMaxWidth().padding(inset).focusRequester(input).onPreviewKeyEvent { event ->
                // Arrow and Enter belong to the platform candidate window during composition.
                if (event.type != KeyEventType.KeyDown || query.composition != null || matches.isEmpty()) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.DirectionUp -> current = (current + matches.size - 1) % matches.size
                    Key.DirectionDown -> current = (current + 1) % matches.size
                    Key.PageDown -> current = (current + scroll.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1))
                        .coerceAtMost(matches.lastIndex)
                    Key.PageUp -> current = (current - scroll.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1))
                        .coerceAtLeast(0)
                    Key.Enter, Key.NumPadEnter -> run(matches[current])
                    else -> return@onPreviewKeyEvent false
                }
                true
            }, placeholder = placeholder)
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            if (matches.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(metrics.inset), contentAlignment = Alignment.Center) {
                    PaneText(emptyText, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
                }
            } else {
                PaneList(matches, key = { it }, state = scroll, spacing = 2.dp,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(metrics.gap)) { index ->
                    val selected = matches[current] == index
                    val source = remember { MutableInteractionSource() }
                    Row(Modifier.fillMaxWidth().controlFrame(source, selected = selected)
                        .focusProperties { canFocus = false }
                        .semantics { this.selected = selected }
                        .clickable(source, null, role = Role.Button) { run(index) }
                        .heightIn(min = metrics.controlHeight).padding(horizontal = inset, vertical = metrics.gap),
                        verticalAlignment = Alignment.CenterVertically) {
                        PaneText(commands[index], Modifier.weight(1f),
                            color = if (selected) colors.accent else colors.ink,
                            weight = if (selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                        if (selected) PaneText("↵", Modifier.clearAndSetSemantics {},
                            color = colors.accent, weight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(Modifier.fillMaxWidth().background(colors.canvas)
                .padding(horizontal = inset, vertical = metrics.gap),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val position = if (matches.isEmpty()) 0 else current + 1
                PaneText(position.toString() + " / " + matches.size,
                    Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    size = metrics.caption, color = colors.muted, maxLines = 1)
                PaneKbd(listOf("↑", "↓", "Enter"))
                PaneButton("Esc", style = PaneButtonStyle.Quiet, enabled = query.composition == null) { change(false) }
            }
            LaunchedEffect(Unit) { input.requestFocus() }
            LaunchedEffect(matches, current) {
                if (matches.isNotEmpty()) {
                    val info = scroll.layoutInfo
                    val item = info.visibleItemsInfo.find { it.index == current }
                    if (item == null || item.offset < 0 || item.offset + item.size > info.viewportEndOffset) {
                        scroll.scrollToItem(current)
                    }
                }
            }
        }
    }
}

/** The caller owns validation. A non-blank error replaces the helper until it is resolved. */
@Composable
fun PaneFormField(
    label: String,
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    helper: String? = null,
    error: String? = null,
    required: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = LocalPaneColors.current
    val caption = if (required) "$label *" else label
    val problem = error?.takeIf { it.isNotBlank() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap * .625f)) {
        PaneText(caption, color = if (enabled) colors.ink else colors.muted, weight = FontWeight.Medium)
        PaneTextField(state, Modifier.fillMaxWidth().semantics {
            if (problem != null) this.error(problem)
        }, placeholder = placeholder, label = caption, enabled = enabled)
        if (problem != null) {
            PaneText(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger, size = LocalPaneMetrics.current.caption)
        } else if (!helper.isNullOrBlank()) {
            PaneText(helper, color = colors.muted, size = LocalPaneMetrics.current.caption)
        }
    }
}
