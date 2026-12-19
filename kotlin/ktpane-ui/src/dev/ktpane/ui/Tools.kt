@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.HtmlElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLSelectElement
import kotlin.math.*

@Composable
fun PaneFrame(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    Column(modifier.clip(RoundedCornerShape(metrics.radius + 4.dp))
        .background(palette.canvas).padding(metrics.gap)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = metrics.gap, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PaneText(title, Modifier.weight(1f).semantics { heading() }, weight = FontWeight.SemiBold, maxLines = 2)
            actions()
        }
        PaneCard(Modifier.fillMaxWidth(), padding = metrics.gap, content = content)
    }
}

@Composable
fun PaneTable(
    headers: List<String>,
    rows: List<List<String>>,
    modifier: Modifier = Modifier,
    minColumnWidth: Dp = 104.dp,
    emptyText: String = "暂无记录",
) {
    require(headers.isNotEmpty() && rows.all { it.size == headers.size })
    require(minColumnWidth > 0.dp)
    val colors = LocalPaneColors.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = if (constraints.hasBoundedWidth) maxOf(minColumnWidth, maxWidth / headers.size) else minColumnWidth
        val scroll = if (constraints.hasBoundedWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier
        Column(scroll.semantics {
            collectionInfo = CollectionInfo(rows.size + 1, headers.size)
        }) {
            @Composable
            fun line(row: Int, values: List<String>) {
                Row(Modifier.background(if (row == 0) colors.tint else colors.surface)) {
                    values.forEachIndexed { i, value ->
                        PaneText(value, Modifier.width(width).padding(LocalPaneMetrics.current.gap)
                            .semantics {
                                if (row == 0) heading()
                                collectionItemInfo = CollectionItemInfo(row, 1, i, 1)
                            }, weight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
                Spacer(Modifier.width(width * headers.size).height(1.dp).background(colors.line))
            }
            line(0, headers)
            if (rows.isEmpty()) PaneText(emptyText, Modifier.padding(12.dp), color = colors.muted)
            rows.forEachIndexed { i, row -> line(i + 1, row) }
        }
    }
}

/** Use the system WebView's select popup. The caller owns the selected option. */
@Composable
fun PaneNativeSelect(
    options: List<String>,
    selected: Int,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String = "选项",
    onSelect: (Int) -> Unit,
) {
    require(selected in options.indices)
    val change by rememberUpdatedState(onSelect)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    fun css(value: Color) = "#" + (value.toArgb() and 0xffffff).toString(16).padStart(6, '0')
    key(options.toList()) {
        HtmlElementView(
            factory = {
                (document.createElement("select") as HTMLSelectElement).apply {
                    options.forEachIndexed { index, text ->
                        val option = document.createElement("option")
                        option.textContent = text
                        option.setAttribute("value", index.toString())
                        appendChild(option)
                    }
                    addEventListener("change", {
                        if (selectedIndex >= 0) change(selectedIndex)
                    })
                }
            },
            modifier = modifier.fillMaxWidth().height(metrics.controlHeight),
            update = { select ->
                select.setAttribute("aria-label", label)
                select.style.cssText = "box-sizing:border-box;background:" + css(colors.surface) +
                    ";color:" + css(colors.ink) + ";font:inherit;padding:0 8px;border:1px solid " +
                    css(colors.line) + ";border-radius:" + metrics.radius.value + "px"
                select.selectedIndex = selected
                select.disabled = !enabled
            }
        )
    }
}

@Composable
fun PaneScrollHeader(
    title: String,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    subtitle: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalPaneColors.current
    val progress = (scroll.value / with(LocalDensity.current) { 64.dp.toPx() }).coerceIn(0f, 1f)
    Column(modifier) {
        Column(Modifier.fillMaxWidth().background(colors.surface)
            .padding(horizontal = 14.dp, vertical = (24 - 16 * progress).dp)) {
            PaneText(title, Modifier.semantics { heading() }, size = (25 - 9 * progress).sp,
                weight = FontWeight.SemiBold, maxLines = 1)
            if (progress < .95f && subtitle.isNotEmpty()) PaneText(subtitle, color = colors.muted, maxLines = 1)
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun PaneTableOfContents(
    sections: List<String>,
    current: Int,
    modifier: Modifier = Modifier,
    onNavigate: (Int) -> Unit,
) {
    require(current in sections.indices)
    val colors = LocalPaneColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        sections.forEachIndexed { i, section ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(3.dp).height(26.dp).background(if (current == i) colors.accent else colors.line))
                PaneListItem(section, current == i, Modifier.weight(1f)) { onNavigate(i) }
            }
        }
    }
}

@Composable
fun PaneFeedback(
    title: String,
    draft: TextFieldState,
    open: Boolean,
    onDismiss: () -> Unit,
    limit: Int = 500,
    cancelLabel: String = "取消",
    sendLabel: String = "提交",
    onSubmit: (String) -> Unit,
) {
    require(limit > 0)
    if (!open) return
    val count = draft.text.length
    val colors = LocalPaneColors.current
    PaneDialog(title, onDismissRequest = onDismiss, actions = {
        PaneButton(cancelLabel, style = PaneButtonStyle.Quiet, onClick = onDismiss)
        PaneButton(sendLabel, enabled = count <= limit && draft.text.isNotBlank() && draft.composition == null) {
            onSubmit(draft.text.toString())
        }
    }) {
        PaneTextArea(draft, Modifier.fillMaxWidth().height(114.dp).background(colors.canvas).padding(10.dp))
        PaneText("$count / $limit", color = if (count > limit) colors.danger else colors.muted)
    }
}

@Composable
fun PaneTapMenu(
    label: String,
    actions: List<String>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val origin = remember { androidx.compose.ui.focus.FocusRequester() }
    PaneButton(label, modifier.focusRequester(origin), enabled = actions.isNotEmpty()) { open = true }
    PaneSheet(open, label, { open = false }, returnFocus = origin) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEachIndexed { index, action ->
                PaneButton(action, Modifier.widthIn(min = 95.dp).heightIn(min = 64.dp),
                    style = PaneButtonStyle.Secondary) { open = false; onSelect(index) }
            }
        }
    }
}

@Composable
fun PaneShareSheet(
    title: String,
    summary: String,
    destinations: List<String>,
    open: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    PaneSheet(open, title, onDismiss) {
        PaneText(summary, color = LocalPaneColors.current.muted, maxLines = 3)
        destinations.forEachIndexed { i, target ->
            PaneButton(target, Modifier.fillMaxWidth(), style = PaneButtonStyle.Secondary) { onSelect(i) }
        }
    }
}

@Composable
fun PaneCommandDock(
    label: String,
    query: TextFieldState,
    results: List<String>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneButton(label, style = if (expanded) PaneButtonStyle.Primary else PaneButtonStyle.Secondary) {
            expanded = !expanded
        }
        if (expanded) {
            PaneSearchField(query, placeholder = label, onSearch = {})
            Column(Modifier.fillMaxWidth().heightIn(max = 205.dp).verticalScroll(rememberScrollState())) {
                results.forEachIndexed { i, option ->
                    PaneListItem(option, false) { onSelect(i); expanded = false }
                }
            }
        }
    }
}

