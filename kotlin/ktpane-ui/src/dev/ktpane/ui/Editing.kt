package dev.ktpane.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private fun <T> selectVisible(
    rows: List<T>, selected: Set<T>, start: Int, end: Int, extend: Boolean, additive: Boolean,
): Set<T> {
    val item = rows[end]
    if (!extend && additive) return if (item in selected) selected - item else selected + item
    val keep = if (additive) selected else selected - rows.toSet()
    return if (extend) keep + rows.subList(minOf(start, end), maxOf(start, end) + 1) else keep + item
}

/**
 * Pass visible, unique keys in display order. Changing the filter resets the range anchor.
 * Only the caller can discard keys outside the visible list, e.g. after deleting records.
 */
@Composable
fun <T> PaneSelectionMode(
    items: List<T>,
    selected: Set<T>,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
    enabled: Boolean = true,
    emptyText: String = "没有匹配项",
    onSelectionChange: (Set<T>) -> Unit,
) {
    val rows = items.toList()
    require(rows.toSet().size == rows.size) { "PaneSelectionMode requires unique items" }
    val focus = remember(rows) { rows.map { FocusRequester() } }
    var anchor by remember(rows) { mutableIntStateOf(-1) }
    val colors = LocalPaneColors.current
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    fun select(index: Int, extend: Boolean, additive: Boolean, from: Int = index) {
        if (!extend || anchor !in rows.indices) anchor = if (extend) from else index
        onSelectionChange(selectVisible(rows, selected, anchor, index, extend, additive))
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (rows.isEmpty()) PaneText(emptyText, color = colors.muted)
        rows.forEachIndexed { index, item ->
            key(item) {
                val checked = item in selected
                var extend by remember { mutableStateOf(false) }
                var additive by remember { mutableStateOf(false) }
                val target = Modifier.fillMaxWidth()
                    .then(if (checked) Modifier.background(colors.tint, shape) else Modifier)
                    .focusRequester(focus[index])
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            val mods = currentEvent.keyboardModifiers
                            extend = mods.isShiftPressed
                            additive = mods.isCtrlPressed || mods.isMetaPressed
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val toggle = event.isCtrlPressed || event.isMetaPressed
                        when (event.key) {
                            Key.A -> if (toggle) onSelectionChange(selected + rows) else return@onPreviewKeyEvent false
                            Key.Escape -> {
                                anchor = -1
                                onSelectionChange(selected - rows.toSet())
                            }
                            Key.Spacebar, Key.Enter, Key.NumPadEnter ->
                                select(index, event.isShiftPressed, toggle || event.key == Key.Spacebar && !event.isShiftPressed)
                            else -> {
                                val next = when (event.key) {
                                    Key.DirectionUp -> (index - 1).coerceAtLeast(0)
                                    Key.DirectionDown -> (index + 1).coerceAtMost(rows.lastIndex)
                                    Key.MoveHome -> 0
                                    Key.MoveEnd -> rows.lastIndex
                                    else -> return@onPreviewKeyEvent false
                                }
                                focus[next].requestFocus()
                                if (event.isShiftPressed) select(next, true, toggle, index)
                                else anchor = next
                            }
                        }
                        true
                    }
                PaneCheckbox(checked, label(item), target, enabled) {
                    focus[index].requestFocus()
                    select(index, extend, additive)
                    extend = false
                    additive = false
                }
            }
        }
    }
}

const val PaneTagSeparators = ",，;；、\n\r\t"

private data class TagBatch(val values: List<String>, val duplicates: List<String>)

private fun parseTags(tags: List<String>, text: String, separators: String): TagBatch {
    val seen = tags.mapTo(mutableSetOf()) { it.trim().lowercase() }
    val accepted = mutableListOf<String>()
    val duplicates = mutableSetOf<String>()
    for (part in text.split(*separators.toCharArray())) {
        val tag = part.trim()
        if (tag.isEmpty()) continue
        if (seen.add(tag.lowercase())) accepted.add(tag) else duplicates.add(tag)
    }
    return TagBatch(accepted, duplicates.toList())
}

