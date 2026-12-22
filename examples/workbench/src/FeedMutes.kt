package dev.ktpane.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.layout.*
import androidx.compose.ui.semantics.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

internal enum class MuteMode(val key: String) { Public("public"), Private("private"), Remove("remove") }
internal data class MuteRevision(
    val id: String, val created: Double, val targets: Map<String, MuteMode>,
    val privateWords: List<String>, val publicWords: List<String>,
) {
    val allWords = (privateWords + publicWords).toSet()
    fun words(hidden: Boolean) = if (hidden) privateWords else publicWords
}
internal data class WordChange(
    val owner: String, val word: String, val hidden: Boolean, val add: Boolean, val previous: String?,
)
internal data class MuteChange(val owner: String, val target: String, val mode: MuteMode, val previous: String?)

private fun FeedState.requestMute(target: String, mode: MuteMode) {
    val change = MuteChange(writers[account].handle, target, mode, relay.mutes(this)?.id)
    relay.muteError = ""
    if (mode == MuteMode.Public || change.previous == null) relay.mutePrompt = change
    else scope.launch { relay.changeMute(this@requestMute, change) }
}

@Composable
internal fun AuthorActions(state: FeedState, writer: Int, postId: Int? = null) {
    val relay = state.relay
    if (relay.role != "writer" || !relay.ready(state)) return
    val handle = writers[writer].handle
    val mode = relay.mutes(state)?.targets?.get(handle)
    if (writer == state.account) {
        if (postId == null) PaneButton("屏蔽列表", style = PaneButtonStyle.Quiet) {
            relay.muteError = ""
            relay.managingMutes = true
        }
        return
    }
    val context = if (postId == null) "作者 @$handle" else "动态 $postId"
    val options = if (mode == null) listOf("私密屏蔽", "公开屏蔽") else listOf("解除屏蔽")
    PaneIconMenu(FeedGlyph.more, "$context 的更多操作", options, enabled = !relay.busy && !relay.changingMute,
        groups = mapOf(0 to "@$handle"), icons = if (mode == null) mapOf(0 to FeedGlyph.lock, 1 to PaneIcons.People)
            else mapOf(0 to FeedGlyph.eye), danger = if (mode == null) setOf(1) else emptySet()) {
        state.requestMute(handle, when {
            mode != null -> MuteMode.Remove
            it == 0 -> MuteMode.Private
            else -> MuteMode.Public
        })
    }
}

