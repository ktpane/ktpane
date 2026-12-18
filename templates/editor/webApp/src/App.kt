package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.*
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private enum class Action { New, Open, SaveAs, Close }

private fun Map<String, String>.restoredEditor(saved: String): TextFieldState {
    val text = get("draft") ?: saved
    fun position(key: String) = get(key)?.toIntOrNull()?.coerceIn(0, text.length) ?: 0
    return TextFieldState(text, TextRange(position("anchor"), position("caret")))
}

/** Save and open are asynchronous. A dialog must never replace a newer draft. */
private class Notebook(private val scope: CoroutineScope, restored: Map<String, String>) {
    private var saved by mutableStateOf(restored["saved"].orEmpty())
    var editor by mutableStateOf(restored.restoredEditor(saved))
        private set
    var filename by mutableStateOf(restored["filename"])
        private set
    val text by derivedStateOf { editor.text.toString() }
    val dirty by derivedStateOf { text != saved }
    val title get() = (filename ?: "未命名") + if (dirty) " *" else ""
    var pending by mutableStateOf<Action?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var issue by mutableStateOf<String?>(null)
    val focus = FocusRequester()
    var fontSize by mutableIntStateOf(restored["fontSize"]?.toIntOrNull()
        ?.takeIf { it in 12..32 && it % 2 == 0 } ?: 18)
    var darkOverride by mutableStateOf(restored["dark"]?.toBooleanStrictOrNull())
    val widths = PaneWidths(
        restored["navigation"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.dp ?: 220.dp,
        restored["details"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.dp ?: 240.dp,
    )

    fun devSnapshot(): Map<String, String>? {
        if (busy || pending != null || editor.composition != null) return null
        return buildMap {
            filename?.let { put("filename", it) }
            put("saved", saved)
            if (dirty) put("draft", text)
            put("anchor", editor.selection.start.toString())
            put("caret", editor.selection.end.toString())
            put("fontSize", fontSize.toString())
            darkOverride?.let { put("dark", it.toString()) }
            put("navigation", widths.navigation.value.toString())
            put("details", widths.details.value.toString())
        }
    }

    fun request(action: Action) {
        if (busy || pending != null || editor.composition != null) return
        if (action != Action.SaveAs && dirty) pending = action
        else perform(action, action == Action.SaveAs)
    }

    fun confirm(save: Boolean) {
        val action = pending ?: return
        pending = null
        perform(action, save)
    }

    fun cancel() {
        pending = null
        focus.requestFocus()
    }

    private fun replaceDocument(name: String?, content: String) {
        filename = name
        saved = content
        // Start a fresh undo history so Undo cannot bring back the previous file.
        editor = TextFieldState(content, TextRange.Zero)
    }

    private fun <T> DesktopResult<T>.valueOrReport(): T? = when (this) {
        is DesktopResult.Ok -> value
        DesktopResult.Cancelled -> null
        DesktopResult.Denied -> { issue = "没有访问权限，请检查桌面应用权限设置。"; null }
        DesktopResult.Unavailable -> { issue = "请在桌面应用中打开或另存文件。"; null }
        is DesktopResult.Failed -> { issue = message; null }
    }

    private fun perform(action: Action, save: Boolean) {
        busy = true
        issue = null
        val snapshot = text
        scope.launch {
            try {
                if (save) {
                    val name = filename?.takeUnless { it.any { c -> c in "/\\:" || c.isISOControl() } }
                    val result = KtPane.documents.saveTextAs(name ?: "未命名.txt", snapshot)
                        .valueOrReport() ?: return@launch
                    saved = snapshot
                    filename = result.name
                    if (action == Action.SaveAs || text != snapshot) return@launch
                }
                when (action) {
                    Action.New -> replaceDocument(null, "")
                    Action.Open -> {
                        val opened = KtPane.documents.openText().valueOrReport() ?: return@launch
                        if (text == snapshot) replaceDocument(opened.name, opened.text)
                        else issue = "打开文件期间文稿有更新，保留了当前内容。"
                    }
                    Action.Close -> KtPane.window.destroy().valueOrReport()
                    Action.SaveAs -> Unit
                }
            } finally {
                busy = false
                focus.requestFocus()
            }
        }
    }

    fun shortcut(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || (!event.isCtrlPressed && !event.isMetaPressed) ||
            event.isAltPressed || editor.composition != null || pending != null) return false
        request(when (event.key) {
            Key.S -> Action.SaveAs
            Key.O -> Action.Open
            Key.N -> Action.New
            else -> return false
        })
        return true
    }
}

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val note = rememberDevSnapshot(
        key = "notes.v1",
        create = { Notebook(scope, it) },
        onFailure = { it.issue = "无法暂存文稿，已暂停自动刷新。请先复制或另存文稿，再手动刷新。" },
        capture = Notebook::devSnapshot,
    )
    val dark = note.darkOverride ?: isSystemInDarkTheme()
    val widths = note.widths
    val title = note.title
    LaunchedEffect(title) {
        if (KtPane.isDesktop) KtPane.window.setTitle(title)
    }
    DisposableEffect(note) {
        val stop = KtPane.window.onCloseRequested { note.request(Action.Close) }
        onDispose { stop() }
    }
    PaneTheme(dark) {
        val colors = LocalPaneColors.current
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.canvas)
            .onPreviewKeyEvent(note::shortcut)) {
            val compact = maxWidth < 720.dp
            val gutter = if (compact) 12.dp else 20.dp
            Column(Modifier.fillMaxSize()) {
                Toolbar(note, compact, dark) { note.darkOverride = !dark }
                Issue(note)
                PaneScaffold(Modifier.weight(1f).fillMaxWidth().padding(start = gutter, end = gutter, top = gutter),
                    widths = widths,
                    onResizeFinished = { restorePaneCaret() },
                    navigation = { Outline(note) },
                    rail = {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaneButton("首行", Modifier.fillMaxWidth(), style = PaneButtonStyle.Secondary) {
                                note.editor.edit { selection = TextRange.Zero }
                                note.focus.requestFocus()
                            }
                            PaneButton("末行", Modifier.fillMaxWidth(), style = PaneButtonStyle.Secondary) {
                                note.editor.edit { selection = TextRange(length) }
                                note.focus.requestFocus()
                            }
                        }
                    },
                    details = { Inspector(note, widths) },
                ) { Editor(note) }
                Status(note, compact)
            }
        }
        if (note.pending != null) UnsavedDialog(note)
    }
}