/** Paste or type delimited tags. The draft remains editable on overflow or during IME composition. */
@Composable
fun PaneTagInput(
    tags: List<String>,
    modifier: Modifier = Modifier,
    draft: TextFieldState = remember { TextFieldState() },
    separators: String = PaneTagSeparators,
    maxTags: Int = Int.MAX_VALUE,
    enabled: Boolean = true,
    placeholder: String = "输入标签",
    addLabel: String = "添加",
    removeLabel: String = "移除",
    duplicateLabel: String = "已忽略重复标签",
    limitLabel: String = "标签数量超过上限",
    onTagsChange: (List<String>) -> Unit,
) {
    require(maxTags >= 0)
    val colors = LocalPaneColors.current
    val gap = LocalPaneMetrics.current.gap
    val source = remember { MutableInteractionSource() }
    val focus = remember { FocusRequester() }
    var notice by remember(draft) { mutableStateOf("") }
    var noticeFor by remember(draft) { mutableStateOf("") }
    fun add() {
        if (!enabled || draft.isPaneComposing) return
        val text = draft.text.toString()
        if (text.isBlank()) return
        val batch = parseTags(tags, text, separators)
        if (batch.values.size > maxTags - tags.size) {
            notice = "$limitLabel · $maxTags"
            noticeFor = text
            return
        }
        if (batch.values.isNotEmpty()) onTagsChange(tags + batch.values)
        notice = if (batch.duplicates.isEmpty()) "" else "$duplicateLabel · ${batch.duplicates.joinToString()}"
        noticeFor = ""
        draft.edit { replace(0, length, "") }
    }
    fun remove(index: Int) {
        notice = ""
        onTagsChange(tags.filterIndexed { i, _ -> i != index })
        focus.requestFocus()
    }
    val text = draft.text.toString()
    val composing = draft.composition != null
    LaunchedEffect(text, composing, enabled, separators) {
        if (!composing && enabled && text == draft.text.toString() && text.any { it in separators }) add()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        TagValues(tags, enabled, removeLabel, ::remove)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            BasicTextField(state = draft, enabled = enabled, interactionSource = source,
                textStyle = LocalTextStyle.current.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 2),
                modifier = Modifier.weight(1f).focusRequester(focus)
                    .onPreviewKeyEvent { event ->
                        if (!enabled || event.type != KeyEventType.KeyDown || draft.isPaneComposing)
                            return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.NumPadEnter -> add()
                            Key.Backspace -> if (draft.text.isEmpty() && tags.isNotEmpty()) remove(tags.lastIndex)
                                else return@onPreviewKeyEvent false
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    }.fieldStyle(source, enabled, placeholder),
                decorator = { field ->
                    Box {
                        if (draft.text.isEmpty()) PaneText(placeholder, color = colors.muted, maxLines = 1)
                        field()
                    }
                })
            PaneButton(addLabel, enabled = enabled && !composing && text.isNotBlank()) {
                add()
                focus.requestFocus()
            }
        }
        if (notice.isNotEmpty() && text == noticeFor && !composing)
            PaneText(notice, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                size = LocalPaneMetrics.current.caption, color = colors.danger, maxLines = 2)
    }
}

@Composable
private fun TagValues(tags: List<String>, enabled: Boolean, removeLabel: String, remove: (Int) -> Unit) {
    if (tags.isEmpty()) return
    val gap = LocalPaneMetrics.current.gap
    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
        tags.forEachIndexed { index, tag ->
            key(tag, index) {
                PaneChip(tag, selected = true, modifier = Modifier.widthIn(max = 220.dp),
                    enabled = enabled, removeLabel = "$removeLabel $tag", onRemove = { remove(index) })
            }
        }
    }
}

/** Single-value requests. The caller owns the confirmed tags and clears the draft after success.
 * Separators stay literal. Neither a rejected request nor Backspace edits the confirmed list. */
@Composable
fun PaneTagInput(
    tags: List<String>,
    draft: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    placeholder: String = "输入标签",
    addLabel: String = "添加",
    removeLabel: String = "移除",
    busyLabel: String = "正在保存",
    canAdd: (String) -> Boolean = { true },
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    val gap = LocalPaneMetrics.current.gap
    val active = enabled && !busy
    val value = draft.text.toString().trim()
    fun permitted(item: String) = active && draft.composition == null && item.isNotEmpty() &&
        tags.none { it.trim().lowercase() == item.lowercase() } && canAdd(item)
    fun submit() {
        val item = draft.text.toString().trim()
        if (!draft.isPaneComposing && permitted(item)) onAdd(item)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            PaneTextField(draft, Modifier.weight(1f).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || !active || draft.isPaneComposing ||
                    (event.key != Key.Enter && event.key != Key.NumPadEnter)) return@onPreviewKeyEvent false
                submit()
                true
            }, placeholder, active)
            PaneIconButton(PaneIcons.Add, addLabel, enabled = permitted(value), busy = busy,
                busyLabel = busyLabel, onClick = ::submit)
        }
        TagValues(tags, active, removeLabel) { index -> onRemove(tags[index]) }
    }
}

private fun <T> movedRow(items: List<T>, from: Int, to: Int): List<T> =
    items.toMutableList().apply { add(to, removeAt(from)) }

