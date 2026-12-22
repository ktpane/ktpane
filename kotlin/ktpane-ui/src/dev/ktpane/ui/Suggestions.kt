package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class PaneSuggestionAnchor { Caret, Editor }

@Immutable
data class PaneSuggestion(
    val id: String,
    val label: String,
    val detail: String = "",
    val insert: String,
    val reference: Boolean = true,
    /** Supplied by PaneComposer from the originating group before invoking onPick. */
    val source: String = "",
)

/** Use a stable source ID independent of locale or display name when saving
 * references. The short constructor uses the group title for old call sites.
 * IDs only have to be unique within their source. */
class PaneSuggestionSource(
    val trigger: Char,
    val title: String,
    val source: String,
    val query: suspend (String) -> List<PaneSuggestion>,
) {
    constructor(trigger: Char, title: String, query: suspend (String) -> List<PaneSuggestion>) :
        this(trigger, title, title, query)
}

/** Offsets use the same UTF-16 indexing as TextFieldState. Persist these with the corresponding draft. */
@Immutable
data class PaneReference(val id: String, val text: String, val start: Int, val source: String = "") {
    val end get() = start + text.length
}

/** Identity and visible state only. Access to the actual file belongs to the host. */
@Immutable
data class PaneAttachmentRef(val id: String, val name: String, val failed: Boolean = false)

/** A single committed document version. Persist this alongside the owning account,
 * destination and protocol-specific fields. Do not serialize live IME state. */
data class PaneEditorSnapshot(
    val text: String,
    val selection: TextRange,
    val references: List<PaneReference>,
    val revision: Long,
    val attachments: List<PaneAttachmentRef> = emptyList(),
) {
    init {
        require(revision >= 0 && selection.max <= text.length)
        var boundary = 0
        for (ref in references) {
            require(ref.start >= boundary && ref.text.isNotEmpty() && text.startsWith(ref.text, ref.start)) {
                "Each reference must cover its own displayed text in document order"
            }
            boundary = ref.end
        }
    }

    /** Restore text, selection and semantic ranges together. The caller owns
     * attachment permissions and must resolve tickets in the current workspace. */
    fun restoreInto(state: TextFieldState, references: PaneReferences) {
        check(!state.isComposing()) { "Wait for the current input method session to finish" }
        state.edit {
            replace(0, length, this@PaneEditorSnapshot.text)
            this.selection = this@PaneEditorSnapshot.selection
        }
        references.restore(this.references)
    }
}

/** Capture at a commit boundary on the UI thread. The caller allocates the revision
 * and compares it with the receipt before clearing the corresponding draft. */
fun TextFieldState.paneEditorSnapshot(
    references: PaneReferences,
    revision: Long,
    attachments: List<PaneAttachmentRef> = emptyList(),
): PaneEditorSnapshot {
    check(!isComposing()) { "Finish composition before committing a draft" }
    references.reconcile(this)
    return PaneEditorSnapshot(text.toString(), selection, references.items.toList(), revision, attachments.toList())
}

private data class Edit(
    val before: String, val after: String, val start: Int, val end: Int,
    val replacesSelection: Boolean = false,
)

// A shorter replacement can look exactly like a deletion. For instance,
// replacing a selected "@林" with "@" must keep the new mention trigger.
private fun replacement(old: String, text: String, selection: TextRange?, caret: Int): Edit? {
    if (selection == null || selection.collapsed || selection.max > old.length) return null
    val inserted = text.length - old.length + selection.length
    if (inserted <= 0 || caret != selection.min + inserted ||
        !text.startsWith(old.take(selection.min)) || !text.endsWith(old.substring(selection.max))) return null
    return Edit(old, text, selection.min, selection.max, replacesSelection = true)
}

private data class ReferenceEdit(
    val before: String, val prior: List<PaneReference>,
    val after: String, val next: List<PaneReference>,
)

/** Track identities separately from the displayed text. Pasting a matching label never grants an ID. */
@Stable
class PaneReferences(initial: List<PaneReference> = emptyList()) {
    var items by mutableStateOf(initial.toList())
        private set
    private var previous: String? = null
    private var previousSelection: TextRange? = null
    private var priorQuery: String? = null
    private var edit: Edit? = null
    private val undo = ArrayDeque<ReferenceEdit>()
    private val redo = ArrayDeque<ReferenceEdit>()
    private var historyKey: Key? = null

