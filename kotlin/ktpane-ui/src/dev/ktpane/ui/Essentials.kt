package dev.ktpane.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Optional host focus gate for composite group items. Called synchronously when a group
 * navigation requests focus on a destination item's stable key; returning false makes the
 * focus request fail so selection is not committed. Defaults to allowing every item.
 */
val LocalPaneFocusGate = staticCompositionLocalOf<(Any) -> Boolean> { { true } }

/** Resolves focus targets by stable item key so reorders never rebind a requester to another item. */
internal class GroupFocusScope {
    private val requesters = mutableMapOf<Any, FocusRequester>()
    fun register(key: Any, requester: FocusRequester) { requesters[key] = requester }
    fun unregister(key: Any, requester: FocusRequester) {
        if (requesters[key] === requester) requesters.remove(key)
    }
    fun request(key: Any): Boolean {
        val target = requesters[key] ?: return false
        return try { target.requestFocus() } catch (_: IllegalStateException) { false }
    }
}

@Composable
internal fun rememberGroupFocusScope(): GroupFocusScope = remember { GroupFocusScope() }

/** Stable keys for text items when unique, falling back to position when labels repeat. */
internal fun itemKeys(labels: List<String>): List<Any> =
    if (labels.toSet().size == labels.size) labels else labels.mapIndexed { i, _ -> i }

/** Bind one stable key to this node's FocusRequester. Use inside key(itemKey). */
@Composable
internal fun Modifier.groupItemFocus(scope: GroupFocusScope, itemKey: Any): Modifier {
    val requester = remember { FocusRequester() }
    DisposableEffect(itemKey, requester) {
        scope.register(itemKey, requester)
        onDispose { scope.unregister(itemKey, requester) }
    }
    return focusRequester(requester)
}

/**
 * Move focus in physical arrow direction. Home and End follow logical order.
 * Selection is invoked only after focus on a different item's stable key succeeds.
 * All-disabled or empty groups and IME composition pass keys through without throwing.
 */
@Composable
internal fun Modifier.moveInGroup(
    scope: GroupFocusScope,
    activeKeys: List<Any>,
    itemKey: Any,
    vertical: Boolean,
    onMove: ((Any) -> Unit)? = null,
    wrap: Boolean = true,
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gate = LocalPaneFocusGate.current
    val currentKeys by rememberUpdatedState(activeKeys)
    val currentKey by rememberUpdatedState(itemKey)
    return onPreviewKeyEvent { event ->
        if (!event.isPaneKeyDown()) return@onPreviewKeyEvent false
        val active = currentKeys
        val position = active.indexOf(currentKey)
        if (position < 0 || active.isEmpty()) return@onPreviewKeyEvent false
        val previous = if (vertical) Key.DirectionUp else if (rtl) Key.DirectionRight else Key.DirectionLeft
        val next = if (vertical) Key.DirectionDown else if (rtl) Key.DirectionLeft else Key.DirectionRight
        val target = when (event.key) {
            previous -> position - 1
            next -> position + 1
            Key.MoveHome -> 0
            Key.MoveEnd -> active.lastIndex
            else -> return@onPreviewKeyEvent false
        }
        val nextKey = if (wrap) active[target.mod(active.size)]
            else active.getOrNull(target) ?: return@onPreviewKeyEvent true
        if (nextKey == currentKey) return@onPreviewKeyEvent true
        if (gate(nextKey) && scope.request(nextKey)) onMove?.invoke(nextKey)
        true
    }
}

