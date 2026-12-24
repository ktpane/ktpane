package dev.ktpane.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Only visible rows are composed. Provide stable, unique keys for filtered or sorted data. */
@Composable
fun <T> PaneList(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    spacing: Dp = 4.dp,
    state: LazyListState = rememberLazyListState(),
    content: @Composable (T) -> Unit,
) {
    LazyColumn(modifier, state = state, verticalArrangement = Arrangement.spacedBy(spacing)) {
        items(items, key = key) { content(it) }
    }
}

/** Uses the actual available width to determine the number of columns. */
@Composable
fun <T> PaneGrid(
    items: List<T>,
    key: (T) -> Any,
    modifier: Modifier = Modifier,
    minCellWidth: Dp = 200.dp,
    spacing: Dp = 12.dp,
    state: LazyGridState = rememberLazyGridState(),
    content: @Composable (T) -> Unit,
) {
    LazyVerticalGrid(
        GridCells.Adaptive(minCellWidth), modifier, state = state,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(spacing)
    ) {
        items(items, key = key) { content(it) }
    }
}

@Composable
fun PaneListItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    description: String? = null,
    onClick: () -> Unit,
) = PaneListItem(label, selected, modifier, description, true, null, null, null, onClick)

/**
 * Selectable row with optional leading visual and sibling trailing actions.
 * [trailing] sits outside the row's selectable target so its buttons keep their own
 * semantics and never trigger the row's click.
 */
@Composable
fun PaneListItem(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    description: String? = null,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    Row(modifier.fillMaxWidth().controlFrame(source, enabled = enabled, selected = selected)
        .padding(horizontal = 14.dp, vertical = LocalPaneMetrics.current.gap + 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f)
            .selectable(selected, source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                if (contentDescription != null) this.contentDescription = contentDescription
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LocalPaneMetrics.current.gap)) {
            if (leading != null) {
                Box(Modifier.clearAndSetSemantics {}, contentAlignment = Alignment.Center) { leading() }
            }
            Column(Modifier.weight(1f)) {
                PaneText(label, color = if (selected) colors.accent else colors.ink, weight = FontWeight.Medium, maxLines = 1)
                if (!description.isNullOrBlank()) {
                    PaneText(description, color = colors.muted, size = LocalPaneMetrics.current.caption, maxLines = 1)
                }
            }
        }
        if (trailing != null) {
            Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

@Composable
fun PaneProgress(value: Float, modifier: Modifier = Modifier) {
    val colors = LocalPaneColors.current
    val progress = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f
    val displayed = if (paneReduceMotion()) progress else animateFloatAsState(progress, tween(140)).value
    Box(modifier.fillMaxWidth().height(7.dp)
        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }
        .background(colors.tint, CircleShape)) {
        Box(Modifier.fillMaxWidth(displayed).fillMaxHeight().background(colors.accent, CircleShape))
    }
}

@Composable
fun PaneBadge(text: String, modifier: Modifier = Modifier) {
    val colors = LocalPaneColors.current
    Box(modifier.background(colors.tint, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center) {
        PaneText(text, color = colors.accent, size = LocalPaneMetrics.current.caption, weight = FontWeight.Medium, maxLines = 1)
    }
}

/** Offset is relative to the unoccluded list viewport, in physical pixels. */
data class PaneReadingAnchor(
    val key: Any, val offset: Int, val index: Int = 0,
    /** Nearest visible neighbours, in order of preference, for a removed row. */
    val neighbours: List<Any> = emptyList(),
)

fun LazyListState.readingAnchor(): PaneReadingAnchor? {
    val view = layoutInfo
    val item = view.visibleItemsInfo.firstOrNull {
        it.offset >= view.viewportStartOffset && it.offset + it.size <= view.viewportEndOffset
    } ?: view.visibleItemsInfo.firstOrNull { it.offset + it.size > view.viewportStartOffset } ?: return null
    val neighbours = view.visibleItemsInfo.filter { it.index != item.index }
        .sortedWith(compareBy({ kotlin.math.abs(it.index - item.index) }, { -it.index }))
        .map { it.key }
    return PaneReadingAnchor(item.key, item.offset - view.viewportStartOffset, item.index, neighbours)
}

/** Restore by key, falling back to the next surviving row if it was removed. */
suspend fun LazyListState.restoreAnchor(anchor: PaneReadingAnchor, keys: List<Any>) {
    if (keys.isEmpty()) return
    val exact = keys.indexOf(anchor.key)
    val index = if (exact >= 0) exact else anchor.neighbours.firstNotNullOfOrNull { key ->
        keys.indexOf(key).takeIf { it >= 0 }
    }
    if (index == null) scrollToItem(anchor.index.coerceIn(keys.indices))
    else scrollToItem(index, -anchor.offset)
}
