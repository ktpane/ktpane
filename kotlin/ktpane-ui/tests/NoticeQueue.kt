// Copy into the temporary UI module so the test can replay a stale button click.
package dev.ktpane.ui

fun verifyNoticeQueue() {
    val queue = PaneNoticeQueue()
    var calls = ""
    for (id in "AB") {
        queue.show("Archived", actionLabel = "Undo") {
            calls += id
            queue.show("Restored")
        }
    }
    val stale = queue.entries.first()
    queue.consume(stale, runAction = true)
    queue.consume(stale, runAction = true)
    queue.consume(stale, runAction = false)
    check(calls == "A" && queue.entries.size == 2)
    queue.consume(queue.entries.first(), runAction = true)
    check(calls == "AB" && queue.entries.single().repeats == 2)
    queue.dismiss()
    check(!queue.hasPending)
}
