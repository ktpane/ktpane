package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    val focus = remember { FocusRequester() }
    var saved by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Boolean?>(null) }
    var disabled by remember { mutableStateOf(false) }
    var requests by remember { mutableIntStateOf(0) }
    Column(Modifier.padding(24.dp)) {
        PaneIconToggle(PaneIcons.Sparkles, "Pin", saved, Modifier.focusRequester(focus), checkedLabel = "Unpin",
            checkedIcon = PaneIcons.Check, enabled = !disabled, busy = pending != null,
            busyLabel = "Saving") {
            requests++
            pending = it
        }
        PaneText("committed $saved / requests $requests")
        PaneButton("Confirm") { pending?.let { saved = it }; pending = null }
        PaneButton("Reject") { pending = null }
        PaneSwitch(disabled, "Disable") { disabled = it }
        PaneButton("Focus") { focus.requestFocus() }
    }
}
