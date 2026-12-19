package dev.ktpane.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

private fun Int.padded(digits: Int = 2) = toString().padStart(digits, '0')

/** Gregorian calendar date without a time zone. Month and day start at 1. */
@Immutable
data class PaneDate(val year: Int, val month: Int, val day: Int) : Comparable<PaneDate> {
    init {
        require(year in 1..9999 && month in 1..12 && day in 1..daysInMonth)
    }

    private val leapYear: Boolean get() = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

    val daysInMonth: Int get() = when (month) {
        2 -> if (leapYear) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    // 0001-01-01 was Monday. The largest supported ordinal fits in Int.
    private val ordinal: Int get() {
        val y = year - 1
        val before = (367 * month - 362) / 12
        val correction = if (month <= 2) 0 else if (leapYear) 1 else 2
        return 365 * y + y / 4 - y / 100 + y / 400 + before - correction + day - 1
    }

    /** ISO day of the week, from Monday (1) to Sunday (7). */
    val dayOfWeek: Int get() = ordinal % 7 + 1

    fun daysUntil(other: PaneDate): Int = other.ordinal - ordinal

    override fun compareTo(other: PaneDate): Int =
        compareValuesBy(this, other, PaneDate::year, PaneDate::month, PaneDate::day)

    override fun toString(): String = "${year.padded(4)}-${month.padded()}-${day.padded()}"

    internal fun shiftMonth(offset: Int): PaneDate {
        val index = (year - 1) * 12 + month - 1 + offset
        if (index < 0) return Min
        if (index >= 9999 * 12) return Max
        val first = PaneDate(index / 12 + 1, index % 12 + 1, 1)
        return first.copy(day = day.coerceAtMost(first.daysInMonth))
    }

    // The calendar moves one day or one week at a time.
    internal fun shiftWeekday(offset: Int): PaneDate {
        require(offset in -7..7)
        val next = day + offset
        if (next < 1) {
            if (year == 1 && month == 1) return Min
            val prev = shiftMonth(-1)
            return prev.copy(day = prev.daysInMonth + next)
        }
        if (next > daysInMonth) {
            if (year == 9999 && month == 12) return Max
            return shiftMonth(1).copy(day = next - daysInMonth)
        }
        return copy(day = next)
    }

    companion object {
        val Min = PaneDate(1, 1, 1)
        val Max = PaneDate(9999, 12, 31)
    }
}

/** Local wall time at minute precision. */
@Immutable
data class PaneTime(val hour: Int, val minute: Int) {
    init { require(hour in 0..23 && minute in 0..59) }
    override fun toString(): String = "${hour.padded()}:${minute.padded()}"
}

private val week = listOf("一", "二", "三", "四", "五", "六", "日")

/** Accessible names and tooltips shared by inline calendars and date popups. */
@Immutable
data class PaneCalendarLabels(val previousMonth: String = "上个月", val nextMonth: String = "下个月")

val LocalPaneCalendarLabels = staticCompositionLocalOf { PaneCalendarLabels() }

@Composable
fun PaneCalendar(
    value: PaneDate,
    modifier: Modifier = Modifier,
    minDate: PaneDate = PaneDate.Min,
    maxDate: PaneDate = PaneDate.Max,
    enabled: Boolean = true,
    weekdays: List<String> = week,
    onSelect: (PaneDate) -> Unit,
) {
    CalendarGrid(value, null, modifier, minDate, maxDate, enabled, weekdays, false, onSelect)
}

@Composable
fun PaneDatePicker(
    value: PaneDate,
    modifier: Modifier = Modifier,
    minDate: PaneDate = PaneDate.Min,
    maxDate: PaneDate = PaneDate.Max,
    enabled: Boolean = true,
    weekdays: List<String> = week,
    onSelect: (PaneDate) -> Unit,
) {
    require(value in minDate..maxDate && weekdays.size == 7)
    ActionPopup(value.toString(), modifier, enabled, 306.dp, 6.dp) { _, close ->
        CalendarGrid(value, null, Modifier, minDate, maxDate, true, weekdays, true) { date ->
            close()
            onSelect(date)
        }
    }
}

/** Null end means a second selection is pending. Two clicks always produce an ordered range. */
@Composable
fun PaneDateRangePicker(
    start: PaneDate,
    end: PaneDate?,
    modifier: Modifier = Modifier,
    minDate: PaneDate = PaneDate.Min,
    maxDate: PaneDate = PaneDate.Max,
    enabled: Boolean = true,
    weekdays: List<String> = week,
    onChange: (PaneDate, PaneDate?) -> Unit,
) {
    require(end == null || end in start..maxDate)
    Column(modifier.widthIn(max = 328.dp)) {
        PaneText("$start  –  ${end ?: "…"}", color = LocalPaneColors.current.muted,
            size = LocalPaneMetrics.current.caption, modifier = Modifier.padding(bottom = 6.dp))
        CalendarGrid(start, end, Modifier, minDate, maxDate, enabled, weekdays, false) { date ->
            when {
                end != null -> onChange(date, null)
                date < start -> onChange(date, start)
                else -> onChange(start, date)
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    start: PaneDate, end: PaneDate?, modifier: Modifier, min: PaneDate, max: PaneDate,
    enabled: Boolean, weekdays: List<String>, autoFocus: Boolean, select: (PaneDate) -> Unit,
) {
    require(start in min..max && weekdays.size == 7)
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val labels = LocalPaneCalendarLabels.current
    val shape = RoundedCornerShape(metrics.radius)
    var cursor by remember(start, end, min, max) { mutableStateOf(end ?: start) }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val first = cursor.copy(day = 1)
    val last = cursor.copy(day = cursor.daysInMonth)
    val offset = first.dayOfWeek - 1
    fun move(date: PaneDate) {
        cursor = date.coerceIn(min, max)
    }
    Column(modifier.widthIn(max = 328.dp).fillMaxWidth().alpha(if (enabled) 1f else .55f)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneIconButton(PaneIcons.Back, labels.previousMonth, enabled = enabled && first > min) {
                move(cursor.shiftMonth(-1))
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                PaneText("${cursor.year.padded(4)} · ${cursor.month.padded()}", weight = FontWeight.Bold)
            }
            PaneIconButton(PaneIcons.Forward, labels.nextMonth, enabled = enabled && last < max) {
                move(cursor.shiftMonth(1))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach {
                Box(Modifier.weight(1f).height(28.dp), contentAlignment = Alignment.Center) {
                    PaneText(it, color = colors.muted, size = metrics.caption, maxLines = 1)
                }
            }
        }
        // One keyboard stop, but each day remains a separate accessibility action.
        // An onClick on this parent would merge all 31 buttons into a single name.
        Column(Modifier.fillMaxWidth().focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                stateDescription = cursor.toString()
                if (!enabled) disabled()
            }
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> move(cursor.shiftWeekday(-1))
                    Key.DirectionRight -> move(cursor.shiftWeekday(1))
                    Key.DirectionUp -> move(cursor.shiftWeekday(-7))
                    Key.DirectionDown -> move(cursor.shiftWeekday(7))
                    Key.MoveHome -> move(first)
                    Key.MoveEnd -> move(last)
                    Key.PageUp -> move(cursor.shiftMonth(if (event.isShiftPressed) -12 else -1))
                    Key.PageDown -> move(cursor.shiftMonth(if (event.isShiftPressed) 12 else 1))
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> select(cursor)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }.focusable(enabled)) {
            // Keep the navigation bar fixed when crossing a five/six-week boundary.
            repeat(6) { row ->
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { col ->
                        val day = row * 7 + col - offset + 1
                        val cell = Modifier.weight(1f).height(metrics.controlHeight.coerceIn(30.dp, 36.dp))
                        // Keep adjacent days read-only, but include them in the same
                        // visible selection strip as days of the displayed month.
                        val current = day in 1..cursor.daysInMonth
                        val date = if (current) cursor.copy(day = day) else {
                            val adjacent = if (day < 1) first.shiftMonth(-1) else first.shiftMonth(1)
                            if (adjacent.month == cursor.month) null else adjacent.copy(
                                day = if (day < 1) adjacent.daysInMonth + day else day - cursor.daysInMonth)
                        }
                        if (date == null) Spacer(cell) else key(date) {
                            val inside = end != null && date in start..end
                            val edge = (current || inside) && (date == start || date == end)
                            val strip = if (inside && start != end) {
                                val left = if (date == start || col == 0) metrics.radius else 0.dp
                                val right = if (date == end || col == 6) metrics.radius else 0.dp
                                val ends = RoundedCornerShape(topStart = left, bottomStart = left,
                                    topEnd = right, bottomEnd = right)
                                Modifier.background(colors.tint, ends)
                            } else Modifier
                            val action = if (!current) Modifier.clearAndSetSemantics {} else {
                                val available = enabled && date in min..max
                                val source = remember { MutableInteractionSource() }
                                Modifier.controlFrame(source, available)
                                    .semantics {
                                        contentDescription = date.toString()
                                        this.selected = edge || inside
                                    }.focusProperties { canFocus = false }
                                    .clickable(source, indication = null, enabled = available, role = Role.Button) {
                                        move(date)
                                        focus.requestFocus()
                                        select(date)
                                    }
                            }
                            val frame = if (focused && cursor == date) {
                                Modifier.border(2.dp, if (edge) colors.ink else colors.accent, shape)
                            } else Modifier
                            val selected = selectionProgress(edge)
                            val textColor = when {
                                edge -> colors.onAccent
                                current -> colors.ink
                                inside -> colors.muted
                                else -> colors.muted.copy(alpha = .42f)
                            }
                            Box(cell.padding(vertical = 1.dp).then(strip).padding(horizontal = 1.dp)
                                .then(action).background(colors.accent.copy(alpha = selected), shape)
                                .then(frame), contentAlignment = Alignment.Center) {
                                PaneText(date.day.toString(), color = textColor, size = metrics.body, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun PaneTimePicker(
    value: PaneTime,
    modifier: Modifier = Modifier,
    minuteStep: Int = 1,
    enabled: Boolean = true,
    onChange: (PaneTime) -> Unit,
) {
    require(minuteStep in 1..30 && 60 % minuteStep == 0 && value.minute % minuteStep == 0)
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TimeField(value.hour, 23, 1, enabled, "HH") { onChange(value.copy(hour = it)) }
        PaneText(":", weight = FontWeight.Bold)
        TimeField(value.minute, 60 - minuteStep, minuteStep, enabled, "mm") { onChange(value.copy(minute = it)) }
    }
}

@Composable
private fun TimeField(value: Int, max: Int, step: Int, enabled: Boolean, label: String, change: (Int) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val colors = LocalPaneColors.current
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    val focus = remember { FocusRequester() }
    val focused by source.collectIsFocusedAsState()
    fun move(delta: Int) {
        val next = (value + delta).coerceIn(0, max)
        if (next != value) change(next)
    }
    Column(Modifier.onPreviewKeyEvent { e ->
        if (!enabled || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) {
            Key.DirectionUp, Key.DirectionRight -> move(step)
            Key.DirectionDown, Key.DirectionLeft -> move(-step)
            Key.MoveHome -> change(0)
            Key.MoveEnd -> change(max)
            else -> return@onPreviewKeyEvent false
        }
        true
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        PaneButton("+", enabled = enabled && value < max, style = PaneButtonStyle.Quiet) { move(step) }
        Box(Modifier.size(62.dp, 44.dp).border(1.dp, if (focused) colors.accent else colors.line, shape)
            .focusRequester(focus)
            .pointerInput(enabled) {
                if (enabled) awaitPointerEventScope {
                    while (true) if (awaitPointerEvent().type == PointerEventType.Press) focus.requestFocus()
                }
            }
            .controlFrame(source, enabled).semantics {
                contentDescription = label
                stateDescription = value.padded()
                if (enabled) {
                    progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..max.toFloat(), max / step - 1)
                    setProgress { change(((it / step).roundToInt() * step).coerceIn(0, max)); true }
                } else disabled()
            }.focusable(enabled, source), contentAlignment = Alignment.Center) {
            PaneText(value.padded(), size = LocalPaneMetrics.current.title, weight = FontWeight.Medium)
        }
        PaneButton("−", enabled = enabled && value > 0, style = PaneButtonStyle.Quiet) { move(-step) }
    }
}

private val pickerColors = listOf(
    Color(0xff006b5d), Color(0xff335ce3), Color(0xff7c4bcc),
    Color(0xffd03666), Color(0xffe67521), Color(0xffebbf36)
)

private fun Color.rgbHex(): String = "#" + (toArgb() and 0xffffff).toString(16).padStart(6, '0').uppercase()

/** Opaque sRGB colors. Sliders edit one channel at a time and expose the exact byte value. */
@Composable
fun PaneColorPicker(
    value: Color,
    modifier: Modifier = Modifier,
    presets: List<Color> = pickerColors,
    enabled: Boolean = true,
    onChange: (Color) -> Unit,
) {
    require(value.alpha == 1f && presets.all { it.alpha == 1f })
    val colors = LocalPaneColors.current
    val rgb = value.toArgb()
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius)
    Column(modifier.widthIn(max = 328.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(34.dp).background(value, shape).border(1.dp, colors.line, shape))
            PaneText(value.rgbHex(), weight = FontWeight.Medium)
        }
        if (presets.isNotEmpty()) {
            FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { swatch ->
                    val source = remember { MutableInteractionSource() }
                    val current = swatch.toArgb() == rgb
                    Box(Modifier.size(33.dp).controlFrame(source, enabled).padding(3.dp)
                        .background(swatch, shape).border(1.dp, colors.line, shape)
                        .semantics { contentDescription = swatch.rgbHex() }
                        .selectable(current, source, indication = null, enabled = enabled, role = Role.RadioButton) {
                            onChange(swatch)
                        }, contentAlignment = Alignment.Center) {
                        val progress = selectionProgress(current)
                        if (progress > 0f) {
                            val mark = if (swatch.luminance() > .179f) Color.Black else Color.White
                            Box(Modifier.size(9.dp * progress).background(mark, RoundedCornerShape(50)))
                        }
                    }
                }
            }
        }
        listOf("R", "G", "B").forEachIndexed { index, label ->
            val shift = 16 - index * 8
            val channel = rgb shr shift and 255
            fun set(next: Int) {
                val bits = next.coerceIn(0, 255) shl shift
                val updated = (rgb and (255 shl shift).inv()) or bits
                if (updated != rgb) onChange(Color(updated))
            }
            Row(Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> set(channel - 1)
                    Key.DirectionUp, Key.DirectionRight -> set(channel + 1)
                    else -> return@onPreviewKeyEvent false
                }
                true
            }, verticalAlignment = Alignment.CenterVertically) {
                PaneText(label, Modifier.width(24.dp), color = colors.muted)
                PaneSlider(channel.toFloat(), Modifier.weight(1f), range = 0f..255f,
                    enabled = enabled, label = label) { set(it.roundToInt()) }
                PaneText(channel.toString(), Modifier.width(36.dp).padding(start = 6.dp))
            }
        }
    }
}
