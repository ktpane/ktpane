// Use as webApp/src/App.kt in a temporary minimal project. See tests/divider-ime.mjs.
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.sdk.KtPane
import dev.ktpane.ui.*

private fun mode(): String = js("location.hash.slice(1)")

@Composable
fun App() = PaneTheme {
    val left = remember { TextFieldState() }
    val right = remember { TextFieldState() }
    var ratio by remember { mutableFloatStateOf(.4f) }
    var last by remember { mutableFloatStateOf(.2f) }
    var stopped by remember { mutableIntStateOf(0) }
    var saves by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val stop = KtPane.shortcuts.register("s") { saves++ }
        onDispose { stop() }
    }
    val first: @Composable BoxScope.() -> Unit = { PaneTextArea(left, Modifier.fillMaxSize()) }
    val second: @Composable BoxScope.() -> Unit = { PaneTextArea(right, Modifier.fillMaxSize()) }
    Column(Modifier.fillMaxSize()) {
        PaneText("drag=$stopped selection=${right.selection.start},${right.selection.end} saves=$saves")
        when (mode()) {
            "notice" -> Notices()
            "scaffold" -> PaneScaffold(Modifier.fillMaxSize(),
                onResizeFinished = { stopped++ }, navigation = first, rail = {}, details = {}, content = second)
            "multi", "vertical" -> PaneMultiSplit(ratio, last, { a, b -> ratio = a; last = b },
                Modifier.fillMaxSize(), vertical = mode() == "vertical", minSize = 80.dp,
                start = first, center = second, end = {})
            else -> SplitPane(ratio, { ratio = it }, Modifier.fillMaxSize(),
                onDragFinished = { stopped++; restorePaneCaret() }, start = first, end = second)
        }
    }
}

@Composable
private fun Notices() {
    val queue = remember { verifyNoticeQueue(); PaneNoticeQueue() }
    var log by remember { mutableStateOf("") }
    for (id in listOf("A", "B")) {
        PaneButton("Archive $id") {
            queue.show("Archived", actionLabel = "Undo") {
                log += id
                queue.show("Restored")
            }
        }
    }
    PaneText("Undo history [$log]")
    if (queue.hasPending) PaneNotification(queue, dismissLabel = "Dismiss")
    else PaneText("Empty")
}
