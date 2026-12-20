@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.HtmlElementView
import androidx.compose.ui.window.ComposeViewport
import dev.ktpane.ui.CaretInfo
import dev.ktpane.ui.PaneTextArea
import dev.ktpane.ui.SplitPane
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import webapp.generated.resources.Res
import kotlin.math.roundToInt

private val Ink = Color(0xff172c2a)
private val Muted = Color(0xff5b716d)
private val Teal = Color(0xff006d5e)
private val Mint = Color(0xffdcf1e9)
private val Line = Color(0xffd5dfdc)
private val Paper = Color(0xfff4f7f5)
private val LabFont = staticCompositionLocalOf<FontFamily> { FontFamily.Default }
private const val Sample = "Compose desktop input\n中文候选框测试 Second line for input"
private val start = Sample.indexOf("候")
private enum class Editor { Compose, Native }

private fun ready() { js("window.ktpaneReady = true; document.getElementById('loading').hidden = true") }
private fun restoreCaret() { js("window.ktpaneRestoreCaret?.()") }
private fun publish(x: Float, y: Float, width: Float, height: Float, lines: Int, offset: Int) {
    js("window.ktpaneMetrics = {x, y, width, height, lines, offset}")
}

suspend fun main() {
    val font = FontFamily(Font("Lab SC", Res.readBytes("files/noto-sc.woff2")))
    val emoji = FontFamily(Font("KtPane Emoji", Res.readBytes("files/noto-emoji.woff2")))
    val symbols = FontFamily(Font("KtPane Symbols", Res.readBytes("files/noto-symbols.woff2")))
    val devanagari = FontFamily(Font("KtPane Devanagari", Res.readBytes("files/noto-devanagari.woff2")))
    ComposeViewport(viewportContainerId = "app", configure = { fontFallbackUrl = null }) {
        // Register local fallbacks before the first paragraph is measured, including editable text.
        val resolver = LocalFontFamilyResolver.current
        val fontsReady = remember(resolver) { mutableStateOf(false) }
        LaunchedEffect(resolver) {
            resolver.preload(emoji)
            resolver.preload(symbols)
            resolver.preload(devanagari)
            fontsReady.value = true
        }
        if (!fontsReady.value) return@ComposeViewport
        CompositionLocalProvider(LabFont provides font) { InputLab() }
    }
}

@Composable
private fun Label(text: String, size: Int = 14, color: Color = Ink, bold: Boolean = false) {
    BasicText(
        text,
        style = TextStyle(color = color, fontSize = size.sp, fontFamily = LabFont.current,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
    )
}

@Composable
private fun LabButton(text: String, primary: Boolean = false, action: () -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.background(if (primary) Teal else Color.White, shape)
            .border(1.dp, if (primary) Teal else Line, shape)
            .clickable(role = Role.Button, onClick = action)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) { Label(text, 14, if (primary) Color.White else Ink, true) }
}

@Composable
private fun EditorCard(title: String, width: Int, active: Boolean, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxSize().background(Color.White, shape)
        .border(if (active) 2.dp else 1.dp, if (active) Teal else Line, shape)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (active) Teal else Line, RoundedCornerShape(4.dp)))
            Spacer(Modifier.width(9.dp))
            Label(title, 15, if (active) Teal else Ink, true)
            Spacer(Modifier.weight(1f))
            Label("$width px", 12, Muted)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).height(1.dp).background(Line))
        Box(Modifier.fillMaxSize().padding(20.dp)) { content() }
    }
}

@Composable
private fun Readout(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Label(label, 12, Color(0xffa9c7bf))
        Label(value, 16, Color.White, true)
    }
}

