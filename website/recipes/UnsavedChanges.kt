package dev.ktpane.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun UnsavedChanges() {
    val text = remember { TextFieldState("未保存的草稿") }
    var saved by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var fail by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val colors = LocalPaneColors.current
    val duration = if (paneReduceMotion()) 0 else 185
    val value = text.text.toString()
    val dirty = value != saved
    var checked by remember { mutableStateOf(value) }
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(asking) {
        if (!asking && editing) {
            withFrameNanos { }
            focus.requestFocus()
            editing = false
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val scroll = if (constraints.hasBoundedHeight) Modifier.verticalScroll(rememberScrollState()) else Modifier
        PaneCard(Modifier.widthIn(max = 560.dp).fillMaxWidth().then(scroll), padding = 16.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneIcon(PaneIcons.Edit, tint = colors.accent)
                    PaneText("项目备忘", Modifier.weight(1f), size = 18.sp, weight = FontWeight.Bold)
                    Crossfade(dirty, animationSpec = tween(duration)) { PaneBadge(if (it) "未保存" else "已同步") }
                }
                PaneTextField(text, Modifier.fillMaxWidth().focusRequester(focus), "草稿")
                PaneText("上次保存  " + saved.ifEmpty { "空白文稿" }, color = colors.muted, size = 12.sp, maxLines = 1)
                PaneSeparator()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneSwitch(fail, "模拟保存失败") {
                        fail = it
                        if (failed && !it) status = "已关闭模拟失败，可以重新请求关闭。"
                        failed = false
                    }
                    PaneButton("请求关闭", enabled = text.composition == null) {
                        checked = value
                        failed = false
                        if (dirty) asking = true else status = "可以关闭"
                    }
                }
                val message = status.takeIf { checked == value && it.isNotEmpty() }
                    ?: "这里只模拟关闭流程，文档留在内存中。"
                Crossfade(message, Modifier.fillMaxWidth().background(colors.canvas, RoundedCornerShape(8.dp))
                    .padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite }, tween(duration)) {
                    PaneText(it, color = if (failed && checked == value) colors.danger else colors.muted, size = 13.sp)
                }
            }
        }
        if (asking) PaneDialog("保存修改？", { asking = false; editing = true }, actions = {
            PaneButton("放弃", style = PaneButtonStyle.Danger) {
                text.edit { replace(0, length, saved) }
                checked = saved
                status = "已放弃更改"
                asking = false
            }
            PaneButton("保存") {
                if (fail) {
                    status = "保存失败，草稿仍保留。关闭模拟失败后重试。"
                    failed = true
                } else {
                    saved = value
                    status = "已保存，可以关闭"
                }
                asking = false
            }
        }) {
            PaneText("文稿有未保存的更改。")
            PaneButton("继续编辑", style = PaneButtonStyle.Quiet) {
                asking = false
                editing = true
            }
        }
    }
}
