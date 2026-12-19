@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.HtmlElementView
import androidx.compose.ui.zIndex
import kotlin.math.*
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLSelectElement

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
        val fits = constraints.hasBoundedWidth && minColumnWidth * headers.size <= maxWidth
        val width = if (fits) maxWidth / headers.size else minColumnWidth
        val state = rememberScrollState()
        val scroll = if (constraints.hasBoundedWidth && !fits) Modifier.horizontalScroll(state) else Modifier
        val numeric = remember(headers, rows) {
            headers.indices.map { i -> rows.isNotEmpty() && rows.take(16).all {
                it[i].trim().toDoubleOrNull()?.isFinite() == true
            } }
        }
        val gap = if (width < 104.dp) 5.dp else LocalPaneMetrics.current.gap
        Column {
            Column(scroll.semantics {
                collectionInfo = CollectionInfo(rows.size + 1, headers.size)
            }) {
                @Composable
                fun line(row: Int, values: List<String>) {
                    Row(Modifier.background(if (row == 0) colors.canvas else colors.surface),
                        verticalAlignment = Alignment.CenterVertically) {
                        values.forEachIndexed { i, value ->
                            // Distribute the remaining whole pixels instead of rounding each column up.
                            val cell = if (fits) Modifier.weight(1f) else Modifier.width(width)
                            Box(cell.heightIn(min = LocalPaneMetrics.current.controlHeight)
                                .padding(horizontal = gap, vertical = LocalPaneMetrics.current.gap),
                                contentAlignment = if (numeric[i]) Alignment.CenterEnd else Alignment.CenterStart) {
                                PaneText(value, Modifier.semantics {
                                        if (row == 0) heading()
                                        collectionItemInfo = CollectionItemInfo(row, 1, i, 1)
                                    }, color = if (row == 0) colors.muted else colors.ink,
                                    weight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal)
                            }
                        }
                    }
                    Spacer(Modifier.width(width * headers.size).height(1.dp).background(colors.line))
                }
                line(0, headers)
                rows.forEachIndexed { i, row -> line(i + 1, row) }
            }
            if (rows.isEmpty()) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                PaneText(emptyText, color = colors.muted)
            }
            if (!fits && state.maxValue in 1 until Int.MAX_VALUE) {
                Canvas(Modifier.fillMaxWidth().height(4.dp).background(colors.canvas)) {
                    val length = size.width * size.width / (size.width + state.maxValue)
                    val x = (size.width - length) * state.value / state.maxValue.coerceAtLeast(1)
                    drawLine(colors.muted.copy(alpha = .5f), Offset(x, center.y), Offset(x + length, center.y), size.height)
                }
            }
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
                select.style.cssText = "box-sizing:border-box;width:100%;height:100%;background:" + css(colors.surface) +
                    ";color:" + css(colors.ink) + ";font:inherit;font-size:" + metrics.body.value +
                    "px;padding:0 10px;border:1px solid " + css(colors.line) +
                    ";border-radius:" + metrics.radius.value + "px;outline-color:" + css(colors.accent) +
                    if (enabled) ";cursor:pointer" else ";opacity:.55;cursor:not-allowed"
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
    val progress = if (paneReduceMotion()) 1f
        else (scroll.value / with(LocalDensity.current) { 64.dp.toPx() }).coerceIn(0f, 1f)
    Column(modifier) {
        Column(Modifier.fillMaxWidth().background(colors.surface)
            .padding(horizontal = 14.dp, vertical = (24 - 16 * progress).dp)) {
            PaneText(title, Modifier.semantics { heading() }, size = (25 - 9 * progress).sp,
                weight = FontWeight.SemiBold, maxLines = 1)
            if (subtitle.isNotEmpty()) {
                val fraction = if (paneReduceMotion()) 1f else 1f - progress
                Box(Modifier.height(21.dp * fraction).clipToBounds().graphicsLayer { alpha = fraction }) {
                    PaneText(subtitle, color = colors.muted, maxLines = 1)
                }
            }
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
                val progress = selectionProgress(current == i)
                Spacer(Modifier.width(3.dp).height(26.dp)
                    .background(androidx.compose.ui.graphics.lerp(colors.line, colors.accent, progress)))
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
    emptyText: String = "没有匹配的命令",
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val trigger = remember { FocusRequester() }
    val editor = remember { FocusRequester() }
    var cursor by remember(query.text.toString(), results, expanded) { mutableIntStateOf(0) }
    val scroll = rememberLazyListState()
    fun close() {
        expanded = false
        trigger.requestFocus()
    }
    fun choose(i: Int) {
        if (query.composition != null || i !in results.indices) return
        close()
        onSelect(i)
    }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButton(label, Modifier.focusRequester(trigger),
            style = if (expanded) PaneButtonStyle.Primary else PaneButtonStyle.Secondary) {
            if (expanded) close() else expanded = true
        }
        if (expanded) {
            LaunchedEffect(Unit) { editor.requestFocus() }
            LaunchedEffect(cursor, results) {
                if (results.isNotEmpty() && (cursor == 0 || scroll.layoutInfo.visibleItemsInfo.none {
                        it.index == cursor && it.offset >= 0 && it.offset + it.size <= scroll.layoutInfo.viewportEndOffset
                    })) scroll.scrollToItem(cursor)
            }
            Column(Modifier.fillMaxWidth().overlayEntrance().onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown || query.composition != null) return@onPreviewKeyEvent false
                when {
                    it.key == Key.Escape -> close()
                    results.isEmpty() -> return@onPreviewKeyEvent false
                    it.key == Key.DirectionDown -> cursor = (cursor + 1) % results.size
                    it.key == Key.DirectionUp -> cursor = (cursor + results.lastIndex) % results.size
                    else -> return@onPreviewKeyEvent false
                }
                true
            }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneSearchField(query, Modifier.focusRequester(editor), placeholder = label,
                    onSearch = { choose(cursor) })
                if (results.isEmpty()) {
                    PaneText(emptyText, Modifier.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = LocalPaneColors.current.muted)
                } else {
                    PaneList(results.indices.toList(), key = { it }, state = scroll,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 205.dp)) { i ->
                        PaneListItem(results[i], cursor == i) { choose(i) }
                    }
                }
            }
        }
    }
}