    fun restore(value: List<PaneReference>) {
        previous = null
        previousSelection = null
        priorQuery = null
        edit = null
        undo.clear()
        redo.clear()
        historyKey = null
        items = value.toList()
    }

    // Let CMP apply the edit. Restore the corresponding semantic ranges only
    // when the command and both document versions match, never on plain paste.
    internal fun onKey(event: KeyEvent) {
        historyKey = when {
            !event.isMetaPressed && !event.isCtrlPressed -> null
            event.key == Key.Y || (event.key == Key.Z && event.isShiftPressed) -> Key.Y
            event.key == Key.Z -> Key.Z
            else -> null
        }
    }

    private fun record(old: String, prior: List<PaneReference>, text: String) {
        redo.clear()
        if (items.size == prior.size) return
        // Only semantic edits need a record. Keep this bounded on long documents.
        if (text.length + old.length > 65_536) {
            undo.clear()
            return
        }
        if (undo.size >= 16) undo.removeFirst()
        undo.addLast(ReferenceEdit(old, prior, text, items))
    }

    // CMP's web input adapter can synchronize a native contenteditable edit
    // directly to TextFieldState, bypassing key events and InputTransformation.
    internal fun reconcile(state: TextFieldState) {
        val old = previous
        val text = state.text.toString()
        val at = state.selection.end
        if (old != null && text != old && items.isNotEmpty() && state.selection.collapsed && !state.isComposing()) {
            val selected = replacement(old, text, previousSelection, at)
            if (selected != null) edit = selected
        }
        previousSelection = state.selection
        if (edit?.let { it.before == old && it.after == text && it.replacesSelection } == true) {
            sync(text)
            return
        }
        // Paste (including multiline content) is often presented as one whole-field
        // replacement. Recover its actual insertion point from the resulting caret.
        if (old != null && items.isNotEmpty() && state.selection.collapsed && text.length > old.length) {
            val start = at - (text.length - old.length)
            if (start >= 0 && text.removeRange(start, at) == old) edit = Edit(old, text, start, start)
        }
        if (old != null && text != priorQuery && items.isNotEmpty() && state.selection.collapsed && !state.isComposing()
            && old.length > text.length) {
            val removed = old.length - text.length
            val end = at + removed
            if (old.removeRange(at, end) == text) {
                val touched = items.filter { it.start < end && it.end > at }
                val left = minOf(at, touched.minOfOrNull { it.start } ?: at)
                val right = maxOf(end, touched.maxOfOrNull { it.end } ?: end)
                if (left < at || end < right) {
                    state.edit {
                        replace(left, right - removed, "")
                        selection = TextRange(left)
                    }
                }
                edit = Edit(old, state.text.toString(), left, right)
            }
        }
        sync(state.text.toString())
    }

    internal fun sync(text: String) {
        val old = previous
        if (text == old) return
        val prior = items
        val undoing = historyKey == Key.Z
        val redoing = historyKey == Key.Y
        historyKey = null
        val changeBack = undo.lastOrNull()
        val changeForward = redo.lastOrNull()
        if (undoing && changeBack != null && changeBack.after == old && changeBack.before == text &&
            changeBack.next == items) {
            items = changeBack.prior
            redo.addLast(undo.removeLast())
        } else if (redoing && changeForward != null && changeForward.before == old && changeForward.after == text &&
            changeForward.prior == items) {
            items = changeForward.next
            undo.addLast(redo.removeLast())
        } else if (old != null && items.isNotEmpty()) {
            val change = edit?.takeIf { it.before == old && it.after == text &&
                (it.replacesSelection || it.start != 0 || it.end != old.length) }
            val start = change?.start ?: old.commonPrefixWith(text).length
            val end = change?.end ?: old.length - minOf(
                old.commonSuffixWith(text).length, minOf(old.length, text.length) - start)
            shift(start, end, text.length - old.length)
        }
        items = items.filter { it.start >= 0 && it.text.isNotEmpty() && text.startsWith(it.text, it.start) }
        if (old != null && !undoing && !redoing) record(old, prior, text)
        previous = text
        priorQuery = null
        edit = null
    }

