@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import dev.ktpane.ui.LocalPaneEmojiFontFamily
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import webapp.generated.resources.Res

private fun ready() { js("window.ktpaneReady = true; document.getElementById('loading').hidden = true") }

private suspend fun localFont(label: String, file: String): FontFamily? = try {
    withTimeoutOrNull(3000) {
        FontFamily(Font(label, Res.readBytes("files/$file")))
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Throwable) {
    println("Cannot load $file: $failure")
    null
}

suspend fun main() {
    // Read all fonts in parallel. awaitAll keeps the requested fallback order.
    val (primary, fallbacks) = coroutineScope {
        val sc = async { localFont("KtPane SC", "noto-sc.woff2") }
        val fonts = listOf(
            "KtPane Emoji" to "noto-emoji.woff2",
            "KtPane Symbols" to "noto-symbols.woff2",
            "KtPane Devanagari" to "noto-devanagari.woff2",
        ).map { (label, file) -> async { localFont(label, file) to file } }
        sc.await() to fonts.awaitAll()
    }
    val font = primary ?: FontFamily.Default
    val emojiFont = fallbacks.firstOrNull()?.first
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        // A missing or invalid fallback must not leave the app on its loading screen.
        val resolver = LocalFontFamilyResolver.current
        val fontsReady = remember(resolver) { mutableStateOf(false) }
        LaunchedEffect(resolver) {
            for ((family, file) in fallbacks) {
                try {
                    if (family != null) withTimeoutOrNull(3000) { resolver.preload(family) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    println("Cannot preload $file: $failure")
                }
            }
            fontsReady.value = true
        }
        if (!fontsReady.value) return@ComposeViewport
        CompositionLocalProvider(
            LocalPaneEmojiFontFamily provides emojiFont,
            LocalTextStyle provides TextStyle(fontFamily = font),
        ) {
            App()
            LaunchedEffect(Unit) { withFrameNanos { ready() } }
        }
    }
}
