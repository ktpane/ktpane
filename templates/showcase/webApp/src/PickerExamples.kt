package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun PaneCalendarExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val days = if (english) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("一", "二", "三", "四", "五", "六", "日")
    val leapDay = PaneDate(2028, 2, 29)
    val labels = if (english) PaneCalendarLabels("Previous month", "Next month") else PaneCalendarLabels()
    var selected by remember { mutableStateOf(leapDay) }
    var reset by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        key(reset) {
            CompositionLocalProvider(LocalPaneCalendarLabels provides labels) {
                PaneCalendar(selected, minDate = PaneDate(2028, 1, 20),
                    maxDate = PaneDate(2028, 3, 15), weekdays = days) { selected = it }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneBadge("$selected · " + days[selected.dayOfWeek - 1])
            PaneButton(t("回到闰日", "Leap day"), style = PaneButtonStyle.Quiet) {
                selected = leapDay
                reset++
            }
        }
    }
}

@Composable
fun PaneDatePickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val days = if (english) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("一", "二", "三", "四", "五", "六", "日")
    var selected by remember { mutableStateOf(PaneDate(2027, 6, 16)) }
    val labels = if (english) PaneCalendarLabels("Previous month", "Next month") else PaneCalendarLabels()
    var editing by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(t("预约到店", "In-store appointment"))
        CompositionLocalProvider(LocalPaneCalendarLabels provides labels) {
            PaneDatePicker(selected, minDate = PaneDate(2027, 6, 10),
                maxDate = PaneDate(2027, 7, 8), enabled = editing, weekdays = days) { selected = it }
        }
        PaneSwitch(editing, t("允许改期", "Allow changes")) { editing = it }
        PaneText(t("到店日期 · ", "Visit date · ") + selected)
    }
}

@Composable
fun PaneDateRangePickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val days = if (english) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("一", "二", "三", "四", "五", "六", "日")
    var start by remember { mutableStateOf(PaneDate(2027, 12, 29)) }
    var end by remember { mutableStateOf<PaneDate?>(PaneDate(2028, 1, 4)) }
    val labels = if (english) PaneCalendarLabels("Previous month", "Next month") else PaneCalendarLabels()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CompositionLocalProvider(LocalPaneCalendarLabels provides labels) {
            PaneDateRangePicker(start, end, weekdays = days) { first, last ->
                start = first
                end = last
            }
        }
        PaneText(end?.let { t("行程天数 · ", "Travel days · ") + (start.daysUntil(it) + 1) }
            ?: t("选择行程的另一个端点", "Select the other endpoint"))
    }
}

@Composable
fun PaneTimePickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var time by remember { mutableStateOf(PaneTime(9, 30)) }
    var quarter by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(t("提醒时间 · ", "Reminder · ") + time)
        PaneTimePicker(time, minuteStep = if (quarter) 15 else 1) { time = it }
        PaneSwitch(quarter, t("按 15 分钟调整", "15-minute steps")) {
            if (it) time = time.copy(minute = time.minute / 15 * 15)
            quarter = it
        }
    }
}

@Composable
fun PaneColorPickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val original = Color(0xff335ce3)
    var color by remember { mutableStateOf(original) }
    Column(Modifier.widthIn(max = 328.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneColorPicker(color) { color = it }
        PaneCard(Modifier.fillMaxWidth(), padding = 12.dp) {
            Box(Modifier.fillMaxWidth().height(6.dp).background(color))
            PaneText(t("项目封面", "Project cover"), Modifier.padding(top = 8.dp))
        }
        PaneButton(t("还原颜色", "Reset color"), enabled = color != original,
            style = PaneButtonStyle.Secondary) { color = original }
    }
}
