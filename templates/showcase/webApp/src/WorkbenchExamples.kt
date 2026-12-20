package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun PaneWorkspaceExample(english: Boolean = false) {
    var nav by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    val colors = LocalPaneColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(if (english) "Files" else "目录", style = PaneButtonStyle.Secondary) { nav = !nav }
            PaneButton(if (english) "Details" else "详情", style = PaneButtonStyle.Secondary) { info = !info }
        }
        PaneWorkspace(Modifier.fillMaxWidth().height(150.dp), if (nav) 92.dp else 0.dp, if (info) 88.dp else 0.dp,
            navigation = { PaneText(if (english) "Drafts" else "草稿", Modifier.padding(8.dp)) },
            details = { PaneText("2 KB", Modifier.padding(8.dp), color = colors.muted) }) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneText(if (english) "Night train" else "夜行列车", weight = FontWeight.Bold)
                PaneText(if (english) "We left at dusk." else "出发时，山间刚亮起了灯。", color = colors.muted)
            }
        }
    }
}

@Composable
fun PaneComposerExample(english: Boolean = false) {
    val editor = remember { TextFieldState() }
    val refs = remember { PaneReferences() }
    val sources = remember(english) {
        val label = if (english) "Lin" else "林"
        listOf(PaneSuggestionSource('@', if (english) "Team" else "团队", "team") { query ->
            listOf(PaneSuggestion("03", label, "Design", "@$label"),
                PaneSuggestion("17", label, "Engineering", "@$label"))
                .filter { it.label.contains(query, ignoreCase = true) }
        })
    }
    PaneComposer(editor, sources, Modifier.fillMaxWidth(), references = refs,
        fieldModifier = Modifier.padding(12.dp), placeholder = if (english) "Mention with @" else "输入 @ 提及成员",
        footer = {
            PaneText(refs.items.joinToString { it.source + "/" + it.id }.ifEmpty {
                if (english) "No references" else "尚未引用成员"
            }, Modifier.padding(10.dp), color = LocalPaneColors.current.muted)
        })
}

@Composable
fun PaneAsyncImageExample(english: Boolean = false) {
    var next by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneAsyncImage(next, 3f, load = {
            delay(280)
            if (next) Color(0xff92512d) else Color(0xff22665d)
        }, modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
            placeholder = { PaneText("…", Modifier.align(Alignment.Center)) }) { swatch ->
            Box(Modifier.fillMaxSize().background(swatch), contentAlignment = Alignment.Center) {
                PaneText(if (next) "Sienna   /   02" else "Lagoon   /   01", color = Color.White)
            }
        }
        PaneButton(if (english) "Switch color" else "切换色卡") { next = !next }
    }
}