/** A joined strip of related commands. Arrow navigation never invokes a command. */
@Composable
fun PaneButtonGroup(
    labels: List<String>,
    modifier: Modifier = Modifier,
    primary: Int? = null,
    disabled: Set<Int> = emptySet(),
    vertical: Boolean = false,
    onClick: (Int) -> Unit,
) {
    if (labels.isEmpty()) return
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val shape = RoundedCornerShape(metrics.radius)
    val active = labels.indices.filterNot { it in disabled }
    val activeKeys = remember(labels, active) { active.map { i -> itemKeys(labels)[i] } }
    val allKeys = remember(labels) { itemKeys(labels) }
    val scope = rememberGroupFocusScope()
    val frame = modifier.clip(shape).background(colors.surface).border(1.dp, colors.line, shape)
    val items: @Composable () -> Unit = {
        labels.forEachIndexed { i, label ->
            val itemKey = allKeys[i]
            key(itemKey) {
                if (i > 0) Spacer((if (vertical) Modifier.fillMaxWidth().height(1.dp)
                    else Modifier.fillMaxHeight().width(1.dp)).background(colors.line))
                val enabled = i !in disabled
                val source = remember { MutableInteractionSource() }
                val interaction = source.controlInteraction(enabled)
                val (hovered, focused, pressed) = interaction
                val size = if (vertical) Modifier.fillMaxWidth() else Modifier
                val emphasis = selectionProgress(hovered, PaneMotion.Hover) + selectionProgress(pressed, PaneMotion.Press) * .6f
                val fill = if (i == primary) lerp(colors.accent, colors.onAccent, .12f * emphasis)
                    else lerp(colors.surface, colors.tint, emphasis.coerceAtMost(1f))
                val foreground = if (i == primary) colors.onAccent else colors.ink
                val itemMod = Modifier.groupItemFocus(scope, itemKey)
                    .moveInGroup(scope, activeKeys, itemKey, vertical)
                Box(size.then(itemMod).alpha(if (enabled) 1f else .45f).background(fill)
                    .focusRing(focused, foreground, androidx.compose.ui.graphics.RectangleShape, 2.dp)
                    .clickable(interactionSource = source, indication = LocalIndication.current,
                        enabled = enabled, role = Role.Button) { onClick(i) }
                    .heightIn(min = metrics.controlHeight).padding(horizontal = 12.dp, vertical = metrics.gap),
                    contentAlignment = Alignment.Center) {
                    PaneText(label, color = foreground, maxLines = 1)
                }
            }
        }
    }
    if (vertical) Column(frame.width(IntrinsicSize.Max)) { items() }
    else Row(frame.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Min)) { items() }
}

/** Prefix and suffix are visual decorations, separate from the one editable value. */
@Composable
fun PaneInputGroup(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    prefix: String = "",
    suffix: String = "",
    placeholder: String = "",
    label: String = placeholder,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val colors = LocalPaneColors.current
    BasicTextField(
        state = state,
        modifier = modifier.fillMaxWidth().fieldStyle(source, enabled, label),
        enabled = enabled, interactionSource = source, lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.accent),
        textStyle = LocalTextStyle.current.copy(color = colors.ink),
        decorator = { inner ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
                if (prefix.isNotEmpty()) PaneText(prefix, Modifier.widthIn(max = 88.dp),
                    color = colors.muted, maxLines = 1)
                Box(Modifier.weight(1f)) { FieldContents(state.text.isEmpty(), placeholder, inner) }
                if (suffix.isNotEmpty()) PaneText(suffix, Modifier.widthIn(max = 88.dp),
                    color = colors.muted, maxLines = 1)
            }
        }
    )
}

/** Attach the same requester to the target field and the label. */
@Composable
fun PaneLabel(
    text: String,
    modifier: Modifier = Modifier,
    target: FocusRequester? = null,
    required: Boolean = false,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    val action = if (target == null) Modifier.alpha(if (enabled) 1f else .45f) else {
        Modifier.controlFrame(source, enabled).clickable(source, null, enabled) { target.requestFocus() }
    }
    Row(modifier.then(action).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        PaneText(text, Modifier.weight(1f, fill = false), weight = FontWeight.Medium)
        if (required) PaneText(" *", color = LocalPaneColors.current.danger)
    }
}

@Composable
fun PaneToggle(
    label: String,
    pressed: Boolean,
    modifier: Modifier = Modifier,
    pressedLabel: String = label,
    enabled: Boolean = true,
    onPressedChange: (Boolean) -> Unit,
) {
    ToggleControl(label, pressed, modifier, pressedLabel, null, false, "", enabled, onPressedChange)
}

