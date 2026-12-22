package dev.ktpane.sdk

/** IDs are scoped to one connection. Separate a decision from any tool execution. */
class PaneDecision(val session: String, val request: String, val call: String, val generation: Int) {
    init { require(session.isNotBlank() && request.isNotBlank() && call.isNotBlank() && generation >= 0) }

    var pending = true
        private set
    var allowed: Boolean? = null
        private set

    /** Called on the UI thread. Keyboard and pointer handlers share this latch. */
    fun decide(allow: Boolean): Boolean {
        if (!pending) return false
        pending = false
        allowed = allow
        return true
    }

    fun invalidate() { pending = false }
}

data class PaneDelta<T>(val sequence: Long, val value: T)

/**
 * [initialSequence] is the last applied event. Use -1 when the first event is zero.
 * Applies a contiguous prefix of a scoped event stream. The caller owns transport,
 * resync and task cancellation. No gap can cause an unbounded local buffer.
 */
class PaneSubscription<T>(
    val session: String,
    val generation: Int,
    initialSequence: Long,
    private val apply: (T) -> Unit,
    private val gap: (expected: Long) -> Unit,
    private val capacity: Int = 128,
) {
    init { require(initialSequence >= -1 && capacity > 0 && session.isNotBlank() && generation >= 0) }

    var sequence = initialSequence
        private set
    var active = true
        private set
    private var detach: (() -> Unit)? = null
    private val pending = mutableMapOf<Long, T>()
    private var requested: Long? = null
    private var highest = initialSequence
    private var dispatching = false

    /** Registration can finish after cancellation, including during a route change. */
    fun registered(unsubscribe: () -> Unit) {
        if (!active || detach != null) unsubscribe() else detach = unsubscribe
    }

    fun cancel() {
        if (!active) return
        active = false
        pending.clear()
        val stop = detach
        detach = null
        stop?.invoke()
    }

    fun receive(owner: String, epoch: Int, batch: List<PaneDelta<T>>) {
        if (!active || session != owner || generation != epoch) return
        for (event in batch) {
            if (!active) break
            if (event.sequence <= sequence) continue
            highest = maxOf(highest, event.sequence)
            // Accept the missing item even when all slots hold future items.
            if (event.sequence == sequence + 1 || pending.size < capacity) {
                if (event.sequence !in pending) pending[event.sequence] = event.value
            }
            drain()
        }
        requestMissing()
    }

    /** Call only after the data source has applied an authoritative snapshot. */
    fun resume(owner: String, epoch: Int, through: Long): Boolean {
        if (!active || owner != session || generation != epoch || through < sequence) return false
        sequence = through
        pending.keys.removeAll { it <= through }
        requested = null
        drain()
        requestMissing()
        return true
    }

    private fun drain() {
        if (dispatching) return
        dispatching = true
        try {
            while (active && sequence < Long.MAX_VALUE && pending.containsKey(sequence + 1)) {
                val next = sequence + 1
                val value = pending.getValue(next)
                pending.remove(next)
                sequence = next
                apply(value)
            }
        } finally {
            dispatching = false
        }
    }

    private fun requestMissing() {
        if (!active || dispatching || sequence >= highest || requested == sequence + 1) return
        requested = sequence + 1
        gap(sequence + 1)
    }
}
