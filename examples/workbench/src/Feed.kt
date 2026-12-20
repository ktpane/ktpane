@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import dev.ktpane.sdk.KtPane
import kotlinx.coroutines.launch

private val tabs = listOf("发现", "关注", "收藏")
private val navIcons = listOf(FeedGlyph.home, PaneIcons.People, FeedGlyph.bookmark)
private val panelShape = RoundedCornerShape(17.dp)
private val FeedState.filtered: List<Entry>
    get() {
        val query = search.text.toString().trim()
        return notes.filter {
            val author = writers[it.author]
            val match = when (tab) {
                1 -> it.author in following
                2 -> it.id in saved
                else -> true
            }
            match && (query.isEmpty() || "${author.name} @${author.handle} ${it.body}".contains(query, true))
        }
    }

// Expose only measured geometry and deterministic fixture IDs to the local
// regression runner. Page content, search text and draft bodies stay private.
private fun exposeFeed(read: () -> String): () -> Unit = js("""
    (() => {
        globalThis.ktpaneFeed = () => JSON.parse(read())
        return () => { delete globalThis.ktpaneFeed }
    })()
""")

@Composable
private fun FeedMeasurements(state: FeedState, nav: Dp, dual: Boolean) {
    val density = LocalDensity.current.density
    val currentNav by rememberUpdatedState(nav.value)
    val currentDual by rememberUpdatedState(dual)
    DisposableEffect(state, density) {
        fun LazyListState.metrics(): String {
            val a = readingAnchor() ?: return "null"
            return """{"key":"${a.key}","offset":${a.offset / density}}"""
        }
        val clear = exposeFeed {
            val detail = state.selected?.let { state.thread(it.id).metrics() }
            """{"feed":${state.timeline.metrics()},"detail":$detail,"count":${state.notes.size},
                "pending":${state.pendingCount},"media":${state.media},"selected":${state.selected?.id},
                "profile":"${state.profile?.let { writers[it.writer].handle }.orEmpty()}",
                "nav":$currentNav,"dual":$currentDual,"drafts":${state.drafts.size},
                "late":${state.lateMedia.size},"authors":${state.pendingAuthors.size}}"""
        }
        onDispose { clear() }
    }
}

@Composable
fun FeedPage() {
    val base = LocalPaneColors.current
    val colors = if (base.surface.luminance() < .5f) base.copy(
        canvas = Color(0xff0b0b0e), surface = Color(0xff18181b), line = Color(0xff2d2d32),
        accent = Color(0xffb19afa), tint = Color(0xff322645), onAccent = Color(0xff1c122e)
    ) else base.copy(accent = Color(0xff6845a6), tint = Color(0xffece6fa))
    PaneTheme(colors = colors) { FeedLayout(colors) }
}

@Composable
private fun FeedLayout(colors: PaneColors) {
    val state = remember { FeedState() }
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.canvas).onKeyEvent {
        if (it.type != KeyEventType.KeyDown || it.key != Key.Escape ||
            (state.selected == null && state.profile == null)) false else {
            state.back()
            true
        }
    }) {
        val nav = when {
            maxWidth < 420.dp -> 48.dp
            maxWidth < 920.dp || state.compact -> 64.dp
            else -> 208.dp
        }
        val canSplit = maxWidth >= 680.dp
        val canExpand = maxWidth >= 920.dp
        val dual = canSplit && state.split
        val detail = if (dual) (maxWidth - nav) / 2 else 0.dp
        LaunchedEffect(Unit) {
            if (KtPane.isDesktop) {
                if (state.relay.exchange(state) && state.tab == RELAY_TAB && dual)
                    state.visit(state.relay.entries.first())
            } else if (dual) state.visit(state.notes[1])
        }
        FeedMeasurements(state, nav, dual)
        PaneWorkspace(Modifier.fillMaxSize().padding(vertical = 8.dp), nav, detail,
            navigation = { FeedRail(state, nav >= 160.dp, canExpand, canSplit) },
            details = { if (dual) FeedDetail(state) }
        ) {
            if (!dual && (state.selected != null || state.profile != null)) FeedDetail(state)
            else if (state.tab == RELAY_TAB) RelayInbox(state)
            else FeedTimeline(state)
        }
        PaneToastHost(state.toast, Modifier.align(Alignment.BottomCenter).padding(18.dp))
        FeedOverlay(state)
    }
}

