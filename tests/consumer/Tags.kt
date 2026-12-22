package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun App() {
    var tags by remember { mutableStateOf(listOf("Rain")) }
    val draft = remember { TextFieldState() }
    var pending by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableIntStateOf(0) }
    var batch by remember { mutableStateOf(emptyList<String>()) }
    Column(Modifier.padding(18.dp)) {
        PaneTagInput(tags, draft, busy = pending != null, placeholder = "Phrase",
            addLabel = "Add", removeLabel = "Drop", canAdd = { it.length < 32 },
            onAdd = { pending = it; count++ }, onRemove = { tags = tags - it })
        PaneText("Saved ${tags.size} / requests $count")
        PaneButton("Reject") { pending = null }
        PaneButton("Accept") {
            pending?.let { tags = tags + it; draft.edit { replace(0, length, "") } }
            pending = null
        }
        PaneTagInput(batch, placeholder = "Batch", addLabel = "Apply") { batch = it }
        PaneText("Batch size ${batch.size}")
    }
}
