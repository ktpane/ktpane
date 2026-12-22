package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.*

@Composable
internal fun StudioInbox(c: ChatSession, scope: CoroutineScope) {
    val host = c.host
    val colors = chatColors
    val trigger = remember { FocusRequester() }
    val close = { host.inspecting = false }
    var refreshing by remember { mutableStateOf(false) }
    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                host.merge(studioReceipts())
                restoreStudioRuns(listOf(c))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                host.status = "读取收件箱失败，请重试"
            } finally {
                refreshing = false
            }
        }
    }
    ChatAction("收件箱", Modifier.focusRequester(trigger), icon = PaneIcons.Inbox, small = true) {
        host.selected = null
        host.inspecting = true
        refresh()
    }
    PaneDialog(host.inspecting, "宿主收件箱", close, returnFocus = trigger, actions = {
        PaneButton("刷新", enabled = !refreshing, style = PaneButtonStyle.Secondary) { refresh() }
        PaneButton("完成", onClick = close)
    }) {
        PaneText("Notes  /  ${c.title}", weight = FontWeight.Medium)
        PaneText("记录仅在本机明文保存。模型指回环测试路由，权限选项只作记录。仅允许示例文件，禁止执行工具。",
            Modifier.padding(vertical = 8.dp), color = colors.muted, size = 13.sp)
        PaneText("下一条消息", size = 13.sp, color = colors.muted)
        PaneRadioGroup(listOf("正常", "延迟 3 秒", "拒收一次"), host.mode, Modifier.padding(vertical = 8.dp)) {
            host.mode = it
            host.status = ""
            c.notice = ""
        }
        PaneSeparator()
        if (host.status.isNotBlank()) PaneText(host.status, Modifier.padding(top = 8.dp), color = colors.accent, size = 13.sp)
        val row = host.selected ?: host.items.lastOrNull()
        if (row == null) {
            PaneText(if (refreshing) "正在读取…" else "暂无收件。输入 @Notes，选中第二份同名文件后发送。",
                Modifier.padding(top = 12.dp), color = colors.muted)
        } else {
            val request = row.request
            val doc = request.document
            val index = host.items.indexOf(row)
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                if (index > 0) ChatAction("上一条", small = true) { host.selected = host.items[index - 1] }
                if (index + 1 < host.items.size) ChatAction("下一条", small = true) { host.selected = host.items[index + 1] }
                Spacer(Modifier.weight(1f))
                PaneButton("验证去重", enabled = !host.working, style = PaneButtonStyle.Secondary) {
                    host.send(scope, row)
                }
            }
            PaneText("收件 #${row.sequence}    ·    ${index + 1} / ${host.items.size}", weight = FontWeight.Medium)
            c.harness.runs[row.sequence]?.let { StudioRunDetails(it) }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneText("${request.session}  ·  修订 ${doc.revision}  ·  选区 ${doc.selection.start}–${doc.selection.end}",
                        color = colors.muted, size = 12.sp)
                    PaneText(request.messageId, color = colors.muted, size = 12.sp)
                    PaneText("${chatModels[request.model]}   /   ${chatAccess[request.permission]}", size = 13.sp)
                    PaneText(doc.text)
                    for (ref in doc.references) {
                        PaneText("${ref.source}  ·  ${ref.id}   [${ref.start}, ${ref.end})", size = 13.sp, color = colors.accent)
                    }
                    for (file in row.files) {
                        PaneText("${file.id}   ·   ${file.bytes} B", size = 13.sp)
                        PaneText(file.content, color = colors.muted, size = 13.sp)
                    }
                }
            }
        }
    }
}