/** Reorder a short, unique list. Drag the grip to preview a move and release to commit it once. */
@Composable
fun <T> PaneSortable(
    items: List<T>,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
    enabled: Boolean = true,
    moveUpLabel: String = "上移",
    moveDownLabel: String = "下移",
    onReorder: (List<T>) -> Unit,
) {
    val rows = items.toList()
    require(rows.toSet().size == rows.size) { "PaneSortable requires unique items" }
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val height = (metrics.controlHeight + 6.dp).coerceAtLeast(42.dp)
    val gap = 4.dp
    val step = with(LocalDensity.current) { (height.roundToPx() + gap.roundToPx()).toFloat() }
    val reduce = paneReduceMotion()
    val applyOrder by rememberUpdatedState(onReorder)
    var dragging by remember(rows, enabled) { mutableIntStateOf(-1) }
    var distance by remember(rows, enabled) { mutableFloatStateOf(0f) }
    fun target() = (dragging + (distance / step).roundToInt()).coerceIn(0, rows.lastIndex)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        rows.forEachIndexed { index, item ->
            key(item) {
                val title = label(item)
                val source = remember { MutableInteractionSource() }
                val focus = remember { FocusRequester() }
                val active = dragging == index
                val shift = when {
                    dragging < 0 -> 0f
                    active -> distance
                    index > dragging && index <= target() -> -step
                    index < dragging && index >= target() -> step
                    else -> 0f
                }
                fun move(to: Int) {
                    if (enabled && to in rows.indices && to != index) {
                        focus.requestFocus()
                        applyOrder(movedRow(rows, index, to))
                    }
                }
                // Track the item's absolute position across a keyed reorder. Animate
                // its neighbors into the gap but keep the grabbed row under the pointer.
                val position by animateFloatAsState(index * step + shift,
                    tween(if (active || reduce) 0 else PaneMotion.Selection))
                Row(Modifier.fillMaxWidth().height(height).zIndex(if (active) 1f else 0f)
                    .graphicsLayer {
                        translationY = if (active || reduce) shift else position - index * step
                        shadowElevation = if (active) 5.dp.toPx() else 0f
                        shape = RoundedCornerShape(metrics.radius)
                    }
                    .background(if (active) colors.tint else colors.surface, RoundedCornerShape(metrics.radius))
                    .border(1.dp, if (active) colors.accent else colors.line, RoundedCornerShape(metrics.radius)),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).fillMaxHeight().controlFrame(source, enabled)
                        .focusRequester(focus)
                        .semantics(mergeDescendants = true) {
                            stateDescription = "${index + 1} / ${rows.size}"
                            if (!enabled) disabled()
                        }
                        .onPreviewKeyEvent { event ->
                            if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            if (dragging >= 0) {
                                if (event.key != Key.Escape) return@onPreviewKeyEvent false
                                dragging = -1
                                return@onPreviewKeyEvent true
                            }
                            when (event.key) {
                                Key.DirectionUp -> move(index - 1)
                                Key.DirectionDown -> move(index + 1)
                                Key.MoveHome -> move(0)
                                Key.MoveEnd -> move(rows.lastIndex)
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        }.focusable(enabled, source)
                        .pointerInput(enabled, rows, step) {
                            if (!enabled) return@pointerInput
                            detectVerticalDragGestures(
                                onDragStart = {
                                    focus.requestFocus()
                                    distance = 0f
                                    dragging = index
                                },
                                onDragCancel = { dragging = -1 },
                                onDragEnd = {
                                    if (dragging == index) {
                                        val to = target()
                                        dragging = -1
                                        move(to)
                                    }
                                },
                            ) { change, amount ->
                                if (dragging == index) {
                                    change.consume()
                                    distance = (distance + amount).coerceIn(-index * step, (rows.lastIndex - index) * step)
                                }
                            }
                        }.padding(horizontal = metrics.gap),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
                        Canvas(Modifier.size(14.dp, 20.dp)) {
                            for (x in 0..1) for (y in 0..2) {
                                drawCircle(colors.muted, 1.45.dp.toPx(),
                                    Offset((4 + 6 * x).dp.toPx(), (4 + 6 * y).dp.toPx()))
                            }
                        }
                        PaneText(title, Modifier.weight(1f), maxLines = 1)
                    }
                    PaneButton("↑", Modifier.semantics { contentDescription = "$moveUpLabel $title" },
                        enabled && index > 0 && dragging < 0, PaneButtonStyle.Quiet) { move(index - 1) }
                    PaneButton("↓", Modifier.semantics { contentDescription = "$moveDownLabel $title" },
                        enabled && index < rows.lastIndex && dragging < 0, PaneButtonStyle.Quiet) { move(index + 1) }
                }
            }
        }
    }
}