@Composable
private fun Toolbar(note: Notebook, compact: Boolean, dark: Boolean, toggleTheme: () -> Unit) {
    val colors = LocalPaneColors.current
    Row(Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(32.dp).background(colors.accent, RoundedCornerShape(9.dp))) {
            for (index in 0..2) {
                val y = (10 + 6 * index).dp.toPx()
                drawLine(colors.onAccent, Offset(9.dp.toPx(), y),
                    Offset((if (index == 2) 17 else 23).dp.toPx(), y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        if (!compact) PaneText("KtPane Notes", Modifier.padding(start = 6.dp), size = 17.sp, weight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        PaneButton(if (dark) "浅色" else "深色", style = PaneButtonStyle.Quiet, onClick = toggleTheme)
        PaneButton("新建", enabled = !note.busy, style = PaneButtonStyle.Quiet) { note.request(Action.New) }
        PaneButton("打开", enabled = !note.busy, style = PaneButtonStyle.Secondary) { note.request(Action.Open) }
        PaneButton("另存为", enabled = !note.busy) { note.request(Action.SaveAs) }
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

@Composable
private fun Issue(note: Notebook) {
    val message = note.issue ?: return
    val colors = LocalPaneColors.current
    Row(Modifier.fillMaxWidth().background(colors.danger.copy(alpha = .1f)).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneText(message, Modifier.weight(1f), color = colors.danger, maxLines = 2)
        PaneButton("关闭", style = PaneButtonStyle.Quiet) { note.issue = null }
    }
}

@Composable
private fun Editor(note: Notebook) {
    val colors = LocalPaneColors.current
    val editor = note.editor
    PaneCard(Modifier.fillMaxSize(), 0.dp) {
        AdaptivePane(Modifier.fillMaxWidth(), mediumAt = 460.dp, expandedAt = 680.dp) { size ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PaneText(note.title, Modifier.weight(1f), size = 15.sp, weight = FontWeight.Bold, maxLines = 1)
                if (size != PaneSize.Compact) {
                    PaneText("正文", color = colors.muted, size = 12.sp)
                    Spacer(Modifier.width(8.dp))
                }
                PaneButton("A-", enabled = note.fontSize > 12, style = PaneButtonStyle.Quiet) { note.fontSize -= 2 }
                PaneText(note.fontSize.toString(), color = colors.muted, size = 13.sp)
                PaneButton("A+", enabled = note.fontSize < 32, style = PaneButtonStyle.Quiet) { note.fontSize += 2 }
            }
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        key(editor) {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                val style = LocalTextStyle.current.copy(
                    color = colors.ink, fontSize = note.fontSize.sp, lineHeight = (note.fontSize * 1.75f).sp
                )
                if (editor.text.isEmpty()) {
                    PaneText("开始写作…", color = colors.muted, size = note.fontSize.sp)
                }
                PaneTextArea(editor, Modifier.fillMaxSize().focusRequester(note.focus)
                    .semantics { contentDescription = "笔记正文" }, textStyle = style)
            }
            LaunchedEffect(editor) { note.focus.requestFocus() }
        }
    }
}

private data class Entry(val offset: Int, val label: String)

private fun outline(text: String, query: String): List<Entry> = buildList {
    var offset = 0
    for (line in text.splitToSequence('\n')) {
        val label = line.trim()
        val include = if (query.isBlank()) isEmpty() || label.startsWith('#') else label.contains(query, true)
        if (label.isNotEmpty() && include) {
            add(Entry(offset, label.take(140)))
            if (size == 100) break
        }
        offset += line.length + 1
    }
}

@Composable
private fun Outline(note: Notebook) {
    val colors = LocalPaneColors.current
    val search = rememberTextFieldState()
    val query = search.text.toString().trim()
    val entries = remember(note.text, query) { outline(note.text, query) }
    Column(Modifier.fillMaxSize().padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneText("文稿大纲", weight = FontWeight.Bold)
        PaneTextField(search, Modifier.fillMaxWidth(), placeholder = "搜索正文")
        if (entries.isEmpty()) {
            PaneText(if (query.isEmpty()) "首行和以 # 开头的标题会出现在这里。" else "未找到匹配内容",
                color = colors.muted, size = 13.sp)
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            val current = entries.lastOrNull { it.offset <= note.editor.selection.start }
            for (entry in entries) {
                val selected = entry == current
                Row(Modifier.fillMaxWidth()
                    .background(if (selected) colors.tint else Color.Transparent, RoundedCornerShape(7.dp))
                    .clickable(role = Role.Button) {
                        note.editor.edit { selection = TextRange(entry.offset.coerceAtMost(length)) }
                        note.focus.requestFocus()
                    }
                    .padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaneText(entry.label, color = if (selected) colors.accent else colors.ink, maxLines = 1)
                }
            }
            if (entries.size == 100) PaneText("仅显示前 100 项", color = colors.muted, size = 12.sp)
        }
    }
}

@Composable
private fun Inspector(note: Notebook, widths: PaneWidths) {
    val colors = LocalPaneColors.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaneText("文稿信息", weight = FontWeight.Bold)
        PaneCard(Modifier.fillMaxWidth(), 16.dp) {
            PaneText("字符数", color = colors.muted, size = 12.sp)
            PaneText(note.text.length.toString(), color = colors.accent, size = 30.sp, weight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Detail("行数", remember(note.text) { (note.text.count { it == '\n' } + 1).toString() })
            Detail("已选字符", note.editor.selection.length.toString())
            Detail("编码", "UTF-8")
        }
        PaneText("快捷键", weight = FontWeight.Bold)
        Detail("新建", "Ctrl / Cmd + N")
        Detail("打开", "Ctrl / Cmd + O")
        Detail("另存为", "Ctrl / Cmd + S")
        PaneButton("重置布局", Modifier.fillMaxWidth(), style = PaneButtonStyle.Secondary) {
            widths.navigation = 220.dp
            widths.details = 240.dp
        }
    }
}

@Composable
private fun Detail(name: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        PaneText(name, Modifier.weight(1f), color = LocalPaneColors.current.muted, size = 13.sp)
        PaneText(value, size = 13.sp)
    }
}

@Composable
private fun Status(note: Notebook, compact: Boolean) {
    val colors = LocalPaneColors.current
    val text = note.text
    val offset = note.editor.selection.end.coerceAtMost(text.length)
    val line = remember(text, offset) {
        var lines = 1
        for (i in 0 until offset) if (text[i] == '\n') lines++
        lines
    }
    val column = offset - text.lastIndexOf('\n', offset - 1)
    val status = when {
        note.busy -> "处理中…"
        note.dirty -> "未保存"
        note.filename == null -> "新文稿"
        else -> "已保存"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(if (note.dirty) Color(0xffd49437) else colors.accent, RoundedCornerShape(4.dp)))
        PaneText(status, Modifier.padding(start = 8.dp).weight(1f), color = colors.muted, size = 12.sp)
        if (!compact) PaneText("UTF-8", Modifier.padding(end = 22.dp), color = colors.muted, size = 12.sp)
        PaneText("第 $line 行    第 $column 列", color = colors.muted, size = 12.sp)
    }
}

@Composable
private fun UnsavedDialog(note: Notebook) {
    Dialog(onDismissRequest = note::cancel) {
        PaneCard(Modifier.widthIn(max = 400.dp).fillMaxWidth()) {
            PaneText("保存对文稿的更改？", size = 18.sp, weight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            PaneText("放弃后将无法恢复未保存的内容。", color = LocalPaneColors.current.muted)
            Spacer(Modifier.height(22.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                PaneButton("放弃更改", style = PaneButtonStyle.Danger) { note.confirm(false) }
                PaneButton("取消", style = PaneButtonStyle.Quiet, onClick = note::cancel)
                PaneButton("另存为") { note.confirm(true) }
            }
        }
    }
}
