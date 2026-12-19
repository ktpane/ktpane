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
fun UnsavedChanges() {
    val text = remember { TextFieldState("未保存的草稿") }
    var saved by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var fail by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneTextField(text, Modifier.fillMaxWidth(), "草稿")
        PaneSwitch(fail, "模拟保存失败") { fail = it }
        PaneButton("请求关闭") {
            if (text.text.toString() != saved) asking = true else status = "可以关闭"
        }
        PaneText(status.ifEmpty { "这里只模拟关闭流程，文档留在内存中。" })
        if (asking) PaneDialog("保存修改？", { asking = false }, actions = {
            PaneButton("放弃", style = PaneButtonStyle.Danger) {
                text.edit { replace(0, length, saved) }
                status = "已放弃更改"
                asking = false
            }
            PaneButton("保存") {
                if (fail) status = "保存失败，草稿仍保留。关闭模拟失败后重试。"
                else { saved = text.text.toString(); status = "已保存，可以关闭" }
                asking = false
            }
        }) {
            PaneText("文稿有未保存的更改。")
            PaneButton("继续编辑", style = PaneButtonStyle.Quiet) { asking = false }
        }
    }
}
