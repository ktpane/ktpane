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

internal val LocalPopupTabClose = staticCompositionLocalOf<() -> Unit> { {} }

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
    val focusToken = remember { Any() }
    fun close(restore: Boolean = true) {
        if (!restore) OverlayFocusCoordinator.suppress(focusToken)
        open = false
    }
    val progress = overlayProgress(open, trigger.takeIf { enabled }, PaneMotion.Selection, focusToken = focusToken)
    Box {
        val anchor = modifier.focusRequester(trigger).onPreviewKeyEvent { event ->
            if (enabled && event.isPaneKeyDown() &&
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
            Popup(nextToAnchor(), onDismissRequest = { close(restore = false) }, properties = PopupProperties(focusable = true)) {
                PaneCard(Modifier.width(width).heightIn(max = 320.dp).popupMotion(open, progress).onKeyEvent { event ->
                    if (event.isPaneEscape()) {
                        close()
                        true
                    } else false
                }, padding = padding) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                        CompositionLocalProvider(LocalPopupTabClose provides { close(restore = false) }) {
                            content(fromEnd) { close(restore = true) }
                        }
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
        val allKeys = remember(options) { itemKeys(options) }
        val activeKeys = remember(allKeys, active) { active.map { allKeys[it] } }
        val scope = rememberGroupFocusScope()
        val tabClose = LocalPopupTabClose.current
        LaunchedEffect(Unit) {
            val target = if (fromEnd) active.lastOrNull() else active.firstOrNull()
            if (target != null) {
                scope.request(allKeys[target])
                withFrameNanos { }
                scope.request(allKeys[target])
            }
        }
        options.forEachIndexed { index, text ->
            val itemKey = allKeys[index]
            if (groups[index] != null) {
                key("header" to index) {
                    groups[index]?.let { title ->
                        if (index > 0) Spacer(Modifier.padding(vertical = 4.dp).fillMaxWidth().height(1.dp).background(colors.line))
                        PaneText(title, Modifier.semantics { heading() }.padding(horizontal = 10.dp, vertical = 6.dp),
                            color = colors.muted, size = metrics.caption, weight = FontWeight.SemiBold)
                    }
                }
            }
            key(itemKey) {
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                val available = index !in disabled
                Row(Modifier.fillMaxWidth().heightIn(min = metrics.controlHeight)
                    .groupItemFocus(scope, itemKey)
                    .moveInGroup(scope, activeKeys, itemKey, vertical = true)
                    .controlFrame(source, enabled = available, selected = focused)
                    .onPreviewKeyEvent { event ->
                        if (!event.isPaneKeyDown() || event.key != Key.Tab) return@onPreviewKeyEvent false
                        tabClose()
                        false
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
        if (!next) try { trigger.requestFocus() } catch (_: IllegalStateException) { }
        onOpenChange(next)
    }
    var wasOpen by remember { mutableStateOf(open ?: local) }
    LaunchedEffect(open ?: local) {
        val now = open ?: local
        if (wasOpen && !now) try { trigger.requestFocus() } catch (_: IllegalStateException) { }
        wasOpen = now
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
    var currentId by remember(commands) { mutableIntStateOf(commands.indices.firstOrNull() ?: -1) }
    val activeId = if (currentId in matches) currentId else (matches.firstOrNull() ?: -1)
    val scroll = rememberLazyListState()
    fun run(index: Int) {
        if (!query.isPaneComposing) {
            change(false)
            onSelect(index)
        }
    }
    Dialog(
        onDismissRequest = { if (!query.isPaneComposing) change(false) },
        properties = DialogProperties(dismissOnBackPress = false, usePlatformDefaultWidth = false)
    ) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val inset = metrics.gap + 4.dp
        PaneCard(Modifier.padding(10.dp).widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 392.dp)
            .overlayEntrance(12.dp).semantics { paneTitle = label }
            .onKeyEvent { event ->
                if (event.isPaneEscape() && !query.isPaneComposing) {
                    change(false)
                    true
                } else false
            }, padding = 0.dp) {
            PaneTextField(query, Modifier.fillMaxWidth().padding(inset).focusRequester(input).onPreviewKeyEvent { event ->
                // Arrow and Enter belong to the platform candidate window during composition.
                if (!event.isPaneKeyDown() || query.isPaneComposing || matches.isEmpty()) {
                    return@onPreviewKeyEvent false
                }
                val currentActive = if (currentId in matches) currentId else (matches.firstOrNull() ?: -1)
                val pos = matches.indexOf(currentActive).coerceAtLeast(0)
                when (event.key) {
                    Key.DirectionUp -> currentId = matches[(pos + matches.size - 1) % matches.size]
                    Key.DirectionDown -> currentId = matches[(pos + 1) % matches.size]
                    Key.PageDown -> currentId = matches[(pos + scroll.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1))
                        .coerceAtMost(matches.lastIndex)]
                    Key.PageUp -> currentId = matches[(pos - scroll.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1))
                        .coerceAtLeast(0)]
                    Key.Enter, Key.NumPadEnter -> matches.getOrNull(pos)?.let { run(it) }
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
                    val selected = activeId == index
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
                val position = if (activeId < 0) 0 else matches.indexOf(activeId) + 1
                PaneText(position.toString() + " / " + matches.size,
                    Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    size = metrics.caption, color = colors.muted, maxLines = 1)
                PaneKbd(listOf("↑", "↓", "Enter"))
                PaneButton("Esc", style = PaneButtonStyle.Quiet, enabled = !query.isPaneComposing) { change(false) }
            }
            LaunchedEffect(Unit) { input.requestFocus() }
            LaunchedEffect(matches, activeId) {
                if (currentId != activeId) currentId = activeId
                if (activeId in matches) {
                    val activePos = matches.indexOf(activeId)
                    val info = scroll.layoutInfo
                    val item = info.visibleItemsInfo.find { it.index == activePos }
                    if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
                        scroll.scrollToItem(activePos)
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
        PaneTextField(state, Modifier.fillMaxWidth(), placeholder = placeholder, label = caption,
            enabled = enabled, error = problem)
        if (problem != null) {
            PaneText(problem, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger, size = LocalPaneMetrics.current.caption)
        } else if (!helper.isNullOrBlank()) {
            PaneText(helper, color = colors.muted, size = LocalPaneMetrics.current.caption)
        }
    }
}
