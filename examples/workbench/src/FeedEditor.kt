@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class FeedDraft(
    val parent: Entry?, val text: String, val selection: TextRange,
    val mentions: List<PaneReference>, val files: List<String>,
    val failed: Set<String> = emptySet(), val revision: Long = 0,
    val operation: String = "", val relayPost: Boolean = false, val sensitive: Boolean = false,
) {
    // A length-prefixed record keeps Unicode, empty values and newlines intact.
    fun encode(): String = buildString {
        fun field(value: String) { append(value.length); append(':'); append(value) }
        field("4")
        field((parent?.id ?: if (relayPost) RELAY_POST else 0).toString())
        field((parent?.threadId ?: 0).toString())
        field((parent?.author ?: 0).toString())
        field(parent?.takeUnless { it.sensitive }?.body.orEmpty())
        field(text)
        field(selection.start.toString())
        field(selection.end.toString())
        field(parent?.eventId.orEmpty())
        field(parent?.rootEventId.orEmpty())
        field(revision.toString())
        field(operation)
        field(if (sensitive) "1" else "0")
        field(mentions.size.toString())
        mentions.forEach { field(it.id); field(it.text); field(it.start.toString()); field(it.source) }
        field(files.size.toString())
        files.forEach { field(it); field(if (it in failed) "1" else "0") }
    }
}

internal fun decodeFeedDraft(value: String): FeedDraft? = runCatching {
    var i = 0
    fun field(): String {
        val marker = value.indexOf(':', i)
        val length = value.substring(i, marker).toInt()
        i = marker + 1 + length
        return value.substring(marker + 1, i)
    }
    fun number() = field().toInt()
    val version = number()
    check(version in 1..4)
    val id = number()
    val threadId = when {
        version >= 2 -> number().takeIf { it != 0 }
        // Fixture v1 identified generated comments by -(100 * rootId + row).
        id < 0 -> (-id - 1) / 100
        else -> null
    }
    val author = number()
    check(author in writers.indices)
    val body = field()
    val parent = when (id) {
        0, RELAY_POST -> null
        in 1..19999 -> syntheticEntry(id).copy(author = author, body = body)
        else -> Entry(id, author, body, threadId = threadId)
    }
    val text = field()
    val selection = TextRange(number(), number())
    check(selection.max <= text.length)
    val restored = if (version >= 3) {
        val event = field().ifEmpty { null }
        val root = field().ifEmpty { null }
        check((event == null) == (root == null))
        parent?.copy(eventId = event, rootEventId = root)
    } else parent
    val revision = if (version >= 3) field().toLong() else 0L
    val operation = if (version >= 3) field() else ""
    val sensitive = version >= 4 && number().also { require(it in 0..1) } == 1
    val refs = List(number().also { require(it in 0..text.length) }) {
        PaneReference(field(), field(), number(), if (version >= 3) field() else "people").also { require(text.startsWith(it.text, it.start)) }
    }
    val failed = mutableSetOf<String>()
    val files = List(number().also { require(it in 0..10) }) {
        val file = field()
        if (version >= 3 && field() == "1") failed.add(file)
        file
    }
    check(i == value.length)
    FeedDraft(restored, text, selection, refs, files, failed, revision, operation, relayPost = id == RELAY_POST, sensitive = sensitive)
}.getOrNull()

private val samples = listOf("湖畔暮色.png", "徒步路线.pdf", "林间小径.png")

