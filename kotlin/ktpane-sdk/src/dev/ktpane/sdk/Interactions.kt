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
    if (KtPane.isDesktop) subscribe(method, name, block) {} else ({})

// Tauri installs and removes listeners asynchronously. Silence a disposed
// callback immediately, even when the native registration hasn't resolved.
internal fun subscribe(
    method: String,
    name: String,
    block: (WindowEvent) -> Unit,
    onStatus: (String) -> Unit,
): () -> Unit = js("""
    (() => {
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
        // Keep registration synchronous for existing callers, but catch both
        // a missing JS bridge method and a rejected native registration.
        let registration;
        try {
            const win = globalThis.__TAURI__.window.getCurrentWindow();
            registration = method === 'listen' ? win.listen(name, receive) : win[method](receive);
        } catch (error) {
            registration = Promise.reject(error);
        }
        const ready = Promise.resolve(registration).then(unlisten => {
            if (typeof unlisten !== 'function') throw new Error('Missing unsubscribe');
            return unlisten;
        });
        ready.then(() => {
            if (!disposed) onStatus('ok');
        }, error => {
            if (disposed) return;
            console.warn('KtPane could not subscribe to a native event. Check event permissions.');
            const denied = error?.status === 'denied' ||
                (typeof error === 'string' && /not allowed|explicitly denied|forbidden/i.test(error));
            onStatus(denied ? 'denied' : 'failed');
        });
        return () => {
            if (disposed) return;
            disposed = true;
            ready.then(unlisten => unlisten(), () => {}).catch(() => {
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
        const slot = Symbol.for('dev.ktpane.shortcuts');
        function install() {
            const platform = navigator.userAgentData?.platform || navigator.platform || '';
            const mac = /mac/i.test(platform);
            const bindings = new Set();
            // An SDK-only preview may have no KtPane runtime. In that case
            // share one composition observer across all registered keys.
            const fallback = !globalThis.ktpaneInput;
            let target = null;
            function start(event) {
                finish();
                target = event.composedPath()[0];
                target.addEventListener('compositionend', finish, true);
                target.addEventListener('blur', finish, true);
            }
            function finish() {
                target?.removeEventListener('compositionend', finish, true);
                target?.removeEventListener('blur', finish, true);
                target = null;
            }
            function press(event) {
                if (event.defaultPrevented || event.isComposing || event.keyCode === 229) return;
                if (globalThis.ktpaneInput?.composing ?? (target && target.isConnected !== false)) return;
                const primary = mac ? event.metaKey && !event.ctrlKey : event.ctrlKey && !event.metaKey;
                if (!primary) return;
                for (const binding of bindings) {
                    if (event.shiftKey !== binding.shift || event.altKey !== binding.alt ||
                        event.key.toLowerCase() !== binding.key) continue;
                    event.preventDefault();
                    event.stopImmediatePropagation();
                    if (!event.repeat) binding.block();
                    return;
                }
            }
            if (fallback) document.addEventListener('compositionstart', start, true);
            document.addEventListener('keydown', press, true);
            return { bindings, dispose() {
                finish();
                if (fallback) document.removeEventListener('compositionstart', start, true);
                document.removeEventListener('keydown', press, true);
                delete document[slot];
            }};
        }
        const registry = document[slot] ??= install();
        const binding = { key, shift, alt, block };
        registry.bindings.add(binding);
        return () => {
            if (registry.bindings.delete(binding) && !registry.bindings.size) registry.dispose();
        };
    })()
""")
