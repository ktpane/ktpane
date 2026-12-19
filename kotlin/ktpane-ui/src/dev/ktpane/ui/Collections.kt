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
) {
    val colors = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    Column(modifier.fillMaxWidth().controlFrame(source, selected = selected)
        .selectable(selected, source, null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 14.dp, vertical = LocalPaneMetrics.current.gap + 2.dp)) {
        PaneText(label, color = if (selected) colors.accent else colors.ink, weight = FontWeight.Medium, maxLines = 1)
        if (description != null) PaneText(description, color = colors.muted, size = LocalPaneMetrics.current.caption, maxLines = 1)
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