/** A decorative work surface. Pointer tracking affects only its backdrop. */
@Composable
fun PaneCanvas(
    modifier: Modifier = Modifier,
    spacing: Dp = 18.dp,
    grid: Boolean = false,
    glow: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    require(spacing >= 6.dp)
    val colors = LocalPaneColors.current
    var pointer by remember { mutableStateOf(Offset.Unspecified) }
    Box(modifier.background(colors.canvas).pointerInput(glow) {
        if (glow) awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                pointer = if (event.type == PointerEventType.Exit) Offset.Unspecified
                    else event.changes.firstOrNull()?.position ?: Offset.Unspecified
            }
        }
    }) {
        Canvas(Modifier.matchParentSize()) {
            val step = spacing.toPx()
            val radius = step * 5
            if (glow && pointer != Offset.Unspecified) {
                drawCircle(colors.accent.copy(alpha = .065f), radius, pointer)
            }
            val cols = ceil(size.width / step).toInt()
            val rows = ceil(size.height / step).toInt()
            if (grid) {
                for (col in 0..cols) drawLine(colors.line, Offset(col * step, 0f), Offset(col * step, size.height))
                for (row in 0..rows) drawLine(colors.line, Offset(0f, row * step), Offset(size.width, row * step))
            } else for (col in 0..cols) for (row in 0..rows) {
                val at = Offset(step * (col + .5f), step * (row + .5f))
                val lit = glow && pointer != Offset.Unspecified && (at - pointer).getDistance() < radius
                drawCircle(if (lit) colors.accent else colors.muted.copy(alpha = .35f),
                    if (lit) 1.45.dp.toPx() else 1.dp.toPx(), at)
            }
        }
        content()
    }
}

