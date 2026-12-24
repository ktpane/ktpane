package dev.ktpane.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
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

/** One ordered observation. A null value is a gap. Bars can group several series by label. */
@Immutable
data class PaneChartPoint(val label: String, val value: Double?, val series: String = "")

/** Equally spaced points in input order. A missing observation breaks the line. */
@Composable
fun PaneLineChart(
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
    Chart(ChartKind.Line, data, modifier, title, unit, height, loading, error,
        selected, english, onSelect)
}

/** Fill each uninterrupted run down or up to the specified baseline. */
@Composable
fun PaneAreaChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    baseline: Double = 0.0,
    onSelect: (Int) -> Unit = {},
) {
    Chart(ChartKind.Area, data, modifier, title, unit, height, loading, error,
        selected, english, onSelect, baseline = baseline)
}

/** Group points with the same label side by side. Values extend from zero. */
@Composable
fun PaneBarChart(
    data: List<PaneChartPoint>,
    modifier: Modifier = Modifier,
    title: String = "",
    unit: String = "",
    height: Dp = Dp.Unspecified,
    loading: Boolean = false,
    error: String? = null,
    selected: Int? = null,
    english: Boolean = false,
    horizontal: Boolean = false,
    onSelect: (Int) -> Unit = {},
) {
    Chart(ChartKind.Bar, data, modifier, title, unit, height, loading, error,
        selected, english, onSelect, horizontal = horizontal)
}

/** Values are non-negative. Hidden slices are excluded from the denominator. */
@Composable
fun PaneDonutChart(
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
    Chart(ChartKind.Donut, data, modifier, title, unit, height, loading, error,
        selected, english, onSelect)
}

private enum class ChartKind(val zh: String, val en: String) {
    Line("折线图", "Line chart"), Area("面积图", "Area chart"),
    Bar("柱状图", "Bar chart"), Donut("环形图", "Donut chart")
}

private fun number(value: Double) = plotNumber(value)

// Interpolated ticks can expose floating-point noise (e.g. 3.6 and 8.2).
// Keep the full source values for the readout, table and domain endpoints.
internal fun plotMidpoint(low: Double, high: Double): Double {
    val mid = low * .5 + high * .5
    val rounded = round(mid * 1000) / 1000
    return if (rounded > low && rounded < high) rounded else mid
}

private fun percentage(value: Double, total: Double): String = plotShare(value, total)

internal fun linearIndexStep(index: Int, key: Key, lastIndex: Int): Int? {
    if (lastIndex < 0) return null
    val base = index.coerceIn(0, lastIndex)
    return when (key) {
        Key.DirectionLeft, Key.DirectionUp -> (base - 1).coerceAtLeast(0)
        Key.DirectionRight, Key.DirectionDown -> (base + 1).coerceAtMost(lastIndex)
        Key.MoveHome -> 0
        Key.MoveEnd -> lastIndex
        else -> null
    }
}

@Composable
internal fun PlotShellHeader(name: String, canToggle: Boolean, expanded: Boolean, english: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = LocalPaneMetrics.current.controlHeight),
        verticalAlignment = Alignment.CenterVertically) {
        PaneText(name, Modifier.weight(1f), weight = FontWeight.SemiBold)
        if (canToggle) {
            PaneButton(if (expanded) (if (english) "Hide data" else "收起表格") else (if (english) "View data" else "数据表"),
                style = PaneButtonStyle.Quiet, onClick = onToggle)
        }
    }
}

