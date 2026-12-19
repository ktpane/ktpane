package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun PaneBarPickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val values = listOf(18, 23, 42, 34, 12, 32, 28, 16, 31, 22, 8, 3)
    var selected by remember { mutableIntStateOf(3) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneBarPicker(values, selected, labels = values.indices.map { "${it + 8}:00" },
            label = t("每小时到访", "Hourly visits")) { selected = it }
        PaneButton(t("定位高峰", "Find peak"), style = PaneButtonStyle.Secondary) {
            selected = values.indexOf(values.max())
        }
    }
}

@Composable
fun PaneRangeMeterExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var level by remember { mutableIntStateOf(4) }
    var locked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneRangeMeter(level, -12..12, label = t("音量增益", "Gain"), enabled = !locked) { level = it }
        PaneSwitch(locked, t("锁定读数", "Lock reading")) { locked = it }
    }
}

@Composable
fun PaneCurrencyInputExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val state = remember { TextFieldState("38.50") }
    var currency by remember { mutableStateOf("CNY") }
    var minor by remember { mutableStateOf<Long?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneCurrencyInput(state, currency, currencies = listOf("CNY", "USD", "EUR"),
            onCurrencyChange = { currency = it }, invalidText = t("金额格式有误", "Invalid amount")) {
            minor = it
        }
        PaneText(t("最小单位 · ", "Minor units · ") + (minor?.toString() ?: "—"))
        PaneText(t("切换币种只更改标签。", "Changing currency keeps the amount."))
    }
}

@Composable
fun PaneExchangeExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val state = remember { TextFieldState("100.00") }
    var reversed by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(t("固定比例演示 · 非实时报价", "Fixed example ratio · no live quote"))
        PaneExchange(state, "USD", "CNY", 7, 1, reversed,
            swapLabel = t("交换方向", "Swap"), invalidText = t("金额无效", "Invalid amount")) {
            reversed = it
        }
    }
}

@Composable
fun PaneDayGridExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val values = List(84) { (it * 19 + it / 4) % 21 }
    var index by remember { mutableIntStateOf(37) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneDayGrid(values, index, labels = values.indices.map { t("第 ${it + 1} 天", "Day ${it + 1}") },
            label = t("练习次数", "Sessions")) { index = it }
        PaneButton(t("最后一天", "Last day")) { index = values.lastIndex }
    }
}

@Composable
fun PaneXYPadExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var x by remember { mutableFloatStateOf(.25f) }
    var y by remember { mutableFloatStateOf(.7f) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneXYPad(x, y, label = t("焦点坐标", "Focal point")) { a, b ->
            x = a
            y = b
        }
        PaneButton(t("回到中心", "Center"), style = PaneButtonStyle.Secondary) {
            x = .5f
            y = .5f
        }
    }
}

@Composable
fun PaneEmojiPickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val mood = t("心情", "Mood")
    val sky = t("天气", "Sky")
    val daily = t("日常", "Daily")
    val choices = listOf(
        PaneEmoji("😊", t("微笑", "Smile"), mood), PaneEmoji("❤️", t("爱心", "Love"), mood),
        PaneEmoji("👍", t("赞", "Like"), mood), PaneEmoji("☀️", t("晴天", "Sun"), sky),
        PaneEmoji("☁️", t("多云", "Cloud"), sky), PaneEmoji("☔", t("下雨", "Rain"), sky),
        PaneEmoji("✨", t("闪亮", "Sparkles"), mood), PaneEmoji("👋🏽", t("挥手", "Wave"), mood),
        PaneEmoji("🌈", t("彩虹", "Rainbow"), sky), PaneEmoji("☕", t("咖啡", "Coffee"), daily),
        PaneEmoji("👩‍💻", t("编程", "Coding"), daily), PaneEmoji("🚀", t("出发", "Launch"), daily)
    )
    var selected by remember { mutableStateOf("☀️") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneEmojiPicker(choices, selected, placeholder = t("按名称搜索", "Search names"),
            allLabel = t("全部", "All"), emptyText = t("没有匹配项", "No matches")) { selected = it }
        PaneText(t("已选 · ", "Picked · ") + selected + " " + choices.first { it.glyph == selected }.name)
    }
}

@Composable
fun PaneModelPickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val models = listOf(
        PaneModel("oak", "Oak", "Forest", t("轻量", "Light")),
        PaneModel("pine", "Pine", "Forest", t("长文本", "Long text")),
        PaneModel("reef", "Reef", "Ocean", t("图文", "Vision"))
    )
    var id by remember { mutableStateOf("pine") }
    var saved by remember { mutableStateOf(setOf("oak")) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneModelPicker(models, id, saved, { saved = it }, placeholder = t("按名称搜索", "Search models"),
            allLabel = t("全部", "All"), favoriteLabel = t("收藏", "Saved"),
            emptyText = t("没有匹配项", "No matches")) { id = it }
        PaneText(t("本地样本 · ", "Local example · ") + id)
    }
}

@Composable
fun PaneUsageExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var used by remember { mutableLongStateOf(80L) }
    var expanded by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneUsage(used, 100L, expanded, label = t("项目存储", "Project storage"),
            detail = t("本地样本 · 单位 MB", "Local example · MB")) { expanded = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("+ 15 MB", enabled = used < 125) { used += 15 }
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Secondary) { used = 80L }
        }
    }
}

@Composable
fun PaneDateTimePickerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var date by remember { mutableStateOf(PaneDate(2028, 2, 29)) }
    var time by remember { mutableStateOf(PaneTime(10, 15)) }
    val days = if (english) listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su")
        else listOf("一", "二", "三", "四", "五", "六", "日")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneDateTimePicker(date, time, minuteStep = 15, weekdays = days) { d, h ->
            date = d
            time = h
        }
        PaneText(t("本地预约 · ", "Local appointment · ") + "$date  $time")
    }
}
