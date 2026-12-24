package dev.ktpane.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates focus restoration across nested and rapidly toggled overlays.
 * A departing overlay never pulls focus away from a newer open overlay or a user click.
 */
internal object OverlayFocusCoordinator {
    private var epoch = 0L
    private val mounted = mutableMapOf<Any, Long>()
    private val suppressed = mutableSetOf<Any>()

    fun opened(token: Any) {
        mounted[token] = ++epoch
        suppressed.remove(token)
    }

    fun suppress(token: Any) { suppressed.add(token) }

    fun remove(token: Any) {
        mounted.remove(token)
        suppressed.remove(token)
    }

    fun shouldRestore(token: Any): Boolean {
        val mine = mounted[token] ?: 0L
        val newerPresent = mounted.values.any { it > mine }
        mounted.remove(token)
        val skip = suppressed.remove(token)
        return !skip && !newerPresent && mine > 0L
    }
}

/**
 * Close-at-most-once guard per open cycle. Escape, close buttons and scrim clicks
 * share one callback so a single gesture never double-fires dismissal.
 */
@Composable
internal fun rememberModalDismiss(open: Boolean, onDismissRequest: () -> Unit): () -> Unit {
    var guard by remember { mutableStateOf(false) }
    var previousOpen by remember { mutableStateOf(open) }
    if (open != previousOpen) {
        previousOpen = open
        if (open) guard = false
    }
    val callback by rememberUpdatedState(onDismissRequest)
    return {
        if (open && !guard) {
            guard = true
            callback()
        }
    }
}

internal fun Modifier.modalScrim(progress: State<Float>, open: Boolean): Modifier =
    overlayInput(open).drawBehind { drawRect(Color.Black.copy(alpha = .36f * progress.value)) }

internal fun Modifier.modalEscape(dismiss: () -> Unit): Modifier = onKeyEvent { event ->
    if (event.isPaneEscape()) {
        dismiss()
        true
    } else false
}

internal fun Modifier.outsideModalDismiss(dismiss: () -> Unit): Modifier =
    clearAndSetSemantics {}.focusProperties { canFocus = false }.clickable(onClick = dismiss)

/**
 * Own the overlay until its exit is complete. Reversing direction cancels the
 * previous coroutine, so an interrupted exit neither disposes nor steals focus.
 * Read the returned value in the drawing layer to keep layout and IME stable.
 */
@Composable
internal fun overlayProgress(
    open: Boolean,
    returnFocus: FocusRequester?,
    duration: Int = PaneMotion.Overlay,
    minExitFrames: Int = 1,
    focusToken: Any = remember { Any() },
): State<Float>? {
    val reduced = paneReduceMotion()
    val restore by rememberUpdatedState(returnFocus)
    var mounted by remember { mutableStateOf(open) }
    val progress = remember { Animatable(if (open && reduced) 1f else 0f) }
    DisposableEffect(focusToken) {
        if (open) OverlayFocusCoordinator.opened(focusToken)
        onDispose { OverlayFocusCoordinator.remove(focusToken) }
    }
    LaunchedEffect(open, reduced, duration, minExitFrames) {
        if (open) {
            OverlayFocusCoordinator.opened(focusToken)
            mounted = true
            val destination = if (open) 1f else 0f
            if (reduced || duration <= 0) progress.snapTo(destination)
            else progress.animateTo(destination, tween(if (open) duration else duration * 3 / 4))
        } else if (mounted) {
            val destination = 0f
            if (reduced || duration <= 0) progress.snapTo(destination)
            else if (minExitFrames > 1) {
                // A long IME/layout frame can otherwise consume the entire short
                // exit tween. Bound visual progress only. Semantics and input are
                // already disabled by overlayInput, and reopening cancels this job.
                val start = progress.value
                val exitNanos = duration * 750_000L
                val step = (exitNanos / minExitFrames).coerceAtLeast(1L)
                var elapsed = 0L
                var previous = withFrameNanos { it }
                while (start > 0f && elapsed < exitNanos) {
                    val now = withFrameNanos { it }
                    elapsed = (elapsed + (now - previous).coerceIn(0L, step)).coerceAtMost(exitNanos)
                    previous = now
                    progress.snapTo(start * (1f - elapsed.toFloat() / exitNanos))
                }
            } else progress.animateTo(destination, tween(duration * 3 / 4))
            val shouldRestore = OverlayFocusCoordinator.shouldRestore(focusToken)
            mounted = false
            if (shouldRestore) {
                // Let the dialog layer detach before focusing the original window.
                withFrameNanos { }
                val target = restore
                if (target != null) try { target.requestFocus() } catch (_: IllegalStateException) { }
            }
        }
    }
    if (!open && (!mounted || reduced)) return null
    return if (reduced) rememberUpdatedState(1f) else progress.asState()
}