/** The owner commits the change. Preview the reverse action on hover or keyboard focus. */
@Composable
fun PaneToggle(
    label: String,
    pressed: Boolean,
    pressedLabel: String,
    releaseLabel: String,
    busy: Boolean,
    modifier: Modifier = Modifier,
    busyLabel: String = "处理中",
    enabled: Boolean = true,
    onPressedChange: (Boolean) -> Unit,
) {
    ToggleControl(label, pressed, modifier, pressedLabel, releaseLabel, busy, busyLabel, enabled, onPressedChange)
}

@Composable
private fun ToggleControl(
    label: String, pressed: Boolean, modifier: Modifier, pressedLabel: String,
    releaseLabel: String?, busy: Boolean, busyLabel: String, enabled: Boolean,
    onPressedChange: (Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val active = enabled && !busy
    val preview = if (releaseLabel != null) {
        val hover by source.collectIsHoveredAsState()
        val focus by source.collectIsFocusedAsState()
        pressed && active && (hover || focus)
    } else false
    val ink = when {
        preview -> colors.danger
        pressed -> colors.accent
        else -> colors.ink
    }
    // Size to the longest action so moving across the button cannot change its hit area.
    val size = if (releaseLabel != null) {
        val measurer = rememberTextMeasurer()
        val style = LocalTextStyle.current.copy(fontSize = metrics.body, fontWeight = FontWeight.Bold)
        val px = listOf(label, pressedLabel, releaseLabel, busyLabel).maxOf {
            measurer.measure(it, style, maxLines = 1).size.width
        }
        Modifier.widthIn(min = with(LocalDensity.current) { px.toDp() } + 24.dp)
    } else Modifier
    Box(modifier.then(size).border(1.dp, if (pressed) ink else colors.line, RoundedCornerShape(metrics.radius))
        .controlFrame(source, active, pressed)
        .semantics(mergeDescendants = true) {
            if (busy) stateDescription = busyLabel
        }
        .toggleable(pressed, source, null, active, Role.Button, onPressedChange)
        .heightIn(min = metrics.controlHeight).padding(horizontal = 12.dp, vertical = metrics.gap),
        contentAlignment = Alignment.Center) {
        val text = when {
            busy -> busyLabel
            preview -> releaseLabel!!
            pressed -> pressedLabel
            else -> label
        }
        PaneText(text, color = ink, weight = if (pressed) FontWeight.Bold else FontWeight.Medium)
    }
}

/** Highlight literal, non-overlapping matches while preserving a single accessible text node. */
@Composable
fun PaneMarker(
    text: String,
    query: String,
    modifier: Modifier = Modifier,
    ignoreCase: Boolean = true,
) {
    val colors = LocalPaneColors.current
    val marked = remember(text, query, ignoreCase, colors) {
        buildAnnotatedString {
            append(text)
            if (query.isNotEmpty()) {
                val style = SpanStyle(color = colors.accent, background = colors.tint, fontWeight = FontWeight.Bold)
                var start = text.indexOf(query, ignoreCase = ignoreCase)
                while (start >= 0) {
                    val end = start + query.length
                    addStyle(style, start, end)
                    start = text.indexOf(query, end, ignoreCase)
                }
            }
        }
    }
    BasicText(marked, modifier, style = LocalTextStyle.current.copy(color = colors.ink))
}

/** Scope reading order to a subtree, including text with no strong direction. */
@Composable
fun PaneDirection(
    rtl: Boolean,
    content: @Composable () -> Unit,
) {
    val text = LocalTextStyle.current.copy(
        textDirection = if (rtl) TextDirection.ContentOrRtl else TextDirection.ContentOrLtr
    )
    CompositionLocalProvider(
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalTextStyle provides text,
        content = content
    )
}

@Composable
fun PaneAlertDialog(
    open: Boolean,
    title: String,
    message: String,
    onDismissRequest: () -> Unit,
    confirmLabel: String = "确认",
    cancelLabel: String = "取消",
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
    returnFocus: FocusRequester? = null,
    onConfirm: () -> Unit,
) {
    PaneDialog(open, title, onDismissRequest, returnFocus, actions = {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(
            LocalPaneMetrics.current.gap, Alignment.End), verticalArrangement = Arrangement.spacedBy(
            LocalPaneMetrics.current.gap)) {
            PaneButton(cancelLabel, style = PaneButtonStyle.Secondary, onClick = onDismissRequest)
            PaneButton(confirmLabel, enabled = confirmEnabled,
                style = if (destructive) PaneButtonStyle.Danger else PaneButtonStyle.Primary, onClick = onConfirm)
        }
    }) {
        PaneText(message)
    }
}