internal class FeedEditor(val author: Int, val parent: Entry?, saved: FeedDraft?, val origin: String?,
    private val relayPost: Boolean = false) {
    val isRelay get() = relayPost || parent?.eventId != null
    private val target = parent?.id ?: if (relayPost) RELAY_POST else 0
    private val base = saved ?: FeedDraft(parent, "", TextRange.Zero, emptyList(), emptyList())
    val field = TextFieldState(base.text, base.selection)
    val refs = PaneReferences(base.mentions)
    val files = base.files.toMutableStateList()
    val invalid = files.filter { it !in samples || it in base.failed }.toMutableStateList()
    var sensitive by mutableStateOf(base.sensitive)
    private var last = base
    var confirm by mutableStateOf(false)
    var failure by mutableStateOf("")
    var sending by mutableStateOf(false)
    var failNext by mutableStateOf(false)
    var suggestions by mutableStateOf(false)
    var closingWindow by mutableStateOf(false)

    private fun hasChangesSince(before: FeedDraft) = field.text.toString() != before.text ||
        sensitive != before.sensitive || refs.items != before.mentions || files.toList() != before.files || invalid.toSet() != before.failed

    private fun snapshot(publish: Boolean = false): FeedDraft {
        val doc = field.paneEditorSnapshot(refs, last.revision + 1,
            files.map { PaneAttachmentRef(it, it, it in invalid) })
        val retry = publish && last.operation.isNotEmpty() && !hasChangesSince(last)
        val operation = when {
            !hasChangesSince(last) -> last.operation.ifEmpty { if (publish) feedOperation() else "" }
            publish -> feedOperation()
            else -> ""
        }
        val version = if (retry || (!publish && operation.isNotEmpty())) last.revision else doc.revision
        return FeedDraft(parent, doc.text, doc.selection, doc.references, doc.attachments.map { it.name },
            doc.attachments.filter { it.failed }.map { it.name }.toSet(), version, operation, relayPost, sensitive).also { last = it }
    }
    val dirty get() = hasChangesSince(base)
    fun finish(state: FeedState) {
        if (closingWindow) state.closeWindow = true
        state.restoreFocus = origin
        state.composer = null
    }

    fun close(state: FeedState) {
        if (sending || field.isPaneComposing || suggestions) return
        if (dirty) confirm = true else finish(state)
    }
    fun keepEditing() {
        confirm = false
        closingWindow = false
    }

    fun save(state: FeedState) {
        if (field.isPaneComposing || sending) return
        val item = snapshot()
        if (failNext || !DraftStore.write("feed", writers[author].handle, target.toString(), item.encode())) {
            failNext = false
            keepEditing()
            failure = "保存失败，正文仍保留。请重试。"
            return
        }
        state.drafts[target] = item
        state.toast.show("已保存到草稿箱")
        finish(state)
    }

    suspend fun send(state: FeedState) {
        if (sending || field.isPaneComposing || field.text.isBlank() || invalid.isNotEmpty()) return
        sending = true
        val relay = isRelay
        val sent = snapshot(publish = relay)
        if (relay) {
            if (!DraftStore.write("feed", writers[author].handle, target.toString(), sent.encode())) {
                sending = false
                failure = "草稿未能落盘，尚未发送"
                return
            }
            state.drafts[target] = sent
        } else delay(500)
        if (failNext) {
            sending = false
            failNext = false
            failure = "发送失败，请重新发送"
            return
        }
        if (relay) {
            if (!state.relay.exchange(state, sent)) {
                sending = false
                failure = state.relay.error.ifEmpty { "中继忙，请重试" }
                return
            }
            state.tab = RELAY_TAB
            val row = checkNotNull(state.relay.received)
            val root = state.relay.entries.first { it.eventId == row.rootEventId }
            if (state.listed(row) && state.listed(root)) {
                state.visit(root)
                val position = if (root == row) 0 else 1 + state.visibleReplies(root.id).orEmpty().indexOf(row)
                state.thread(root.id).requestScrollToItem(position)
                if (root == row) state.relay.timeline.requestScrollToItem(0)
            }
        } else addSample(state, sent)
        sending = false
        if (hasChangesSince(sent)) {
            failure = "已发送上一版，正在编辑的内容已保留"
            return
        }
        if (!DraftStore.write("feed", writers[author].handle, target.toString(), null)) {
            failure = "已发送，未能移除本地草稿"
            return
        }
        state.drafts.remove(target)
        state.toast.show(if (relay) "已独立验签 · ${state.relay.delivery?.summary.orEmpty()}" else "已添加到本地时间线")
        finish(state)
    }

    private suspend fun addSample(state: FeedState, sent: FeedDraft) {
        // The selected article can change while a saved reply sits in the
        // draft box. Only its original target determines the destination.
        val threadId = parent?.threadId ?: target
        val entry = Entry(state.nextLocal++, author, sent.text, attached = sent.files,
            threadId = threadId.takeIf { it != 0 }, parentId = parent?.id, mentions = sent.mentions)
        if (target == 0) state.notes.add(0, entry)
        else {
            state.loadThread(threadId)
            state.replies[threadId] = listOf(entry) + state.replies[threadId].orEmpty()
        }
    }
}

private val sources = listOf(
    PaneSuggestionSource('@', "作者", "people") { query ->
        delay(if (query == "l") 200 else 30)
        writers.filter { it.name.contains(query) || it.handle.contains(query, ignoreCase = true) }
            .map { PaneSuggestion(it.handle, it.name, "@${it.handle}", "@${it.name}") }
    },
    PaneSuggestionSource('#', "话题") { query ->
        listOf("山野日记", "暮色", "在路上", "声音地图").filter { query in it }
            .map { PaneSuggestion(it, it, insert = "#$it", reference = false) }
    }
)