@Composable
private fun FeedRail(state: FeedState, wide: Boolean, canExpand: Boolean, canSplit: Boolean) {
    val c = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 14.dp else 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().height(62.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            PaneIcon(PaneIcons.Sparkles, size = 27.dp, tint = c.accent)
            if (wide) {
                PaneText("暮光", Modifier.weight(1f).padding(start = 9.dp), size = 21.sp, weight = FontWeight.Bold)
                PaneIconButton(PaneIcons.PanelLeft, "折叠侧栏") { state.compact = true }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (!wide && canExpand) RailItem(PaneIcons.PanelLeft, "展开侧栏", wide) { state.compact = false }
            if (KtPane.isDesktop) RailItem(FeedGlyph.flag, "本机中继", wide, state.tab == RELAY_TAB) {
                state.tab = RELAY_TAB
                state.profile = null
                state.selected = if (canSplit && state.split) state.relay.entries.firstOrNull() else null
            }
            tabs.forEachIndexed { i, label ->
                RailItem(navIcons[i], label, wide, state.tab == i, if (i == 0) state.pendingCount else 0) {
                    if (state.tab == RELAY_TAB) state.selected = if (canSplit && state.split) state.notes[1] else null
                    state.tab = i
                    state.search.edit { replace(0, length, "") }
                    state.profile = null
                    if (!canSplit || !state.split) state.selected = null
                    scope.launch { state.timeline.scrollToItem(0) }
                }
            }
            RailItem(PaneIcons.Document, "草稿箱", wide, count = state.drafts.size) { state.draftsOpen = true }
            Spacer(Modifier.height(5.dp))
            if (state.tab == RELAY_TAB) {
                RailItem(FeedGlyph.reply, "参与讨论", wide, filled = true) {
                    state.relay.entries.firstOrNull()?.let { state.edit(it) }
                }
            } else RailItem(PaneIcons.Edit, "写动态", wide, filled = true) { state.edit(null, "new") }
            if (canSplit) {
                RailItem(FeedGlyph.layers, if (state.split) "切换单栏" else "切换双栏", wide) {
                    state.split = !state.split
                    if (!state.split) {
                        state.selected = null
                        state.profile = null
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically) {
            if (wide) PaneText(if (state.tab == RELAY_TAB) "仅本机 · Nostr" else "离线工作台", Modifier.weight(1f).padding(start = 8.dp), c.muted, 12.sp)
            WorkbenchSettings()
        }
        Row(Modifier.fillMaxWidth().height(50.dp).clip(panelShape)
            .semantics { contentDescription = "切换身份" }
            .clickable(role = Role.Button) {
                state.account = if (state.account == 6) 7 else 6
                state.syncDrafts()
                if (state.tab == RELAY_TAB) scope.launch { state.relay.exchange(state) }
                state.toast.show("已切换至 ${writers[state.account].name}")
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Portrait(state.account, 34.dp)
            if (wide) {
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    PaneText(writers[state.account].name, weight = FontWeight.Bold)
                    PaneText("@${writers[state.account].handle}", color = c.muted, size = 12.sp)
                }
                PaneIcon(PaneIcons.Down, tint = c.muted)
            }
        }
    }
}

@Composable
private fun RailItem(icon: ImageVector, label: String, wide: Boolean,
    active: Boolean = false, count: Int = 0, filled: Boolean = false, onClick: () -> Unit) {
    val c = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val target = when {
        filled -> c.accent
        active -> c.tint
        hovered -> c.surface
        else -> Color.Transparent
    }
    val bg = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    val tint = if (filled) c.onAccent else if (active) c.accent else c.ink
    val shape = RoundedCornerShape(12.dp)
    Box(Modifier.fillMaxWidth().height(45.dp).clip(shape).background(bg)
        .then(if (focused) Modifier.border(1.dp, c.accent, shape) else Modifier)
        .pointerHoverIcon(PointerIcon.Hand)
        .clearAndSetSemantics {
            contentDescription = label
            role = Role.Button
            if (active) selected = true
            if (count > 0) stateDescription = "$count 条未读"
            onClick { onClick(); true }
        }.clickable(source, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaneIcon(icon, Modifier.padding(start = if (wide) 14.dp else 0.dp), size = 21.dp, tint = tint)
            if (wide) PaneText(label, Modifier.weight(1f).padding(start = 13.dp), tint, 15.sp, FontWeight.Medium, maxLines = 1)
        }
        if (count > 0) Box(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.TopEnd)
            .padding(end = if (wide) 12.dp else 2.dp).background(c.accent, CircleShape).padding(horizontal = 5.dp)) {
            PaneText(count.toString(), color = c.onAccent, size = 11.sp)
        }
    }
}

@Composable
internal fun FeedLine() = Spacer(Modifier.fillMaxWidth().height(1.dp).background(LocalPaneColors.current.line))

@Composable
private fun FeedPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().padding(end = 8.dp).clip(panelShape)
        .background(LocalPaneColors.current.surface), content = content)
}

