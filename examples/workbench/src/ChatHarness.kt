@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.PaneHostStream
import dev.ktpane.ui.*
import kotlin.js.Promise
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// A browser or the older, request-only host has no SDK channel. Never fabricate a reply.
internal fun hasHarnessBridge(): Boolean = js("typeof globalThis.__TAURI__?.core?.Channel === 'function'")

private external interface EventWire : JsAny {
    val seq: Int
    val kind: String
}

private external interface RunWire : JsAny {
    val sequence: Int
    val messageId: String
    val session: String
    val revision: Int
    val stage: String
    val issue: String
    val remoteId: String
    val model: String
    val policy: String
    val matched: Boolean
    val requests: Int
    val history: Int
    val resumed: Boolean
    val running: Boolean
    val idle: Boolean
    val events: JsArray<EventWire>
    val early: Int
    val answer: String
    val previousSeq: JsNumber?
}

internal data class StudioEvent(val seq: Int, val kind: String)

internal data class StudioRun(
    val sequence: Int, val messageId: String, val session: String, val revision: Int,
    val stage: String, val issue: String, val remoteId: String, val model: String, val policy: String,
    val matched: Boolean, val requests: Int, val history: Int, val resumed: Boolean,
    val running: Boolean, val idle: Boolean, val events: List<StudioEvent>, val early: Int, val answer: String, val previousSeq: Int?,
) {
    val active get() = stage in listOf("starting", "dispatching", "accepted")
    val label get() = when (stage) {
        "starting" -> if (resumed) "恢复 Harness 会话…" else "启动 Harness…"
        "dispatching", "accepted" -> when {
            idle -> "正在核对结果…"
            running -> "Harness 正在运行…"
            stage == "dispatching" -> "提交给 Harness…"
            else -> "Harness 已接受"
        }
        "completed" -> if (remoteId.startsWith("cmd-")) "命令已完成" else "已收到回答"
        "failed" -> when (issue) {
            "unavailable" -> "未找到 macOS 版 DeepSeek Harness"
            "version" -> "Harness SDK 版本不兼容"
            "workspace" -> "工作目录与隔离目录不符"
            "timeout" -> "启动超时，尚未投递"
            else -> "启动失败 · $issue"
        }
        else -> "结果未知 · 未重发 · $issue"
    }
}

private fun RunWire.decode(): StudioRun {
    val frames = List(events.length) { i -> events[i]!!.let { StudioEvent(it.seq, it.kind) } }
    require(revision > 0 && sequence > 0 && frames.zipWithNext().all { (a,b) -> a.seq + 1 == b.seq })
    return StudioRun(sequence, messageId, session, revision, stage, issue, remoteId, model, policy,
        matched, requests, history, resumed, running, idle, frames, early, answer, previousSeq?.toInt())
}

private fun parseRun(raw: String): RunWire = js("JSON.parse(raw)")
private fun readRuns(): Promise<JsArray<RunWire>> = js("globalThis.__TAURI__.core.invoke('studio_runs')")
private fun startRun(sequence: Int, messageId: String): Promise<RunWire> = js("""
    globalThis.__TAURI__.core.invoke('studio_start', {sequence, messageId})
""")
private fun nextGeneration(): Int = js("crypto.getRandomValues(new Uint32Array(1))[0] & 2147483647")

/** Authoritative snapshots with per-operation revisions, not a second dsh event counter. */
internal class StudioHarness(private val c: ChatSession) {
    private val serial = Mutex()
    private val queued = mutableStateListOf<Int>()
    val runs = mutableStateMapOf<Int, StudioRun>()
    var channelUpdates by mutableIntStateOf(0)
        private set

    fun pending(sequence: Int) = sequence in queued

    fun apply(row: StudioRun, channel: Boolean = false) {
        if (row.session != c.id) return
        val receipt = c.host.items.firstOrNull { it.sequence == row.sequence } ?: return
        if (receipt.request.messageId != row.messageId || (runs[row.sequence]?.revision ?: 0) >= row.revision) return
        runs[row.sequence] = row
        if (channel) channelUpdates++
    }

