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
fun PaneFrameExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var next by remember { mutableStateOf(false) }
    PaneFrame(if (next) "Notes.md" else "README.md", actions = {
        PaneButton(t("切换文件", "Switch")) { next = !next }
    }) {
        PaneText(if (next) t("今天的记录", "Daily notes") else t("快速开始", "Quick start"))
    }
}

@Composable
fun PaneTableExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var empty by remember { mutableStateOf(false) }
    Column {
        PaneCheckbox(empty, t("空数据", "Empty")) { empty = it }
        PaneTable(listOf(t("平台","Platform"), "WebView", "SDK"),
            if (empty) emptyList() else listOf(
                listOf("macOS", "WebKit", "Tauri"),
                listOf("Windows", "WebView2", "Tauri"),
                listOf("Linux", "WebKitGTK", "Tauri")),
            minColumnWidth = 128.dp, emptyText = t("暂无平台","No platforms"))
    }
}

@Composable
fun PaneNativeSelectExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val languages = listOf("简体中文", "English", "日本語")
    var current by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneNativeSelect(languages, current, enabled = !locked, label = t("语言","Language")) { current = it }
        PaneText(languages[current])
        PaneCheckbox(locked, t("锁定选择","Lock selection")) { locked = it }
    }
}

@Composable
fun PaneScrollHeaderExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    PaneScrollHeader(t("所有笔记","All notes"), Modifier.height(286.dp), subtitle = t("共 24 条","24 entries")) {
        repeat(24) { PaneText(t("笔记","Note") + " · " + (it + 1)) }
    }
}

@Composable
fun PaneTableOfContentsExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val names = listOf(t("起步","Start"), t("开发","Develop"), t("打包","Package"))
    var index by remember { mutableIntStateOf(0) }
    Column {
        PaneTableOfContents(names, index) { index = it }
        PaneText(listOf("ktpane doctor", "ktpane dev", "ktpane build")[index])
    }
}

@Composable
fun PaneFeedbackExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(false) }
    val draft = remember { TextFieldState("") }
    var sent by remember { mutableStateOf("") }
    Column {
        PaneButton(t("反馈","Feedback")) { open = true }
        PaneText(sent)
    }
    PaneFeedback(t("意见反馈","Feedback"), draft, open, { open = false }, limit = 36, cancelLabel = t("取消","Cancel"), sendLabel = t("提交","Send")) {
        sent = it
        open = false
    }
}

@Composable
fun PaneTapMenuExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val items = listOf(t("复制","Copy"), t("移动","Move"), t("归档","Archive"))
    var selected by remember { mutableStateOf("") }
    Column {
        PaneTapMenu(t("文件操作","File actions"), items) { selected = items[it] }
        PaneText(selected)
    }
}

@Composable
fun PaneShareSheetExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(false) }
    val targets = listOf(t("复制链接","Copy link"), t("导出文件","Export"))
    var result by remember { mutableStateOf(t("分享","Share")) }
    PaneButton(result) { open = true }
    PaneShareSheet(t("分享","Share"), "README.md", targets, open, { open = false }) {
        result = targets[it]
        open = false
    }
}

@Composable
fun PaneCommandDockExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val query = remember { TextFieldState("") }
    val hits = listOf(t("新建文件","New file"), t("新建窗口","New window"), t("打开文件","Open file")).filter { it.contains(query.text, true) }
    var last by remember { mutableStateOf(t("搜索","Search")) }
    PaneCommandDock(last, query, hits) { last = hits[it] }
}

@Composable
fun PaneCanvasExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var grid by remember { mutableStateOf(false) }
    PaneCanvas(Modifier.fillMaxWidth().height(212.dp), grid = grid) {
        PaneButton(if (grid) t("点阵","Dots") else t("网格","Grid"), Modifier.align(Alignment.Center)) { grid = !grid }
    }
}

@Composable
fun PaneWorkbenchExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var grid by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    PaneWorkbench(t("属性","Inspector"), Modifier.fillMaxWidth().height(312.dp),
        toolbar = { PaneButton(t("添加","Add")) { count++ } },
        inspector = { PaneCheckbox(grid, t("网格","Grid")) { grid = it } },
        footer = { PaneText(t("对象数","Objects") + " · " + count) }
    ) {
        PaneCanvas(Modifier.fillMaxSize(), grid = grid) {
            PaneText("× $count", Modifier.align(Alignment.Center))
        }
    }
}

@Composable
fun PaneFlowExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var zoom by remember { mutableFloatStateOf(1f) }
    val start = t("开始","Start")
    val end = t("发布","Publish")
    Column {
        PaneSlider(zoom, range = .75f..1.5f, label = t("缩放","Zoom")) { zoom = it }
        var nodes by remember { mutableStateOf(listOf(
            PaneNode("a", start, 65f, 50f),
            PaneNode("b", end, 200f, 100f)
        )) }
        PaneFlow(nodes, listOf("a" to "b"), { changed ->
            nodes = nodes.map { if (it.id == changed.id) changed else it }
        }, Modifier.fillMaxWidth().height(212.dp), zoom = zoom)
    }
}

@Composable
fun PaneLaneBoardExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val lanes = listOf(t("待办","To do"), t("进行中","Doing"), t("完成","Done"))
    var cards by remember { mutableStateOf(listOf(
        listOf(PaneLaneCard("1", t("设计","Design")), PaneLaneCard("2", t("测试","Tests"))), listOf(PaneLaneCard("3", t("文档","Docs"))), emptyList()
    )) }
    PaneLaneBoard(lanes, cards) { id, col, row ->
        val task = cards.flatten().first { it.id == id }
        val updated = cards.map { list -> list.filterNot { it.id == id }.toMutableList() }
        updated[col].add(row, task)
        cards = updated
    }
}

@Composable
fun PaneNotFoundExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var show by remember { mutableStateOf(true) }
    if (show) PaneNotFound(t("文档已移动","Document moved"), t("返回列表","Back")) { show = false }
    else PaneButton(t("打开文档","Open document")) { show = true }
}
