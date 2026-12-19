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
fun ThemeStudio() {
    val colors = LocalPaneColors.current
    val metrics = LocalPaneMetrics.current
    val title = remember { TextFieldState("Project Atlas · 设计手记") }
    var checked by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf(false) }
    PaneCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(metrics.gap)) {
            PaneBadge("工作区 · Workspace")
            PaneText("项目偏好", size = metrics.title)
            PaneText("编辑名称后切换颜色，保留正在编辑的内容。", color = colors.muted, size = metrics.caption)
            PaneTextField(title, Modifier.fillMaxWidth(), "项目名称")
            PaneSwitch(checked, "同步通知") { checked = it }
            PaneCheckbox(error, "显示错误提示") { error = it }
            if (error) PaneText("无法同步，请稍后重试。", color = colors.danger)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(metrics.gap)) {
                PaneButton("保存设置", enabled = title.text.isNotBlank()) { dialog = true }
                PaneButton("取消", style = PaneButtonStyle.Secondary) { error = false }
                PaneButton("同步", enabled = false) {}
            }
            PaneText("ktpane dev", size = metrics.code, color = colors.accent)
        }
    }
    if (dialog) PaneDialog("保存设置", { dialog = false }, actions = {
        PaneButton("完成") { dialog = false }
    }) { PaneText(title.text.toString()) }
}