    private fun shift(start: Int, end: Int, delta: Int) {
        items = items.mapNotNull { ref ->
            when {
                ref.end <= start -> ref
                ref.start >= end -> ref.copy(start = ref.start + delta)
                else -> null
            }
        }
    }

    internal fun picked(newText: String, start: Int, end: Int, choice: PaneSuggestion) {
        val prior = items
        shift(start, end, choice.insert.length - (end - start))
        if (choice.reference && choice.insert.isNotEmpty()) {
            items = (items + PaneReference(choice.id, choice.insert, start, choice.source)).sortedBy { it.start }
        }
        previous?.let { record(it, prior, newText) }
        priorQuery = previous
        previous = newText
        edit = null
    }

    // Some WebViews report a deletion as a replacement of the entire DOM
    // buffer. Handle keyboard deletion before that replacement loses its range.
    internal fun delete(state: TextFieldState, key: Key): Boolean {
        if (items.isEmpty() || (key != Key.Backspace && key != Key.Delete)) return false
        val old = state.text.toString()
        sync(old)
        val selection = state.selection
        var start = selection.min
        var end = selection.max
        if (selection.collapsed) {
            if (key == Key.Backspace) start-- else end++
        }
        val touched = items.filter { start < it.end && end > it.start }
        if (touched.isEmpty()) return false
        start = minOf(start, touched.minOf { it.start })
        end = maxOf(end, touched.maxOf { it.end })
        state.edit {
            replace(start, end, "")
            this.selection = TextRange(start)
        }
        edit = Edit(old, state.text.toString(), start, end)
        sync(state.text.toString())
        return true
    }

    // Use actual edit ranges when two references display the same label. Never touch
    // the IME's preedit. A partial deletion removes the whole semantic token.
    internal val atomic = InputTransformation {
        if (items.isEmpty() || composingInBrowser()) return@InputTransformation
        if (changes.changeCount == 0) {
            if (selection.collapsed) {
                val at = selection.end
                val ref = items.firstOrNull { at > it.start && at < it.end && it.end <= length }
                if (ref != null) selection = TextRange(if (at < originalSelection.end) ref.start else ref.end)
            }
            return@InputTransformation
        }
        if (changes.changeCount != 1) return@InputTransformation
        val old = originalText.toString()
        var from = changes.getOriginalRange(0)
        var to = changes.getRange(0)
        val removed = old.length - length
        val selected = if (selection.collapsed) {
            replacement(old, asCharSequence().toString(), originalSelection, selection.end)
        } else null
        if (selected != null) {
            from = originalSelection
            to = TextRange(from.min, selection.end)
        }
        // Menu deletion and virtual keyboards can also replace the entire value.
        if (selected == null && removed > 0 && selection.collapsed &&
            old.removeRange(selection.end, selection.end + removed) == asCharSequence().toString()) {
            from = TextRange(selection.end, selection.end + removed)
            to = selection
        }
        var start = from.min
        var end = from.max
        for (ref in items) {
            if (start < ref.end && end > ref.start && old.startsWith(ref.text, ref.start)) {
                start = minOf(start, ref.start)
                end = maxOf(end, ref.end)
            }
        }
        if (start != from.min || end != from.max) {
            val insert = asCharSequence().subSequence(to.min, to.max).toString()
            replace(start, to.max + end - from.max, insert)
            selection = TextRange(start + insert.length)
        }
        edit = Edit(old, asCharSequence().toString(), start, end, replacesSelection = selected != null)
    }
}

// Esc dismisses this occurrence only. Select-all + paste can replace the
// surrounding document before Compose ever observes the non-collapsed selection.
private data class Trigger(
    val symbol: Char, val query: String, val start: Int, val end: Int, val document: String,
)

