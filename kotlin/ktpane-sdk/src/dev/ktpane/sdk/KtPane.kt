@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.sdk

import kotlin.js.JsAny
import kotlin.js.Promise
import kotlinx.coroutines.await

/** Dialog cancellation, missing host and denied access each need different UI. */
sealed interface DesktopResult<out T> {
    data class Ok<T>(val value: T) : DesktopResult<T>
    data object Cancelled : DesktopResult<Nothing>
    data object Unavailable : DesktopResult<Nothing>
    data object Denied : DesktopResult<Nothing>
    data class Failed(val message: String) : DesktopResult<Nothing>
}

data class TextDocument(val name: String, val text: String)
data class SavedDocument(val name: String)

object KtPane {
    /** True when the bridge is present. Permissions are checked by the host for each call. */
    val isDesktop: Boolean get() = hasHost()
    val window = DesktopWindow
    val documents = Documents
    val clipboard = Clipboard
    val dialog = Dialog
    val events = NativeEvents
    val shortcuts = AppShortcuts
}

object DesktopWindow {
    suspend fun setTitle(title: String): DesktopResult<Unit> =
        request("ktpane_set_title", titleArgs(title)) {}

    /** Size in logical pixels so the host can apply the current display scale. */
    suspend fun setSize(width: Int, height: Int): DesktopResult<Unit> {
        if (!KtPane.isDesktop) return DesktopResult.Unavailable
        if (width <= 0 || height <= 0) return DesktopResult.Failed("Expected positive window dimensions")
        return request("plugin:window|set_size", sizeArgs(width, height)) {}
    }

    suspend fun center(): DesktopResult<Unit> = windowAction("center")
    suspend fun minimize(): DesktopResult<Unit> = windowAction("minimize")
    suspend fun unminimize(): DesktopResult<Unit> = windowAction("unminimize")
    suspend fun maximize(): DesktopResult<Unit> = windowAction("maximize")
    suspend fun unmaximize(): DesktopResult<Unit> = windowAction("unmaximize")
    suspend fun toggleMaximize(): DesktopResult<Unit> = windowAction("toggle_maximize")
    suspend fun isMaximized(): DesktopResult<Boolean> =
        request("plugin:window|is_maximized", emptyArgs()) { it.flag }

    suspend fun setFullscreen(enabled: Boolean): DesktopResult<Unit> =
        request("plugin:window|set_fullscreen", flagArgs(enabled)) {}

    suspend fun isFullscreen(): DesktopResult<Boolean> =
        request("plugin:window|is_fullscreen", emptyArgs()) { it.flag }

    /** Request a normal close, allowing onCloseRequested to intercept it. */
    suspend fun close(): DesktopResult<Unit> = windowAction("close")

    /** Observe changes to the physical size of the window's client area. */
    fun onResized(block: (widthPx: Int, heightPx: Int) -> Unit): () -> Unit =
        observeWindow("onResized") { block(it.width, it.height) }

    /** Observe OS window focus, independently of the active Compose component. */
    fun onFocusChanged(block: (focused: Boolean) -> Unit): () -> Unit =
        observeWindow("onFocusChanged") { block(it.focused) }

    /**
     * Intercept native window close requests. Return value unregisters the handler.
     * Call destroy() after deciding that the current changes may be discarded.
     * A browser preview has no desktop close requests.
     */
    fun onCloseRequested(block: () -> Unit): () -> Unit =
        observeWindow("onCloseRequested") { block() }

    /** Reports registration separately from close requests. A successful
     * subscription does not grant permission to destroy the window. */
    fun watchCloseRequests(
        onStatus: (DesktopResult<Unit>) -> Unit,
        block: () -> Unit,
    ): () -> Unit {
        if (!KtPane.isDesktop) {
            onStatus(DesktopResult.Unavailable)
            return {}
        }
        return subscribe("onCloseRequested", "", { block() }) { status ->
            onStatus(when (status) {
                "ok" -> DesktopResult.Ok(Unit)
                "denied" -> DesktopResult.Denied
                else -> DesktopResult.Failed("Cannot register window close protection")
            })
        }
    }

    suspend fun destroy(): DesktopResult<Unit> = windowAction("destroy")

    private suspend fun windowAction(action: String): DesktopResult<Unit> =
        request("plugin:window|" + action, emptyArgs()) {}
}

