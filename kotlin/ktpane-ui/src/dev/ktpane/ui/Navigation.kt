package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Move focus without invoking the destination. Enter and Space remain native button actions. */
private fun Modifier.navigate(
    keys: List<FocusRequester>,
    index: Int,
    vertical: Boolean = false,
): Modifier = focusRequester(keys[index]).onPreviewKeyEvent { event ->
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val target = when (event.key) {
        Key.MoveHome -> 0
        Key.MoveEnd -> keys.lastIndex
        if (vertical) Key.DirectionUp else Key.DirectionLeft -> index - 1
        if (vertical) Key.DirectionDown else Key.DirectionRight -> index + 1
        else -> return@onPreviewKeyEvent false
    }
    keys[target.coerceIn(keys.indices)].requestFocus()
    true
}

private fun Modifier.disclosure(open: Boolean, toggle: () -> Unit) = semantics {
    if (open) collapse { toggle(); true } else expand { toggle(); true }
}

@Composable
internal fun DisclosureMark(open: Boolean) {
    val color = LocalPaneColors.current.muted
    val reveal = selectionProgress(open, PaneMotion.Expand)
    Canvas(Modifier.size(14.dp).graphicsLayer { rotationZ = 90f * reveal }) {
        val mid = size.width / 2
        val delta = mid * .65f
        val a = mid - delta
        val b = mid + delta
        val points = listOf(Offset(mid - delta / 2, a), Offset(mid + delta / 2, mid), Offset(mid - delta / 2, b))
        for (i in 0..1) drawLine(color, points[i], points[i + 1], 1.7.dp.toPx(), StrokeCap.Round)
    }
}

// Keep the same subtree when the user's motion preference changes.
@Composable
internal fun DisclosureBody(open: Boolean, content: @Composable () -> Unit) {
    val reduced = paneReduceMotion()
    AnimatedVisibility(open,
        enter = if (reduced) EnterTransition.None else expandVertically(tween(PaneMotion.Expand), Alignment.Top) + fadeIn(tween(145)),
        exit = if (reduced) ExitTransition.None else shrinkVertically(tween(PaneMotion.Selection), Alignment.Top) + fadeOut(tween(100))
    ) { content() }
}

/** The caller owns expanded indices as well as any state that should survive closing a section. */
@Composable
fun PaneAccordion(
    titles: List<String>,
    expanded: Set<Int>,
    onExpandedChange: (Set<Int>) -> Unit,
    modifier: Modifier = Modifier,
    multiple: Boolean = false,
    content: @Composable ColumnScope.(Int) -> Unit,
) {
    val keys = remember(titles.size) { titles.map { FocusRequester() } }
    val metrics = LocalPaneMetrics.current
    val valid = expanded.filter { it in titles.indices }
    val shown = if (multiple) valid.toSet() else valid.take(1).toSet()
    Column(modifier.fillMaxWidth()) {
        titles.forEachIndexed { index, title ->
            val open = index in shown
            val source = remember { MutableInteractionSource() }
            fun toggle() = onExpandedChange(when {
                open -> shown - index
                multiple -> shown + index
                else -> setOf(index)
            })
            if (index != 0) PaneSeparator()
            Row(Modifier.fillMaxWidth().navigate(keys, index, vertical = true)
                .controlFrame(source).disclosure(open, ::toggle)
                .clickable(source, null, role = Role.Button, onClick = ::toggle)
                .heightIn(min = metrics.controlHeight).padding(metrics.gap),
                verticalAlignment = Alignment.CenterVertically) {
                PaneText(title, Modifier.weight(1f), weight = FontWeight.Medium)
                DisclosureMark(open)
            }
            key(index) {
                DisclosureBody(open) {
                    Column(Modifier.fillMaxWidth().padding(metrics.gap),
                        verticalArrangement = Arrangement.spacedBy(metrics.gap)) { content(index) }
                }
            }
        }
    }
}

