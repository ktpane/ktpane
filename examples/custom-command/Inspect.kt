@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlinx.coroutines.await

internal data class TextStats(val scalars: Int, val bytes: Int)

internal suspend fun inspectText(text: String): DesktopResult<TextStats> {
    if (!KtPane.isDesktop) return DesktopResult.Unavailable
    val reply = invokeInspect(text).await()
    return when (reply.code) {
        "ok" -> DesktopResult.Ok(TextStats(reply.scalars, reply.bytes))
        "empty" -> DesktopResult.Failed("请输入非空文本。")
        "too_long" -> DesktopResult.Failed("文本不能超过 1024 个 UTF-8 字节。")
        "denied" -> DesktopResult.Denied
        else -> DesktopResult.Failed("统计失败，请检查宿主命令。")
    }
}

private external interface Reply : JsAny {
    val code: String
    val scalars: Int
    val bytes: Int
}

// Validate the success branch separately. Never surface raw IPC errors or input.
private fun invokeInspect(text: String): Promise<Reply> = js("""
    Promise.resolve().then(() => globalThis.__TAURI__.core.invoke("inspect_text", { text })).then(
        value => {
            if (Number.isInteger(value?.scalars) && Number.isInteger(value?.bytes) &&
                value.scalars > 0 && value.scalars <= value.bytes && value.bytes <= 1024) {
                return { code: "ok", scalars: value.scalars, bytes: value.bytes };
            }
            return { code: "failed" };
        },
        error => {
            if (error?.code === "empty" || error?.code === "too_long") return { code: error.code };
            if (typeof error === "string" && /not allowed|explicitly denied|forbidden/i.test(error)) {
                return { code: "denied" };
            }
            return { code: "failed" };
        }
    )
""")
