package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PanePageHeaderExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var narrow by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(3) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneSwitch(narrow, t("窄面板", "Narrow panel")) { narrow = it }
        PanePageHeader(t("项目文稿", "Documents"), t("共 $count 份草稿", "$count drafts"),
            modifier = if (narrow) Modifier.width(246.dp) else Modifier.fillMaxWidth()) {
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Secondary, enabled = count != 3) { count = 3 }
            PaneButton(t("新建文稿", "New draft")) { count++ }
        }
    }
}

@Composable
fun PaneStatusBarExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var step by remember { mutableIntStateOf(1) }
    var narrow by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(if (step == 5) t("重新开始", "Restart") else t("处理下一份", "Process next")) {
                step = if (step == 5) 0 else step + 1
            }
            PaneSwitch(narrow, t("窄面板", "Narrow panel")) { narrow = it }
        }
        PaneStatusBar(leading = {
            PaneText(if (step == 5) t("所有文稿已同步", "All drafts synced") else t("正在同步文稿", "Syncing drafts"))
        }, modifier = if (narrow) Modifier.width(204.dp) else Modifier.fillMaxWidth(), progress = step / 5f) {
            PaneText(t("已同步 $step / 5", "Synced $step / 5"))
            PaneBadge((step * 20).toString() + "%")
        }
    }
}

@Composable
fun PaneIconExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var rtl by remember { mutableStateOf(false) }
    var scale by remember { mutableIntStateOf(1) }
    val icons = listOf(PaneIcons.Back, PaneIcons.Search, PaneIcons.Add, PaneIcons.Edit,
        PaneIcons.Check, PaneIcons.Refresh, PaneIcons.Close, PaneIcons.Forward,
        PaneIcons.ArrowUpRight, PaneIcons.ArrowDownRight, PaneIcons.Up, PaneIcons.Down,
        PaneIcons.Document, PaneIcons.Sparkles, PaneIcons.Alert,
        PaneIcons.Inbox, PaneIcons.Star, PaneIcons.PanelLeft, PaneIcons.Filter, PaneIcons.People)
    val labels = if (english) listOf("Back", "Search", "Add", "Edit", "Done", "Refresh", "Close", "Forward",
            "Increase", "Decrease", "Up", "Down", "File", "Ideas", "Alert", "Inbox", "Star", "Panel", "Filter", "People")
        else listOf("返回", "搜索", "添加", "编辑", "完成", "刷新", "关闭", "前进",
            "上升", "下降", "向上", "向下", "文档", "灵感", "警告", "收件箱", "收藏", "侧栏", "筛选", "成员")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneTabs(listOf("16 dp", "22 dp", "30 dp"), scale) { scale = it }
            PaneSwitch(rtl, "RTL") { rtl = it }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            icons.forEachIndexed { i, icon ->
                Column(Modifier.width(60.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                        PaneDirection(rtl) {
                            PaneIcon(icon, size = listOf(16.dp, 22.dp, 30.dp)[scale], tint = LocalPaneColors.current.accent)
                        }
                    }
                    PaneText(labels[i], size = 12.sp)
                }
            }
        }
        PaneText(t("返回与前进会跟随阅读方向。", "Back and Forward follow the reading direction."),
            color = LocalPaneColors.current.muted)
    }
}

@Composable
fun PaneIconButtonExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var enabled by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var completed by remember { mutableIntStateOf(0) }
    LaunchedEffect(busy) {
        if (busy) {
            kotlinx.coroutines.delay(1400)
            completed++
            busy = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSwitch(enabled, t("启用按钮", "Enable button")) { enabled = it }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneIconButton(PaneIcons.Refresh, t("刷新收件箱", "Refresh inbox"), enabled = enabled,
                busy = busy, busyLabel = t("正在刷新", "Refreshing")) { busy = true }
            PaneText(if (busy) t("正在刷新…", "Refreshing…") else t("已刷新 $completed 次", "Refreshes · $completed"))
        }
    }
}
