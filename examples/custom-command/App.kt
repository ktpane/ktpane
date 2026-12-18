package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

private suspend fun inspectAndUpdateTitle(text: String): String =
    when (val result = inspectText(text)) {
        is DesktopResult.Ok -> {
            val stats = result.value
            val summary = "${stats.scalars} 个 Unicode 标量值，${stats.bytes} 个 UTF-8 字节"
            when (KtPane.window.setTitle("KtPane · ${stats.bytes} B")) {
                is DesktopResult.Ok -> summary
                else -> "$summary。窗口标题未更新。"
            }
        }
        is DesktopResult.Failed -> result.message
        DesktopResult.Denied -> "当前窗口没有统计权限。"
        DesktopResult.Unavailable -> "请用 ktpane dev 在桌面窗口中运行。"
        DesktopResult.Cancelled -> "已取消。"
    }

@Composable
fun App() {
    val input = rememberTextFieldState("KtPane 中文")
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("点击统计，或清空后测试 Rust 错误回传。") }
    PaneTheme {
        val colors = LocalPaneColors.current
        Box(Modifier.fillMaxSize().background(colors.canvas).verticalScroll(rememberScrollState())
            .padding(24.dp), contentAlignment = Alignment.Center) {
            PaneCard(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
                PaneText("本地文本统计", size = 22.sp, weight = FontWeight.Bold)
                PaneText("Compose Wasm  /  Tauri  /  inspect_text", color = colors.muted)
                Spacer(Modifier.height(20.dp))
                PaneTextField(input, Modifier.fillMaxWidth(), placeholder = "输入示例文本", enabled = !busy)
                Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneButton("统计", enabled = !busy && input.composition == null) {
                        val text = input.text.toString()
                        busy = true
                        scope.launch {
                            try {
                                message = inspectAndUpdateTitle(text)
                            } finally {
                                busy = false
                            }
                        }
                    }
                    PaneButton("清空", enabled = !busy, style = PaneButtonStyle.Secondary) {
                        input.edit { replace(0, length, "") }
                        message = "再点击统计，查看 Rust 对空输入的处理。"
                    }
                }
                PaneText(message, color = colors.accent)
            }
        }
    }
}