@Composable
internal fun PlotTableRow(label: String, value: String, active: Boolean, valueMaxWidth: Dp, onClick: () -> Unit) {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().controlFrame(source, selected = active)
        .clickable(source, indication = null, role = Role.Button, onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText((if (active) "› " else "") + label, Modifier.weight(1f), size = 13.sp)
        PaneText(value, Modifier.widthIn(max = valueMaxWidth), size = 13.sp,
            weight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

internal fun PaneColors.seriesColor(index: Int): Color {
    val dark = surface.luminance() < 0.4f
    return when (index) {
        0 -> accent
        1 -> if (dark) Color(0xffffb570) else Color(0xffc6631e)
        2 -> if (dark) Color(0xff91bbff) else Color(0xff406cbe)
        3 -> if (dark) Color(0xffd3a6f5) else Color(0xff9156b9)
        4 -> if (dark) Color(0xfffa98ae) else Color(0xffb4436a)
        else -> Color.hsl((index * 137f + 105f) % 360f, .57f, if (dark) .68f else .43f)
    }
}

/** Width-based defaults avoid a flat strip on desktop. Explicit plotting heights take precedence. */
internal fun BoxWithConstraintsScope.plotHeight(height: Dp, minimum: Dp): Dp {
    if (height.isSpecified && height.value.isFinite()) return height.coerceAtLeast(minimum)
    val natural = (maxWidth * .22f + 128.dp).coerceIn(190.dp, 320.dp)
    return if (constraints.hasBoundedHeight) minOf(natural, (maxHeight - 116.dp).coerceAtLeast(minimum)) else natural
}

@Composable
internal fun PlotReadout(text: String) {
    val colors = LocalPaneColors.current
    val reduce = paneReduceMotion()
    val flash = remember { Animatable(0f) }
    LaunchedEffect(text, reduce) {
        if (!reduce) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(220))
        }
    }
    val alpha = if (reduce) 0f else flash.value
    Row(Modifier.fillMaxWidth().background(
        lerp(colors.canvas, colors.tint, alpha), RoundedCornerShape(7.dp))
        .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        PaneText(text, color = colors.ink, weight = FontWeight.Medium, size = 13.sp)
    }
}

@Composable
internal fun PlotMessage(message: String, error: Boolean, plotHeight: Dp, tableOnly: Boolean) {
    // Keep room for the canvas, its reading and its keyboard hint while the
    // data is unavailable. A compact table has no canvas to reserve.
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val minimum = if (tableOnly) metrics.controlHeight else plotHeight + 68.dp
    Box(Modifier.fillMaxWidth().heightIn(min = minimum)
        .background(if (error) colors.danger.copy(alpha = .06f) else colors.canvas,
            RoundedCornerShape(metrics.radius))
        .padding(12.dp), contentAlignment = Alignment.Center) {
        PaneText(message, color = if (error) colors.danger else colors.muted)
    }
}

@Composable
internal fun PlotTable(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (paneReduceMotion()) {
        if (visible) Column(Modifier.fillMaxWidth(), content = content)
    } else {
        AnimatedVisibility(visible,
            enter = expandVertically(tween(PaneMotion.Expand), expandFrom = Alignment.Top) + fadeIn(tween(PaneMotion.Hover)),
            exit = shrinkVertically(tween(PaneMotion.Selection), shrinkTowards = Alignment.Top) + fadeOut(tween(110))) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

/** All indices, including those in onSelect, refer to the original unfiltered list. */
@Composable
private fun Chart(
    kind: ChartKind,
    data: List<PaneChartPoint>,
    modifier: Modifier,
    title: String,
    unit: String,
    height: Dp,
    loading: Boolean,
    error: String?,
    selected: Int?,
    english: Boolean,
    onSelect: (Int) -> Unit,
    baseline: Double = 0.0,
    horizontal: Boolean = false,
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    val name = title.ifBlank { t(kind.zh, kind.en) }
    val donut = kind == ChartKind.Donut
    val points = data.toList()
    val labels = points.map { it.label }
    var hidden by remember(labels) { mutableStateOf(emptySet<Int>()) }
    var internal by remember(points) { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }
    val visible = points.indices.filter { it !in hidden }
    val total = if (donut) visible.sumOf { points[it].value ?: 0.0 } else 0.0
    val failure = when {
        loading -> null
        error != null -> error.ifBlank { t("数据加载失败", "Failed to load data") }
        !baseline.isFinite() || !total.isFinite() || points.any { it.value?.isFinite() == false } ->
            t("数据超出有效数值范围", "Values must be finite")
        donut && points.any { (it.value ?: 0.0) < 0.0 } ->
            t("占比数据不能包含负数", "Slices cannot have negative values")
        else -> null
    }
    val message = when {
        loading -> t("正在加载…", "Loading…")
        failure != null -> failure
        points.isEmpty() -> t("暂无数据", "No data")
        visible.isEmpty() -> t("请勾选至少一项", "Select at least one category")
        visible.none { points[it].value != null } -> t("所有读数均缺失", "All values missing")
        donut && total == 0.0 -> t("合计为零，暂无占比", "Zero total · no shares to display")
        else -> null
    }
    val active = (selected ?: internal).takeIf { it in visible } ?: visible.firstOrNull()
    fun select(index: Int) {
        if (selected == null) internal = index
        onSelect(index)
    }
    fun label(i: Int): String {
        val point = points[i]
        val category = point.label.ifBlank { "#" + (i + 1) }
        return if (point.series.isBlank()) category else category + " · " + point.series
    }
    fun value(i: Int): String {
        val v = points[i].value ?: return t("缺失", "Missing")
        val suffix = if (unit.isBlank()) "" else " $unit"
        val ratio = if (donut && total > 0) " · " + percentage(v, total) else ""
        return number(v) + suffix + ratio
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val plotHeight = plotHeight(height, 112.dp)
        val valueWidth = maxWidth * .52f
        val small = maxWidth < 188.dp
        val tableOnly = small || (kind == ChartKind.Bar &&
            5.dp * points.size > if (horizontal) plotHeight else maxWidth - 64.dp)
        val hasRows = visible.isNotEmpty() && !loading && failure == null
        val showTable = hasRows && (expanded || tableOnly || message != null)
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxWidth().then(scroll), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlotShellHeader(name, hasRows && !tableOnly && message == null, expanded, english) { expanded = !expanded }
            if (message != null) {
                PlotMessage(message, failure != null && !loading, plotHeight, tableOnly)
            } else if (!tableOnly && active != null) {
                val readout = label(active) + "    " + value(active)
                PlotReadout(readout)
                val hint = t("悬停或聚焦后用方向键逐项查看", "Hover or focus and use arrow keys")
                val plot = remember(kind, points, visible, total, horizontal, baseline) {
                    Plot(kind, points, visible, total, horizontal, baseline)
                }
                ChartCanvas(plot, plotHeight, active, readout, name + ". " + hint, ::select)
                if (kind == ChartKind.Bar && plot.series.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        plot.series.forEachIndexed { i, item ->
                            SeriesKey(i, item.ifBlank { "#" + (i + 1) })
                        }
                    }
                }
                PaneText(hint, color = colors.muted, size = 12.sp)
            }
            if (donut && !loading && failure == null && points.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    points.forEachIndexed { i, _ ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SeriesKey(i, "")
                            PaneCheckbox(i !in hidden, label(i)) { checked ->
                                hidden = if (checked) hidden - i else hidden + i
                                if (!checked && i == active) visible.firstOrNull { it != i }?.let(::select)
                                if (checked && active == null) select(i)
                            }
                        }
                    }
                }
            }
            PlotTable(showTable) {
                if (!hasRows) return@PlotTable
                visible.forEach { i ->
                    PlotTableRow(label(i), value(i), i == active, valueWidth) { select(i) }
                }
            }
        }
    }
}

