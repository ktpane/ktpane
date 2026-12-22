@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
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
                "online":${state.relay.statuses.count { it == "online" }},"relayCount":${state.relay.entries.size},
                "relay":${state.relay.timeline.metrics()},"unread":${state.relay.unreadCount},
                "relayAuthors":${state.relay.unreadAuthors.size},"outbox":${state.relay.pending.size},
                "orphans":${state.relay.entries.count { it.parentEventId != null && it.parentId == null }},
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
    val scope = rememberCoroutineScope()
    val state = remember { FeedState(scope) }
    val hidden = state.selected?.let { !state.listed(it) } == true
    LaunchedEffect(hidden) { if (hidden) state.selected = null }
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
        LaunchedEffect(Unit) { if (!KtPane.isDesktop && dual) state.visit(state.notes[1]) }
        if (state.tab == RELAY_TAB) {
            LaunchedEffect(state.account, state.relay.role) {
                state.syncDrafts()
                state.relay.observe(state, dual)
            }
            RelaySettings(state)
            MuteDialogs(state)
            FollowDialogs(state)
        }
        FeedMeasurements(state, nav, dual)
        val pages = rememberMediaPages(state)
        val links = remember(state.account, state.relay.role, state.tab) { FeedLinks(state) }
        CompositionLocalProvider(LocalFeedMedia provides pages.timeline, LocalFeedLinks provides links) {
            PaneWorkspace(Modifier.fillMaxSize().padding(vertical = 8.dp), nav, detail,
                navigation = { FeedRail(state, nav >= 160.dp, canExpand, canSplit) },
                details = { if (dual) FeedDetail(state, pages) }
            ) {
                if (!dual && (state.selected != null || state.profile != null)) FeedDetail(state, pages)
                else if (state.tab == RELAY_TAB && state.relay.page != RelayPage.Inbox && state.relay.role == "writer") RelayListPage(state)
                else if (state.tab == RELAY_TAB) RelayInbox(state)
                else FeedTimeline(state)
            }
            FeedOverlay(state)
            links.Dialogs()
        }
        PaneToastHost(state.toast, Modifier.align(Alignment.BottomCenter).padding(18.dp))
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
            if (KtPane.isDesktop) RailItem(FeedGlyph.flag, "本机中继", wide, state.tab == RELAY_TAB && state.relay.page == RelayPage.Inbox) {
                state.relay.page = RelayPage.Inbox
                state.tab = RELAY_TAB
                state.profile = null
                state.selected = if (canSplit && state.split) state.relay.roots.firstOrNull() else null
            }
            tabs.forEachIndexed { i, label ->
                if (i in 1..2 && state.tab == RELAY_TAB) {
                    val destination = if (i == 1) RelayPage.Following else RelayPage.Bookmarks
                    if (state.relay.role == "writer") RailItem(navIcons[i], label, wide, state.relay.page == destination) {
                        state.relay.page = destination
                        state.profile = null
                        state.selected = null
                    }
                    return@forEachIndexed
                }
                RailItem(navIcons[i], label, wide, state.tab == i, if (i == 0) state.pendingCount else 0) {
                    if (state.tab == RELAY_TAB) state.selected = if (canSplit && state.split) state.notes[1] else null
                    state.relay.page = RelayPage.Inbox
                    state.tab = i
                    state.syncDrafts()
                    state.search.edit { replace(0, length, "") }
                    state.profile = null
                    if (!canSplit || !state.split) state.selected = null
                    scope.launch { state.timeline.scrollToItem(0) }
                }
            }
            RailItem(PaneIcons.Document, "草稿箱", wide, count = state.drafts.size) {
                if (state.tab == RELAY_TAB && state.relay.role != "writer") state.relay.settings = true
                else state.draftsOpen = true
            }
            Spacer(Modifier.height(5.dp))
            if (state.tab == RELAY_TAB) {
                RailItem(PaneIcons.Edit, "发布动态", wide, filled = true) {
                    state.edit(null, relayPost = true)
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
            WorkbenchSettings {
                MediaSettings(state.mediaPreferences)
                if (state.tab == RELAY_TAB) key(state.account, state.relay.role) { WordPreferences(state) }
            }
        }
        val signedOut = state.tab == RELAY_TAB && state.relay.role != "writer"
        Row(Modifier.fillMaxWidth().height(50.dp).clip(panelShape)
            .semantics { contentDescription = "切换身份" }
            .clickable(role = Role.Button) {
                if (signedOut) state.relay.settings = true
                else {
                    if (state.relay.page != RelayPage.Inbox) { state.profile = null; state.selected = null }
                    state.account = if (state.account == 6) 7 else 6
                    state.relay.role = "writer"
                    state.syncDrafts()
                    state.toast.show("已切换至 ${writers[state.account].name}")
                }
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (signedOut) PaneIcon(PaneIcons.People, tint = c.muted)
            else FeedAvatar(state, state.account, 34.dp, always = true)
            if (wide) {
                Column(Modifier.weight(1f).padding(start = 9.dp)) {
                    if (signedOut) {
                        PaneText(if (state.relay.role == "guest") "访客" else "只读", weight = FontWeight.Bold)
                        PaneText("选择签名身份", color = c.muted, size = 12.sp)
                    } else {
                        PaneText(writers[state.account].name, weight = FontWeight.Bold)
                        PaneText("@${writers[state.account].handle}", color = c.muted, size = 12.sp)
                    }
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
    val online = relay.statuses.count { it == "online" }
    Row(Modifier.fillMaxWidth().height(49.dp).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneText("本机中继", Modifier.weight(1f), size = 17.sp, weight = FontWeight.Bold, maxLines = 1)
        PaneBadge(if ("manual" in relay.statuses) "手动" else "$online/4")
        PaneIconButton(FeedGlyph.image, "本机媒体预览") { relay.media = !relay.media }
        PaneIconButton(PaneIcons.Refresh, "刷新本机中继", enabled = !relay.busy) {
            scope.launch { relay.exchange(state) }
        }
        PaneIconButton(PaneIcons.Filter, "中继与身份") { relay.settings = true }
    }
    FeedLine()
    if (relay.error.isNotBlank()) PaneText(relay.error, Modifier.padding(10.dp), color = c.danger)
    if (relay.pending.isNotEmpty() || relay.delivery != null || relay.role != "writer") {
        val status = when {
            relay.role != "writer" -> if (relay.role == "guest") "访客 · 选择签名身份" else "只读身份 · 切换签名身份"
            relay.pending.isNotEmpty() -> "${relay.pending.size} 条待发 · 查看回执与重试"
            else -> "上次发布 · ${relay.delivery?.summary}"
        }
        PaneButton(status, Modifier.fillMaxWidth(), style = PaneButtonStyle.Quiet) { relay.settings = true }
    }
    if (relay.media) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp)) {
            PaneText("媒体仅在本机预览，不随文字发布。", color = c.muted)
            PaneMediaShelf()
            PaneButton("返回动态") { relay.media = false }
        }
    } else BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        // Keep the original sparse inbox's trailing room when live posts
        // prepend. Otherwise the last root is clamped against the bottom.
        val viewport = maxHeight
        val roots = relay.roots
        if (roots.isEmpty()) PaneText(if (relay.busy) "正在读取签名事件…" else "还没有可用的讨论",
            Modifier.align(Alignment.Center), c.muted)
        else PaneList(roots, { it.id }, Modifier.fillMaxSize(), 0.dp, relay.timeline) { root ->
            if (root.id != RELAY_ROOT) FeedCard(state, root, "feed")
            else Column(Modifier.fillMaxWidth().heightIn(min = viewport).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val replies = state.visibleReplies(root.id).orEmpty()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AuthorLink(state, root.author, "inbox-author", "查看发起人", 40.dp, Modifier.weight(1f)) {
                        PaneText("已验签  ·  ${replies.size} 条回复", color = c.muted, size = 12.sp)
                    }
                    AuthorActions(state, root.author, root.id)
                }
                FeedBody(root)
                FeedArt(state, Entry(0, root.author, "", image = 0))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaneButton("查看讨论", Modifier.weight(1f), style = PaneButtonStyle.Secondary) { state.visit(root) }
                    PaneButton("回复", Modifier.weight(1f)) { state.edit(root) }
                    BookmarkAction(state, root)
                }
                FeedLine()
                PaneText("最新收件", weight = FontWeight.SemiBold)
                replies.takeLast(4).asReversed().forEach { row ->
                    val parent = relay.entries.find { it.id == row.parentId && state.listed(it) }
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        state.visit(root)
                        state.thread(root.id).requestScrollToItem(1 + replies.indexOf(row))
                    }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state.mediaPreferences.avatars) {
                            FeedAvatar(state, row.author, 30.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            val audience = parent?.let { "@" + writers[it.author].handle } ?: "待同步的评论"
                            PaneText("@${writers[row.author].handle} 回复 $audience", color = c.muted, size = 12.sp, maxLines = 1)
                            PaneText(state.inlineBody(row), maxLines = 2)
                        }
                        PaneIcon(PaneIcons.Forward, size = 15.dp, tint = c.muted)
                    }
                }
                PaneText("仅在本机使用隔离身份收发签名文字。封面为示例插画。", color = c.muted, size = 12.sp)
            }
        }
        val count = relay.unreadCount
        if (count > 0) {
            val label = if (count > 99) "99+" else count.toString()
            Row(Modifier.align(Alignment.TopCenter).padding(top = 8.dp).clip(CircleShape).background(c.accent)
                .semantics { contentDescription = "$label 条中继新动态" }
                .clickable(role = Role.Button) { relay.reveal() }
                .padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                PaneIcon(PaneIcons.Up, tint = c.onAccent, size = 16.dp)
                if (state.mediaPreferences.avatars) Row(Modifier.padding(horizontal = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    relay.unreadAuthors.take(4).forEach { FeedAvatar(state, it, 24.dp) }
                } else Spacer(Modifier.width(6.dp))
                PaneText("$label 条新动态", color = c.onAccent, weight = FontWeight.Bold)
            }
        } else if (relay.back != null) {
            PaneButton("返回阅读位置", Modifier.align(Alignment.TopCenter).padding(top = 8.dp)) {
                scope.launch { relay.returnToReading() }
            }
        }
    }
}