/** Render the current location as text. Only ancestor entries navigate. */
@Composable
fun PaneBreadcrumb(
    items: List<String>,
    modifier: Modifier = Modifier,
    onNavigate: (Int) -> Unit,
) {
    val keys = remember(items.size) { List(items.lastIndex.coerceAtLeast(0)) { FocusRequester() } }
    val scroll = rememberScrollState()
    LaunchedEffect(items.lastOrNull(), scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(modifier.heightIn(min = LocalPaneMetrics.current.controlHeight).horizontalScroll(scroll),
        verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { i, item ->
            if (i != 0) PaneText("/", color = LocalPaneColors.current.muted)
            if (i == items.lastIndex) {
                PaneText(item, Modifier.padding(horizontal = LocalPaneMetrics.current.gap),
                    weight = FontWeight.SemiBold)
            } else {
                PaneButton(item, Modifier.navigate(keys, i), style = PaneButtonStyle.Quiet) { onNavigate(i) }
            }
        }
    }
}

/** A one-based page number. The center can receive focus even on the first or last page. */
@Composable
fun PanePagination(
    page: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    english: Boolean = false,
    onPageChange: (Int) -> Unit,
) {
    require(page in 1..pageCount) { "page must be in 1..pageCount" }
    val colors = LocalPaneColors.current
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    fun move(target: Int) {
        if (enabled && target != page && target in 1..pageCount) {
            focus.requestFocus()
            onPageChange(target)
        }
    }
    Row(modifier.horizontalScroll(rememberScrollState())
        .onPreviewKeyEvent { event ->
            if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionLeft -> move(page - 1)
                Key.DirectionRight -> move(page + 1)
                Key.MoveHome -> move(1)
                Key.MoveEnd -> move(pageCount)
                else -> return@onPreviewKeyEvent false
            }
            true
        }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        PaneButton(if (english) "Previous" else "上一页", enabled = enabled && page > 1,
            style = PaneButtonStyle.Secondary) { move(page - 1) }
        val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
        PaneText("$page / $pageCount", Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }
            .semantics {
                if (!enabled) disabled()
                progressBarRangeInfo = ProgressBarRangeInfo(page.toFloat(), 1f..pageCount.toFloat())
                if (enabled) setProgress { move(it.toInt().coerceIn(1, pageCount)); true }
            }.focusable(enabled)
            .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
            .widthIn(min = 54.dp).padding(8.dp), weight = FontWeight.Medium)
        PaneButton(if (english) "Next" else "下一页", enabled = enabled && page < pageCount,
            style = PaneButtonStyle.Secondary) { move(page + 1) }
    }
}

/** IDs must be unique across the entire tree, even for siblings with identical labels. */
data class PaneTreeNode(val id: String, val label: String, val children: List<PaneTreeNode> = emptyList())

private data class TreeRow(val node: PaneTreeNode, val depth: Int, val parent: Int)