@Composable
private fun RelayInbox(state: FeedState) = FeedPanel {
    val relay = state.relay
    val c = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    val rows = relay.entries
    Row(Modifier.fillMaxWidth().height(49.dp).padding(start = 16.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneText("本机中继", Modifier.weight(1f), size = 17.sp, weight = FontWeight.Bold)
        PaneBadge("Nostr")
        PaneIconButton(PaneIcons.Refresh, "刷新本机中继", enabled = !relay.busy) {
            scope.launch { relay.exchange(state) }
        }
    }
    FeedLine()
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (relay.error.isNotBlank()) PaneText(relay.error, color = c.danger)
        if (relay.busy) PaneText("正在读取签名事件…", color = c.muted)
        rows.firstOrNull()?.let { root ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Portrait(root.author, 36.dp)
                Column(Modifier.padding(start = 10.dp)) {
                    PaneText(writers[root.author].name, weight = FontWeight.SemiBold)
                    PaneText("本机讨论  ·  ${rows.size - 1} 条回复", color = c.muted, size = 12.sp)
                }
            }
            PaneText(root.body, size = 17.sp, weight = FontWeight.Medium)
            FeedArt(state, Entry(0, root.author, "", image = 0))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton("查看讨论", Modifier.weight(1f), style = PaneButtonStyle.Secondary) { state.visit(root) }
                PaneButton("回复", Modifier.weight(1f)) { state.edit(root) }
            }
            FeedLine()
            PaneText("最新收件", weight = FontWeight.SemiBold)
            rows.takeLast(4).asReversed().filter { it.id != RELAY_ROOT }.forEach { row ->
                val parent = rows.find { it.id == row.parentId }
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    state.visit(root)
                    state.thread(RELAY_ROOT).requestScrollToItem(rows.indexOf(row))
                }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Portrait(row.author, 30.dp)
                    Column(Modifier.weight(1f).padding(start = 9.dp)) {
                        PaneText("@${writers[row.author].handle} 回复 @${parent?.let { writers[it.author].handle }}",
                            color = c.muted, size = 12.sp, maxLines = 1)
                        PaneText(row.body, maxLines = 2)
                    }
                    PaneIcon(PaneIcons.Forward, size = 15.dp, tint = c.muted)
                }
            }
        }
        PaneText("仅在本机收发文字。使用隔离的测试身份，回复和身份保存在本机。封面为示例插画。",
            color = c.muted, size = 12.sp)
    }
}