@Composable
internal fun SeriesKey(index: Int, name: String) {
    val colors = LocalPaneColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(colors.seriesColor(index), RoundedCornerShape(3.dp)))
        if (name.isNotEmpty()) PaneText(name, Modifier.padding(start = 5.dp), size = 12.sp)
    }
}

/** Geometry and hit testing share the same categorical positions and slice boundaries. */
private class Plot(
    val kind: ChartKind,
    val data: List<PaneChartPoint>,
    val visible: List<Int>,
    val total: Double,
    val horizontal: Boolean,
    val baseline: Double,
) {
    val bars = kind == ChartKind.Bar
    val series = data.map { it.series }.distinct()
    val groups = if (bars) data.indices.groupBy { data[it].label }.values.toList()
        else data.indices.map { listOf(it) }
    val slots = FloatArray(data.size)
    val widths = FloatArray(data.size)
    val angles = FloatArray(data.size)
    val sweeps = FloatArray(data.size)
    val minimum = min(baseline, min(0.0, data.minOf { it.value ?: 0.0 }))
    val maximum = max(baseline, max(0.0, data.maxOf { it.value ?: 0.0 }))
        .let { if (it == minimum) 1.0 else it }
    // Normalize first so a range such as [-1e308, 1e308] cannot overflow.
    private val scale = max(abs(minimum), abs(maximum))
    fun fraction(v: Double) = ((v / scale - minimum / scale) /
        (maximum / scale - minimum / scale)).toFloat()
    fun center(group: Int) = when {
        bars -> (group + .5f) / groups.size
        groups.size == 1 -> .5f
        else -> group.toFloat() / groups.lastIndex
    }
    init {
        groups.forEachIndexed { group, indices ->
            val span = .78f / groups.size / indices.size
            indices.forEachIndexed { item, i ->
                slots[i] = center(group) + (item - (indices.size - 1) / 2f) * span
                widths[i] = span * .88f
            }
        }
        if (kind == ChartKind.Donut) {
            var sum = 0.0
            visible.forEach { i ->
                angles[i] = (sum / total * 360).toFloat()
                sum += data[i].value ?: 0.0
                sweeps[i] = (sum / total * 360).toFloat() - angles[i]
            }
        }
    }
}

