@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.*

internal val chatColors @Composable get() = LocalPaneColors.current

// No editor content or executable commands are exposed to the browser tests.
private fun observeChat(read: () -> String): () -> Unit = js("""
    (() => {
        globalThis.ktpaneChat = () => JSON.parse(read())
        return () => { delete globalThis.ktpaneChat }
    })()
""")

@Composable
private fun ChatMeasurements(c: ChatSession, ready: Boolean) {
    val density = LocalDensity.current.density
    DisposableEffect(c, density, ready) {
        val remove = observeChat {
            val view = c.list.layoutInfo
            val anchor = c.list.readingAnchor()
            val tail = view.visibleItemsInfo.lastOrNull()?.takeIf { it.index == c.messages.lastIndex }
            val gap = tail?.let { (it.offset + it.size - view.viewportEndOffset) / density }
            val code = c.messages.firstOrNull { it.code }
            val active = c.pending
            """{"anchor":"${anchor?.key}","offset":${anchor?.offset?.div(density)},"bottom":$gap,
                "viewport":${view.viewportEndOffset / density},"height":${tail?.size?.div(density)},
                "loaded":$ready,"answered":${c.harness.runs.values.count { it.stage == "completed" }},
                "updates":${c.harness.channelUpdates},"current":${c.progress},"follow":${c.reading.following},"steps":${c.messages.size},
                "verified":${c.progress == 1000 && c.messages.lastOrNull()?.body == chatFixture},
                "codeX":${code?.horizontal?.value?.div(density)},"lines":${code?.appended},
                "expanded":${c.expanded.size},"tab":${c.inspector},"trajectory":${c.trajectory},
                "request":${active?.generation},"decisions":${c.decisionCount},
                "selection":[${c.editor.selection.start},${c.editor.selection.end}]}"""
        }
        onDispose { remove() }
    }
}

