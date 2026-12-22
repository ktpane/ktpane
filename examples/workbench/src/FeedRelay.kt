@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import dev.ktpane.sdk.PaneHostStream
import dev.ktpane.ui.PaneReadingAnchor
import dev.ktpane.ui.PaneReference
import dev.ktpane.ui.readingAnchor
import dev.ktpane.ui.restoreAnchor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlin.js.Promise

internal const val RELAY_TAB = 3
internal const val RELAY_ROOT = -1000000
internal const val RELAY_POST = -999999
internal fun feedOperation(): String = js("""
    Array.from(crypto.getRandomValues(new Uint8Array(16)), n => n.toString(16).padStart(2, '0')).join('')
""")
private fun quoteFeed(value: String): String = js("JSON.stringify(value)")

private external interface RelayRef : JsAny {
    val id: String
    val start: Int
}
private external interface RelayRow : JsAny {
    val id: String
    val root: String
    val ordinal: Int
    val timestamp: Double
    val parent: String?
    val body: String
    val sensitive: Boolean
    val author: String
    val participants: JsArray<JsString>
    val raw: String?
    val mentions: JsArray<RelayRef>
}
private external interface RelayDelivery : JsAny {
    val id: String
    val ack: JsArray<JsBoolean>
    val required: Int
}
private external interface RelayProfile : JsAny {
    val actor: String
    val pubkey: String
    val picture: String
    val about: String
    val id: String
    val createdAt: Double
}
private external interface RelayMutes : JsAny {
    val actor: String
    val id: String
    val createdAt: Double
    val publicActors: JsArray<JsString>
    val privateActors: JsArray<JsString>
    val publicWords: JsArray<JsString>
    val privateWords: JsArray<JsString>
}
private external interface RelayList : JsAny {
    val actor: String
    val id: String
    val createdAt: Double
    val ids: JsArray<JsString>
}
internal data class ListRevision(val id: String, val created: Double, val ids: List<String>)
private external interface RelayBatch : JsAny {
    val rows: JsArray<RelayRow>
    val profiles: JsArray<RelayProfile>?
    val bookmarks: RelayList?
    val follows: RelayList?
    val mutes: RelayMutes?
    val received: String?
    val revision: Int?
    val pending: JsArray<RelayDelivery>
    val delivery: RelayDelivery?
    val modes: JsArray<JsString>
    val sent: Int
}
private external interface RelayUpdate : JsAny {
    val source: Int
    val state: String
    val rows: JsArray<RelayRow>
    val profiles: JsArray<RelayProfile>?
    val bookmarks: RelayList?
    val follows: RelayList?
    val mutes: RelayMutes?
}
private fun parseUpdate(value: String): RelayUpdate = js("JSON.parse(value)")
private fun sendRelay(payload: String): Promise<RelayBatch> = js("""
    globalThis.__TAURI__.core.invoke("feed_relay", {payload}).then(raw => JSON.parse(raw))
""")

internal data class FeedDelivery(val id: String, val ack: List<Boolean>, val required: Int) {
    val count get() = ack.count { it }
    val confirmed get() = count >= required
    val summary get() = "$count/${ack.size} 签收 · 需 $required"
}
private fun RelayDelivery.status() =
    FeedDelivery(id, List(ack.length) { ack[it]!!.toBoolean() }, required)

private data class SignedNote(
    val ordinal: Int, val event: String, val root: String, val parent: String?, val created: Double,
    val author: Int, val text: String, val refs: List<PaneReference>, val sensitive: Boolean,
    val participants: Set<String>, val raw: String?,
) {
    // The host persists one number per full ID for alpha.2 draft compatibility.
    val id get() = RELAY_ROOT - ordinal
}

private fun RelayRow.decode(): SignedNote {
    val writer = writers.indexOfFirst { it.handle == author }
    check(writer >= 0 && ordinal >= 0 && id.length == 64 && root.length == 64)
    val refs = List(mentions.length) { index ->
        val ref = mentions[index]!!
        val label = "@" + writers.first { it.handle == ref.id }.name
        check(body.startsWith(label, ref.start))
        PaneReference(ref.id, label, ref.start, "people")
    }
    return SignedNote(ordinal, id, root, parent, timestamp, writer, body, refs, sensitive,
        List(participants.length) { participants[it]!!.toString() }.toSet(), raw)
}