/** Keep calls with the selection callback as the fifth positional argument. */
@Composable
fun PaneCommandDock(
    label: String, query: TextFieldState, results: List<String>, modifier: Modifier, onSelect: (Int) -> Unit,
) = PaneCommandDock(label, query, results, modifier, emptyText = "没有匹配的命令", onSelect = onSelect)

// Keep the last drawn centre during exit. Re-entering can interrupt the fade
// without restarting the brightness or teleporting across the canvas.
private class CanvasLight(private val scope: CoroutineScope) {
    var center by mutableStateOf(Offset.Zero)
        private set
    var strength by mutableFloatStateOf(0f)
        private set
    private var destination: Offset? = null
    private var job: Job? = null
    private var progress = 0f
    private var reduced = false

    fun setReducedMotion(value: Boolean) {
        if (reduced == value) return
        reduced = value
        if (value) move(destination)
    }

    fun move(to: Offset?) {
        destination = to
        if (to != null && (progress == 0f || reduced)) center = to
        if (reduced) {
            job?.cancel()
            progress = if (to != null) 1f else 0f
            strength = progress
            return
        }
        if (job?.isActive == true || (to == null && progress == 0f)) return
        job = scope.launch {
            var previous = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                val ms = (now - previous).coerceIn(0L, 48_000_000L) / 1_000_000f
                previous = now
                val target = destination
                if (target == null) {
                    progress = max(0f, progress - ms / PaneMotion.Overlay)
                } else {
                    progress = min(1f, progress + ms / PaneMotion.Hover)
                    val delta = target - center
                    center = if (delta.getDistanceSquared() < .0625f) target
                        else center + delta * (1f - exp(-ms / 26f))
                }
                strength = progress * progress * (3f - 2f * progress)
                if (target == null && progress == 0f || target == center && progress == 1f) break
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
    require(spacing >= 6.dp && spacing.value.isFinite())
    val colors = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    val light = remember { CanvasLight(scope) }
    val reduced = paneReduceMotion()
    SideEffect { light.setReducedMotion(reduced) }
    Box(modifier.clipToBounds().background(colors.canvas).pointerInput(glow) {
        if (glow) try {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull() ?: continue
                    val pos = change.position
                    val left = event.type == PointerEventType.Exit ||
                        (change.type == PointerType.Touch && !change.pressed) ||
                        pos.x < 0 || pos.y < 0 || pos.x >= size.width || pos.y >= size.height
                    light.move(if (left) null else pos)
                }
            }
        } finally {
            light.move(null)
        }
    }) {
        Spacer(Modifier.matchParentSize().drawWithCache {
            val step = spacing.toPx()
            val cols = ceil(size.width / step).toInt()
            val rows = ceil(size.height / step).toInt()
            val bounds = size
            val background = buildList<Offset> {
                if (grid) {
                    for (col in 0 until cols) {
                        add(Offset(col * step, 0f))
                        add(Offset(col * step, bounds.height))
                    }
                    for (row in 0 until rows) {
                        add(Offset(0f, row * step))
                        add(Offset(bounds.width, row * step))
                    }
                } else for (col in 0 until cols) for (row in 0 until rows) {
                    add(Offset(step * (col + .5f), step * (row + .5f)))
                }
            }
            val line = if (grid) colors.line else colors.muted.copy(alpha = .34f)
            val mode = if (grid) PointMode.Lines else PointMode.Points
            val stroke = if (grid) 1.dp.toPx() else 2.dp.toPx()
            val cap = if (grid) StrokeCap.Butt else StrokeCap.Round
            onDrawBehind {
                drawPoints(background, mode, line, stroke, cap)
                val mix = if (glow) light.strength else 0f
                if (mix <= 0f) return@onDrawBehind
                val pointer = light.center
                val radius = step.coerceIn(12.dp.toPx(), 26.dp.toPx()) * (4f + mix * 2f)
                val gradient = Brush.radialGradient(
                    listOf(colors.accent.copy(alpha = .18f * mix),
                        colors.accent.copy(alpha = .07f * mix), colors.accent.copy(alpha = 0f)),
                    pointer, radius)
                drawCircle(gradient, radius, pointer)
                if (grid) {
                    val highlight = Brush.radialGradient(
                        listOf(colors.accent.copy(alpha = .68f * mix), colors.accent.copy(alpha = 0f)),
                        pointer, radius)
                    drawPoints(background, mode, highlight, stroke, cap)
                } else {
                    // Only revisit dots covered by the light, even on a large workspace.
                    val x0 = max(0, floor((pointer.x - radius) / step).toInt())
                    val x1 = min(cols - 1, ceil((pointer.x + radius) / step).toInt())
                    val y0 = max(0, floor((pointer.y - radius) / step).toInt())
                    val y1 = min(rows - 1, ceil((pointer.y + radius) / step).toInt())
                    for (x in x0..x1) for (y in y0..y1) {
                        val at = background[x * rows + y]
                        val t = 1f - (at - pointer).getDistance() / radius
                        if (t <= 0f) continue
                        val strength = t * t * (3f - 2f * t) * mix
                        drawCircle(colors.accent.copy(alpha = strength), (1f + strength * .9f).dp.toPx(), at)
                    }
                }
            }
        })
        content()
    }
}

