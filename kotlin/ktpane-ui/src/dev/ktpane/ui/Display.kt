@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

private fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return "?"
    // Do not cut a supplementary code point in half.
    fun first(word: String) = word.take(if (word.first().isHighSurrogate()) 2 else 1)
    return (first(words.first()) + if (words.size > 1) first(words.last()) else "").uppercase()
}

/** Text fallback or custom local content clipped to a circle. */
@Composable
fun PaneAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    content: (@Composable BoxScope.() -> Unit)? = null,
) {
    require(size > 0.dp)
    val colors = LocalPaneColors.current
    Box(modifier.size(size).clip(CircleShape).background(colors.tint)
        .clearAndSetSemantics {
            contentDescription = name.ifBlank { "?" }
            role = Role.Image
        }, contentAlignment = Alignment.Center) {
        if (content != null) content()
        else PaneText(remember(name) { initials(name) }, color = colors.accent,
            size = (size.value * .36f).sp, weight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun PaneAvatarGroup(
    names: List<String>,
    modifier: Modifier = Modifier,
    maxVisible: Int = 4,
    size: Dp = 36.dp,
    collapseLabel: String = "收起",
    expandLabel: String = "展开成员",
) {
    require(maxVisible > 0 && size > 0.dp)
    var expanded by remember(names.size, maxVisible) { mutableStateOf(false) }
    val gap = LocalPaneMetrics.current.gap
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap)) {
        val shown = if (expanded) names else names.take(maxVisible)
        shown.forEach { name ->
            PaneTooltip(name) { PaneAvatar(name, size = size) }
        }
        if (names.size > maxVisible) {
            PaneButton(if (expanded) collapseLabel else "+${names.size - maxVisible}",
                Modifier.semantics { contentDescription = if (expanded) collapseLabel else expandLabel },
                style = PaneButtonStyle.Secondary) { expanded = !expanded }
        }
    }
}

@Composable
fun PaneAspectRatio(
    ratio: Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    require(ratio.isFinite() && ratio > 0)
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    Box(modifier.aspectRatio(ratio).clip(shape).background(LocalPaneColors.current.canvas),
        contentAlignment = Alignment.Center, content = content)
}

/** A controlled pager. Movement is explicit, with no autoplay or focus changes inside the slide. */
@Composable
fun PaneCarousel(
    count: Int,
    current: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    loop: Boolean = false,
    previousLabel: String = "上一页",
    nextLabel: String = "下一页",
    content: @Composable BoxScope.(Int) -> Unit,
) {
    require(count > 0 && current in 0 until count)
    val colors = LocalPaneColors.current
    val gap = LocalPaneMetrics.current.gap
    fun select(index: Int) {
        val next = when {
            index < 0 && loop -> count - 1
            index >= count && loop -> 0
            else -> index.coerceIn(0, count - 1)
        }
        if (next != current) onSelect(next)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            key(current) { content(current) }
        }
        val source = remember { MutableInteractionSource() }
        Row(Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> select(current - 1)
                Key.DirectionRight -> select(current + 1)
                Key.MoveHome -> select(0)
                Key.MoveEnd -> select(count - 1)
                else -> return@onPreviewKeyEvent false
            }
            true
        }, horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            PaneButton(previousLabel, enabled = count > 1 && (loop || current > 0),
                style = PaneButtonStyle.Secondary) { select(current - 1) }
            PaneText("${current + 1} / $count", Modifier.controlFrame(source)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .focusable(interactionSource = source).padding(gap), color = colors.accent, maxLines = 1)
            PaneButton(nextLabel, enabled = count > 1 && (loop || current < count - 1),
                style = PaneButtonStyle.Secondary) { select(current + 1) }
        }
    }
}

/** Keep manual text selection available even in a WebView that denies clipboard writes. */
@Composable
fun PaneCodeBlock(
    code: String,
    modifier: Modifier = Modifier,
    language: String = "Kotlin",
    wrap: Boolean = false,
    copyLabel: String = "复制代码",
    copiedLabel: String = "已复制",
    failedLabel: String = "请选中代码后手动复制",
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    var result by remember(code) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(result) {
        if (result != null) {
            delay(2500)
            result = null
        }
    }
    PaneCard(modifier.fillMaxWidth(), padding = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(metrics.gap), verticalAlignment = Alignment.CenterVertically) {
            PaneText(language, Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 1)
            PaneButton(if (result == true) copiedLabel else copyLabel,
                enabled = code.isNotEmpty(), style = PaneButtonStyle.Secondary) {
                writeClipboardText(code) { result = it }
            }
        }
        if (result == false) {
            PaneText(failedLabel, Modifier.padding(metrics.gap).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger, size = metrics.caption)
        }
        key(code) {
            val x = rememberScrollState()
            val y = rememberScrollState()
            Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).background(colors.canvas)
                .verticalScroll(y).then(if (wrap) Modifier else Modifier.horizontalScroll(x))
                .padding(metrics.gap + 4.dp)) {
                SelectionContainer {
                    BasicText(code, softWrap = wrap, style = LocalTextStyle.current.copy(
                        color = colors.ink, fontSize = metrics.code, lineHeight = metrics.code * 1.6f))
                }
            }
        }
    }
}