internal data class AuthorInfo(
    val pubkey: String, val picture: String, val about: String, val id: String, val createdAt: Double,
)

@Stable
internal class FeedRelay(private val listed: (Entry) -> Boolean) {
    private val index = mutableMapOf<String, SignedNote>()
    private val profiles = mutableStateMapOf<String, AuthorInfo>()
    fun profile(writer: Int) = profiles[writers[writer].handle]

    // A reconnect can replay older metadata after a successful save. Keep
    // the replacement order independent of delivery order and note ordinals.
    private fun receiveProfiles(items: JsArray<RelayProfile>?) {
        if (items == null) return
        for (i in 0 until items.length) {
            val next = items[i]!!
            if (writers.none { it.handle == next.actor } || next.pubkey.length != 64 || next.id.length != 64) continue
            val old = profiles[next.actor]
            if (old != null && (old.pubkey != next.pubkey || old.createdAt > next.createdAt ||
                    (old.createdAt == next.createdAt && old.id <= next.id))) continue
            profiles[next.actor] = AuthorInfo(next.pubkey, next.picture, next.about, next.id, next.createdAt)
        }
    }
    private val filters = mutableStateMapOf<String, MuteRevision>()
    private var loadedFor by mutableStateOf<String?>(null)
    fun ready(state: FeedState) = loadedFor == identity(state)
    fun mutes(state: FeedState) = filters[identity(state)]
    var changingMute by mutableStateOf(false)
        private set
    var mutePrompt by mutableStateOf<MuteChange?>(null)
    var managingMutes by mutableStateOf(false)
    var muteError by mutableStateOf("")

    private fun receiveMutes(actor: String, input: RelayMutes?) {
        if (input == null || actor != input.actor || input.id.length != 64) return
        val old = filters[actor]
        if (old != null && (old.created > input.createdAt ||
                (old.created == input.createdAt && old.id <= input.id))) return
        val targets = buildMap {
            for (i in 0 until input.privateActors.length) put(input.privateActors[i]!!.toString(), MuteMode.Private)
            for (i in 0 until input.publicActors.length) put(input.publicActors[i]!!.toString(), MuteMode.Public)
        }
        fun words(items: JsArray<JsString>) = List(items.length) { items[it]!!.toString() }
        filters[actor] = MuteRevision(input.id, input.createdAt, targets, words(input.privateWords), words(input.publicWords))
    }

    // Authors and words share one revision. Verify both the event and its projected effect.
    private suspend fun commitMute(
        state: FeedState, owner: String, previous: String?, edit: String, applied: (MuteRevision) -> Boolean,
    ): Boolean {
        if (identity(state) != owner || role != "writer" || !ready(state) || state.tab != RELAY_TAB ||
            busy || changingMute) return false
        val generation = epoch
        changingMute = true
        fun active() = generation == epoch && owner == identity(state) && state.tab == RELAY_TAB
        try {
            val base = previous?.let(::quoteFeed) ?: "null"
            val batch = sendRelay("""{"actor":${quoteFeed(owner)},"previous":$base,$edit}""").await()
            if (!active()) return false
            receiveMutes(owner, batch.mutes)
            val result = filters[owner] ?: return false
            return batch.received == result.id && applied(result)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return false
        } finally {
            changingMute = false
        }
    }

    suspend fun changeMute(state: FeedState, request: MuteChange) {
        if (request.target == request.owner) return
        muteError = ""
        val generation = epoch
        val edit = """"action":"mute","target":${quoteFeed(request.target)},"visibility":"${request.mode.key}""""
        val ok = commitMute(state, request.owner, request.previous, edit) {
            (it.targets[request.target] ?: MuteMode.Remove) == request.mode
        }
        if (generation != epoch || identity(state) != request.owner || state.tab != RELAY_TAB) return
        if (ok) {
            mutePrompt = null
            state.toast.show(if (request.mode == MuteMode.Remove) "已解除屏蔽" else "已更新屏蔽列表")
        } else muteError = "未确认屏蔽变更，请刷新中继后重试"
    }

    suspend fun changeWord(state: FeedState, request: WordChange): Boolean {
        val edit = """"action":"muteword","word":${quoteFeed(request.word)},"private":${request.hidden},"add":${request.add}"""
        return commitMute(state, request.owner, request.previous, edit) {
            (request.word in it.words(request.hidden)) == request.add
        }
    }

