@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

private fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return "?"
    // Preserve joined emoji, skin tones and combining marks in an initial.
    fun first(word: String) = splitGlyphs(word).substringBefore('\u0000')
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

/**
 * Keep manual selection available when clipboard writes are denied. Supply a stable
 * [blockKey] for append-only output. A replacement block still starts at the origin.
 * Hoist the scroll states when the block can leave composition, for example in a list.
 */
@Composable
fun PaneCodeBlock(
    code: String,
    modifier: Modifier = Modifier,
    language: String = "Kotlin",
    wrap: Boolean = false,
    copyLabel: String = "复制代码",
    copiedLabel: String = "已复制",
    failedLabel: String = "请选中代码后手动复制",
    blockKey: Any = code,
    horizontalState: ScrollState? = null,
    verticalState: ScrollState? = null,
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
                writePaneClipboard(code) { result = it }
            }
        }
        if (result == false) {
            PaneText(failedLabel, Modifier.padding(metrics.gap).semantics { liveRegion = LiveRegionMode.Polite },
                color = colors.danger, size = metrics.caption)
        }
        key(blockKey) {
            val x = horizontalState ?: rememberScrollState()
            val y = verticalState ?: rememberScrollState()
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

/**
 * Write plain text to the browser clipboard on an explicit user action and report
 * the real outcome. Never touches host IPC or requests extra permissions; on
 * rejection the caller keeps the source selectable and shows a failure notice.
 * Host-native clipboard stays on KtPane.clipboard with its own SDK result type.
 */
fun writePaneClipboard(text: String, done: (Boolean) -> Unit): Unit = js("""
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
    FlowRow(modifier.clearAndSetSemantics { contentDescription = label; role = Role.Image },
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

/** A value and its comparison. Direction and business significance are independent. */
@Composable
fun PaneStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    change: String? = null,
    favorable: Boolean? = null,
    detail: String? = null,
    unit: String? = null,
    icon: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
) {
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val reduced = paneReduceMotion()
    PaneStat(label, modifier, detail, icon, badge = badge ?: change?.takeIf { it.isNotBlank() }?.let {
        @Composable { StatChange(it, favorable) }
    }) {
        Box(Modifier.weight(1f, fill = false)) {
            if (reduced) {
                PaneText(value, size = metrics.title * 1.4f, weight = FontWeight.Bold)
            } else {
                AnimatedContent(value, Modifier.clipToBounds(), transitionSpec = {
                    (slideInVertically(tween(200)) { it / 2 } + fadeIn(tween(160))) togetherWith
                        (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
                }) { text -> PaneText(text, size = metrics.title * 1.4f, weight = FontWeight.Bold) }
            }
        }
        if (!unit.isNullOrBlank()) PaneText(unit, color = colors.muted, weight = FontWeight.Medium)
    }
}

/** Custom readings (e.g. PaneRollingNumber) use the same label, unit spacing and badge layout. */
@Composable
fun PaneStat(
    label: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: (@Composable () -> Unit)? = null,
    badge: (@Composable () -> Unit)? = null,
    value: @Composable RowScope.() -> Unit,
) {
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    Column(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            icon?.invoke()
            PaneText(label, color = colors.muted, weight = FontWeight.Medium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(metrics.gap + 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp), content = value)
            if (badge != null) Box(Modifier.align(Alignment.CenterVertically)) { badge() }
        }
        if (!detail.isNullOrBlank()) PaneText(detail, color = colors.muted, size = metrics.caption)
    }
}

@Composable
private fun StatChange(change: String, favorable: Boolean?) {
    val colors = LocalPaneColors.current
    val ink = when (favorable) {
        true -> colors.accent
        false -> colors.danger
        null -> colors.muted
    }
    val duration = if (paneReduceMotion()) 0 else 160
    val tint by animateColorAsState(ink, tween(duration))
    val symbol = when (change.trimStart().firstOrNull()) {
        '+' -> PaneIcons.ArrowUpRight
        '-', '−' -> PaneIcons.ArrowDownRight
        else -> null
    }
    Row(Modifier.background(tint.copy(alpha = .11f), RoundedCornerShape(7.dp))
        .padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        if (symbol != null) PaneIcon(symbol, size = 14.dp, tint = tint)
        PaneText(change, color = tint, size = LocalPaneMetrics.current.caption, weight = FontWeight.SemiBold)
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
            // Size the connector from the animated content. An intrinsic-height row would
            // measure the final text height and jump at the end of a collapse.
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.matchParentSize().wrapContentWidth(Alignment.Start).width(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(gap + 6.dp).width(1.dp)
                        .background(if (index == 0) androidx.compose.ui.graphics.Color.Transparent else colors.line))
                    Spacer(Modifier.size(10.dp).background(if (open) colors.accent else colors.muted, CircleShape))
                    if (index < entries.lastIndex) Spacer(Modifier.width(1.dp).weight(1f).background(colors.line))
                }
                Column(Modifier.fillMaxWidth().padding(start = 12.dp + gap).then(action).padding(gap)) {
                    PaneText(entry.time, color = colors.muted, size = LocalPaneMetrics.current.caption)
                    Spacer(Modifier.height(gap / 2))
                    PaneText(entry.title, weight = FontWeight.Medium)
                    DisclosureBody(open && entry.detail != null) {
                        entry.detail?.let { PaneText(it, Modifier.padding(top = gap / 2), color = colors.muted) }
                    }
                }
            }
        }
    }
}