data class PaneNavigationSection(val label: String, val destinations: List<String>)

/** An inline site navigator. Expanding a group and visiting a destination are separate actions. */
@Composable
fun PaneNavigationMenu(
    sections: List<PaneNavigationSection>,
    modifier: Modifier = Modifier,
    current: Pair<Int, Int>? = null,
    onNavigate: (Int, Int) -> Unit,
) {
    val colors = LocalPaneColors.current
    val gap = LocalPaneMetrics.current.gap
    var open by remember(sections) { mutableStateOf<Int?>(null) }
    val active = sections.indices.filter { sections[it].destinations.isNotEmpty() }
    val activeKeys = active
    val scope = rememberGroupFocusScope()
    var enter by remember { mutableStateOf(false) }
    fun close(index: Int) {
        open = null
        enter = false
        scope.request(index)
    }
    Column(modifier.fillMaxWidth().onKeyEvent { event ->
        val index = open
        if (index != null && event.isPaneEscape()) {
            close(index)
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap)) {
            sections.forEachIndexed { index, section ->
                key(index) {
                    val expanded = open == index
                    val toggle = {
                        enter = false
                        open = if (expanded) null else index
                    }
                    val extra = Modifier.groupItemFocus(scope, index)
                        .moveInGroup(scope, activeKeys, index, vertical = false)
                        .semantics {
                            if (expanded) collapse { toggle(); true } else expand { toggle(); true }
                        }.onPreviewKeyEvent { event ->
                            if (event.isPaneKeyDown() && event.key == Key.DirectionDown) {
                                open = index
                                enter = true
                                true
                            } else false
                        }
                    PaneButton(section.label, extra, enabled = index in active, style = when {
                        expanded -> PaneButtonStyle.Primary
                        current?.first == index -> PaneButtonStyle.Secondary
                        else -> PaneButtonStyle.Quiet
                    }, onClick = toggle)
                }
            }
        }
        open?.let { index ->
            val links = sections[index].destinations
            val linkKeys = remember(links) { itemKeys(links) }
            val linkScope = rememberGroupFocusScope()
            val linkIndices = links.indices.toList()
            LaunchedEffect(index, enter, links) {
                if (enter && linkKeys.isNotEmpty()) {
                    linkScope.request(linkKeys.first())
                    enter = false
                }
            }
            PaneCard(Modifier.fillMaxWidth().overlayEntrance(), padding = gap) {
                links.forEachIndexed { i, text ->
                    val linkKey = linkKeys[i]
                    key(linkKey) {
                        val selected = current == (index to i)
                        val source = remember { MutableInteractionSource() }
                        PaneText(text, Modifier.fillMaxWidth()
                            .groupItemFocus(linkScope, linkKey)
                            .moveInGroup(linkScope, linkIndices.map { linkKeys[it] }, linkKey, vertical = true)
                            .controlFrame(source, selected = selected).semantics { this.selected = selected }
                            .clickable(source, null, role = Role.Button) {
                                close(index)
                                onNavigate(index, i)
                            }.padding(gap), color = if (selected) colors.accent else colors.ink)
                    }
                }
            }
        }
    }
}

/** A bottom sheet with a stationary title and a scrollable body. */
@Composable
fun PaneSheet(
    open: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    maxHeight: Dp = 420.dp,
    closeLabel: String = "关闭",
    returnFocus: FocusRequester? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    require(maxHeight > 0.dp)
    val progress = overlayProgress(open, returnFocus) ?: return
    val close = remember { FocusRequester() }
    val dismiss = rememberModalDismiss(open, onDismissRequest)
    Dialog(dismiss, properties = panelDialogProperties()) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val inset = metrics.inset.coerceIn(12.dp, 18.dp)
        val radius = metrics.radius + 8.dp
        Column(Modifier.fillMaxSize().modalScrim(progress, open).modalEscape(dismiss)) {
            Spacer(Modifier.weight(1f).fillMaxWidth().outsideModalDismiss(dismiss))
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)
                .graphicsLayer { translationY = (1f - progress.value) * size.height }
                .clip(RoundedCornerShape(topStart = radius, topEnd = radius))
                .background(colors.surface).semantics { paneTitle = title }) {
                Box(Modifier.padding(start = inset, end = inset / 2, top = 10.dp, bottom = 10.dp)) {
                    PanelHeading(title, closeLabel, close, dismiss)
                }
                PaneSeparator()
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(inset), verticalArrangement = Arrangement.spacedBy(metrics.gap), content = content)
            }
        }
        LaunchedEffect(open) { if (open) close.requestFocus() }
    }
}

