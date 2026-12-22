@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlin.js.Promise
import kotlinx.coroutines.*

internal val chatModels = listOf("deepseek-flash High", "deepseek-flash", "deepseek-pro")
internal val chatAccess = listOf("仅可查看", "工作区内修改", "完全权限")
private val accessKeys = listOf("view", "workspace", "full")

private fun quote(value: String): String = js("JSON.stringify(value)")
private fun nonce(): String = js("""
    Array.from(crypto.getRandomValues(new Uint8Array(16)), n => n.toString(16).padStart(2, '0')).join('')
""")

/** Same immutable document is used for the local retry journal and Tauri delivery. */
internal data class StudioRequest(
    val session: String,
    val document: PaneEditorSnapshot,
    val model: Int,
    val permission: Int,
    val messageId: String = "",
) {
    fun encode(): String {
        val refs = document.references.joinToString(",") {
            """{"source":${quote(it.source)},"id":${quote(it.id)},"start":${it.start},"text":${quote(it.text)}}"""
        }
        return """{"workspace":"Notes","session":${quote(session)},"messageId":${quote(messageId)},
            "model":${quote(chatModels[model])},"permission":${quote(accessKeys[permission])},
            "revision":${document.revision},"text":${quote(document.text)},
            "selection":[${document.selection.start},${document.selection.end}],"references":[$refs]}"""
    }
}

internal data class StudioFile(val id: String, val bytes: Int, val content: String)
internal data class StudioReceipt(val sequence: Int, val request: StudioRequest, val files: List<StudioFile>)

private external interface RefWire : JsAny {
    val source: String
    val id: String
    val start: Int
    val text: String
}

private external interface RequestWire : JsAny {
    val session: String
    val messageId: String
    val model: String
    val permission: String
    val revision: Int
    val text: String
    val selection: JsArray<JsNumber>
    val references: JsArray<RefWire>
}

private external interface FileWire : JsAny {
    val id: String
    val bytes: Int
    val content: String
}

private external interface ReceiptWire : JsAny {
    val sequence: Int
    val request: RequestWire
    val files: JsArray<FileWire>
}

private external interface Ack : JsAny {
    val status: String
    val sequence: Int
    val duplicate: Boolean
}

private fun parseRequest(raw: String): RequestWire? = js("""
    (() => {
        try {
            const v = JSON.parse(raw)
            if (v.workspace !== "Notes" || typeof v.text !== "string" ||
                typeof v.messageId !== "string" || typeof v.session !== "string" ||
                typeof v.model !== "string" || typeof v.permission !== "string" ||
                !Number.isSafeInteger(v.revision) || v.revision < 0 || v.revision > 2147483647 ||
                !Array.isArray(v.selection) || v.selection.length !== 2 ||
                !v.selection.every(i => Number.isSafeInteger(i) && i >= 0 && i <= v.text.length) ||
                !Array.isArray(v.references) || !v.references.every(r =>
                    typeof r.source === "string" && typeof r.text === "string" &&
                    typeof r.id === "string" && Number.isSafeInteger(r.start) && r.start >= 0)) return null
            return v
        } catch { return null }
    })()
""")

private fun RequestWire.decode(): StudioRequest {
    val modelIndex = chatModels.indexOf(model)
    val modeIndex = accessKeys.indexOf(permission)
    require(modelIndex >= 0 && modeIndex >= 0)
    val ranges = List(references.length) { i ->
        val ref = references[i]!!
        PaneReference(ref.id, ref.text, ref.start, ref.source)
    }
    val range = TextRange(selection[0]!!.toInt(), selection[1]!!.toInt())
    return StudioRequest(session, PaneEditorSnapshot(text, range, ranges, revision.toLong()),
        modelIndex, modeIndex, messageId)
}

internal fun parseStudioDraft(id: String, raw: String): StudioRequest? =
    runCatching { parseRequest(raw)?.decode()?.takeIf { it.session == id } }.getOrNull()

// This command never invokes a model. A transport error leaves delivery indeterminate.
private fun submit(raw: String, mode: String): Promise<Ack> = js("""
    globalThis.__TAURI__.core.invoke("studio_submit", {request: JSON.parse(raw), mode})
        .then(ack => ({status:"ok", sequence:ack.sequence, duplicate:ack.duplicate}),
              error => ({status:typeof error === "string" ? error : "unknown", sequence:0, duplicate:false}))
""")
private fun readInbox(): Promise<JsArray<ReceiptWire>> = js("""
    globalThis.__TAURI__.core.invoke("studio_inbox")
""")

