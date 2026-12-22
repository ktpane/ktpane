@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// A secondary press and the browser's contextmenu are separate events. Only suppress the
// native menu for the gesture this control has actually handled, never for the entire app.
private fun consumeNextContextMenu() {
    js("""{
        const cancel = event => event.preventDefault();
        window.addEventListener("contextmenu", cancel, { once: true, capture: true });
        setTimeout(() => window.removeEventListener("contextmenu", cancel, true), 800);
    }""")
}

private class AtPointer(private val offset: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val point = anchorBounds.topLeft + offset
        return IntOffset(
            point.x.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
            point.y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0))
        )
    }
}

@Composable
private fun WorkspaceMenu(
    commands: List<String>,
    disabled: Set<Int>,
    position: PopupPositionProvider,
    close: () -> Unit,
    fromEnd: Boolean = false,
    changeMenu: ((Int) -> Unit)? = null,
    choose: (Int) -> Unit,
) {
    val active = commands.indices.filterNot { it in disabled }
    if (active.isEmpty()) return
    val keys = remember(commands.size) { commands.map { FocusRequester() } }
    Popup(position, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        PaneCard(Modifier.width(224.dp).heightIn(max = 300.dp).overlayEntrance(8.dp).onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Escape, Key.Tab -> close()
                Key.DirectionRight -> changeMenu?.invoke(1) ?: return@onPreviewKeyEvent false
                Key.DirectionLeft -> changeMenu?.invoke(-1) ?: return@onPreviewKeyEvent false
                else -> return@onPreviewKeyEvent false
            }
            true
        }, padding = 5.dp) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                commands.forEachIndexed { i, label ->
                    val source = remember { MutableInteractionSource() }
                    Row(Modifier.fillMaxWidth().focusRequester(keys[i])
                        .controlFrame(source, enabled = i !in disabled)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val row = active.indexOf(i)
                            val next = when (event.key) {
                                Key.DirectionDown -> active[(row + 1) % active.size]
                                Key.DirectionUp -> active[(row + active.lastIndex) % active.size]
                                Key.MoveHome -> active.first()
                                Key.MoveEnd -> active.last()
                                else -> return@onPreviewKeyEvent false
                            }
                            keys[next].requestFocus()
                            true
                        }.clickable(source, null, enabled = i !in disabled, role = Role.Button) {
                            close()
                            choose(i)
                        }.padding(horizontal = 10.dp, vertical = LocalPaneMetrics.current.gap)) {
                        PaneText(label)
                    }
                }
            }
        }
        LaunchedEffect(active) { keys[if (fromEnd) active.last() else active.first()].requestFocus() }
    }
}

/** A keyboard-accessible target. Shift+F10 opens under the target, right-click at the pointer. */
@Composable
fun PaneContextMenu(
    options: List<String>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    disabled: Set<Int> = emptySet(),
    content: @Composable () -> Unit,
) {
    val available = options.indices.any { it !in disabled }
    val focus = remember { FocusRequester() }
    val colors = LocalPaneColors.current
    var focused by remember { mutableStateOf(false) }
    var opened by remember(available) { mutableStateOf(false) }
    var pointer by remember { mutableStateOf<IntOffset?>(null) }
    fun open(position: IntOffset?) {
        if (available) {
            consumeNextContextMenu()
            pointer = position
            opened = true
        }
    }
    Box(modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent { event ->
            if (available && event.type == KeyEventType.KeyDown &&
                ((event.key == Key.F10 && event.isShiftPressed) || event.key == Key.Menu)) {
                open(null)
                true
            } else false
        }.focusable(available)
        .then(if (focused) Modifier.border(2.dp, colors.accent, RoundedCornerShape(8.dp)) else Modifier)
        .pointerInput(available) {
            if (!available) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                    val press = event.changes.firstOrNull() ?: continue
                    press.consume()
                    open(IntOffset(press.position.x.toInt(), press.position.y.toInt()))
                }
            }
        }) {
        content()
        if (opened) WorkspaceMenu(options, disabled, pointer?.let { AtPointer(it) } ?: nextToAnchor(),
            close = {
                opened = false
                focus.requestFocus()
            }, choose = onSelect)
    }
}

