package dev.ktpane.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun Preferences() {
    data class Options(val notify: Boolean = true, val sound: Boolean = false, val format: Int = 0)
    var saved by remember { mutableStateOf(Options()) }
    var draft by remember { mutableStateOf(saved) }
    var before by remember { mutableStateOf<Options?>(null) }
    val formats = listOf("Markdown", "纯文本", "网页")
    val extensions = listOf(".md", ".txt", ".html")
    val colors = LocalPaneColors.current
    val dirty = draft != saved
    val duration = if (paneReduceMotion()) 0 else 175
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        PaneCard(Modifier.widthIn(max = 580.dp).fillMaxWidth().then(scroll), padding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PaneText("通知与导出", Modifier.weight(1f), size = 19.sp, weight = FontWeight.SemiBold)
                    Crossfade(dirty, animationSpec = tween(duration)) { PaneBadge(if (it) "待应用" else "已应用") }
                }
                PaneSeparator()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    PaneSwitch(draft.notify, "桌面通知") { draft = draft.copy(notify = it) }
                    PaneCheckbox(draft.sound, "提示音", enabled = draft.notify) { draft = draft.copy(sound = it) }
                }
                PaneSeparator()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    PaneText("导出格式", Modifier.weight(1f), weight = FontWeight.Medium)
                    Crossfade(draft.format, animationSpec = tween(duration)) {
                        PaneText("笔记" + extensions[it], color = colors.muted, size = 12.sp)
                    }
                }
                PaneSelect(formats, draft.format, Modifier.fillMaxWidth()) { draft = draft.copy(format = it) }
                Crossfade(saved, Modifier.fillMaxWidth().background(colors.canvas, RoundedCornerShape(8.dp)).padding(12.dp),
                    tween(duration)) { current ->
                    PaneText("当前会话 · " + formats[current.format] +
                        (if (current.notify) " · 已启用通知" else " · 已关闭通知") +
                        (if (current.notify && current.sound) " · 有提示音" else ""), size = 13.sp)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneButton("应用", enabled = dirty) {
                        before = saved
                        saved = draft
                    }
                    PaneButton("恢复默认", enabled = draft != Options(), style = PaneButtonStyle.Secondary) { draft = Options() }
                    PaneButton("撤销应用", style = PaneButtonStyle.Quiet, enabled = before != null) {
                        before?.let {
                            saved = it
                            draft = it
                        }
                        before = null
                    }
                }
            }
        }
    }
}
