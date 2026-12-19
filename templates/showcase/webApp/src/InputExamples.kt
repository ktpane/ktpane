package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktpane.ui.*
import kotlin.math.roundToInt

@Composable
fun PaneSliderExample(english: Boolean) {
    var zoom by remember { mutableFloatStateOf(100f) }
    var locked by remember { mutableStateOf(false) }
    val label = if (english) "Zoom" else "缩放比例"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneBadge("$label · ${zoom.roundToInt()}%")
        PaneSlider(zoom, range = 50f..150f, steps = 9, enabled = !locked, label = label) { zoom = it }
        PaneText(if (english) "Morning at the lake" else "清晨的湖面", size = (zoom * .18f).sp)
        PaneSwitch(locked, if (english) "Lock zoom" else "锁定缩放") { locked = it }
    }
}

@Composable
fun PaneStepperExample(english: Boolean) {
    var count by remember { mutableIntStateOf(2) }
    val label = if (english) "Copies" else "份数"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(if (english) "Print · 12 pages per copy" else "打印设置 · 每份 12 页")
        PaneStepper(count, range = 1..8, label = label) { count = it }
        PaneBadge(if (english) "${count * 12} pages total" else "共 ${count * 12} 页")
    }
}

@Composable
fun PaneComboboxExample(english: Boolean) {
    val cities = if (english) listOf("Beijing", "Shanghai", "Hangzhou", "Suzhou", "Guangzhou", "Shenzhen")
        else listOf("北京", "上海", "杭州", "苏州", "广州", "深圳")
    var selected by remember { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneCombobox(cities, selected, placeholder = if (english) "Choose a city" else "选择城市",
            searchPlaceholder = if (english) "Search cities" else "搜索城市",
            emptyText = if (english) "No matching cities" else "未找到城市") { selected = it }
        selected?.let { index ->
            PaneText((if (english) "Destination · " else "目的地 · ") + cities[index])
            PaneButton(if (english) "Clear destination" else "清除目的地",
                style = PaneButtonStyle.Quiet) { selected = null }
        }
    }
}

@Composable
fun PaneMultiSelectExample(english: Boolean) {
    val labels = if (english) listOf("Travel", "Food", "Photo", "Hiking", "Culture")
        else listOf("旅行", "美食", "摄影", "徒步", "人文")
    var chosen by remember { mutableStateOf(setOf(0)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneMultiSelect(labels, chosen, label = if (english) "Add tag" else "添加标签",
            searchPlaceholder = if (english) "Search tags" else "搜索标签",
            removeLabel = { if (english) "Remove $it" else "移除$it" },
            emptyText = if (english) "No matching tags" else "无匹配标签") { chosen = it }
        PaneBadge(if (english) "${chosen.size} selected" else "已选 ${chosen.size} 个标签")
    }
}

@Composable
fun PaneToggleGroupExample(english: Boolean) {
    val options = if (english) listOf("Bold", "Italic", "Underline") else listOf("加粗", "斜体", "下划线")
    var styles by remember { mutableStateOf(setOf(0)) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneToggleGroup(options, styles, multiple = true) { styles = it }
        BasicText(if (english) "City walks · Guide" else "City walks · 城市漫步",
            style = LocalTextStyle.current.copy(
                color = LocalPaneColors.current.ink, fontSize = 18.sp, lineHeight = 28.sp,
                fontWeight = if (0 in styles) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (1 in styles) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (2 in styles) TextDecoration.Underline else TextDecoration.None
            ))
    }
}

@Composable
fun PaneInputOTPExample(english: Boolean) {
    val code = remember { TextFieldState() }
    var completions by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(if (english) "Try six sample digits" else "输入任意六位示例数字")
        PaneInputOTP(code, Modifier.fillMaxWidth(), label = if (english) "Test code" else "验证码") {
            completions++
        }
        if (code.text.length == 6) {
            PaneBadge(if (english) "All 6 digits entered" else "已填满 6 位")
        }
        PaneText(if (english) "Completed $completions times" else "已填满 $completions 次")
        PaneButton(if (english) "Clear" else "清空", enabled = code.text.isNotEmpty(),
            style = PaneButtonStyle.Secondary) { code.edit { replace(0, length, "") } }
    }
}

@Composable
fun PaneSearchFieldExample(english: Boolean) {
    val field = remember { TextFieldState() }
    var last by remember { mutableStateOf("") }
    val documents = if (english) listOf("Design notes", "Design brief", "Team schedule")
        else listOf("设计笔记", "设计说明", "团队日程")
    val hits = documents.filter { it.contains(field.text.toString().trim(), ignoreCase = true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSearchField(field, placeholder = if (english) "Search documents" else "搜索文档",
            clearLabel = if (english) "Clear" else "清空") { last = it }
        PaneText(hits.joinToString(" · ").ifEmpty { if (english) "No results" else "没有匹配的文档" })
        if (last.isNotEmpty()) PaneText((if (english) "Last search · " else "上次搜索 · ") + last)
    }
}

@Composable
fun PanePasswordFieldExample(english: Boolean) {
    val value = remember { TextFieldState() }
    var enabled by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(if (english) "Use sample text only" else "请勿输入真实密码")
        PanePasswordField(value, label = if (english) "Sample password" else "示例密码",
            showLabel = if (english) "Show" else "显示", hideLabel = if (english) "Hide" else "隐藏",
            enabled = enabled)
        PaneText(if (english) "Length · ${value.text.length}" else "长度 · ${value.text.length}")
        PaneSwitch(enabled, if (english) "Editable" else "允许编辑") { enabled = it }
    }
}