/** Each pair contains a top-level title and the commands in that menu. */
@Composable
fun PaneMenubar(
    menus: List<Pair<String, List<String>>>,
    modifier: Modifier = Modifier,
    onAction: (Int, Int) -> Unit,
) {
    val active = menus.indices.filter { menus[it].second.isNotEmpty() }
    val keys = remember(menus.size) { menus.map { FocusRequester() } }
    var opened by remember(active) { mutableIntStateOf(-1) }
    var fromEnd by remember { mutableStateOf(false) }
    fun adjacent(i: Int, delta: Int) = active[(active.indexOf(i) + active.size + delta) % active.size]
    fun show(i: Int, end: Boolean = false) {
        fromEnd = end
        opened = i
    }
    Row(modifier.horizontalScroll(rememberScrollState())) {
        menus.forEachIndexed { i, (title, commands) ->
            Box {
                PaneButton(title, Modifier.focusRequester(keys[i]).onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || i !in active) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> keys[adjacent(i, -1)].requestFocus()
                        Key.DirectionRight -> keys[adjacent(i, 1)].requestFocus()
                        Key.DirectionDown -> show(i)
                        Key.DirectionUp -> show(i, end = true)
                        Key.MoveHome -> keys[active.first()].requestFocus()
                        Key.MoveEnd -> keys[active.last()].requestFocus()
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }, enabled = i in active, style = if (opened == i) PaneButtonStyle.Primary else PaneButtonStyle.Quiet) {
                    show(i)
                }
                if (opened == i) WorkspaceMenu(commands, emptySet(), nextToAnchor(), close = {
                    opened = -1
                    keys[i].requestFocus()
                }, fromEnd = fromEnd, changeMenu = { delta -> show(adjacent(i, delta)) }) { j ->
                    onAction(i, j)
                }
            }
        }
    }
}

/** Supplementary information, accessible by hover or focus. Use PanePopover for interactive forms. */
@Composable
fun PaneHoverCard(
    label: String,
    modifier: Modifier = Modifier,
    delayMillis: Long = 300,
    width: Dp = 260.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    HoverPanel(delayMillis, width, content) { anchor, open ->
        PaneButton(label, modifier.then(anchor), style = PaneButtonStyle.Quiet, onClick = open)
    }
}

/** Attach the supplied modifier to the focusable trigger, before its clickable
 * or focusable modifier. Activation belongs to the caller, independently of
 * the delayed, non-interactive preview. */
@Composable
fun PaneHoverCard(
    trigger: @Composable (Modifier) -> Unit,
    modifier: Modifier = Modifier,
    delayMillis: Long = 300,
    width: Dp = 260.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    HoverPanel(delayMillis, width, content) { anchor, _ -> trigger(modifier.then(anchor)) }
}

@Composable
private fun HoverPanel(
    delayMillis: Long,
    width: Dp,
    content: @Composable ColumnScope.() -> Unit,
    anchor: @Composable (Modifier, () -> Unit) -> Unit,
) {
    require(delayMillis >= 0 && width > 0.dp)
    val trigger = remember { MutableInteractionSource() }
    val panel = remember { MutableInteractionSource() }
    val hover by trigger.collectIsHoveredAsState()
    val inside by panel.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(hover, inside, focused, dismissed, delayMillis) {
        if (hover || inside || focused) {
            if (!dismissed && !shown) {
                delay(delayMillis)
                shown = true
            }
        } else {
            delay(180)
            shown = false
            dismissed = false
        }
    }
    Box {
        anchor(Modifier.hoverable(trigger).onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && shown) {
                    shown = false
                    dismissed = true
                    true
                } else false
            }) {
            dismissed = false
            shown = true
        }
        if (shown) Popup(nextToAnchor()) {
            PaneCard(Modifier.width(width).overlayEntrance(8.dp).hoverable(panel), padding = 14.dp, content = content)
        }
    }
}