/** A quiet action for the workbench toolbar and session strip. */
@Composable
internal fun ChatAction(
    label: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    selected: Boolean = false,
    small: Boolean = false,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hover by source.collectIsHoveredAsState()
    val colors = chatColors
    val target = when {
        selected -> colors.tint
        hover || focused -> colors.muted.copy(alpha = .12f)
        else -> Color.Transparent
    }
    val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    val shape = RoundedCornerShape(8.dp)
    val ink = if (selected) colors.accent else if (small && !hover) colors.muted else colors.ink
    Row(
        modifier.heightIn(min = if (small) 30.dp else 36.dp).clip(shape).background(fill)
            .then(if (focused) Modifier.border(1.dp, colors.accent, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand).clickable(source, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (small) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (icon != null) PaneIcon(icon, size = if (small) 14.dp else 17.dp, tint = ink)
        PaneText(label, color = ink, size = if (small) 12.sp else 14.sp, maxLines = 1)
    }
}

@Composable
fun ChatPage() {
    val scope = rememberCoroutineScope()
    val sessions = remember {
        mutableStateListOf(ChatSession("notes", "笔记编辑器的布局检查", !hasHarnessBridge()),
            ChatSession("docs", "离线文档与目录恢复", !hasHarnessBridge()))
            .apply {
                DraftStore.keys("harness", "local").filter { it.matches(Regex("new-[0-9]+")) }.forEach {
                    add(ChatSession(it, "草稿 ${it.removePrefix("new-")}", false))
                }
            }
    }
    var current by remember { mutableStateOf(sessions.first()) }
    var ready by remember { mutableStateOf(!KtPane.isDesktop) }
    ChatMeasurements(current, ready)
    ObserveStudioRuns(sessions)
    var sidebar by remember { mutableStateOf(true) }
    var drawer by remember { mutableStateOf(false) }
    var sid by remember { mutableIntStateOf(sessions.maxOf { it.id.removePrefix("new-").toIntOrNull() ?: 0 }) }
    LaunchedEffect(Unit) {
        if (KtPane.isDesktop) {
            try {
                val records = studioReceipts()
                records.map { it.request.session }.distinct().forEach { id ->
                    if (sessions.none { it.id == id }) {
                        sessions.add(ChatSession(id, "新会话 ${id.removePrefix("new-")}", false))
                    }
                    sid = maxOf(sid, id.removePrefix("new-").toIntOrNull() ?: 0)
                }
                sessions.forEach { it.host.merge(records, recovering = true) }
                restoreStudioRuns(sessions)
                if (hasHarnessBridge()) {
                    val selected = DraftStore.read("studio-active", "local", "id")
                    sessions.firstOrNull { it.id == selected }?.let { current = it }
                }
                ready = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                current.host.status = "宿主收件箱不可用，请检查后重启"
            }
        }
    }
    fun switch(to: ChatSession) {
        if (to !== current) current.disconnect("已切换会话")
        if (hasHarnessBridge()) DraftStore.write("studio-active", "local", "id", to.id)
        current = to
        drawer = false
    }
    fun create() {
        if (!ready) {
            current.host.status = "等待宿主恢复会话，请稍后重试"
            return
        }
        sid++
        val fresh = ChatSession("new-$sid", "新会话 $sid", false)
        sessions.add(0, fresh)
        switch(fresh)
    }
    sessions.forEach { session ->
        key(session.id) {
            LaunchedEffect(session) {
                snapshotFlow {
                    listOf(session.editor.text.toString(), session.editor.selection, session.editor.composition,
                        session.references.items, session.model, session.permission)
                }.collect {
                    if (session.editor.composition == null) session.host.saveDraft()
                }
            }
            DisposableEffect(session) { onDispose { session.disconnect("已离开页面") } }
        }
    }
    val rail: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().background(chatColors.canvas).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(24.dp).background(chatColors.accent, RoundedCornerShape(7.dp)), Alignment.Center) {
                    PaneIcon(PaneIcons.Sparkles, size = 17.dp, tint = chatColors.onAccent)
                }
                PaneText("KtPane", weight = FontWeight.SemiBold, size = 16.sp)
                PaneText("Harness", color = chatColors.muted, size = 14.sp)
            }
            Spacer(Modifier.height(14.dp))
            ChatAction("新建会话", Modifier.fillMaxWidth(), PaneIcons.Edit, onClick = ::create)
            if (!hasHarnessBridge()) ChatAction("加载更早历史", Modifier.fillMaxWidth(), PaneIcons.Inbox) {
                val id = "past/${current.messages.size}"
                current.messages.add(0, ChatTurn(id, "工作区快照", "已记录旧版文稿与当前窗口大小。", 0))
                drawer = false
            }
            Spacer(Modifier.height(20.dp))
            PaneText("最近会话", Modifier.padding(start = 10.dp, bottom = 8.dp), color = chatColors.muted, size = 12.sp)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sessions.forEach { item ->
                    key(item.id) {
                        ChatAction(item.title, Modifier.fillMaxWidth(), selected = item === current) { switch(item) }
                    }
                }
            }
            PaneSeparator()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(7.dp).background(Color(0xff49bd90), CircleShape))
                PaneText(if (KtPane.isDesktop) "本机回环 · 无外部模型" else "浏览器回放",
                    Modifier.weight(1f), color = chatColors.muted, size = 13.sp, maxLines = 1)
                WorkbenchSettings()
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(chatColors.surface)) {
        val compact = maxWidth < 920.dp
        val showRail = sidebar && !compact
        val railWidth = if (showRail) minOf(280.dp, maxWidth * .25f) else 0.dp
        val c = current
        // Keep the reader at its destination width during inspector animation.
        // Reflowing the long previous turn each frame can clamp the scroll offset.
        val roomWidth = maxWidth - railWidth
        val wide = roomWidth >= 750.dp
        val inspect = c.trajectory && c.currentTool != null
        val toggleFocus = remember { FocusRequester() }
        PaneWorkspace(navigationWidth = railWidth,
            detailsWidth = if (wide && inspect) minOf(380.dp, (maxWidth - railWidth) * .40f) else 0.dp,
            navigation = { rail() },
            details = { ChatInspector(c) }
        ) {
            key(c.id) {
                Column(Modifier.fillMaxSize().background(chatColors.surface)) {
                    Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        PaneIconButton(PaneIcons.PanelLeft, if (showRail) "收起侧边栏" else "打开侧边栏",
                            Modifier.size(32.dp).focusRequester(toggleFocus)) {
                            if (compact) drawer = true else sidebar = !sidebar
                        }
                        PaneText(c.title, Modifier.weight(1f).padding(start = 8.dp), weight = FontWeight.Medium, maxLines = 1)
                        if (KtPane.isDesktop) StudioInbox(c, scope)
                        PaneIconButton(PaneIcons.Add, "新建空白会话", Modifier.size(32.dp), onClick = ::create)
                    }
                    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        listOf("对话", "轨迹").forEachIndexed { i, name ->
                            val active = c.trajectory == (i == 1)
                            val tabEvents = remember { MutableInteractionSource() }
                            val tabFocused by tabEvents.collectIsFocusedAsState()
                            Column(Modifier.width(50.dp).fillMaxHeight().pointerHoverIcon(PointerIcon.Hand)
                                .then(if (tabFocused) Modifier.border(1.dp, chatColors.accent, RoundedCornerShape(6.dp)) else Modifier)
                                .clickable(tabEvents, null, role = Role.Tab) {
                                    if (i == 1) c.inspect() else c.trajectory = false
                                    if (c.trajectory && c.currentTool == null && wide)
                                        c.currentTool = c.messages.lastOrNull()?.tools?.firstOrNull()?.id
                                }.semantics { selected = active }, horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.weight(1f), Alignment.Center) {
                                    PaneText(name, color = if (active) chatColors.accent else chatColors.muted, size = 13.sp)
                                }
                                Spacer(Modifier.width(26.dp).height(2.dp).background(if (active) chatColors.accent else Color.Transparent))
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (hasHarnessBridge()) {
                            PaneText("Harness SDK  ·  本机回环", color = chatColors.muted, size = 12.sp, maxLines = 1)
                        } else if (c.stream == null) {
                            ChatAction("回放回答", small = true) { c.play(scope, "请展开完整的检查清单。") }
                        } else {
                            ChatAction("停止回放", small = true) { c.stop() }
                        }
                        if (!hasHarnessBridge()) ChatAction("模拟审批", small = true) { c.ask(scope) }
                    }
                    PaneSeparator()
                    if (c.trajectory) {
                        if (inspect && !wide) ChatInspector(c) else ChatTrajectory(c)
                    } else ChatRoom(c, scope, Modifier.requiredWidth(roomWidth).weight(1f))
                }
            }
        }
        PaneDrawer("会话", compact && drawer, onDismissRequest = { drawer = false }, returnFocus = toggleFocus) {
            rail()
        }
    }
}

