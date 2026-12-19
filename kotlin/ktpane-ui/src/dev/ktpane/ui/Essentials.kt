package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Move in physical arrow direction. Home and End follow the reading order. */
@Composable
private fun Modifier.moveInGroup(
    active: List<Int>,
    focus: List<FocusRequester>,
    index: Int,
    vertical: Boolean,
    select: ((Int) -> Unit)? = null,
): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val position = active.indexOf(index)
    if (position < 0) return this
    return focusRequester(focus[index]).onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val previous = if (vertical) Key.DirectionUp else if (rtl) Key.DirectionRight else Key.DirectionLeft
        val next = if (vertical) Key.DirectionDown else if (rtl) Key.DirectionLeft else Key.DirectionRight
        val target = when (event.key) {
            previous -> (position + active.size - 1) % active.size
            next -> (position + 1) % active.size
            Key.MoveHome -> 0
            Key.MoveEnd -> active.lastIndex
            else -> return@onPreviewKeyEvent false
        }
        val destination = active[target]
        if (destination != index && focus[destination].requestFocus()) select?.invoke(destination)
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
    val focus = remember(labels.size) { List(labels.size) { FocusRequester() } }
    val frame = modifier.clip(shape).background(colors.surface).border(1.dp, colors.line, shape)
    val items: @Composable () -> Unit = {
        labels.forEachIndexed { i, label ->
            if (i > 0) Spacer((if (vertical) Modifier.fillMaxWidth().height(1.dp)
                else Modifier.fillMaxHeight().width(1.dp)).background(colors.line))
            val enabled = i !in disabled
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val size = if (vertical) Modifier.fillMaxWidth() else Modifier
            val fill = if (i == primary) colors.accent else colors.surface
            val foreground = if (i == primary) colors.onAccent else colors.ink
            Box(size.alpha(if (enabled) 1f else .45f).background(fill)
                .then(if (focused) Modifier.border(2.dp, foreground) else Modifier)
                .moveInGroup(active, focus, i, vertical)
                .clickable(interactionSource = source, indication = LocalIndication.current,
                    enabled = enabled, role = Role.Button) { onClick(i) }
                .heightIn(min = metrics.controlHeight).padding(horizontal = 12.dp, vertical = metrics.gap),
                contentAlignment = Alignment.Center) {
                PaneText(label, color = foreground, maxLines = 1)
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
    val source = remember { MutableInteractionSource() }
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Box(modifier.border(1.dp, if (pressed) colors.accent else colors.line, RoundedCornerShape(metrics.radius))
        .controlFrame(source, enabled, pressed)
        .toggleable(pressed, source, null, enabled, Role.Button, onPressedChange)
        .heightIn(min = metrics.controlHeight).padding(horizontal = 12.dp, vertical = metrics.gap),
        contentAlignment = Alignment.Center) {
        PaneText(if (pressed) pressedLabel else label, color = if (pressed) colors.accent else colors.ink,
            weight = if (pressed) FontWeight.Bold else FontWeight.Medium)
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
private fun RestorePaneFocus(open: Boolean, target: FocusRequester?) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (!open && wasOpen) target?.requestFocus()
        wasOpen = open
    }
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
    RestorePaneFocus(open, returnFocus)
    if (!open) return
    PaneDialog(title, onDismissRequest, actions = {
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
    val focus = remember(sections.size) { List(sections.size) { FocusRequester() } }
    var enter by remember { mutableStateOf(false) }
    fun close(index: Int) {
        open = null
        enter = false
        focus[index].requestFocus()
    }
    Column(modifier.fillMaxWidth().onKeyEvent { event ->
        val index = open
        if (index != null && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
            close(index)
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap)) {
            sections.forEachIndexed { index, section ->
                val expanded = open == index
                val toggle = {
                    enter = false
                    open = if (expanded) null else index
                }
                val extra = Modifier.moveInGroup(active, focus, index, vertical = false)
                    .semantics {
                        if (expanded) collapse { toggle(); true } else expand { toggle(); true }
                    }.onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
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
        open?.let { index ->
            val links = sections[index].destinations
            val targets = remember(index, links.size) { List(links.size) { FocusRequester() } }
            val indices = links.indices.toList()
            LaunchedEffect(index, enter) {
                if (enter) {
                    targets.first().requestFocus()
                    enter = false
                }
            }
            PaneCard(Modifier.fillMaxWidth(), padding = gap) {
                links.forEachIndexed { i, text ->
                    val selected = current == (index to i)
                    val source = remember { MutableInteractionSource() }
                    PaneText(text, Modifier.fillMaxWidth().moveInGroup(indices, targets, i, vertical = true)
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
    RestorePaneFocus(open, returnFocus)
    if (!open) return
    val close = remember { FocusRequester() }
    Dialog(onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val colors = LocalPaneColors.current
        val metrics = LocalPaneMetrics.current
        Column(Modifier.fillMaxSize().onKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                onDismissRequest()
                true
            } else false
        }) {
            Spacer(Modifier.weight(1f).fillMaxWidth().focusProperties { canFocus = false }
                .clickable(onClick = onDismissRequest))
            Column(Modifier.fillMaxWidth().heightIn(max = maxHeight)
                .clip(RoundedCornerShape(topStart = metrics.radius, topEnd = metrics.radius))
                .background(colors.surface).semantics { paneTitle = title }.padding(metrics.inset),
                verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PaneText(title, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.Bold, maxLines = 2)
                    PaneButton(closeLabel, Modifier.focusRequester(close),
                        style = PaneButtonStyle.Quiet, onClick = onDismissRequest)
                }
                Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(metrics.gap), content = content)
            }
        }
        LaunchedEffect(Unit) { close.requestFocus() }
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
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val active = options.indices.filterNot { it in disabled }
    val focus = remember(options.size) { List(options.size) { FocusRequester() } }
    Column(modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        options.forEachIndexed { index, label ->
            val current = index == selected
            val enabled = index !in disabled
            val source = remember { MutableInteractionSource() }
            val color = if (current) colors.accent else colors.line
            Row(Modifier.fillMaxWidth().border(1.dp, color, RoundedCornerShape(metrics.radius))
                .controlFrame(source, enabled, current)
                .moveInGroup(active, focus, index, vertical = true, select = onSelect)
                .selectable(current, source, null, enabled, Role.RadioButton) { onSelect(index) }
                .padding(metrics.gap + 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
                Box(Modifier.size(16.dp).border(1.dp, if (current) colors.accent else colors.muted, CircleShape),
                    contentAlignment = Alignment.Center) {
                    if (current) Spacer(Modifier.size(8.dp).background(colors.accent, CircleShape))
                }
                Column(Modifier.weight(1f)) {
                    PaneText(label, weight = FontWeight.Medium)
                    descriptions[index]?.let { PaneText(it, color = colors.muted, size = metrics.caption) }
                }
            }
        }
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
    Column(modifier.alpha(if (enabled || busy) 1f else .45f)
        .clip(shape).background(if (busy) colors.surface else colors.accent)
        .border(1.dp, if (busy) colors.line else colors.accent, shape)
        .controlFrame(source, enabled = true)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
        .clickable(source, LocalIndication.current, enabled = clickable, role = Role.Button, onClick = onClick)
        .heightIn(min = LocalPaneMetrics.current.controlHeight)
        .padding(horizontal = 12.dp, vertical = gap), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
        if (!busy) PaneText(label, color = colors.onAccent, weight = FontWeight.Medium)
        else if (progress == null) PaneSpinner(busyLabel, size = 16.dp)
        else {
            val value = progress.coerceIn(0f, 1f)
            PaneText("$busyLabel " + (value * 100).toInt() + "%")
            PaneProgress(value, Modifier.width(128.dp))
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
            if (busy || input.composition != null) return false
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
                        if (busy || input.composition != null || event.type != KeyEventType.KeyDown) {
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
                    PaneButton(t("添加", "Add"), enabled = !busy && input.composition == null,
                        style = PaneButtonStyle.Secondary) {
                        if (collect()) focus.requestFocus()
                    }
                }
                if (pending.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap)) {
                        pending.forEach { email ->
                            PaneButton("$email ×", Modifier.semantics {
                                contentDescription = t("移除 $email", "Remove $email")
                            }, enabled = !busy, style = PaneButtonStyle.Secondary) {
                                pending = pending - email
                                failure = null
                            }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    PaneSelect(roles, nextRole, Modifier.width(124.dp)
                        .semantics { contentDescription = t("邀请角色", "Invitation role") },
                        enabled = !busy) { nextRole = it }
                    PaneButton(if (busy) t("处理中", "Inviting") else t("邀请", "Invite"),
                        enabled = !busy && input.composition == null, onClick = ::invite)
                    PaneButton(if (copied == true) t("已复制", "Copied") else t("复制链接", "Copy link"),
                        enabled = link.isNotBlank(), style = PaneButtonStyle.Secondary) {
                        writeClipboardText(link) { copied = it }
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
