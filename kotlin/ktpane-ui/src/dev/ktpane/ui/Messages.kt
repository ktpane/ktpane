package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The host decides how to inspect or remove the attachment. This view never reads a path. */
@Composable
fun PaneAttachment(
    name: String,
    modifier: Modifier = Modifier,
    detail: String = "",
    enabled: Boolean = true,
    onRemove: (() -> Unit)? = null,
    removeLabel: String = "移除",
    onOpen: () -> Unit,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    Row(modifier.fillMaxWidth().border(1.dp, colors.line, RoundedCornerShape(metrics.radius)).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).controlFrame(source, enabled)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onOpen)
            .padding(metrics.gap), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
            val extension = name.substringAfterLast('.', "").take(4).uppercase()
            if (extension.isNotEmpty()) PaneBadge(extension)
            Column(Modifier.weight(1f)) {
                PaneText(name, weight = FontWeight.Medium, maxLines = 1)
                if (detail.isNotEmpty()) PaneText(detail, color = colors.muted, size = metrics.caption, maxLines = 1)
            }
        }
        if (onRemove != null) PaneButton(removeLabel, enabled = enabled, style = PaneButtonStyle.Quiet, onClick = onRemove)
    }
}

/** Plain, selectable text. Callers choose whether to show an excerpt or the full content. */
@Composable
fun PaneBubble(
    text: String,
    modifier: Modifier = Modifier,
    outgoing: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
) {
    require(maxLines > 0)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Box(modifier.fillMaxWidth(), contentAlignment = if (outgoing) Alignment.TopEnd else Alignment.TopStart) {
        SelectionContainer {
            val radius = metrics.radius + 6.dp
            val corners = RoundedCornerShape(
                topStart = if (outgoing) radius else 3.dp, topEnd = if (outgoing) 3.dp else radius,
                bottomStart = radius, bottomEnd = radius)
            Box(Modifier.widthIn(max = 480.dp).background(if (outgoing) colors.tint else colors.canvas, corners)
                .padding(horizontal = metrics.gap + 6.dp, vertical = metrics.gap + 2.dp)) {
                PaneText(text, color = colors.ink, maxLines = maxLines)
            }
        }
    }
}

/** The author, timestamp and actions are supplied by the application. */
@Composable
fun PaneMessage(
    author: String,
    text: String,
    modifier: Modifier = Modifier,
    outgoing: Boolean = false,
    metadata: String = "",
    actions: @Composable () -> Unit = {},
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Column(modifier.fillMaxWidth(), horizontalAlignment = if (outgoing) Alignment.End else Alignment.Start) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(metrics.gap),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            PaneText(author, size = metrics.caption, weight = FontWeight.Bold)
            if (metadata.isNotEmpty()) PaneText(metadata, color = colors.muted, size = metrics.caption)
        }
        PaneBubble(text, Modifier.padding(top = 5.dp), outgoing)
        actions()
    }
}

/** Items are chronological. A new tail key follows the latest item only when followLatest is true. */
@Composable
fun <T> PaneMessageScroller(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    followLatest: Boolean = true,
    latestLabel: String = "跳到最新",
    emptyText: String = "暂无消息",
    content: @Composable (T) -> Unit,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val scope = rememberCoroutineScope()
    val source = remember { MutableInteractionSource() }
    val tail = if (items.isNotEmpty()) key(items.last()) else null
    val reduce = paneReduceMotion()
    suspend fun last(animate: Boolean = false) {
        if (items.isEmpty()) return
        if (animate && !reduce) state.animateScrollToItem(items.lastIndex)
        else state.scrollToItem(items.lastIndex)
        // The last bubble may itself be taller than the viewport.
        val finalItem = state.layoutInfo.visibleItemsInfo.lastOrNull()
        if (finalItem?.index == items.lastIndex) state.scrollBy(finalItem.size.toFloat())
    }
    LaunchedEffect(state, followLatest, tail) {
        if (followLatest) last()
    }
    Column(modifier.heightIn(max = 274.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        if (items.isEmpty()) {
            PaneText(emptyText, Modifier.padding(metrics.gap), color = colors.muted)
        } else {
            PaneList(items, key, Modifier.weight(1f).fillMaxWidth().controlFrame(source)
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    val size = state.layoutInfo.viewportSize.height.toFloat()
                    when (e.key) {
                        Key.MoveHome -> scope.launch { state.scrollToItem(0) }
                        Key.MoveEnd -> scope.launch { last() }
                        Key.PageUp -> scope.launch { state.scrollBy(-size) }
                        Key.PageDown -> scope.launch { state.scrollBy(size) }
                        else -> return@onKeyEvent false
                    }
                    true
                }.focusable(interactionSource = source).padding(6.dp), spacing = metrics.gap,
                state = state, content = content)
            PaneButton(latestLabel, Modifier.align(Alignment.End), enabled = state.canScrollForward,
                style = PaneButtonStyle.Secondary) { scope.launch { last(animate = true) } }
        }
    }
}