@Composable
private fun FeedTimeline(state: FeedState) = FeedPanel {
    val c = LocalPaneColors.current
    val scope = rememberCoroutineScope()
    val data by remember { derivedStateOf { state.filtered } }
    val query = state.search.text.toString()
    LaunchedEffect(query, state.tab) {
        if (query.isNotBlank()) state.timeline.scrollToItem(0)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(state = state.search,
            modifier = Modifier.weight(1f).clip(CircleShape).background(c.canvas)
                .semantics { contentDescription = "搜索动态" }.padding(horizontal = 12.dp, vertical = 8.dp),
            textStyle = LocalTextStyle.current.copy(color = c.ink),
            lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(c.accent),
            decorator = { field ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneIcon(PaneIcons.Search, size = 17.dp, tint = c.muted)
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) PaneText("搜索作者、关键词或标签", color = c.muted, maxLines = 1)
                        field()
                    }
                }
            })
        if (query.isNotEmpty()) PaneIconButton(PaneIcons.Close, "清空搜索") { state.search.edit { replace(0, length, "") } }
        PaneIconButton(PaneIcons.Refresh, "接收 12 条动态") { scope.launch { state.queue(12) } }
        PaneIconButton(FeedGlyph.flag, "接收 100 条动态") { scope.launch { state.queue(100) } }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        tabs.forEachIndexed { i, label ->
            val active = i == state.tab
            Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Tab) {
                state.tab = i
                scope.launch { state.timeline.scrollToItem(0) }
            }.padding(horizontal = 11.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PaneText(label, Modifier.padding(vertical = 9.dp), if (active) c.ink else c.muted, 15.sp, FontWeight.SemiBold)
                Spacer(Modifier.width(30.dp).height(3.dp).background(if (active) c.accent else Color.Transparent, CircleShape))
            }
        }
        Spacer(Modifier.weight(1f))
        PaneText("${data.size} 条", Modifier.padding(end = 6.dp), c.muted, 12.sp, maxLines = 1)
    }
    FeedLine()
    Box(Modifier.fillMaxSize()) {
        if (data.isEmpty()) PaneText("没有匹配的动态", Modifier.align(Alignment.Center), c.muted)
        else PaneList(data, { it.id }, Modifier.fillMaxSize(), 0.dp, state.timeline) { post ->
            FeedCard(state, post, "feed")
        }
        val count = state.pendingCount
        if (count > 0) {
            val authors = state.pendingAuthors
            Row(Modifier.align(Alignment.TopCenter).padding(top = 10.dp)
                .clip(CircleShape).background(c.accent)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = "$count 条新动态"
                    stateDescription = "来自 ${authors.size} 位作者"
                    onClick { scope.launch { state.reveal() }; true }
                }
                .clickable(role = Role.Button) { scope.launch { state.reveal() } }
                .padding(horizontal = 13.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                PaneIcon(PaneIcons.Up, tint = c.onAccent, size = 16.dp)
                Row(Modifier.padding(horizontal = 7.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    authors.forEach { Portrait(it, 24.dp) }
                }
                PaneText("$count 条新动态", color = c.onAccent, weight = FontWeight.Bold)
            }
        } else state.returnTo?.let { back ->
            PaneButton("返回阅读位置", Modifier.align(Alignment.TopCenter).padding(top = 10.dp)) {
                state.returnTo = null
                state.tab = back.tab
                state.search.edit { replace(0, length, back.query) }
                scope.launch {
                    withFrameNanos { }
                    state.timeline.restoreAnchor(back.anchor, data.map { it.id })
                }
            }
        }
    }
}

@Composable
private fun FeedDetail(state: FeedState) = FeedPanel {
    val c = LocalPaneColors.current
    val profile = state.profile
    val selected = state.selected
    val reduced = paneReduceMotion()
    val back = remember { FocusRequester() }
    // Opening a profile disposes the focused avatar along with its LazyColumn.
    // Give Escape and Shift+Tab a visible target in the replacement pane.
    LaunchedEffect(profile) {
        if (profile != null) {
            withFrameNanos { }
            if (state.profile == profile) back.requestFocus()
        }
    }
    Row(Modifier.fillMaxWidth().height(49.dp).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selected != null || profile != null) PaneIconButton(PaneIcons.Back,
            if (profile != null) "返回讨论" else "关闭详情", Modifier.focusRequester(back)) { state.back() }
        PaneText(if (profile == null) "笔记" else "作者", Modifier.weight(1f).padding(start = 4.dp),
            size = 17.sp, weight = FontWeight.Bold)
        if (profile == null && selected != null) PaneIconButton(FeedGlyph.reply, "回复当前笔记") { state.edit(selected) }
    }
    FeedLine()
    key(profile, selected?.id) {
        // Slide in the new page only. Outgoing lists and their focus targets
        // leave the hierarchy immediately, so old cells never receive actions.
        var arrived by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { arrived = true }
        val t = if (reduced) 1f else androidx.compose.animation.core.animateFloatAsState(
            if (arrived) 1f else 0f, tween(PaneMotion.Expand)).value
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = .5f + t * .5f; translationX = (1f - t) * 16.dp.toPx() }) {
            when {
                profile != null -> FeedProfile(state, profile.writer)
                selected == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    PaneIcon(FeedGlyph.reply, size = 42.dp, tint = c.muted)
                    PaneText("选择一条动态查看讨论", Modifier.padding(top = 14.dp), c.muted)
                }
                else -> FeedThread(state, selected)
            }
        }
    }
}

