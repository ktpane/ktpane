package dev.ktpane.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlin.math.roundToInt

@Composable
fun PaneFrameExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var next by remember { mutableStateOf(false) }
    PaneFrame(if (next) "Notes.md" else "README.md", actions = {
        PaneButton(t("切换文件", "Switch")) { next = !next }
    }) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneText(if (next) t("今天的记录", "Daily notes") else t("快速开始", "Quick start"),
                weight = FontWeight.SemiBold, size = 18.sp)
            PaneText(
                if (next) t("已建立第一个项目，下一步试试切换主题。", "Created a project. Next up, try switching themes.")
                else t("在终端创建项目，然后打开项目目录。", "Create a project in your terminal and open its folder."),
                color = LocalPaneColors.current.muted,
            )
            PaneBadge(if (next) t("已保存", "Saved") else "ktpane new notes")
        }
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
            minColumnWidth = 90.dp, emptyText = t("暂无平台","No platforms"))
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
    PaneScrollHeader(t("所有笔记","All notes"), Modifier.height(306.dp), subtitle = t("共 24 条","24 entries")) {
        repeat(24) { index ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText(t("笔记","Note") + " · " + (index + 1), Modifier.weight(1f))
                PaneText("06 / " + (24 - index).toString().padStart(2, '0'),
                    color = LocalPaneColors.current.muted, size = 12.sp)
            }
        }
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
    PaneCommandDock(last, query, hits, emptyText = t("没有匹配的命令", "No matching commands")) { last = hits[it] }
}

@Composable
fun PaneCanvasExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var grid by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(LocalPaneMetrics.current.radius + 4.dp)
    PaneCanvas(Modifier.fillMaxWidth().height(212.dp).clip(shape)
        .border(1.dp, LocalPaneColors.current.line, shape), grid = grid) {
        PaneButton(if (grid) t("点阵", "Dots") else t("网格", "Grid"),
            Modifier.align(Alignment.Center).widthIn(min = 72.dp), style = PaneButtonStyle.Secondary) {
            grid = !grid
        }
    }
}