    fun dispatch(scope: CoroutineScope, item: StudioReceipt) {
        if (!hasHarnessBridge() || item.sequence in queued || runs.containsKey(item.sequence)) return
        queued.add(item.sequence)
        scope.launch {
            try {
                serial.withLock {
                    val result = startRun(item.sequence, item.request.messageId).await()
                    apply(result.decode())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                c.host.status = "Harness 未确认，请刷新收件箱核对记录"
            } finally {
                queued.remove(item.sequence)
            }
        }
    }
}

internal suspend fun restoreStudioRuns(sessions: List<ChatSession>) {
    if (!hasHarnessBridge()) return
    val rows = readRuns().await()
    for (i in 0 until rows.length) {
        val row = rows[i]!!.decode()
        sessions.firstOrNull { it.id == row.session }?.harness?.apply(row)
    }
}

@Composable
internal fun ObserveStudioRuns(sessions: List<ChatSession>) {
    if (!hasHarnessBridge()) return
    DisposableEffect(sessions) {
        val stream = PaneHostStream("studio", nextGeneration(),
            decode = { parseRun(it).decode() },
            receive = { row -> sessions.firstOrNull { it.id == row.session }?.harness?.apply(row, channel = true) },
            failure = { sessions.forEach { it.host.status = "实时状态已断开，可刷新收件箱" } })
        stream.open("studio_watch", "studio_unwatch")
        onDispose { stream.cancel() }
    }
}

@Composable
internal fun StudioAnswer(c: ChatSession, turn: ChatTurn, item: StudioReceipt) {
    val run = c.harness.runs[item.sequence]
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (run?.active == true) PaneSpinner("", size = 14.dp)
        val color = when (run?.stage) {
            "failed", "unknown" -> chatColors.danger
            "completed" -> chatColors.accent
            else -> chatColors.muted
        }
        val status = run?.label ?: if (c.harness.pending(item.sequence)) "等待运行…" else "仅本机收件"
        PaneText(status, Modifier.weight(1f), size = 13.sp, color = color)
        ChatAction("收件 #${item.sequence}", icon = PaneIcons.Inbox, small = true) {
            c.host.selected = item
            c.host.inspecting = true
        }
    }
    if (run == null && !c.harness.pending(item.sequence) && item.sequence == c.host.items.lastOrNull()?.sequence) {
        val scope = rememberCoroutineScope()
        ChatAction("交给本机 Harness", icon = PaneIcons.ArrowUpRight, small = true) {
            c.harness.dispatch(scope, item)
        }
    }
    if (run != null && run.answer.isNotBlank()) {
        Spacer(Modifier.height(6.dp))
        PaneMarkdown(text = run.answer, modifier = Modifier.fillMaxWidth(), documentKey = turn.id)
    }
}

@Composable
internal fun StudioRunDetails(run: StudioRun) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaneText(run.label + if (run.resumed) "  ·  已恢复会话" else "", color = chatColors.accent, size = 13.sp)
        PaneText("Notes  /  ${run.session}    ·    SDK 沙箱 ${run.policy.ifBlank { "待确认" }}", size = 13.sp)
        if (run.model.isNotEmpty()) PaneText("提供方收到 ${run.model}  ·  ${run.history} 条上下文消息", size = 13.sp)
        if (run.remoteId.isNotEmpty()) PaneText(run.remoteId, size = 12.sp, color = chatColors.muted)
        val matching = if (run.matched) "  ·  正文与文件一致" else ""
        PaneText("本机请求 ${run.requests} 次$matching  ·  回执前 ${run.early} 个事件", size = 12.sp)
    }
}

@Composable
internal fun StudioEvents(c: ChatSession, run: StudioRun) {
    val colors = chatColors
    val key = "protocol/${run.messageId}"
    val start = run.events.firstOrNull()?.seq
    PaneCard(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 10.dp), 14.dp) {
        StudioRunDetails(run)
        if (start != null && run.previousSeq != null && start > run.previousSeq + 1) {
            PaneText("上轮止于 ${run.previousSeq}，本轮从 $start 开始。中间事件未重放。",
                color = colors.muted, size = 12.sp)
        }
        if (run.events.isNotEmpty()) {
            PaneSeparator(Modifier.padding(vertical = 6.dp))
            PaneTrace(listOf(run), { key }, if (key in c.expanded) emptySet() else setOf(key),
                { opened -> c.expanded = if (key in opened) c.expanded - key else c.expanded + key },
                header = {
                    PaneIcon(PaneIcons.Document, size = 14.dp, tint = colors.muted)
                    PaneText("协议事件", Modifier.weight(1f), size = 13.sp)
                    PaneText("${run.events.size} 条", size = 12.sp, color = colors.muted)
                }
            ) {
                SelectionContainer {
                    Column(Modifier.fillMaxWidth()) {
                        for ((index, frame) in run.events.withIndex()) {
                            val keyEvent = frame.kind in listOf("turn/start", "turn/end", "assistant/message",
                                "command/run", "command/done")
                            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                PaneText(frame.seq.toString(), Modifier.width(46.dp), color = colors.muted, size = 12.sp)
                                Spacer(Modifier.size(6.dp).background(if (keyEvent) colors.accent else colors.line, CircleShape))
                                PaneText(frame.kind, Modifier.weight(1f).padding(start = 12.dp), size = 13.sp,
                                    color = if (keyEvent) colors.ink else colors.muted)
                                if (index == 0 || index == run.early) {
                                    PaneText(if (index < run.early) "回执前" else "回执后",
                                        color = colors.muted, size = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
