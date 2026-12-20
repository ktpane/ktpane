package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Deterministic edge cases for the two real composers. No network or user data. */
@Composable
fun ComposerDemo() {
    val colors = LocalPaneColors.current
    val state = remember { TextFieldState() }
    val refs = remember { PaneReferences() }
    val density = LocalDensity.current.density
    var anchor by remember { mutableStateOf(PaneSuggestionAnchor.Caret) }
    var point by remember { mutableStateOf<CaretInfo?>(null) }
    var submissions by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<PaneEditorSnapshot?>(null) }
    val sources = remember { listOf(
        PaneSuggestionSource('@', "成员", "people") { query ->
            when (query) {
                // The old provider deliberately completes after a replacement query.
                "s" -> withContext(NonCancellable) {
                    delay(550)
                    listOf(PaneSuggestion("old", "旧结果", insert = "@旧结果"))
                }
                "", "ss" -> listOf(
                    PaneSuggestion("local", "小满", "同事", "@小满"),
                    PaneSuggestion("book", "小满", "读书会", "@小满"),
                )
                "same" -> listOf(PaneSuggestion("42", "小满", "朋友", "@小满"))
                else -> emptyList()
            }
        },
        PaneSuggestionSource('@', "文稿", "docs") { query ->
            if (query == "ss") error("offline")
            when (query) {
                "same" -> listOf(PaneSuggestion("42", "小满", "文稿标题", "@小满"))
                "" -> listOf(PaneSuggestion("n", "随笔", "草稿", "@随笔"))
                else -> emptyList()
            }
        },
        PaneSuggestionSource('/', "指令") {
            listOf(PaneSuggestion("help", "帮助", "help", "/help", reference = false))
        },
    ) }
    Column(Modifier.fillMaxSize().background(colors.canvas).padding(16.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        PaneText("引用与命令", size = 20.sp)
        Spacer(Modifier.height(12.dp))
        PaneButton(if (anchor == PaneSuggestionAnchor.Caret) "贴齐输入区" else "跟随光标") {
            anchor = if (anchor == PaneSuggestionAnchor.Caret) PaneSuggestionAnchor.Editor else PaneSuggestionAnchor.Caret
        }
        Spacer(Modifier.height(12.dp))
        PaneComposer(state, sources, Modifier.widthIn(max = 520.dp).fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(12.dp)), anchor,
            fieldModifier = Modifier.padding(12.dp), placeholder = "输入 @ 或 /", minLines = 3, maxLines = 4,
            references = refs, submitOnEnter = true, onSubmit = {
                snapshot = state.paneEditorSnapshot(refs, (++submissions).toLong())
            }, onCaret = { point = it })
        Spacer(Modifier.height(8.dp))
        PaneText("引用 " + refs.items.joinToString { it.id + "@" + it.start })
        PaneText("来源 " + refs.items.joinToString { it.source + "/" + it.id })
        PaneText("已提交 $submissions", color = colors.muted)
        snapshot?.let { saved ->
            PaneButton("恢复第 ${saved.revision} 版", enabled = !state.isPaneComposing) {
                if (!state.isPaneComposing) saved.restoreInto(state, refs)
            }
        }
        point?.let {
            val rect = it.rect
            PaneText("光标 " + listOf(rect.left, rect.top, rect.bottom).joinToString(" ") { (it / density).toInt().toString() },
                color = colors.muted, size = 12.sp)
        }
    }
}