@Composable
fun PaneCollapsible(
    title: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PaneAccordion(listOf(title), if (expanded) setOf(0) else emptySet(),
        onExpandedChange = { onExpandedChange(0 in it) }, modifier = modifier) { content() }
}

/** Bounded vertical scrolling with a draggable thumb and keyboard navigation. */
@Composable
fun PaneScrollArea(
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    state: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    require(height > 0.dp && height.value.isFinite())
    val colors = LocalPaneColors.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val step = with(density) { 32.dp.roundToPx() }
    var focused by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier.fillMaxWidth().height(height)
        .onFocusChanged { focused = it.isFocused }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            val target = when (event.key) {
                Key.DirectionDown -> state.value + step
                Key.DirectionUp -> state.value - step
                Key.PageDown -> state.value + state.viewportSize
                Key.PageUp -> state.value - state.viewportSize
                Key.MoveHome -> 0
                Key.MoveEnd -> state.maxValue
                else -> return@onKeyEvent false
            }
            scope.launch { state.scrollTo(target.coerceIn(0, state.maxValue)) }
            true
        }.focusable().then(if (focused) Modifier.border(2.dp, colors.accent, RoundedCornerShape(6.dp))
            else Modifier).padding(4.dp)) {
        Column(Modifier.fillMaxSize().padding(end = 16.dp).verticalScroll(state),
            verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap), content = content)
        val max = state.maxValue
        val track = constraints.maxHeight.toFloat()
        if (max in 1 until Int.MAX_VALUE && track > 0) {
            val thumb = (track * track / (track + max))
                .coerceIn(with(density) { 24.dp.toPx() }.coerceAtMost(track), track)
            val travel = (track - thumb).coerceAtLeast(1f)
            val shape = RoundedCornerShape(8.dp)
            val drag = rememberDraggableState { delta -> state.dispatchRawDelta(delta * max / travel) }
            val trackSource = remember { MutableInteractionSource() }
            val hovered by trackSource.collectIsHoveredAsState()
            val active = state.isScrollInProgress || hovered || focused
            val shade = if (active) colors.muted else colors.muted.copy(alpha = .52f)
            val fill = if (paneReduceMotion()) shade else animateColorAsState(shade, tween(PaneMotion.Selection)).value
            Box(Modifier.align(Alignment.CenterEnd).width(12.dp).fillMaxHeight().hoverable(trackSource)
                .pointerInput(travel, max) {
                    detectTapGestures { pos ->
                        val ratio = ((pos.y - thumb / 2) / travel).coerceIn(0f, 1f)
                        scope.launch { state.scrollTo((ratio * max).toInt()) }
                    }
                }) {
                Box(Modifier.offset { IntOffset(0, (state.value.toFloat() / max * travel).toInt()) }
                    .fillMaxWidth().height(with(density) { thumb.toDp() })
                    .pointerHoverIcon(PointerIcon.Hand).draggable(drag, Orientation.Vertical)
                    .padding(horizontal = 3.dp).background(fill, shape))
            }
        }
    }
}

