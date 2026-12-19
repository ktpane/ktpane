package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

@Composable
fun PaneCheckboxExample(english: Boolean = false) {
    var images by remember { mutableStateOf(true) }
    var comments by remember { mutableStateOf(false) }
    val count = 1 + listOf(images, comments).count { it }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneCheckbox(true, if (english) "Text (required)" else "正文（必选）", enabled = false) {}
            PaneCheckbox(images, if (english) "Images" else "图片") { images = it }
            PaneCheckbox(comments, if (english) "Comments" else "批注") { comments = it }
        }
        PaneBadge(if (english) "$count of 3 selected for export" else "导出内容已选 $count / 3 项")
    }
}

@Composable
fun PaneSwitchExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var sync by remember { mutableStateOf(false) }
    var wifi by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneSwitch(sync, t("自动同步", "Auto-sync")) { sync = it }
        PaneSwitch(wifi, t("仅限 Wi-Fi", "Wi-Fi only"), enabled = sync) { wifi = it }
        PaneBadge(when {
            !sync -> t("同步已暂停", "Sync paused")
            wifi -> t("连接 Wi-Fi 时同步", "Sync on Wi-Fi")
            else -> t("使用任意网络同步", "Sync on any network")
        })
    }
}

@Composable
fun PaneRadioGroupExample(english: Boolean = false) {
    val labels = if (english) listOf("Small", "Medium", "Large") else listOf("小号", "标准", "大号")
    var selected by remember { mutableIntStateOf(1) }
    val size = listOf(14, 18, 26)[selected]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneRadioGroup(labels, selected) { selected = it }
        PaneText(if (english) "Moonlight on the lake" else "湖面上的月光", size = size.sp)
        PaneText(if (english) "$size sp · Left / Right to resize" else "$size sp · 用左右方向键切换字号",
            color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneTabsExample(english: Boolean = false) {
    val periods = if (english) listOf("Day", "Week", "Month") else listOf("今日", "本周", "本月")
    var selected by remember { mutableIntStateOf(0) }
    val (read, goal) = listOf(18 to 30, 162 to 210, 315 to 900)[selected]
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTabs(periods, selected) { selected = it }
        PaneText(if (english) "Reading goal · $read / $goal min" else "阅读目标 · $read / $goal 分钟")
        PaneProgress(read.toFloat() / goal)
        PaneText(if (english) "Left / Right to switch tabs" else "用左右方向键切换标签页",
            color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneSelectExample(english: Boolean = false) {
    val formats = listOf("JPEG", "PNG", "WebP")
    val backgrounds = if (english) listOf("White", "Transparent") else listOf("白色背景", "透明背景")
    var format by remember { mutableIntStateOf(0) }
    var background by remember { mutableIntStateOf(1) }
    val supportsAlpha = formats[format] != "JPEG"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneSelect(formats, format, Modifier.width(120.dp)) { format = it }
            PaneSelect(backgrounds, if (supportsAlpha) background else 0,
                Modifier.width(164.dp), enabled = supportsAlpha) { background = it }
        }
        PaneBadge("Luna.${formats[format].lowercase()}")
        PaneText(if (english) "Up / Down to move, Enter to select, Esc to close"
            else "用上下方向键移动，回车确认，Esc 关闭", color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneListExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val pages = remember { (1..100).toList() }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableIntStateOf(1) }
    val reduced = paneReduceMotion()
    val row = LocalPaneMetrics.current.controlHeight + 6.dp
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            PaneBadge(t("已选第 $selected 页", "Selected page $selected"))
            val toEnd = state.canScrollForward
            val label = if (toEnd) t("跳至末页", "Last page") else t("回到首页", "First page")
            PaneButton(label, style = PaneButtonStyle.Secondary) {
                val target = if (toEnd) pages.lastIndex else 0
                scope.launch { if (reduced) state.scrollToItem(target) else state.animateScrollToItem(target) }
            }
        }
        PaneList(pages, key = { it }, state = state,
            modifier = Modifier.fillMaxWidth().height(row * 4 + 12.dp)) { page ->
            PaneListItem(t("第 $page 页", "Page $page"), page == selected, Modifier.heightIn(min = row)) { selected = page }
        }
    }
}

@Composable
fun PaneListItemExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var selected by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val names = listOf(t("个人空间", "Personal"), t("设计团队", "Design team"), t("稍后决定", "Decide later"))
        PaneBadge(t("已选", "Selected") + " · " + names[selected])
        PaneListItem(names[0], selected == 0,
            description = t("仅自己可见", "Only you can view")) { selected = 0 }
        PaneListItem(names[1], selected == 1,
            description = t("6 位成员可编辑", "6 members can edit")) { selected = 1 }
        PaneListItem(names[2], selected == 2) { selected = 2 }
    }
}