internal fun writeClipboardText(text: String, done: (Boolean) -> Unit): Unit = js("""
    (() => {
        try {
            navigator.clipboard.writeText(text).then(() => done(true), () => done(false))
        } catch (_) {
            done(false)
        }
    })()
""")

/** Visual key hints only. Shortcut registration stays with the application. */
@Composable
fun PaneKbd(
    keys: List<String>,
    modifier: Modifier = Modifier,
    label: String = keys.joinToString(" + "),
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val shape = RoundedCornerShape(metrics.radius * .75f)
    FlowRow(modifier.clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        keys.forEach { name ->
            Box(Modifier.background(colors.canvas, shape).border(1.dp, colors.line, shape)
                .padding(horizontal = 7.dp, vertical = 3.dp)) {
                PaneText(name, size = metrics.code, weight = FontWeight.Medium, maxLines = 1)
            }
        }
    }
}

@Composable
fun PaneChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelectedChange: (Boolean) -> Unit,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val gap = LocalPaneMetrics.current.gap
    Row(modifier.clip(CircleShape).border(1.dp, if (selected) colors.accent else colors.line, CircleShape)
        .controlFrame(source, enabled, selected)
        .toggleable(selected, source, null, enabled, Role.Checkbox, onSelectedChange)
        .padding(horizontal = gap + 5.dp, vertical = (gap - 2.dp).coerceAtLeast(2.dp))) {
        PaneText(label, color = if (selected) colors.accent else colors.ink,
            weight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
    }
}

@Composable
fun PaneStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    change: String? = null,
    favorable: Boolean? = null,
    detail: String? = null,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    PaneCard(modifier.semantics(mergeDescendants = true) {}) {
        PaneText(label, color = colors.muted)
        PaneText(value, Modifier.padding(vertical = metrics.gap), size = metrics.title, weight = FontWeight.Bold)
        if (!change.isNullOrBlank()) PaneText(change, color = when (favorable) {
            true -> colors.accent
            false -> colors.danger
            null -> colors.muted
        }, weight = FontWeight.Medium)
        if (!detail.isNullOrBlank()) PaneText(detail, Modifier.padding(top = metrics.gap),
            color = colors.muted, size = metrics.caption)
    }
}

data class PaneTimelineEntry(val title: String, val time: String, val detail: String? = null)

/** Render a short event history in caller-defined order. Keep a single event expanded at a time. */
@Composable
fun PaneTimeline(
    entries: List<PaneTimelineEntry>,
    modifier: Modifier = Modifier,
    expanded: Int? = null,
    onExpand: (Int?) -> Unit,
) {
    val colors = LocalPaneColors.current
    val gap = LocalPaneMetrics.current.gap
    Column(modifier.fillMaxWidth()) {
        entries.forEachIndexed { index, entry ->
            val open = expanded == index
            val source = remember { MutableInteractionSource() }
            val action = if (entry.detail == null) Modifier else Modifier.controlFrame(source, selected = open)
                .selectable(open, source, null, role = Role.Button) { onExpand(if (open) null else index) }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(gap)) {
                Column(Modifier.fillMaxHeight().width(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(gap + 6.dp).width(1.dp)
                        .background(if (index == 0) androidx.compose.ui.graphics.Color.Transparent else colors.line))
                    Spacer(Modifier.size(10.dp).background(if (open) colors.accent else colors.muted, CircleShape))
                    if (index < entries.lastIndex) Spacer(Modifier.width(1.dp).weight(1f).background(colors.line))
                }
                Column(Modifier.weight(1f).then(action).padding(gap),
                    verticalArrangement = Arrangement.spacedBy(gap / 2)) {
                    PaneText(entry.time, color = colors.muted, size = LocalPaneMetrics.current.caption)
                    PaneText(entry.title, weight = FontWeight.Medium)
                    if (open && entry.detail != null) PaneText(entry.detail, color = colors.muted)
                }
            }
        }
    }
}

@Composable
fun PaneSteps(
    labels: List<String>,
    current: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    require(current in labels.indices)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val focus = remember(labels.size) { List(labels.size) { FocusRequester() } }
    FlowRow(modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(metrics.gap),
        verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        labels.forEachIndexed { index, label ->
            val active = index == current
            val source = remember { MutableInteractionSource() }
            Row(Modifier.controlFrame(source, selected = active).focusRequester(focus[index])
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val next = when (event.key) {
                        Key.DirectionLeft -> (index - 1).coerceAtLeast(0)
                        Key.DirectionRight -> (index + 1).coerceAtMost(labels.lastIndex)
                        Key.MoveHome -> 0
                        Key.MoveEnd -> labels.lastIndex
                        else -> return@onPreviewKeyEvent false
                    }
                    focus[next].requestFocus()
                    onSelect(next)
                    true
                }
                .selectable(active, source, null, role = Role.Tab) { onSelect(index) }
                .padding(metrics.gap), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val before = index < current
                Box(Modifier.size(24.dp).background(if (before) colors.accent else colors.surface, CircleShape)
                    .border(1.dp, if (active || before) colors.accent else colors.line, CircleShape),
                    contentAlignment = Alignment.Center) {
                    PaneText((index + 1).toString(), color = if (before) colors.onAccent else colors.ink,
                        size = metrics.caption, maxLines = 1)
                }
                PaneText(label, color = if (active) colors.accent else colors.ink,
                    weight = if (active) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
