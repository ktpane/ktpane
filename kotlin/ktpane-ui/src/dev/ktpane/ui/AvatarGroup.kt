package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

/** Compact stack. Member callbacks and custom content always use the index in [names]. */
@Composable
fun PaneAvatarGroup(
    names: List<String>,
    modifier: Modifier = Modifier,
    maxVisible: Int = 4,
    size: Dp = 36.dp,
    collapseLabel: String = "收起",
    expandLabel: String = "展开成员",
    overlap: Dp = size * .25f,
    onMemberClick: ((Int) -> Unit)? = null,
    avatar: (@Composable BoxScope.(Int) -> Unit)? = null,
) {
    require(maxVisible > 0 && size > 0.dp && size.value.isFinite())
    require(overlap >= 0.dp && overlap < size)
    if (names.isEmpty()) return
    val colors = LocalPaneColors.current
    BoxWithConstraints(modifier) {
        if (maxWidth <= 0.dp) return@BoxWithConstraints
        // Never wrap a stack into a second row. Move members that won't fit into the count.
        val diameter = minOf(size, maxWidth)
        val capacity = if (maxWidth == Dp.Infinity) names.size else
            1 + ((maxWidth - diameter) / (size - overlap)).toInt().coerceAtMost(names.size)
        val visible = if (names.size <= capacity && names.size <= maxVisible) names.size
            else minOf(maxVisible, capacity - 1)
        val remaining = names.size - visible
        val gaps = if (remaining > 0) visible else visible - 1
        // Equal room on both sides centres the resting stack. Reserve enough to fan
        // out in either direction without moving neighbouring controls.
        val compact = diameter + (diameter - overlap) * gaps
        val travel = minOf((overlap + 4.dp) * gaps, ((maxWidth - compact) / 2).coerceAtLeast(0.dp))
        Spacer(Modifier.width(compact + travel * 2))
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        var anchor by remember(gaps) { mutableFloatStateOf(gaps / 2f) }
        val group = remember { MutableInteractionSource() }
        val hovered by group.collectIsHoveredAsState()
        // A keyboard user can tab through the faces. Returning focus to the
        // overflow button on dismissal must not keep the whole row open.
        var focusedFace by remember(names, visible) { mutableIntStateOf(-1) }
        var open by remember(names, visible) { mutableStateOf(false) }
        val spread by rememberUpdatedState(
            selectionProgress(hovered || focusedFace >= 0 || open, PaneMotion.Expand)
        )
        val extent = maxOf(anchor, gaps - anchor, 1f)
        val step = minOf(overlap + 4.dp, travel / extent) * spread
        val spacing = step - overlap
        Row(Modifier.offset(x = travel - step * anchor)
            .pointerInput(gaps, diameter, overlap, rtl) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (spread > 0f || gaps == 0 || event.type != PointerEventType.Enter) continue
                        // Later faces cover earlier ones in the overlap. Pin the one hit
                        // on entry for the entire gesture, including the count at either end.
                        val x = event.changes.first().position.x
                        val fromStart = if (rtl) this.size.width - x else x
                        val stride = (diameter - overlap).toPx().coerceAtLeast(1f)
                        anchor = (fromStart / stride).toInt().coerceIn(0, gaps).toFloat()
                    }
                }
            }
            .hoverable(group)
            .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing)) {
            repeat(visible) { index ->
                val source = remember { MutableInteractionSource() }
                val memberFocused by source.collectIsFocusedAsState()
                val pressed by source.collectIsPressedAsState()
                val push = selectionProgress(pressed, PaneMotion.Press)
                val action = if (onMemberClick == null) Modifier.focusable(interactionSource = source)
                    else Modifier.pointerHoverIcon(PointerIcon.Hand)
                        .clickable(source, null, role = Role.Button) { onMemberClick(index) }
                PaneTooltip(names[index]) {
                    GroupFace(names[index], index, diameter, avatar, Modifier.graphicsLayer {
                        scaleX = 1f - push * .08f
                        scaleY = scaleX
                    }.border(2.dp, if (memberFocused) colors.accent else colors.surface, CircleShape)
                        .onFocusChanged {
                            if (it.isFocused) focusedFace = index
                            else if (focusedFace == index) focusedFace = -1
                        }.then(action))
                }
            }
            if (remaining > 0) {
                val trigger = remember { FocusRequester() }
                val count = remember { MutableInteractionSource() }
                val countFocused by count.collectIsFocusedAsState()
                val over by count.collectIsHoveredAsState()
                val emphasis = selectionProgress(over || countFocused || open, PaneMotion.Hover)
                val progress = overlayProgress(open, trigger, PaneMotion.Selection)
                fun close() { open = false }
                Box {
                    Box(Modifier.size(diameter).focusRequester(trigger)
                        .background(lerp(colors.canvas, colors.tint, emphasis), CircleShape)
                        .border(2.dp, if (countFocused) colors.accent else colors.surface, CircleShape)
                        .semantics { contentDescription = expandLabel }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) {
                                open = true
                                true
                            } else false
                        }
                        .clickable(count, null, role = Role.Button) { open = true },
                        contentAlignment = Alignment.Center) {
                        val factor = minOf(.34f, 1.12f / (remaining.toString().length + 1))
                        PaneText("+$remaining", color = lerp(colors.muted, colors.accent, emphasis),
                            size = (diameter.value * factor).sp, weight = FontWeight.SemiBold, maxLines = 1)
                    }
                    if (progress != null) {
                        MemberPopup(open, progress, names, visible, collapseLabel, avatar, onMemberClick, ::close)
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberPopup(
    open: Boolean, progress: State<Float>,
    names: List<String>, first: Int, collapseLabel: String, avatar: (@Composable BoxScope.(Int) -> Unit)?,
    onMemberClick: ((Int) -> Unit)?, close: () -> Unit,
) {
    val remaining = names.size - first
    Popup(nextToAnchor(), onDismissRequest = close, properties = PopupProperties(focusable = true)) {
        val list = remember { FocusRequester() }
        val scroll = rememberLazyListState()
        val scope = rememberCoroutineScope()
        PaneCard(Modifier.width(202.dp).popupMotion(open, progress).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                close()
                true
            } else false
        }, padding = 6.dp) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText("+$remaining", Modifier.weight(1f).padding(start = 8.dp),
                    color = LocalPaneColors.current.muted, size = LocalPaneMetrics.current.caption,
                    weight = FontWeight.SemiBold)
                PaneIconButton(PaneIcons.Close, collapseLabel, Modifier.size(28.dp), onClick = close)
            }
            LazyColumn(Modifier.heightIn(max = 206.dp).focusRequester(list).onPreviewKeyEvent {
                // With no row action, the list itself is the one keyboard stop.
                if (onMemberClick != null || it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val next = when (it.key) {
                    Key.DirectionUp -> scroll.firstVisibleItemIndex - 1
                    Key.DirectionDown -> scroll.firstVisibleItemIndex + 1
                    Key.MoveHome -> 0
                    Key.MoveEnd -> remaining - 1
                    else -> return@onPreviewKeyEvent false
                }
                scope.launch { scroll.scrollToItem(next.coerceIn(0, remaining - 1)) }
                true
            }.focusable(), state = scroll) {
                items(remaining) { row ->
                    val index = first + row
                    val source = remember { MutableInteractionSource() }
                    val action = if (onMemberClick == null) Modifier else Modifier.controlFrame(source)
                        .clickable(source, null, role = Role.Button) {
                            close()
                            onMemberClick(index)
                        }
                    Row(Modifier.fillMaxWidth().then(action).padding(horizontal = 7.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        GroupFace(names[index], index, 24.dp, avatar, Modifier.clearAndSetSemantics {})
                        PaneText(names[index], maxLines = 1)
                    }
                }
            }
        }
        LaunchedEffect(open) { if (open) list.requestFocus() }
    }
}

private val memberTones = listOf(Color(0xffd48348), Color(0xff8663d2), Color(0xff518bcf), Color(0xffc76085))

@Composable
private fun GroupFace(
    name: String, index: Int, size: Dp, avatar: (@Composable BoxScope.(Int) -> Unit)?, modifier: Modifier,
) {
    val colors = LocalPaneColors.current
    val tone = index % (memberTones.size + 1)
    if (avatar != null) {
        PaneAvatar(name, modifier, size) { avatar(index) }
    } else if (tone == 0) {
        PaneAvatar(name, modifier, size)
    } else {
        val hue = memberTones[tone - 1]
        CompositionLocalProvider(LocalPaneColors provides colors.copy(
            tint = lerp(colors.surface, hue, .22f), accent = lerp(colors.ink, hue, .42f)
        )) {
            PaneAvatar(name, modifier, size)
        }
    }
}
