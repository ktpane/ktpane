package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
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
    val query = remember { TextFieldState() }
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

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
            PaneTextField(query, Modifier.weight(1f), placeholder = searchPlaceholder)
            PaneBadge("${visible.size} / ${rows.size}")
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            // One horizontal scroller keeps column headings aligned with virtualized rows.
            val minimum = 124.dp * columns.size
            val width = if (constraints.hasBoundedWidth) maxOf(minimum, maxWidth) else minimum
            Column(Modifier.horizontalScroll(rememberScrollState()).width(width)) {
                Row(Modifier.fillMaxWidth().background(colors.canvas)) {
                    columns.forEachIndexed { index, column ->
                        val arrow = when {
                            index != sortedBy -> " ↕"
                            descending -> " ↓"
                            else -> " ↑"
                        }
                        PaneButton(column.title + arrow, Modifier.weight(1f), style = PaneButtonStyle.Quiet) {
                            descending = index == sortedBy && !descending
                            sortedBy = index
                        }
                    }
                }
                if (visible.isEmpty()) {
                    PaneText(emptyText, Modifier.padding(12.dp), color = colors.muted)
                } else {
                    // Keep one Tab stop for the whole list, even as rows scroll out of composition.
                    val table = Modifier.fillMaxWidth().heightIn(max = 232.dp)
                        .focusRequester(body).onFocusChanged { state ->
                            if (state.isFocused && !focused) {
                                cursor = visible.indexOfFirst { key(it) == selectedKey }.coerceAtLeast(0)
                            }
                            focused = state.isFocused
                        }.onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionDown -> cursor = (cursor + 1).coerceAtMost(visible.lastIndex)
                                Key.DirectionUp -> cursor = (cursor - 1).coerceAtLeast(0)
                                Key.MoveHome -> cursor = 0
                                Key.MoveEnd -> cursor = visible.lastIndex
                                Key.Enter, Key.NumPadEnter, Key.Spacebar -> onSelect(visible[cursor])
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        }.focusable()
                    LazyColumn(table, state = scroll) {
                        items(visible.size, key = { key(visible[it]) }) { index ->
                            val row = visible[index]
                            val chosen = key(row) == selectedKey
                            val source = remember { MutableInteractionSource() }
                            val outline = if (focused && cursor == index) Modifier.border(2.dp, colors.accent)
                                else Modifier
                            Row(Modifier.fillMaxWidth().controlFrame(source, selected = chosen).then(outline)
                                .focusProperties { canFocus = false }
                                .selectable(chosen, source, null, role = Role.Button) {
                                    body.requestFocus()
                                    cursor = index
                                    onSelect(row)
                                }.padding(vertical = LocalPaneMetrics.current.gap + 2.dp)) {
                                columns.forEach { column ->
                                    PaneText(column.text(row), Modifier.weight(1f).padding(horizontal = 10.dp),
                                        color = if (chosen) colors.accent else colors.ink,
                                        weight = if (chosen) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
