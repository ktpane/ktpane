package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

/** The area of a bubble is proportional to size. A missing Y is retained in the data table. */
@Immutable
data class PanePlotPoint(val label: String, val x: Double, val y: Double?, val size: Double = 1.0)

@Composable
fun PaneScatterChart(
    data: List<PanePlotPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    xUnit: String = "",
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Scatter, data.map { Observation(it.label, it.y, x = it.x, size = it.size) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, xUnit = xUnit)
}

@Composable
fun PaneBubbleChart(
    data: List<PanePlotPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    xUnit: String = "",
    sizeUnit: String = "",
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Bubble, data.map { Observation(it.label, it.y, x = it.x, size = it.size) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, xUnit = xUnit, sizeUnit = sizeUnit)
}

@Composable
fun PaneHeatmapChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Heatmap, data.map { Observation(it.label, it.value, it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneWaterfallChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Waterfall, data.map { Observation(it.label, it.value, it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PanePieChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Pie, data.map { Observation(it.label, it.value, it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneRadarChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    axisMax: Double? = null,
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Radar, data.map { Observation(it.label, it.value, it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, axisMax = axisMax)
}

@Composable
fun PaneFunnelChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    Graphic(GraphicKind.Funnel, data.map { Observation(it.label, it.value, it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneLiveLineChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    windowSize: Int = 12,
    paused: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    require(windowSize > 0) { "windowSize must be positive" }
    val frozen = remember(paused) { if (paused) data.toList() else emptyList() }
    val stream = if (paused) frozen else data
    val offset = (stream.size - windowSize).coerceAtLeast(0)
    val window = stream.drop(offset)
    var inspected by remember { mutableStateOf<String?>(null) }
    val local = if (selected == null) window.indexOfLast { it.label == inspected } else selected - offset
    PaneLineChart(window, modifier, title.ifBlank { if (english) "Live line" else "实时折线图" },
        unit, height, loading, error, local.takeIf { it in window.indices } ?: window.lastIndex, english) { index ->
        inspected = window[index].label
        onSelect(offset + index)
    }
}

private enum class GraphicKind(val zh: String, val en: String) {
    Scatter("散点图", "Scatter plot"), Bubble("气泡图", "Bubble chart"),
    Heatmap("热力图", "Heatmap"), Waterfall("瀑布图", "Waterfall"),
    Pie("饼图", "Pie chart"), Radar("雷达图", "Radar chart"), Funnel("漏斗图", "Funnel")
}

private data class Observation(
    val name: String, val value: Double?, val row: String = "", val x: Double = 0.0, val size: Double = 1.0,
)

internal fun plotNumber(v: Double) = if (v == 0.0) "0" else v.toString().removeSuffix(".0")
internal fun plotShare(v: Double, total: Double): String {
    val tenths = (v / total * 1000).roundToInt()
    return when {
        v > 0 && tenths == 0 -> "<0.1%"
        v < total && tenths == 1000 -> ">99.9%"
        else -> plotNumber(tenths / 10.0) + "%"
    }
}

private class GraphicSpec(
    val kind: GraphicKind,
    val items: List<Observation>,
    val axisMax: Double?,
) {
    val count = items.size
    val xLow = items.minOfOrNull { it.x } ?: 0.0
    val xHigh = items.maxOfOrNull { it.x } ?: 0.0
    val largest = items.maxOfOrNull { it.size } ?: 0.0
    val values = items.mapNotNull { it.value }
    val amounts = if (kind == GraphicKind.Waterfall) items.runningFold(0.0) { sum, p ->
        sum + (p.value ?: 0.0)
    } else emptyList()
    val range = amounts.ifEmpty { values }
    val low = range.minOrNull() ?: 0.0
    val high = range.maxOrNull() ?: 0.0
    val limit = axisMax ?: high.takeIf { it > 0.0 } ?: 1.0
    val total = if (kind == GraphicKind.Pie) values.sum() else 0.0
    val columns = items.map { it.name }.distinct()
    val rows = items.map { it.row }.distinct()
    val cellIndex = items.indices.associateBy { items[it].row to items[it].name }
    val dotPlot = kind == GraphicKind.Scatter || kind == GraphicKind.Bubble
    val angles = if (kind == GraphicKind.Pie && total > 0 && total.isFinite()) {
        items.runningFold(0.0) { sum, item -> sum + (item.value ?: 0.0) }.map { (it / total * 360).toFloat() }
    } else emptyList()

    fun invalid(english: Boolean): String? {
        fun t(zh: String, en: String) = if (english) en else zh
        return when {
            items.any { !it.x.isFinite() || it.value?.isFinite() == false } ||
                !total.isFinite() || amounts.any { !it.isFinite() } ->
                t("数值超出有效范围", "Values must be finite")
            kind == GraphicKind.Bubble && items.any { !it.size.isFinite() || it.size < 0 } ->
                t("气泡规模须为非负有限值", "Bubble sizes must be finite and non-negative")
            kind == GraphicKind.Heatmap && cellIndex.size != count ->
                t("同一行列不能重复采样", "Duplicate cell coordinates")
            kind in listOf(GraphicKind.Pie, GraphicKind.Radar, GraphicKind.Funnel) && low < 0 ->
                t("数据不能包含负数", "Values must not be negative")
            kind == GraphicKind.Radar && (limit <= 0 || !limit.isFinite() || high > limit) ->
                t("量表上限须为正数且不低于最高分", "Axis maximum must be positive and cover all scores")
            kind == GraphicKind.Funnel && values.zipWithNext().any { (a, b) -> b > a } ->
                t("后续阶段人数不能超过上一阶段", "Stage values must not increase")
            else -> null
        }
    }

    fun emptyMessage(english: Boolean): String? {
        fun t(zh: String, en: String) = if (english) en else zh
        return when {
            count == 0 -> t("暂无数据", "No data")
            values.isEmpty() -> t("所有读数均缺失", "All readings missing")
            kind == GraphicKind.Pie && total == 0.0 -> t("合计为零，暂无占比", "Zero total · no shares")
            kind == GraphicKind.Radar && count < 3 -> t("雷达图至少需要三项指标", "At least three axes required")
            kind == GraphicKind.Funnel && (items.first().value ?: 0.0) == 0.0 ->
                t("首阶段缺失或为零，暂无转化率", "First stage missing or zero")
            else -> null
        }
    }

    fun step(index: Int, key: Key): Int? {
        if (key == Key.MoveHome) return 0
        if (key == Key.MoveEnd) return items.lastIndex
        val forward = key == Key.DirectionDown || key == Key.DirectionRight
        if (!forward && key != Key.DirectionUp && key != Key.DirectionLeft) return null
        val delta = if (forward) 1 else -1
        if (kind == GraphicKind.Heatmap) {
            val item = items[index]
            val vertical = key == Key.DirectionUp || key == Key.DirectionDown
            val sequence = if (vertical) rows else columns
            var next = sequence.indexOf(if (vertical) item.row else item.name) + delta
            while (next in sequence.indices) {
                val address = if (vertical) sequence[next] to item.name else item.row to sequence[next]
                cellIndex[address]?.let { return it }
                next += delta
            }
            return index
        }
        return (index + delta).coerceIn(items.indices)
    }
}

@Composable
private fun Graphic(
    kind: GraphicKind, points: List<Observation>, modifier: Modifier, title: String, unit: String,
    height: Dp, loading: Boolean, error: String?, selected: Int?, english: Boolean, onSelect: (Int) -> Unit,
    xUnit: String = "", sizeUnit: String = "", axisMax: Double? = null,
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val spec = remember(kind, points, axisMax) { GraphicSpec(kind, points, axisMax) }
    val name = title.ifBlank { t(kind.zh, kind.en) }
    val failure = error?.ifBlank { t("读取失败", "Read failed") } ?: spec.invalid(english)
    val message = if (loading) t("加载中…", "Loading…") else failure ?: spec.emptyMessage(english)
    fun label(i: Int) = listOf(points[i].row, points[i].name.ifBlank { "#" + (i + 1) })
        .filter { it.isNotBlank() }.joinToString(" · ")
    fun format(number: Double, suffix: String) = plotNumber(number) + if (suffix.isBlank()) "" else " $suffix"
    fun read(i: Int): String {
        val p = points[i]
        val y = p.value
        val main = if (y != null) format(y, unit) else t("缺失", "Missing")
        if (spec.dotPlot) {
            val size = if (kind == GraphicKind.Bubble) " · " + t("规模 ", "Size ") + format(p.size, sizeUnit) else ""
            return "X " + format(p.x, xUnit) + " · Y " + main + size
        }
        if (y == null) return main
        val extra = when (kind) {
            GraphicKind.Waterfall -> t("累计 ", "Running ") + format(spec.amounts[i + 1], unit)
            GraphicKind.Pie -> if (spec.total > 0) plotShare(y, spec.total) else ""
            GraphicKind.Funnel -> points.first().value?.takeIf { it > 0 }?.let { plotShare(y, it) } ?: ""
            GraphicKind.Radar -> t("上限 ", "Max ") + plotNumber(spec.limit)
            else -> ""
        }
        return if (extra.isEmpty()) main else main + " · " + extra
    }
    PlotContent(spec, points.size, modifier, name, height, loading, failure, message,
        selected, english, onSelect, ::label, ::read, spec::step,
        compact = { width, plotHeight -> when (kind) {
            GraphicKind.Heatmap -> width < 70.dp + 16.dp * spec.columns.size ||
                plotHeight < 24.dp + 18.dp * spec.rows.size
            GraphicKind.Funnel -> plotHeight < 25.dp * points.size
            GraphicKind.Waterfall -> width < 62.dp + 9.dp * points.size
            GraphicKind.Radar -> spec.count > 16
            else -> false
        } },
        legend = if (kind == GraphicKind.Pie) points.indices.map(::label) else emptyList(),
        createLayout = { w, h, dp -> GraphicLayout(spec, w, h, dp) })
}

internal interface PanePlotLayout {
    fun hit(pos: Offset): Int?
    fun draw(scope: DrawScope, colors: PaneColors, measurer: TextMeasurer, style: TextStyle, active: Int)
}

/** Keyboard, pointer, selection, text alternative and status treatment for canvas-based plots. */
@Composable
internal fun PlotContent(
    spec: Any, count: Int, modifier: Modifier, name: String, height: Dp, loading: Boolean,
    failure: String?, message: String?, selected: Int?, english: Boolean, onSelect: (Int) -> Unit,
    label: (Int) -> String, read: (Int) -> String, step: (Int, Key) -> Int?,
    compact: (Dp, Dp) -> Boolean, legend: List<String> = emptyList(),
    createLayout: (Float, Float, Float) -> PanePlotLayout,
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    var chosen by remember(spec) { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val active = selected?.takeIf { it in 0 until count } ?: chosen
    fun choose(i: Int) {
        if (selected == null) chosen = i
        onSelect(i)
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = maxWidth
        val plotHeight = plotHeight(height, 140.dp)
        val tableOnly = width < 200.dp || compact(width, plotHeight)
        val canRead = !loading && failure == null && count > 0
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = LocalPaneMetrics.current.controlHeight),
                verticalAlignment = Alignment.CenterVertically) {
                PaneText(name, Modifier.weight(1f), weight = FontWeight.SemiBold)
                if (!tableOnly && message == null) {
                    PaneButton(if (expanded) t("收起表格", "Hide data") else t("数据表", "View data"),
                        style = PaneButtonStyle.Quiet) { expanded = !expanded }
                }
            }
            if (message != null) {
                PlotMessage(message, failure != null && !loading, plotHeight, tableOnly)
            } else if (!tableOnly) {
                val hint = t("悬停或聚焦后用方向键查看", "Hover or focus and use arrow keys")
                val value = label(active) + "    " + read(active)
                PlotReadout(value)
                GraphicCanvas(spec, count, plotHeight, active, name + ". " + hint, value,
                    ::choose, step, createLayout)
                if (legend.size in 1..12) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        legend.forEachIndexed { i, text -> SeriesKey(i, text) }
                    }
                }
                PaneText(hint, color = colors.muted, size = 12.sp)
            }
            PlotTable(canRead && (tableOnly || expanded || message != null)) {
                if (!canRead) return@PlotTable
                (0 until count).forEach { i ->
                    val source = remember(i) { MutableInteractionSource() }
                    Row(Modifier.fillMaxWidth().controlFrame(source, selected = i == active)
                        .clickable(source, null, role = Role.Button) { choose(i) }.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaneText((if (i == active) "› " else "") + label(i), Modifier.weight(1f), size = 13.sp)
                        PaneText(read(i), Modifier.widthIn(max = width * .59f), size = 13.sp,
                            weight = if (i == active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

private class GraphicLayout(val g: GraphicSpec, val w: Float, val h: Float, val dp: Float) : PanePlotLayout {
    val center = Offset(w / 2, h / 2)
    val minSize = min(w, h)
    val radius = if (g.kind == GraphicKind.Pie) minSize * .43f else min(h * .35f, w * .29f)
    val extra = if (g.kind == GraphicKind.Bubble) min(20 * dp, minSize * .1f) else 0f
    val left = 45 * dp + extra
    val right = w - 22 * dp - extra
    val top = 12 * dp + extra
    val bottom = h - 25 * dp - extra
    val stageLeft = min(110 * dp, .32f * w)
    val cellWidth = (w - 64 * dp) / g.columns.size
    val cellHeight = (h - 24 * dp) / g.rows.size
    val slotWidth = (right - left) / g.count
    val stageHeight = h / g.count
    val scale = max(abs(g.low), abs(g.high)).takeIf { it > 0 } ?: 1.0
    val values = g.items.mapIndexed { i, p ->
        when (g.kind) {
            GraphicKind.Scatter, GraphicKind.Bubble ->
                Offset(left + (right - left) * fraction(p.x, g.xLow, g.xHigh), ordinate(p.value ?: g.low))
            GraphicKind.Heatmap -> Offset(60 * dp + (g.columns.indexOf(p.name) + .5f) * cellWidth,
                20 * dp + (g.rows.indexOf(p.row) + .5f) * cellHeight)
            GraphicKind.Funnel -> Offset((w + stageLeft) / 2, (i + .5f) * stageHeight)
            GraphicKind.Waterfall -> Offset(left + (i + .5f) * slotWidth, ordinate(g.amounts[i + 1]))
            GraphicKind.Radar -> center + spoke(i) * (radius * ((p.value ?: 0.0) / g.limit).toFloat())
            GraphicKind.Pie -> center + polar((g.angles[i] + g.angles[i + 1]) / 2) * radius
        }
    }
    fun fraction(n: Double, lo: Double, hi: Double): Float {
        if (lo == hi) return .5f
        val k = max(abs(lo), abs(hi))
        return ((n / k - lo / k) / (hi / k - lo / k)).toFloat().coerceIn(0f, 1f)
    }
    fun ordinate(value: Double) = bottom - fraction(value, g.low, g.high) * (bottom - top)
    fun polar(degrees: Float): Offset {
        val radians = degrees * PI / 180
        return Offset(sin(radians).toFloat(), -cos(radians).toFloat())
    }
    fun spoke(i: Int) = polar(360f * i / g.count)
    fun bubble(i: Int): Float = if (g.largest == 0.0) 0f else
        sqrt(g.items[i].size / g.largest).toFloat() * extra
    override fun draw(scope: DrawScope, colors: PaneColors, measurer: TextMeasurer, style: TextStyle, active: Int) {
        GraphicPainter(this, scope, colors, measurer, style, active).paint()
    }
    override fun hit(pos: Offset): Int? {
        val delta = pos - center
        val bearing = (atan2(delta.y, delta.x) * 180f / PI.toFloat() + 450f) % 360f
        return when (g.kind) {
            GraphicKind.Pie -> if (delta.getDistance() > radius + 6 * dp) null else
                values.indices.firstOrNull { bearing >= g.angles[it] && bearing < g.angles[it + 1] }
            GraphicKind.Radar -> (bearing / 360f * g.count).roundToInt() % g.count
            GraphicKind.Heatmap -> {
                val col = floor((pos.x - 60 * dp) / cellWidth).toInt()
                val row = floor((pos.y - 20 * dp) / cellHeight).toInt()
                if (col in g.columns.indices && row in g.rows.indices) g.cellIndex[g.rows[row] to g.columns[col]]
                else null
            }
            GraphicKind.Funnel -> (pos.y / stageHeight).toInt().coerceIn(values.indices)
            GraphicKind.Waterfall -> ((pos.x - left) / slotWidth).toInt().coerceIn(values.indices)
            else -> values.indices.minByOrNull { i ->
                if (g.items[i].value == null) Float.POSITIVE_INFINITY else (pos - values[i]).getDistance()
            }
        }
    }
}

@Composable
private fun GraphicCanvas(
    spec: Any,
    count: Int,
    height: Dp,
    active: Int,
    description: String,
    value: String,
    select: (Int) -> Unit,
    step: (Int, Key) -> Int?,
    createLayout: (Float, Float, Float) -> PanePlotLayout,
) {
    val colors = LocalPaneColors.current
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = 11.sp, lineHeight = 14.sp, color = colors.muted)
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val choose by rememberUpdatedState(select)
    val latest by rememberUpdatedState(active)
    val dp = LocalDensity.current.density
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val bounds = constraints
        val layout = remember(spec, bounds, dp) {
            createLayout(bounds.maxWidth.toFloat(), bounds.maxHeight.toFloat(), dp)
        }
        Canvas(Modifier.fillMaxSize()
            .then(if (focused) Modifier.border(2.dp, colors.accent, RoundedCornerShape(6.dp)) else Modifier)
            .semantics {
                contentDescription = description
                stateDescription = value
                progressBarRangeInfo = ProgressBarRangeInfo(active.toFloat(), 0f..(count - 1).toFloat())
                setProgress { select(it.roundToInt().coerceIn(0 until count)); true }
            }.focusRequester(focus).onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val next = step(active, e.key) ?: return@onPreviewKeyEvent false
                select(next)
                true
            }.focusable().pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(layout) {
                awaitPointerEventScope {
                    // A keyboard-driven redraw can replay the previous stationary pointer.
                    var previous = Offset.Unspecified
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type == PointerEventType.Exit) previous = Offset.Unspecified
                        if (e.type != PointerEventType.Move && e.type != PointerEventType.Enter) continue
                        val point = e.changes.firstOrNull() ?: continue
                        if (point.type == PointerType.Touch || point.position == previous) continue
                        previous = point.position
                        val i = layout.hit(point.position)
                        if (i != null && i != latest) choose(i)
                    }
                }
            }
            .pointerInput(layout) {
                detectTapGestures { point ->
                    focus.requestFocus()
                    layout.hit(point)?.let(choose)
                }
            }
        ) {
            layout.draw(this, colors, measurer, style, active)
        }
    }
}

private class GraphicPainter(
    val layout: GraphicLayout,
    scope: DrawScope,
    val colors: PaneColors,
    val measurer: TextMeasurer,
    val style: TextStyle,
    val active: Int,
) : DrawScope by scope {
    val g = layout.g
    val dp = layout.dp

    fun label(text: String, center: Offset, limit: Float, color: Color = colors.muted) {
        val result = measurer.measure(text, style.copy(color = color), overflow = TextOverflow.Ellipsis, maxLines = 1,
            constraints = Constraints(maxWidth = limit.toInt().coerceAtLeast(1)))
        drawText(result, topLeft = Offset(
            (center.x - result.size.width / 2f).coerceIn(0f, (size.width - result.size.width).coerceAtLeast(0f)),
            (center.y - result.size.height / 2f).coerceIn(0f, (size.height - result.size.height).coerceAtLeast(0f))))
    }

    fun paint() {
        when (g.kind) {
            GraphicKind.Scatter, GraphicKind.Bubble -> points()
            GraphicKind.Heatmap -> heatmap()
            GraphicKind.Waterfall -> waterfall()
            GraphicKind.Pie -> pie()
            GraphicKind.Radar -> radar()
            GraphicKind.Funnel -> funnel()
        }
    }

    fun axes() = with(layout) {
        val ticks = mutableListOf<Float>()
        val midpoint = plotMidpoint(g.low, g.high)
        val candidates = if (g.low < 0 && g.high > 0) listOf(0.0, g.low, g.high)
            else listOf(g.low, g.high, midpoint)
        candidates.forEach { n ->
            val y = ordinate(n)
            if (ticks.none { abs(y - it) < 17 * dp }) {
                ticks += y
                drawLine(if (n == 0.0) colors.muted else colors.line, Offset(left, y), Offset(right, y), dp)
                label(plotNumber(n), Offset(21 * dp, y), 39 * dp)
            }
        }
    }

    fun points() = with(layout) {
        axes()
        for (x in listOf(g.xLow, g.xHigh).distinct()) {
            val px = left + fraction(x, g.xLow, g.xHigh) * (right - left)
            drawLine(colors.line, Offset(px, top), Offset(px, bottom), dp)
            label(plotNumber(x), Offset(px, h - 11 * dp), 48 * dp)
        }
        for (i in values.indices) {
            if (g.items[i].value == null) continue
            val radius = if (g.kind == GraphicKind.Bubble) bubble(i) else 4.5f * dp
            if (radius > 0) drawCircle(colors.accent.copy(alpha = .56f), radius, values[i])
            drawCircle(colors.accent, max(radius, 2 * dp), values[i], style = Stroke(1.3f * dp))
        }
        if (g.items[active].value != null) {
            val radius = if (g.kind == GraphicKind.Bubble) bubble(active) else 4.5f * dp
            drawCircle(colors.ink, radius + 3 * dp, values[active], style = Stroke(1.8f * dp))
        }
    }

    fun heatmap() = with(layout) {
        val stride = ceil(36 * dp / cellWidth).toInt().coerceAtLeast(1)
        for (i in g.columns.indices step stride) {
            label(g.columns[i], Offset(60 * dp + (i + .5f) * cellWidth, 10 * dp), cellWidth * stride - 3 * dp)
        }
        g.rows.forEachIndexed { i, row ->
            label(row, Offset(29 * dp, 20 * dp + (i + .5f) * cellHeight), 53 * dp)
        }
        val half = Offset(cellWidth / 2 - 2 * dp, cellHeight / 2 - 2 * dp)
        val box = Size(half.x * 2, half.y * 2)
        g.items.forEachIndexed { i, point ->
            val origin = values[i] - half
            val n = point.value
            val ink = if ((n ?: 0.0) < 0.0) colors.danger else colors.accent
            if (n == null) {
                drawRect(colors.line, origin, box, style = Stroke(dp))
                drawLine(colors.muted, origin, values[i] + half, dp)
            } else {
                drawRect(ink.copy(alpha = .10f + .90f * (abs(n) / scale).toFloat()), origin, box)
            }
            if (box.width > 34 * dp && box.height > 21 * dp && n != null) {
                val fill = ink.copy(alpha = .10f + .90f * (abs(n) / scale).toFloat()).compositeOver(colors.surface)
                label(plotNumber(n), values[i], box.width - 4 * dp,
                    if (fill.luminance() > .18f) Color.Black else Color.White)
            }
            if (active == i) drawRect(colors.ink, origin, box, style = Stroke(2 * dp))
        }
    }

    fun waterfall() = with(layout) {
        axes()
        val stride = ceil(45 * dp / slotWidth).toInt().coerceAtLeast(1)
        val width = slotWidth * .66f
        g.items.forEachIndexed { i, point ->
            val x = values[i].x
            if (i % stride == 0) label(point.name, Offset(x, h - 11 * dp), slotWidth * stride - 4 * dp)
            val n = point.value ?: return@forEachIndexed
            val start = ordinate(g.amounts[i])
            val end = values[i].y
            if (i > 0 && g.items[i - 1].value != null) {
                drawLine(colors.muted, Offset(values[i-1].x + width / 2, start), Offset(x - width / 2, start), dp)
            }
            val origin = Offset(x - width / 2, min(start, end))
            val box = Size(width, max(dp, abs(start - end)))
            drawRect(if (n < 0) colors.danger else colors.accent, origin, box)
            if (active == i) drawRect(colors.ink, origin, box, style = Stroke(2 * dp))
        }
    }

    fun pie() = with(layout) {
        val bounds = Size(radius * 2, radius * 2)
        for (i in values.indices) {
            val sweep = g.angles[i+1] - g.angles[i]
            if (sweep <= 0f) continue
            val mid = (g.angles[i+1] + g.angles[i]) / 2
            val shift = if (i == active && sweep < 360) polar(mid) * (5 * dp) else Offset.Zero
            val ink = colors.seriesColor(i)
            val gap = if (sweep == 360f) 0f else min(.9f, sweep * .04f)
            val origin = center - Offset(radius, radius) + shift
            drawArc(ink, g.angles[i] - 90 + gap / 2, sweep - gap, true, origin, bounds)
            if (i == active) drawArc(colors.ink, g.angles[i] - 90, sweep, false, origin, bounds, style = Stroke(2 * dp))
        }
    }

    fun radar() = with(layout) {
        for (i in values.indices) {
            val next = (i + 1) % g.count
            for (ring in 1..4) {
                val r = radius * ring / 4
                drawLine(colors.line, center + spoke(i) * r, center + spoke(next) * r, dp)
            }
            drawLine(if (i == active) colors.muted else colors.line, center, center + spoke(i) * radius, dp)
            val name = if (g.count > 9) (i + 1).toString() else g.items[i].name
            label(name, center + spoke(i) * (radius + 16 * dp), min(56 * dp, 5.2f * radius / g.count))
        }
        if (g.values.size == g.count) {
            val polygon = Path().apply {
                moveTo(values[0].x, values[0].y)
                values.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(polygon, colors.accent.copy(alpha = .16f))
        }
        for (i in values.indices) {
            if (g.items[i].value == null) continue
            val next = (i + 1) % g.count
            if (g.items[next].value != null) drawLine(colors.accent, values[i], values[next], 2 * dp)
            drawCircle(colors.accent, 3 * dp, values[i])
            if (i == active) drawCircle(colors.ink, 5 * dp, values[i], style = Stroke(1.8f * dp))
        }
    }

    fun funnel() = with(layout) {
        val first = g.items.first().value ?: return@with
        val space = (w - stageLeft) * .46f
        for (i in values.indices) {
            val point = values[i]
            val mid = values[i]
            label(g.items[i].name, Offset(stageLeft / 2, point.y), stageLeft - 8 * dp)
            val value = g.items[i].value ?: continue
            val next = g.items.getOrNull(i + 1)?.value ?: value
            val top = space * (value / first).toFloat()
            val base = space * (next / first).toFloat()
            val half = stageHeight / 2 - 2 * dp
            val shape = Path().apply {
                moveTo(mid.x - top, mid.y - half)
                lineTo(mid.x + top, mid.y - half)
                lineTo(mid.x + base, mid.y + half)
                lineTo(mid.x - base, mid.y + half)
                close()
            }
            drawPath(shape, colors.accent.copy(alpha = 1f - i.toFloat() / g.count * .46f))
            if (i == active) drawPath(shape, colors.ink, style = Stroke(1.8f * dp))
        }
    }
}