object Documents {
    /** Read a UTF-8 document selected in the native dialog. Only its basename is returned. */
    suspend fun openText(): DesktopResult<TextDocument> =
        request("ktpane_open_text", emptyArgs()) { TextDocument(it.name, it.text) }

    /** Suggest a plain filename. Only the OS dialog can choose the destination path. */
    suspend fun saveTextAs(name: String, text: String): DesktopResult<SavedDocument> =
        request("ktpane_save_text_as", saveArgs(name, text)) { SavedDocument(it.name) }
}

/** Text-only access. Enable with `ktpane add clipboard` for the local main window. */
object Clipboard {
    suspend fun readText(): DesktopResult<String> =
        request("ktpane_read_text", emptyArgs()) { it.text }

    suspend fun writeText(text: String): DesktopResult<Unit> =
        request("ktpane_write_text", textArgs(text)) {}
}

/** Native message boxes. Enable with `ktpane add dialog`. */
object Dialog {
    suspend fun message(title: String, message: String): DesktopResult<Unit> =
        request("ktpane_message", dialogArgs(title, message)) {}

    /** Yes and No resolve to true and false. Dismissing the prompt returns Cancelled. */
    suspend fun confirm(title: String, message: String): DesktopResult<Boolean> =
        request("ktpane_confirm", dialogArgs(title, message)) { it.flag }
}

private external interface Reply : JsAny {
    val status: String
    val name: String
    val text: String
    val message: String?
    val flag: Boolean
}

private suspend fun <T> request(
    command: String,
    args: JsAny,
    success: (Reply) -> T,
): DesktopResult<T> {
    if (!KtPane.isDesktop) return DesktopResult.Unavailable
    val reply = invoke(command, args).await()
    return when (reply.status) {
        "ok" -> DesktopResult.Ok(success(reply))
        "cancelled" -> DesktopResult.Cancelled
        "denied" -> DesktopResult.Denied
        else -> DesktopResult.Failed(reply.message ?: "Desktop request failed")
    }
}

private fun hasHost(): Boolean = js("typeof globalThis.__TAURI__?.core?.invoke === 'function'")
private fun emptyArgs(): JsAny = js("({})")
private fun titleArgs(title: String): JsAny = js("({ title })")
private fun saveArgs(name: String, text: String): JsAny = js("({ name, text })")
private fun textArgs(text: String): JsAny = js("({ text })")
private fun dialogArgs(title: String, message: String): JsAny = js("({ title, message })")
private fun sizeArgs(width: Int, height: Int): JsAny = js("({ value: { Logical: { width, height } } })")
private fun flagArgs(value: Boolean): JsAny = js("({ value })")

// Tauri rejects ACL violations with strings in both debug and release builds.
// Keep other raw IPC errors out of the UI because they may contain arguments.
// A document response must be complete before a caller clears its dirty flag.
private fun invoke(command: String, args: JsAny): Promise<Reply> = js("""
    Promise.resolve().then(() => globalThis.__TAURI__.core.invoke(command, args)).then(
        value => {
            switch (command) {
                case 'ktpane_open_text':
                case 'ktpane_save_text_as':
                    if (typeof value?.name === 'string' && value.name.length > 0 && value.status === undefined &&
                        (command === 'ktpane_save_text_as' || typeof value.text === 'string')) {
                        return { status: 'ok', name: value.name, text: value.text };
                    }
                    break;
                case 'ktpane_confirm':
                case 'plugin:window|is_maximized':
                case 'plugin:window|is_fullscreen':
                    if (typeof value === 'boolean') return { status: 'ok', flag: value };
                    break;
                case 'ktpane_read_text':
                    if (typeof value === 'string') return { status: 'ok', text: value };
                    break;
                default:
                    if (value == null) return { status: 'ok' };
            }
            return { status: 'failed', message: 'Invalid desktop response' };
        },
        error => {
            if (typeof error === 'string' && /not allowed|explicitly denied|forbidden/i.test(error)) {
                return { status: 'denied' };
            }
            if (error?.status === 'cancelled' || error?.status === 'denied') return error;
            if (error?.status === 'failed' && typeof error.message === 'string') return error;
            return { status: 'failed', message: 'Desktop request failed' };
        }
    )
""")
