package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*

@Composable
fun CommandCenter() {
    val names = listOf("项目计划", "产品说明", "回访记录")
    val editors = remember { names.map { TextFieldState(it + "\n\n编辑这份文档…") } }
    val history = remember { mutableStateListOf<Int>() }
    var current by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth().onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown && (it.isMetaPressed || it.isCtrlPressed) &&
            it.key == Key.K && editors[current].composition == null) {
            open = true
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneCommand("打开文档", names, open = open, onOpenChange = { open = it }) {
                if (current != it) history.add(current)
                current = it
            }
            PaneButton("返回上一份", enabled = history.isNotEmpty(), style = PaneButtonStyle.Secondary) {
                current = history.removeAt(history.lastIndex)
            }
        }
        PaneBadge(names[current])
        PaneTextArea(editors[current], Modifier.fillMaxWidth().height(180.dp).focusRequester(focus)
            .background(LocalPaneColors.current.canvas).padding(12.dp))
        var previous by remember { mutableStateOf(false) }
        LaunchedEffect(open, current) {
            if (previous && !open) { withFrameNanos { }; focus.requestFocus() }
            previous = open
        }
    }
}
