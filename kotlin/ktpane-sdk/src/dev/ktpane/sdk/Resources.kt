@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.sdk

import kotlin.io.encoding.Base64
import kotlin.js.*
import kotlinx.coroutines.await
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** A page-local object URL, never a path. Do not persist or reuse after close. */
class PaneFileRef internal constructor(
    val id: String, val name: String, val mime: String, val size: Int,
    private val url: String, private val release: () -> Unit,
) {
    var closed = false
        private set
    val source: String get() { check(!closed); return url }
    fun close() {
        if (closed) return
        closed = true
        release()
    }
}

private external interface Ticket : JsAny {
    val id: String
    val url: String
    val name: String
    val mime: String
    val size: Int
}
private external interface Zone : JsAny {
    fun pick()
    fun dispose()
}
private external interface RasterLease : JsAny {
    val ready: Promise<JsString>
    fun dispose()
}
private external interface Resources : JsAny {
    fun fileZone(inside: (Double, Double) -> Boolean, accept: (Ticket) -> Unit, reject: (String) -> Unit): Zone
    fun release(id: String)
    fun acquire(source: String, pixels: Int, origins: JsArray<JsString>): RasterLease
}
private fun resources(): Promise<Resources> = js("window.ktpaneMedia()")

private fun httpsOrigin(source: String): String? = js("""
    (() => {
        if (!/^https:\/\//i.test(source)) return null;
        try {
            const url = new URL(source);
            return url.username || url.password ? null : url.origin;
        } catch { return null; }
    })()
""")

/** A resource-specific list of canonical HTTPS origins. The host CSP and
 * runtime validation still apply. Use separate lists for images and video. */
class PaneMediaOrigins(origins: List<String> = emptyList()) {
    private val allowed = origins.distinct().onEach {
        require('*' !in it && httpsOrigin(it) == it) { "Expected an exact HTTPS origin without a path" }
    }
    val origins: List<String> get() = allowed.toList()

    /** Pure URL check, without probing the source or reading cached content. */
    fun permits(source: String): Boolean = httpsOrigin(source) in allowed
}

/** Explicit cross-origin access to individual PNG rasters. */
class PaneImageAccess(origins: List<String> = emptyList()) {
    private val access = PaneMediaOrigins(origins)
    val origins: List<String> get() = access.origins
    fun permits(source: String): Boolean = access.permits(source)

    /** Returns a scaled PNG raster. Cancelling the coroutine releases its lease. */
    suspend fun load(source: String, pixels: Int): ByteArray {
        require(permits(source) && pixels > 0)
        val raw = JsArray<JsString>()
        origins.forEachIndexed { i, origin -> raw[i] = origin.toJsString() }
        val runtime = resources().await()
        currentCoroutineContext().ensureActive()
        val lease = runtime.acquire(source, pixels, raw)
        try {
            val data = lease.ready.await()
            currentCoroutineContext().ensureActive()
            return Base64.decode(data.toString())
        } finally { lease.dispose() }
    }
}

/** An explicit media drop target in CSS pixels. -1,-1 asks whether file paste is
 * appropriate at the current focus. Closing the target leaves accepted tickets
 * with the caller until each is closed. File pick requires a user gesture. */
class PaneFileZone private constructor(private val pickFile: () -> Unit, private val release: () -> Unit) {
    private var closed = false
    fun pick() { if (!closed) pickFile() }
    fun close() {
        if (!closed) release()
        closed = true
    }
    companion object {
        suspend fun attach(
            inside: (Double, Double) -> Boolean,
            onError: (String) -> Unit,
            onFile: (PaneFileRef) -> Unit,
        ): PaneFileZone {
            val runtime = resources().await()
            val zone = runtime.fileZone(inside, { file ->
                val ref = PaneFileRef(file.id, file.name, file.mime, file.size, file.url) { runtime.release(file.id) }
                try { onFile(ref) } catch (e: Throwable) { ref.close(); throw e }
            }, onError)
            return PaneFileZone({ zone.pick() }, { zone.dispose() })
        }
    }
}
