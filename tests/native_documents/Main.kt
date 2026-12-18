@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.sdk.SavedDocument
import dev.ktpane.sdk.TextDocument

private const val SAMPLE = "你好，KtPane 👋\r\n\"引号\"与\\反斜杠\n"
private fun completed() { js("globalThis.documentTestPassed = true") }

suspend fun main() {
    val documents = KtPane.documents
    check(KtPane.isDesktop)
    check(documents.saveTextAs("未命名.txt", SAMPLE) == DesktopResult.Ok(SavedDocument("保存的笔记.txt")))
    check(documents.openText() == DesktopResult.Ok(TextDocument("保存的笔记.txt", SAMPLE)))
    check(documents.openText() == DesktopResult.Cancelled)
    check(documents.saveTextAs("未命名.txt", SAMPLE) == DesktopResult.Cancelled)
    check(documents.saveTextAs("未命名.txt", SAMPLE) == DesktopResult.Denied)
    check(documents.openText() is DesktopResult.Failed)
    check(documents.saveTextAs("../escape.txt", SAMPLE) is DesktopResult.Failed)
    check(documents.openText() == DesktopResult.Failed("The document exceeds 8 MiB"))
    val tooLarge = "👋".repeat(2 * 1024 * 1024) + "x"
    check(documents.saveTextAs("未命名.txt", tooLarge) == DesktopResult.Failed("The document exceeds 8 MiB"))
    check(documents.openText() == DesktopResult.Denied)
    check(documents.saveTextAs("未命名.txt", SAMPLE) == DesktopResult.Denied)
    completed()
}
