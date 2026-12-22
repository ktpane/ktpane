package dev.ktpane.app

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import dev.ktpane.sdk.PaneDecision
import dev.ktpane.ui.*
import kotlinx.coroutines.*

internal data class ChatTool(
    val id: String,
    val name: String,
    val command: String,
    val output: String,
    val milliseconds: Int? = null,
    val failed: Boolean = false,
    val child: Boolean = false,
) {
    val status get() = when {
        failed -> "失败"
        milliseconds == null -> "运行中"
        else -> "已完成"
    }
    val duration get() = milliseconds?.let { "$it ms" } ?: "等待结果"
}

private val checks = listOf(
    "打开文稿" to "从最近使用列表选择工作笔记，标题和状态栏应同时更新。回到目录后再打开同一份文稿，核对光标所在行。",
    "并排阅读" to "从左侧切换两次文稿，右侧继续保留当前选区。拖动分隔线，正在阅读的段落仍然可见。",
    "输入中文" to "在行末按回车，逐字输入拼音并选词。确认首字母保留，候选窗贴近新的插入位置。",
    "切换主题" to "切至浅色再回来，检查代码、引用和选中内容的对比度，确认画布没有闪白。",
    "恢复草稿" to "写下一句未完成的文字并切到另一个会话。返回时，刚才的内容和插入点都应恢复。",
    "调整窗口" to "收起侧栏并缩小窗口，确认底部操作区仍然可用，正文重新换行后没有移出视口。",
    "补充引用" to "输入 @ 并选择同名目录下的一份笔记。使用方向键检查候选和正文的焦点归属。",
    "复制片段" to "选取一段带有标签的文本并复制。粘贴到另一份笔记中，核对换行、标点和标签。",
    "追加日志" to "将输出横向滚到长行中部，再加载一批记录，检查滚动位置和行高是否稳定。",
    "查看轨迹" to "进入工具的参数页，检查调用来源和作用范围。返回对话，确认原来的详情仍然展开。"
)

/** One answer, one stable message key. Event boundaries are independent of rendering frames. */
internal val chatFixture = buildString {
    append("这份清单按使用环境分成四组。每一项都可以在本地副本中复现。\n")
    listOf("标准窗口", "双栏工作区", "紧凑窗口", "高倍缩放").forEachIndexed { group, environment ->
        append("\n$environment\n")
        checks.forEachIndexed { i, (title, text) ->
            append("\n${group * checks.size + i + 1}. $title · $text\n")
        }
    }
    append("\n共 40 项检查。保留每次复测的窗口尺寸和当前文稿，便于对照。")
}

private fun restoreDraft(id: String, saved: String): StudioRequest? {
    if (saved.startsWith("{")) return parseStudioDraft(id, saved)
    // Read alpha.1's tab-separated references; newly saved drafts are typed JSON.
    val lines = saved.split('\n')
    val header = lines.first().split(' ')
    val count = header.getOrNull(2)?.toIntOrNull()
    if (count == null || count !in 0 until lines.lastIndex) return null
    val text = lines.drop(count + 1).joinToString("\n")
    fun pos(n: Int) = (header[n].toIntOrNull() ?: 0).coerceIn(0, text.length)
    val refs = lines.drop(1).take(count).mapNotNull { row ->
        val parts = row.split('\t', limit = 3)
        val start = parts.first().toIntOrNull() ?: return@mapNotNull null
        if (parts.size != 3 || start < 0 || !text.startsWith(parts[2], start)) null
        else PaneReference(parts[1], parts[2], start, if (parts[1].startsWith("session-")) "session" else "file")
    }
    return StudioRequest(id, PaneEditorSnapshot(text, TextRange(pos(0), pos(1)), refs, 1), 0, 1)
}

internal class ChatTurn(
    val id: String, val question: String, initial: String = "", val usage: Int? = null,
    val code: Boolean = false, val seconds: Int = 10, val receipt: StudioReceipt? = null,
) {
    var body by mutableStateOf(initial)
    var stopped by mutableStateOf(false)
    val horizontal = ScrollState(0)
    val vertical = ScrollState(0)
    var appended by mutableIntStateOf(0)
    val tools = if (receipt != null) mutableStateListOf<ChatTool>() else mutableStateListOf(
        ChatTool("$id/inspect", "运行命令", "ls -A Notes", "App\nShared\nREADME.md", 34),
        ChatTool("$id/empty", "读取输出", "ls -A Notes/empty", "", 16, child = true),
        ChatTool("$id/format", "检查格式", "format · --check", "缺少配置，稍后可重试", 43, failed = true),
        ChatTool("$id/unknown", "自定义事件", "local.metrics", "收到离线样本，暂未注册专用视图", 12),
    )
    val command get() = buildString {
        append("ktpane dev --fast    # Notes · 编辑器布局检查，记录侧栏宽度、焦点、窗口尺寸以及每一轮输入后的当前文稿标识和阅读位置")
        repeat(appended) { append("\n${it+1}    Notes.kt    1280 × 820    paragraph = ${it+2}") }
    }
}

