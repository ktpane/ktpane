package dev.ktpane.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.PaneDecision
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

private fun commands(title: String, vararg entries: Pair<String, String>) = PaneSuggestionSource('/', title) { query ->
    entries.filter { (name, command) -> name.contains(query) || command.contains(query, true) }
        .map { (name, command) -> PaneSuggestion(command, name, command, "/$command ", false) }
}

private val chatSources = listOf(
    commands("添加", "文件" to "file", "目标" to "goal", "计划" to "plan"),
    commands("指令", "工具" to "tools", "回放" to "replay", "模型" to "model", "权限" to "permission"),
    commands("技能", "排版检查" to "review", "整理目录" to "outline"),
    PaneSuggestionSource('@', "文件与文件夹", "file") { query ->
        if (query == "n") delay(350)
        listOf("App/Notes.kt", "Shared/Notes.kt", "README.md").filter { it.contains(query, true) }
            .map { path -> PaneSuggestion(path, path.substringAfterLast('/'), path, "@$path") }
    },
    PaneSuggestionSource('@', "会话", "session") { query ->
        if (query.equals("README", true)) error("离线会话索引未命中")
        listOf("笔记编辑器的布局检查", "离线文档与目录恢复").filter { it.contains(query, true) }
            .map { PaneSuggestion("session-$it", it, "本地会话", "@$it") }
    }
)

private val runtimeSources = listOf(commands("本机 Harness", "压缩会话" to "compact")) + chatSources.drop(3)

@Composable
internal fun ChatInput(c: ChatSession, scope: CoroutineScope, short: Boolean, width: Dp) {
    val colors = chatColors
    val shape = RoundedCornerShape(20.dp)
    val focus = remember { FocusRequester() }
    val pending = c.pending
    val compact = width < 460.dp
    val state = c.editor
    val emojiState = rememberPaneEmojiState()
    var emoji by remember { mutableStateOf(false) }
    val busy = c.stream != null
    val send = !busy && !c.host.working && state.text.isNotBlank() && state.composition == null && !c.waiting
    fun submit() {
        if (!send || c.pending != null || state.isPaneComposing || state.text.isBlank()) return
        if (KtPane.isDesktop) {
            c.notice = ""
            c.host.send(scope)
        } else {
            c.play(scope, state.text.toString())
            state.edit { replace(0, length, "") }
            c.references.restore(emptyList())
        }
    }
    LaunchedEffect(c.restoreFocus, pending, c.waiting) {
        if (pending == null && !c.waiting && c.restoreFocus > 0) {
            c.restoreFocus = 0
            focus.requestFocus()
        }
    }
    val reduce = paneReduceMotion()
    val motion = if (reduce) Modifier else Modifier.animateContentSize(tween(PaneMotion.Selection))
    Box(Modifier.fillMaxWidth().then(motion)) {
        if (pending != null) {
            Approval(c, pending, short)
        } else {
            PaneComposer(state, if (hasHarnessBridge()) runtimeSources else chatSources, modifier = Modifier.fillMaxWidth()
                .background(colors.muted.copy(alpha = .13f), shape)
                .border(1.dp, colors.line.copy(alpha = .6f), shape),
                anchor = PaneSuggestionAnchor.Editor,
                fieldModifier = Modifier.focusRequester(focus)
                    .padding(horizontal = 15.dp, vertical = if (short) 8.dp else 13.dp),
                placeholder = "发消息或创建任务，/ 调用指令，@ 文件或对话",
                minLines = if (short) 1 else 2, maxLines = if (short) 2 else 5,
                references = c.references, submitOnEnter = true, onSubmit = ::submit
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    PaneIconButton(PaneIcons.Add, "添加文件引用", Modifier.size(30.dp).background(colors.line, CircleShape)) {
                        state.edit {
                            val at = selection.min
                            replace(at, selection.max, "@")
                            selection = TextRange(at + 1)
                        }
                        focus.requestFocus()
                    }
                    if (width >= 360.dp) {
                        val emojiTrigger = remember { FocusRequester() }
                        PaneEmojiPickerPopup(
                            open = emoji,
                            onOpenChange = { emoji = it },
                            state = emojiState,
                            selected = null,
                            dismissOnSelect = false,
                            returnFocus = emojiTrigger,
                            onSelect = { glyph ->
                                state.edit {
                                    val at = selection.min
                                    replace(at, selection.max, glyph)
                                    selection = TextRange(at + glyph.length)
                                }
                            },
                            anchor = {
                                PaneIconButton(FeedGlyph.smile, "插入表情", Modifier.size(30.dp).focusRequester(emojiTrigger)) {
                                    if (!state.isPaneComposing) emoji = !emoji
                                }
                            },
                        )
                    }
                    val access = chatAccess
                    val models = chatModels
                    PaneStyle(CompactPaneMetrics.copy(body = 12.sp, controlHeight = 28.dp)) {
                        PaneMenu(if (compact) "权限" else access[c.permission] + "  ▾", access,
                            groups = mapOf(0 to "请求快照 · 不授予系统权限")) { c.permission = it }
                        Spacer(Modifier.weight(1f))
                        PaneMenu(if (compact) "模型" else models[c.model] + "  ▾", models,
                            groups = mapOf(0 to "请求模型 · 本机回环")) { c.model = it }
                    }
                    PaneIconButton(if (busy) PaneIcons.Close else PaneIcons.Up,
                        if (busy) "停止生成" else if (KtPane.isDesktop) "发送至本地宿主" else "发送消息", enabled = busy || send,
                        modifier = Modifier.size(32.dp).background(colors.accent.copy(alpha = if (send || busy) .72f else .18f), CircleShape)) {
                        if (busy) c.stop() else submit()
                    }
                }
            }
        }
    }
}