private class Frame(val plot: Plot, val size: Size, val dp: Float) {
    val left = if (plot.horizontal) min(118 * dp, size.width * .34f) else 51 * dp
    val right = size.width - (if (plot.horizontal) 21 else 18) * dp
    val top = 12 * dp
    val bottom = size.height - 25 * dp
    val span = if (plot.horizontal) bottom - top else right - left
    val radius = size.minDimension * .38f
    val stroke = radius * .36f
    fun category(slot: Float) = (if (plot.horizontal) top else left) + slot * span
    fun axis(value: Double) = if (plot.horizontal) left + plot.fraction(value) * (right - left)
        else bottom - plot.fraction(value) * (bottom - top)
    fun hit(pos: Offset): Int? {
        if (plot.kind == ChartKind.Donut) {
            val delta = pos - size.center
            if (abs(delta.getDistance() - radius) > stroke * .65f) return null
            val angle = (atan2(delta.y, delta.x) * 180f / PI.toFloat() + 450f) % 360f
            return plot.visible.firstOrNull { angle >= plot.angles[it] && angle < plot.angles[it] + plot.sweeps[it] }
        }
        val pointer = if (plot.horizontal) pos.y else pos.x
        return plot.visible.minByOrNull { abs(category(plot.slots[it]) - pointer) }
    }
}

@Composable
private fun ChartCanvas(
    plot: Plot,
    height: Dp,
    active: Int,
    readout: String,
    description: String,
    select: (Int) -> Unit,
) {
    val colors = LocalPaneColors.current
    val text = LocalTextStyle.current.copy(fontSize = 11.sp, lineHeight = 14.sp, color = colors.muted)
    val measure = rememberTextMeasurer()
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val choose by rememberUpdatedState(select)
    val current by rememberUpdatedState(active)
    val dp = LocalDensity.current.density
    val index = plot.visible.indexOf(active)
    fun move(to: Int) { if (plot.visible.isNotEmpty()) select(plot.visible[to.coerceIn(plot.visible.indices)]) }
    Canvas(Modifier.fillMaxWidth().height(height.coerceAtLeast(112.dp))
        .focusRing(focused, colors.accent, RoundedCornerShape(6.dp))
        .semantics {
            contentDescription = description
            stateDescription = readout
            if (index >= 0 && plot.visible.isNotEmpty()) {
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..plot.visible.lastIndex.toFloat())
                setProgress { move(it.roundToInt()); true }
            }
        }
        .focusRequester(focus).onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent { e ->
            if (!e.isPaneKeyDown() || plot.visible.isEmpty()) return@onPreviewKeyEvent false
            val next = linearIndexStep(index, e.key, plot.visible.lastIndex) ?: return@onPreviewKeyEvent false
            move(next)
            true
        }.focusable()
        .pointerHoverIcon(PointerIcon.Hand)
        .pointerInput(plot, dp) {
            awaitPointerEventScope {
                // Compose may replay a stationary pointer after a keyboard-driven redraw.
                var previous = Offset.Unspecified
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type == PointerEventType.Exit) previous = Offset.Unspecified
                    if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                        val point = event.changes.firstOrNull() ?: continue
                        if (point.type == PointerType.Touch || previous == point.position) continue
                        previous = point.position
                        val i = Frame(plot, size.toSize(), dp).hit(point.position)
                        if (i != null && i != current) choose(i)
                    }
                }
            }
        }
        .pointerInput(plot, dp) {
            detectTapGestures { pos ->
                focus.requestFocus()
                Frame(plot, size.toSize(), dp).hit(pos)?.let(choose)
            }
        }
    ) {
        val frame = Frame(plot, size, dp)
        val labels = ChartLabels(measure, text)
        if (plot.kind == ChartKind.Donut) drawDonut(frame, active, colors, labels)
        else drawCartesian(frame, active, colors, labels)
    }
}

private class ChartLabels(val measure: TextMeasurer, val style: TextStyle) {
    fun DrawScope.label(
        value: String, x: Float, y: Float, width: Float,
        alignEnd: Boolean = false, emphasis: Boolean = false,
    ) {
        val style = if (emphasis) style.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
            else style
        val text = measure.measure(value, style, overflow = TextOverflow.Ellipsis, maxLines = 1,
            constraints = Constraints(maxWidth = width.toInt().coerceAtLeast(1)))
        val start = x - text.size.width * (if (alignEnd) 1f else .5f)
        drawText(text, topLeft = Offset(start.coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f)),
            y - text.size.height * .5f))
    }
}