/** Keep tool commands and status in view while the canvas and inspector share the remaining height. */
@Composable
fun PaneWorkbench(
    inspectorTitle: String,
    modifier: Modifier = Modifier,
    toolbar: @Composable RowScope.() -> Unit,
    inspector: @Composable ColumnScope.() -> Unit,
    footer: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val shape = RoundedCornerShape(metrics.radius + 4.dp)
    val duration = if (paneReduceMotion()) 0 else 170
    val gap = metrics.gap.coerceAtLeast(5.dp)
    val inspectorScroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxWidth().height(372.dp).clip(shape)
        .background(colors.surface).border(1.dp, colors.line, shape).padding(1.dp)) {
        val stacked = maxWidth < 620.dp
        val width = maxWidth
        val rail = (width * .31f).coerceIn(204.dp, 280.dp)
        var open by remember(stacked) { mutableStateOf(false) }
        val origin = remember { FocusRequester() }
        val fields: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().verticalScroll(inspectorScroll).padding(bottom = gap),
                verticalArrangement = Arrangement.spacedBy(gap), content = inspector)
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = gap, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap)) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp), content = toolbar)
                if (stacked) PaneButton(inspectorTitle, Modifier.focusRequester(origin).widthIn(max = width * .46f),
                    style = PaneButtonStyle.Secondary) { open = true }
            }
            PaneSeparator()
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().clipToBounds().background(colors.canvas), content = content)
                AnimatedVisibility(!stacked,
                    enter = expandHorizontally(tween(duration), expandFrom = Alignment.End) + fadeIn(tween(duration)),
                    exit = shrinkHorizontally(tween(duration), shrinkTowards = Alignment.End) + fadeOut(tween(duration))) {
                    Row(Modifier.width(rail).fillMaxHeight()) {
                        Box(Modifier.width(1.dp).fillMaxHeight().background(colors.line))
                        Column(Modifier.weight(1f).padding(horizontal = gap + 4.dp)) {
                            PaneText(inspectorTitle, Modifier.semantics { heading() }.padding(vertical = gap + 3.dp),
                                weight = FontWeight.SemiBold, maxLines = 1)
                            PaneSeparator()
                            Box(Modifier.weight(1f).padding(top = gap)) { fields() }
                        }
                    }
                }
            }
            PaneSeparator()
            Box(Modifier.fillMaxWidth().padding(horizontal = gap + 4.dp)) { footer() }
        }
        if (stacked) PaneDrawer(inspectorTitle, open, { open = false }, end = true,
            returnFocus = origin, width = minOf(310.dp, width)) { fields() }
    }
}