@Composable
fun PaneChoiceCards(
    options: List<String>,
    selected: Int?,
    modifier: Modifier = Modifier,
    descriptions: Map<Int, String> = emptyMap(),
    disabled: Set<Int> = emptySet(),
    onSelect: (Int) -> Unit,
) {
    ChoiceCards(options, selected, modifier, descriptions, disabled, null, onSelect)
}

/** A row of equal-width alternatives with a decorative preview above each
 * accessible label. Use for small sets. The whole tile is one radio target. */
@Composable
fun PaneChoiceCards(
    options: List<String>,
    selected: Int?,
    preview: @Composable (Int) -> Unit,
    modifier: Modifier = Modifier,
    disabled: Set<Int> = emptySet(),
    onSelect: (Int) -> Unit,
) {
    ChoiceCards(options, selected, modifier, emptyMap(), disabled, preview, onSelect)
}

@Composable
private fun ChoiceCards(
    options: List<String>, selected: Int?, modifier: Modifier,
    descriptions: Map<Int, String>, disabled: Set<Int>,
    preview: (@Composable (Int) -> Unit)?, onSelect: (Int) -> Unit,
) {
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val active = options.indices.filterNot { it in disabled }
    val allKeys = remember(options) { itemKeys(options) }
    val activeKeys = remember(options, active) { active.map { allKeys[it] } }
    val scope = rememberGroupFocusScope()
    @Composable fun option(index: Int, cell: Modifier) {
        val itemKey = allKeys[index]
        val current = index == selected
        val enabled = index !in disabled
        val source = remember { MutableInteractionSource() }
        val progress = selectionProgress(current)
        val tile = Modifier.groupItemFocus(scope, itemKey)
            .moveInGroup(scope, activeKeys, itemKey, vertical = preview == null,
                onMove = { next -> allKeys.indexOf(next).takeIf { it >= 0 }?.let(onSelect) })
            .let { cell.then(it) }.border(1.dp, lerp(colors.line, colors.accent, progress), RoundedCornerShape(metrics.radius))
            .controlFrame(source, enabled, current)
            .selectable(current, source, null, enabled, Role.RadioButton) { onSelect(index) }
            .padding(metrics.gap + 4.dp)
        if (preview != null) {
            Column(tile, horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
                Box(Modifier.fillMaxWidth().clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                    preview(index)
                }
                PaneText(options[index], weight = FontWeight.Medium)
            }
        } else Row(tile, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
            RadioIndicator(progress)
            Column(Modifier.weight(1f)) {
                PaneText(options[index], weight = FontWeight.Medium)
                descriptions[index]?.let { PaneText(it, color = colors.muted, size = metrics.caption) }
            }
        }
    }
    if (preview != null) Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
        options.indices.forEach { index -> key(allKeys[index]) { option(index, Modifier.weight(1f)) } }
    } else Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        options.indices.forEach { index -> key(allKeys[index]) { option(index, Modifier.fillMaxWidth()) } }
    }
}

