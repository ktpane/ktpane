package dev.ktpane.app

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import dev.ktpane.ui.*
import dev.ktpane.sdk.KtPane
import kotlinx.coroutines.delay

internal data class Writer(val name: String, val handle: String, val bio: String)
internal val writers = listOf(
    Writer("林澈", "lin", "在湖泊与山脊之间，收集日落后的蓝色。"),
    Writer("小满", "xiaoman", "手帐、咖啡，和老街上的小动物。"),
    Writer("阿南", "nan", "周末徒步，在城市边缘找路。"),
    Writer("夏予", "summer", "用声音记录四季。"),
    Writer("小满", "mika", "北方来信 · 独立插画师"),
    Writer("野风", "yefeng", "木工学徒，偶尔修理旧自行车。"),
    Writer("周末", "weekend", "骑车去远方。"),
    Writer("迟雨", "yu", "和猫一起生活。"),
)
private val paragraphs = listOf(
    "赶上了蓝调时刻。湖面安静得像一面镜子，最后一点风也停了。\n#山野日记  #暮色",
    "翻出去年秋天的手帐。最想重走的是从松林到灯塔的那一段。有人走过反方向吗？",
    "天刚亮，面包店的灯先亮了。热法棍和今天的第一杯手冲。☕",
    "沿着河堤骑了二十公里，录到一段芦苇被风吹响的声音，像雨落在屋顶。 #声音地图",
    "新画里的天空试了几种颜色，最后还是选了带一点紫的蓝。你们喜欢哪一种？",
    "给旧车换了条链条，回来的路上特意绕远。修好一件旧东西真让人高兴。",
    "今天不看配速，走到哪儿算哪儿。🚲  #周末出逃",
    "雨后，院子里的薄荷又冒了几片新叶。",
    "把小路画进地图，顺手给每条岔路标了方向。下次迷路就去找那棵最高的水杉。",
    "晨跑的时候路过一条还没醒来的小巷，窗台上只有两只小猫在认真看我。",
    "这次徒步不带相机，只带了一支铅笔。回来一看，记得最清楚的反倒是光的方向。",
    "傍晚的风穿过站台，车窗上映出两重夕阳。 #在路上",
)
internal data class Entry(
    val id: Int, val author: Int, val body: String, val image: Int? = null,
    val quoted: Entry? = null, val attached: List<String> = emptyList(),
    val threadId: Int? = null, val parentId: Int? = null,
    val mentions: List<PaneReference> = emptyList(),
    // Signed event identity survives process restarts. Local integer keys belong to list rendering.
    val eventId: String? = null, val rootEventId: String? = null, val parentEventId: String? = null,
    val sensitive: Boolean = false,
    val participants: Set<String>? = null, val signedText: String? = null,
)
private val quotes = listOf(
    Entry(9001, 2, "灯塔往南四公里是旧码头，坐末班渡轮回来刚好能看到日落。 #徒步路线",
        quoted = Entry(9002, 3, "有一条小路藏在松树后面，路口有蓝色的标记。")),
    Entry(9003, 4, "下周的写生活动改到南岸，欢迎带上自己的画本。"),
)

private val discussion = listOf(
    "这一刻的颜色太漂亮了！", "在北岸吗？上周去的时候还在下雨。", "像一张刚刚洗出来的胶片。🌙",
    "我从另一侧走过，清晨有雾的时候风景也很好。", "好喜欢这样的记录，收藏了。", "晚一点去会遇到萤火虫，记得带外套。",
    "原来从这里还能看到远山。", "计划周六出发，顺便走一趟东边的步道。", "上次去时碰见两只白鹭，真安静啊。",
)
internal fun syntheticEntry(id: Int): Entry {
    quotes.forEach { if (id == it.id) return it; if (id == it.quoted?.id) return it.quoted }
    val n = (id - 1).coerceAtLeast(0)
    val who = if (id > 1000) n % 2 else n % writers.size
    val text = when {
        id == 9 -> paragraphs[n] + "\n\n" + paragraphs.joinToString("\n\n")
        id == 10 -> paragraphs[n] + "\nhttps://offline.invalid/" + "mountains".repeat(11)
        id <= 12 -> paragraphs[n]
        else -> "第 ${id} 天 · " + paragraphs[(n + n / 12) % paragraphs.size]
    }
    return Entry(id, who, text, image = if (n % 4 == 0 || id > 1000) n / 4 % 3 else null,
        quoted = if (n % 6 == 1) quotes[(n / 6) % 2] else null)
}