/** Up/down traverse visible rows. Right opens or enters a folder, left closes or visits its parent. */
@Composable
fun PaneTree(
    nodes: List<PaneTreeNode>,
    selected: String?,
    expanded: Set<String>,
    onExpandedChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    val rows = buildList<TreeRow> {
        val seen = mutableSetOf<String>()
        fun append(items: List<PaneTreeNode>, depth: Int, parent: Int) {
            for (node in items) {
                require(seen.add(node.id)) { "Duplicate tree node id: " + node.id }
                add(TreeRow(node, depth, parent))
                if (node.id in expanded) append(node.children, depth + 1, lastIndex)
            }
        }
        append(nodes, 0, -1)
    }
    val keys = remember(rows.map { it.node.id }) { rows.map { FocusRequester() } }
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    Column(modifier.fillMaxWidth()) {
        rows.forEachIndexed { i, (node, depth, parent) ->
            key(node.id) {
                val source = remember { MutableInteractionSource() }
                val folder = node.children.isNotEmpty()
                val open = folder && node.id in expanded
                val active = selected == node.id
                fun toggle() = onExpandedChange(if (open) expanded - node.id else expanded + node.id)
                Row(Modifier.fillMaxWidth().navigate(keys, i, vertical = true)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionRight -> if (folder) {
                                if (open) keys[i + 1].requestFocus() else toggle()
                            }
                            Key.DirectionLeft -> if (open) toggle() else if (parent >= 0) keys[parent].requestFocus()
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    }.controlFrame(source, selected = active)
                    .then(if (folder) Modifier.disclosure(open, ::toggle) else Modifier)
                    .selectable(active, source, null, role = Role.Button) {
                        onSelect(node.id)
                        if (folder) toggle()
                    }.heightIn(min = metrics.controlHeight)
                    .padding(start = metrics.gap + 16.dp * depth, end = metrics.gap),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (folder) DisclosureMark(open) else Spacer(Modifier.width(14.dp))
                    PaneText(node.label, Modifier.padding(start = 6.dp), maxLines = 1,
                        color = if (active) colors.accent else colors.ink,
                        weight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
    }
}

/** Arrow keys skip disabled commands and change focus without invoking them. */
@Composable
fun PaneToolbar(
    actions: List<String>,
    modifier: Modifier = Modifier,
    disabled: Set<Int> = emptySet(),
    selected: Set<Int> = emptySet(),
    onAction: (Int) -> Unit,
) {
    val active = actions.indices.filterNot { it in disabled }
    val keys = remember(active) { active.map { FocusRequester() } }
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    Row(modifier.background(colors.canvas, RoundedCornerShape(metrics.radius))
        .horizontalScroll(rememberScrollState()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        actions.forEachIndexed { i, action ->
            val index = active.indexOf(i)
            val item = if (index < 0) Modifier else Modifier.navigate(keys, index)
            PaneButton(action, item.semantics { this.selected = i in selected }, enabled = index >= 0,
                style = if (i in selected) PaneButtonStyle.Primary else PaneButtonStyle.Quiet) { onAction(i) }
        }
    }
}

@Composable
fun PaneSeparator(
    modifier: Modifier = Modifier,
    label: String = "",
    vertical: Boolean = false,
) {
    val colors = LocalPaneColors.current
    if (vertical) {
        Box(modifier.width(1.dp).height(24.dp).background(colors.line))
    } else if (label.isBlank()) {
        Box(modifier.fillMaxWidth().height(1.dp).background(colors.line))
    } else {
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(1.dp).background(colors.line))
            PaneText(label, Modifier.padding(horizontal = 10.dp).widthIn(max = 160.dp),
                size = LocalPaneMetrics.current.caption, color = colors.muted)
            Box(Modifier.weight(1f).height(1.dp).background(colors.line))
        }
    }
}

@Composable
fun PaneAlert(
    title: String,
    description: String = "",
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    actions: @Composable () -> Unit = {},
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val color = if (danger) colors.danger else colors.accent
    val shape = RoundedCornerShape(metrics.radius)
    Column(modifier.fillMaxWidth().semantics {
        liveRegion = if (danger) LiveRegionMode.Assertive else LiveRegionMode.Polite
    }.background(color.copy(alpha = .07f), shape).border(1.dp, color.copy(alpha = .33f), shape)
        .padding(metrics.gap + 5.dp), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        PaneText(title, color = color, weight = FontWeight.SemiBold)
        if (description.isNotBlank()) PaneText(description)
        actions()
    }
}

enum class PaneEmptyStyle { Card, Plain, Inline }

@Composable
fun PaneEmpty(
    title: String,
    description: String = "",
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) = PaneEmpty(title, description, modifier, PaneEmptyStyle.Card, action)

/** Empty, loading and failure surfaces. [PaneEmptyStyle.Plain] drops the card border; Inline aligns left. */
@Composable
fun PaneEmpty(
    title: String,
    description: String = "",
    modifier: Modifier = Modifier,
    variant: PaneEmptyStyle,
    action: @Composable () -> Unit = {},
) {
    val metrics = LocalPaneMetrics.current
    val colors = LocalPaneColors.current
    val surface = when (variant) {
        PaneEmptyStyle.Card -> Modifier.border(1.dp, colors.line, RoundedCornerShape(metrics.radius))
            .padding(metrics.inset)
        PaneEmptyStyle.Plain -> Modifier.padding(vertical = metrics.gap + 4.dp, horizontal = metrics.gap)
        PaneEmptyStyle.Inline -> Modifier.padding(vertical = metrics.gap / 2, horizontal = metrics.gap)
    }
    Column(modifier.fillMaxWidth().then(surface),
        horizontalAlignment = if (variant == PaneEmptyStyle.Inline) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (variant == PaneEmptyStyle.Inline) metrics.gap / 2 else metrics.gap)) {
        PaneText(title, weight = FontWeight.SemiBold,
            color = if (variant == PaneEmptyStyle.Inline) colors.muted else colors.ink)
        if (description.isNotBlank()) PaneText(description, color = colors.muted,
            size = if (variant == PaneEmptyStyle.Inline) metrics.caption else metrics.body)
        action()
    }
}

@Composable
fun PaneSkeleton(
    modifier: Modifier = Modifier,
    lines: Int = 3,
    animated: Boolean = true,
    label: String = "正在加载",
) {
    require(lines > 0) { "lines must be positive" }
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val alpha = if (animated && !paneReduceMotion()) {
        val transition = rememberInfiniteTransition()
        transition.animateFloat(.45f, .95f,
            infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse))
    } else null
    Column(modifier.fillMaxWidth().semantics {
        contentDescription = label
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
        repeat(lines) { i ->
            val fraction = when {
                lines == 1 -> 1f
                i == lines - 1 -> .58f
                i == 0 -> .82f
                else -> 1f
            }
            Canvas(Modifier.fillMaxWidth(fraction).height(14.dp)) {
                val radius = metrics.radius.toPx().coerceAtMost(size.height / 2)
                drawRoundRect(colors.line.copy(alpha = alpha?.value ?: .8f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
            }
        }
    }
}

@Composable
fun PaneSpinner(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    animated: Boolean = true,
) {
    require(size >= 8.dp) { "Spinner size must be at least 8 dp" }
    val colors = LocalPaneColors.current
    val angle = if (animated && !paneReduceMotion()) {
        val transition = rememberInfiniteTransition()
        transition.animateFloat(0f, 360f, infiniteRepeatable(tween(880, easing = LinearEasing)))
    } else null
    Row(modifier.semantics(mergeDescendants = true) {
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        Canvas(Modifier.size(size)) {
            val width = this.size.minDimension * .13f
            val inset = Offset(width / 2, width / 2)
            val arc = androidx.compose.ui.geometry.Size(this.size.width - width, this.size.height - width)
            drawCircle(colors.line, radius = arc.minDimension / 2, style = Stroke(width))
            drawArc(colors.accent, angle?.value ?: -90f, 105f, false, inset, arc,
                style = Stroke(width, cap = StrokeCap.Round))
        }
        PaneText(label, color = colors.muted)
    }
}