/** Node centers are logical coordinates. Pan and zoom affect the view, never the saved graph. */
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
    val reduce = paneReduceMotion()
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius + 3.dp)
    var pan by remember { mutableStateOf(Offset.Zero) }
    var panning by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var fitted by remember(zoom) { mutableStateOf<Pair<Float, Offset>?>(null) }
    val fit = fitted != null
    val focusNode = selected?.let { points[it] }
    val move by rememberUpdatedState(onMove)
    BoxWithConstraints(modifier.fillMaxWidth().height(270.dp).clip(shape)
        .background(colors.canvas).border(1.dp, colors.line, shape)) {
        val width = maxWidth.value * density
        val height = (maxHeight - 40.dp).coerceAtLeast(1.dp).value * density
        val center = Offset(width / 2, height / 2)
        val minX = nodes.minOfOrNull { it.x } ?: 0f
        val maxX = nodes.maxOfOrNull { it.x } ?: 0f
        val minY = nodes.minOfOrNull { it.y } ?: 0f
        val maxY = nodes.maxOfOrNull { it.y } ?: 0f
        val scaleToFit = min((width / density - 128) / (maxX - minX).coerceAtLeast(1f),
            (height / density - 68) / (maxY - minY).coerceAtLeast(1f)).coerceIn(.25f, 1.2f)
        val target = fitted?.first ?: zoom
        val duration = if (reduce || panning || dragging != null) 0 else 140
        val scale by animateFloatAsState(target, tween(duration))
        val origin = (fitted?.let { center - it.second * target * density } ?: (center * (1f - target))) +
            pan * target * density
        val offset by animateOffsetAsState(origin, tween(duration))
        val unit = scale * density
        val nodeWidth = (96 * scale.coerceIn(.76f, 1.22f)).dp
        val nodeHeight = (40 * scale.coerceIn(.86f, 1.16f)).dp
        val half = Offset(nodeWidth.value, nodeHeight.value) * (density / 2)
        fun position(node: PaneNode) = Offset(node.x, node.y) * unit + offset
        val currentUnit by rememberUpdatedState(unit)
        fun reveal(p: Offset) {
            val delta = Offset(
                p.x.coerceIn(min(half.x, center.x), max(center.x, width - half.x)) - p.x,
                p.y.coerceIn(min(half.y, center.y), max(center.y, height - half.y)) - p.y)
            if (delta != Offset.Zero) pan += delta / unit
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                Canvas(Modifier.matchParentSize().pointerInput(zoom, fit) {
                    detectDragGestures(
                        onDragStart = { panning = true },
                        onDragEnd = { panning = false },
                        onDragCancel = { panning = false }
                    ) { change, delta ->
                        change.consume()
                        pan += delta / currentUnit
                    }
                }) {
                    val step = 20.dp.toPx() * scale.coerceIn(.65f, 1.75f)
                    for (col in 0..ceil(size.width / step).toInt()) {
                        for (row in 0..ceil(size.height / step).toInt()) {
                            drawCircle(colors.muted.copy(alpha = .28f), .95.dp.toPx(),
                                Offset(offset.x % step + col * step, offset.y % step + row * step))
                        }
                    }
                    for ((a, b) in edges) {
                        val start = points[a]?.let(::position) ?: continue
                        val end = points[b]?.let(::position) ?: continue
                        val d = end - start
                        val horizontal = abs(d.x) > half.x * 2 || abs(d.y) < half.y * 2
                        val direction = if (horizontal) Offset(if (d.x >= 0) 1f else -1f, 0f)
                            else Offset(0f, if (d.y >= 0) 1f else -1f)
                        val port = direction * (if (horizontal) half.x else half.y)
                        val from = start + port
                        val to = end - port
                        val bend = direction * max(12.dp.toPx(), (to - from).getDistance() * .38f)
                        val route = Path().apply {
                            moveTo(from.x, from.y)
                            cubicTo(from.x + bend.x, from.y + bend.y, to.x - bend.x, to.y - bend.y, to.x, to.y)
                        }
                        val ink = if (selected == a || selected == b) colors.accent else colors.muted
                        drawPath(route, ink, style = Stroke(1.7.dp.toPx()))
                        val base = to - direction * 7.dp.toPx()
                        val wing = Offset(direction.y, -direction.x) * 4.dp.toPx()
                        drawLine(ink, base - wing, to, 1.8.dp.toPx(), StrokeCap.Round)
                        drawLine(ink, base + wing, to, 1.8.dp.toPx(), StrokeCap.Round)
                        drawCircle(ink, 3.dp.toPx(), from)
                    }
                }
                nodes.forEach { node -> key(node.id) {
                    val latest by rememberUpdatedState(node)
                    val focus = remember { FocusRequester() }
                    val source = remember { MutableInteractionSource() }
                    val hover by source.collectIsHoveredAsState()
                    val focused by source.collectIsFocusedAsState()
                    val active = focused || selected == node.id
                    val tint by animateColorAsState(if (active) colors.tint else colors.surface, tween(duration))
                    val frame = RoundedCornerShape(9.dp)
                    val moving = dragging == node.id
                    Box(Modifier.absoluteOffset {
                        val p = position(node) - half
                        IntOffset(p.x.roundToInt(), p.y.roundToInt())
                    }.size(nodeWidth, nodeHeight).zIndex(if (moving) 3f else if (active) 2f else 1f)
                        .focusRequester(focus)
                        .onFocusChanged { if (it.isFocused) { selected = node.id; reveal(position(node)) } }
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val step = if (e.isShiftPressed) 24f else 6f
                            val delta = when (e.key) {
                                Key.DirectionUp -> Offset(0f, -step)
                                Key.DirectionDown -> Offset(0f, step)
                                Key.DirectionLeft -> Offset(-step, 0f)
                                Key.DirectionRight -> Offset(step, 0f)
                                else -> return@onPreviewKeyEvent false
                            }
                            val next = node.copy(x = node.x + delta.x, y = node.y + delta.y)
                            reveal(position(next))
                            move(next)
                            true
                        }
                        .pointerInput(node.id) {
                            var cursor = Offset.Zero
                            detectDragGestures(onDragStart = {
                                cursor = Offset(latest.x, latest.y)
                                dragging = node.id
                                focus.requestFocus()
                            }, onDragEnd = { dragging = null }, onDragCancel = { dragging = null }) { change, delta ->
                                change.consume()
                                cursor += delta / currentUnit
                                move(latest.copy(x = cursor.x, y = cursor.y))
                            }
                        }
                        .clip(frame).background(tint)
                        .border(if (focused) 2.dp else 1.dp, if (active || hover) colors.accent else colors.line, frame)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(source, null, role = Role.Button) {
                            focus.requestFocus()
                            fitted = null
                            pan = center / density - Offset(node.x, node.y)
                        }.padding(horizontal = 5.dp), contentAlignment = Alignment.Center) {
                        PaneText(node.label, color = if (active) colors.accent else colors.ink, size = 13.sp,
                            weight = FontWeight.Medium, maxLines = 1)
                    }
                } }
            }
            Row(Modifier.fillMaxWidth().height(40.dp).background(colors.surface).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneText((scale * 100).roundToInt().toString() + "%", size = 12.sp, weight = FontWeight.Medium)
                PaneText(focusNode?.let { it.label + "  ·  " + it.x.roundToInt() + ", " + it.y.roundToInt() } ?: "",
                    Modifier.weight(1f), size = 12.sp, maxLines = 1, color = colors.muted)
                PaneButton("Fit", style = if (fit) PaneButtonStyle.Secondary else PaneButtonStyle.Quiet,
                    enabled = nodes.isNotEmpty()) {
                    fitted = scaleToFit to Offset((minX + maxX) / 2, (minY + maxY) / 2)
                    pan = Offset.Zero
                }
                PaneIconButton(PaneIcons.Refresh, "重置画布") { fitted = null; pan = Offset.Zero }
            }
        }
    }
}