internal suspend fun studioReceipts(): List<StudioReceipt> {
    val data = readInbox().await()
    return List(data.length) { i ->
        val receipt = data[i]!!
        val files = List(receipt.files.length) { j ->
            val file = receipt.files[j]!!
            StudioFile(file.id, file.bytes, file.content)
        }
        val request = receipt.request.decode()
        check(receipt.sequence == i + 1 && files.map { it.id } ==
            request.document.references.filter { it.source == "file" }.map { it.id })
        StudioReceipt(receipt.sequence, request, files)
    }
}

/** One journal per session. A stale acknowledgement may update the inbox but never clear new input. */
internal class StudioHost(
    private val c: ChatSession,
    restored: StudioRequest?,
    private var unreadable: String?,
) {
    var working by mutableStateOf(false)
        private set
    var mode by mutableIntStateOf(0)
    var status by mutableStateOf(if (unreadable == null) "" else "旧草稿无法解析，原稿已保留")
    var inspecting by mutableStateOf(false)
    var selected by mutableStateOf<StudioReceipt?>(null)
    private var last = restored
    val items = mutableStateListOf<StudioReceipt>()

    private fun snapshot(): StudioRequest {
        val base = last
        val doc = c.editor.paneEditorSnapshot(c.references, base?.document?.revision ?: 0)
        val current = StudioRequest(c.id, doc, c.model, c.permission, base?.messageId.orEmpty())
        if (base == current) return base
        return current.copy(document = doc.copy(revision = doc.revision + 1), messageId = "").also { last = it }
    }

    fun saveDraft(): Boolean {
        if (c.editor.isPaneComposing) return false
        val value = snapshot()
        val encoded = value.takeIf { it.document.text.isNotEmpty() }?.encode()
        // Do not let the initial empty-editor emission delete a damaged or newer journal.
        unreadable?.let { raw ->
            if (encoded == null) return false
            if (!DraftStore.write("harness-recovery", "local", c.id + "/" + nonce(), raw)) {
                c.error = true
                return false
            }
            unreadable = null
            status = "旧草稿已单独备份"
        }
        c.error = !DraftStore.write("harness", "local", c.id, encoded)
        return !c.error
    }

    fun merge(records: List<StudioReceipt>, recovering: Boolean = false) {
        for (item in records) {
            if (item.request.session != c.id || items.any { it.sequence == item.sequence }) continue
            items.add(item)
            c.messages.add(ChatTurn("host/${item.sequence}", item.request.document.text, receipt = item))
        }
        // If the process died between durable append and ack, reconcile against the exact journal.
        if (recovering && !working && last?.messageId?.isNotEmpty() == true) {
            items.firstOrNull { it.request == last }?.let {
                settle(it.request)
                status = "已核对宿主收件 #${it.sequence}"
            }
        }
    }

    private fun settle(sent: StudioRequest): Boolean {
        if (c.editor.isPaneComposing || snapshot() != sent) return false
        if (!DraftStore.write("harness", "local", c.id, null)) {
            c.error = true
            return false
        }
        c.editor.edit { replace(0, length, "") }
        c.references.restore(emptyList())
        c.error = false
        return true
    }

    fun send(scope: CoroutineScope, replay: StudioReceipt? = null) {
        if (working || !KtPane.isDesktop || c.editor.isPaneComposing) return
        val current = replay?.request ?: snapshot()
        val sent = if (current.messageId.isNotEmpty()) current else current.copy(messageId = nonce())
        if (replay == null) {
            last = sent
            if (!saveDraft()) return
        }
        val policy = if (replay == null) listOf("normal", "delay", "refuse")[mode] else "normal"
        if (replay == null) mode = 0
        working = true
        status = "正在等待本地宿主收件…"
        scope.launch {
            try {
                val ack = submit(sent.encode(), policy).await()
                if (ack.status != "ok") {
                    status = when (ack.status) {
                        "refused" -> "宿主已拒收，草稿保留，可重新发送"
                        "invalid" -> "引用或内容无效，请检查文件和正文"
                        "conflict" -> "消息标识冲突，请核对宿主收件箱"
                        "full" -> "收件箱已满，草稿保留"
                        else -> "收件未确认，请核对收件箱后重试"
                    }
                    return@launch
                }
                // Acknowledgement and durable read-back use distinct Tauri commands.
                val records = studioReceipts()
                check(records.any { it.sequence == ack.sequence && it.request == sent })
                merge(records)
                val result = when {
                    replay != null -> "已核对重复提交"
                    !settle(sent) -> "已收件，保留新编辑"
                    ack.duplicate -> "已确认此前收件"
                    else -> "宿主已收件"
                }
                status = if (hasHarnessBridge()) "$result #${ack.sequence} · 本机回环" else "$result #${ack.sequence} · 未调用模型"
                if (replay == null && !ack.duplicate) {
                    c.harness.dispatch(scope, records.single { it.sequence == ack.sequence })
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                status = "无法核对收件，请刷新或重试"
            } finally {
                working = false
            }
        }
    }
}
