package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun App() {
    var count by remember { mutableIntStateOf(0) }
    var selected by remember { mutableIntStateOf(0) }
    val choose: (Int) -> Unit = { count++; selected = it }
    Column(Modifier.padding(16.dp)) {
        PaneText("selected $selected calls $count")
        PaneTabs(listOf("Alpha", "Beta", "Gamma"), selected, Modifier, choose)
        PaneTabs(listOf("Draft", "Review", "Done"), selected, activation = PaneTabActivation.Manual,
            content = { label, _ -> PaneText(label, Modifier.padding(12.dp)) }, onSelect = choose)
        PaneTabs(listOf("Hold", "Confirm", "Archive"), selected, PaneTabActivation.Manual, onSelect = choose)
        PaneRadioGroup(listOf("Red", "Blue", "Green"), selected, onSelect = choose)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            PaneToggleGroup(listOf("One", "Two", "Three"), setOf(selected)) { choose(it.single()) }
        }
        val choices = listOf("First", "Blocked", "Last")
        val disabled = setOf(1)
        PaneSteps(steps = choices.mapIndexed { i, label -> PaneStep(label, enabled = i !in disabled) },
            current = selected, vertical = true, onSelect = choose)
        PaneMenu("Actions", choices, disabled = disabled, onSelect = choose)
        PaneContextMenu(choices, choose, disabled = disabled) { PaneText("Context") }
        PaneChip("Filter", selected = selected == 2, onRemove = { choose(1) },
            onSelectedChange = { choose(if (it) 2 else 0) })
        PaneButton("Disabled", enabled = false) { choose(2) }
    }
}