/** The caller owns the draft. Submitting does not clear the text or make a network request. */
@Composable
fun PanePrompt(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "输入消息",
    submitLabel: String = "提交",
    maxLength: Int = 2000,
    enabled: Boolean = true,
    onSubmit: (String) -> Unit,
) {
    require(maxLength > 0)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(metrics.radius)
    val count = state.text.length
    fun canSubmit() = enabled && state.composition == null && state.text.isNotBlank() && state.text.length <= maxLength
    fun submit() {
        if (canSubmit() && !state.isComposing()) onSubmit(state.text.toString())
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        PaneEditor(state = state, enabled = enabled, interactionSource = source,
            textStyle = LocalTextStyle.current.copy(color = colors.ink),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 5),
            onSubmit = ::submit,
            modifier = Modifier.fillMaxWidth().border(1.dp, if (count > maxLength) colors.danger else colors.line, shape)
                .controlFrame(source, enabled).pointerHoverIcon(PointerIcon.Text)
                .semantics {
                    contentDescription = placeholder
                    if (count > maxLength) error("$count / $maxLength")
                }
                .padding(metrics.gap + 4.dp),
            decorator = { field ->
                Box {
                    if (state.text.isEmpty()) PaneText(placeholder, color = colors.muted, maxLines = 1)
                    field()
                }
            })
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText("$count / $maxLength", Modifier.weight(1f),
                color = if (count > maxLength) colors.danger else colors.muted, size = metrics.caption)
            PaneButton(submitLabel, enabled = canSubmit()) { submit() }
        }
    }
}

