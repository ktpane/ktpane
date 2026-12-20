@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.runtime.*
import dev.ktpane.ui.PaneReference
import kotlin.js.Promise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await

internal const val RELAY_TAB = 3
internal const val RELAY_ROOT = -1000000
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
    val parent: String?
    val body: String
    val author: String
    val mentions: JsArray<RelayRef>
}
private external interface RelayBatch : JsAny {
    val rows: JsArray<RelayRow>
    val received: String?
    val revision: Int?
}
private fun sendRelay(payload: String): Promise<RelayBatch> = js("""
    globalThis.__TAURI__.core.invoke("feed_relay", {payload}).then(raw => JSON.parse(raw))
""")

@Stable
internal class FeedRelay {
    var entries by mutableStateOf(emptyList<Entry>())
        private set
    var receivedIndex = 0
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf("")
        private set

    suspend fun exchange(state: FeedState, draft: FeedDraft? = null): Boolean {
        if (busy) return false
        busy = true
        error = ""
        try {
            val payload = if (draft == null) """{"action":"read"}""" else {
                val parent = checkNotNull(draft.parent)
                val mentions = draft.mentions.joinToString(",") {
                    require(it.source == "people")
                    """{"id":${quoteFeed(it.id)},"start":${it.start}}"""
                }
                require(draft.files.isEmpty())
                """{"action":"reply","actor":${quoteFeed(writers[state.account].handle)},
                    "root":${quoteFeed(checkNotNull(parent.rootEventId))},
                    "parent":${quoteFeed(checkNotNull(parent.eventId))},
                    "body":${quoteFeed(draft.text)},"operation":${quoteFeed(draft.operation)},
                    "revision":${draft.revision},"mentions":[$mentions]}"""
            }
            val batch = sendRelay(payload).await()
            val byId = mutableMapOf<String, Int>()
            val all = List(batch.rows.length) { index ->
                val row = batch.rows[index]!!
                val id = RELAY_ROOT - index
                check(row.id !in byId)
                val parent = row.parent?.let { byId.getValue(it) }
                check((index == 0) == (parent == null))
                byId[row.id] = id
                val author = writers.indexOfFirst { it.handle == row.author }
                check(author >= 0)
                val refs = List(row.mentions.length) { i ->
                    val ref = row.mentions[i]!!
                    val label = "@" + writers.first { it.handle == ref.id }.name
                    check(row.body.startsWith(label, ref.start))
                    PaneReference(ref.id, label, ref.start, "people")
                }
                Entry(id, author, row.body, threadId = RELAY_ROOT.takeIf { index != 0 },
                    parentId = parent, mentions = refs, eventId = row.id, rootEventId = batch.rows[0]!!.id)
            }
            if (draft != null) {
                val got = all.single { it.eventId == batch.received }
                receivedIndex = all.indexOf(got)
                check(got.parentId == draft.parent?.id && got.body == draft.text && got.mentions == draft.mentions &&
                    got.author == state.account && draft.revision == batch.revision?.toLong())
            }
            entries = all
            state.replies[RELAY_ROOT] = all.drop(1)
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
