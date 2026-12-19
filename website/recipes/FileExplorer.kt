package dev.ktpane.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun FileExplorer() {
    val names = remember {
        listOf("项目草案", "调研笔记", "发布清单", "界面规范", "迭代计划").map { TextFieldState(it) }
    }
    val originals = remember { listOf(
        "让旅行笔记在离线时也能使用。\n\n第一阶段\n\n整理行程、地点和照片，按日期归档。\n\n待讨论\n\n是否需要按城市筛选？",
        "车站访谈\n\n受访者常常在信号较弱的站台查看行程，希望第一屏就能读到地址和检票时间。",
        "发布前检查\n\n01  检查离线字体\n02  切换深色模式\n03  核对键盘导航",
        "字体与间距\n\n标题 22 sp，正文 14 sp。表单项间隔 12 dp，分组间隔 24 dp。",
        "第一周  访谈和需求梳理\n第二周  文件列表和离线编辑\n第三周  体验测试"
    ) }
    val drafts = remember { originals.map { TextFieldState(it, TextRange(0)) } }
    var selected by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val query = remember { TextFieldState() }
    val colors = LocalPaneColors.current
    val opener = remember { FocusRequester() }
    val duration = if (paneReduceMotion()) 0 else 190
    val current = drafts[selected]
    val body = current.text.toString()
    val ids = names.indices.filter { names[it].text.contains(query.text, ignoreCase = true) }

    @Composable
    fun files() {
        Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText("我的文稿", Modifier.weight(1f), weight = FontWeight.SemiBold)
                PaneText("${ids.size} / ${names.size}", color = colors.muted, size = 12.sp)
            }
            PaneTextField(query, Modifier.fillMaxWidth(), "按标题筛选")
            if (ids.isEmpty()) {
                PaneText("没有匹配的文件", color = colors.muted)
                PaneButton("清空筛选", enabled = query.composition == null) {
                    query.edit { replace(0, length, "") }
                }
            }
            PaneList(ids, key = { it }, modifier = Modifier.weight(1f)) { id ->
                val text = drafts[id].text.toString()
                PaneListItem(names[id].text.toString().ifBlank { "未命名" }, id == selected,
                    description = text.lineSequence().firstOrNull { it.isNotBlank() } ?: "空白文稿") {
                    selected = id
                    open = false
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val full = maxWidth >= 920.dp
        val compact = maxWidth < 680.dp
        val height = if (constraints.hasBoundedHeight) maxHeight else 464.dp
        LaunchedEffect(full) { if (full) open = false }
        PaneScaffold(Modifier.fillMaxWidth().height(height).background(colors.canvas),
            onResizeFinished = { restorePaneCaret() }, navigation = { files() },
            rail = { PaneButton("目", Modifier.fillMaxWidth().padding(top = 8.dp).focusRequester(opener)) { open = true } },
            details = {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PaneText("文稿信息", weight = FontWeight.SemiBold)
                    PaneBadge("仅在内存中")
                    PaneSeparator()
                    for ((key, value) in listOf("长度" to body.length, "段落" to body.lines().count { it.isNotBlank() },
                        "选区" to current.selection.length)) {
                        Row(Modifier.fillMaxWidth()) {
                            PaneText(key, Modifier.weight(1f), colors.muted)
                            PaneText(value.toString(), weight = FontWeight.SemiBold)
                        }
                    }
                    PaneSeparator()
                    PaneText("正文预览", color = colors.muted, size = 12.sp)
                    PaneText(body.ifBlank { "暂无内容" }, maxLines = 5)
                }
            }) {
            val reveal = remember(selected) { Animatable(if (duration == 0) 1f else 0f) }
            LaunchedEffect(selected, duration) { reveal.animateTo(1f, tween(duration)) }
            Column(Modifier.fillMaxSize().background(colors.surface).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (compact) PaneButton("目录", Modifier.focusRequester(opener)) { open = true }
                    PaneTextField(names[selected], Modifier.weight(1f), "文稿标题")
                }
                PaneSeparator()
                key(selected) {
                    PaneTextArea(current, Modifier.fillMaxWidth().weight(1f).graphicsLayer {
                        alpha = reveal.value
                        translationY = 8.dp.toPx() * (1f - reveal.value)
                    }.padding(horizontal = 5.dp), textStyle = LocalTextStyle.current.copy(lineHeight = 24.sp))
                }
                PaneSeparator()
                PaneText("长度  ${body.length}    ·    仅在内存中", color = colors.muted, size = 12.sp)
            }
        }
        if (!full) PaneDrawer("文件", open, { open = false }, returnFocus = opener) { files() }
    }
}