/** Selections are indices in options. A single-choice question replaces the previous answer. */
@Composable
fun PaneQuestionnaire(
    question: String,
    options: List<String>,
    selected: Set<Int>,
    onSelectionChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    minAnswers: Int = 1,
    maxAnswers: Int = 1,
    enabled: Boolean = true,
    submitLabel: String = "确认",
    onSubmit: (Set<Int>) -> Unit,
) {
    require(maxAnswers in 1..options.size && minAnswers in 0..maxAnswers)
    require(selected.all { it in options.indices })
    val colors = LocalPaneColors.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaneText(question, weight = FontWeight.Medium)
        options.forEachIndexed { index, label ->
            val checked = index in selected
            if (maxAnswers == 1) {
                val source = remember { MutableInteractionSource() }
                Row(Modifier.fillMaxWidth().controlFrame(source, enabled, checked)
                    .selectable(checked, source, indication = null, enabled = enabled, role = Role.RadioButton) {
                        onSelectionChange(if (checked && minAnswers == 0) emptySet() else setOf(index))
                    }.padding(LocalPaneMetrics.current.gap), verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(16.dp)) {
                        drawCircle(if (checked) colors.accent else colors.muted,
                            radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                        if (checked) drawCircle(colors.accent, radius = size.minDimension / 4)
                    }
                    PaneText(label, Modifier.padding(start = 10.dp))
                }
            } else {
                PaneCheckbox(checked, label, Modifier.fillMaxWidth(),
                    enabled = enabled && (checked || selected.size < maxAnswers)) {
                    onSelectionChange(if (it) selected + index else selected - index)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText("${selected.size} / $maxAnswers", Modifier.weight(1f), color = colors.muted,
                size = LocalPaneMetrics.current.caption)
            PaneButton(submitLabel, enabled = enabled && selected.size in minAnswers..maxAnswers) {
                onSubmit(selected.toSet())
            }
        }
    }
}

@Immutable
data class PaneTraceStep(val title: String, val detail: String, val status: String = "", val failed: Boolean = false)

/** Display application-provided progress and output. No work starts when the view is opened. */
@Composable
fun PaneTrace(
    steps: List<PaneTraceStep>,
    expanded: Set<Int>,
    modifier: Modifier = Modifier,
    onExpandedChange: (Set<Int>) -> Unit,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { index, step ->
            val open = index in expanded
            val source = remember { MutableInteractionSource() }
            fun toggle() = onExpandedChange(if (open) expanded - index else expanded + index)
            Row(Modifier.fillMaxWidth().controlFrame(source, selected = open)
                .semantics {
                    if (open) collapse { toggle(); true } else expand { toggle(); true }
                }.clickable(source, indication = null, role = Role.Button, onClick = ::toggle)
                .padding(metrics.gap), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
                PaneText((index + 1).toString(), color = colors.muted, size = metrics.caption)
                PaneText(step.title, Modifier.weight(1f), weight = FontWeight.Medium)
                if (step.status.isNotEmpty()) PaneText(step.status, Modifier.widthIn(max = 92.dp),
                    color = if (step.failed) colors.danger else colors.muted, size = metrics.caption)
                PaneText(if (open) "−" else "+", color = colors.muted)
            }
            DisclosureBody(open) {
                SelectionContainer {
                    PaneText(step.detail, Modifier.padding(start = 26.dp, end = 8.dp, bottom = 8.dp),
                        color = colors.muted)
                }
            }
        }
    }
}

@Immutable
data class PaneCitation(val title: String, val excerpt: String, val location: String = "")

/** Source excerpts stay local. A null index collapses the current citation. */
@Composable
fun PaneCitations(
    sources: List<PaneCitation>,
    selected: Int?,
    modifier: Modifier = Modifier,
    onSelect: (Int?) -> Unit,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            sources.forEachIndexed { index, source ->
                val active = index == selected
                val interaction = remember { MutableInteractionSource() }
                Box(Modifier.controlFrame(interaction, selected = active)
                    .border(1.dp, if (active) colors.accent else colors.line, RoundedCornerShape(metrics.radius))
                    .semantics { contentDescription = source.title }
                    .selectable(active, interaction, null, role = Role.Button) { onSelect(if (active) null else index) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)) {
                    PaneText("[${index + 1}]", color = if (active) colors.accent else colors.ink)
                }
            }
        }
        selected?.let { sources.getOrNull(it) }?.let { source ->
            key(source) {
                PaneCard(Modifier.fillMaxWidth().overlayEntrance(), padding = 12.dp) {
                    PaneText(source.title, weight = FontWeight.Medium)
                    if (source.location.isNotEmpty()) PaneText(source.location,
                        color = colors.muted, size = metrics.caption)
                    SelectionContainer {
                        PaneText(source.excerpt, Modifier.padding(top = metrics.gap))
                    }
                }
            }
        }
    }
}