/** Fit editor tools above a canvas and use an overlay when the inspector cannot fit. */
@Composable
fun PaneWorkbench(
    inspectorTitle: String,
    modifier: Modifier = Modifier,
    toolbar: @Composable RowScope.() -> Unit,
    inspector: @Composable ColumnScope.() -> Unit,
    footer: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    BoxWithConstraints(modifier) {
        val stacked = maxWidth < 620.dp
        var open by remember(stacked) { mutableStateOf(false) }
        val origin = remember { androidx.compose.ui.focus.FocusRequester() }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), content = toolbar)
                if (stacked) PaneButton(inspectorTitle, Modifier.focusRequester(origin)) { open = true }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f).fillMaxHeight(), content = content)
                if (!stacked) PaneInspector(inspectorTitle, Modifier.width(220.dp).fillMaxHeight(), content = inspector)
            }
            footer()
        }
        if (stacked) PaneDrawer(inspectorTitle, open, { open = false }, end = true, returnFocus = origin, content = inspector)
    }
}

/** Node positions are in logical canvas units, independent of browser zoom and pixel density. */
@Immutable
data class PaneNode(val id: String, val label: String, val x: Float, val y: Float)

@Composable
fun PaneFlow(
    nodes: List<PaneNode>,
    edges: List<Pair<String, String>>,
    onMove: (PaneNode) -> Unit,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
) {
    require(zoom in .25f..4f)
    val points = nodes.associateBy { it.id }
    require(points.size == nodes.size && nodes.all { it.x.isFinite() && it.y.isFinite() })
    val colors = LocalPaneColors.current
    val density = LocalDensity.current.density
    val unit = zoom * density
    var pan by remember { mutableStateOf(Offset.Zero) }
    fun position(node: PaneNode) = Offset(node.x, node.y) * unit + pan
    Box(modifier.clipToBounds().background(colors.canvas)) {
        Canvas(Modifier.matchParentSize().pointerInput(Unit) {
            detectDragGestures { change, delta -> change.consume(); pan += delta }
        }) {
            for ((a,b) in edges) {
                val from = points[a] ?: continue
                val to = points[b] ?: continue
                drawLine(colors.accent, position(from), position(to), 2.dp.toPx())
            }
        }
        nodes.forEach { node -> key(node.id) {
            val latest by rememberUpdatedState(node)
            val move by rememberUpdatedState(onMove)
            PaneButton(node.label, Modifier.offset {
                val p = position(node)
                IntOffset((p.x - 43 * density).roundToInt(), (p.y - 18 * density).roundToInt())
            }.width(86.dp).onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val d = when (event.key) {
                    Key.DirectionUp -> Offset(0f, -6f)
                    Key.DirectionDown -> Offset(0f, 6f)
                    Key.DirectionLeft -> Offset(-6f, 0f)
                    Key.DirectionRight -> Offset(6f, 0f)
                    else -> return@onPreviewKeyEvent false
                }
                onMove(node.copy(x = node.x + d.x, y = node.y + d.y))
                true
            }.pointerInput(unit) {
                detectDragGestures { change, delta ->
                    change.consume()
                    val p = latest
                    move(p.copy(x = p.x + delta.x / unit, y = p.y + delta.y / unit))
                }
            }, style = PaneButtonStyle.Secondary) {
                pan = Offset(100f * density, 80f * density) - Offset(node.x, node.y) * unit
            }
        } }
        PaneButton("↺", Modifier.align(Alignment.BottomEnd).padding(6.dp).semantics { contentDescription = "重置画布" },
            style = PaneButtonStyle.Quiet) { pan = Offset.Zero }
    }
}

