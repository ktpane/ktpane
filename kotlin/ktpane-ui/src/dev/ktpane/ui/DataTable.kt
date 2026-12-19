package dev.ktpane.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Supply a comparator for quantities and dates. By default columns sort by their display text. */
class PaneColumn<T>(
    val title: String,
    val comparator: Comparator<T>? = null,
    val text: (T) -> String,
)

/**
 * Local filtering and sorting over immutable snapshots. Keep rows and column objects stable across
 * selection changes. Use unique row keys that survive filtering, sorting and replacing a snapshot.
 */
@Composable
fun <T> PaneDataTable(
    rows: List<T>,
    columns: List<PaneColumn<T>>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    selectedKey: Any? = null,
    searchPlaceholder: String = "筛选表格",
    emptyText: String = "没有匹配的记录",
    onSelect: (T) -> Unit,
) {
    require(columns.isNotEmpty()) { "PaneDataTable needs at least one column" }
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val reduce = paneReduceMotion()
    val query = remember { TextFieldState() }
    val search = remember { FocusRequester() }
    val horizontal = rememberScrollState()
    // Bounded samples keep the alignment stable while filtering and sorting.
    val numeric = remember(rows, columns) {
        val sample = rows.take(16)
        columns.map { column ->
            sample.isNotEmpty() && sample.all { column.text(it).trim().toDoubleOrNull()?.isFinite() == true }
        }
    }
    var sortedBy by remember(columns.size) { mutableIntStateOf(-1) }
    var descending by remember(columns.size) { mutableStateOf(false) }
    // Sorting is independent of both search input and row selection. Cache default sort keys
    // once per row, rather than repeatedly formatting the same cell inside a comparator.
    val ordered = remember(rows, columns, sortedBy, descending) {
        val column = columns.getOrNull(sortedBy)
        val compare = column?.comparator
        when {
            column == null -> rows
            compare != null -> rows.sortedWith(if (descending) compare.reversed() else compare)
            else -> {
                val decorated = rows.map { it to column.text(it).lowercase() }
                val sorted = if (descending) decorated.sortedByDescending { it.second }
                    else decorated.sortedBy { it.second }
                sorted.map { it.first }
            }
        }
    }
    val term = query.text.toString().trim()
    val visible = remember(ordered, columns, term) {
        if (term.isEmpty()) ordered
        else ordered.filter { row -> columns.any { it.text(row).contains(term, ignoreCase = true) } }
    }
    val scroll = rememberLazyListState()
    val body = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    var cursor by remember(visible) { mutableIntStateOf(0) }
    LaunchedEffect(visible) {
        if (visible.isNotEmpty()) scroll.scrollToItem(0)
    }
    LaunchedEffect(cursor, focused, visible) {
        if (focused && cursor in visible.indices) {
            val info = scroll.layoutInfo
            val item = info.visibleItemsInfo.find { it.index == cursor }
            if (item == null || item.offset < 0 || item.offset + item.size > info.viewportEndOffset) {
                scroll.scrollToItem(cursor)
            }
        }
    }

    fun clear() {
        if (query.composition != null) return
        query.edit { replace(0, length, "") }
        search.requestFocus()
    }
    val shape = RoundedCornerShape(metrics.radius + 4.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val preferred = 124.dp * columns.size
        val viewport = if (constraints.hasBoundedWidth) maxWidth else preferred
        val compact = viewport < preferred
        val cellMin = if (compact && columns.size <= 3) 78.dp else 124.dp
        val minimum = cellMin * columns.size
        val width = maxOf(minimum, viewport)
        val extra = (width - minimum) / (columns.size + if (numeric.first()) 0 else 1)
        fun cellWidth(i: Int) = cellMin + extra * (if (i == 0 && !numeric[i]) 2 else 1)
        val maxBody = if (constraints.hasBoundedHeight) maxHeight else metrics.controlHeight * 7
        val gap = if (compact) 6.dp else metrics.gap + 4.dp
        Column(Modifier.width(viewport).clip(shape).background(colors.surface).border(1.dp, colors.line, shape)) {
            Row(Modifier.fillMaxWidth().padding(gap), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
                PaneTextField(query, Modifier.weight(1f).focusRequester(search).onPreviewKeyEvent { event ->
                    if (query.composition != null || event.type != KeyEventType.KeyDown) {
                        return@onPreviewKeyEvent false
                    }
                    when {
                        event.key == Key.Escape && query.text.isNotEmpty() -> clear()
                        event.key == Key.DirectionDown && visible.isNotEmpty() -> body.requestFocus()
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }, placeholder = searchPlaceholder)
                if (query.text.isNotEmpty()) {
                    PaneIconButton(PaneIcons.Close, "$searchPlaceholder · Esc",
                        enabled = query.composition == null) { clear() }
                }
                PaneBadge(visible.size.toString() + " / " + rows.size,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            // A single horizontal scroller aligns headings and cells. Avoid nesting unbounded scrolls.
            val scroller = if (width > viewport) Modifier.horizontalScroll(horizontal) else Modifier
            Column(scroller.width(width)) {
                Row(Modifier.fillMaxWidth().background(colors.canvas)) {
                    columns.forEachIndexed { index, column ->
                        val sorted = sortedBy == index
                        val arrow = if (!sorted) " ↕" else if (descending) " ↓" else " ↑"
                        val source = remember { MutableInteractionSource() }
                        val hovered by source.collectIsHoveredAsState()
                        val keyboard by source.collectIsFocusedAsState()
                        Box(Modifier.width(cellWidth(index)).heightIn(min = metrics.controlHeight)
                            .background(if (sorted || hovered) colors.tint else colors.canvas)
                            .then(if (keyboard) Modifier.border(2.dp, colors.accent) else Modifier)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(source, null, role = Role.Button) {
                                descending = sorted && !descending
                                sortedBy = index
                            }.padding(horizontal = gap, vertical = metrics.gap),
                            contentAlignment = if (numeric[index]) Alignment.CenterEnd else Alignment.CenterStart) {
                            PaneText(column.title + arrow, color = if (sorted) colors.accent else colors.muted,
                                weight = FontWeight.SemiBold, size = metrics.caption, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                if (visible.isNotEmpty()) {
                    val table = Modifier.fillMaxWidth().heightIn(max = maxBody)
                        .focusRequester(body).onFocusChanged { state ->
                            if (state.isFocused && !focused) {
                                cursor = visible.indexOfFirst { key(it) == selectedKey }.coerceAtLeast(0)
                            }
                            focused = state.isFocused
                        }.onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val page = (scroll.layoutInfo.visibleItemsInfo.size - 1).coerceAtLeast(1)
                            when (event.key) {
                                Key.DirectionDown -> cursor = (cursor + 1).coerceAtMost(visible.lastIndex)
                                Key.DirectionUp -> cursor = (cursor - 1).coerceAtLeast(0)
                                Key.PageDown -> cursor = (cursor + page).coerceAtMost(visible.lastIndex)
                                Key.PageUp -> cursor = (cursor - page).coerceAtLeast(0)
                                Key.MoveHome -> cursor = 0
                                Key.MoveEnd -> cursor = visible.lastIndex
                                Key.Escape -> search.requestFocus()
                                Key.Enter, Key.NumPadEnter, Key.Spacebar -> onSelect(visible[cursor])
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        }.focusable()
                    LazyColumn(table, state = scroll) {
                        items(visible.size, key = { key(visible[it]) }) { index ->
                            val row = visible[index]
                            val chosen = key(row) == selectedKey
                            val active = focused && cursor == index
                            val source = remember { MutableInteractionSource() }
                            val hovered by source.collectIsHoveredAsState()
                            val pressed by source.collectIsPressedAsState()
                            val target = when {
                                pressed -> colors.accent.copy(alpha = .18f)
                                chosen && hovered -> colors.accent.copy(alpha = .15f)
                                chosen -> colors.tint
                                hovered || active -> colors.accent.copy(alpha = .07f)
                                else -> colors.surface
                            }
                            val fill = if (reduce) null else animateColorAsState(target, tween(100))
                            val motion = if (reduce) Modifier else Modifier.animateItem(
                                fadeInSpec = null, fadeOutSpec = null, placementSpec = tween(PaneMotion.Selection))
                            Row(motion.fillMaxWidth().heightIn(min = metrics.controlHeight + 6.dp)
                                .drawBehind {
                                    drawRect(fill?.value ?: target)
                                    if (index != visible.lastIndex) drawLine(colors.line, Offset(0f, size.height),
                                        Offset(size.width, size.height), 1.dp.toPx())
                                    if (chosen) {
                                        val x = if (layoutDirection == LayoutDirection.Ltr) 1.5.dp.toPx()
                                            else size.width - 1.5.dp.toPx()
                                        drawLine(colors.accent, Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                                    }
                                }
                                .then(if (active) Modifier.border(2.dp, colors.accent) else Modifier)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .focusProperties { canFocus = false }
                                .selectable(chosen, source, null, role = Role.Button) {
                                    body.requestFocus()
                                    cursor = index
                                    onSelect(row)
                                }.padding(vertical = metrics.gap + 1.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                columns.forEachIndexed { i, column ->
                                    Box(Modifier.width(cellWidth(i)).padding(horizontal = gap),
                                        contentAlignment = if (numeric[i]) Alignment.CenterEnd else Alignment.CenterStart) {
                                        PaneText(column.text(row),
                                            color = if (chosen) colors.accent else if (i == 0) colors.ink else colors.muted,
                                            weight = if (i == 0 || chosen) FontWeight.Medium else FontWeight.Normal,
                                            maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (width > viewport) {
                Canvas(Modifier.fillMaxWidth().height(4.dp).background(colors.canvas)) {
                    val length = size.width * (viewport / width)
                    val x = (size.width - length) * horizontal.value / horizontal.maxValue.coerceAtLeast(1)
                    drawLine(colors.muted.copy(alpha = .5f), Offset(x, center.y), Offset(x + length, center.y), size.height)
                }
            }
            if (visible.isEmpty()) {
                // Center the empty state in the visible viewport, not the entire horizontal track.
                Column(Modifier.fillMaxWidth().padding(metrics.inset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
                    Canvas(Modifier.size(28.dp)) {
                        drawCircle(colors.muted, size.width * .32f, center * .84f, style = Stroke(2.dp.toPx()))
                        drawLine(colors.muted, center * 1.3f, center * 1.8f, 2.dp.toPx(), StrokeCap.Round)
                    }
                    PaneText(emptyText, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.muted)
                }
            }
        }
    }
}
