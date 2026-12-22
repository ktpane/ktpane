package dev.ktpane.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

internal enum class RelayPage { Inbox, Following, Bookmarks }
internal enum class NoteView(val label: String) { Posts("动态"), WithReplies("回复"), Mutual("与你") }

@Composable
internal fun NoteTabs(selected: NoteView, mutual: Boolean = false, onSelect: (NoteView) -> Unit) {
    val options = if (mutual) NoteView.entries else listOf(NoteView.Posts, NoteView.WithReplies)
    PaneTabs(options.map { it.label }, options.indexOf(selected), Modifier.fillMaxWidth().padding(8.dp)) {
        onSelect(options[it])
    }
}

internal data class FollowChange(val actor: String, val target: String, val following: Boolean, val previous: String?)

@Composable
internal fun FollowButton(state: FeedState, writer: Int) {
    val relay = state.relay
    if (relay.role != "writer" || writer == state.account || !relay.ready(state)) return
    val list = relay.follows(state)
    val target = writers[writer].handle
    PaneToggle("关注作者", target in list?.ids.orEmpty(), "已关注", "取消关注",
        busy = relay.saving == target, busyLabel = "同步中", enabled = !relay.busy && relay.saving == null) {
        val change = FollowChange(writers[state.account].handle, target, it, list?.id)
        relay.followError = ""
        if (list == null || !it) relay.followPrompt = change
        else state.scope.launch { relay.setFollow(state, change) }
    }
}

@Composable
internal fun FollowCount(state: FeedState) {
    val count = state.relay.follows(state)?.ids.orEmpty().size
    PaneButton("关注列表 · $count", enabled = state.relay.ready(state), style = PaneButtonStyle.Quiet) {
        state.relay.managingFollows = true
    }
}

@Composable
internal fun FollowDialogs(state: FeedState) {
    val relay = state.relay
    if (relay.role != "writer" || !relay.ready(state)) return
    val list = relay.follows(state)
    val request = relay.followPrompt
    val owner = writers[state.account].handle
    val c = LocalPaneColors.current
    val active = !relay.busy && relay.saving == null
    val failure = relay.followError
    if (request != null && request.actor == owner) {
        val close = { if (relay.saving == null) { relay.followPrompt = null; relay.followError = "" } }
        val changed = list?.id != request.previous
        val title = if (request.following) "创建关注列表" else "取消关注 @${request.target}？"
        PaneDialog(title, close, actions = {
            PaneButton("取消", enabled = active, style = PaneButtonStyle.Quiet, onClick = close)
            if (failure.isNotEmpty() || changed) {
                PaneButton("刷新关注", enabled = active) {
                    close()
                    state.scope.launch { relay.exchange(state) }
                }
            } else {
                PaneButton(if (request.following) "确认关注" else "确认取消关注", enabled = active,
                    style = if (request.following) PaneButtonStyle.Primary else PaneButtonStyle.Danger) {
                    state.scope.launch { relay.setFollow(state, request) }
                }
            }
        }) {
            PaneText(when {
                changed -> "名单已改变，请刷新后重新确认。"
                failure.isNotEmpty() -> failure
                request.following -> "未读到 @$owner 的关注列表。要新建一份并关注 @${request.target} 吗？名单对本机测试中继公开。"
                else -> "@${request.target} 的动态将从 @$owner 的关注页移除。"
            })
        }
    } else if (failure.isNotEmpty()) {
        PaneAlertDialog(true, "关注列表", failure, { relay.followError = "" }, confirmLabel = "刷新中继") {
            relay.followError = ""
            state.scope.launch { relay.exchange(state) }
        }
    } else if (relay.managingFollows) {
        val close = { relay.managingFollows = false }
        PaneDialog("关注列表 · @$owner", close, actions = { PaneButton("完成", onClick = close) }) {
            val handles = list?.ids.orEmpty()
            if (handles.isEmpty()) PaneText("还没有关注任何人", color = c.muted)
            for (handle in handles) key(handle) {
                val index = writers.indexOfFirst { it.handle == handle }
                if (index >= 0) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).semantics { contentDescription = "查看关注作者 @$handle" }
                        .clickable(role = Role.Button, enabled = active) {
                            close()
                            state.profile = Profile(index, "follows")
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FeedAvatar(state, index, 34.dp)
                        Column(Modifier.weight(1f)) {
                            PaneText(writers[index].name, weight = FontWeight.SemiBold, maxLines = 1)
                            PaneText("@$handle", color = c.muted, size = 12.sp, maxLines = 1)
                        }
                    }
                    FollowButton(state, index)
                }
            }
        }
    }
}
