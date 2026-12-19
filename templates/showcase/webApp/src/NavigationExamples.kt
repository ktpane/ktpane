package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneAccordionExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(setOf(0)) }
    var multiple by remember { mutableStateOf(false) }
    var notify by remember { mutableStateOf(true) }
    var backup by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(multiple, t("允许多项展开", "Allow multiple sections")) {
            multiple = it
            if (!it) open = open.take(1).toSet()
        }
        PaneAccordion(listOf(t("通知", "Notifications"), t("备份", "Backups")), open,
            onExpandedChange = { open = it }, multiple = multiple) { i ->
            if (i == 0) PaneCheckbox(notify, t("有人提到我时提醒", "Notify me about mentions")) { notify = it }
            else PaneCheckbox(backup, t("每天备份工作区", "Back up workspace daily")) { backup = it }
        }
    }
}

@Composable
fun PaneBreadcrumbExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val folders = listOf(t("工作区", "Workspace"), t("文稿", "Drafts"),
        t("周报", "Weekly reports"), t("六月", "June"))
    var depth by remember { mutableIntStateOf(folders.size) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneBreadcrumb(folders.take(depth)) { depth = it + 1 }
        PaneText(t("当前文件夹 · ", "Current folder · ") + folders[depth - 1])
        PaneButton(t("重置路径", "Reset path"), enabled = depth != folders.size,
            style = PaneButtonStyle.Secondary) { depth = folders.size }
    }
}

@Composable
fun PanePaginationExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var page by remember { mutableIntStateOf(1) }
    var enabled by remember { mutableStateOf(true) }
    val orders = (101..117).toList()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSwitch(enabled, t("允许翻页", "Allow paging")) { enabled = it }
        val rows = orders.drop((page - 1) * 4).take(4)
        PaneText(t("当前订单 · ", "Orders · ") + rows.joinToString { "#$it" })
        PanePagination(page, (orders.size + 3) / 4, enabled = enabled, english = english) { page = it }
    }
}

@Composable
fun PaneTreeExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val files = listOf(
        PaneTreeNode("app", "webApp", listOf(
            PaneTreeNode("src", "src", listOf(PaneTreeNode("main", "Main.kt"), PaneTreeNode("appKt", "App.kt"))),
            PaneTreeNode("module", "module.yaml"))),
        PaneTreeNode("project", "project.yaml"))
    var open by remember { mutableStateOf(setOf("app", "src")) }
    var selected by remember { mutableStateOf("main") }
    val paths = mapOf("app" to "webApp", "src" to "webApp/src", "main" to "webApp/src/Main.kt",
        "appKt" to "webApp/src/App.kt", "module" to "webApp/module.yaml", "project" to "project.yaml")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTree(files, selected, open, onExpandedChange = { open = it }) { selected = it }
        PaneSeparator()
        PaneText(t("已选 · ", "Selected · ") + paths[selected])
    }
}

@Composable
fun PaneToolbarExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var unlocked by remember { mutableStateOf(false) }
    var tool by remember { mutableIntStateOf(0) }
    val actions = listOf(t("选择", "Select"), t("画笔", "Brush"),
        t("橡皮", "Eraser"), t("平移", "Pan"))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneToolbar(actions, disabled = if (unlocked) emptySet() else setOf(1, 2),
            selected = setOf(tool)) { tool = it }
        PaneText(t("当前工具 · ", "Current tool · ") + actions[tool])
        PaneSwitch(unlocked, t("允许绘制", "Allow drawing")) {
            unlocked = it
            if (!it && tool in 1..2) tool = 0
        }
    }
}

@Composable
fun PaneSeparatorExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var show by remember { mutableStateOf(true) }
    var pinned by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneSwitch(show, t("显示章节名", "Show heading")) { show = it }
        PaneSeparator(label = if (show) t("快捷操作", "Quick actions") else "")
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaneButton(if (pinned) t("取消置顶", "Unpin") else t("置顶", "Pin"),
                style = PaneButtonStyle.Quiet) { pinned = !pinned }
            PaneSeparator(vertical = true)
            PaneText(if (pinned) t("已置顶", "Pinned") else t("普通笔记", "Regular note"),
                Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
fun PaneAlertExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var failed by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSwitch(failed, t("模拟同步失败", "Simulate sync failure")) { failed = it; visible = true }
        if (visible) {
            PaneAlert(if (failed) t("同步失败", "Sync failed") else t("已同步", "Up to date"),
                if (failed) t("草稿仍保存在本机。", "The draft is safe on this device.")
                else t("所有修改均已保存。", "All changes have been saved."), danger = failed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (failed) PaneButton(t("重试", "Retry")) { failed = false }
                    PaneButton(t("隐藏", "Hide"), style = PaneButtonStyle.Quiet) { visible = false }
                }
            }
        } else PaneButton(t("显示提醒", "Show notice")) { visible = true }
    }
}

@Composable
fun PaneSkeletonExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var count by remember { mutableIntStateOf(0) }
    var motion by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(listOf(t("三行", "3 lines"), t("五行", "5 lines")), count) { count = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneSwitch(motion, t("动画", "Motion")) { motion = it }
            PaneCheckbox(loaded, t("加载完成", "Loaded")) { loaded = it }
        }
        if (loaded) {
            PaneText(t("六月工作摘要", "June summary"))
            PaneText(t("合并了 12 份文档，新增 3 个项目。", "Merged 12 documents and added 3 projects."))
        } else PaneSkeleton(lines = if (count == 0) 3 else 5, animated = motion,
            label = t("正在加载工作摘要", "Loading summary"))
    }
}

@Composable
fun PaneEmptyExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var mode by remember { mutableIntStateOf(0) }
    var resolved by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneTabs(listOf(t("无匹配", "No matches"), t("空项目", "Empty project")), mode) {
            mode = it
            resolved = false
        }
        if (resolved) {
            PaneText(if (mode == 0) t("周五项目例会", "Friday project meeting") else t("新建笔记", "New note"))
            PaneButton(t("重新体验", "Reset"), style = PaneButtonStyle.Secondary) { resolved = false }
        } else if (mode == 0) {
            PaneEmpty(t("没有匹配的笔记", "No matching notes"),
                t("试试移除日期限制。", "Try removing the date filter.")) {
                PaneButton(t("清除筛选", "Clear filter")) { resolved = true }
            }
        } else PaneEmpty(t("项目里还没有笔记", "No notes in this project")) {
            PaneButton(t("创建笔记", "Create note")) { resolved = true }
        }
    }
}

@Composable
fun PaneSpinnerExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var motion by remember { mutableStateOf(true) }
    var running by remember { mutableStateOf(true) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneSwitch(motion, t("动画", "Motion")) { motion = it }
        if (running) PaneSpinner(t("正在整理附件…", "Organizing files…"), animated = motion)
        else PaneText(t("附件已整理完成", "Files organized"))
        PaneButton(if (running) t("模拟完成", "Finish task") else t("再次整理", "Start again")) {
            running = !running
        }
    }
}
