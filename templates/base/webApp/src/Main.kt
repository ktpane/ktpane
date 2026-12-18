@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import webapp.generated.resources.Res

private fun ready() { js("window.ktpaneReady = true; document.getElementById('loading').hidden = true") }

suspend fun main() {
    val font = FontFamily(Font("KtPane SC", Res.readBytes("files/noto-sc.woff2")))
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = font)) {
            App()
            LaunchedEffect(Unit) { withFrameNanos { ready() } }
        }
    }
}