// Ignore new gestures on the departing panel. In particular a second click on
// a destructive action must not reach the callback during the exit transition.
internal fun Modifier.overlayInput(open: Boolean): Modifier =
    if (open) this else clearAndSetSemantics {}.onPreviewKeyEvent { true }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }

// Skiko's default dialog transform would scale the entire window as well as
// the travelling panel. The caller animates the scrim and surface together.
@OptIn(ExperimentalComposeUiApi::class)
internal fun panelDialogProperties() = DialogProperties(
    usePlatformDefaultWidth = false, scrimColor = Color.Transparent, animateTransition = false
)

@Composable
internal fun PanelHeading(
    title: String,
    closeLabel: String,
    close: FocusRequester,
    onDismissRequest: () -> Unit,
    description: String = "",
    icon: ImageVector? = null,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(metrics.gap + 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Box(Modifier.size(36.dp).background(colors.tint, RoundedCornerShape(metrics.radius)),
                contentAlignment = Alignment.Center) {
                PaneIcon(icon, tint = colors.accent)
            }
        }
        Column(Modifier.weight(1f)) {
            PaneText(title, Modifier.semantics { heading() }, size = 17.sp, weight = FontWeight.SemiBold, maxLines = 2)
            if (description.isNotBlank()) {
                PaneText(description, color = colors.muted, size = metrics.caption, maxLines = 2)
            }
        }
        // Focus lands here on open. Avoid a tooltip that would cover options
        // or consume the first Escape while the user is reading.
        Box(Modifier.size(36.dp).focusRequester(close).controlFrame(source)
            .semantics { contentDescription = closeLabel }
            .clickable(source, null, role = Role.Button, onClick = onDismissRequest),
            contentAlignment = Alignment.Center) {
            PaneIcon(PaneIcons.Close, size = 18.dp, tint = colors.muted)
        }
    }
}

@Composable
internal fun Modifier.popupMotion(open: Boolean, progress: State<Float>, elevation: Dp = 6.dp): Modifier =
    overlayInput(open).graphicsLayer {
        val fraction = progress.value
        alpha = fraction
        scaleX = .975f + fraction * .025f
        scaleY = scaleX
        translationY = 5.dp.toPx() * (1f - fraction)
    }.shadow(elevation, RoundedCornerShape(LocalPaneMetrics.current.radius + 4.dp), clip = false)

/** Draw-only entrance. Content is mounted immediately so keyboard focus and IME stay intact. */
@Composable
internal fun Modifier.overlayEntrance(elevation: Dp = 0.dp): Modifier {
    val reduce = paneReduceMotion()
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(reduce) {
        if (reduce) progress.snapTo(1f) else progress.animateTo(1f, tween(PaneMotion.Hover))
    }
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius + 4.dp)
    return graphicsLayer {
        val amount = if (reduce) 0f else 1f - progress.value
        alpha = 1f - .55f * amount
        translationY = 4.dp.toPx() * amount
        scaleX = 1f - .012f * amount
        scaleY = scaleX
    }.then(if (elevation > 0.dp) Modifier.shadow(elevation, shape, clip = false) else Modifier)
}

