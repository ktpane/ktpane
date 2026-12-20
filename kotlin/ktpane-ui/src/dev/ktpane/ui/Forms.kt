package dev.ktpane.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Keep the editor mounted while it grows. BasicTextField owns the caret and internal scroll. */
@Composable
fun PaneAutoTextArea(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    minLines: Int = 2,
    maxLines: Int = 6,
    placeholder: String = "",
    enabled: Boolean = true,
    label: String = placeholder,
) {
    require(minLines in 1..maxLines)
    val colors = LocalPaneColors.current
    val interactions = remember { MutableInteractionSource() }
    BasicTextField(
        state = state, modifier = modifier.fieldStyle(interactions, enabled, label),
        interactionSource = interactions, enabled = enabled,
        cursorBrush = SolidColor(colors.accent),
        lineLimits = TextFieldLineLimits.MultiLine(minLines, maxLines),
        textStyle = LocalTextStyle.current.copy(color = colors.ink),
        decorator = { input -> FieldContents(state.text.isEmpty(), placeholder, input, Alignment.TopStart) }
    )
}

class PaneField(
    val label: String,
    val state: TextFieldState,
    val required: Boolean = true,
    val validate: (String) -> String? = { null },
)

/** Validation runs against a snapshot. Edits during async work invalidate its result. */
@Composable
fun PaneForm(
    fields: List<PaneField>,
    modifier: Modifier = Modifier,
    submitLabel: String = "保存",
    busyLabel: String = "处理中…",
    requiredMessage: String = "请填写此项",
    failureMessage: String = "保存失败，请重试",
    check: suspend (List<String>) -> Map<Int, String> = { emptyMap() },
    onSubmit: suspend (List<String>) -> Unit,
) {
    require(fields.isNotEmpty())
    val inputs = fields.map { it.state }
    require(inputs.distinct().size == fields.size)
    key(inputs) {
        val scope = rememberCoroutineScope()
        val targets = remember { List(fields.size) { FocusRequester() } }
        val visited = remember { mutableStateListOf<Int>() }
        var focused by remember { mutableIntStateOf(-1) }
        var active by remember { mutableStateOf<Job?>(null) }
        val busy = active != null
        var submitting by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf<List<String>?>(null) }
        fun values() = inputs.map { it.text.toString() }
        val current = values()
        val composing = inputs.any { it.composition != null }
        val revision = remember(current, composing) { Any() }
        val latest by rememberUpdatedState(revision)
        // Invalidate only validation. A save already in flight must finish exactly once.
        DisposableEffect(revision) {
            onDispose {
                if (!submitting) {
                    val stale = active
                    active = null
                    stale?.cancel()
                }
            }
        }
        val previous = remember { current }
        var errors by remember(revision) { mutableStateOf(emptyMap<Int, String>()) }
        val colors = LocalPaneColors.current
        fun localError(i: Int): String? {
            val field = fields[i]
            return if (field.required && current[i].isBlank()) requiredMessage
                else field.validate(current[i])?.takeIf { it.isNotBlank() }
        }
        Column(modifier, verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
            fields.forEachIndexed { i, field ->
                val message = if (field.state.composition != null) null
                    else errors[i] ?: if (i in visited) localError(i) else null
                PaneFormField(field.label, field.state, Modifier.fillMaxWidth()
                    .focusRequester(targets[i]).onFocusChanged {
                        if (it.hasFocus) focused = i
                        else if (focused == i) {
                            if (i !in visited) visited += i
                            focused = -1
                        }
                    }, error = message, required = field.required, enabled = !submitting)
            }
            if (failed) PaneText(failureMessage, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger)
            val changed = current != (saved ?: previous)
            PaneButton(if (busy) busyLabel else submitLabel + if (changed) " •" else "",
                enabled = !composing && !busy && current != saved) {
                if (active != null || inputs.any { it.composition != null } || current != values()) return@PaneButton
                fields.indices.forEach { if (it !in visited) visited += it }
                val first = fields.indices.firstOrNull { localError(it) != null }
                if (first != null) {
                    targets[first].requestFocus()
                    return@PaneButton
                }
                failed = false
                val task = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val issues = check(current).filter { it.key in fields.indices && it.value.isNotBlank() }
                        if (active !== coroutineContext[Job] || latest !== revision ||
                            values() != current || inputs.any { it.composition != null }) return@launch
                        errors = issues
                        val invalid = issues.keys.minOrNull()
                        if (invalid != null) targets[invalid].requestFocus()
                        else {
                            submitting = true
                            onSubmit(current)
                            saved = current
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        if (latest === revision) failed = true
                    } finally {
                        if (active === coroutineContext[Job]) {
                            submitting = false
                            active = null
                        }
                    }
                }
                active = task
                task.start()
            }
        }
    }
}

enum class PaneNoticeKind { Info, Error, Success }

/** Plain notices count repeats. Each action owns an independent place in the queue. */
@Stable
class PaneNoticeQueue {
    internal class Entry(val message: String, val kind: PaneNoticeKind, val label: String?,
        val action: (() -> Unit)?) {
        var repeats by mutableIntStateOf(1)
    }
    internal val entries = mutableStateListOf<Entry>()
    val hasPending: Boolean get() = entries.isNotEmpty()

    fun show(message: String, kind: PaneNoticeKind = PaneNoticeKind.Info,
             actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        require(message.isNotBlank() && ((actionLabel == null) == (onAction == null)))
        val repeat = if (onAction != null) null else entries.firstOrNull {
            it.action == null && it.message == message && it.kind == kind
        }
        if (repeat != null) repeat.repeats++ else entries.add(Entry(message, kind, actionLabel, onAction))
    }
    fun dismiss() { if (entries.isNotEmpty()) entries.removeAt(0) }

    // A stale click must never pop the next item. Remove before invoking a
    // callback so that an action can safely enqueue another notification.
    internal fun consume(item: Entry, runAction: Boolean) {
        if (entries.firstOrNull() !== item) return
        dismiss()
        if (runAction) item.action?.invoke()
    }
}

@Composable
fun PaneNotification(
    queue: PaneNoticeQueue,
    modifier: Modifier = Modifier,
    dismissLabel: String = "关闭",
) {
    val item = queue.entries.firstOrNull() ?: return
    val colors = LocalPaneColors.current
    val danger = item.kind == PaneNoticeKind.Error
    val prefix = when (item.kind) {
        PaneNoticeKind.Info -> "i"
        PaneNoticeKind.Error -> "!"
        PaneNoticeKind.Success -> "✓"
    }
    val reduced = paneReduceMotion()
    val progress = remember(item) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(progress, reduced) {
        if (reduced) progress.snapTo(1f) else progress.animateTo(1f, tween(150))
    }
    PaneCard(modifier.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 6.dp.toPx()
    }, padding = 14.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneBadge(prefix)
            val times = if (item.repeats > 1) " × ${item.repeats}" else ""
            PaneText(item.message + times, Modifier.weight(1f).semantics {
                liveRegion = if (danger) LiveRegionMode.Assertive else LiveRegionMode.Polite
                if (danger) error(item.message)
            }, color = if (danger) colors.danger else colors.ink)
            if (queue.entries.size > 1) PaneText("+${queue.entries.size - 1}", color = colors.muted)
        }
        Spacer(Modifier.height(8.dp))
        key(item) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (item.label != null) PaneButton(item.label) { queue.consume(item, runAction = true) }
                PaneButton(dismissLabel, style = PaneButtonStyle.Quiet) { queue.consume(item, runAction = false) }
            }
        }
    }
}
