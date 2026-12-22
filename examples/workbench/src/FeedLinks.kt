@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlin.js.Promise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.coroutines.launch

private external interface Summary : JsAny {
    val title: String?
    val description: String?
    val image: String?
}

private external interface Lookup : JsAny {
    val ready: Promise<Summary>
    fun release()
}

private external interface Scout : JsAny {
    fun acquire(url: String): Lookup
}

// Each identity owns a bounded cache. Concurrent views share a request, and
// withdrawing the last view aborts it. A failed lookup can be retried on remount.
private fun scout(): Scout = js("""
    (() => {
        const entries = new Map()
        const field = (s,n) => typeof s === 'string' ? s.slice(0,n) : null
        async function read(url,signal) {
            const response = await fetch('https://scout.jumble.social/?url='+encodeURIComponent(url),
                {signal, mode:'cors', redirect:'error', credentials:'omit', referrerPolicy:'no-referrer', headers:{accept:'application/json'}})
            if (!response.ok || !response.body) throw Error('unavailable')
            const reader=response.body.getReader(), decoder=new TextDecoder()
            let bytes=0, text=''
            while(true) {
                const part=await reader.read()
                if (part.done) break
                bytes+=part.value.byteLength
                if (bytes>65536) { await reader.cancel(); throw Error('too large') }
                text+=decoder.decode(part.value,{stream:true})
            }
            const data=JSON.parse(text+decoder.decode())
            return {title:field(data.title,300),description:field(data.description,700),image:field(data.image,2048)}
        }
        return {acquire(url) {
            let item=entries.get(url)
            if (!item) {
                const controller=new AbortController()
                item={controller,refs:0,done:false}
                const timer=setTimeout(()=>controller.abort(),15000)
                const forget=()=>{ if(entries.get(url)===item) entries.delete(url) }
                item.ready=read(url,controller.signal).catch(()=>{forget();return {title:null,description:null,image:null}})
                    .finally(()=>{
                        clearTimeout(timer)
                        item.done=true
                        for(const [key,v] of entries) {
                            if(entries.size<=128) break
                            if(v.done) entries.delete(key)
                        }
                    })
                entries.set(url,item)
            }
            item.refs++
            return {ready:item.ready,release(){
                if(--item.refs===0 && !item.done){
                    entries.delete(url)
                    item.controller.abort()
                }
            }}
        }}
    })()
""")

private fun validLink(url: String): Boolean = js("""
    (() => {
      try {
        const u = new URL(url)
        return url.length<=2048 && /^https:\/\/[^/?#]/i.test(url) && !/[\s\\]/.test(url)
            && !u.username && !u.password && !u.port && !url.split('/')[2].includes('@')
            && /^[a-z0-9.-]+\.[a-z]{2,}$/i.test(u.hostname)
            && !/\.(local|localhost|internal|lan|invalid|test|home|arpa)$/i.test(u.hostname)
      } catch { return false }
    })()
""")

internal fun ordinaryLink(url: String): Boolean {
    val path = url.substringAfter("://").substringBefore('?').substringBefore('#').lowercase()
    val host = path.substringBefore('/').removePrefix("www.")
    return !(host == "youtu.be" || (host == "youtube.com" && path.substringAfter('/').startsWith("watch")) ||
        (host in setOf("x.com", "twitter.com") && "/status/" in path) ||
        path.substringAfterLast('.', "") in setOf("mp3","wav","m4a","ogg","mov","m4v","m3u8","avif","svg"))
}

private fun openWeb(url: String): Promise<JsAny?> = js("""
    globalThis.__TAURI__ ? globalThis.__TAURI__.core.invoke('feed_open_url',{url}) :
        Promise.resolve(window.open(url,'_blank','noopener,noreferrer'))
""")

internal class FeedLinks(val state: FeedState) {
    private val prefs get() = state.mediaPreferences
    private var service = scout()
    var menu by mutableStateOf<String?>(null)
    private var discussion by mutableStateOf<String?>(null)
    private var failed by mutableStateOf<String?>(null)

