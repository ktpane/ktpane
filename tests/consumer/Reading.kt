package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Run in place of App.kt in a fresh minimal application. Paragraph IDs belong to the caller. */
@Composable
fun App() {
    var size by remember { mutableIntStateOf(920) }
    var middle by remember { mutableStateOf(IntSize.Zero) }
    var outer by remember { mutableStateOf(IntSize.Zero) }
    var large by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf((1..1000).toList()) }
    var verdict by remember { mutableStateOf("Running") }
    val list = rememberLazyListState()
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    PaneTheme {
        Column {
            PaneText(verdict)
            PaneWorkspace(Modifier.width(size.dp).height(385.dp).onSizeChanged { outer = it },
                navigationWidth = 210.dp, detailsWidth = 180.dp,
                navigation = { PaneText("A") }, details = { PaneText("B") }) {
                PaneList(rows, { "paragraph-$it" },
                    Modifier.fillMaxSize().onSizeChanged { middle = it }, state = list) { id ->
                    Column {
                        PaneText("Block $id · " + "Reading across the page. ".repeat(3))
                        Spacer(Modifier.height(if (large && id in 480..499) 74.dp else 14.dp))
                    }
                }
            }
        }
        LaunchedEffect(Unit) {
            suspend fun settle() { repeat(4) { withFrameNanos { } } }
            var drift = 0f
            var checks = 0
            fun checkRow(anchor: PaneReadingAnchor, key: Any = anchor.key) {
                val view = list.layoutInfo
                val row = view.visibleItemsInfo.single { it.key == key }
                val error = abs(row.offset - view.viewportStartOffset - anchor.offset) / density
                check(error <= 1f) { "drift $error" }
                check(row.offset < view.viewportEndOffset && row.offset + row.size > view.viewportStartOffset)
                drift = maxOf(drift, error)
                checks++
            }
            try {
                settle()
                list.scrollToItem(498, 9)
                settle()
                val original = checkNotNull(list.readingAnchor())
                check(original.key == "paragraph-500")
                rows = (-99..0).toList() + rows
                large = true
                settle()
                fun keys() = rows.map { "paragraph-$it" }
                list.restoreAnchor(original, keys())
                settle()
                checkRow(original)
                for (width in listOf(320, 420, 679, 680, 681, 919, 920, 921, 760, 580, 460, 920)) {
                    size = width
                    settle()
                    list.restoreAnchor(original, keys())
                    settle()
                    checkRow(original)
                    check(middle.height == outer.height && middle.width >= 240 * density - 1)
                    check(abs(outer.width / density - width) <= 1f)
                }
                rows = rows.filterNot { it in 460..500 }
                settle()
                list.restoreAnchor(original, keys())
                settle()
                checkRow(original, "paragraph-501")
                rows = emptyList()
                settle()
                list.restoreAnchor(original, emptyList())
                check(list.readingAnchor() == null)
                verdict = "PASS $checks checks $drift dp"
            } catch (e: Throwable) {
                verdict = "FAIL $checks " + e.message
            }
        }
    }
}
