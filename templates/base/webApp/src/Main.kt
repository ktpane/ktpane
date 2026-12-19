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
import webapp.generated.resources.Res

private fun ready() { js("window.ktpaneReady = true; document.getElementById('loading').hidden = true") }

suspend fun main() {
    val font = FontFamily(Font("KtPane SC", Res.readBytes("files/noto-sc.woff2")))
    val emoji = FontFamily(Font("KtPane Emoji", Res.readBytes("files/noto-emoji.woff2")))
    val symbols = FontFamily(Font("KtPane Symbols", Res.readBytes("files/noto-symbols.woff2")))
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        // Register local fallbacks before the first paragraph is measured, including editable text.
        val resolver = LocalFontFamilyResolver.current
        val fontsReady = remember(resolver) { mutableStateOf(false) }
        LaunchedEffect(resolver) {
            resolver.preload(emoji)
            resolver.preload(symbols)
            fontsReady.value = true
        }
        if (!fontsReady.value) return@ComposeViewport
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = font)) {
            App()
            LaunchedEffect(Unit) { withFrameNanos { ready() } }
        }
    }
}