private fun DrawScope.drawCartesian(frame: Frame, active: Int, colors: PaneColors, labels: ChartLabels) {
    val plot = frame.plot
    val dp = frame.dp
    val horizontal = plot.horizontal
    val zero = frame.axis(0.0)
    val base = frame.axis(plot.baseline)
    with(frame) {
        val ticks = mutableListOf<Double>()
        val midpoint = plotMidpoint(plot.minimum, plot.maximum)
        for (value in listOf(0.0, plot.baseline, plot.minimum, plot.maximum, midpoint)) {
            val axis = axis(value)
            if (ticks.any { abs(axis(it) - axis) < (if (horizontal) 48 else 17) * dp }) continue
            ticks += value
            val ink = if (value == 0.0) colors.muted else colors.line
            if (horizontal) drawLine(ink, Offset(axis, top), Offset(axis, bottom), dp)
            else drawLine(ink, Offset(left, axis), Offset(right, axis), dp)
            with(labels) {
                if (horizontal) label(number(value), axis, bottom + 12 * dp, 40 * dp)
                else label(number(value), left - 6 * dp, axis, left - 9 * dp, alignEnd = true)
            }
        }
        if (plot.baseline != 0.0) {
            drawLine(colors.muted, Offset(left, base), Offset(right, base), dp,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * dp, 3 * dp)))
        }
        val labelGap = (if (horizontal) 19 else 50) * dp
        val stride = ceil(plot.groups.size * labelGap / span).toInt().coerceAtLeast(1)
        for (g in plot.groups.indices step stride) {
            val pos = category(plot.center(g))
            val category = plot.data[plot.groups[g].first()].label
            with(labels) {
                if (horizontal) label(category, left - 7 * dp, pos, left - 10 * dp, alignEnd = true)
                else label(category, pos, bottom + 12 * dp,
                    min(180 * dp, span * stride / plot.groups.size - 4 * dp))
            }
        }
        if (plot.bars) {
            plot.data.forEachIndexed { i, point ->
                val value = point.value ?: return@forEachIndexed
                val color = colors.seriesColor(plot.series.indexOf(point.series))
                val center = category(plot.slots[i])
                val half = min(span * plot.widths[i], 46 * dp) / 2
                val end = axis(value)
                val origin = min(zero, end)
                val length = max(abs(zero - end), dp)
                val position = if (horizontal) Offset(origin, center - half) else Offset(center - half, origin)
                val dimensions = if (horizontal) Size(length, 2 * half) else Size(2 * half, length)
                drawRect(color, position, dimensions)
                if (i == active) drawRect(colors.ink, position, dimensions, style = Stroke(1.6f * dp))
            }
            return
        }
        val guide = category(plot.slots[active])
        drawLine(colors.muted.copy(alpha = .55f), Offset(guide, top), Offset(guide, bottom), dp)
        var previous: Offset? = null
        plot.data.forEachIndexed { i, point ->
            val here = point.value?.let { Offset(category(plot.slots[i]), axis(it)) }
            val last = previous
            previous = here
            if (here == null) return@forEachIndexed
            if (last != null) {
                if (plot.kind == ChartKind.Area) {
                    val area = Path().apply {
                        moveTo(last.x, base)
                        lineTo(last.x, last.y)
                        lineTo(here.x, here.y)
                        lineTo(here.x, base)
                        close()
                    }
                    drawPath(area, colors.accent.copy(alpha = .19f))
                }
                drawLine(colors.accent, last, here, 2.3f * dp, StrokeCap.Round)
            }
            drawCircle(colors.accent, 3 * dp, here)
        }
        plot.data[active].value?.let {
            val point = Offset(guide, axis(it))
            drawCircle(colors.surface, 6 * dp, point)
            drawCircle(colors.accent, 4 * dp, point)
        }
    }
}

private fun DrawScope.drawDonut(frame: Frame, active: Int, colors: PaneColors, labels: ChartLabels) {
    val plot = frame.plot
    val radius = frame.radius
    for (i in plot.visible) {
        val angle = plot.sweeps[i]
        if (angle <= 0f) continue
        val gap = if (angle == 360f) 0f else min(1.6f, angle * .09f)
        drawArc(colors.seriesColor(i), plot.angles[i] - 90 + gap / 2, angle - gap, false,
            center - Offset(radius, radius), Size(radius * 2, radius * 2),
            style = Stroke(frame.stroke * (if (i == active) 1.25f else 1f)))
    }
    val value = plot.data[active].value
    with(labels) {
        label(value?.let { number(it) } ?: "—", center.x, center.y - 9 * frame.dp,
            radius * 1.32f, emphasis = true)
        if (value != null) label(percentage(value, plot.total), center.x, center.y + 10 * frame.dp,
            radius * 1.32f)
    }
}