    private val saved = mutableStateMapOf<String, ListRevision>()
    private val contacts = mutableStateMapOf<String, ListRevision>()
    var page by mutableStateOf(RelayPage.Inbox)
    var followingView by mutableStateOf(NoteView.Posts)
    private val positions = mutableMapOf<Pair<String, RelayPage>, LazyListState>()
    fun listPosition(state: FeedState) = positions.getOrPut(identity(state) to page) { LazyListState() }
    var followPrompt by mutableStateOf<FollowChange?>(null)
    var managingFollows by mutableStateOf(false)
    var followError by mutableStateOf("")
    var saving by mutableStateOf<String?>(null)
        private set
    fun savedIds(state: FeedState): List<String> = saved[identity(state)]?.ids.orEmpty()
    fun follows(state: FeedState) = contacts[identity(state)]
    private fun notes(view: NoteView) = if (view == NoteView.Posts) sortedRoots else sortedEntries

    fun followingRows(state: FeedState): List<Entry> {
        val authors = follows(state)?.ids.orEmpty()
        if (authors.isEmpty()) return emptyList()
        return notes(followingView).filter {
            (it.author == state.account || writers[it.author].handle in authors) && listed(it)
        }
    }

    fun authorRows(state: FeedState, writer: Int, view: NoteView): List<Entry> {
        val account = state.account
        if (view == NoteView.Mutual && (writer == account || role != "writer")) return emptyList()
        return notes(view).filter { post ->
            val matches = if (view != NoteView.Mutual) post.author == writer else {
                val tags = post.participants.orEmpty()
                (post.author == writer && writers[account].handle in tags) ||
                    (post.author == account && writers[writer].handle in tags)
            }
            matches && state.visible(post, authorPage = true)
        }
    }

    private fun receiveList(actor: String, input: RelayList?, store: MutableMap<String, ListRevision>) {
        if (input == null || actor != input.actor || input.id.length != 64) return
        val old = store[actor]
        if (old != null && (old.created > input.createdAt ||
                (old.created == input.createdAt && old.id <= input.id))) return
        store[actor] = ListRevision(input.id, input.createdAt, List(input.ids.length) { input.ids[it]!!.toString() })
    }

    // A removal may unmount its row before IPC returns. Keep the operation in the page scope.
    private suspend fun commitList(
        state: FeedState, actor: String, member: String, value: Boolean, revision: String?, follow: Boolean,
    ) {
        if (role != "writer" || !ready(state) || state.tab != RELAY_TAB || busy || saving != null ||
            actor != identity(state) || (follow && member == actor)) return
        val store = if (follow) contacts else saved
        val generation = epoch
        val previous = revision?.let(::quoteFeed) ?: "null"
        val edit = if (follow) """"action":"follow","target":${quoteFeed(member)},"following":$value"""
            else """"action":"bookmark","id":${quoteFeed(member)},"saved":$value"""
        saving = member
        fun active() = generation == epoch && actor == identity(state) && state.tab == RELAY_TAB
        try {
            val batch = sendRelay("""{"actor":${quoteFeed(actor)},"previous":$previous,$edit}""").await()
            if (!active()) return
            receiveList(actor, if (follow) batch.follows else batch.bookmarks, store)
            val list = checkNotNull(store[actor])
            check(batch.received == list.id && (member in list.ids) == value)
            if (follow) {
                followPrompt = null
                state.toast.show(if (value) "已关注 @$member" else "已取消关注 @$member")
            } else state.toast.show(if (value) "已收藏" else "已取消收藏")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            if (active()) {
                if (follow) followError = "未确认对 @$member 的更改，请刷新中继后重试"
                else state.toast.show("未确认收藏变更，请刷新中继后重试")
            }
        } finally {
            saving = null
        }
    }

    suspend fun setBookmark(state: FeedState, post: Entry, value: Boolean) {
        val id = post.eventId ?: return
        commitList(state, identity(state), id, value, saved[identity(state)]?.id, false)
    }

    suspend fun setFollow(state: FeedState, request: FollowChange) {
        followError = ""
        commitList(state, request.actor, request.target, request.following, request.previous, true)
    }