@Immutable
data class PaneLaneCard(val id: String, val label: String, val detail: String = "")

/** Move cards in one coordinate space so drops, focus and animations survive a change of column. */
@Composable
fun PaneLaneBoard(
    lanes: List<String>,
    cards: List<List<PaneLaneCard>>,
    modifier: Modifier = Modifier,
    onMove: (id: String, column: Int, row: Int) -> Unit,
) {
    require(lanes.size == cards.size && lanes.isNotEmpty())
    val slots = cards.flatMapIndexed { col, items -> items.mapIndexed { row, card -> Triple(col, row, card) } }
    require(slots.map { it.third.id }.distinct().size == slots.size)
    val colors = LocalPaneColors.current
    val density = LocalDensity.current
    val reduced = paneReduceMotion()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val direction = if (rtl) -1 else 1
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    var active by remember { mutableStateOf<String?>(null) }
    var restore by remember { mutableStateOf<String?>(null) }
    var displacement by remember { mutableStateOf(Offset.Zero) }
    var scrollStart by remember { mutableStateOf(Offset.Zero) }
    val source = slots.firstOrNull { it.third.id == active }
    val update by rememberUpdatedState(onMove)
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val lane = if (constraints.hasBoundedWidth) maxOf(154.dp, maxWidth / lanes.size) else 180.dp
        val header = 46.dp
        val rowHeight = if (slots.any { it.third.detail.isNotBlank() }) 76.dp else 58.dp
        val boardHeight = maxOf(minHeight, header + rowHeight * max(2, cards.maxOf { it.size }) + 16.dp)
        val dx = with(density) { lane.roundToPx().toFloat() }
        val dy = with(density) { rowHeight.roundToPx().toFloat() }
        val head = with(density) { header.roundToPx() }
        fun scrolls() = Offset(horizontal.value.toFloat(), vertical.value.toFloat())
        fun movement() = displacement + scrolls() - scrollStart
        fun target(col: Int, row: Int): Pair<Int, Int> {
            val distance = movement()
            val x = (col + (distance.x / dx).roundToInt()).coerceIn(lanes.indices)
            val last = cards[x].size - if (x == col) 1 else 0
            return x to (row + (distance.y / dy).roundToInt()).coerceIn(0, last)
        }
        val drop = source?.let { target(it.first, it.second) }
        val scrolling = if (constraints.hasBoundedWidth) Modifier.horizontalScroll(horizontal) else Modifier
        val clipped = if (constraints.hasBoundedHeight) Modifier.verticalScroll(vertical) else Modifier
        // Scroll the board when a dragged card approaches the viewport edge, without moving the pointer.
        LaunchedEffect(active, dx, dy) {
            val origin = source ?: return@LaunchedEffect
            val edge = 36 * density.density
            fun speed(center: Float, viewport: Int): Float = when {
                viewport <= 0 -> 0f
                center < edge -> -1f
                center > viewport - edge -> 1f
                else -> 0f
            }
            var last = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                val step = (now - last).coerceAtMost(50_000_000L) / 1_000_000_000f * density.density * 340
                last = now
                val at = displacement - scrollStart
                val x = (origin.first + .5f) * dx + at.x
                val y = head + (origin.second + .5f) * dy + at.y
                val sx = speed(x, horizontal.viewportSize)
                val sy = speed(y, vertical.viewportSize)
                if (sx != 0f) horizontal.scrollBy(sx * step)
                if (sy != 0f) vertical.scrollBy(sy * step)
            }
        }
        Box(scrolling.then(clipped)) {
            Box(Modifier.width(lane * lanes.size).height(boardHeight)) {
                lanes.forEachIndexed { col, label ->
                    val targetLane = drop?.first == col
                    val fill by animateColorAsState(if (targetLane) colors.tint else colors.canvas,
                        tween(if (reduced) 0 else 120))
                    val frame = if (targetLane) colors.accent else colors.line
                    Box(Modifier.offset(x = lane * col).width(lane).fillMaxHeight().padding(horizontal = 4.dp)
                        .background(fill, shape).border(1.dp, frame, shape)) {
                        Row(Modifier.fillMaxWidth().height(header).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            val dot = when {
                                targetLane || col == lanes.lastIndex -> colors.accent
                                col == 0 -> colors.muted
                                else -> Color(0xffbe872d)
                            }
                            Box(Modifier.size(8.dp).background(dot, RoundedCornerShape(4.dp)))
                            PaneText(label + " · " + cards[col].size, Modifier.weight(1f),
                                weight = FontWeight.SemiBold, size = 13.sp, maxLines = 1)
                        }
                        if (cards[col].isEmpty()) {
                            Canvas(Modifier.padding(top = header + 4.dp, start = 10.dp, end = 10.dp)
                                .fillMaxWidth().height(rowHeight - 8.dp)) {
                                val width = 1.4.dp.toPx()
                                drawRoundRect(frame, cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                                    style = Stroke(width, pathEffect = PathEffect.dashPathEffect(
                                        floatArrayOf(5.dp.toPx(), 4.dp.toPx()))))
                                drawLine(frame, center - Offset(6.dp.toPx(), 0f), center + Offset(6.dp.toPx(), 0f), width)
                                drawLine(frame, center - Offset(0f, 6.dp.toPx()), center + Offset(0f, 6.dp.toPx()), width)
                            }
                        }
                        if (targetLane) {
                            Box(Modifier.offset(y = header + rowHeight * drop.second)
                                .fillMaxWidth().padding(horizontal = 8.dp).height(3.dp)
                                .background(colors.accent, RoundedCornerShape(2.dp)))
                        }
                    }
                }
                slots.forEach { (col, row, card) -> key(card.id) {
                    val focus = remember { FocusRequester() }
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val hovered by interaction.collectIsHoveredAsState()
                    val moving = active == card.id
                    val duration = if (moving || reduced) 0 else 155
                    val lift by animateFloatAsState(if (moving) 1.035f else if (hovered) 1.012f else 1f,
                        tween(if (reduced) 0 else 110))
                    val distance = if (moving) movement() else Offset.Zero
                    val p by animateIntOffsetAsState(IntOffset((col * dx + distance.x).roundToInt(),
                        head + (row * dy + distance.y).roundToInt()), tween(duration))
                    LaunchedEffect(restore, col, row) {
                        if (restore != card.id) return@LaunchedEffect
                        focus.requestFocus()
                        suspend fun reveal(scroll: ScrollState, start: Int, extent: Int) {
                            val viewport = scroll.viewportSize
                            if (viewport <= 0) return
                            val next = when {
                                start < scroll.value -> start
                                start + extent > scroll.value + viewport -> start + extent - viewport
                                else -> return
                            }
                            scroll.scrollTo(next.coerceIn(0, scroll.maxValue))
                        }
                        reveal(horizontal, (col * dx).roundToInt(), dx.roundToInt())
                        reveal(vertical, head + (row * dy).roundToInt(), dy.roundToInt())
                        restore = null
                    }
                    fun move(x: Int, y: Int) {
                        val next = x.coerceIn(lanes.indices)
                        val last = cards[next].size - if (next == col) 1 else 0
                        val slot = y.coerceIn(0, last)
                        if (next == col && slot == row) return
                        restore = card.id
                        update(card.id, next, slot)
                    }
                    val outline = if (moving || focused || hovered) colors.accent else colors.line
                    val cardShape = RoundedCornerShape(9.dp)
                    Box(Modifier.offset { p }.width(lane).height(rowHeight)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .zIndex(if (moving) 4f else if (focused) 2f else 1f)
                        .graphicsLayer {
                            scaleX = lift
                            scaleY = lift
                            shadowElevation = if (moving) 7.dp.toPx() else 1.dp.toPx()
                            this.shape = cardShape
                        }
                        .background(colors.surface, cardShape)
                        .border(if (moving || focused) 2.dp else 1.dp, outline, cardShape)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            if (e.key == Key.Escape && moving) {
                                active = null
                                return@onPreviewKeyEvent true
                            }
                            if (active != null) return@onPreviewKeyEvent false
                            when (e.key) {
                                Key.DirectionUp -> move(col, row - 1)
                                Key.DirectionDown -> move(col, row + 1)
                                Key.DirectionLeft -> move(col - direction, row)
                                Key.DirectionRight -> move(col + direction, row)
                                Key.MoveHome -> move(col, 0)
                                Key.MoveEnd -> move(col, cards[col].lastIndex)
                                else -> return@onPreviewKeyEvent false
                            }
                            true
                        }
                        .pointerInput(cards, dx, dy, direction) {
                            detectDragGestures(onDragStart = {
                                focus.requestFocus()
                                scrollStart = scrolls()
                                displacement = Offset.Zero
                                active = card.id
                            }, onDragCancel = { active = null }, onDragEnd = {
                                if (active == card.id) {
                                    val (x, y) = target(col, row)
                                    active = null
                                    move(x, y)
                                }
                            }) { change, delta ->
                                change.consume()
                                if (active == card.id) displacement += Offset(delta.x * direction, delta.y)
                            }
                        }
                        .pointerHoverIcon(PointerIcon.Hand)
                        .semantics {
                            contentDescription = card.label
                            stateDescription = listOf(lanes[col], card.detail).filter { it.isNotBlank() }.joinToString(" · ")
                        }.clickable(interaction, null, role = Role.Button) {
                            focus.requestFocus()
                            move((col + 1) % lanes.size, row)
                        }) {
                        Row(Modifier.fillMaxSize().clearAndSetSemantics {}.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                PaneText(card.label, maxLines = 1, weight = FontWeight.Medium)
                                if (card.detail.isNotBlank()) PaneText(card.detail, color = colors.muted,
                                    size = 12.sp, maxLines = 1)
                            }
                            Canvas(Modifier.size(11.dp, 18.dp)) {
                                for (x in 0..1) for (y in 0..2) {
                                    drawCircle(colors.muted.copy(alpha = if (hovered || moving) .9f else .48f),
                                        1.2.dp.toPx(), Offset((3 + 5 * x).dp.toPx(), (4 + 5 * y).dp.toPx()))
                                }
                            }
                        }
                    }
                } }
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
