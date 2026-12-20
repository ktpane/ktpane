@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import webapp.generated.resources.Res

@Composable
internal fun ExamplePage(
    item: Control, matches: List<Control>, english: Boolean,
    onBack: () -> Unit, onSelect: (Control) -> Unit,
) {
    fun t(zh: String, en: String) = if (english) en else zh
    val index = matches.indexOf(item)
    val colors = LocalPaneColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButton(t("返回目录", "Library"), style = PaneButtonStyle.Secondary, onClick = onBack)
        Spacer(Modifier.weight(1f))
        PaneButton(t("上一个", "Previous"), enabled = index > 0, style = PaneButtonStyle.Quiet) {
            onSelect(matches[index - 1])
        }
        PaneBadge("${index + 1} / ${matches.size}")
        PaneButton(t("下一个", "Next"), enabled = index < matches.lastIndex,
            style = PaneButtonStyle.Secondary) { onSelect(matches[index + 1]) }
    }
    key(item) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val sideBySide = item.group !in setOf("Layout", "Panel", "Chart", "Plot", "Visual", "Tool", "Workspace") && maxWidth >= 940.dp
            val gap = 18.dp
            val liveWidth = if (sideBySide) maxWidth * .41f else maxWidth
            val codeWidth = if (sideBySide) maxWidth - liveWidth - gap else maxWidth
            val codeHeight = if (sideBySide) (maxHeight - 90.dp).coerceAtLeast(280.dp) else 480.dp
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(gap)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PaneText(item.name, Modifier.semantics { heading() }, size = 26.sp, weight = FontWeight.Bold)
                    PaneText(t(item.zh, item.en), color = colors.muted)
                }
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(gap)) {
                    PaneCard(Modifier.width(liveWidth), padding = 0.dp) {
                        var version by remember { mutableIntStateOf(0) }
                        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            PaneText(t("交互示例", "Live example"), Modifier.weight(1f), weight = FontWeight.Bold)
                            PaneButton(t("重置示例", "Reset example"), style = PaneButtonStyle.Secondary) { version++ }
                        }
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                        Box(Modifier.fillMaxWidth().padding(20.dp)) {
                            key(version) { item.preview(english) }
                        }
                        PaneText(t(item.hintZh, item.hintEn),
                            Modifier.fillMaxWidth().background(colors.tint).padding(16.dp),
                            color = colors.accent, size = 13.sp)
                    }
                    SourcePanel(item, english, Modifier.width(codeWidth), codeHeight)
                }
            }
        }
    }
}

// ktpane:publish-showcase-sources
// Opt in to staging the template's *Examples.kt files as public resources.
// Use one top-level @Composable per block, with the closing brace in column 1.
private class Sample(val imports: String, val body: String) {
    val full = "$imports\n\n$body"
}

private suspend fun loadSample(item: Control): Sample {
    val file = Res.readBytes("files/${item.group}Examples.kt.txt").decodeToString().replace("\r\n", "\n")
    val imports = file.lineSequence().filter { it.startsWith("import ") }.joinToString("\n")
    val blocks = file.split("\n@Composable\n").drop(1).map { block ->
        val end = block.indexOf("\n}")
        check(end > 0)
        block.substring(0, end + 2)
    }
    val example = blocks.single { it.startsWith("fun ${item.name}Example(") }
    val helpers = blocks.filter { it.startsWith("private fun ") }.toMutableList()
    val parts = mutableListOf(example)
    // Include a transitive helper once, in the same order as website/wasm/catalog.py.
    while (true) {
        val next = helpers.firstOrNull { helper ->
            val call = helper.removePrefix("private fun ").substringBefore('(') + "("
            parts.any { call in it }
        } ?: break
        parts.add(next)
        helpers.remove(next)
    }
    return Sample(imports, parts.joinToString("\n\n") { "@Composable\n$it" })
}

@Composable
private fun SourcePanel(item: Control, english: Boolean, modifier: Modifier, maxHeight: Dp) {
    fun t(zh: String, en: String) = if (english) en else zh
    val source by produceState<Result<Sample>?>(null, item) {
        value = try {
            Result.success(loadSample(item))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val sample = source?.getOrNull()
    var imports by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(copied) {
        if (copied != null) {
            delay(2500)
            copied = null
        }
    }
    PaneTheme(dark = true) {
        PaneCard(modifier, padding = 0.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneText("Kotlin", Modifier.weight(1f).padding(start = 6.dp), weight = FontWeight.Bold)
                PaneButton(if (imports) t("隐藏导入", "Hide imports") else t("显示导入", "Imports"),
                    style = PaneButtonStyle.Quiet, enabled = sample != null) { imports = !imports }
                PaneButton(if (copied == true) t("已复制", "Copied") else t("复制代码", "Copy code"),
                    enabled = sample != null) {
                    if (sample != null) copySample(sample.full) { copied = it }
                }
            }
            if (copied == false) {
                PaneText(t("剪贴板不可用，请选中下方代码复制。", "Clipboard unavailable. Select the code to copy."),
                    Modifier.padding(12.dp), color = LocalPaneColors.current.danger)
            }
            if (sample == null) {
                PaneText(if (source == null) t("正在读取代码…", "Loading code…")
                    else t("无法读取示例源码", "Could not read sample code"), Modifier.padding(16.dp))
            } else {
                val code = if (imports) sample.full else sample.body
                val annotated = remember(code) { highlight(code) }
                key(imports) {
                    Box(Modifier.fillMaxWidth().heightIn(max = maxHeight - 56.dp)
                        .background(Color(0xff112123)).verticalScroll(rememberScrollState()).padding(16.dp)) {
                        SelectionContainer {
                            BasicText(annotated, style = LocalTextStyle.current.copy(
                                color = Color(0xffe3eceb), fontSize = 13.sp, lineHeight = 21.sp))
                        }
                    }
                }
            }
        }
    }
}

private val token = Regex(""""(?:\\.|[^"\\])*"|@Composable|\b(?:fun|val|var|by|if|else|when|true|false|null|import|in|is|while)\b|\b[A-Z]\w*|\b\d+[a-z]*""")

private fun highlight(code: String) = buildAnnotatedString {
    append(code)
    for (match in token.findAll(code)) {
        val color = when (match.value.first()) {
            '"' -> Color(0xffeecb87)
            '@', in 'A'..'Z' -> Color(0xff7adebf)
            in '0'..'9' -> Color(0xff9dcaff)
            else -> Color(0xffefacda)
        }
        addStyle(SpanStyle(color = color), match.range.first, match.range.last + 1)
    }
}

// User-initiated write only. Keep the desktop template's native ACL unchanged.
private fun copySample(text: String, done: (Boolean) -> Unit): Unit = js("""
    (() => {
        try {
            navigator.clipboard.writeText(text).then(() => done(true), () => done(false))
        } catch (_) {
            done(false)
        }
    })()
""")
