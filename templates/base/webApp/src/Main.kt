@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.window.ComposeViewport
import dev.ktpane.ui.LocalPaneBundledFonts
import dev.ktpane.ui.PaneBundledFonts
import dev.ktpane.ui.PaneTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import webapp.generated.resources.Res

private fun ready() { js("window.ktpaneReady = true; document.getElementById('loading').hidden = true") }

private suspend fun localFontBytes(label: String, file: String): ByteArray? = try {
    withTimeoutOrNull(12000) { Res.readBytes("files/$file") }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Throwable) {
    println("Cannot load $label ($file): $failure")
    null
}

suspend fun main() {
    // Read the four bundled files in parallel and hand bytes to PaneTheme.
    // PaneTheme owns FontFamily assembly, system-font preference, fallback and emoji consistency.
    val loaded = coroutineScope {
        val jobs = listOf(
            async { localFontBytes("KtPane SC", "noto-sc.woff2") },
            async { localFontBytes("KtPane Emoji", "noto-emoji.woff2") },
            async { localFontBytes("KtPane Symbols", "noto-symbols.woff2") },
            async { localFontBytes("KtPane Devanagari", "noto-devanagari.woff2") },
        )
        jobs.map { it.await() }
    }
    val (sc, emoji, symbols, devanagari) = loaded
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        val bundled = remember(sc, emoji, symbols, devanagari) {
            PaneBundledFonts(sc = sc, emoji = emoji, symbols = symbols, devanagari = devanagari)
        }
        CompositionLocalProvider(LocalPaneBundledFonts provides bundled) {
            PaneTheme {
                App()
                LaunchedEffect(Unit) { withFrameNanos { ready() } }
            }
        }
    }
}
