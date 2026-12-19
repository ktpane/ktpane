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
fun Preferences() {
    data class Options(val notify: Boolean = true, val sound: Boolean = false, val format: Int = 0)
    var saved by remember { mutableStateOf(Options()) }
    var draft by remember { mutableStateOf(saved) }
    var before by remember { mutableStateOf<Options?>(null) }
    val formats = listOf("Markdown", "纯文本", "网页")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneCard(Modifier.fillMaxWidth()) {
            PaneText("通知与导出", size = LocalPaneMetrics.current.title)
            PaneSwitch(draft.notify, "桌面通知") { draft = draft.copy(notify = it) }
            PaneCheckbox(draft.sound, "提示音", enabled = draft.notify) { draft = draft.copy(sound = it) }
            PaneSelect(formats, draft.format, Modifier.fillMaxWidth()) { draft = draft.copy(format = it) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("应用", enabled = draft != saved) { before = saved; saved = draft }
            PaneButton("恢复默认", style = PaneButtonStyle.Secondary) { draft = Options() }
            PaneButton("撤销应用", style = PaneButtonStyle.Quiet, enabled = before != null) {
                before?.let { saved = it; draft = it }
                before = null
            }
        }
        PaneText("当前会话 · " + formats[saved.format] + (if (saved.notify) " · 已启用通知" else " · 已关闭通知"))
    }
}