internal data class Profile(val writer: Int, val origin: String)
internal data class FeedReturn(val anchor: PaneReadingAnchor, val tab: Int, val query: String)

@Stable
internal class FeedState(val scope: kotlinx.coroutines.CoroutineScope) {
    val notes = List(1000) { syntheticEntry(it + 1) }.toMutableStateList()
    private val pending = mutableStateMapOf<Int, Entry>()
    private var nextId = 1001
    var nextLocal by mutableIntStateOf(20000)
    val pendingCount get() = pending.size
    val pendingAuthors get() = pending.values.map { it.author }.distinct().take(3)
    val timeline = LazyListState()
    val threads = mutableMapOf<Int, LazyListState>()
    fun thread(id: Int) = threads.getOrPut(id) { LazyListState() }
    var selected by mutableStateOf<Entry?>(null)
    var profile by mutableStateOf<Profile?>(null)
    var restoreFocus by mutableStateOf<String?>(null)
    var returnTo by mutableStateOf<FeedReturn?>(null)
    var account by mutableIntStateOf(6)
    val toast = PaneToastState()
    private val bookmarks = mapOf(6 to mutableStateListOf(2, 5, 8, 13), 7 to mutableStateListOf<Int>())
    private val hearts = mapOf(6 to mutableStateListOf<Int>(), 7 to mutableStateListOf<Int>())
    private val follows = mapOf(6 to mutableStateListOf(0, 1, 3), 7 to mutableStateListOf<Int>())
    val saved get() = bookmarks.getValue(account)
    val likes get() = hearts.getValue(account)
    val following get() = follows.getValue(account)
    val replies = mutableStateMapOf<Int, List<Entry>>()
    val search = TextFieldState()
    val mediaPreferences = FeedMediaPreferences()
    val relay = FeedRelay(::listed)

    fun listed(post: Entry) = visible(post, authorPage = false)

    // Jumble still shows individual gated cards on an explicitly opened profile.
    fun visible(post: Entry, authorPage: Boolean): Boolean {
        if (post.eventId != null) {
            if (!relay.ready(this)) return false
            val filters = relay.mutes(this)
            // NoteList checks the original event content, even for the current author.
            if (filters != null && filters.allWords.isNotEmpty()) {
                val original = if (post.participants != null) post
                    else relay.entries.firstOrNull { it.eventId == post.eventId } ?: return false
                val content = (original.signedText ?: original.body).lowercase()
                if (filters.allWords.any { it in content }) return false
            }
            if (relay.role == "writer" && post.author == account) return true
            if (post.sensitive && mediaPreferences.warnings == WarningMode.Hide) return false
            if (authorPage) return true
            val muted = filters?.targets.orEmpty()
            if (writers[post.author].handle in muted) return false
            if (mediaPreferences.hideMentions && muted.isNotEmpty()) {
                // A restored draft can contain an older projection of its parent.
                val tags = post.participants ?: relay.entries.firstOrNull { it.eventId == post.eventId }?.participants ?: return false
                if (tags.any { it in muted }) return false
            }
        }
        return !post.sensitive || mediaPreferences.warnings != WarningMode.Hide
    }
    fun inlineBody(post: Entry): String = when {
        !listed(post) -> "内容已隐藏"
        post.sensitive && mediaPreferences.warnings != WarningMode.Show -> "敏感内容已隐藏"
        else -> post.body
    }
    fun visibleReplies(id: Int) = replies[id]?.let { list ->
        if (id <= RELAY_ROOT || mediaPreferences.warnings == WarningMode.Hide) list.filter(::listed) else list
    }