@Composable
internal fun FeedOverlay(state: FeedState) {
    DisposableEffect(state) {
        val stop = KtPane.window.watchCloseRequests(onStatus = {
            if (KtPane.isDesktop && it !is DesktopResult.Ok) state.toast.show("窗口关闭保护不可用，请先保存草稿")
        }) {
            val editor = state.composer
            when {
                editor == null -> state.closeWindow = true
                editor.sending || editor.field.isPaneComposing -> editor.failure = "请先完成输入或发送"
                editor.dirty -> {
                    editor.closingWindow = true
                    editor.confirm = true
                }
                else -> state.closeWindow = true
            }
        }
        onDispose { stop() }
    }
    LaunchedEffect(state.closeWindow) {
        if (state.closeWindow && KtPane.window.destroy() !is DesktopResult.Ok) {
            state.toast.show("关闭失败，请稍后重试")
            state.closeWindow = false
        }
    }
    if (state.draftsOpen) PaneDialog("草稿箱", { state.draftsOpen = false },
        actions = { PaneButton("关闭") { state.draftsOpen = false } }) {
        if (state.drafts.isEmpty()) PaneText("这个身份暂无草稿")
        state.drafts.forEach { (_, draft) ->
            PaneListItem(if (draft.relayPost) "新动态 · 本机中继" else if (draft.parent == null) "新动态" else "回复 ${writers[draft.parent.author].name}",
                false, description = if (draft.sensitive) "敏感内容已隐藏" else draft.text.trim().replace('\n', ' ').take(60)) { state.edit(draft.parent, relayPost = draft.relayPost) }
        }
    }
    val emojiState = remember(state.account) { PaneEmojiState() }
    state.composer?.let { editor -> key(editor) { FeedComposeDialog(state, editor, emojiState) } }
    state.photo?.let { index ->
        PaneDialog("湖畔暮色", { state.photo = null }, actions = { PaneButton("关闭") { state.photo = null } }) {
            FeedArt(state, Entry(0, 0, "", image = index))
        }
    }
}

