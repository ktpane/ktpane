package dev.ktpane.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun EditorPreview() {
    val text = remember { TextFieldState(
        "# 海边的周末\n\n沿旧码头向北，穿过松林，在灯塔下等日落。\n\n" +
        "> 周六 08:30 在南站集合\n\n## 出发前\n- [x] 订好往返车票\n- [ ] 带上相机和备用电池\n- [ ] 下载离线地图",
        initialSelection = TextRange(0)
    ) }
    val focus = remember { FocusRequester() }
    val raw = text.text.toString()
    val cursor = text.selection
    var saved by remember { mutableStateOf(raw) }
    var split by remember { mutableFloatStateOf(.48f) }
    var page by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableIntStateOf(100) }
    val colors = LocalPaneColors.current
    val duration = if (paneReduceMotion()) 0 else 185
    val scale by animateFloatAsState(zoom / 100f, tween(duration))
    val composing = text.composition != null
    val changed = saved != raw
    val previewScroll = rememberScrollState()

    // A toolbar operation changes one line and preserves the user's selection.
    fun prefix(mark: String) {
        if (text.composition != null) return
        val start = raw.lastIndexOf('\n', cursor.min - 1) + 1
        val old = listOf("- [ ] ", "- [x] ", "## ", "# ", "> ").firstOrNull { raw.startsWith(it, start) }.orEmpty()
        val replacement = if (old == mark) "" else mark
        fun adjusted(offset: Int) = start + replacement.length + (offset - start - old.length).coerceAtLeast(0)
        text.edit {
            replace(start, start + old.length, replacement)
            selection = TextRange(adjusted(cursor.start), adjusted(cursor.end))
        }
        focus.requestFocus()
    }

    @Composable
    fun editor() {
        Column(Modifier.fillMaxSize().background(colors.canvas)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PaneText("编辑", Modifier.weight(1f).padding(start = 6.dp), colors.muted, size = 12.sp)
                for ((title, mark) in listOf("标题" to "## ", "引用" to "> ", "清单" to "- [ ] ")) {
                    PaneButton(title, enabled = !composing, style = PaneButtonStyle.Quiet) { prefix(mark) }
                }
            }
            PaneSeparator()
            PaneTextArea(text, Modifier.fillMaxWidth().weight(1f).padding(14.dp).focusRequester(focus),
                textStyle = LocalTextStyle.current.copy(fontSize = (14 * scale).sp, lineHeight = (23 * scale).sp))
        }
    }

    @Composable
    fun preview() {
        // Keep raw UTF-16 offsets, including the carriage return in pasted CRLF text.
        val lines = remember(raw) { raw.split('\n') }
        val done = lines.count { it.startsWith("- [x] ") }
        val total = done + lines.count { it.startsWith("- [ ] ") }
        val ratio by animateFloatAsState(if (total > 0) done.toFloat() / total else 0f, tween(duration))
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneText("实时预览", Modifier.weight(1f), colors.muted, size = 12.sp)
                if (total > 0) {
                    PaneText("$done / $total", color = colors.accent, size = 12.sp)
                    PaneProgress(ratio, Modifier.width(56.dp))
                }
            }
            PaneSeparator()
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(previewScroll).padding(16.dp)) {
                if (raw.isBlank()) PaneText("输入文字后，这里会同步显示。", color = colors.muted)
                var offset = 0
                for ((index, line) in lines.withIndex()) {
                    val start = offset
                    offset += line.length + 1
                    when {
                        line.isBlank() -> Spacer(Modifier.height(10.dp))
                        line.startsWith("# ") || line.startsWith("## ") ->
                            PaneText(line.removePrefix("## ").removePrefix("# "),
                                size = ((if (line.startsWith("## ")) 17 else 23) * scale).sp, weight = FontWeight.Bold)
                        line.startsWith("> ") -> Box(Modifier.fillMaxWidth()
                            .background(colors.tint, RoundedCornerShape(8.dp)).padding(10.dp)) {
                            PaneText(line.drop(2), color = colors.accent, size = (13 * scale).sp)
                        }
                        line.startsWith("- [ ] ") || line.startsWith("- [x] ") ->
                            PaneStyle(LocalPaneMetrics.current.copy(body = (14 * scale).sp, gap = 4.dp)) {
                                PaneCheckbox(line[3] == 'x', line.drop(6), enabled = !composing) { checked ->
                                    if (text.composition == null && text.text.toString() == raw) {
                                        text.edit {
                                            replace(start + 3, start + 4, if (checked) "x" else " ")
                                            selection = cursor
                                        }
                                    }
                                }
                            }
                        index == 0 -> PaneText(line, size = (23 * scale).sp, weight = FontWeight.Bold)
                        else -> PaneText(line, size = (14 * scale).sp)
                    }
                }
            }
        }
    }

    val shell = RoundedCornerShape(14.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 600.dp
        val narrow = maxWidth < 390.dp
        val height = if (constraints.hasBoundedHeight) maxHeight else 472.dp
        Column(Modifier.fillMaxWidth().height(height).clip(shell).background(colors.surface)
            .border(1.dp, colors.line, shell).onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && (it.isCtrlPressed || it.isMetaPressed) &&
                    it.key == Key.S && !composing) {
                    saved = raw
                    true
                } else false
            }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = if (narrow) 8.dp else 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!narrow) Box(Modifier.background(colors.tint, RoundedCornerShape(9.dp)).padding(10.dp)) {
                    PaneIcon(PaneIcons.Edit, tint = colors.accent)
                }
                Column(Modifier.weight(1f)) {
                    PaneText(if (narrow) "桌面笔记" else "桌面笔记.md", weight = FontWeight.SemiBold, maxLines = 1)
                    Crossfade(changed, animationSpec = tween(duration)) { dirty ->
                        PaneText(if (dirty) "有未保存的更改" else "已存入本次会话",
                            color = if (dirty) colors.muted else colors.accent, size = 11.sp, maxLines = 1)
                    }
                }
                if (!narrow) EditorZoom(zoom) { zoom = it }
                PaneButton("保存", enabled = changed && !composing) { saved = raw }
            }
            PaneSeparator()
            AdaptivePane(Modifier.fillMaxWidth().weight(1f)) { size ->
                if (size == PaneSize.Compact) {
                    Column(Modifier.fillMaxSize()) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            PaneTabs(listOf("编辑", "预览"), page, Modifier.weight(1f)) { page = it }
                            if (narrow) EditorZoom(zoom) { zoom = it }
                        }
                        Crossfade(page, Modifier.weight(1f), tween(duration)) { tab ->
                            if (tab == 0) editor() else preview()
                        }
                    }
                } else {
                    SplitPane(split, { split = it }, Modifier.fillMaxSize(), dividerColor = colors.muted,
                        onDragFinished = { restorePaneCaret() }, start = { editor() }, end = { preview() })
                }
            }
            PaneSeparator()
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PaneText("长度  ${raw.length}    ·    选区  ${cursor.min} – ${cursor.max}",
                    Modifier.weight(1f), colors.muted, size = 12.sp, maxLines = 1)
                if (!compact) {
                    val pos = cursor.end
                    val line = raw.take(pos).count { it == '\n' } + 1
                    val column = pos - raw.lastIndexOf('\n', pos - 1)
                    PaneText("行 $line   列 $column    ·    UTF-16", color = colors.muted, size = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun EditorZoom(zoom: Int, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        PaneButton("−", enabled = zoom > 80, style = PaneButtonStyle.Quiet) { change(zoom - 10) }
        PaneText("$zoom%", Modifier.clickable(onClickLabel = "重置缩放") { change(100) }.padding(vertical = 9.dp),
            size = 12.sp, weight = FontWeight.Medium)
        PaneButton("+", enabled = zoom < 150, style = PaneButtonStyle.Quiet) { change(zoom + 10) }
    }
}
