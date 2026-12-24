@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.input.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

private fun editScene(): String? = js("new URLSearchParams(window.location.search).get('scene')")

@Composable
fun App() {
    if (editScene() == "command") CommandScene() else ComposerScene()
}

@Composable
private fun ComposerScene() {
    val rsState = remember { TextFieldState("a👨‍👩‍👧‍👦中b") }
    var rsRet by remember { mutableStateOf("-") }

    val compState = remember { TextFieldState() }
    val references = remember { PaneReferences() }
    var submitCalls by remember { mutableIntStateOf(0) }
    var pickCount by remember { mutableIntStateOf(0) }
    var lastPickId by remember { mutableStateOf("-") }
    var outerEsc by remember { mutableIntStateOf(0) }
    var snap by remember { mutableStateOf<PaneEditorSnapshot?>(null) }
    var snapRev by remember { mutableLongStateOf(0L) }
    var sugVis by remember { mutableStateOf(false) }

    val sources = remember {
        listOf(
            PaneSuggestionSource(trigger = '@', title = "成员", source = "src-members") { q ->
                when {
                    q == "n" -> {
                        delay(350)
                        listOf(PaneSuggestion(id = "slow-n", label = "慢项", detail = "旧查询结果", insert = "@慢项"))
                    }
                    q == "no" -> {
                        delay(20)
                        listOf(PaneSuggestion(id = "fast-no", label = "快项", detail = "新查询结果", insert = "@新结果"))
                    }
                    q.startsWith("pend") -> {
                        delay(600)
                        emptyList()
                    }
                    q.startsWith("fail") -> {
                        delay(30)
                        throw RuntimeException("simulated source failure")
                    }
                    q == "none" -> {
                        delay(20)
                        emptyList()
                    }
                    else -> {
                        delay(20)
                        listOf(
                            PaneSuggestion(id = "a1", label = "笔记", detail = "甲详情", insert = "@笔记"),
                            PaneSuggestion(id = "b2", label = "笔记", detail = "乙详情", insert = "@笔记"),
                        )
                    }
                }
            },
            PaneSuggestionSource(trigger = '#', title = "话题", source = "src-tags") { q ->
                delay(15)
                listOf(PaneSuggestion(id = "t1", label = "标签一", detail = "话题详情", insert = "#标签一"))
            },
        )
    }

    Column(
        Modifier.fillMaxSize().padding(12.dp)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) outerEsc++
                false
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PaneText("rsRet=$rsRet rsSel=${rsState.selection.min}..${rsState.selection.max} rsLen=${rsState.text.length} rsTxt=${rsState.text}")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("反向选区", style = PaneButtonStyle.Quiet) {
                rsState.edit { selection = TextRange(12, 1) }
                rsRet = "-"
            }
            PaneButton("执行替换", style = PaneButtonStyle.Quiet) {
                val r = rsState.replaceSelection("中X")
                rsRet = "${r.min}..${r.max}"
            }
            PaneButton("空选区位置", style = PaneButtonStyle.Quiet) {
                rsState.edit { selection = TextRange(1) }
                rsRet = "-"
            }
            PaneButton("重置替换串", style = PaneButtonStyle.Quiet) {
                rsState.edit { replace(0, length, "a👨‍👩‍👧‍👦中b"); selection = TextRange(0) }
                rsRet = "-"
            }
        }
        PaneTextField(rsState, label = "替换测试框", modifier = Modifier.width(300.dp))

        PaneText("cSubmit=$submitCalls cPick=$pickCount pickId=$lastPickId outerEsc=$outerEsc sugVis=$sugVis")
        PaneText("cRefN=${references.items.size} cRefs=${references.items.joinToString(",") { it.id + ":" + it.start + ":" + it.end }}")
        PaneText("cText=${compState.text.toString().replace("\n", "\\n").replace(" ", "_")} cSel=${compState.selection.min}..${compState.selection.max} cComp=${compState.composition != null} cRev=$snapRev")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("清空编辑器", style = PaneButtonStyle.Quiet) {
                compState.edit { replace(0, length, ""); selection = TextRange(0) }
                references.restore(emptyList())
            }
            PaneButton("拍快照", style = PaneButtonStyle.Quiet) {
                snap = compState.paneEditorSnapshot(references, 7L)
                snapRev = 7L
            }
            PaneButton("改乱文本", style = PaneButtonStyle.Quiet) {
                compState.edit { replace(0, length, "XYZ"); selection = TextRange(2) }
                references.restore(emptyList())
            }
            PaneButton("恢复快照", style = PaneButtonStyle.Quiet) {
                snap?.restoreInto(compState, references)
            }
        }

        PaneComposer(
            state = compState,
            sources = sources,
            modifier = Modifier.width(560.dp),
            suggestionLeading = {},
            anchor = PaneSuggestionAnchor.Editor,
            placeholder = "编辑器输入",
            minLines = 2,
            maxLines = 4,
            references = references,
            submitOnEnter = true,
            onSubmit = { submitCalls++ },
            onPick = { s ->
                pickCount++
                lastPickId = "${s.id}|${s.insert}|${s.source}"
            },
            onSuggestionsVisible = { sugVis = it },
        )
    }
}

@Composable
private fun CommandScene() {
    var lastIdx by remember { mutableIntStateOf(-1) }
    var selCalls by remember { mutableIntStateOf(0) }
    val commands = listOf("新建文件", "打开", "同名命令", "同名命令", "保存全部", "关闭窗口", "切换主题", "导出数据")
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneText("cmdSel=$lastIdx/$selCalls")
        PaneCommand(
            label = "打开命令面板",
            commands = commands,
            placeholder = "命令搜索框",
            emptyText = "没有匹配的命令",
            onSelect = { index ->
                lastIdx = index
                selCalls++
            },
        )
    }
}