private class NextToAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.left
            else anchorBounds.right - popupContentSize.width
        val below = anchorBounds.bottom + gap
        val above = anchorBounds.top - gap
        val roomBelow = windowSize.height - below
        val y = if (roomBelow >= popupContentSize.height || roomBelow >= above) below
            else above - popupContentSize.height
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
    val optionKeys = remember(options) { itemKeys(options) }
    val scope = rememberGroupFocusScope()
    val uiScope = rememberCoroutineScope()
    val focusToken = remember { Any() }
    val density = LocalDensity.current
    val progress = overlayProgress(expanded, trigger.takeIf { enabled }, PaneMotion.Selection, focusToken = focusToken)
    fun close(restore: Boolean = true) {
        if (!restore) OverlayFocusCoordinator.suppress(focusToken)
        expanded = false
    }
    Box(modifier.onSizeChanged { width = it.width }) {
        val colors = LocalPaneColors.current
        val source = remember { MutableInteractionSource() }
        val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
        Row(Modifier.fillMaxWidth().focusRequester(trigger)
            .semantics { contentDescription = options[selected] }
            .onPreviewKeyEvent {
                if (enabled && it.isPaneKeyDown() &&
                    (it.key == Key.DirectionDown || it.key == Key.DirectionUp)) {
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
            val rotation = selectionProgress(expanded)
            Canvas(Modifier.size(11.dp, 7.dp).graphicsLayer { rotationZ = 180f * rotation }) {
                val joint = androidx.compose.ui.geometry.Offset(size.width / 2, size.height - 1f)
                drawLine(colors.muted, androidx.compose.ui.geometry.Offset.Zero, joint, 1.5.dp.toPx())
                drawLine(colors.muted, joint, androidx.compose.ui.geometry.Offset(size.width, 0f), 1.5.dp.toPx())
            }
        }
        if (progress != null && enabled) {
            Popup(nextToAnchor(), onDismissRequest = { close(restore = false) }, properties = PopupProperties(focusable = true)) {
                val scroll = rememberLazyListState()
                var focusedIndex by remember { mutableIntStateOf(-1) }
                suspend fun focusOption(index: Int) {
                    val key = optionKeys.getOrNull(index) ?: return
                    val info = scroll.layoutInfo
                    val visible = info.visibleItemsInfo.find { it.index == index }
                    if (visible == null || visible.offset < info.viewportStartOffset ||
                        visible.offset + visible.size > info.viewportEndOffset
                    ) {
                        scroll.scrollToItem(index)
                    }
                    repeat(8) {
                        if (scope.request(key)) return
                        withFrameNanos { }
                    }
                }
                PaneCard(Modifier.width(with(density) { width.toDp() }).heightIn(max = 240.dp)
                    .popupMotion(expanded, progress, 5.dp)
                    .onPreviewKeyEvent { event ->
                        if (!event.isPaneKeyDown()) return@onPreviewKeyEvent false
                        val size = options.size
                        if (size == 0) return@onPreviewKeyEvent false
                        val cur = focusedIndex.takeIf { it in 0 until size } ?: selected
                        val next = when (event.key) {
                            Key.DirectionUp -> (cur - 1).mod(size)
                            Key.DirectionDown -> (cur + 1).mod(size)
                            Key.MoveHome -> 0
                            Key.MoveEnd -> size - 1
                            else -> return@onPreviewKeyEvent false
                        }
                        if (next != cur) uiScope.launch { focusOption(next) }
                        true
                    }, padding = 4.dp) {
                    PaneList(options.indices.toList(), key = { it }, state = scroll,
                        spacing = 2.dp, modifier = Modifier.fillMaxWidth()) { index ->
                        val option = options[index]
                        val itemKey = optionKeys[index]
                        key(itemKey) {
                            PaneListItem(option, index == selected,
                                Modifier.groupItemFocus(scope, itemKey)
                                    .moveInGroup(scope, optionKeys, itemKey, vertical = true)
                                    .onFocusChanged { if (it.isFocused) focusedIndex = index }
                                    .onPreviewKeyEvent { key ->
                                        if (!key.isPaneKeyDown()) return@onPreviewKeyEvent false
                                        when (key.key) {
                                            Key.Escape -> { close(); true }
                                            Key.Tab -> { close(restore = false); false }
                                            else -> false
                                        }
                                    }) {
                                close()
                                onSelect(index)
                            }
                        }
                    }
                }
                LaunchedEffect(expanded, selected) {
                    if (expanded && optionKeys.getOrNull(selected) != null) focusOption(selected)
                }
                LaunchedEffect(focusedIndex) {
                    if (focusedIndex >= 0) {
                        val info = scroll.layoutInfo
                        val item = info.visibleItemsInfo.find { it.index == focusedIndex }
                        if (item == null || item.offset < info.viewportStartOffset || item.offset + item.size > info.viewportEndOffset) {
                            scroll.scrollToItem(focusedIndex)
                        }
                    }
                }
            }
        }
    }
}

/** Shared hover/focus hint timing and Escape suppression for tooltips and hover cards. */
internal class PaneHoverHintState(val delayMillis: Long, val closeDelayMillis: Long) {
    var triggerHovered by mutableStateOf(false)
    var contentHovered by mutableStateOf(false)
    var focused by mutableStateOf(false)
    var shown by mutableStateOf(false)
    var suppressed by mutableStateOf(false)
    val active: Boolean get() = triggerHovered || focused || contentHovered

    /** Consume Escape only while the hint is visible; pending timers and dismissed hints pass through. */
    fun escape(): Boolean {
        if (!shown) return false
        shown = false
        suppressed = true
        return true
    }

    fun press() {
        shown = false
        suppressed = true
    }
}

@Composable
internal fun rememberPaneHoverHint(
    delayMillis: Long,
    closeDelayMillis: Long = 0L,
): PaneHoverHintState {
    val state = remember(delayMillis, closeDelayMillis) { PaneHoverHintState(delayMillis, closeDelayMillis) }
    LaunchedEffect(state.active, state.suppressed, state.shown) {
        if (state.active) {
            if (!state.suppressed && !state.shown) {
                delay(state.delayMillis)
                state.shown = true
            }
        } else {
            if (state.closeDelayMillis > 0) delay(state.closeDelayMillis)
            state.shown = false
            state.suppressed = false
        }
    }
    return state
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
    val hint = rememberPaneHoverHint(400)
    LaunchedEffect(hovered, focused) {
        hint.triggerHovered = hovered
        hint.focused = focused
    }
    // A modal keeps the trigger's focus in the parent window. Suppress the
    // trigger's tooltip before a press or key opens another layer over it.
    Box(modifier.hoverable(source).onFocusChanged { focused = it.hasFocus }
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) {
                        hint.press()
                    }
                }
            }
        }
        .onPreviewKeyEvent { event ->
            if (!event.isPaneKeyDown()) return@onPreviewKeyEvent false
            when (event.key) {
                Key.Escape -> hint.escape()
                Key.Enter, Key.NumPadEnter, Key.Spacebar -> { hint.press(); false }
                else -> false
            }
        }) {
        content()
        if (hint.shown) Popup(nextToAnchor()) {
            val colors = LocalPaneColors.current
            Box(Modifier.widthIn(max = 300.dp).overlayEntrance().background(colors.ink, RoundedCornerShape(7.dp))
                .padding(horizontal = 12.dp, vertical = (LocalPaneMetrics.current.gap - 1.dp).coerceAtLeast(0.dp))) {
                PaneText(text, color = colors.surface, size = 13.sp)
            }
        }
    }
}

