package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneAvatarExample(english: Boolean) {
    val name = remember { TextFieldState("Lin Yu") }
    val label = if (english) "Display name" else "显示名称"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneAvatar(name.text.toString(), size = 52.dp)
            PaneText(name.text.toString().ifBlank { if (english) "Unnamed" else "未命名" }, maxLines = 2)
        }
        PaneTextField(name, placeholder = label)
    }
}

@Composable
fun PaneAvatarGroupExample(english: Boolean) {
    val names = if (english) listOf("Lin Yu", "Ada M", "Lee Chen", "Jo Lee", "Rin Wu", "Sam Cooper")
        else listOf("林雨", "安澜", "陈栩", "许波", "吴晓", "何月")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(if (english) "Reviewers · 6" else "审阅成员 · 6 人")
        PaneAvatarGroup(names, maxVisible = 3, collapseLabel = if (english) "Collapse" else "收起",
            expandLabel = if (english) "Show all reviewers" else "展开全部审阅成员")
    }
}

@Composable
fun PaneAspectRatioExample(english: Boolean) {
    var index by remember { mutableIntStateOf(0) }
    val ratios = listOf(16f / 9, 4f / 3, 1f)
    val labels = listOf("16:9", "4:3", "1:1")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(labels, index) { index = it }
        PaneAspectRatio(ratios[index], Modifier.width(210.dp)) {
            Box(Modifier.fillMaxSize().background(LocalPaneColors.current.tint),
                contentAlignment = Alignment.Center) {
                PaneText((if (english) "Cover · " else "封面 · ") + labels[index])
            }
        }
    }
}

@Composable
fun PaneCarouselExample(english: Boolean) {
    val slides = if (english) listOf("Coastal walks", "The old lighthouse", "Back to the port")
        else listOf("海岸漫步", "山崖上的灯塔", "归港")
    var page by remember { mutableIntStateOf(0) }
    var loop by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneCarousel(slides.size, page, { page = it }, loop = loop,
            previousLabel = if (english) "Previous" else "上一页",
            nextLabel = if (english) "Next" else "下一页") { index ->
            PaneAspectRatio(3f, Modifier.width(300.dp)) {
                PaneText(slides[index], size = LocalPaneMetrics.current.title)
            }
        }
        PaneSwitch(loop, if (english) "Loop pages" else "循环翻页") { loop = it }
    }
}

@Composable
fun PaneCodeBlockExample(english: Boolean) {
    var wrap by remember { mutableStateOf(false) }
    val code = "PaneText(\"City walks\", color = LocalPaneColors.current.accent, maxLines = 1)"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneCodeBlock(code, wrap = wrap, copyLabel = if (english) "Copy" else "复制代码",
            copiedLabel = if (english) "Copied" else "已复制",
            failedLabel = if (english) "Select the code to copy it manually." else "请选中代码后手动复制")
        PaneSwitch(wrap, if (english) "Wrap long lines" else "长行自动换行") { wrap = it }
    }
}

@Composable
fun PaneKbdExample(english: Boolean) {
    var platform by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(listOf("macOS", "Windows"), platform) { platform = it }
        PaneText(if (english) "Command palette" else "打开命令面板")
        val modifierKey = if (platform == 0) "Command" else "Ctrl"
        PaneKbd(listOf(modifierKey, "K"))
    }
}

@Composable
fun PaneChipExample(english: Boolean) {
    val tags = if (english) listOf("Travel", "Food", "Film", "Archived")
        else listOf("旅行", "美食", "电影", "已归档")
    var selected by remember { mutableStateOf(setOf(0)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEachIndexed { i, label ->
                PaneChip(label, i in selected, enabled = i != tags.lastIndex) { checked ->
                    selected = if (checked) selected + i else selected - i
                }
            }
        }
        val count = selected.size
        PaneText(if (english) "$count filters selected" else "已选 $count 个筛选条件")
    }
}

@Composable
fun PaneStatExample(english: Boolean) {
    var period by remember { mutableIntStateOf(0) }
    val tabs = if (english) listOf("Today", "This week") else listOf("今天", "本周")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(tabs, period) { period = it }
        PaneStat(if (english) "Median response time" else "响应时间中位数",
            if (period == 0) "126 ms" else "148 ms", Modifier.fillMaxWidth(),
            change = if (period == 0) "−12 ms" else "+8 ms", favorable = period == 0,
            detail = if (period == 0) {
                if (english) "Compared with yesterday" else "与昨天相比"
            } else {
                if (english) "Compared with last week" else "与上周相比"
            })
    }
}

@Composable
fun PaneTimelineExample(english: Boolean) {
    val events = if (english) listOf(
        PaneTimelineEntry("Published", "16:40", "Sent the final version to subscribers."),
        PaneTimelineEntry("Reviewed", "14:25", "Added captions to the cover photos."),
        PaneTimelineEntry("Draft created", "09:10")
    ) else listOf(
        PaneTimelineEntry("文章发布", "16:40", "已向订阅者发送最终版本。"),
        PaneTimelineEntry("审阅完成", "14:25", "补充了封面照片的说明。"),
        PaneTimelineEntry("创建草稿", "09:10")
    )
    var open by remember { mutableStateOf<Int?>(0) }
    PaneTimeline(events, expanded = open) { open = it }
}

@Composable
fun PaneStepsExample(english: Boolean) {
    val steps = if (english) listOf("File", "Format", "Preview") else listOf("文件", "格式", "预览")
    var step by remember { mutableIntStateOf(0) }
    val name = remember { TextFieldState("Coastal walk") }
    val formats = listOf("PDF", "HTML")
    var format by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneSteps(steps, step) { step = it }
        when (step) {
            0 -> PaneTextField(name, placeholder = if (english) "File name" else "文件名")
            1 -> PaneTabs(formats, format) { format = it }
            else -> PaneText(name.text.toString().ifBlank { "Untitled" } + "." + formats[format].lowercase())
        }
        val label = if (step < steps.lastIndex) {
            if (english) "Continue" else "继续"
        } else {
            if (english) "Edit name" else "修改文件名"
        }
        PaneButton(label) { step = (step + 1) % steps.size }
    }
}
