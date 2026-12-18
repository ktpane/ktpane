@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.sdk

import kotlin.js.JsAny

object NativeEvents {
    /**
     * Listen for a text payload sent to this window by a Tauri emitter.
     * Returns an idempotent unsubscribe function, including in browser previews.
     */
    fun onMessage(name: String, block: (String) -> Unit): () -> Unit {
        require(name.isNotEmpty() && !name.startsWith("tauri://") && name.all {
            it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "_:/-"
        }) { "Expected a non-reserved Tauri event name" }
        return observeWindow("listen", name) { block(it.message) }
    }
}

internal external interface WindowEvent : JsAny {
    val width: Int
    val height: Int
    val focused: Boolean
    val message: String
}

internal fun observeWindow(
    method: String,
    name: String = "",
    block: (WindowEvent) -> Unit,
): () -> Unit =
    if (KtPane.isDesktop) subscribe(method, name, block) else ({})

// Tauri installs and removes listeners asynchronously. Silence a disposed
// callback immediately, even when the native registration hasn't resolved.
private fun subscribe(method: String, name: String, block: (WindowEvent) -> Unit): () -> Unit = js("""
    (() => {
        const win = globalThis.__TAURI__.window.getCurrentWindow();
        let disposed = false;
        function receive(event) {
            if (disposed) return;
            switch (method) {
                case 'onResized':
                    block(event.payload);
                    break;
                case 'onFocusChanged':
                    block({ focused: event.payload });
                    break;
                case 'onCloseRequested':
                    event.preventDefault();
                    block({});
                    break;
                case 'listen':
                    if (typeof event.payload === 'string') block({ message: event.payload });
                    break;
            }
        }
        const registration = method === 'listen' ? win.listen(name, receive) : win[method](receive);
        const ready = registration.catch(() => {
            console.warn('KtPane could not subscribe to a native event. Check event permissions.');
        });
        return () => {
            if (disposed) return;
            disposed = true;
            ready.then(unlisten => unlisten?.()).catch(() => {
                console.warn('KtPane could not remove a native listener.');
            });
        };
    })()
""")

object AppShortcuts {
    /**
     * Match Command on macOS and Control elsewhere, with exact Shift and Alt modifiers.
     * Only this page receives the shortcut. The returned function removes it.
     */
    fun register(
        key: String,
        shift: Boolean = false,
        alt: Boolean = false,
        block: () -> Unit,
    ): () -> Unit {
        require(key.isNotBlank() && key.none { it == '+' || it.isWhitespace() }) {
            "Use a single KeyboardEvent.key such as s or Enter"
        }
        return listenShortcut(key.lowercase(), shift, alt, block)
    }
}

private fun listenShortcut(key: String, shift: Boolean, alt: Boolean, block: () -> Unit): () -> Unit = js("""
    (() => {
        const platform = navigator.userAgentData?.platform || navigator.platform || '';
        const mac = /mac/i.test(platform);
        let composing = null;
        function start(event) { composing = event.composedPath()[0]; }
        function finish(event) {
            if (composing === event.composedPath()[0]) composing = null;
        }
        function press(event) {
            if (event.defaultPrevented || composing || event.isComposing || event.keyCode === 229) return;
            const primary = mac ? event.metaKey && !event.ctrlKey : event.ctrlKey && !event.metaKey;
            if (!primary || event.shiftKey !== shift || event.altKey !== alt) return;
            if (event.key.toLowerCase() !== key) return;
            event.preventDefault();
            event.stopImmediatePropagation();
            if (!event.repeat) block();
        }
        document.addEventListener('compositionstart', start, true);
        document.addEventListener('compositionend', finish, true);
        document.addEventListener('blur', finish, true);
        document.addEventListener('keydown', press, true);
        return () => {
            document.removeEventListener('compositionstart', start, true);
            document.removeEventListener('compositionend', finish, true);
            document.removeEventListener('blur', finish, true);
            document.removeEventListener('keydown', press, true);
        };
    })()
""")