/** Zero means unrated. Arrow keys move the rating, Home and End choose the ends. */
@Composable
fun PaneRating(
    value: Int,
    modifier: Modifier = Modifier,
    max: Int = 5,
    enabled: Boolean = true,
    label: String = "评分",
    onChange: (Int) -> Unit,
) {
    require(max in 1..10 && value in 0..max)
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    Row(modifier.widthIn(max = 40.dp * max).fillMaxWidth()
        .controlFrame(source, enabled).semantics {
            contentDescription = label
            stateDescription = "$value / $max"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..max.toFloat(), max - 1)
            if (enabled) setProgress { onChange(it.toInt().coerceIn(0, max)); true } else disabled()
        }.onPreviewKeyEvent { e ->
            if (!enabled || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val next = when (e.key) {
                Key.DirectionLeft, Key.DirectionDown -> value - 1
                Key.DirectionRight, Key.DirectionUp -> value + 1
                Key.MoveHome -> 0
                Key.MoveEnd -> max
                else -> return@onPreviewKeyEvent false
            }
            onChange(next.coerceIn(0, max))
            true
        }.focusable(enabled, source)) {
        val reduced = paneReduceMotion()
        for (n in 1..max) {
            val starSource = remember { MutableInteractionSource() }
            val hovered by starSource.collectIsHoveredAsState()
            val lift = selectionProgress(hovered && enabled && !reduced)
            Box(Modifier.weight(1f).height(38.dp).focusProperties { canFocus = false }
                .semantics { contentDescription = "$label $n" }
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .clickable(starSource, null, enabled, role = Role.Button) { onChange(n) }
                .padding(2.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(26.dp).graphicsLayer { scaleX = 1f + .12f * lift; scaleY = scaleX }) {
                    val star = Path()
                    for (i in 0 until 10) {
                        val a = i * PI / 5 - PI / 2
                        val radius = size.minDimension * if (i % 2 == 0) .46f else .22f
                        val x = center.x + radius * cos(a).toFloat()
                        val y = center.y + radius * sin(a).toFloat()
                        if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
                    }
                    star.close()
                    if (n <= value) drawPath(star, colors.accent)
                    else drawPath(star, if (hovered && enabled) colors.accent else colors.muted,
                        style = Stroke(1.4.dp.toPx()))
                }
            }
        }
    }
}

/** The reader's intent, kept outside the scrolling surface to survive a route change. */
@Stable
class PaneReadingState(followInitially: Boolean = true) {
    var following by mutableStateOf(followInitially)
        private set
    fun follow() { following = true }
    fun pause() { following = false }
}

/**
 * A bounded conversation viewport. Measure the bottom of the rendered tail,
 * including an item taller than the viewport, even when its key never changes.
 */
@Composable
fun <T> PaneMessageScroller(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    reading: PaneReadingState,
    latestLabel: String = "回到底部",
    emptyText: String = "暂无消息",
    content: @Composable (T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val interaction = remember { MutableInteractionSource() }
    val observer = remember(state, reading) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && state.canScrollBackward)
                    reading.pause()
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Programmatic anchor restoration or a content shrink is not
                // a new request from the reader to follow future messages.
                if (source == NestedScrollSource.UserInput && consumed.y < 0f && !state.canScrollForward)
                    reading.follow()
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(state, reading) {
        snapshotFlow {
            if (!reading.following) return@snapshotFlow null
            val view = state.layoutInfo
            val tail = view.visibleItemsInfo.lastOrNull() ?: return@snapshotFlow null
            val end = view.totalItemsCount - 1
            val gap = tail.offset + tail.size - view.viewportEndOffset
            when {
                tail.index < end -> end to null
                gap > 0 -> end to gap
                else -> null
            }
        }.collect { target ->
            if (target == null || !reading.following) return@collect
            val (index, distance) = target
            if (distance == null) state.scrollToItem(index)
            else state.scrollBy(distance.toFloat())
        }
    }
    Box(modifier.fillMaxWidth()) {
        if (items.isEmpty()) PaneText(emptyText, Modifier.align(Alignment.Center), color = LocalPaneColors.current.muted)
        else PaneList(items, key, Modifier.fillMaxSize().nestedScroll(observer)
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.MoveEnd -> reading.follow()
                    Key.MoveHome -> {
                        reading.pause()
                        scope.launch { state.scrollToItem(0) }
                    }
                    Key.PageUp, Key.PageDown -> {
                        reading.pause()
                        val direction = if (event.key == Key.PageDown) 1f else -1f
                        scope.launch {
                            state.scrollBy(state.layoutInfo.viewportSize.height * direction)
                            if (!state.canScrollForward) reading.follow()
                        }
                    }
                    else -> return@onKeyEvent false
                }
                true
            }.focusable(interactionSource = interaction), state = state, content = content)
        if (!reading.following && state.canScrollForward) {
            PaneButton(latestLabel, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                style = PaneButtonStyle.Secondary) { reading.follow() }
        }
    }
}
