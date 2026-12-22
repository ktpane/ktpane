package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    val focus = remember { FocusRequester() }
    var locked by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf("History") }
    Column(Modifier.padding(18.dp)) {
        PaneButton("Focus") { focus.requestFocus() }
        PaneIconMenu(PaneIcons.Document, "Actions", listOf("Read", "Skip", "Save"),
            Modifier.focusRequester(focus), disabled = if (locked) setOf(0, 1, 2) else setOf(1),
            icons = mapOf(0 to PaneIcons.Document, 2 to PaneIcons.Inbox)) { history += " $it" }
        PaneText(history)
        PaneSwitch(locked, "Lock") { locked = it }
        PaneMenu("Other", listOf("Go", "Stop")) { history += " text$it" }
    }
}