@Composable
private fun FeedComposeDialog(state: FeedState, editor: FeedEditor, emojiState: PaneEmojiState) {
    val c = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val title = if (editor.parent == null) "写动态" else "回复"
    val reduced = paneReduceMotion()
    var preview by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(false) }
    fun close() {
        if (emoji) emoji = false else editor.close(state)
    }
    val properties = DialogProperties(usePlatformDefaultWidth = false, scrimColor = Color.Black.copy(alpha = .67f),
        animateTransition = !reduced, dismissOnBackPress = false)
    Dialog(onDismissRequest = ::close, properties = properties) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(12.dp), contentAlignment = Alignment.Center) {
            val small = maxWidth < 470.dp
            val short = maxHeight < 450.dp
            val pickerWidth = minOf(364.dp, maxWidth)
            val pickerHeight = (maxHeight - 70.dp).coerceIn(90.dp, 416.dp)
            val inset = if (small) 10.dp else 20.dp
            Column(Modifier.widthIn(max = 672.dp).fillMaxWidth().height(minOf(670.dp, maxHeight))
                .clip(RoundedCornerShape(18.dp)).background(c.surface)
                .semantics { paneTitle = title }
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
                        close()
                        true
                    } else false
                }) {
                Row(Modifier.fillMaxWidth().height(if (short) 40.dp else 56.dp).padding(horizontal = inset),
                    verticalAlignment = Alignment.CenterVertically) {
                    PaneText(title, Modifier.weight(1f), size = 18.sp, weight = FontWeight.SemiBold)
                    PaneText(if (editor.isRelay) "本机中继 · ${state.relay.targets} 个目标" else "离线样例", color = c.muted, size = 12.sp)
                    PaneIconButton(PaneIcons.Close, "关闭编辑器") { close() }
                }
                FeedLine()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(inset),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    editor.parent?.let { QuotedNote(state, it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PaneButton("编辑", style = if (preview) PaneButtonStyle.Quiet else PaneButtonStyle.Secondary) { preview = false }
                        PaneButton("预览", style = if (!preview) PaneButtonStyle.Quiet else PaneButtonStyle.Secondary) { preview = true }
                        Spacer(Modifier.weight(1f))
                        FeedAvatar(state, editor.author, 28.dp, always = true, signed = editor.isRelay)
                        PaneText(writers[editor.author].name, Modifier.padding(start = 6.dp))
                    }
                    if (preview) FeedPreview(editor.field.text.toString(), editor.refs.items.toList())
                    else {
                        PaneComposer(state = editor.field, sources = sources, references = editor.refs,
                            modifier = Modifier.fillMaxWidth(), fieldModifier = Modifier.focusRequester(focus),
                            suggestionLeading = { item ->
                                if (item.source == "people") {
                                    val writer = writers.indexOfFirst { it.handle == item.id }
                                    if (writer >= 0) FeedAvatar(state, writer, 27.dp, signed = editor.isRelay)
                                }
                            },
                            minLines = 3, maxLines = 24,
                            placeholder = if (editor.parent == null) "写下动态，输入 @ 提及朋友" else "写下回复，输入 @ 提及朋友",
                            onSuggestionsVisible = { editor.suggestions = it })
                        LaunchedEffect(Unit) { withFrameNanos { }; focus.requestFocus() }
                    }
                    if (editor.isRelay) PaneSwitch(editor.sensitive, "标记为敏感内容", Modifier.fillMaxWidth()) {
                        editor.sensitive = it
                    }
                    editor.files.forEach { file ->
                        val failed = file in editor.invalid
                        PaneAttachment(file, detail = if (failed) "加载失败 · 点击重试" else "本地附件",
                            onRemove = { editor.files.remove(file); editor.invalid.remove(file) }) {
                            if (failed) {
                                editor.invalid.remove(file)
                                if (file !in samples) editor.files.remove(file)
                            } else if (file.endsWith(".png")) state.photo = samples.indexOf(file).coerceIn(0, 2)
                            else editor.failure = "徒步路线 · 松林 → 灯塔 → 旧码头"
                        }
                    }
                }
                if (editor.failure.isNotEmpty()) PaneText(editor.failure, Modifier.padding(horizontal = inset), c.danger, 12.sp)
                FeedLine()
                Row(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PaneIconButton(FeedGlyph.image, "添加示例附件", enabled = !editor.isRelay && samples.any { it !in editor.files }) {
                        val next = samples.first { it !in editor.files }
                        editor.files.add(next)
                        if (next.endsWith(".pdf")) editor.invalid.add(next)
                    }
                    val trigger = remember { FocusRequester() }
                    Box {
                        PaneIconButton(FeedGlyph.smile, "表情", Modifier.focusRequester(trigger)) { emoji = !emoji }
                        if (emoji) Popup(alignment = Alignment.BottomStart,
                            offset = IntOffset(0, with(androidx.compose.ui.platform.LocalDensity.current) { -41.dp.roundToPx() }),
                            properties = PopupProperties(focusable = true),
                            onDismissRequest = { emoji = false; trigger.requestFocus() }) {
                            val first = remember { FocusRequester() }
                            PaneCard(Modifier.widthIn(max = pickerWidth).heightIn(max = pickerHeight)
                                .focusRequester(first).focusable().onKeyEvent {
                                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                                    emoji = false
                                    trigger.requestFocus()
                                    true
                                } else false
                            }, 8.dp) {
                                PaneEmojiPicker(state = emojiState, selected = null) { symbol ->
                                    editor.field.edit {
                                        val start = selection.min
                                        replace(start, selection.max, symbol)
                                        selection = TextRange(start + symbol.length)
                                    }
                                    emoji = false
                                    if (!preview) focus.requestFocus()
                                    preview = false
                                }
                                LaunchedEffect(Unit) { first.requestFocus() }
                            }
                        }
                    }
                    PaneIconButton(if (editor.failNext) PaneIcons.Alert else PaneIcons.Filter, "模拟下次操作失败") {
                        editor.failNext = !editor.failNext
                        editor.failure = if (editor.failNext) "下次保存或发送会模拟失败" else ""
                    }
                    Spacer(Modifier.weight(1f))
                    if (!small) PaneText("提及 (${editor.refs.items.size})", Modifier.padding(end = 12.dp), c.muted)
                    PaneButton("取消", style = PaneButtonStyle.Quiet) { close() }
                    PaneButton(if (editor.sending) "发送中" else if (editor.parent == null) "发布" else "回复",
                        enabled = editor.field.text.isNotBlank() && !editor.sending && editor.invalid.isEmpty() && !editor.field.isPaneComposing) {
                        scope.launch { editor.send(state) }
                    }
                }
            }
        }
        val keep = remember { FocusRequester() }
        PaneDialog(editor.confirm, "保存为草稿？", editor::keepEditing,
            returnFocus = if (preview) null else focus, actions = {
                PaneButton("继续编辑", Modifier.focusRequester(keep), style = PaneButtonStyle.Secondary) { editor.keepEditing() }
                PaneButton("丢弃", style = PaneButtonStyle.Danger) { editor.finish(state) }
                PaneButton("保存") { editor.save(state) }
            }) {
                PaneText("尚有未保存的修改。可以从草稿箱继续编辑。")
                LaunchedEffect(editor.confirm) { if (editor.confirm) { withFrameNanos { }; keep.requestFocus() } }
        }
    }
}