@Composable
private fun FeedThread(state: FeedState, post: Entry) {
    val c = LocalPaneColors.current
    LaunchedEffect(post.id) { state.loadThread(post.id) }
    val responses = state.replies[post.id]
    val entries = remember(post, responses) { listOf(post) + responses.orEmpty() }
    PaneList(entries, { it.id }, Modifier.fillMaxSize(), 0.dp, state.thread(post.id)) { entry ->
        FeedCard(state, entry, if (entry == post) "note" else "comment")
        if (entry == post) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (responses != null) {
                    PaneAvatarGroup(responses.take(3).map { writers[it.author].name }, size = 24.dp,
                        avatar = { Portrait(responses[it].author, 24.dp) })
                    PaneText("回复 ${responses.size}", weight = FontWeight.Bold)
                } else {
                    Spacer(Modifier.width(112.dp).height(24.dp).background(c.line, CircleShape))
                }
            }
            FeedLine()
        }
    }
}

@Composable
private fun FeedProfile(state: FeedState, writer: Int) {
    val person = writers[writer]
    val c = LocalPaneColors.current
    val following = writer in state.following
    Column {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Portrait(writer, 52.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    PaneText(person.name, size = 17.sp, weight = FontWeight.Bold, maxLines = 1)
                    PaneText("@${person.handle}", color = c.muted, maxLines = 1)
                }
                PaneButton(if (following) "取消关注" else "关注作者",
                    style = if (following) PaneButtonStyle.Secondary else PaneButtonStyle.Primary) {
                    state.tap(state.following, writer)
                }
            }
            PaneText(person.bio, color = c.muted)
        }
        FeedLine()
        val entries by remember(writer) { derivedStateOf { state.notes.filter { it.author == writer } } }
        PaneList(entries, { it.id }, Modifier.weight(1f), 0.dp) { FeedCard(state, it, "author") }
    }
}

@Composable
internal fun FeedText(value: String, maxLines: Int = Int.MAX_VALUE,
    mentions: List<PaneReference> = emptyList(), onMention: ((Int) -> Unit)? = null) {
    val c = LocalPaneColors.current
    val text = remember(value, c.accent, mentions, onMention) {
        buildAnnotatedString {
            append(value)
            if (onMention != null) for (ref in mentions) {
                val index = writers.indexOfFirst { it.handle == ref.id }
                if (index >= 0 && value.startsWith(ref.text, ref.start)) {
                    addLink(LinkAnnotation.Clickable(ref.id,
                        TextLinkStyles(SpanStyle(color = c.accent, fontWeight = FontWeight.SemiBold))) {
                        onMention(index)
                    }, ref.start, ref.end)
                }
            }
            Regex("""(?:[@#]|https?://)\S+""").findAll(value).forEach { token ->
                addStyle(SpanStyle(color = c.accent), token.range.first, token.range.last + 1)
            }
        }
    }
    SelectionContainer {
        BasicText(text, style = LocalTextStyle.current.copy(color = c.ink, fontSize = 15.sp, lineHeight = 23.sp),
            maxLines = maxLines)
    }
}

@Composable
internal fun QuotedNote(post: Entry, select: ((Entry) -> Unit)? = null) {
    val c = LocalPaneColors.current
    val shape = RoundedCornerShape(14.dp)
    val author = writers[post.author]
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape)
        .then(if (select == null) Modifier else Modifier.clickable(role = Role.Button) { select(post) })
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Portrait(post.author, 26.dp)
            PaneText(author.name, weight = FontWeight.SemiBold)
            PaneText("@${author.handle}", color = c.muted, size = 12.sp, maxLines = 1)
        }
        FeedText(post.body, maxLines = 6)
        post.quoted?.let { QuotedNote(it, select) }
    }
}

