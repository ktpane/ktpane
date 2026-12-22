@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.sdk

/** One native channel per registration. [owner] and [generation] identify
 * the registration on the host. Cancelling detaches observation only.
 * Use PaneSubscription separately for protocols with contiguous sequences.
 */
class PaneHostStream<T>(
    val owner: String,
    val generation: Int,
    private val decode: (String) -> T,
    private val receive: (T) -> Unit,
    private val failure: (String) -> Unit,
) {
    init { require(owner.isNotBlank() && generation >= 0) }
    private var opened = false
    private var detach: (() -> Unit)? = null
    var active = true
        private set

    fun open(watch: String, unwatch: String, payload: String = "") {
        check(active && !opened)
        require(watch != unwatch && listOf(watch, unwatch).all { name ->
            name.isNotEmpty() && name.all { it == '_' || it in 'a'..'z' || it in '0'..'9' }
        })
        opened = true
        val close = nativeChannel(watch, unwatch, owner, generation, payload, { raw ->
            if (active) {
                try { receive(decode(raw)) }
                catch (error: Exception) { fail("invalid-event") }
            }
        }, { fail(it) })
        if (active) detach = close else close()
    }

    private fun fail(reason: String) {
        if (!active) return
        cancel()
        failure(reason)
    }

    fun cancel() {
        active = false
        val close = detach
        detach = null
        close?.invoke()
    }
}

// A channel can deliver events before the registration promise resolves.
// Silence late callbacks immediately and release only after registration.
private fun nativeChannel(
    watch: String, unwatch: String, owner: String, generation: Int, payload: String,
    event: (String) -> Unit, failed: (String) -> Unit,
): () -> Unit = js("""
    (() => {
        const core = globalThis.__TAURI__?.core;
        if (!core?.Channel || !core.invoke) { failed('unavailable'); return () => {}; }
        let alive = true;
        const args = { owner, generation };
        const channel = new core.Channel(raw => {
            if (!alive) return;
            if (typeof raw === 'string') event(raw); else failed('invalid-event');
        });
        const registration = core.invoke(watch, {...args, payload, channel})
            .then(() => true, () => { failed('registration'); return false; });
        return () => {
            if (!alive) return;
            alive = false;
            channel.onmessage = () => {};
            registration.then(ok => {
                if (ok) return core.invoke(unwatch, args);
            }).catch(() => console.warn('KtPane stream detach failed'));
        };
    })()
""")