@Composable
internal fun MuteDialogs(state: FeedState) {
    val relay = state.relay
    if (relay.role != "writer" || !relay.ready(state)) return
    val c = LocalPaneColors.current
    val revision = relay.mutes(state)
    val request = relay.mutePrompt
    val enabled = !relay.busy && !relay.changingMute
    val failure = relay.muteError
    if (request != null && request.owner == writers[state.account].handle) {
        val public = request.mode == MuteMode.Public
        val action = if (public) "公开屏蔽" else "私密屏蔽"
        val dismiss = { if (!relay.changingMute) { relay.mutePrompt = null; relay.muteError = "" } }
        PaneDialog("$action @${request.target}", dismiss, actions = {
            PaneButton("取消", enabled = !relay.changingMute, style = PaneButtonStyle.Quiet, onClick = dismiss)
            PaneButton(if (relay.changingMute) "提交中…" else "确认$action", enabled = enabled && request.previous == revision?.id,
                style = if (public) PaneButtonStyle.Danger else PaneButtonStyle.Primary) {
                state.scope.launch { relay.changeMute(state, request) }
            }
        }) {
            if (request.previous == null) PaneText("没有读到已有列表。创建新列表可能覆盖未同步的屏蔽记录。如有疑问，请取消并刷新中继。",
                Modifier.padding(bottom = 10.dp))
            PaneText(if (public) "四个本机中继的读者都能看到这位用户的公钥。转为私密也无法撤回先前已公开的记录。"
                else "仅在本机中继保存加密后的屏蔽名单。切换身份后将使用另一份名单。", color = c.muted)
            if (failure.isNotBlank() || request.previous != revision?.id)
                PaneText(failure.ifBlank { "列表已更新，请取消后重新操作" }, color = c.danger)
        }
    } else if (relay.managingMutes) {
        val close = { if (!relay.changingMute) { relay.managingMutes = false; relay.muteError = "" } }
        PaneDialog("屏蔽列表 · @${writers[state.account].handle}", close,
            actions = { PaneButton("完成", enabled = !relay.changingMute, onClick = close) }) {
            val targets = revision?.targets.orEmpty()
            if (targets.isEmpty()) PaneText("尚未屏蔽任何人", color = c.muted)
            for ((handle, mode) in targets) key(handle) {
                val private = mode == MuteMode.Private
                val index = writers.indexOfFirst { it.handle == handle }
                if (index >= 0) {
                    Row(Modifier.fillMaxWidth().semantics { contentDescription = "查看屏蔽作者 @$handle" }
                        .clickable(enabled = enabled, role = Role.Button) {
                            close()
                            state.profile = Profile(index, "mutes")
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Portrait(index, 34.dp)
                        Column(Modifier.weight(1f)) {
                            PaneText(writers[index].name, weight = FontWeight.SemiBold)
                            PaneText("@$handle", color = c.muted, size = 12.sp)
                        }
                        PaneBadge(if (private) "私密" else "公开")
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaneButton(if (private) "转为公开" else "转为私密", Modifier.weight(1f), enabled, PaneButtonStyle.Secondary) {
                            state.requestMute(handle, if (private) MuteMode.Public else MuteMode.Private)
                        }
                        PaneButton("解除屏蔽", Modifier.weight(1f), enabled, PaneButtonStyle.Quiet) {
                            state.requestMute(handle, MuteMode.Remove)
                        }
                    }
                    PaneSeparator()
                }
            }
            if (failure.isNotBlank()) PaneText(failure, color = c.danger)
        }
    } else if (failure.isNotBlank()) {
        PaneAlertDialog(true, "屏蔽列表", failure, { relay.muteError = "" }, confirmLabel = "刷新中继") {
            relay.muteError = ""
            state.scope.launch { relay.exchange(state) }
        }
    }
}

@Composable
internal fun WordPreferences(state: FeedState) {
    val c = LocalPaneColors.current
    val relay = state.relay
    val owner = writers[state.account].handle
    val list = relay.mutes(state)
    val writable = relay.role == "writer" && relay.ready(state)
    val privateDraft = remember { TextFieldState() }
    val publicDraft = remember { TextFieldState() }
    var confirm by remember { mutableStateOf<WordChange?>(null) }
    var sending by remember { mutableStateOf<WordChange?>(null) }
    var failure by remember { mutableStateOf<WordChange?>(null) }
    fun submit(request: WordChange) {
        if (!writable || relay.changingMute || sending != null) return
        val draft = if (request.hidden) privateDraft else publicDraft
        val submitted = draft.text.toString()
        sending = request
        confirm = null
        failure = null
        state.scope.launch {
            try {
                if (!relay.changeWord(state, request)) failure = request
                else if (request.add && draft.text.toString() == submitted) draft.edit { replace(0, length, "") }
            } finally {
                sending = null
            }
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("屏蔽词", weight = FontWeight.SemiBold)
        PaneText(if (writable) "只对 @$owner 生效。正文包含任一词组就隐藏，包括自己的动态。"
            else "请先切换到可签名的本机身份。", color = c.muted, size = 12.sp)
        for (hidden in listOf(true, false)) key(hidden) {
            val title = if (hidden) "私密" else "公开"
            PaneText(if (hidden) "私密 · 加密保存" else "公开 · 本机中继的读者都可见", size = 13.sp,
                color = if (hidden) c.muted else c.danger)
            PaneTagInput(list?.words(hidden).orEmpty(), if (hidden) privateDraft else publicDraft,
                enabled = writable && !relay.busy && !relay.changingMute && confirm == null && sending == null,
                busy = sending?.hidden == hidden,
                placeholder = "${title}屏蔽词", addLabel = "添加${title}屏蔽词", removeLabel = "移除${title}屏蔽词",
                onAdd = { text ->
                    val request = WordChange(owner, text.lowercase(), hidden, true, list?.id)
                    if (list == null) confirm = request else submit(request)
                }, onRemove = { word -> submit(WordChange(owner, word, hidden, false, list?.id)) })
            confirm?.takeIf { it.hidden == hidden }?.let { request ->
                PaneText("未读到已有名单，创建新名单可能覆盖未同步的屏蔽记录。", size = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneButton("取消创建", style = PaneButtonStyle.Quiet) { confirm = null }
                    PaneButton("创建屏蔽列表", enabled = request.previous == list?.id) { submit(request) }
                }
            }
            if (failure?.hidden == hidden) {
                PaneText("未确认屏蔽词变更。可刷新中继后重试，草稿已保留。", color = c.danger, size = 12.sp)
                PaneButton("刷新屏蔽词", enabled = !relay.busy, style = PaneButtonStyle.Quiet) {
                    state.scope.launch { if (relay.exchange(state)) failure = null }
                }
            }
        }
        PaneSeparator()
    }
}
