package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneContextMenuExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var pinned by remember { mutableStateOf(false) }
    var copies by remember { mutableIntStateOf(0) }
    val options = listOf(if (pinned) t("取消置顶", "Unpin") else t("置顶", "Pin"),
        t("创建副本", "Duplicate"), t("移除副本", "Remove duplicate"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneContextMenu(options, onSelect = { i ->
            when (i) {
                0 -> pinned = !pinned
                1 -> copies++
                2 -> copies--
            }
        }, disabled = if (copies == 0) setOf(2) else emptySet()) {
            PaneCard(Modifier.fillMaxWidth()) {
                PaneText(if (pinned) t("已置顶 · 周报.md", "Pinned · Report.md") else t("周报.md", "Report.md"))
                PaneText(t("右键或按 Shift+F10", "Right-click or press Shift+F10"))
            }
        }
        PaneText(t("副本数量 · ", "Duplicates · ") + copies)
    }
}

@Composable
fun PaneMenubarExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var count by remember { mutableIntStateOf(1) }
    var bold by remember { mutableStateOf(false) }
    var pinned by remember { mutableStateOf(false) }
    val menus = listOf(
        t("文件", "File") to listOf(t("新建笔记", "New note"), t("重置数量", "Reset count")),
        t("编辑", "Edit") to listOf(t("切换粗体", "Toggle bold"), t("切换置顶", "Toggle pin"))
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneMenubar(menus) { menu, command ->
            if (menu == 0) count = if (command == 0) count + 1 else 1
            else if (command == 0) bold = !bold else pinned = !pinned
        }
        PaneSeparator()
        PaneText(t("笔记数量 · ", "Notes · ") + count)
        PaneText((if (pinned) t("已置顶 · ", "Pinned · ") else "") + t("会议记录", "Meeting notes"),
            weight = if (bold) androidx.compose.ui.text.font.FontWeight.Bold
                else androidx.compose.ui.text.font.FontWeight.Normal)
    }
}

@Composable
fun PaneHoverCardExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var person by remember { mutableIntStateOf(0) }
    val names = listOf(t("阿宁", "Ning"), t("安然", "An"))
    val teams = listOf(t("文档团队", "Documentation"), t("设计团队", "Design"))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(listOf(t("作者", "Author"), t("审阅者", "Reviewer")), person) { person = it }
        PaneHoverCard(names[person]) {
            PaneText(names[person])
            PaneText(teams[person])
            PaneBadge(if (person == 0) t("在线", "Online") else t("离开", "Away"))
        }
    }
}

@Composable
fun PaneCollapsibleExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(false) }
    var comments by remember { mutableStateOf(true) }
    var history by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(t("导出文档", "Export document"))
        PaneCollapsible(t("高级选项", "Advanced options"), open, { open = it }) {
            PaneCheckbox(comments, t("包含批注", "Include comments")) { comments = it }
            PaneCheckbox(history, t("附带修订记录", "Include revision history")) { history = it }
        }
        PaneText(t("已选附加项 · ", "Extra items · ") + listOf(comments, history).count { it })
    }
}

@Composable
fun PaneScrollAreaExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val scroll = rememberScrollState()
    var compact by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(compact, t("缩小高度", "Shorter view")) { compact = it }
        PaneScrollArea(height = if (compact) 118.dp else 204.dp, state = scroll) {
            repeat(28) { i ->
                PaneText(t("活动记录 ", "Activity ") + (i + 1) + t(" · 文档已更新", " · Updated document"))
            }
        }
        PaneText(t("滚动位置 · ", "Scroll position · ") + scroll.value + " px")
    }
}

@Composable
fun PaneSidebarExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val items = listOf(t("收件箱", "Inbox"), t("草稿", "Drafts"), t("归档", "Archive"))
    var current by remember { mutableIntStateOf(0) }
    var unread by remember { mutableIntStateOf(6) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSidebar(items, current, Modifier.width(170.dp), title = t("邮箱", "Mailbox"),
            badges = if (unread > 0) mapOf(0 to unread.toString()) else emptyMap()) { current = it }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneText(items[current])
            if (current == 0) PaneButton(if (unread > 0) t("标为已读", "Mark as read") else t("接收新邮件", "Get mail")) {
                unread = if (unread > 0) 0 else 3
            } else PaneText(t("没有新邮件", "No new mail"))
        }
    }
}

@Composable
fun PaneNavRailExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val items = listOf(t("文稿", "Drafts"), t("任务", "Tasks"), t("成员", "Team"))
    var index by remember { mutableIntStateOf(0) }
    var labels by remember { mutableStateOf(true) }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        PaneNavRail(items, index, showLabels = labels,
            icons = listOf(PaneIcons.Document, PaneIcons.Check, PaneIcons.People)) { index = it }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneSwitch(labels, t("显示名称", "Show labels")) { labels = it }
            PaneText(t("当前模块 · ", "Current view · ") + items[index])
        }
    }
}

@Composable
fun PaneInspectorExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val names = listOf(t("封面", "Cover"), t("正文", "Body"))
    var current by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(true) }
    var locked by remember { mutableStateOf(setOf(0)) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(names, current) { current = it }
        if (open) PaneInspector(names[current] + t("属性", " properties"),
            onClose = { open = false }, closeLabel = t("关闭", "Close")) {
            PaneSwitch(current in locked, t("锁定图层", "Lock layer")) {
                locked = if (it) locked + current else locked - current
            }
        } else PaneButton(t("显示属性", "Show properties")) { open = true }
    }
}

@Composable
fun PaneDocumentTabsExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val initial = listOf(PaneDocument("a", t("周报", "Report")), PaneDocument("b", t("草稿", "Draft"), true),
        PaneDocument("c", t("计划", "Plan")))
    var documents by remember(english) { mutableStateOf(initial) }
    var selected by remember { mutableStateOf("a") }
    var pending by remember { mutableStateOf<PaneDocument?>(null) }
    fun close(id: String) {
        val index = documents.indexOfFirst { it.id == id }
        documents = documents.filterNot { it.id == id }
        if (selected == id) selected = documents.getOrNull(index.coerceAtMost(documents.lastIndex))?.id ?: ""
        pending = null
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneDocumentTabs(documents, selected, { selected = it }, english = english) { id ->
            val doc = documents.first { it.id == id }
            if (doc.dirty) pending = doc else close(id)
        }
        val current = documents.find { it.id == selected }
        if (current != null) {
            PaneText(current.title + if (current.dirty) t(" · 未保存", " · Unsaved") else t(" · 已保存", " · Saved"))
            PaneButton(if (current.dirty) t("模拟保存", "Save sample") else t("修改文稿", "Edit sample")) {
                documents = documents.map { if (it.id == selected) it.copy(dirty = !it.dirty) else it }
            }
        } else PaneButton(t("重新打开文稿", "Reopen documents")) {
            documents = initial
            selected = "a"
        }
    }
    pending?.let { doc ->
        PaneDialog(t("放弃未保存的改动？", "Discard unsaved changes?"), { pending = null }, actions = {
            PaneButton(t("保留", "Keep")) { pending = null }
            PaneButton(t("放弃", "Discard"), style = PaneButtonStyle.Danger) { close(doc.id) }
        }) { PaneText(doc.title) }
    }
}