@Composable
private fun ChatRoom(c: ChatSession, scope: CoroutineScope, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val empty = c.messages.isEmpty()
        val target = (maxWidth * .49f + 224.dp).coerceAtMost(954.dp)
        val width = minOf(maxWidth - if (maxWidth < 600.dp) 20.dp else 56.dp, target)
        val short = maxHeight < 420.dp
        LaunchedEffect(c.returnAnchor) {
            c.returnAnchor?.let { anchor ->
                if (!c.reading.following) c.list.restoreAnchor(anchor, c.messages.map { it.id })
                c.returnAnchor = null
            }
        }
        Column(Modifier.width(width).fillMaxHeight(), verticalArrangement = if (empty) Arrangement.Center else Arrangement.Top) {
            if (!empty) {
                PaneMessageScroller(items = c.messages, key = { it.id }, state = c.list, reading = c.reading,
                    modifier = Modifier.weight(1f).fillMaxWidth(), latestLabel = "回到底部") { turn ->
                    ChatResponse(c, turn, scope)
                }
            } else if (!short && c.pending == null) {
                Row(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaneIcon(PaneIcons.Sparkles, tint = chatColors.accent, size = 26.dp)
                    PaneText(if (hasHarnessBridge()) "验证本机会话" else "今天想做什么？", size = 24.sp, weight = FontWeight.SemiBold)
                }
                PaneText(if (hasHarnessBridge()) "输入 @Notes 选择示例文件，或用 /compact 压缩会话。官方 dsh 仅连接本机回环，回答展示实际收件内容。"
                    else if (KtPane.isDesktop) "Notes   /   本地宿主" else "Notes   /   浏览器回放",
                    Modifier.padding(start = 6.dp, bottom = 10.dp), color = chatColors.muted)
            }
            ChatInput(c, scope, short, width)
            val summary = when {
                c.error -> "草稿保存失败，请保留此窗口"
                c.notice.isNotEmpty() -> "${c.notice} · ${c.decisionCount} 次决定"
                c.stream != null -> "正在回放  ${c.progress} / 1000"
                c.host.status.isNotEmpty() -> c.host.status
                KtPane.isDesktop && c.host.mode == 1 -> "下一条延迟回执 3 秒，可继续编辑"
                KtPane.isDesktop && c.host.mode == 2 -> "下一条由宿主拒收，保留草稿"
                hasHarnessBridge() -> "仅本机读回 · 不执行工具 · 请勿输入敏感信息"
                KtPane.isDesktop -> "发送到本地收件箱 · 不调用模型或工具"
                empty -> "只在本地演示，无需模型密钥"
                c.progress == 1000 -> "已回放 1000 / 1000 · 逐字校验通过"
                else -> "${c.messages.size} 轮    ·    ${c.messages.sumOf { it.tools.size }} 步    ·    模拟数据"
            }
            Box(Modifier.fillMaxWidth().height(28.dp), Alignment.Center) {
                PaneText(summary, color = if (c.error) chatColors.danger else chatColors.muted, size = 12.sp, maxLines = 1)
            }
        }
        if (maxWidth >= 600.dp && c.messages.size > 1) {
            Column(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).heightIn(max = 140.dp)
                .verticalScroll(rememberScrollState())) {
                c.messages.indices.forEach { n ->
                    val active = c.list.firstVisibleItemIndex == n
                    Box(Modifier.size(24.dp).pointerHoverIcon(PointerIcon.Hand)
                        .semantics { contentDescription = "定位第 ${n+1} 轮" }.clickable(role = Role.Button) {
                            c.reading.pause()
                            scope.launch { c.list.scrollToItem(n) }
                        }, Alignment.Center) {
                        Spacer(Modifier.height(2.dp).width(if (active) 16.dp else 10.dp)
                            .background(if (active) chatColors.accent else chatColors.line, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatResponse(c: ChatSession, turn: ChatTurn, scope: CoroutineScope) {
    PaneMessage(messageId = turn.id, modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
        PaneBubble(turn.question, outgoing = true)
        Spacer(Modifier.height(18.dp))
        if (turn.receipt != null) {
            val item = turn.receipt
            if (hasHarnessBridge()) {
                StudioAnswer(c, turn, item)
                return@PaneMessage
            }
            val count = item.request.document.references.size
            ChatAction("宿主已收件 #${item.sequence}  ·  ${count} 个引用  ·  查看详情", icon = PaneIcons.Inbox, small = true) {
                c.host.selected = item
                c.host.inspecting = true
            }
            return@PaneMessage
        }
        ChatProcess(c, turn, scope)
        Spacer(Modifier.height(10.dp))
        SelectionContainer {
            PaneText(turn.body, size = 15.sp)
        }
        if (turn.code) {
            Spacer(Modifier.height(14.dp))
            PaneCodeBlock(code = remember(turn.appended) { turn.command }, language = "Shell", blockKey = turn.id,
                horizontalState = turn.horizontal, verticalState = turn.vertical)
            ChatAction("追加 100 行", icon = PaneIcons.Add, small = true) { turn.appended += 100 }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PaneIcon(PaneIcons.Sparkles, size = 14.dp, tint = chatColors.muted)
            PaneText(if (turn.stopped) "已停止" else turn.usage?.let { "用量  $it tok" } ?: "用量未知",
                size = 12.sp, color = chatColors.muted)
            if (turn.appended > 0) PaneText("已追加 ${turn.appended} 行", size = 12.sp, color = chatColors.muted)
        }
    }
}
