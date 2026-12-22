@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

private fun page(): String = js("new URLSearchParams(location.search).get('page') || document.querySelector('meta[name=workbench]')?.content || 'feed'")
private val LocalThemeToggle = staticCompositionLocalOf<() -> Unit> { {} }
private val LocalDark = staticCompositionLocalOf { true }

@Composable
fun App() {
    val route = remember { page() }
    var dark by remember { mutableStateOf(true) }
    val palette = when {
        !dark -> LightPaneColors.copy(accent = Color(0xff355eb8), tint = Color(0xffe2ebff))
        else -> PaneColors(
            canvas = Color(0xff19191c), surface = Color(0xff141416), ink = Color(0xffededf1),
            muted = Color(0xffa0a0ab), line = Color(0xff323236), accent = if (route == "feed") Color(0xffbca5ff) else Color(0xff88aeff),
            onAccent = Color(0xff0d1d3b), tint = if (route == "feed") Color(0xff392f52) else Color(0xff2c3549), danger = Color(0xffff9187)
        )
    }
    PaneStyle(CompactPaneMetrics) {
        PaneTheme(dark, palette) {
            CompositionLocalProvider(LocalDark provides dark, LocalThemeToggle provides { dark = !dark }) {
                Box(Modifier.fillMaxSize().background(palette.surface)) {
                    when (route) {
                        "chat" -> ChatPage()
                        "form" -> Editors()
                        "compose" -> ComposerDemo()
                        "streams" -> PaneText(checkStreams())
                        "media" -> Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) { PaneMediaShelf(Modifier.widthIn(max = 620.dp)) }
                        else -> FeedPage()
                    }
                }
            }
        }
    }
}

@Composable
fun WorkbenchSettings(extra: @Composable ColumnScope.() -> Unit = {}) {
    val focus = remember { FocusRequester() }
    var open by remember { mutableStateOf(false) }
    PaneIconButton(PaneIcons.Filter, "工作台设置", Modifier.size(32.dp).focusRequester(focus)) { open = true }
    PaneDialog(open, "工作台设置", { open = false }, focus,
        actions = { PaneButton("完成") { open = false } }) {
        extra()
        Preferences()
    }
}

private class SampleSettings {
    val date = mutableStateOf(PaneDate(2026, 12, 20))
    val count = mutableIntStateOf(20)
    val alias = TextFieldState()
}

@Composable
private fun Preferences(settings: SampleSettings = remember { SampleSettings() }) {
    val toggle = LocalThemeToggle.current
    val colors = LocalPaneColors.current
    var date by settings.date
    var count by settings.count
    val alias = settings.alias
    var check by remember { mutableStateOf("") }
    LaunchedEffect(alias.text.toString(), date, count) {
        val name = alias.text.toString().trim()
        check = if (name.isEmpty()) "" else "正在检查名称…"
        if (name.isNotEmpty()) {
            delay(if (name == "系统") 550 else 120)
            check = if (name == "系统") "该名称已保留" else "名称可用"
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneSwitch(LocalDark.current, "深色外观") { toggle() }
        PaneSeparator()
        PaneText("离线样本", size = 13.sp, color = colors.muted)
        PaneTextField(alias, Modifier.fillMaxWidth(), placeholder = "样本名称")
        if (check.isNotEmpty()) PaneText(check, color = colors.muted, size = 12.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText("记录日期", Modifier.weight(1f))
            PaneDatePicker(date) { date = it }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PaneText("样本数量", Modifier.weight(1f))
            PaneStepper(count, range = 1..100, label = "样本数量") { count = it }
        }
        PaneText("表单演练 · 样本参数只在本次编辑中保留", color = colors.muted, size = 12.sp)
    }
}

@Composable
private fun Editors() {
    val settings = remember { SampleSettings() }
    var split by remember { mutableFloatStateOf(.57f) }
    val area = rememberTextFieldState()
    val auto = rememberTextFieldState()
    val prompt = rememberTextFieldState()
    var sends by remember { mutableIntStateOf(0) }
    val colors = LocalPaneColors.current
    val fields: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PaneText("输入与选区", size = 20.sp, weight = FontWeight.SemiBold)
            PaneTextArea(area, Modifier.fillMaxWidth().height(132.dp)
                .border(1.dp, colors.line, RoundedCornerShape(8.dp))
                .semantics { contentDescription = "正文输入" }.padding(12.dp))
            PaneAutoTextArea(auto, Modifier.fillMaxWidth(), placeholder = "自增高输入")
            PanePrompt(prompt, placeholder = "提问输入") { sends++ }
            PaneText("已提交 $sends 次", color = colors.muted)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
        if (maxWidth >= 650.dp) {
            SplitPane(split, { split = it }, Modifier.fillMaxSize(), minPaneWidth = 280.dp, dividerColor = colors.muted,
                start = { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { fields() } },
                end = { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { Preferences(settings) } })
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                fields()
                Preferences(settings)
            }
        }
    }
}
