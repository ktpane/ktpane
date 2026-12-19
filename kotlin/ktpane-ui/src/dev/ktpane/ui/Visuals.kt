package dev.ktpane.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

@Immutable
data class PaneCandle(val label: String, val open: Double, val high: Double, val low: Double, val close: Double)

@Immutable
data class PanePairPoint(val label: String, val first: Double?, val second: Double?)

@Immutable
data class PaneGoal(val label: String, val value: Double, val target: Double)

@Immutable
data class PaneFlowLink(val from: String, val to: String, val value: Double)

@Composable
fun PaneBumpChart(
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
    Visual(VisualKind.Bump, data.map { VisualDatum(it.label, it.value, group = it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneCandlestickChart(
    data: List<PaneCandle>,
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
    Visual(VisualKind.Candlestick, data.map { VisualDatum(it.label, it.close, candle = it) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneHexChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    cells: Int = 100,
    onSelect: (Int) -> Unit = {},
) {
    Visual(VisualKind.Hex, data.map { VisualDatum(it.label, it.value, group = it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, cells = cells)
}

@Composable
fun PaneMirrorAreaChart(
    data: List<PanePairPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    firstLabel: String = "A",
    secondLabel: String = "B",
    onSelect: (Int) -> Unit = {},
) {
    Visual(VisualKind.MirrorArea, data.map { VisualDatum(it.label, it.first, it.second) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, firstLabel, secondLabel)
}

@Composable
fun PanePolarAreaChart(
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
    Visual(VisualKind.PolarArea, data.map { VisualDatum(it.label, it.value, group = it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PanePyramidChart(
    data: List<PanePairPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    firstLabel: String = "A",
    secondLabel: String = "B",
    onSelect: (Int) -> Unit = {},
) {
    Visual(VisualKind.Pyramid, data.map { VisualDatum(it.label, it.first, it.second) },
        modifier, title, unit, height, loading, error, selected, english, onSelect, firstLabel, secondLabel)
}

@Composable
fun PaneRingChart(
    data: List<PaneGoal>,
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
    Visual(VisualKind.Ring, data.map { VisualDatum(it.label, it.value, it.target) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneSankeyChart(
    data: List<PaneFlowLink>,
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
    Visual(VisualKind.Sankey, data.map { VisualDatum(it.to, it.value, group = it.from) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

@Composable
fun PaneTreemapChart(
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
    Visual(VisualKind.Treemap, data.map { VisualDatum(it.label, it.value, group = it.series) },
        modifier, title, unit, height, loading, error, selected, english, onSelect)
}

private enum class VisualKind(val zh: String, val en: String) {
    Bump("排名变化图", "Bump chart"), Candlestick("蜡烛图", "Candlestick chart"),
    Hex("蜂窝占比图", "Hex chart"), MirrorArea("镜像面积图", "Mirror area chart"),
    PolarArea("极区图", "Polar area chart"), Pyramid("双向条形图", "Pyramid chart"),
    Ring("多环进度图", "Ring chart"), Sankey("桑基图", "Sankey chart"), Treemap("矩形树图", "Treemap")
}

private data class VisualDatum(
    val label: String, val value: Double?, val second: Double? = null,
    val group: String = "", val candle: PaneCandle? = null,
)

private class VisualSpec(val kind: VisualKind, val data: List<VisualDatum>, val cells: Int) {
    val n = data.size
    val values = data.flatMap { listOfNotNull(it.value, it.second) }
    val maximum = values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val total = if (kind in listOf(VisualKind.Hex, VisualKind.Sankey, VisualKind.Treemap)) values.sum() else null
    val periods = data.map { it.label }.distinct()
    val groups = data.map { it.group }.distinct()
    val pair = kind == VisualKind.MirrorArea || kind == VisualKind.Pyramid
    val stages = if (kind == VisualKind.Sankey) flowStages(data) else emptyMap()

    // Largest remainders preserve the requested cell count even when categories have tiny shares.
    val allocation = if (kind == VisualKind.Hex && cells in 1..500 && total != null &&
        total > 0 && total.isFinite() && values.none { it < 0.0 }) {
        val quotas = data.map { (it.value ?: 0.0) / total * cells }
        val counts = quotas.map { floor(it).toInt() }.toMutableList()
        val order = quotas.indices.sortedByDescending { quotas[it] - counts[it] }
        for (i in order.take((cells - counts.sum()).coerceAtLeast(0))) counts[i]++
        counts
    } else emptyList()

    fun invalid(english: Boolean): String? {
        fun t(zh: String, en: String) = if (english) en else zh
        return when {
            values.any { !it.isFinite() } || total?.isFinite() == false ->
                t("数据超出有效数值范围", "Values must be finite")
            kind != VisualKind.Candlestick && values.any { it < 0 } ->
                t("不能包含负数", "Negative values are not supported")
            kind == VisualKind.Candlestick && data.any { row ->
                val c = row.candle!!
                !c.high.isFinite() || !c.low.isFinite() || !c.open.isFinite() ||
                    c.open !in c.low..c.high || c.close !in c.low..c.high
            } -> t("最高与最低值必须涵盖开盘和收盘值", "High and low must bracket the open and close")
            kind == VisualKind.Hex && cells !in 1..500 -> t("格数须在 1 至 500 之间", "Use 1 to 500 cells")
            kind == VisualKind.Bump && (values.any { it < 1 || it != floor(it) } ||
                data.map { it.group to it.label }.distinct().size != n) ->
                t("名次须为正整数，每个系列每期只记录一次", "Use one positive integer rank per series and period")
            kind == VisualKind.Ring && data.any { it.second!! <= 0.0 || !(it.value!! / it.second).isFinite() } ->
                t("目标须大于零，完成比例须为有限值", "Use positive targets and finite progress")
            kind == VisualKind.Sankey && data.any { it.group.isBlank() || it.label.isBlank() } ->
                t("请填写来源与去向", "Enter both flow endpoints")
            kind == VisualKind.Sankey && stages == null ->
                t("流向包含循环，请检查来源与去向", "Flow contains a cycle")
            else -> null
        }
    }

    fun compact(w: Dp, h: Dp): Boolean = when (kind) {
        VisualKind.Bump -> w < 48.dp + 18.dp * periods.size
        VisualKind.Candlestick -> w < 48.dp + 8.dp * n
        VisualKind.Pyramid -> h < 21.dp * n
        VisualKind.Ring -> minOf(w, h) < 19.dp * n
        VisualKind.Treemap -> n > 200
        VisualKind.Sankey -> {
            val levels = stages.orEmpty().values.groupingBy { it }.eachCount()
            w < 64.dp * levels.size || h < 24.dp * (levels.values.maxOrNull() ?: 0)
        }
        else -> false
    }
}

/** Kahn's algorithm assigns a stage after every predecessor and rejects cycles. */
private fun flowStages(data: List<VisualDatum>): Map<String, Int>? {
    val nodes = data.flatMap { listOf(it.group, it.label) }.distinct()
    val outgoing = data.groupBy { it.group }
    val incoming = data.groupingBy { it.label }.eachCount().toMutableMap()
    val queue = ArrayDeque(nodes.filter { it !in incoming })
    val stage = nodes.associateWith { 0 }.toMutableMap()
    var count = 0
    while (queue.isNotEmpty()) {
        val from = queue.removeFirst()
        count++
        for (entry in outgoing[from].orEmpty()) {
            val to = entry.label
            stage[to] = max(stage.getValue(to), stage.getValue(from) + 1)
            val left = incoming.getValue(to) - 1
            incoming[to] = left
            if (left == 0) queue.addLast(to)
        }
    }
    return stage.takeIf { count == nodes.size }
}

@Composable
private fun Visual(
    kind: VisualKind, data: List<VisualDatum>, modifier: Modifier, title: String, unit: String,
    height: Dp, loading: Boolean, error: String?, selected: Int?, english: Boolean, onSelect: (Int) -> Unit,
    firstLabel: String = "A", secondLabel: String = "B", cells: Int = 100,
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val spec = remember(kind, data, cells) { VisualSpec(kind, data, cells) }
    val failure = error?.ifBlank { t("加载失败", "Request failed") } ?: spec.invalid(english)
    val message = when {
        loading -> t("加载中…", "Loading…")
        failure != null -> failure
        data.isEmpty() -> t("暂无数据", "No data")
        spec.values.isEmpty() -> t("所有读数均缺失", "All readings missing")
        spec.total == 0.0 -> t("合计为零", "Zero total")
        else -> null
    }
    fun name(i: Int): String {
        val p = data[i]
        return when {
            kind == VisualKind.Sankey -> p.group + " → " + p.label
            p.group.isNotBlank() -> p.group + " · " + p.label
            else -> p.label.ifBlank { "#" + (i + 1) }
        }
    }
    fun number(v: Double?) = if (v == null) t("缺失", "Missing")
        else plotNumber(v) + if (unit.isBlank()) "" else " $unit"
    fun read(i: Int): String {
        val p = data[i]
        val v = p.value
        return when {
            p.candle != null -> with(p.candle) {
                t("开 ", "O ") + plotNumber(open) + t("  高 ", "  H ") + plotNumber(high) +
                    t("  低 ", "  L ") + plotNumber(low) + t("  收 ", "  C ") + number(close)
            }
            spec.pair -> firstLabel + " " + number(v) + " · " + secondLabel + " " + number(p.second)
            v == null -> number(null)
            kind == VisualKind.Ring -> {
                val percent = v / p.second!! * 100
                val ratio = if (percent <= 100) plotShare(v, p.second)
                    else plotNumber(round(percent * 10) / 10) + "%"
                number(v) + " / " + number(p.second) + " · " + ratio
            }
            spec.total != null && spec.total > 0 && kind != VisualKind.Sankey ->
                number(v) + " · " + plotShare(v, spec.total) +
                    if (kind == VisualKind.Hex) " · " + spec.allocation[i] + t(" 格", " cells") else ""
            else -> number(v)
        }
    }
    fun step(i: Int, key: Key): Int? = when (key) {
        Key.DirectionLeft, Key.DirectionUp -> (i - 1).coerceAtLeast(0)
        Key.DirectionRight, Key.DirectionDown -> (i + 1).coerceAtMost(data.lastIndex)
        Key.MoveHome -> 0
        Key.MoveEnd -> data.lastIndex
        else -> null
    }
    val legend = when (kind) {
        VisualKind.Bump -> spec.groups
        VisualKind.Ring, VisualKind.PolarArea, VisualKind.Hex, VisualKind.Treemap -> data.map { it.label }
        VisualKind.MirrorArea, VisualKind.Pyramid -> listOf(firstLabel, secondLabel)
        else -> emptyList()
    }
    PlotContent(spec, data.size, modifier, title.ifBlank { t(kind.zh, kind.en) }, height, loading,
        failure, message, selected, english, onSelect, ::name, ::read, ::step, spec::compact, legend) { w, h, dp ->
        VisualLayout(spec, w, h, dp)
    }
}

private class PlotInk(
    scope: DrawScope, val colors: PaneColors, val measurer: TextMeasurer, val style: TextStyle, val active: Int,
) : DrawScope by scope {
    fun ink(index: Int): Color = colors.seriesColor(index)
    fun text(label: String, pos: Offset, width: Float, color: Color = colors.muted) {
        val result = measurer.measure(label, style.copy(color = color), overflow = TextOverflow.Ellipsis,
            maxLines = 1, constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)))
        drawText(result, topLeft = Offset(
            (pos.x - result.size.width / 2f).coerceIn(0f, (size.width - result.size.width).coerceAtLeast(0f)),
            (pos.y - result.size.height / 2f).coerceIn(0f, (size.height - result.size.height).coerceAtLeast(0f))))
    }
}

/** Marks and their hit regions are created together and reused until the size or data changes. */
private class VisualLayout(
    val spec: VisualSpec, val w: Float, val h: Float, val dp: Float,
) : PanePlotLayout {
    val data = spec.data
    val n = spec.n
    val mid = Offset(w / 2, h / 2)
    val r = min(w, h) * .44f
    val marks = mutableListOf<PlotInk.() -> Unit>()
    val hits = mutableListOf<Pair<Int, (Offset) -> Float>>()
    fun mark(i: Int, distance: (Offset) -> Float, draw: PlotInk.() -> Unit) {
        hits += i to distance
        marks += draw
    }
    override fun hit(pos: Offset): Int? = hits.minByOrNull { it.second(pos) }
        ?.takeIf { it.second(pos).isFinite() }?.first
    override fun draw(scope: DrawScope, colors: PaneColors, measurer: TextMeasurer, style: TextStyle, active: Int) {
        val ink = PlotInk(scope, colors, measurer, style, active)
        marks.forEach { it(ink) }
    }
    init {
        when (spec.kind) {
            VisualKind.Bump -> bump()
            VisualKind.Candlestick -> candles()
            VisualKind.Hex -> hex()
            VisualKind.MirrorArea -> mirror()
            VisualKind.PolarArea -> polar()
            VisualKind.Pyramid -> pyramid()
            VisualKind.Ring -> rings()
            VisualKind.Sankey -> sankey()
            VisualKind.Treemap -> tree(data.indices.filter { (data[it].value ?: 0.0) > 0 }
                .sortedByDescending { data[it].value }, Rect(2 * dp, 2 * dp, w - 2 * dp, h - 2 * dp))
        }
    }

    private fun ticks(labels: List<String>, x: (Int) -> Float) {
        val stride = ceil(44 * dp * labels.size / w).toInt().coerceAtLeast(1)
        for (i in labels.indices step stride) {
            marks += { text(labels[i], Offset(x(i), h - 11 * dp), w * stride / labels.size - 4 * dp) }
        }
    }

    private fun bump() {
        val periods = spec.periods
        fun x(i: Int) = if (periods.size == 1) w / 2 else 36 * dp + (w - 58 * dp) * i / periods.lastIndex
        fun y(rank: Double) = if (spec.maximum <= 1.0) h / 2 else
            14 * dp + ((rank - 1) / (spec.maximum - 1)).toFloat() * (h - 42 * dp)
        ticks(periods, ::x)
        val ranks = spec.values.distinct().sorted()
        var previous = -100f
        for (rank in ranks) {
            val py = y(rank)
            if (py - previous < 16 * dp) continue
            previous = py
            marks += {
                drawLine(colors.line, Offset(28 * dp, py), Offset(w - 8 * dp, py), dp)
                text(plotNumber(rank), Offset(13 * dp, py), 24 * dp)
            }
        }
        val lookup = data.indices.associateBy { data[it].group to data[it].label }
        spec.groups.forEachIndexed { group, label ->
            var previousPoint: Offset? = null
            periods.forEachIndexed { t, period ->
                val index = lookup[label to period]
                val value = index?.let { data[it].value }
                if (index == null || value == null) previousPoint = null
                else {
                    val p = Offset(x(t), y(value))
                    val from = previousPoint
                    val path = from?.let {
                        val mid = (it.x + p.x) / 2
                        Path().apply {
                            moveTo(it.x, it.y)
                            cubicTo(mid, it.y, mid, p.y, p.x, p.y)
                        }
                    }
                    mark(index, { (p - it).getDistance() }) {
                        if (path != null) drawPath(path, ink(group), style = Stroke(2.4f * dp))
                        drawCircle(ink(group), 4 * dp, p)
                        if (index == active) drawCircle(colors.ink, 6 * dp, p, style = Stroke(1.5f * dp))
                    }
                    previousPoint = p
                }
            }
        }
    }

    private fun candles() {
        val low = data.minOf { it.candle!!.low }
        val high = data.maxOf { it.candle!!.high }
        val scale = max(abs(low), abs(high))
        fun y(v: Double) = if (low == high) h / 2 else
            12 * dp + ((high / scale - v / scale) / (high / scale - low / scale)).toFloat() * (h - 40 * dp)
        val slot = (w - 46 * dp) / n
        fun x(i: Int) = 42 * dp + (i + .5f) * slot
        ticks(data.map { it.label }, ::x)
        for (value in listOf(low, high).distinct()) marks += {
            drawLine(colors.line, Offset(42 * dp, y(value)), Offset(w - 4 * dp, y(value)), dp)
            text(plotNumber(value), Offset(20 * dp, y(value)), 38 * dp)
        }
        data.forEachIndexed { i, datum ->
            val c = datum.candle!!
            val width = min(38 * dp, slot * .64f)
            val body = Rect(x(i) - width / 2, min(y(c.open), y(c.close)), x(i) + width / 2,
                max(y(c.open), y(c.close)) + dp)
            mark(i, { abs(it.x - x(i)) }) {
                val ink = if (c.close < c.open) colors.danger else colors.accent
                drawLine(ink, Offset(x(i), y(c.high)), Offset(x(i), y(c.low)), 2 * dp)
                drawRect(ink, body.topLeft, body.size)
                if (i == active) drawRect(colors.ink, body.topLeft, body.size, style = Stroke(1.8f * dp))
            }
        }
    }

    private fun hex() {
        val columns = ceil(sqrt(spec.cells * w / h * .87f)).toInt().coerceIn(1, spec.cells)
        val rows = (spec.cells + columns - 1) / columns
        val side = min((w - 6 * dp) / ((columns + .5f) * sqrt(3f)), (h - 6 * dp) / (1.5f * rows + .5f))
        val step = sqrt(3f) * side
        val x0 = (w - (columns + .5f) * step) / 2
        val y0 = (h - (1.5f * rows + .5f) * side) / 2
        var k = 0
        spec.allocation.forEachIndexed { i, count ->
            repeat(count) {
                val row = k / columns
                val p = Offset(x0 + (k % columns + .5f + (row % 2) * .5f) * step, y0 + (row * 1.5f + 1) * side)
                val cell = Path().apply {
                    for (j in 0..5) {
                        val x = p.x + sin(j * PI / 3).toFloat() * side * .9f
                        val y = p.y + cos(j * PI / 3).toFloat() * side * .9f
                        if (j == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                }
                mark(i, { (p - it).getDistance() }) {
                    drawPath(cell, ink(i))
                    if (active == i) drawPath(cell, colors.ink, style = Stroke(dp))
                }
                k++
            }
        }
    }

    private fun mirror() {
        val axis = (h - 20 * dp) / 2
        fun x(i: Int) = if (n == 1) w / 2 else 22 * dp + (w - 44 * dp) * i / (n - 1)
        ticks(data.map { it.label }, ::x)
        marks += { drawLine(colors.muted, Offset(0f, axis), Offset(w, axis), dp) }
        for (side in 0..1) {
            var prev: Offset? = null
            data.forEachIndexed { i, item ->
                val value = if (side == 0) item.value else item.second
                val p = value?.let {
                    Offset(x(i), axis + (if (side == 0) -1 else 1) * (it / spec.maximum).toFloat() * (axis - 9 * dp))
                }
                val a = prev
                prev = p
                if (p != null) mark(i, { abs(it.x - p.x) }) {
                    if (a != null) {
                        val area = Path().apply {
                            moveTo(a.x, axis)
                            lineTo(a.x, a.y)
                            lineTo(p.x, p.y)
                            lineTo(p.x, axis)
                            close()
                        }
                        drawPath(area, ink(side).copy(alpha = .23f))
                        drawLine(ink(side), a, p, 2 * dp)
                    }
                    drawCircle(ink(side), 3 * dp, p)
                    if (i == active) drawCircle(colors.ink, 5 * dp, p, style = Stroke(1.6f * dp))
                }
            }
        }
    }

    private fun polar() {
        val slot = 360f / n
        marks += { for (ring in 1..4) drawCircle(colors.line, r * ring / 4, mid, style = Stroke(dp)) }
        data.forEachIndexed { i, item ->
            val radius = r * sqrt((item.value ?: 0.0) / spec.maximum).toFloat()
            val origin = mid - Offset(radius, radius)
            val box = Size(radius * 2, radius * 2)
            mark(i, { point ->
                val d = point - mid
                val angle = (atan2(d.y, d.x) * 180f / PI.toFloat() + 450f) % 360
                if ((angle / slot).toInt() == i) 0f else Float.POSITIVE_INFINITY
            }) {
                if (radius > 0f) {
                    val angle = i * slot - 90
                    val sweep = if (n == 1) 360f else slot - min(1.4f, slot * .09f)
                    drawArc(ink(i).copy(alpha = .87f), angle, sweep, true, origin, box)
                    if (i == active) drawArc(colors.ink, angle, sweep, true, origin, box, style = Stroke(1.8f * dp))
                }
            }
        }
    }

    private fun pyramid() {
        val step = h / n
        val gutter = min(88 * dp, w * .34f)
        val limit = (w - gutter) / 2 - 5 * dp
        data.forEachIndexed { i, item ->
            val y = (i + .5f) * step
            mark(i, { abs(y - it.y) }) {
                text(item.label, Offset(w / 2, y), gutter - 5 * dp, if (i == active) colors.ink else colors.muted)
                listOf(item.value, item.second).forEachIndexed { side, value ->
                    if (value != null && value > 0) {
                        val length = limit * (value / spec.maximum).toFloat()
                        val x = if (side == 0) (w - gutter) / 2 - length else (w + gutter) / 2
                        val height = min(step * .7f, 32 * dp)
                        val top = Offset(x, y - height / 2)
                        val box = Size(length, height)
                        drawRect(ink(side), top, box)
                        if (active == i) drawRect(colors.ink, top, box, style = Stroke(1.5f * dp))
                    }
                }
            }
        }
    }

    private fun rings() {
        val gap = r / (n + .95f)
        val stroke = Stroke(gap * .68f, cap = StrokeCap.Round)
        data.forEachIndexed { i, item ->
            val radius = r - gap * i
            val extent = (item.value!! / item.second!!).coerceIn(0.0, 1.0).toFloat() * 360f
            mark(i, { abs((it - mid).getDistance() - radius) }) {
                drawCircle(colors.line, radius, mid, style = stroke)
                if (extent > 0) drawArc(ink(i), -90f, extent, false, mid - Offset(radius, radius),
                    Size(radius * 2, radius * 2), style = stroke)
                if (active == i) drawCircle(colors.ink, radius + gap * .42f, mid, style = Stroke(1.3f * dp))
            }
        }
    }

    private fun tree(indices: List<Int>, rect: Rect) {
        if (indices.isEmpty()) return
        if (indices.size == 1) {
            val i = indices.first()
            mark(i, { if (rect.contains(it)) 0f else Float.POSITIVE_INFINITY }) {
                val color = ink(i)
                drawRect(color, rect.topLeft, rect.size)
                drawRect(if (active == i) colors.ink else colors.surface, rect.topLeft, rect.size,
                    style = Stroke(if (active == i) 3 * dp else 1.5f * dp))
                if (rect.width > 34 * dp && rect.height > 20 * dp) text(data[i].label, rect.center,
                    rect.width - 9 * dp, if (color.luminance() > .18f) Color.Black else Color.White)
            }
            return
        }
        val sum = indices.sumOf { data[it].value!! }
        var partial = 0.0
        var split = 0
        while ((split == 0 || partial < sum / 2) && split < indices.lastIndex) {
            partial += data[indices[split]].value!!
            split++
        }
        val fraction = (partial / sum).toFloat()
        val wide = rect.width >= rect.height
        val x = rect.left + rect.width * fraction
        val y = rect.top + rect.height * fraction
        tree(indices.take(split), if (wide) rect.copy(right = x) else rect.copy(bottom = y))
        tree(indices.drop(split), if (wide) rect.copy(left = x) else rect.copy(top = y))
    }

    private fun sankey() {
        val stages = spec.stages ?: return
        val columns = stages.keys.groupBy { stages.getValue(it) }
        val last = columns.keys.maxOrNull() ?: return
        if (last == 0) return
        val outgoing = data.groupBy { it.group }
        val incoming = data.groupBy { it.label }
        val total = spec.total ?: return
        val weights = stages.keys.associateWith { id ->
            max(outgoing[id].orEmpty().sumOf { it.value!! }, incoming[id].orEmpty().sumOf { it.value!! }) / total
        }
        val gap = 21 * dp
        val scale = columns.values.minOf { nodes ->
            val sum = nodes.sumOf { weights.getValue(it) }
            if (sum <= 0.0) Double.POSITIVE_INFINITY else (h - nodes.size * gap) / sum
        }
        val bar = 9 * dp
        val boxes = mutableMapOf<String, Rect>()
        columns.forEach { (stage, nodes) ->
            val x = 26 * dp + ((w - 52 * dp - bar) * stage / last)
            val used = nodes.sumOf { weights.getValue(it) } * scale + nodes.size * gap
            var y = ((h - used) / 2).toFloat()
            for (node in nodes) {
                val height = (weights.getValue(node) * scale).toFloat()
                boxes[node] = Rect(x, y + gap, x + bar, y + gap + height)
                y += height + gap
            }
        }
        val nextOut = boxes.mapValues { it.value.top }.toMutableMap()
        val nextIn = nextOut.toMutableMap()
        data.forEachIndexed { i, flow ->
            val thick = (flow.value!! / total * scale).toFloat()
            if (thick <= 0f) return@forEachIndexed
            val source = boxes.getValue(flow.group)
            val dest = boxes.getValue(flow.label)
            val x0 = source.right
            val x1 = dest.left
            val y0 = nextOut.getValue(flow.group)
            val y1 = nextIn.getValue(flow.label)
            nextOut[flow.group] = y0 + thick
            nextIn[flow.label] = y1 + thick
            // One-third handles give x(t) = x0 + t * (x1 - x0), so hit testing can use the exact cubic y(t).
            val a = x0 + (x1 - x0) / 3
            val b = x1 - (x1 - x0) / 3
            val ribbon = Path().apply {
                moveTo(x0, y0)
                cubicTo(a, y0, b, y1, x1, y1)
                lineTo(x1, y1 + thick)
                cubicTo(b, y1 + thick, a, y0 + thick, x0, y0 + thick)
                close()
            }
            val group = spec.groups.indexOf(flow.group)
            mark(i, { point ->
                val t = ((point.x - x0) / (x1 - x0)).coerceIn(0f, 1f)
                val y = y0 + (y1 - y0) * t * t * (3f - 2f * t)
                val inside = point.x in source.left..dest.right && point.y in y..(y + thick)
                if (inside) abs(point.y - y - thick / 2) else Float.POSITIVE_INFINITY
            }) {
                drawPath(ribbon, ink(group).copy(alpha = if (i == active) .91f else .38f))
                if (i == active) drawPath(ribbon, colors.ink, style = Stroke(1.25f * dp))
            }
        }
        boxes.forEach { (node, rect) ->
            marks += {
                if (rect.height > 0) drawRect(colors.ink, rect.topLeft, rect.size)
                text(node, Offset(rect.center.x, rect.top - 10 * dp), w / columns.size - 7 * dp)
            }
        }
    }
}

/** Ordered numeric coordinates, with optional lower and upper bounds for an interval layer. */
@Immutable
data class PanePlotSample(
    val label: String, val x: Double, val y: Double?, val low: Double? = null, val high: Double? = null,
)

@Immutable
data class PanePlotDomain(val min: Double, val max: Double)

internal sealed class PlotLayer {
    data class Line(val color: Color?, val width: Dp) : PlotLayer()
    data class Points(val color: Color?, val radius: Dp) : PlotLayer()
    data class Interval(val color: Color?, val alpha: Float) : PlotLayer()
    data class Rule(val y: Double, val color: Color?) : PlotLayer()
}

/** Layers paint in declaration order on the same X and Y scales. */
class PanePlotScope internal constructor() {
    internal val layers = mutableListOf<PlotLayer>()
    fun line(color: Color? = null, width: Dp = 2.dp) {
        require(width > 0.dp && width.value.isFinite())
        layers += PlotLayer.Line(color, width)
    }
    fun points(color: Color? = null, radius: Dp = 4.dp) {
        require(radius > 0.dp && radius.value.isFinite())
        layers += PlotLayer.Points(color, radius)
    }
    fun interval(color: Color? = null, alpha: Float = .18f) {
        require(alpha in 0f..1f)
        layers += PlotLayer.Interval(color, alpha)
    }
    fun rule(y: Double, color: Color? = null) {
        layers += PlotLayer.Rule(y, color)
    }
}

private data class PlotScene(
    val samples: List<PanePlotSample>,
    val layers: List<PlotLayer>,
    val xDomain: PanePlotDomain?,
    val yDomain: PanePlotDomain?,
) {
    val x = samples.map { it.x }
    val rules = layers.filterIsInstance<PlotLayer.Rule>().map { it.y }
    val hasInterval = layers.any { it is PlotLayer.Interval }
    val hasReadings = layers.any { it is PlotLayer.Line || it is PlotLayer.Points }
    val y = samples.flatMap { sample ->
        listOfNotNull(sample.y?.takeIf { hasReadings }, sample.low?.takeIf { hasInterval }, sample.high?.takeIf { hasInterval })
    } + rules
    fun invalid(english: Boolean): String? {
        fun t(zh: String, en: String) = if (english) en else zh
        fun invalidDomain(d: PanePlotDomain?, numbers: List<Double>) = d != null &&
            (!d.min.isFinite() || !d.max.isFinite() || d.min >= d.max || numbers.any { it !in d.min..d.max })
        return when {
            !hasInterval && !hasReadings -> t("请添加折线、点或区间图层", "Add a line, point or interval layer")
            x.any { !it.isFinite() } || y.any { !it.isFinite() } -> t("坐标须为有限值", "Coordinates must be finite")
            samples.any { (it.low == null) != (it.high == null) ||
                (it.low != null && it.high != null && it.low > it.high) } ->
                t("请同时提供有效的区间下限和上限", "Provide both interval bounds in ascending order")
            invalidDomain(xDomain, x) || invalidDomain(yDomain, y) ->
                t("坐标域须递增并涵盖数据与参考线", "Domains must increase and cover data and rules")
            else -> null
        }
    }
}

@Composable
fun PanePlot(
    data: List<PanePlotSample>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    xUnit: String = "",
    xDomain: PanePlotDomain? = null,
    yDomain: PanePlotDomain? = null,
    onSelect: (Int) -> Unit = {},
    layers: PanePlotScope.() -> Unit = { line(); points() },
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val scope = PanePlotScope().apply(layers)
    val scene = PlotScene(data.toList(), scope.layers.toList(), xDomain, yDomain)
    val failure = error?.ifBlank { t("请求失败", "Request failed") } ?: scene.invalid(english)
    val message = when {
        loading -> t("加载中…", "Loading…")
        failure != null -> failure
        data.isEmpty() -> t("暂无数据", "No data")
        data.none { (scene.hasInterval && it.low != null) || (scene.hasReadings && it.y != null) } ->
            t("当前图层没有有效读数", "No observations for these layers")
        else -> null
    }
    fun read(i: Int): String {
        val p = data[i]
        val x = plotNumber(p.x) + if (xUnit.isBlank()) "" else " $xUnit"
        val suffix = if (unit.isBlank()) "" else " $unit"
        val y = p.y?.let { plotNumber(it) + suffix } ?: t("缺失", "Missing")
        val bounds = if (scene.hasInterval && p.low != null && p.high != null)
            " · [" + plotNumber(p.low) + ", " + plotNumber(p.high) + "]" + suffix else ""
        return "X $x · Y $y" + bounds
    }
    PlotContent(scene, data.size, modifier, title.ifBlank { t("组合图", "Layered plot") },
        height, loading, failure, message, selected, english, onSelect,
        label = { data[it].label.ifBlank { "#" + (it + 1) } }, read = ::read,
        step = { i, key ->
            when (key) {
                Key.MoveHome -> 0
                Key.MoveEnd -> data.lastIndex
                Key.DirectionLeft, Key.DirectionUp -> (i - 1).coerceAtLeast(0)
                Key.DirectionRight, Key.DirectionDown -> (i + 1).coerceAtMost(data.lastIndex)
                else -> null
            }
        }, compact = { _, _ -> false }) { w, h, dp -> LayeredPlotLayout(scene, w, h, dp) }
}

private class LayeredPlotLayout(
    val scene: PlotScene, val w: Float, val h: Float, val dp: Float,
) : PanePlotLayout {
    val left = 46 * dp
    val right = w - 22 * dp
    val top = 14 * dp
    val bottom = h - 24 * dp
    val xd = scene.xDomain ?: PanePlotDomain(scene.x.min(), scene.x.max())
    val yd = scene.yDomain ?: PanePlotDomain(scene.y.min(), scene.y.max())
    fun factor(n: Double, d: PanePlotDomain): Float {
        if (d.max == d.min) return .5f
        val scale = max(abs(d.min), abs(d.max))
        return ((n / scale - d.min / scale) / (d.max / scale - d.min / scale)).toFloat()
    }
    fun x(v: Double) = left + factor(v, xd) * (right - left)
    fun y(v: Double) = bottom - factor(v, yd) * (bottom - top)
    val positions = scene.samples.map { p -> p.y?.let { Offset(x(p.x), y(it)) } }
    override fun hit(pos: Offset) = scene.samples.indices.minByOrNull { i ->
        positions[i]?.let { (pos - it).getDistance() } ?: abs(x(scene.samples[i].x) - pos.x)
    }
    override fun draw(scope: DrawScope, colors: PaneColors, measurer: TextMeasurer, style: TextStyle, active: Int) {
        val ink = PlotInk(scope, colors, measurer, style, active)
        with(ink) {
            for (v in listOf(yd.min, yd.max).distinct()) {
                drawLine(colors.line, Offset(left, y(v)), Offset(right, y(v)), dp)
                text(plotNumber(v), Offset(22 * dp, y(v)), 39 * dp)
            }
            for (v in listOf(xd.min, xd.max).distinct()) {
                text(plotNumber(v), Offset(x(v), h - 11 * dp), 45 * dp)
            }
            val cursor = x(scene.samples[active].x)
            drawLine(colors.muted.copy(alpha = .5f), Offset(cursor, top), Offset(cursor, bottom), dp)
            for (layer in scene.layers) when (layer) {
                is PlotLayer.Points -> positions.filterNotNull().forEach {
                    drawCircle(layer.color ?: colors.accent, layer.radius.toPx(), it)
                }
                is PlotLayer.Line -> positions.forEachIndexed { i, p ->
                    val before = positions.getOrNull(i - 1)
                    if (p != null && before != null) drawLine(layer.color ?: colors.accent,
                        before, p, layer.width.toPx(), StrokeCap.Round)
                    if (p != null && before == null && positions.getOrNull(i + 1) == null) {
                        drawCircle(layer.color ?: colors.accent, layer.width.toPx(), p)
                    }
                }
                is PlotLayer.Rule -> drawLine(layer.color ?: colors.danger,
                    Offset(left, y(layer.y)), Offset(right, y(layer.y)), 1.5f * dp,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * dp, 3 * dp)))
                is PlotLayer.Interval -> scene.samples.forEachIndexed { i, p ->
                    if (p.low == null || p.high == null) return@forEachIndexed
                    val a = scene.samples.getOrNull(i - 1)
                    val color = (layer.color ?: colors.accent).copy(alpha = layer.alpha)
                    drawLine(color, Offset(x(p.x), y(p.low)), Offset(x(p.x), y(p.high)), 2 * dp)
                    if (a?.low != null && a.high != null) {
                        val band = Path().apply {
                            moveTo(x(a.x), y(a.low))
                            lineTo(x(a.x), y(a.high))
                            lineTo(x(p.x), y(p.high))
                            lineTo(x(p.x), y(p.low))
                            close()
                        }
                        drawPath(band, color)
                    }
                }
            }
            positions[active]?.let { drawCircle(colors.ink, 6 * dp, it, style = Stroke(1.6f * dp)) }
        }
    }
}
