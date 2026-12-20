@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane

private fun record(value: String) { js("globalThis.received.push(value)") }
private fun ready(cancel: () -> Unit) { js("globalThis.cancelSubscriptions = cancel") }

suspend fun main() {
    check(runCatching { KtPane.events.onMessage("tauri://resize") {} }.isFailure)
    check(runCatching { KtPane.shortcuts.register("Ctrl+A") {} }.isFailure)
    val stops = listOf(
        KtPane.window.watchCloseRequests({ record("guard $it") }) { record("guard-close") },
        KtPane.window.onResized { w, h -> record("$w×$h") },
        KtPane.window.onFocusChanged { record("focus $it") },
        KtPane.window.onCloseRequested { record("close") },
        KtPane.events.onMessage("ktpane:title-changed") { record(it) },
        KtPane.shortcuts.register("s") { record("save") },
        KtPane.shortcuts.register("s", shift = true) { record("save as") },
    )
    if (KtPane.isDesktop) {
        check(KtPane.window.setTitle("标题") is DesktopResult.Ok)
        check(KtPane.window.setSize(960, 640) is DesktopResult.Ok)
        check(KtPane.window.setSize(0, 640) is DesktopResult.Failed)
        check(KtPane.window.isMaximized() == DesktopResult.Ok(false))
        check(KtPane.documents.openText() == DesktopResult.Cancelled)
        check(KtPane.documents.openText() is DesktopResult.Failed)
        for (name in listOf("empty", "bad-name", "resolved-error", "rejected", "sync")) {
            val result = KtPane.documents.saveTextAs(name, "unsaved draft")
            check(result is DesktopResult.Failed && "unsaved draft" !in result.message)
        }
        check(KtPane.clipboard.readText() == DesktopResult.Ok("clipboard mock"))
        check(KtPane.clipboard.writeText("text") == DesktopResult.Denied)
        check(KtPane.dialog.confirm("继续", "确认？") == DesktopResult.Ok(true))
        check(KtPane.dialog.message("测试", "内容") == DesktopResult.Failed("test failure"))
    } else {
        check(KtPane.window.setTitle("标题") == DesktopResult.Unavailable)
        check(KtPane.documents.openText() == DesktopResult.Unavailable)
        check(KtPane.clipboard.readText() == DesktopResult.Unavailable)
        check(KtPane.dialog.confirm("继续", "确认？") == DesktopResult.Unavailable)
    }
    ready { stops.forEach { it() } }
}
