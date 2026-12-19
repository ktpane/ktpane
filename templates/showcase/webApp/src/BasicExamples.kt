package dev.ktpane.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneButtonExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var enabled by remember { mutableStateOf(true) }
    var clicks by remember { mutableIntStateOf(0) }
    var last by remember { mutableStateOf<PaneButtonStyle?>(null) }
    val labels = mapOf(
        PaneButtonStyle.Primary to t("主要", "Primary"),
        PaneButtonStyle.Secondary to t("次要", "Secondary"),
        PaneButtonStyle.Quiet to t("轻量", "Quiet"),
        PaneButtonStyle.Danger to t("危险", "Danger")
    )
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            labels.forEach { (style, label) ->
                PaneButton(label, enabled = enabled, style = style) {
                    last = style
                    clicks++
                }
            }
        }
        PaneSwitch(enabled, t("启用按钮", "Enable buttons")) { enabled = it }
        val name = last?.let { labels.getValue(it) } ?: "—"
        PaneText(t("点击 $clicks 次 · 最近点击 $name", "Clicks $clicks · Last pressed $name"),
            color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneTextExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    val sizes = listOf(14, 20, 28)
    var index by remember { mutableIntStateOf(1) }
    var bold by remember { mutableStateOf(true) }
    var accent by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneText(t("山间日出 · 05:42", "Sunrise in the hills · 05:42"),
            color = if (accent) colors.accent else colors.ink,
            size = sizes[index].sp,
            weight = if (bold) FontWeight.Bold else FontWeight.Normal)
        PaneText(t("周六清晨，沿湖出发。", "Saturday morning on the lakeside trail."),
            color = colors.muted, size = 13.sp, maxLines = 1)
        PaneRadioGroup(sizes.map { "$it sp" }, index) { index = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneCheckbox(bold, t("粗体", "Bold")) { bold = it }
            PaneCheckbox(accent, t("强调色", "Accent")) { accent = it }
        }
    }
}

@Composable
fun PaneTextFieldExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    val title = remember { TextFieldState() }
    var enabled by remember { mutableStateOf(true) }
    val count = title.text.length
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTextField(title, Modifier.fillMaxWidth(),
            placeholder = t("输入行程名称", "Enter a trip name"), enabled = enabled)
        val warning = if (count > 24) t(" · 名称过长", " · Name too long") else ""
        PaneText("$count / 24$warning", color = if (count > 24) colors.danger else colors.muted)
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneSwitch(enabled, t("允许编辑", "Editable")) { enabled = it }
            PaneButton(t("清空", "Clear"), enabled = enabled && count > 0,
                style = PaneButtonStyle.Secondary) {
                title.edit { replace(0, length, "") }
            }
        }
    }
}

@Composable
fun PaneTextAreaExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    val notes = remember {
        TextFieldState(t("沿湖步道\n带上水和相机。", "Lakeside trail\nBring water and a camera."))
    }
    val focus = remember { FocusRequester() }
    var lines by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTextArea(notes, Modifier.fillMaxWidth().height(112.dp)
            .border(1.dp, colors.line, RoundedCornerShape(8.dp))
            .padding(12.dp).focusRequester(focus),
            onCaret = { lines = it.lines })
        val cursor = notes.selection.end
        val selected = notes.selection.length
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(t("全选", "Select all"), enabled = notes.text.isNotEmpty(),
                style = PaneButtonStyle.Secondary) {
                focus.requestFocus()
                notes.edit { selection = TextRange(0, length) }
            }
            PaneText(t("$lines 行 · 光标 $cursor · 已选 $selected",
                "Lines $lines · Caret $cursor · Selected $selected"),
                Modifier.padding(vertical = 8.dp), color = colors.muted)
        }
    }
}

@Composable
fun PaneCardExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val padding = listOf(8, 16, 24)
    var index by remember { mutableIntStateOf(1) }
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val transition = if (paneReduceMotion()) Modifier else Modifier.animateContentSize(tween(160))
        PaneCard(Modifier.fillMaxWidth().then(transition), padding = padding[index].dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaneText(t("周末徒步", "Weekend hike"), Modifier.weight(1f),
                    size = 18.sp, weight = FontWeight.SemiBold)
                PaneBadge("6.8 km")
            }
            if (expanded) {
                PaneText(t("湖畔码头 → 松林 → 山顶观景台", "Pier → Pine grove → Lookout"),
                    Modifier.padding(top = 8.dp), color = LocalPaneColors.current.muted)
            }
            PaneButton(if (expanded) t("收起路线", "Hide route") else t("查看路线", "Show route"),
                Modifier.padding(top = 12.dp), style = PaneButtonStyle.Secondary) {
                expanded = !expanded
            }
        }
        PaneRadioGroup(padding.map { "$it dp" }, index) { index = it }
    }
}
