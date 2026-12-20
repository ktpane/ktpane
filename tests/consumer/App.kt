package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

/** A minimal project with two independent, overlapping catalogues. */
@Composable
fun App() {
    val editor = rememberTextFieldState()
    val references = remember { PaneReferences() }
    val files = remember { mutableStateListOf(
        PaneAttachmentRef("B", "标签.pdf"), PaneAttachmentRef("A", "标签.pdf", failed = true),
    ) }
    val catalogues = remember { listOf(
        PaneSuggestionSource('@', "库位", "bins") { query ->
            if (query == "all") listOf(
                PaneSuggestion("7", "样品", "一号仓", "@样品"),
                PaneSuggestion("42", "样品", "二号仓", "@样品"),
            ) else emptyList()
        },
        PaneSuggestionSource('@', "检验", "labs") { query ->
            if (query == "all" || query == "lab") listOf(
                PaneSuggestion("42", "样品", "复检室", "@样品"),
            ) else emptyList()
        },
    ) }
    var saved by remember { mutableStateOf<PaneEditorSnapshot?>(null) }
    var version by remember { mutableLongStateOf(0) }
    var details by remember { mutableStateOf(true) }
    var picked by remember { mutableStateOf("") }
    PaneTheme {
        PaneWorkspace(
            navigationWidth = 120.dp,
            detailsWidth = if (details) 160.dp else 0.dp,
            navigation = { PaneText("样品登记") },
            details = { PaneText("检查单") },
        ) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PaneButton(if (details) "隐藏检查单" else "打开检查单") { details = !details }
                PaneComposer(editor, catalogues, Modifier.fillMaxWidth(), placeholder = "输入 @all 或 @lab",
                    references = references,
                    onPick = { picked = it.source + "/" + it.id },
                    onSubmit = {
                        val data = editor.paneEditorSnapshot(references, ++version, files)
                        // A damaged record must fail validation before corrupting the live editor.
                        check(runCatching { data.copy(selection = TextRange(data.text.length + 1)) }.isFailure)
                        saved = data
                    },
                )
                PaneText("选择 $picked")
                PaneText("正文 " + editor.text)
                PaneText("范围 " + editor.selection.start + "→" + editor.selection.end)
                PaneText("关联 " + references.items.joinToString { it.source + "/" + it.id + "@" + it.start })
                PaneText("附件 " + files.joinToString { it.id + "/" + it.name + if (it.failed) " 失败" else " 正常" })
                PaneButton("清除附件") { files.clear() }
                saved?.let { snapshot ->
                    PaneButton("恢复版本 " + snapshot.revision, enabled = !editor.isPaneComposing) {
                        if (!editor.isPaneComposing) {
                            snapshot.restoreInto(editor, references)
                            files.clear()
                            files.addAll(snapshot.attachments)
                        }
                    }
                }
            }
        }
    }
}