    fun reset() { service = scout() }

    @Composable
    fun Card(url: String, readOnly: Boolean = false, explicit: Boolean = false) {
        if (!validLink(url) || (!explicit && (!prefs.automatic || !prefs.links))) return
        val online = prefs.summaries
        val scope = rememberCoroutineScope()
        PaneLinkPreview(url, providerKey = this to online, allowedOrigins = imageAccess.origins,
            onOpen = if (readOnly) null else { value -> scope.launch { open(value) } }) {
            if (!online) PaneLinkMetadata() else {
                val request = service.acquire(it)
                try {
                    val meta = request.ready.await()
                    PaneLinkMetadata(meta.title, meta.description, meta.image?.takeIf(imageAccess::permits))
                } finally { request.release() }
            }
        }
    }

    private suspend fun open(url: String) {
        if (!validLink(url)) return
        try {
            openWeb(url).await()
            menu = null
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) {
            discussion = null
            failed = url
            menu = url
        }
    }

    @Composable
    fun Dialogs() {
        val scope = rememberCoroutineScope()
        menu?.let { url ->
            var error by remember(url) { mutableStateOf("") }
            fun dismiss() { menu = null; failed = null }
            PaneDialog("外部链接", ::dismiss, actions = {
                PaneButton("关闭", style = PaneButtonStyle.Quiet, onClick = ::dismiss)
                PaneButton("复制链接") {
                    scope.launch {
                        if (KtPane.clipboard.writeText(url) is DesktopResult.Ok) dismiss()
                        else error = "无法访问剪贴板，请选择链接复制。"
                    }
                }
            }) {
                PaneRichText(url, modifier = Modifier.padding(bottom = 10.dp))
                if (validLink(url)) {
                    PaneButton("打开链接", Modifier.fillMaxWidth()) {
                        scope.launch { failed = null; open(url) }
                    }
                    if (ordinaryLink(url) && state.tab == RELAY_TAB) {
                        Spacer(Modifier.height(6.dp))
                        PaneButton("查看本机讨论", Modifier.fillMaxWidth(), style = PaneButtonStyle.Secondary) {
                            dismiss()
                            discussion = url
                        }
                    }
                } else PaneText("此地址仅可复制。", color = LocalPaneColors.current.muted)
                if (failed == url) PaneText("浏览器未能打开链接。", color = LocalPaneColors.current.danger)
                if (error.isNotEmpty()) PaneText(error, color = LocalPaneColors.current.danger)
            }
        }
        discussion?.let { url ->
            PaneDialog("本机讨论", { discussion = null }, actions = {
                PaneButton("返回") { discussion = null }
            }) {
                Card(url, explicit = true)
                PaneText("本机中继中提到此链接的已验签动态", Modifier.padding(vertical = 10.dp), size = 12.sp, color = LocalPaneColors.current.muted)
                val matches = state.relay.entries.filter { note ->
                    if (!state.listed(note)) return@filter false
                    if (note.sensitive && prefs.warnings != WarningMode.Show) return@filter false
                    PaneContentBlock.Text(note.body, note.mentions).linkParagraphs { it == url }.any { it.preview == url }
                }
                if (matches.isEmpty()) PaneText("没有相关动态")
                for (note in matches) {
                    PaneSeparator()
                    PaneText("@" + writers[note.author].handle, Modifier.padding(top = 10.dp, bottom = 4.dp), color = LocalPaneColors.current.accent)
                    PaneRichText(note.body, maxLines = 4)
                    val root = state.relay.roots.find { state.listed(it) && it.id == (note.threadId ?: note.id) }
                    if (root != null) PaneButton("打开原讨论", Modifier.padding(vertical = 4.dp), style = PaneButtonStyle.Quiet) {
                        discussion = null
                        state.visit(root)
                    }
                }
            }
        }
    }
}

internal val LocalFeedLinks = staticCompositionLocalOf<FeedLinks> { error("Missing feed links") }
