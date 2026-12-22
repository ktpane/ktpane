package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun ToolDot(tool: ChatTool) {
    val color = when {
        tool.failed -> chatColors.danger
        tool.milliseconds == null -> chatColors.accent
        else -> Color(0xff4abc91)
    }
    Spacer(Modifier.size(7.dp).background(color, CircleShape))
}

@Composable
internal fun ChatProcess(c: ChatSession, turn: ChatTurn, scope: CoroutineScope) {
    val colors = chatColors
    val summary = when {
        turn.stopped -> "已停止"
        turn === c.stream -> "正在生成"
        else -> "已完成，用时 ${turn.seconds} 秒"
    }
    val set: (Set<String>) -> Unit = {
        c.reading.pause()
        c.expanded = it
    }
    PaneTrace(listOf(turn), { it.id }, c.expanded, set,
        header = {
            PaneIcon(PaneIcons.Check, size = 15.dp, tint = colors.muted)
            PaneText(summary, size = 13.sp, color = colors.muted)
        }
    ) {
        PaneTrace(listOf(turn), { it.id + "/commands" }, c.expanded, set, Modifier.padding(start = 14.dp),
            header = {
                PaneIcon(PaneIcons.Document, size = 14.dp, tint = colors.muted)
                PaneText("执行了命令", size = 13.sp, color = colors.muted)
            }
        ) {
            PaneTrace(turn.tools, { it.id }, c.expanded, set, Modifier.padding(start = 12.dp),
                header = { tool ->
                    if (tool.child) PaneIcon(PaneIcons.ArrowDownRight, size = 14.dp, tint = colors.muted)
                    ToolDot(tool)
                    PaneText(tool.name, Modifier.weight(1f), size = 13.sp, maxLines = 1)
                    PaneText(tool.status, size = 12.sp, color = colors.muted)
                }
            ) { tool -> ChatToolDetails(c, turn, tool, scope) }
        }
    }
}

@Composable
private fun ChatToolDetails(c: ChatSession, turn: ChatTurn, tool: ChatTool, scope: CoroutineScope) {
    val focus = remember { FocusRequester() }
    val colors = chatColors
    LaunchedEffect(c.returnTo) {
        if (!c.trajectory && c.returnTo == tool.id) {
            c.returnTo = null
            focus.requestFocus()
        }
    }
    PaneCard(Modifier.fillMaxWidth(), padding = 10.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolDot(tool)
            PaneText("Notes", Modifier.weight(1f), size = 13.sp)
            PaneText(tool.duration, size = 12.sp, color = colors.muted)
            ChatAction("查看", Modifier.focusRequester(focus), icon = PaneIcons.ArrowUpRight, small = true) {
                c.currentTool = tool.id
                c.returnTo = tool.id
                c.inspect()
            }
        }
        Spacer(Modifier.height(6.dp))
        PaneCodeBlock(tool.command, language = if (tool.name == "自定义事件") "事件" else "命令", copyLabel = "复制")
        SelectionContainer {
            PaneText(tool.output.ifEmpty { "无输出" }, Modifier.padding(vertical = 8.dp),
                color = if (tool.failed) colors.danger else colors.muted, size = 13.sp)
        }
        if (tool.failed || tool.id.endsWith("/inspect")) {
            val add = tool.id.endsWith("/inspect")
            val id = if (add) turn.id + "/preflight" else tool.id + "/retry"
            if (turn.tools.none { it.id == id }) {
                ChatAction(if (add) "插入并行步骤" else "重试", icon = PaneIcons.Refresh, small = true) {
                    val next = ChatTool(id, if (add) "检查目录" else "重试格式检查",
                        if (add) "list Notes" else tool.command, "")
                    turn.tools.add(if (add) 0 else turn.tools.indexOf(tool) + 1, next)
                    scope.launch {
                        delay(720)
                        val index = turn.tools.indexOfFirst { it.id == id }
                        if (index >= 0) turn.tools[index] = next.copy(milliseconds = 720, output = "检查完成")
                    }
                }
            }
        }
    }
}

@Composable
internal fun ChatTrajectory(c: ChatSession) {
    val colors = chatColors
    if (c.messages.isEmpty()) {
        PaneText("发送消息后，在这里查看 Harness 事件。", Modifier.padding(20.dp), color = colors.muted)
        return
    }
    val selected = c.messages.indexOfFirst { t -> t.tools.any { it.id == c.currentTool } }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(selected) { if (selected >= 0) list.scrollToItem(selected) }
    PaneList(c.messages, { it.id }, Modifier.fillMaxSize().padding(horizontal = 16.dp), 10.dp, list) { turn ->
        PaneText("第 ${c.messages.indexOf(turn) + 1} 轮", Modifier.padding(top = 16.dp), weight = FontWeight.Medium)
        PaneText(turn.question, Modifier.padding(vertical = 6.dp), color = colors.muted, size = 13.sp, maxLines = 2)
        turn.receipt?.let { c.harness.runs[it.sequence] }?.let { StudioEvents(c, it) }
        turn.tools.forEach { tool ->
            val active = tool.id == c.currentTool
            Column(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                ChatAction("${tool.name}   ·   ${tool.duration}", Modifier.fillMaxWidth(),
                    selected = active, icon = if (tool.child) PaneIcons.ArrowDownRight else PaneIcons.Document) {
                    c.currentTool = tool.id
                }
                val fraction = (tool.milliseconds ?: 0) / (turn.tools.maxOf { it.milliseconds ?: 0 }.coerceAtLeast(1)).toFloat()
                Spacer(Modifier.fillMaxWidth(fraction).height(3.dp)
                    .background(if (active) Color(0xffea9b62) else colors.line, CircleShape))
            }
        }
    }
}

@Composable
internal fun ChatInspector(c: ChatSession) {
    val tool = c.messages.asSequence().flatMap { it.tools.asSequence() }.firstOrNull { it.id == c.currentTool } ?: return
    val colors = chatColors
    val sections = listOf("概述", "参数", "结果", "Schema", "计时")
    Column(Modifier.fillMaxSize().background(colors.canvas).padding(14.dp).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolDot(tool)
            PaneText(tool.name, Modifier.weight(1f), weight = FontWeight.SemiBold)
            PaneIconButton(PaneIcons.Close, "关闭工具检查器") { c.currentTool = null }
        }
        FlowRow(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            sections.forEachIndexed { index, title ->
                ChatAction(title, selected = index == c.inspector, small = true) { c.inspector = index }
            }
        }
        PaneSeparator()
        PaneText(tool.id, Modifier.padding(vertical = 14.dp), size = 12.sp, color = colors.muted)
        val value = when (c.inspector) {
            0 -> "${tool.status}\nNotes / 本地回放\n${tool.duration}"
            1 -> "command = ${tool.command}\nworkspace = Notes\nsource = replay"
            2 -> tool.output.ifEmpty { if (tool.milliseconds == null) "等待结果" else "无输出" }
            3 -> "command · String\nworkspace · String\nsource · String"
            else -> "工具耗时   ${tool.duration}"
        }
        SelectionContainer { PaneText(value) }
    }
}