// Keep the next tab and the adjacent content visible. Prefer the outer
// edge of the rail and flip at the viewport boundary, including in RTL.
private class BesideRail(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val left = anchorBounds.left - gap - popupContentSize.width
        val right = anchorBounds.right + gap
        val limit = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val end = if (layoutDirection == LayoutDirection.Ltr) right else left
        val start = if (layoutDirection == LayoutDirection.Ltr) left else right
        val y = anchorBounds.top + (anchorBounds.height - popupContentSize.height) / 2
        return IntOffset(if (start in 0..limit) start else end.coerceIn(0, limit),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/** Wide destination list with optional badges, for example unread counts. */
@Composable
fun PaneSidebar(
    items: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    title: String = "",
    badges: Map<Int, String> = emptyMap(),
    onSelect: (Int) -> Unit,
) {
    DestinationList(items, selected, modifier, title, badges, null, true, onSelect)
}

/** Icons take priority over symbols. Always keep the complete accessible label. */
@Composable
fun PaneNavRail(
    items: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    symbols: List<String> = emptyList(),
    showLabels: Boolean = true,
    icons: List<ImageVector> = emptyList(),
    onSelect: (Int) -> Unit,
) {
    DestinationList(items, selected, modifier, "", emptyMap(), symbols, showLabels, onSelect, icons)
}

/** Keep the original positional callback form. */
@Composable
fun PaneNavRail(
    items: List<String>, selected: Int, modifier: Modifier, symbols: List<String>,
    showLabels: Boolean, onSelect: (Int) -> Unit,
) = PaneNavRail(items, selected, modifier, symbols, showLabels, emptyList(), onSelect)

@Composable
private fun DestinationList(
    items: List<String>,
    selected: Int,
    modifier: Modifier,
    title: String,
    badges: Map<Int, String>,
    symbols: List<String>?,
    showLabels: Boolean,
    onSelect: (Int) -> Unit,
    icons: List<ImageVector> = emptyList(),
) {
    require(items.isEmpty() || selected in items.indices)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val keys = remember(items.size) { items.map { FocusRequester() } }
    val width = if (symbols == null) 210.dp else if (showLabels) 84.dp else 54.dp
    // One owner shared by pointer and keyboard. Leaving a hovered item must
    // not reopen a dismissed hint for the previously focused item.
    var hintTarget by remember(items, showLabels) { mutableIntStateOf(-1) }
    var hint by remember(items, showLabels) { mutableIntStateOf(-1) }
    LaunchedEffect(hintTarget) {
        hint = -1
        if (hintTarget >= 0) {
            delay(400)
            hint = hintTarget
        }
    }
    Column(modifier.width(width).background(colors.surface, RoundedCornerShape(metrics.radius))
        .selectableGroup().padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (title.isNotBlank()) PaneText(title, Modifier.padding(metrics.gap).semantics { heading() },
            size = metrics.caption, color = colors.muted, weight = FontWeight.SemiBold)
        items.forEachIndexed { i, item ->
            val source = remember { MutableInteractionSource() }
            val current = selected == i
            val textColor = if (current) colors.accent else colors.ink
            val target = Modifier.fillMaxWidth().focusRequester(keys[i]).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val next = when (event.key) {
                    Key.DirectionUp -> (i + items.lastIndex) % items.size
                    Key.DirectionDown -> (i + 1) % items.size
                    Key.MoveHome -> 0
                    Key.MoveEnd -> items.lastIndex
                    else -> return@onPreviewKeyEvent false
                }
                keys[next].requestFocus()
                onSelect(next)
                true
            }.controlFrame(source, selected = current)
                .selectable(current, source, null, role = Role.Tab) { onSelect(i) }
                .heightIn(min = metrics.controlHeight).padding(metrics.gap)
            if (symbols == null) {
                Row(target, verticalAlignment = Alignment.CenterVertically) {
                    PaneText(item, Modifier.weight(1f), color = textColor, maxLines = 1)
                    badges[i]?.let { PaneBadge(it) }
                }
            } else {
                val icon = icons.getOrNull(i)
                if (!showLabels) LaunchedEffect(source, item) {
                    source.interactions.collect { event ->
                        when (event) {
                            is HoverInteraction.Enter, is FocusInteraction.Focus -> hintTarget = i
                            is HoverInteraction.Exit, is FocusInteraction.Unfocus ->
                                if (hintTarget == i) hintTarget = -1
                            else -> Unit
                        }
                    }
                }
                Box(Modifier.onPreviewKeyEvent {
                    if (hintTarget >= 0 && it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                        hintTarget = -1
                        true
                    } else false
                }) {
                    Column(target.semantics { contentDescription = item }, horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                        if (icon != null) {
                            PaneIcon(icon, tint = textColor)
                        } else {
                            val initial = splitGlyphs(item).substringBefore('\u0000')
                            val symbol = symbols.getOrNull(i) ?: if (items.count { it.startsWith(initial) } > 1)
                                (i + 1).toString() else initial
                            PaneText(symbol, Modifier.clearAndSetSemantics {}, color = textColor,
                                size = 17.sp, weight = FontWeight.SemiBold, maxLines = 1)
                        }
                        if (showLabels) PaneText(item, Modifier.clearAndSetSemantics {},
                            size = metrics.caption, color = textColor, maxLines = 1)
                    }
                    if (hint == i && hintTarget == i) {
                        val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
                        Popup(remember(gap) { BesideRail(gap) }) {
                            PaneText(item, Modifier.widthIn(max = 200.dp).overlayEntrance()
                                .background(colors.ink, RoundedCornerShape(7.dp)).padding(8.dp, 6.dp),
                                color = colors.surface, size = metrics.caption)
                        }
                    }
                }
            }
        }
    }
}

/** A non-modal property panel. Editing state and panel visibility belong to the application. */
@Composable
fun PaneInspector(
    title: String,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    closeLabel: String = "关闭",
    content: @Composable ColumnScope.() -> Unit,
) {
    val metrics = LocalPaneMetrics.current
    PaneCard(modifier.width(320.dp).onKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape && onClose != null) {
            onClose()
            true
        } else false
    }, padding = metrics.gap + 4.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText(title, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.SemiBold)
            if (onClose != null) PaneIconButton(PaneIcons.Close, closeLabel, onClick = onClose)
        }
        PaneSeparator(Modifier.padding(vertical = metrics.gap))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap), content = content)
    }
}

