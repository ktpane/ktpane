@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.ui

import androidx.compose.runtime.*
import kotlin.js.JsAny

/**
 * Keep explicitly selected fields across one CLI development reload in this tab.
 * Use a unique versioned key and avoid credentials or other sensitive fields.
 * Return null from [capture] to defer the reload (for example during composition).
 * If storage fails the current page stays open and [onFailure] can report it.
 * Without the dev client this is equivalent to remember(key) { create(emptyMap()) }.
 */
@Composable
fun <T> rememberDevSnapshot(
    key: String,
    create: (Map<String, String>) -> T,
    onFailure: (T) -> Unit = {},
    capture: (T) -> Map<String, String>?,
): T {
    val dev = remember { isDev() }
    val storageKey = "ktpane.dev.$key"
    val state = remember(key) {
        create(if (dev) buildMap { consume(storageKey) { k, v -> put(k, v) } } else emptyMap())
    }
    if (dev) {
        val snapshot by rememberUpdatedState(capture)
        val failed by rememberUpdatedState(onFailure)
        DisposableEffect(key) {
            val stop = beforeReload(storageKey, {
                snapshot(state)?.let { fields ->
                    val data = dictionary()
                    fields.forEach { (k, v) -> assign(data, k, v) }
                    data
                }
            }, { failed(state) })
            onDispose { stop() }
        }
    }
    return state
}

private fun isDev(): Boolean = js("globalThis.ktpaneDev === true")
private fun dictionary(): JsAny = js("Object.create(null)")
private fun assign(data: JsAny, key: String, value: String): Unit = js("data[key] = value")

private fun consume(key: String, accept: (String, String) -> Unit): Unit = js("""
    (() => {
        try {
            const raw = sessionStorage.getItem(key);
            if (raw === null) return;
            sessionStorage.removeItem(key);
            const data = JSON.parse(raw);
            if (!data || Array.isArray(data) || typeof data !== 'object' ||
                    !Object.values(data).every(value => typeof value === 'string')) return;
            for (const [name, value] of Object.entries(data)) accept(name, value);
        } catch {}
    })()
""")

private fun beforeReload(key: String, capture: () -> JsAny?, failed: () -> Unit): () -> Unit = js("""
    (() => {
        function save(event) {
            if (!event.cancelable || event.defaultPrevented) return;
            try {
                const data = capture();
                if (data == null) {
                    event.preventDefault();
                    return;
                }
                sessionStorage.setItem(key, JSON.stringify(data));
                // Another participant may defer the same reload after we have written.
                queueMicrotask(() => {
                    if (event.defaultPrevented) sessionStorage.removeItem(key);
                });
            } catch {
                event.preventDefault();
                failed();
            }
        }
        addEventListener('ktpane:before-reload', save);
        return () => removeEventListener('ktpane:before-reload', save);
    })()
""")