private fun samples(prefix: String, title: String) = listOf(
    ChatTurn("$prefix/1", "怎样验证$title？请给出一份可复现的本地清单。", chatFixture, 0, true),
    ChatTurn("$prefix/2", "先看一下 Notes 的目录结构，再帮我整理最重要的几项。", """
        目录里有 App、Shared 和一份 README。先从这三个动作开始，能覆盖最容易丢失的状态。

        1. 打开两份同名笔记，分别写下不同的段落。
        2. 收起侧栏，缩小窗口，再切回原来的笔记。
        3. 在新行输入中文，检查插入点、选区和阅读位置。

        还可以从工具详情进入轨迹，核对每次调用的参数和耗时。
    """.trimIndent(), 846, seconds = 10)
)

internal class ChatSession(val id: String, val title: String, sample: Boolean = true) {
    private val saved = DraftStore.read("harness", "local", id)
    private val restored = saved?.let { runCatching { restoreDraft(id, it) }.getOrNull() }
    val editor = TextFieldState(restored?.document?.text.orEmpty(), restored?.document?.selection ?: TextRange.Zero)
    val references = PaneReferences(restored?.document?.references.orEmpty())
    val messages = mutableStateListOf<ChatTurn>().apply { if (sample) addAll(samples(id, title)) }
    val list = LazyListState()
    val reading = PaneReadingState()
    var expanded by mutableStateOf(emptySet<String>())
    var returnTo by mutableStateOf<String?>(null)
    var returnAnchor by mutableStateOf<PaneReadingAnchor?>(null)
    fun inspect() {
        if (!trajectory) returnAnchor = list.readingAnchor()
        trajectory = true
    }
    var currentTool by mutableStateOf<String?>(null)
    var trajectory by mutableStateOf(false)
    var inspector by mutableStateOf(0)
    var permission by mutableIntStateOf(restored?.permission ?: 1)
    var model by mutableIntStateOf(restored?.model ?: 0)
    val harness = StudioHarness(this)
    val host = StudioHost(this, restored, saved.takeIf { restored == null })
    var stream by mutableStateOf<ChatTurn?>(null)
    var progress by mutableIntStateOf(0)
    private var output: Job? = null
    private var expiry: Job? = null
    private var generation = 0
    private var serial = messages.size
    var pending by mutableStateOf<PaneDecision?>(null)
        private set
    var waiting by mutableStateOf(false)
        private set
    var decisionCount by mutableIntStateOf(0)
        private set
    var notice by mutableStateOf("")
    var restoreFocus by mutableIntStateOf(0)
    var error by mutableStateOf(false)

    fun play(scope: CoroutineScope, question: String) {
        if (stream != null || pending != null || waiting || question.isBlank()) return
        val turn = ChatTurn("$id/${++serial}", question)
        trajectory = false
        messages.add(turn)
        stream = turn
        progress = 0
        notice = ""
        host.status = ""
        output = scope.launch {
            val received = StringBuilder()
            repeat(250) {
                delay(24)
                repeat(4) {
                    val start = chatFixture.length * progress / 1000
                    progress++
                    received.append(chatFixture.substring(start, chatFixture.length * progress / 1000))
                }
                turn.body = received.toString()
            }
            check(turn.body == chatFixture)
            stream = null
        }
    }

    fun stop() {
        output?.cancel()
        stream?.stopped = true
        stream = null
    }

    fun ask(scope: CoroutineScope) {
        if (waiting) return
        val current = ++generation
        expiry?.cancel()
        pending?.invalidate()
        pending = null
        waiting = true
        trajectory = false
        notice = ""
        host.status = ""
        scope.launch {
            try {
                val result = replayDecision(id, "approval-$current", "preview-note", current)
                if (generation == current) {
                    pending = result
                    // A route change must never prolong a permission request.
                    expiry = scope.launch {
                        delay(60_000)
                        resolve(result, null, "请求超时")
                    }
                } else result.invalidate()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation == current) notice = "请求不可用，未获准"
            } finally {
                if (generation == current) waiting = false
            }
        }
    }

    fun resolve(request: PaneDecision, allowed: Boolean?, reason: String = "") {
        if (pending !== request) return
        expiry?.cancel()
        notice = when {
            allowed == null -> {
                request.invalidate()
                "$reason · 未获准"
            }
            request.decide(allowed) -> {
                decisionCount++
                if (allowed) "允许一次 · 仅记录决定" else "已拒绝 · 仅记录决定"
            }
            else -> "请求已失效 · 未获准"
        }
        pending = null
        restoreFocus++
    }

    fun disconnect(reason: String) {
        generation++
        waiting = false
        pending?.let { resolve(it, null, reason) }
    }
}
