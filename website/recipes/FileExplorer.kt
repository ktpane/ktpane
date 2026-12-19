package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun FileExplorer() {
    val names = remember { mutableStateListOf("项目草案", "调研笔记", "发布清单", "界面规范", "迭代计划") }
    val drafts = remember { names.map { TextFieldState("《" + it + "》\n\n在这里记录想法。切换文档后再回来，草稿仍在。") } }
    var selected by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val query = remember { TextFieldState() }
    val base = LocalPaneColors.current
    val opener = remember { androidx.compose.ui.focus.FocusRequester() }
    @Composable
    fun files() {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            PaneTextField(query, Modifier.fillMaxWidth(), "按标题筛选")
            val ids = names.indices.filter { names[it].contains(query.text, ignoreCase = true) }
            if (ids.isEmpty()) PaneText("没有匹配的文件", color = base.muted)
            PaneList(ids, key = { it }, modifier = Modifier.fillMaxSize()) { id ->
                PaneListItem(names[id].ifBlank { "未命名" }, id == selected) {
                    selected = id
                    open = false
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(358.dp)) {
        val full = maxWidth >= 920.dp
        val compact = maxWidth < 680.dp
        LaunchedEffect(full) { if (full) open = false }
        PaneScaffold(Modifier.fillMaxSize(), navigation = { files() },
            rail = { PaneButton("目", Modifier.fillMaxWidth()) { open = true } },
            details = {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaneText("文稿信息", size = 17.sp)
                    PaneBadge("仅在内存中")
                    PaneText("长度  " + drafts[selected].text.length)
                    PaneText("选区  " + drafts[selected].selection.length)
                }
            }) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (compact) PaneButton("目录", Modifier.focusRequester(opener)) { open = true }
                    PaneTextField(names[selected], { names[selected] = it }, Modifier.weight(1f), "文稿标题")
                }
                PaneTextArea(drafts[selected], Modifier.fillMaxWidth().weight(1f)
                    .background(base.canvas).padding(12.dp))
                if (compact) PaneText("长度  " + drafts[selected].text.length + "    ·    仅在内存中", color = base.muted)
            }
        }
        if (!full) PaneDrawer("文件", open, { open = false }, returnFocus = if (compact) opener else null) { files() }
    }
}