    private val owner by lazy { feedOperation() }
    private var epoch = 0
    private var initialized = false
    var entries by mutableStateOf(emptyList<Entry>())
        private set
    val timeline = LazyListState()
    private var loadedRoots by mutableStateOf(emptyList<Entry>())
    val roots by derivedStateOf { loadedRoots.filter(listed) }
    private val unread = mutableStateMapOf<String, Int>()
    private val visibleUnread by derivedStateOf {
        if (unread.isEmpty()) emptyList() else entries.filter { it.eventId in unread && listed(it) }
    }
    val unreadCount get() = visibleUnread.size
    val unreadAuthors get() = visibleUnread.map { it.author }.distinct()
    var back by mutableStateOf<PaneReadingAnchor?>(null)
        private set
    var pending by mutableStateOf(emptyList<FeedDelivery>())
        private set
    var delivery by mutableStateOf<FeedDelivery?>(null)
        private set
    var received by mutableStateOf<Entry?>(null)
        private set
    val statuses = mutableStateListOf("connecting", "connecting", "connecting", "connecting")
    var modes by mutableStateOf(List(4) { "online" })
        private set
    var targets by mutableIntStateOf(4)
    var role by mutableStateOf("writer")
    var settings by mutableStateOf(false)
    var media by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set

    private fun identity(state: FeedState) = if (role == "writer") writers[state.account].handle else role

    /** A source can send history again on reconnect. Keep the union by event ID,
     * including orphans. Re-project references when their parents arrive. */
    private fun merge(state: FeedState, rows: JsArray<RelayRow>, notify: Boolean) {
        var added = false
        for (i in 0 until rows.length) {
            val raw = rows[i]!!
            if (raw.id in index) continue
            val note = raw.decode()
            index[note.event] = note
            if (notify && note.parent == null) unread[note.event] = note.author
            added = true
        }
        if (!added) return
        entries = index.values.sortedBy { it.ordinal }.map { note ->
            val thread = if (note.parent == null) null else index[note.root]?.id
            Entry(note.id, note.author, note.text, threadId = thread,
                parentId = note.parent?.let { index[it]?.id }, mentions = note.refs,
                eventId = note.event, rootEventId = note.root, parentEventId = note.parent, sensitive = note.sensitive,
                participants = note.participants, signedText = note.raw)
        }
        val replies = entries.filter { it.threadId != null }.groupBy { it.threadId }
        for (root in entries) {
            if (root.eventId == root.rootEventId) state.replies[root.id] = replies[root.id].orEmpty()
        }
        updateRoots()
    }

    private val sortedEntries by derivedStateOf {
        entries.sortedWith(compareByDescending<Entry> { index[it.eventId]?.created }.thenBy { it.id })
    }

    private val sortedRoots by derivedStateOf { sortedEntries.filter { it.eventId == it.rootEventId } }
    private val byOrdinal by derivedStateOf { entries.associateBy { it.id } }
    fun parentOf(post: Entry) = post.parentId?.let(byOrdinal::get)

    private fun updateRoots() { loadedRoots = sortedRoots.filter { it.eventId !in unread } }

    fun reveal() {
        back = timeline.readingAnchor()
        unread.clear()
        updateRoots()
        timeline.requestScrollToItem(0)
    }

    suspend fun returnToReading() {
        val anchor = back ?: return
        back = null
        timeline.restoreAnchor(anchor, roots.map { it.id })
    }

    suspend fun observe(state: FeedState, openFirst: Boolean) {
        val generation = ++epoch
        val actor = identity(state)
        val initial = !initialized
        followingView = NoteView.Posts
        followPrompt = null
        managingFollows = false
        followError = ""
        mutePrompt = null
        managingMutes = false
        muteError = ""
        delivery = null
        pending = emptyList()
        for (i in statuses.indices) statuses[i] = "connecting"
        val stream = PaneHostStream(owner, generation, ::parseUpdate, receive = { update ->
            if (generation == epoch && actor == identity(state) && state.tab == RELAY_TAB) {
                statuses[update.source] = if (update.state == "live") "online" else update.state
                receiveProfiles(update.profiles)
                receiveList(actor, update.bookmarks, saved)
                receiveList(actor, update.follows, contacts)
                receiveMutes(actor, update.mutes)
                merge(state, update.rows, notify = true)
            }
        }, failure = {
            if (generation == epoch) for (i in statuses.indices) statuses[i] = "manual"
        })
        try {
            // A new route can arrive before a producer finishes its previous
            // request. Do not silently skip registration when that happens.
            snapshotFlow { busy }.first { !it }
            if (!exchange(state, command = """{"action":"switch","actor":${quoteFeed(actor)}}""")) return
            if (initial && openFirst && state.tab == RELAY_TAB) {
                entries.firstOrNull { it.eventId == it.rootEventId && listed(it) }?.let(state::visit)
            }
            initialized = true
            stream.open("feed_watch", "feed_unwatch")
            awaitCancellation()
        } finally {
            stream.cancel()
        }
    }

