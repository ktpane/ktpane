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
fun EditorPreview() {
    val text = remember { TextFieldState("桌面笔记\n\n输入中文，拖动分隔条，对照右侧的文字。") }
    var split by remember { mutableFloatStateOf(.48f) }
    var page by remember { mutableIntStateOf(0) }
    val colors = LocalPaneColors.current
    @Composable
    fun editor() {
        PaneTextArea(text, Modifier.fillMaxSize().background(colors.canvas).padding(14.dp))
    }
    @Composable
    fun preview() {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
            PaneText(text.text.toString().substringBefore('\n'), size = 21.sp)
            PaneText(text.text.toString().substringAfter('\n', ""))
        }
    }
    Column(Modifier.fillMaxWidth().height(318.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AdaptivePane(Modifier.fillMaxWidth().weight(1f)) { size ->
            if (size == PaneSize.Compact) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PaneTabs(listOf("编辑", "预览"), page) { page = it }
                    if (page == 0) editor() else preview()
                }
            } else {
                SplitPane(split, { split = it }, Modifier.fillMaxSize(),
                    onDragFinished = { restorePaneCaret() }, start = { editor() }, end = { preview() })
            }
        }
        PaneText("长度  " + text.text.length + "    ·    选区  " + text.selection.min + " – " + text.selection.max,
            color = colors.muted)
    }
}
