package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun PaneAutoTextAreaExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val draft = remember { TextFieldState() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneAutoTextArea(draft, Modifier.fillMaxWidth(), 1, 4, placeholder = t("写下想法", "Write a note"))
        PaneText(draft.text.length.toString() + t(" 个字符", " characters"))
        PaneButton(t("清空", "Clear"), enabled = draft.composition == null) {
            draft.edit { replace(0, length, "") }
        }
    }
}

@Composable
fun PaneFormExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val name = remember { TextFieldState() }
    val note = remember { TextFieldState() }
    var saved by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneForm(listOf(PaneField(t("用户名","Name"), name), PaneField(t("备注","Note"), note, false)),
            submitLabel = t("保存","Save"), busyLabel = t("检查中…","Checking…"),
            requiredMessage = t("请填写此项","Required"), failureMessage = t("请重试","Try again"),
            check = {
                delay(600)
                if (it[0].trim().equals("admin", true)) mapOf(0 to t("用户名已被占用","Name taken")) else emptyMap()
            }) { saved = it[0] }
        if (saved.isNotEmpty()) PaneText(t("已保存","Saved") + " · " + saved)
    }
}

@Composable
fun PaneNotificationExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val queue = remember { PaneNoticeQueue() }
    var result by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(t("归档","Archive")) {
                result = t("已归档","Archived")
                queue.show(result, PaneNoticeKind.Success, t("撤销","Undo")) { result = t("已恢复","Restored") }
            }
            PaneButton(t("报告错误","Report error"), style = PaneButtonStyle.Secondary) {
                queue.show(t("空间不足","No space left"), PaneNoticeKind.Error)
            }
        }
        PaneText(result)
        PaneNotification(queue, dismissLabel = t("关闭","Dismiss"))
    }
}
