package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.sdk.DesktopResult
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*
import kotlinx.coroutines.launch

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    val title = rememberTextFieldState("__KTPANE_TITLE__")
    var message by remember { mutableStateOf("") }
    PaneTheme {
        Box(Modifier.fillMaxSize().background(LocalPaneColors.current.canvas), contentAlignment = Alignment.Center) {
            Column(Modifier.padding(24.dp).widthIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PaneText("Hello, KtPane")
                PaneTextField(state = title, placeholder = "Window title")
                PaneButton(text = "Set window title", onClick = {
                    scope.launch {
                        message = when (val result = KtPane.window.setTitle(title.text.toString())) {
                            is DesktopResult.Ok -> "Title updated"
                            is DesktopResult.Failed -> result.message
                            DesktopResult.Unavailable -> "Open this app with ktpane dev to change its title."
                            DesktopResult.Denied -> "Window access denied"
                            DesktopResult.Cancelled -> "Cancelled"
                        }
                    }
                })
                PaneText(message)
            }
        }
    }
}