private fun TextFieldState.trigger(sources: List<PaneSuggestionSource>, refs: List<PaneReference>): Trigger? {
    if (!selection.collapsed || isPaneComposing || sources.isEmpty()) return null
    val end = selection.end
    if (refs.any { end > it.start && end <= it.end }) return null
    for (i in end - 1 downTo 0) {
        val ch = text[i]
        if (ch.isWhitespace()) break
        if (sources.any { it.trigger == ch } && (ch != '/' || i == 0 || text[i - 1].isWhitespace())) {
            if (refs.any { i >= it.start && i < it.end }) break
            return Trigger(ch, text.subSequence(i + 1, end).toString(), i, end, text.toString())
        }
    }
    return null
}

private data class Group(val title: String, val matches: List<PaneSuggestion>, val failed: Boolean = false)

private data class SuggestionFrame(
    val target: IntRect, val anchor: PaneSuggestionAnchor, val groups: List<Group>,
    val pending: Boolean, val current: Int,
)

private class SuggestionPosition(val target: IntRect, val above: Boolean, val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val x = if (layoutDirection == LayoutDirection.Ltr) target.left else target.right - width
        val y = if (above) target.top - gap - height else target.bottom + gap
        return IntOffset(x.coerceIn(0, (windowSize.width - width).coerceAtLeast(0)),
            y.coerceIn(0, (windowSize.height - height).coerceAtLeast(0)))
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun SuggestionPopup(
    frame: SuggestionFrame?,
    suggestionLeading: @Composable (PaneSuggestion) -> Unit,
    choose: (PaneSuggestion) -> Unit,
    close: () -> Unit,
) {
    // Keep only pixels from the last result while the layer exits. The active
    // query, editor shortcuts and accessibility actions end on dismissal.
    val open = frame != null
    val progress = overlayProgress(open, null, PaneMotion.Selection, minExitFrames = 4) ?: return
    var last by remember { mutableStateOf(frame) }
    if (frame != null) SideEffect { last = frame }
    val (target, anchor, groups, pending, current) = frame ?: last ?: return
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val gap = with(density) { 2.dp.roundToPx() }
    val top = target.top - gap
    val bottom = window.height - target.bottom - gap
    val wide = anchor == PaneSuggestionAnchor.Editor
    val enough = with(density) { 160.dp.roundToPx() }
    val above = if (wide) top >= enough || top >= bottom else bottom < enough && top > bottom
    val width = with(density) { if (wide) target.width.toDp() else minOf(window.width.toDp(), 288.dp) }
    val height = with(density) { minOf((if (above) top else bottom).coerceAtLeast(1).toDp(),
        if (wide) 400.dp else 252.dp) }
    val position = remember(target, above, gap) { SuggestionPosition(target, above, gap) }
    val colors = LocalPaneColors.current
    val matches = groups.flatMap { group -> group.matches.mapIndexed { i, choice ->
        group.title.takeIf { i == 0 } to choice
    } }
    Popup(position, onDismissRequest = { if (open) close() }, properties = PopupProperties(focusable = false)) {
        val scroll = rememberLazyListState()
        LaunchedEffect(current, matches) {
            if (matches.isEmpty()) return@LaunchedEffect
            val info = scroll.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { it.index == current }
            if (row == null || row.offset < info.viewportStartOffset || row.offset + row.size > info.viewportEndOffset) {
                scroll.scrollToItem(current)
            }
        }
        PaneCard(Modifier.width(width).heightIn(max = height).popupMotion(open, progress, 8.dp)
            .semantics { contentDescription = "输入建议" }, padding = 5.dp) {
            LazyColumn(Modifier.fillMaxWidth(), state = scroll) {
                items(matches.size) { index ->
                    val (heading, option) = matches[index]
                    if (heading != null) {
                        PaneText(heading, Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            size = 12.sp, color = colors.muted)
                    }
                    val source = remember { MutableInteractionSource() }
                    val hovered by source.collectIsHoveredAsState()
                    val highlight = index == current
                    val bg = when {
                        highlight -> colors.tint
                        hovered -> colors.line.copy(alpha = .4f)
                        else -> androidx.compose.ui.graphics.Color.Transparent
                    }
                    Row(Modifier.fillMaxWidth().background(bg, RoundedCornerShape(7.dp))
                        .focusProperties { canFocus = false }.semantics { selected = highlight }
                        .clickable(source, null, role = Role.Button) { choose(option) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        key(option.source, option.id) { suggestionLeading(option) }
                        PaneText(option.label, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 1)
                        if (option.detail.isNotEmpty()) {
                            PaneText(option.detail, Modifier.widthIn(max = width * .48f),
                                color = colors.muted, size = 12.sp, maxLines = 1)
                        }
                    }
                }
                groups.filter { it.failed }.forEach { group ->
                    item { PaneText(group.title + " 暂不可用", Modifier.padding(8.dp), color = colors.danger) }
                }
                if (pending || matches.isEmpty() && groups.none { it.failed }) {
                    item { PaneText(if (pending) "查找中…" else "没有匹配项", Modifier.padding(8.dp), color = colors.muted) }
                }
            }
        }
    }
}

/** Same editing surface for inline mentions and command palettes. The caller owns
 * text, durable references and the decision to submit. Header/footer belong to the editor anchor. */
@Composable
fun PaneComposer(
    state: TextFieldState,
    sources: List<PaneSuggestionSource>,
    modifier: Modifier = Modifier,
    anchor: PaneSuggestionAnchor = PaneSuggestionAnchor.Caret,
    fieldModifier: Modifier = Modifier,
    placeholder: String = "",
    minLines: Int = 2,
    maxLines: Int = 6,
    references: PaneReferences = remember(state) { PaneReferences() },
    enabled: Boolean = true,
    onSuggestionsVisible: (Boolean) -> Unit = {},
    submitOnEnter: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    onPick: (PaneSuggestion) -> Unit = {},
    onCaret: (CaretInfo) -> Unit = {},
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    PaneComposer(
        state, sources, modifier,
        suggestionLeading = { option ->
            if (anchor == PaneSuggestionAnchor.Caret) PaneAvatar(option.label, size = 27.dp)
        },
        anchor = anchor, fieldModifier = fieldModifier, placeholder = placeholder,
        minLines = minLines, maxLines = maxLines, references = references, enabled = enabled,
        onSuggestionsVisible = onSuggestionsVisible, submitOnEnter = submitOnEnter,
        onSubmit = onSubmit, onPick = onPick, onCaret = onCaret, header = header, footer = footer,
    )
}

/**
 * Replace the default suggestion avatar with caller-owned leading content.
 * [suggestionLeading] receives the resolved source and stable item ID for both
 * anchors. Emit no content to omit the slot and the gap. Keep selection on the
 * enclosing row so the caret retains keyboard focus.
 */
@Composable
fun PaneComposer(
    state: TextFieldState,
    sources: List<PaneSuggestionSource>,
    modifier: Modifier = Modifier,
    suggestionLeading: @Composable (PaneSuggestion) -> Unit,
    anchor: PaneSuggestionAnchor = PaneSuggestionAnchor.Caret,
    fieldModifier: Modifier = Modifier,
    placeholder: String = "",
    minLines: Int = 2,
    maxLines: Int = 6,
    references: PaneReferences = remember(state) { PaneReferences() },
    enabled: Boolean = true,
    onSuggestionsVisible: (Boolean) -> Unit = {},
    submitOnEnter: Boolean = false,
    onSubmit: (() -> Unit)? = null,
    onPick: (PaneSuggestion) -> Unit = {},
    onCaret: (CaretInfo) -> Unit = {},
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    require(minLines in 1..maxLines)
    val colors = LocalPaneColors.current
    val focus = remember { FocusRequester() }
    var focused by remember(state) { mutableStateOf(false) }
    var editor by remember { mutableStateOf(IntRect.Zero) }
    var caret by remember(state) { mutableStateOf<CaretInfo?>(null) }
    SideEffect { references.reconcile(state) }
    val current = if (enabled && focused) state.trigger(sources, references.items) else null
    var dismissed by remember(state, focused) { mutableStateOf<Trigger?>(null) }
    if (dismissed != current) SideEffect { dismissed = null }
    val active = current?.takeUnless { it == dismissed }
    val visibility by rememberUpdatedState(onSuggestionsVisible)
    DisposableEffect(active != null) {
        if (active != null) visibility(true)
        onDispose { if (active != null) visibility(false) }
    }
    val providers = sources.filter { it.trigger == active?.symbol }
    val groups = remember(state, active, providers) {
        List(providers.size) { mutableStateOf<Group?>(null) }
    }
    LaunchedEffect(groups) {
        if (active == null) return@LaunchedEffect
        providers.forEachIndexed { index, source ->
            launch {
                val result = try {
                    Group(source.title, source.query(active.query).map { it.copy(source = source.source) })
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Group(source.title, emptyList(), failed = true)
                }
                ensureActive()
                groups[index].value = result
            }
        }
    }
    val resolved = groups.mapNotNull { it.value }
    val choices = resolved.flatMap { it.matches }
    var selected by remember(groups) { mutableStateOf<Pair<String, String>?>(null) }
    // Consecutive arrows and Enter can be delivered before the next frame.
    // Read the current identity inside each key handler, not the last painted index.
    fun currentIndex(): Int = choices.indexOfFirst {
        it.source == selected?.first && it.id == selected?.second
    }.coerceAtLeast(0)
    if (selected == null && choices.isNotEmpty()) SideEffect {
        selected = choices[0].source to choices[0].id
    }
    fun choose(choice: PaneSuggestion) {
        if (active == null || state.isComposing() || state.trigger(sources, references.items) != active) return
        references.sync(state.text.toString())
        state.edit {
            replace(active.start, active.end, choice.insert)
            selection = TextRange(active.start + choice.insert.length)
        }
        references.picked(state.text.toString(), active.start, active.end, choice)
        dismissed = state.trigger(sources, references.items)
        focus.requestFocus()
        restorePaneCaret()
        onPick(choice)
    }
    val style = remember(references, colors.accent) {
        OutputTransformation {
            for (ref in references.items) {
                if (ref.start >= 0 && ref.text.isNotEmpty() && asCharSequence().startsWith(ref.text, ref.start)) {
                    addStyle(SpanStyle(color = colors.accent), ref.start, ref.end)
                }
            }
        }
    }
    Box(Modifier.onGloballyPositioned { location ->
        val origin = location.positionInWindow()
        editor = IntRect(IntOffset(origin.x.roundToInt(), origin.y.roundToInt()), location.size)
    }) {
        Column(modifier) {
            header()
            PaneEditor(
                state = state,
                modifier = fieldModifier.fillMaxWidth().focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }.pointerHoverIcon(PointerIcon.Text)
                    .semantics { if (placeholder.isNotEmpty()) contentDescription = placeholder },
                enabled = enabled,
                lineLimits = TextFieldLineLimits.MultiLine(minLines, maxLines),
                inputTransformation = references.atomic,
                outputTransformation = style,
                onCaret = { caret = it; onCaret(it) },
                onSubmit = onSubmit, submitOnEnter = submitOnEnter,
                onEditorKey = { key ->
                    references.onKey(key)
                    if (references.delete(state, key.key)) true
                    else if (active == null) false else when (key.key) {
                        Key.Escape -> { dismissed = active; true }
                        Key.DirectionUp, Key.DirectionDown -> {
                            if (choices.isNotEmpty()) {
                                val step = if (key.key == Key.DirectionDown) 1 else -1
                                val next = choices[(currentIndex() + choices.size + step) % choices.size]
                                selected = next.source to next.id
                            }
                            true
                        }
                        Key.Enter, Key.NumPadEnter, Key.Tab -> {
                            choices.getOrNull(currentIndex())?.let(::choose)
                            if (choices.isEmpty()) dismissed = active
                            true
                        }
                        else -> false
                    }
                },
                decorator = { input -> FieldContents(state.text.isEmpty(), placeholder, input, Alignment.TopStart) },
            )
            footer()
        }
        val frame = if (active != null && editor.width > 0) {
            val point = caret?.takeIf { it.offset == active.end }?.rect
            val rect = if (anchor == PaneSuggestionAnchor.Editor) editor else point?.let {
                IntRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
            }
            rect?.let { SuggestionFrame(it, anchor, resolved, groups.size > resolved.size, currentIndex()) }
        } else null
        SuggestionPopup(frame, suggestionLeading, ::choose) { dismissed = active }
    }
}