data class PaneDocument(val id: String, val title: String, val dirty: Boolean = false)

/** Close is a request. The caller can confirm unsaved changes before removing a document. */
@Composable
fun PaneDocumentTabs(
    documents: List<PaneDocument>,
    selected: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    english: Boolean = false,
    onClose: (String) -> Unit,
) {
    val ids = documents.map { it.id }
    require(ids.distinct().size == ids.size) { "Document IDs must be unique" }
    val keys = remember(ids) { ids.map { FocusRequester() } }
    val colors = LocalPaneColors.current
    var pending by remember { mutableStateOf<String?>(null) }
    fun request(id: String) {
        pending = id
        onClose(id)
    }
    LaunchedEffect(ids) {
        if (pending != null && pending !in ids && ids.isNotEmpty()) {
            keys[ids.indexOf(selected).coerceAtLeast(0)].requestFocus()
        }
        pending = null
    }
    Row(modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        documents.forEachIndexed { i, doc ->
            key(doc.id) {
                val active = doc.id == selected
                val source = remember { MutableInteractionSource() }
                val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
                val target = if (active) colors.tint else colors.surface
                val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
                Row(Modifier.background(fill, shape)
                    .border(1.dp, if (active) colors.accent else colors.line, shape),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.focusRequester(keys[i]).onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val next = when (event.key) {
                            Key.DirectionLeft -> (i + ids.lastIndex) % ids.size
                            Key.DirectionRight -> (i + 1) % ids.size
                            Key.MoveHome -> 0
                            Key.MoveEnd -> ids.lastIndex
                            Key.Delete -> {
                                request(doc.id)
                                return@onPreviewKeyEvent true
                            }
                            else -> return@onPreviewKeyEvent false
                        }
                        keys[next].requestFocus()
                        onSelect(ids[next])
                        true
                    }.controlFrame(source)
                        .semantics { if (doc.dirty) stateDescription = if (english) "Unsaved" else "未保存" }
                        .selectable(active, source, null, role = Role.Tab) { onSelect(doc.id) }
                        .widthIn(max = 210.dp).padding(horizontal = 7.dp, vertical = 8.dp)) {
                        PaneText((if (doc.dirty) "• " else "") + doc.title, maxLines = 1,
                            color = if (active) colors.accent else colors.ink)
                    }
                    PaneIconButton(PaneIcons.Close, (if (english) "Close " else "关闭") + doc.title,
                        Modifier.size(28.dp)) { request(doc.id) }
                }
            }
        }
    }
}