/** The caller owns the job and its progress. Busy state blocks duplicate clicks. */
@Composable
fun PaneProgressButton(
    label: String,
    busy: Boolean,
    modifier: Modifier = Modifier,
    busyLabel: String = "处理中",
    progress: Float? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    require(progress == null || progress.isFinite())
    val gap = LocalPaneMetrics.current.gap
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val clickable = !busy && enabled
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    val amount = progress?.coerceIn(0f, 1f) ?: 0f
    val shown = if (paneReduceMotion() || !busy) amount else animateFloatAsState(amount, tween(PaneMotion.Hover)).value
    Column(modifier.alpha(if (enabled || busy) 1f else .45f)
        .clip(shape).background(if (busy) colors.surface else colors.accent)
        .drawBehind {
            if (busy && progress != null) {
                val width = size.width * shown
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
                drawRect(colors.tint, Offset(x, 0f), Size(width, size.height))
                drawRect(colors.accent, Offset(x, size.height - 3.dp.toPx()), Size(width, 3.dp.toPx()))
            }
        }
        .border(1.dp, if (busy) colors.line else colors.accent, shape)
        .then(if (clickable) Modifier.controlFrame(source) else Modifier)
        .semantics(mergeDescendants = true) {
            liveRegion = LiveRegionMode.Polite
            if (busy) stateDescription = busyLabel
        }
        .clickable(source, LocalIndication.current, enabled = clickable, role = Role.Button, onClick = onClick)
        .heightIn(min = LocalPaneMetrics.current.controlHeight + 4.dp)
        .padding(horizontal = 12.dp, vertical = gap), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        if (!busy) PaneText(label, color = colors.onAccent, weight = FontWeight.Medium)
        else if (progress == null) PaneSpinner(busyLabel, size = 16.dp)
        else {
            PaneText("$busyLabel " + (amount * 100).toInt() + "%")
        }
    }
}

@Immutable
data class PaneShareMember(val email: String, val role: String, val locked: Boolean = false)

private val inviteSeparators = Regex("[,;，；\\s]+")
private val mailboxName = Regex("[a-zA-Z0-9.!#$%&'*+/=?^_`{|}~-]+")
private val domainPart = Regex("[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?")

// Validate ordinary unquoted addresses locally. Delivery and access control belong to the caller.
private fun validShareEmail(email: String): Boolean {
    if (email.length !in 3..254 || email.count { it == '@' } != 1) return false
    val name = email.substringBefore('@')
    if (name.length !in 1..64 || !mailboxName.matches(name) || name.startsWith('.') ||
        name.endsWith('.') || ".." in name) return false
    val domain = email.substringAfter('@').split('.')
    return domain.size >= 2 && domain.all { domainPart.matches(it) }
}

/**
 * An inline access editor. A successful invitation returns null and the caller updates members.
 * A returned message keeps all pending addresses available for retry. No transport is provided.
 */