private fun FeedState.openFeedItem(post: Entry) {
    if (post.eventId == null || post.parentEventId == null) return visit(post)
    val root = relay.entries.find { it.eventId == post.rootEventId && listed(it) }
    if (root == null) {
        toast.show("原讨论不可用")
        return
    }
    visit(root)
    val position = visibleReplies(root.id).orEmpty().indexOfFirst { it.eventId == post.eventId }
    if (position >= 0) thread(root.id).requestScrollToItem(position + 1)
}

@Composable
private fun BookmarkAction(state: FeedState, post: Entry) {
    val relay = state.relay
    val id = post.eventId ?: return
    if (relay.role != "writer") return
    val saved = id in relay.savedIds(state)
    PaneIconToggle(FeedGlyph.bookmark, "收藏动态 ${post.id}", saved,
        checkedIcon = FeedGlyph.bookmarked, checkedLabel = "取消收藏 ${post.id}", checkedTint = Color(0xffef9137),
        enabled = !relay.busy && relay.saving == null, busy = relay.saving == id, busyLabel = "同步中") {
        value -> state.scope.launch { relay.setBookmark(state, post, value) }
    }
}

@Composable
private fun RelayListPage(state: FeedState) = FeedPanel {
    val relay = state.relay
    val c = LocalPaneColors.current
    val following = relay.page == RelayPage.Following
    val title = if (following) "关注" else "收藏"
    val ids = if (following) relay.follows(state)?.ids.orEmpty() else relay.savedIds(state)
    val list = relay.listPosition(state)
    val rows by remember(state.account, relay.page) {
        derivedStateOf {
            if (following) relay.followingRows(state) else {
                val byId = relay.entries.associateBy { it.eventId }
                relay.savedIds(state).mapNotNull(byId::get).filter(state::listed)
            }
        }
    }
    Row(Modifier.fillMaxWidth().height(49.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneIconButton(PaneIcons.Back, "返回中继") { relay.page = RelayPage.Inbox }
        PaneText(title, Modifier.weight(1f), size = 17.sp, weight = FontWeight.Bold)
        if (following) FollowCount(state)
        else PaneText("@${writers[state.account].handle}", color = c.muted, size = 12.sp)
        PaneIconButton(PaneIcons.Refresh, "刷新$title", enabled = !relay.busy) {
            state.scope.launch { relay.exchange(state) }
        }
    }
    if (following && ids.isNotEmpty()) NoteTabs(relay.followingView) {
        relay.followingView = it
        list.requestScrollToItem(0)
    }
    FeedLine()
    if (relay.error.isNotEmpty()) PaneText(relay.error, Modifier.padding(12.dp), color = c.danger)
    if (rows.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PaneText(when {
                relay.busy -> "正在读取$title…"
                ids.isNotEmpty() -> if (following) "暂无可见的关注动态" else "暂无可见的收藏"
                relay.statuses.none { it == "online" } -> "等待中继连接"
                following -> "还没有关注任何人"
                else -> "暂无收藏"
            }, color = c.muted)
            if (following) PaneButton("探索本机动态", style = PaneButtonStyle.Quiet) {
                relay.page = RelayPage.Inbox
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            items(rows, key = { it.eventId!! }) { FeedCard(state, it, "feed") }
            item("end") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    PaneText(if (following) "没有更多动态" else "没有更多收藏", color = c.muted, size = 13.sp)
                }
            }
        }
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
                if (state.mediaPreferences.avatars) Row(Modifier.padding(horizontal = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                    authors.forEach { FeedAvatar(state, it, 24.dp) }
                } else Spacer(Modifier.width(6.dp))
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
private fun FeedDetail(state: FeedState, pages: FeedMediaPages) = FeedPanel {
    val c = LocalPaneColors.current
    val profile = state.profile
    val selected = state.selected?.takeIf(state::listed)
    val reduced = paneReduceMotion()
    val back = remember { FocusRequester() }
    // Focus the heading. Focusing the icon automatically opens its tooltip
    // after 400 ms, swallowing the first Escape on the profile page.
    LaunchedEffect(profile) {
        if (profile != null) {
            withFrameNanos { }
            if (state.profile == profile) back.requestFocus()
        }
    }
    Row(Modifier.fillMaxWidth().height(49.dp).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        if (selected != null || profile != null) PaneIconButton(PaneIcons.Back,
            when (profile?.origin) {
                "follows" -> "返回关注列表"
                "mutes" -> "返回屏蔽列表"
                null -> "关闭详情"
                else -> "返回讨论"
            }) { state.back() }
        PaneText(if (profile == null) "笔记" else "作者", Modifier.weight(1f).padding(start = 4.dp)
            .then(if (profile != null) Modifier.focusRequester(back).focusable() else Modifier),
            size = 17.sp, weight = FontWeight.Bold)
        if (profile == null && selected != null) PaneIconButton(FeedGlyph.reply, "回复当前笔记") { state.edit(selected) }
    }
    FeedLine()
    key(profile, selected?.id) {
        // Pushing a new detail slides it in. Returning to the same discussion
        // restores its hit targets in place, even on the very first frame.
        // Capture this before the restored author consumes the focus request.
        var arrived by remember { mutableStateOf(profile == null && state.restoreFocus != null) }
        LaunchedEffect(Unit) { arrived = true }
        val progress = if (reduced) null else androidx.compose.animation.core.animateFloatAsState(
            if (arrived) 1f else 0f, tween(PaneMotion.Expand))
        Box(Modifier.fillMaxSize().graphicsLayer {
            val t = progress?.value ?: 1f
            alpha = .5f + t * .5f
            translationX = (1f - t) * 16.dp.toPx()
        }) {
            when {
                profile != null -> CompositionLocalProvider(LocalFeedMedia provides pages.author) {
                    FeedProfile(state, profile.writer)
                }
                selected == null -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    PaneIcon(FeedGlyph.reply, size = 42.dp, tint = c.muted)
                    PaneText("选择一条动态查看讨论", Modifier.padding(top = 14.dp), c.muted)
                }
                else -> CompositionLocalProvider(LocalFeedMedia provides pages.thread) {
                    FeedThread(state, selected)
                }
            }
        }
    }
}

@Composable
private fun FeedThread(state: FeedState, post: Entry) {
    val c = LocalPaneColors.current
    LaunchedEffect(post.id) { state.loadThread(post.id) }
    val responses = state.visibleReplies(post.id)
    val entries = remember(post, responses) { listOf(post) + responses.orEmpty() }
    PaneList(entries, { it.id }, Modifier.fillMaxSize(), 0.dp, state.thread(post.id)) { entry ->
        FeedCard(state, entry, if (entry == post) "note" else "comment")
        if (entry == post) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (responses != null) {
                    val participants = remember(responses) { responses.distinctBy { it.author }.take(3) }
                    if (state.mediaPreferences.avatars && participants.isNotEmpty()) PaneAvatarGroup(participants.map { writers[it.author].name }, size = 24.dp,
                        avatar = { FeedAvatar(state, participants[it].author, 24.dp) })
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
    val signed = state.tab == RELAY_TAB
    val mutual = signed && state.relay.role == "writer" && writer != state.account
    var view by remember(writer, state.account, mutual) { mutableStateOf(NoteView.Posts) }
    val list = remember(writer, state.account, mutual) { LazyListState() }
    val entries by remember(writer, state.account, signed, mutual) {
        derivedStateOf {
            if (signed) state.relay.authorRows(state, writer, view)
            else state.notes.filter { it.author == writer && it.threadId == null && state.visible(it, authorPage = true) }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item("author") {
            AuthorHeader(state, writer)
            if (signed) NoteTabs(view, mutual) {
                view = it
                list.requestScrollToItem(0)
            }
            FeedLine()
        }
        if (entries.isEmpty()) item("empty") {
            PaneText(if (view == NoteView.Mutual) "你们还没有互动" else "暂无动态", Modifier.padding(16.dp), color = LocalPaneColors.current.muted)
        }
        items(entries, key = { it.id }) { FeedCard(state, it, "author") }
    }
}

@Composable
internal fun FeedText(value: String, maxLines: Int = Int.MAX_VALUE,
    mentions: List<PaneReference> = emptyList(), onMention: ((Int) -> Unit)? = null, readOnly: Boolean = false) {
    val links = LocalFeedLinks.current
    PaneRichText(value, references = mentions, maxLines = maxLines,
        onReference = { ref ->
            val index = writers.indexOfFirst { it.handle == ref.id }
            if (index >= 0) onMention?.invoke(index)
        }, onLink = if (readOnly) null else { url -> links.menu = url })
}

@Composable
internal fun QuotedNote(state: FeedState, post: Entry, select: ((Entry) -> Unit)? = null) {
    val c = LocalPaneColors.current
    val shape = RoundedCornerShape(14.dp)
    if (!state.listed(post)) return
    val author = writers[post.author]
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, c.line, shape)
        .then(if (select == null) Modifier else Modifier.clickable(role = Role.Button) { select(post) })
        .padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            FeedAvatar(state, post.author, 26.dp, signed = post.eventId != null)
            PaneText(author.name, weight = FontWeight.SemiBold)
            PaneText("@${author.handle}", color = c.muted, size = 12.sp, maxLines = 1)
        }
        FeedText(state.inlineBody(post), maxLines = 6)
        post.quoted?.let { QuotedNote(state, it, select) }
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
    val canOpen = group == "feed" || (group == "author" && state.listed(post))
    val identity = "$group-${post.id}"
    val focus = remember { FocusRequester() }
    val reply = remember { FocusRequester() }
    LaunchedEffect(state.restoreFocus) {
        val restore = when (state.restoreFocus) {
            identity -> focus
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
                state.openFeedItem(post)
            } else Modifier)
        .padding(horizontal = 16.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AuthorLink(state, post.author, "$identity-user", "查看作者 ${author.name} ${post.id}",
                if (group == "comment") 36.dp else 40.dp, Modifier.weight(1f).padding(end = 8.dp)) {
                PaneText("@${author.handle}", color = c.muted, size = 12.sp, maxLines = 1)
            }
            PaneText(if (post.eventId != null) "✓ 已验签" else if (post.id > 1000) "刚刚" else "${kotlin.math.abs(post.id) % 57 + 1} 分钟前",
                color = c.muted, size = 12.sp, maxLines = 1)
            if (post.eventId != null && group != "author") AuthorActions(state, post.author, post.id)
        }
        if (post.parentEventId != null && post.parentId == null) PaneText("等待同步上级回复", color = c.muted, size = 12.sp)
        if (post.parentId != null && (post.parentId != post.threadId || group == "feed" || group == "author")) {
            val parent = if (post.eventId != null) state.relay.parentOf(post)
                else post.threadId?.let { root -> state.visibleReplies(root)?.find { it.id == post.parentId } }
            if (parent != null && state.listed(parent)) {
                PaneText("回复 @${writers[parent.author].handle} · ${state.inlineBody(parent)}",
                    color = c.muted, size = 12.sp, maxLines = 1)
            }
        }
        val gated = group == "author" && post.eventId != null &&
            author.handle in state.relay.mutes(state)?.targets.orEmpty()
        DeferredNote(gated, post, "此用户已被屏蔽") {
            FeedBody(post) { person -> state.profile = Profile(person, "$identity-user") }
        }
        if (post.image != null) FeedArt(state, post)
        if (group == "note" && post.id in 1..2) PaneMediaShelf()
        post.quoted?.let { QuotedNote(state, it, state::visit) }
        post.attached.forEach { PaneBadge(it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            val active = post.id in state.likes
            val saved = post.id in state.saved
            val id = kotlin.math.abs(post.id)
            val responses = when {
                post.eventId != null -> state.visibleReplies(post.threadId ?: post.id).orEmpty()
                    .count { it.parentEventId == post.eventId }
                group == "comment" -> 0
                else -> state.visibleReplies(post.id)?.size ?: 54
            }
            FeedAction(FeedGlyph.reply, "回复动态 ${post.id}", if (responses > 0) responses.toString() else "",
                modifier = Modifier.focusRequester(reply)) {
                state.edit(post, "$identity-reply")
            }
            if (post.eventId == null) FeedAction(FeedGlyph.heart, "喜欢动态 ${post.id}", (id * 17 % 80 + if (active) 1 else 0).toString(), active) {
                state.tap(state.likes, post.id)
            }
            if (post.eventId == null) FeedAction(FeedGlyph.bookmark, "收藏动态 ${post.id}", active = saved) { state.tap(state.saved, post.id) }
            if (post.eventId != null) BookmarkAction(state, post)
            if (post.eventId != null) PaneText("事件 · ${post.eventId.take(10)}", Modifier.weight(1f, fill = false),
                color = c.muted, size = 12.sp, maxLines = 1)
            if (canOpen) FeedAction(PaneIcons.ArrowUpRight, "查看讨论 ${post.id}") { state.openFeedItem(post) }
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
