@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package dev.ktpane.app

import dev.ktpane.sdk.*
import kotlin.js.Promise
import kotlinx.coroutines.await

private fun events(generation: Int): Promise<JsString> = js("""
    globalThis.__TAURI__.core.invoke("replay_steps", {generation}).then(values => {
        if (!Array.isArray(values) || !values.every(Number.isSafeInteger))
            throw new Error("Invalid replay batch")
        return values.join(",")
    })
""")

/** The same replay crosses IPC in the desktop app and stays local in a browser. */
internal suspend fun replayDecision(session: String, request: String, call: String, generation: Int): PaneDecision {
    val raw = if (KtPane.isDesktop) events(generation).await().toString() else "101,102,102,104,103"
    val received = mutableListOf<Int>()
    val gaps = mutableListOf<Long>()
    val subscription = PaneSubscription<Int>(session, generation, 100, { received.add(it) }, { gaps.add(it) })
    try {
        for (number in raw.split(',').map(String::toInt)) {
            subscription.receive(session, generation, listOf(PaneDelta(number.toLong(), number)))
        }
        check(received == listOf(101,102,103,104) && gaps == listOf(103L))
        return PaneDecision(session, request, call, generation)
    } finally {
        subscription.cancel()
    }
}

internal object DraftStore {
    private fun prefix(space: String, owner: String) = "ktpane.workbench.v1/${space.length}/$space/${owner.length}/$owner/"
    fun read(namespace: String, owner: String, target: String): String? = get(prefix(namespace, owner) + target)
    fun write(namespace: String, owner: String, target: String, value: String?): Boolean =
        set(prefix(namespace, owner) + target, value)
    fun keys(namespace: String, owner: String): List<String> {
        val names = list(prefix(namespace, owner))
        return List(names.length) { names[it]!!.toString() }
    }
}

private fun get(key: String): String? = js("(() => { try { return localStorage.getItem(key) } catch { return null } })()")
private fun set(key: String, value: String?): Boolean = js("""
    (() => {
        try {
            if (value == null) localStorage.removeItem(key)
            else localStorage.setItem(key, value)
            return true
        } catch { return false }
    })()
""")
private fun list(prefix: String): JsArray<JsString> = js("""
    (() => {
        try { return Object.keys(localStorage).filter(k => k.startsWith(prefix)).map(k => k.slice(prefix.length)) }
        catch { return [] }
    })()
""")

/** Isolated traffic, delayed registration and stale responses. Exposed on the test route only. */
internal fun checkStreams(): String {
    for (start in 0..1) {
        val seen = mutableListOf<Int>()
        val gaps = mutableListOf<Long>()
        val s = PaneSubscription<Int>("S", 3, start - 1L, { seen += it }, { gaps += it }, 1)
        fun send(vararg values: Int) = s.receive("S", 3, values.map { PaneDelta(it.toLong(), it) })
        send(start, start + 2, start + 3)
        send(start + 1, start + 1)
        check(gaps == listOf(start + 1L, start + 3L))
        send(start + 3)
        check(seen == (start..start + 3).toList())
        s.cancel()
    }
    var listeners = 0
    for (id in listOf("A", "B")) repeat(100) { epoch ->
        val values = mutableListOf<Int>()
        val gaps = mutableListOf<Long>()
        val owner = PaneSubscription<Int>(id, epoch, 100, { values.add(it) }, { gaps.add(it) })
        val batch = listOf(101, 102, 102, 104, 103).map { PaneDelta(it.toLong(), it) }
        owner.receive("other", epoch, batch)
        owner.receive(id, epoch - 1, batch)
        check(values.isEmpty())
        listeners++
        if (epoch % 2 == 0) owner.registered { listeners-- }
        for (item in batch) owner.receive(id, epoch, listOf(item))
        check(values == listOf(101, 102, 103, 104) && gaps == listOf(103L))
        owner.receive(id, epoch, listOf(PaneDelta(111, 111)))
        check(!owner.resume(id, epoch - 1, 110) && !owner.resume(id, epoch, 99))
        check(owner.resume(id, epoch, 110) && values.last() == 111)
        owner.cancel()
        if (epoch % 2 != 0) owner.registered { listeners-- }
        owner.cancel()
        owner.receive(id, epoch, listOf(PaneDelta(112, 112)))
        check(listeners == 0 && values.size == 5)
        val pending = PaneDecision(id, "request", "read", epoch)
        check(pending.decide(false) && !pending.decide(true) && pending.allowed == false)
        val stale = PaneDecision(id, "old", "read", epoch)
        stale.invalidate()
        check(!stale.decide(true) && stale.allowed == null)
    }
    return "200 subscriptions · 0 listeners · 0 stale decisions"
}
