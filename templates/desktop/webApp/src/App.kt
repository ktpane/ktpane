package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.*
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

/** A resizable workspace with a live preview of typography and spacing. */
@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val title = rememberTextFieldState("__KTPANE_TITLE__")
    val draft = rememberTextFieldState("Hello, KtPane!\n\n试着输入中文，再拖动分栏调整预览宽度。")
    var dark by remember { mutableStateOf(false) }
    var size by remember { mutableIntStateOf(18) }
    var result by remember { mutableStateOf("") }
    val widths = rememberPaneWidths()
    PaneTheme(dark) {
        val colors = LocalPaneColors.current
        Column(Modifier.fillMaxSize().background(colors.canvas).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText("KtPane Studio", Modifier.weight(1f), size = 19.sp, weight = FontWeight.Bold, maxLines = 1)
                PaneButton(if (dark) "浅色" else "深色", style = PaneButtonStyle.Quiet) { dark = !dark }
                PaneButton("重置布局", style = PaneButtonStyle.Secondary) {
                    widths.navigation = 220.dp
                    widths.details = 240.dp
                    size = 18
                }
            }
            PaneScaffold(Modifier.weight(1f).fillMaxWidth(), widths,
                onResizeFinished = { restorePaneCaret() },
                navigation = {
                    PaneCard(Modifier.fillMaxSize(), 14.dp) {
                        Column(Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            PaneText("窗口标题", weight = FontWeight.Bold)
                            PaneTextField(title, Modifier.fillMaxWidth(), placeholder = "输入标题")
                            PaneButton("应用", Modifier.fillMaxWidth()) {
                                scope.launch {
                                    result = when (val action = KtPane.window.setTitle(title.text.toString())) {
                                        is DesktopResult.Ok -> "标题已更新"
                                        DesktopResult.Cancelled -> ""
                                        DesktopResult.Denied -> "没有修改标题的权限"
                                        DesktopResult.Unavailable -> "请在桌面端使用"
                                        is DesktopResult.Failed -> action.message
                                    }
                                }
                            }
                            PaneText(result, color = colors.muted)
                        }
                    }
                },
                rail = { PaneText("Aa", Modifier.align(Alignment.TopCenter).padding(top = 16.dp), size = 22.sp) },
                details = {
                    PaneCard(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            PaneText("预览", weight = FontWeight.Bold)
                            PaneText(draft.text.toString(), size = size.sp)
                        }
                    }
                }
            ) {
                PaneCard(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PaneText("编辑", Modifier.weight(1f), weight = FontWeight.Bold)
                        PaneButton("A-", enabled = size > 12, style = PaneButtonStyle.Quiet) { size -= 2 }
                        PaneText("${size} sp", color = colors.muted)
                        PaneButton("A+", enabled = size < 32, style = PaneButtonStyle.Quiet) { size += 2 }
                    }
                    Spacer(Modifier.height(20.dp))
                    PaneTextArea(draft, Modifier.fillMaxSize())
                }
            }
        }
    }
}