    var tab by mutableIntStateOf(if (KtPane.isDesktop) RELAY_TAB else 0)
    var compact by mutableStateOf(false)
    var split by mutableStateOf(true)
    var photo by mutableStateOf<Int?>(null)
    var media by mutableIntStateOf(0)
    val lateMedia = mutableStateMapOf<Int, Int>()
    var composer by mutableStateOf<FeedEditor?>(null)
    var draftsOpen by mutableStateOf(false)
    var closeWindow by mutableStateOf(false)
    val drafts = mutableStateMapOf<Int, FeedDraft>()

    init { syncDrafts() }

    fun syncDrafts() {
        drafts.clear()
        if (tab == RELAY_TAB && relay.role != "writer") return
        val owner = writers[account].handle
        for (target in DraftStore.keys("feed", owner)) {
            val id = target.toIntOrNull() ?: continue
            val data = DraftStore.read("feed", owner, target) ?: continue
            decodeFeedDraft(data)?.let { drafts[id] = it }
        }
    }

    fun edit(post: Entry?, origin: String? = null, relayPost: Boolean = false) {
        if ((post?.eventId != null || relayPost) && relay.role != "writer") {
            relay.settings = true
            toast.show("请先选择可签名的本机身份")
            return
        }
        if (post?.eventId != null && relay.entries.none { it.id == post.id && it.eventId == post.eventId }) {
            toast.show("原讨论尚未载入，请先刷新本机中继")
            return
        }
        val id = post?.id ?: if (relayPost) RELAY_POST else 0
        val saved = drafts[id]
        if (saved != null && saved.parent?.eventId != post?.eventId) {
            toast.show("原讨论与草稿目标不一致，已保留草稿")
            return
        }
        // A legacy draft can contain a stale quote. Always use the verified parent.
        val current = if (post?.eventId != null) relay.entries.first { it.eventId == post.eventId } else post
        if (current != null && !listed(current)) {
            toast.show("原讨论已被内容设置隐藏")
            return
        }
        composer = FeedEditor(account, current, saved, origin, relayPost)
        draftsOpen = false
    }

    fun visit(note: Entry) {
        selected = note
        profile = null
    }

    fun back() {
        val person = profile
        if (person != null) {
            if (person.origin == "mutes" && tab == RELAY_TAB && relay.role == "writer")
                relay.managingMutes = true
            else if (person.origin == "follows" && tab == RELAY_TAB && relay.role == "writer")
                relay.managingFollows = true
            else restoreFocus = person.origin
            profile = null
        } else {
            restoreFocus = selected?.id?.let { "feed-$it" }
            selected = null
        }
    }

    fun tap(ids: MutableList<Int>, id: Int) {
        if (!ids.remove(id)) ids.add(id)
    }

    suspend fun queue(count: Int) {
        val batch = List(count) { syntheticEntry(nextId++) }
        // Retries arrive in the same batch with their original identities.
        for (event in batch + batch.take(20)) pending[event.id] = event
        if (count == 100) {
            // Replay thumbnail completions in reverse request order near the
            // current viewport. All placeholders use the same aspect ratio.
            val start = timeline.firstVisibleItemIndex
            val pendingMedia = notes.withIndex().filter { it.value.image != null }
                .sortedBy { kotlin.math.abs(it.index - start) }.take(20).map { it.value }
            for (post in pendingMedia.reversed()) {
                delay(25)
                lateMedia[post.id] = ((lateMedia[post.id] ?: post.image!!) + 1) % 3
            }
        }
    }

    suspend fun reveal() {
        returnTo = timeline.readingAnchor()?.let { FeedReturn(it, tab, search.text.toString()) }
        tab = 0
        search.edit { replace(0, length, "") }
        notes.addAll(0, pending.values.sortedByDescending { it.id })
        pending.clear()
        timeline.requestScrollToItem(0)
    }

    suspend fun loadThread(id: Int) {
        if (id <= RELAY_ROOT || replies.containsKey(id)) return
        delay(360)
        if (!replies.containsKey(id)) {
            replies[id] = List(54) { i ->
                val who = (i + 1) % writers.size
                Entry(-100 * id - i - 1, who, discussion[i % discussion.size], threadId = id)
            }
        }
    }
}