@Composable
private fun Approval(c: ChatSession, request: PaneDecision, short: Boolean) {
    var details by remember(request) { mutableStateOf(false) }
    val more = remember { FocusRequester() }
    val neutral = remember { FocusRequester() }
    val colors = chatColors
    LaunchedEffect(request) { neutral.requestFocus() }
    PaneCard(Modifier.fillMaxWidth().heightIn(max = if (short) 154.dp else 255.dp)
        .focusRequester(neutral).focusable().onKeyEvent {
            if (it.type != KeyEventType.KeyDown || it.key != Key.Escape) false
            else {
                if (details) details = false else c.resolve(request, null, "已取消")
                true
            }
        }, padding = 10.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneIcon(PaneIcons.Alert, tint = colors.accent, size = 16.dp)
                PaneText("允许预览 Notes.kt？", Modifier.weight(1f), weight = FontWeight.Medium, maxLines = 1)
                ChatAction("详情", Modifier.focusRequester(more), small = true) { details = true }
            }
            PaneText("本地回放  ·  仅本次  ·  ${request.request}", color = colors.muted, size = 12.sp)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                ChatAction("超时", small = true) { c.resolve(request, null, "请求超时") }
                ChatAction("断连", small = true) { c.disconnect("已断连") }
                ChatAction("取消", small = true) { c.resolve(request, null, "已取消") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                PaneButton("拒绝", style = PaneButtonStyle.Secondary) { c.resolve(request, false) }
                PaneButton("允许一次") { c.resolve(request, true) }
            }
        }
    }
    PaneDialog(details, "操作详情", onDismissRequest = { details = false }, returnFocus = more,
        actions = { PaneButton("关闭详情") { details = false } }
    ) {
        PaneText("请求预览 App/Notes.kt 的内容。仅记录本次选择，示例不会访问磁盘或执行命令。")
        Spacer(Modifier.height(10.dp))
        PaneText("来源  本地回放\n会话  ${request.session}\n请求  ${request.request}\n操作  ${request.call}\n连接代次  ${request.generation}",
            color = colors.muted)
    }
}