@Composable
fun PaneShare(
    link: String,
    members: List<PaneShareMember>,
    modifier: Modifier = Modifier,
    english: Boolean = false,
    roles: List<String> = if (english) listOf("Viewer", "Editor") else listOf("可查看", "可编辑"),
    onRoleChange: ((PaneShareMember, String) -> Unit)? = null,
    onRemove: ((PaneShareMember) -> Unit)? = null,
    onInvite: suspend (List<String>, String) -> String?,
) {
    require(roles.isNotEmpty() && roles.all { it.isNotBlank() } && roles.distinct().size == roles.size)
    fun t(zh: String, en: String) = if (english) en else zh
    key(link) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        val gap = metrics.gap
        val input = remember { TextFieldState() }
        val focus = remember { FocusRequester() }
        val scope = rememberCoroutineScope()
        var pending by remember { mutableStateOf(emptyList<String>()) }
        var nextRole by remember(roles) { mutableIntStateOf(0) }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        var success by remember { mutableStateOf(false) }
        var copied by remember { mutableStateOf<Boolean?>(null) }
        val existing = members.mapTo(mutableSetOf()) { it.email.trim().lowercase() }
        fun collect(): Boolean {
            if (busy || input.isPaneComposing) return false
            success = false
            val addresses = input.text.toString().split(inviteSeparators).filter { it.isNotBlank() }
            val all = pending + addresses
            val seen = existing.toMutableSet()
            failure = when {
                all.isEmpty() -> t("请输入邮箱地址", "Enter an email address")
                all.any { !validShareEmail(it) } -> t("请检查邮箱格式", "Check the email format")
                all.any { !seen.add(it.lowercase()) } -> t("邮箱已存在或重复", "Address already added")
                else -> null
            }
            if (failure != null) {
                focus.requestFocus()
                return false
            }
            pending = all
            input.edit { replace(0, length, "") }
            return true
        }
        fun invite() {
            if (!collect()) return
            val batch = pending
            val role = roles[nextRole]
            busy = true
            scope.launch {
                try {
                    failure = onInvite(batch, role)
                    if (failure == null) {
                        pending = emptyList()
                        success = true
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failure = t("邀请失败，请重试", "Invitation failed. Try again.")
                } finally {
                    busy = false
                }
            }
        }
        LaunchedEffect(copied, success) {
            if (copied == true || success) {
                delay(2500)
                if (copied == true) copied = null
                success = false
            }
        }
        PaneCard(modifier.fillMaxWidth(), padding = gap + 4.dp) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    PaneTextField(input, Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent { event ->
                        if (busy || input.isPaneComposing || event.type != KeyEventType.KeyDown) {
                            return@onPreviewKeyEvent false
                        }
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> {
                                if (input.text.isNotBlank()) collect() else invite()
                                true
                            }
                            Key.Backspace -> if (input.text.isEmpty() && pending.isNotEmpty()) {
                                pending = pending.dropLast(1)
                                failure = null
                                true
                            } else false
                            else -> false
                        }
                    }, placeholder = t("邮箱，多个用逗号分隔", "Emails, separated by commas"), enabled = !busy)
                    PaneButton(t("添加", "Add"), enabled = !busy && !input.isPaneComposing,
                        style = PaneButtonStyle.Secondary) {
                        if (collect()) focus.requestFocus()
                    }
                }
                if (pending.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap)) {
                        pending.forEach { email ->
                            PaneChip(email, enabled = !busy, removeLabel = t("移除 $email", "Remove $email"), onRemove = {
                                pending = pending - email
                                failure = null
                            })
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    PaneSelect(roles, nextRole, Modifier.width(124.dp)
                        .semantics { contentDescription = t("邀请角色", "Invitation role") },
                        enabled = !busy) { nextRole = it }
                    PaneButton(if (busy) t("处理中", "Inviting") else t("邀请", "Invite"),
                        enabled = !busy && !input.isPaneComposing, onClick = ::invite)
                    PaneButton(if (copied == true) t("已复制", "Copied") else t("复制链接", "Copy link"),
                        enabled = link.isNotBlank(), style = PaneButtonStyle.Secondary) {
                        writePaneClipboard(link) { copied = it }
                    }
                }
                val feedback = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                if (failure != null) PaneText(failure.orEmpty(), feedback, color = colors.danger)
                if (success) PaneText(t("已添加成员", "Members added"), feedback, color = colors.accent)
                if (copied == false) {
                    PaneText(t("无法自动复制，请选择下方链接手动复制", "Select the link to copy it manually."),
                        feedback, color = colors.danger)
                    SelectionContainer { PaneText(link) }
                }
                if (members.isNotEmpty()) {
                    PaneText(t("已有权限", "People with access") + " · " + members.size,
                        color = colors.muted, size = metrics.caption)
                }
                Column(Modifier.fillMaxWidth().heightIn(max = 192.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    members.forEach { member ->
                        key(member.email) {
                            val index = roles.indexOf(member.role)
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalArrangement = Arrangement.spacedBy(gap)) {
                                PaneText(member.email, Modifier.widthIn(min = 118.dp).align(Alignment.CenterVertically))
                                // Keep the role and removal action together when the email needs its own line.
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                                    verticalArrangement = Arrangement.spacedBy(gap)) {
                                    if (member.locked || index < 0 || onRoleChange == null) {
                                        PaneBadge(member.role, Modifier.align(Alignment.CenterVertically))
                                    } else {
                                        PaneSelect(roles, index, Modifier.width(124.dp).semantics {
                                            contentDescription = member.email
                                        }, enabled = !busy) { onRoleChange(member, roles[it]) }
                                    }
                                    if (!member.locked && onRemove != null) {
                                        PaneButton(t("移除", "Remove"), Modifier.semantics {
                                            contentDescription = t("移除", "Remove") + " " + member.email
                                        }, enabled = !busy, style = PaneButtonStyle.Danger) { onRemove(member) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