@Composable
private fun FeedCard(state: FeedState, post: Entry, group: String) {
    val c = LocalPaneColors.current
    val author = writers[post.author]
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val selected = group == "feed" && post.id == state.selected?.id
    val target = when {
        selected -> c.accent.copy(alpha = .07f)
        hover -> c.ink.copy(alpha = .038f)
        else -> Color.Transparent
    }
    val bg = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
    val canOpen = group == "feed" || group == "author"
    val identity = "$group-${post.id}"
    val focus = remember { FocusRequester() }
    val avatar = remember { FocusRequester() }
    val avatarEvents = remember { MutableInteractionSource() }
    val avatarFocused by avatarEvents.collectIsFocusedAsState()
    val reply = remember { FocusRequester() }
    LaunchedEffect(state.restoreFocus) {
        val restore = when (state.restoreFocus) {
            identity -> focus
            "$identity-user" -> avatar
            "$identity-reply" -> reply
            else -> return@LaunchedEffect
        }
        withFrameNanos { }
        restore.requestFocus()
        state.restoreFocus = null
    }
    Column(Modifier.fillMaxWidth().background(bg)
        .then(if (focused) Modifier.border(1.dp, c.accent) else Modifier)
        .then(if (canOpen) Modifier.focusRequester(focus)
            .clickable(source, null, role = Role.Button, onClickLabel = "查看笔记 ${post.id}") {
                state.visit(post)
            } else Modifier)
        .padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.focusRequester(avatar).semantics { contentDescription = "查看作者 ${author.name} ${post.id}" }
                .then(if (avatarFocused) Modifier.border(2.dp, c.accent, CircleShape) else Modifier)
                .clip(CircleShape).pointerHoverIcon(PointerIcon.Hand)
                .clickable(avatarEvents, null, role = Role.Button) { state.profile = Profile(post.author, "$identity-user") }) {
                Portrait(post.author, if (group == "comment") 34.dp else 38.dp)
            }
            Column(Modifier.weight(1f).padding(horizontal = 9.dp)) {
                PaneText(author.name, weight = FontWeight.SemiBold, size = 15.sp, maxLines = 1)
                PaneText("@${author.handle}", color = c.muted, size = 12.sp, maxLines = 1)
            }
            PaneText(if (post.eventId != null) "✓ 已验签" else if (post.id > 1000) "刚刚" else "${kotlin.math.abs(post.id) % 57 + 1} 分钟前",
                color = c.muted, size = 12.sp, maxLines = 1)
        }
        if (post.parentId != null && post.parentId != post.threadId) {
            val parent = post.threadId?.let { root -> state.replies[root]?.find { it.id == post.parentId } }
            if (parent != null) PaneText("回复 @${writers[parent.author].handle} · ${parent.body}",
                color = c.muted, size = 12.sp, maxLines = 1)
        }
        FeedText(post.body, mentions = post.mentions) { person ->
            state.profile = Profile(person, "$identity-user")
        }
        if (post.image != null) FeedArt(state, post)
        post.quoted?.let { QuotedNote(it, state::visit) }
        post.attached.forEach { PaneBadge(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val active = post.id in state.likes
            val saved = post.id in state.saved
            val id = kotlin.math.abs(post.id)
            val responses = state.replies[post.id]?.size ?: if (group == "comment") 0 else 54
            FeedAction(FeedGlyph.reply, "回复动态 ${post.id}", if (responses > 0) responses.toString() else "",
                modifier = Modifier.focusRequester(reply)) {
                state.edit(post, "$identity-reply")
            }
            if (post.eventId == null) FeedAction(FeedGlyph.heart, "喜欢动态 ${post.id}", (id * 17 % 80 + if (active) 1 else 0).toString(), active) {
                state.tap(state.likes, post.id)
            }
            if (post.eventId == null) FeedAction(FeedGlyph.bookmark, "收藏动态 ${post.id}", active = saved) { state.tap(state.saved, post.id) }
            if (post.eventId != null) PaneText("事件 · ${post.eventId.take(10)}", color = c.muted, size = 12.sp)
            if (canOpen) FeedAction(PaneIcons.ArrowUpRight, "查看讨论 ${post.id}") { state.visit(post) }
        }
    }
    FeedLine()
}

@Composable
private fun FeedAction(icon: ImageVector, label: String, text: String = "", active: Boolean = false,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = LocalPaneColors.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val color = if (active || hover || focus) c.accent else c.muted
    val shape = RoundedCornerShape(9.dp)
    Row(modifier.height(32.dp).clip(shape).pointerHoverIcon(PointerIcon.Hand)
        .background(if (hover || focus) c.tint else Color.Transparent)
        .semantics { contentDescription = label; if (active) selected = true }
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneIcon(icon, size = 18.dp, tint = color)
        if (text.isNotBlank()) PaneText(text, Modifier.padding(start = 7.dp), color, 12.sp)
    }
}