@Composable
fun PaneWorkbenchExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var grid by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(1) }
    var palette by remember { mutableIntStateOf(0) }
    var title by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(.84f) }
    val colors = LocalPaneColors.current
    val duration = if (paneReduceMotion()) 0 else 180
    val ink by animateColorAsState(if (palette == 0) Color(0xff145c56) else Color(0xff394f91), tween(duration))
    val size by animateFloatAsState(zoom, tween(duration))
    PaneWorkbench(t("属性", "Inspector"), Modifier.fillMaxWidth().height(386.dp),
        toolbar = {
            PaneButton(t("添加", "Add"), enabled = count < 6) { count++ }
            PaneButton(t("撤销", "Undo"), enabled = count > 1, style = PaneButtonStyle.Quiet) { count-- }
            PaneSeparator(vertical = true)
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Quiet) {
                count = 1
                grid = false
                title = true
                zoom = .84f
                palette = 0
            }
        },
        inspector = {
            PaneText(t("海报配色", "Poster palette"), color = colors.muted, size = 12.sp)
            PaneTabs(listOf(t("海松", "Pine"), t("靛蓝", "Indigo")), palette) { palette = it }
            PaneText(t("预览比例", "Preview size") + " · " + (zoom * 100).roundToInt() + "%", size = 12.sp)
            PaneSlider(zoom, range = .6f..1f, label = t("预览比例", "Preview size")) { zoom = it }
            PaneCheckbox(title, t("显示标题", "Show title")) { title = it }
            PaneCheckbox(grid, t("网格", "Grid")) { grid = it }
        },
        footer = {
            Row(Modifier.fillMaxWidth().height(34.dp), verticalAlignment = Alignment.CenterVertically) {
                PaneText(t("对象数", "Objects") + " · " + count, Modifier.weight(1f), size = 12.sp)
                PaneText("900 × 600", color = colors.muted, size = 12.sp)
            }
        }
    ) {
        PaneCanvas(Modifier.fillMaxSize(), grid = grid, glow = false) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                val width = minOf(maxWidth, maxHeight * 1.5f) * size
                Box(Modifier.width(width).height(width / 1.5f).clipToBounds().background(ink)) {
                    Canvas(Modifier.matchParentSize()) {
                        val w = this.size.width
                        val h = this.size.height
                        drawCircle(Color(0xffffce86), .115f * w, Offset(.76f * w, .32f * h))
                        repeat(count) { i ->
                            drawCircle(Color.White.copy(alpha = .12f + i * .018f),
                                (.52f - i * .036f) * w, Offset((.26f + .135f * i) * w, h * 1.36f))
                        }
                    }
                    if (title) Column(Modifier.padding(width * .075f)) {
                        PaneText("FIELD NOTES", color = Color.White, size = (width.value * .04f).sp)
                        PaneText("Vol. 06", color = Color.White, size = (width.value * .09f).sp,
                            weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun PaneFlowExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var zoom by remember { mutableFloatStateOf(1f) }
    var moved by remember { mutableStateOf(emptyMap<String, Offset>()) }
    var revision by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneText(t("缩放", "Zoom"), size = 13.sp)
            PaneSlider(zoom, Modifier.weight(1f), range = .75f..1.5f, label = t("缩放", "Zoom")) { zoom = it }
            PaneButton(t("还原布局", "Restore"), style = PaneButtonStyle.Secondary) {
                zoom = 1f
                moved = emptyMap()
                revision++
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = maxWidth.value
            val compact = w < 370f
            val base = listOf(
                PaneNode("a", t("开始", "Start"), 60f, if (compact) 50f else 119f),
                PaneNode("b", t("校对", "Review"), if (compact) w - 60f else w / 2, 50f),
                PaneNode("c", t("构建", "Build"), if (compact) 60f else w / 2, 188f),
                PaneNode("d", t("发布", "Publish"), w - 60f, if (compact) 188f else 119f)
            )
            val nodes = base.map { p ->
                val delta = moved[p.id] ?: Offset.Zero
                p.copy(x = p.x + delta.x, y = p.y + delta.y)
            }
            key(revision) {
                PaneFlow(nodes, listOf("a" to "b", "a" to "c", "b" to "d", "c" to "d"), { changed ->
                    val p = base.first { it.id == changed.id }
                    moved = moved + (p.id to Offset(changed.x - p.x, changed.y - p.y))
                }, Modifier.fillMaxWidth().height(278.dp), zoom = zoom)
            }
        }
    }
}

@Composable
fun PaneLaneBoardExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val lanes = listOf(t("待办", "To do"), t("进行中", "Doing"), t("完成", "Done"))
    val initial = listOf(
        listOf(PaneLaneCard("1", t("设计", "Design"), t("UI-18 · 原型", "UI-18 · Draft")),
            PaneLaneCard("2", t("测试", "Tests"), t("QA-07 · 回归", "QA-07 · Web"))),
        listOf(PaneLaneCard("3", t("文档", "Docs"), t("DOC-12 · 指南", "DOC-12 · Guide"))),
        emptyList()
    )
    var cards by remember(english) { mutableStateOf(initial) }
    var previous by remember(english) { mutableStateOf<List<List<PaneLaneCard>>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText(t("发布清单", "Release checklist"), Modifier.weight(1f), weight = FontWeight.SemiBold)
            PaneButton(t("撤销", "Undo"), enabled = previous != null, style = PaneButtonStyle.Quiet) {
                previous?.let { cards = it }
                previous = null
            }
            PaneButton(t("重置", "Reset"), enabled = cards != initial, style = PaneButtonStyle.Secondary) {
                previous = cards
                cards = initial
            }
        }
        PaneLaneBoard(lanes, cards, Modifier.height(240.dp)) { id, col, row ->
            val task = cards.flatten().first { it.id == id }
            val updated = cards.map { list -> list.filterNot { it.id == id }.toMutableList() }
            updated[col].add(row, task)
            previous = cards
            cards = updated
        }
    }
}

@Composable
fun PaneNotFoundExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var show by remember { mutableStateOf(true) }
    if (show) PaneNotFound(t("文档已移动","Document moved"), t("返回列表","Back")) { show = false }
    else PaneButton(t("打开文档","Open document")) { show = true }
}