/** Keep this call composed while toggling [open] to restore focus after the exit. */
@Composable
fun PaneDialog(
    open: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    returnFocus: FocusRequester? = null,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = overlayProgress(open, returnFocus, PaneMotion.Expand) ?: return
    DialogSurface(open, title, onDismissRequest, progress, actions, content)
}

/** Compatibility overload for dialogs whose caller conditionally mounts them. */
@Composable
fun PaneDialog(
    title: String,
    onDismissRequest: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    DialogSurface(true, title, onDismissRequest, null, actions, content)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DialogSurface(
    open: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    progress: State<Float>?,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dismiss = rememberModalDismiss(open, onDismissRequest)
    // Conditional callers dispose their content on close. Let Skiko animate
    // the retained layer in that case, and never apply both transformations.
    val animateLayer = progress == null && !paneReduceMotion()
    val properties = DialogProperties(
        animateTransition = animateLayer,
        scrimColor = Color.Black.copy(alpha = .36f * (progress?.value ?: 1f))
    )
    Dialog(onDismissRequest = dismiss, properties = properties) {
        // A close request can originate outside the WebView. Give the modal
        // a neutral focus target so Enter never defaults to a destructive action.
        val focus = remember { FocusRequester() }
        val metrics = LocalPaneMetrics.current
        val colors = LocalPaneColors.current
        val padding = metrics.inset
        PaneCard(Modifier.widthIn(max = 420.dp).fillMaxWidth().overlayInput(open)
            .graphicsLayer {
                val fraction = progress?.value ?: 1f
                alpha = fraction
                translationY = 12.dp.toPx() * (1f - fraction)
                scaleX = .965f + fraction * .035f
                scaleY = scaleX
            }
            .shadow(12.dp, RoundedCornerShape(metrics.radius + 4.dp), clip = false)
            .semantics { paneTitle = title }
            .modalEscape(dismiss)
            .focusRequester(focus).focusable(), padding = 0.dp) {
            PaneText(title, Modifier.semantics { heading() }.padding(start = padding, top = padding, end = padding),
                size = (metrics.body.value + 5f).sp, weight = FontWeight.SemiBold, maxLines = 2)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(start = padding, top = metrics.gap + 2.dp, end = padding, bottom = padding), content = content)
            Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(Modifier.fillMaxWidth().background(colors.canvas)
                .padding(horizontal = padding, vertical = metrics.gap + 4.dp),
                horizontalArrangement = Arrangement.spacedBy(metrics.gap, Alignment.End), content = actions)
        }
        LaunchedEffect(open) { if (open) focus.requestFocus() }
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
    Box(modifier.widthIn(max = 420.dp).overlayEntrance(5.dp).background(colors.ink, RoundedCornerShape(10.dp))
        .semantics { liveRegion = LiveRegionMode.Polite }
        .clickable(onClick = state::dismiss).padding(horizontal = 18.dp, vertical = 11.dp)) {
        PaneText(message, color = colors.surface, maxLines = 3)
    }
}
