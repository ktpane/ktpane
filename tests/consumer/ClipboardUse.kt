package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    var codeA by remember { mutableStateOf("val alpha = 1 // instance-A") }
    var direct by remember { mutableStateOf("init") }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("修改代码A", style = PaneButtonStyle.Quiet) { codeA = "val alpha = 2 // instance-A-v2" }
            PaneButton("还原代码A", style = PaneButtonStyle.Quiet) { codeA = "val alpha = 1 // instance-A" }
            PaneButton("直接写剪贴板", style = PaneButtonStyle.Quiet) {
                writePaneClipboard("direct-write-payload-✓") { ok -> direct = ok.toString() }
            }
            PaneText("direct=$direct")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                PaneCodeBlock(code = codeA, language = "Kotlin")
            }
            Box(Modifier.weight(1f)) {
                PaneCodeBlock(code = "SELECT 42 AS answer -- instance-B", language = "SQL")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                PaneCodeBlock(code = "echo custom-copy-instance-C", language = "Shell", wrap = true,
                    copyLabel = "复制片段C", copiedLabel = "片段C已复制", failedLabel = "片段C请手动选择复制")
            }
            Box(Modifier.weight(1f)) {
                PaneCodeBlock(code = "", language = "Empty", copyLabel = "复制空代码", copiedLabel = "空代码已复制")
            }
        }
    }
}