    suspend fun network(state: FeedState, source: Int, mode: String) {
        exchange(state, command = """{"action":"network","source":$source,"mode":${quoteFeed(mode)}}""")
    }

    suspend fun saveProfile(state: FeedState, picture: String, about: String): Boolean {
        if (role != "writer" || state.tab != RELAY_TAB || busy) return false
        val writer = state.account
        val generation = epoch
        val actor = quoteFeed(identity(state))
        busy = true
        try {
            val result = sendRelay("""{"action":"profile","actor":$actor,
                "picture":${quoteFeed(picture)},"about":${quoteFeed(about)}}""").await()
            if (generation != epoch || state.account != writer || role != "writer" || state.tab != RELAY_TAB) return false
            receiveProfiles(result.profiles)
            val saved = profile(writer) ?: return false
            return result.received == saved.id && saved.picture == picture && saved.about == about
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return false
        } finally {
            busy = false
        }
    }

    suspend fun retry(state: FeedState, event: String) {
        val actor = identity(state)
        val cmd = """{"action":"retry","actor":${quoteFeed(actor)},"id":${quoteFeed(event)}}"""
        if (exchange(state, command = cmd)) {
            state.toast.show(if (delivery?.confirmed == true) "已达到签收数量" else "仍有目标未确认")
        }
    }

    suspend fun sample(state: FeedState, count: Int) {
        if (busy) return
        busy = true
        try {
            val result = sendRelay("""{"action":"sample","count":$count}""").await()
            state.toast.show("本机测试作者已投递 ${result.sent} 条动态")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            state.toast.show("测试投递失败")
        } finally {
            busy = false
        }
    }

    suspend fun exchange(state: FeedState, draft: FeedDraft? = null, command: String? = null): Boolean {
        if (busy) return false
        busy = true
        error = ""
        val actor = identity(state)
        val generation = epoch
        try {
            val payload = if (draft == null) command ?: """{"action":"read"}""" else {
                val parent = draft.parent
                val mentions = draft.mentions.joinToString(",") {
                    require(it.source == "people")
                    """{"id":${quoteFeed(it.id)},"start":${it.start}}"""
                }
                require(draft.files.isEmpty() && role == "writer")
                val route = if (draft.relayPost) "publish" else "reply"
                """{"action":"$route","actor":${quoteFeed(actor)},"targets":$targets,
                    "root":${quoteFeed(parent?.rootEventId.orEmpty())},
                    "parent":${quoteFeed(parent?.eventId.orEmpty())},
                    "body":${quoteFeed(draft.text)},"operation":${quoteFeed(draft.operation)},
                    "revision":${draft.revision},"sensitive":${draft.sensitive},"mentions":[$mentions]}"""
            }
            val batch = sendRelay(payload).await()
            if (generation != epoch || identity(state) != actor) return false
            modes = List(batch.modes.length) { batch.modes[it]!!.toString() }
            pending = List(batch.pending.length) { batch.pending[it]!!.status() }
            batch.delivery?.let { delivery = it.status() }
            receiveProfiles(batch.profiles)
            receiveList(actor, batch.bookmarks, saved)
            receiveList(actor, batch.follows, contacts)
            receiveMutes(actor, batch.mutes)
            loadedFor = actor
            merge(state, batch.rows, notify = initialized && draft == null)
            if (draft != null) {
                if (batch.received == null) {
                    error = "未取得可验证的回执 · ${delivery?.summary.orEmpty()}。可保存草稿后重试。"
                    return false
                }
                val got = entries.single { it.eventId == batch.received }
                check(got.parentEventId == draft.parent?.eventId && got.body == draft.text &&
                    got.sensitive == draft.sensitive && got.mentions == draft.mentions && got.author == state.account &&
                    draft.revision == batch.revision?.toLong())
                if (unread.remove(got.eventId) != null) updateRoots()
                received = got
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            error = if (draft == null) "无法读取中继。检查是否有其他实例正在运行。"
                else "未取得可验证的回执，已保存草稿。可用同一内容重试。"
            return false
        } finally {
            busy = false
        }
    }
}