@Immutable
data class PaneLaneCard(val id: String, val label: String)

@Composable
fun PaneLaneBoard(
    lanes: List<String>,
    cards: List<List<PaneLaneCard>>,
    modifier: Modifier = Modifier,
    onMove: (id: String, column: Int, row: Int) -> Unit,
) {
    require(lanes.size == cards.size && lanes.isNotEmpty())
    require(cards.flatten().map { it.id }.toSet().size == cards.sumOf { it.size })
    val colors = LocalPaneColors.current
    val density = LocalDensity.current
    var active by remember { mutableStateOf<String?>(null) }
    var restore by remember { mutableStateOf<String?>(null) }
    var displacement by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val laneWidth = if (constraints.hasBoundedWidth) maxOf(146.dp, maxWidth / lanes.size) else 146.dp
        val dx = with(density) { laneWidth.toPx() }
        val dy = with(density) { 52.dp.toPx() }
        val scroll = if (constraints.hasBoundedWidth) Modifier.horizontalScroll(rememberScrollState()) else Modifier
        Row(scroll) {
            lanes.forEachIndexed { col, label ->
                Column(Modifier.width(laneWidth).zIndex(if (cards[col].any { it.id == active }) 1f else 0f)
                    .padding(4.dp).background(colors.canvas).padding(6.dp)) {
                    PaneText(label + " · " + cards[col].size, Modifier.padding(6.dp), weight = FontWeight.Medium)
                    cards[col].forEachIndexed { row, card -> key(card.id) {
                        val focus = remember { FocusRequester() }
                        if (restore == card.id) LaunchedEffect(col, row) {
                            focus.requestFocus()
                            restore = null
                        }
                        fun move(x: Int, y: Int) {
                            val next = x.coerceIn(lanes.indices)
                            val last = cards[next].size - if (next == col) 1 else 0
                            val slot = y.coerceIn(0, last)
                            if (next != col || slot != row) onMove(card.id, next, slot)
                        }
                        val moving = active == card.id
                        PaneButton(card.label, Modifier.focusRequester(focus).height(52.dp).fillMaxWidth().padding(vertical = 4.dp)
                            .zIndex(if (moving) 2f else 0f)
                            .offset { if (moving) IntOffset(displacement.x.roundToInt(),displacement.y.roundToInt()) else IntOffset.Zero }
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (e.key) {
                                    Key.DirectionUp -> move(col, row - 1)
                                    Key.DirectionDown -> move(col, row + 1)
                                    Key.DirectionLeft -> move(col - 1, row)
                                    Key.DirectionRight -> move(col + 1, row)
                                    else -> return@onPreviewKeyEvent false
                                }
                                restore = card.id
                                true
                            }
                            .pointerInput(cards, dx, row, col) {
                                detectDragGestures(
                                    onDragStart = { active = card.id; displacement = Offset.Zero },
                                    onDragCancel = { active = null },
                                    onDragEnd = {
                                        active = null
                                        move(col + (displacement.x / dx).roundToInt(), row + (displacement.y / dy).roundToInt())
                                    }) { change, delta -> change.consume(); displacement += delta }
                            }, style = PaneButtonStyle.Secondary) {
                            restore = card.id
                            move((col + 1) % lanes.size, row)
                        }
                    } }
                }
            }
        }
    }
}

@Composable
fun PaneNotFound(
    title: String,
    action: String,
    modifier: Modifier = Modifier,
    code: String = "404",
    onAction: () -> Unit,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneCanvas(Modifier.fillMaxWidth().height(95.dp), spacing = 10.dp) {
            PaneText(code, Modifier.align(Alignment.Center), size = 42.sp, weight = FontWeight.Bold)
        }
        PaneText(title, Modifier.semantics { heading() }, size = 19.sp)
        PaneButton(action, onClick = onAction)
    }
}