@Composable
private fun InputLab() {
    val editor = rememberTextFieldState(Sample, TextRange(start))
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current.density
    var fraction by remember { mutableFloatStateOf(.5f) }
    var caret by remember { mutableStateOf<CaretInfo?>(null) }
    var focused by remember { mutableStateOf(false) }
    var nativeFocused by remember { mutableStateOf(false) }
    var lastEditor by remember { mutableStateOf<Editor?>(null) }
    fun focusEditor() {
        focus.requestFocus()
        restoreCaret()
    }

    DisposableEffect(focus) {
        val request: (Event) -> Unit = { focusEditor() }
        window.addEventListener("ktpane:focus-compose", request)
        onDispose { window.removeEventListener("ktpane:focus-compose", request) }
    }
    LaunchedEffect(Unit) { withFrameNanos { ready() } }

    BoxWithConstraints(Modifier.fillMaxSize().background(Paper)) {
        val sizeLabel = "Wasm    ·    ${maxWidth.value.roundToInt()} × ${maxHeight.value.roundToInt()}"
        val compact = maxWidth < 860.dp
        val gutter = if (compact) 22.dp else 36.dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(Color.White)
                .padding(horizontal = gutter, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(30.dp).background(Teal, RoundedCornerShape(8.dp))) {
                    drawRect(Color.White, Offset(7.dp.toPx(), 7.dp.toPx()),
                        androidx.compose.ui.geometry.Size(5.dp.toPx(), 16.dp.toPx()))
                    drawRect(Mint, Offset(15.dp.toPx(), 7.dp.toPx()),
                        androidx.compose.ui.geometry.Size(8.dp.toPx(), 16.dp.toPx()))
                }
                Spacer(Modifier.width(10.dp))
                Label("KtPane", 20, Ink, true)
                Spacer(Modifier.width(18.dp))
                Label(" /    INPUT LAB", 13, Muted)
                Spacer(Modifier.weight(1f))
                Label(sizeLabel, 13, Muted)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Column(Modifier.fillMaxSize().padding(horizontal = gutter, vertical = if (compact) 18.dp else 24.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Label("输入法对照台", if (compact) 24 else 28, Ink, true)
                    Spacer(Modifier.weight(1f))
                    LabButton("等宽分栏") { fraction = .5f }
                    Spacer(Modifier.width(10.dp))
                    LabButton("定位光标", primary = true) {
                        editor.edit {
                            val pos = toString().indexOf("中文")
                            selection = TextRange(if (pos >= 0) pos + 2 else length)
                        }
                        focusEditor()
                    }
                }
                Spacer(Modifier.height(8.dp))
                Label("在两栏的「中文」后输入 nihao，对比候选窗位置。拖动分隔条，观察换行后的变化。", 14, Muted)
                Spacer(Modifier.height(20.dp))
                SplitPane(fraction, { fraction = it }, Modifier.weight(1f).fillMaxWidth(),
                    minPaneWidth = 248.dp,
                    onDragFinished = {
                        // The browser can focus the canvas when the pointer hits the divider.
                        // Return to the last editor without recreating its draft or selection.
                        when (lastEditor) {
                            Editor.Compose -> focusEditor()
                            Editor.Native -> (document.getElementById("native-editor") as? HTMLTextAreaElement)?.focus()
                            null -> Unit
                        }
                    },
                    start = {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            EditorCard("Compose / Wasm", maxWidth.value.roundToInt(), focused) {
                                PaneTextArea(editor, Modifier.fillMaxSize().focusRequester(focus)
                                    .onFocusChanged {
                                        focused = it.isFocused
                                        if (focused) lastEditor = Editor.Compose
                                    },
                                    textStyle = TextStyle(fontFamily = LabFont.current, fontSize = 20.sp,
                                        lineHeight = 32.sp, color = Ink),
                                    onCaret = { info ->
                                        caret = info
                                        val rect = info.rect
                                        publish(rect.left / density, rect.top / density, rect.width / density,
                                            rect.height / density, info.lines, info.offset)
                                    }
                                )
                            }
                        }
                    },
                    end = {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            EditorCard("WebView / 原生", maxWidth.value.roundToInt(), nativeFocused) {
                                HtmlElementView(
                                    factory = {
                                        (document.createElement("textarea") as HTMLTextAreaElement).apply {
                                            id = "native-editor"
                                            setAttribute("aria-label", "WebView 原生输入框")
                                            setAttribute("spellcheck", "false")
                                            value = Sample
                                            setSelectionRange(start, start)
                                            addEventListener("focus", {
                                                nativeFocused = true
                                                lastEditor = Editor.Native
                                            })
                                            addEventListener("blur", { nativeFocused = false })
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                )
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().background(Ink, RoundedCornerShape(14.dp))
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    val rect = caret?.rect
                    fun css(px: Float?) = px?.let { (it / density).roundToInt().toString() } ?: "—"
                    Readout("当前焦点", when { focused -> "Compose"; nativeFocused -> "WebView"; else -> "未聚焦" })
                    Readout("光标 X / Y", "${css(rect?.left)} / ${css(rect?.top)}")
                    Readout("光标高度", "${css(rect?.height)} px")
                    Readout("行数", caret?.lines?.toString() ?: "—")
                    Readout("选区末端", caret?.offset?.toString() ?: "—")
                }
                Spacer(Modifier.height(9.dp))
                Label("读数来自左栏的 Compose 排版，单位为 CSS 像素。系统候选窗位置请目视核对。", 12, Muted)
            }
        }
    }
}
