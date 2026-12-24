package dev.ktpane.app

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun flags(prefix: String, source: MutableInteractionSource): String {
    val h = source.collectIsHoveredAsState().value
    val f = source.collectIsFocusedAsState().value
    val p = source.collectIsPressedAsState().value
    return "${prefix}h=${if (h) 1 else 0},f=${if (f) 1 else 0},p=${if (p) 1 else 0}"
}

@Composable
private fun tracked(label: String, onFocus: (String) -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.onFocusChanged { if (it.hasFocus) onFocus(label) }) { content() }
}

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    var focusNow by remember { mutableStateOf("none") }
    var clicksA by remember { mutableIntStateOf(0) }
    var clicksB by remember { mutableIntStateOf(0) }
    var pressClicks by remember { mutableIntStateOf(0) }
    var altClicks by remember { mutableIntStateOf(0) }
    var enabledP by remember { mutableStateOf(true) }
    var mountedP by remember { mutableStateOf(true) }
    var timerToken by remember { mutableIntStateOf(0) }

    val srcA = remember { MutableInteractionSource() }
    val srcB = remember { MutableInteractionSource() }
    val srcP = remember { MutableInteractionSource() }
    val srcCb = remember { MutableInteractionSource() }
    val srcChip = remember { MutableInteractionSource() }

    var cbChecked by remember { mutableStateOf(false) }
    var chipSelected by remember { mutableStateOf(false) }
    var disabledHits by remember { mutableIntStateOf(0) }
    var iconToggleCalls by remember { mutableIntStateOf(0) }
    var iconToggleBusy by remember { mutableStateOf(true) }
    var iconChecked by remember { mutableStateOf(false) }
    var iconBtnCalls by remember { mutableIntStateOf(0) }
    var iconBtnBusy by remember { mutableStateOf(true) }
    var busyToggleCalls by remember { mutableIntStateOf(0) }
    var busyTogglePressed by remember { mutableStateOf(false) }
    var toggleBusy by remember { mutableStateOf(true) }

    var rowClicks by remember { mutableIntStateOf(0) }
    var trailClicks by remember { mutableIntStateOf(0) }

    var items by remember { mutableStateOf(listOf("i1", "i2", "i3", "i4")) }
    val itemSources = remember { mutableMapOf<String, MutableInteractionSource>() }
    var itemClicks by remember { mutableIntStateOf(0) }

    var dark by remember { mutableStateOf(false) }
    var reducedCount by remember { mutableIntStateOf(0) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PaneText("focus=$focusNow")
        PaneText(flags("srcA ", srcA) + " | " + flags("srcB ", srcB))
        PaneText(flags("srcP ", srcP) + " | pressClicks=$pressClicks altClicks=$altClicks")
        PaneText(flags("srcCb ", srcCb) + " cb=$cbChecked | " + flags("srcChip ", srcChip) + " chip=$chipSelected")
        PaneText("disabledHits=$disabledHits rowClicks=$rowClicks trailClicks=$trailClicks")
        PaneText("iconToggleCalls=$iconToggleCalls iconChecked=$iconChecked iconBtnCalls=$iconBtnCalls")
        PaneText("busyToggleCalls=$busyToggleCalls busyTogglePressed=$busyTogglePressed")
        PaneText("clicksA=$clicksA clicksB=$clicksB itemClicks=$itemClicks reducedCount=$reducedCount")
        PaneText("items=${items.joinToString(",")}")

        tracked("btnA", { focusNow = it }) { PaneButton("外部源甲", Modifier, true, PaneButtonStyle.Secondary, srcA) { clicksA++ } }
        tracked("btnB", { focusNow = it }) { PaneButton("外部源乙", Modifier, true, PaneButtonStyle.Secondary, srcB) { clicksB++ } }

        PaneCheckbox(cbChecked, "源勾选", Modifier, true, srcCb) { cbChecked = it }
        PaneChip("源标签", selected = chipSelected, enabled = true, interactionSource = srcChip,
            onSelectedChange = { chipSelected = it })

        PaneButton("前置按钮", style = PaneButtonStyle.Secondary) {}
        PaneButton("禁用目标", enabled = false) { disabledHits++ }
        tracked("afterDisabled", { focusNow = it }) { PaneButton("禁用后按钮", style = PaneButtonStyle.Secondary) {} }

        Box(Modifier.size(width = 220.dp, height = 48.dp)) {
            if (mountedP) {
                tracked("pressTarget", { focusNow = it }) {
                    PaneButton("按压目标", Modifier.fillMaxSize(), enabledP, PaneButtonStyle.Primary, srcP) { pressClicks++ }
                }
            } else {
                PaneButton("原位替代按钮", Modifier.fillMaxSize(), style = PaneButtonStyle.Secondary) { altClicks++ }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("安排禁用", style = PaneButtonStyle.Quiet) {
                val token = ++timerToken
                enabledP = true
                scope.launch {
                    delay(750)
                    if (token == timerToken) enabledP = false
                }
            }
            PaneButton("安排销毁", style = PaneButtonStyle.Quiet) {
                val token = ++timerToken
                mountedP = true
                scope.launch {
                    delay(750)
                    if (token == timerToken) mountedP = false
                }
            }
            PaneButton("复位按压目标", style = PaneButtonStyle.Quiet) {
                timerToken++
                enabledP = true
                mountedP = true
            }
        }

        PaneButton("切换忙碌", style = PaneButtonStyle.Secondary) {
            toggleBusy = !toggleBusy
            iconToggleBusy = !iconToggleBusy
            iconBtnBusy = !iconBtnBusy
        }
        PaneToggle(
            label = "同步开关", pressed = busyTogglePressed, pressedLabel = "同步已开",
            releaseLabel = "关闭同步", busy = toggleBusy, busyLabel = "同步中",
            onPressedChange = { busyTogglePressed = it; busyToggleCalls++ },
        )
        PaneIconToggle(PaneIcons.Star, "图标忙开关", checked = iconChecked, checkedLabel = "图标忙开关",
            busy = iconToggleBusy, busyLabel = "收藏中") { iconChecked = it; iconToggleCalls++ }
        PaneIconButton(PaneIcons.Refresh, "图标忙按钮", busy = iconBtnBusy, busyLabel = "刷新中") { iconBtnCalls++ }

        PaneListItem("行标题甲", selected = false, description = "副标题甲",
            trailing = { PaneButton("行尾操作", style = PaneButtonStyle.Secondary) { trailClicks++ } }) { rowClicks++ }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { id ->
                key(id) {
                    val s = itemSources.getOrPut(id) { MutableInteractionSource() }
                    PaneButton("条目$id", selected = false, interactionSource = s, style = PaneButtonStyle.Secondary,
                        onClick = { itemClicks++ }) { PaneText(id) }
                }
            }
        }
        PaneButton("重排条目", style = PaneButtonStyle.Quiet) { items = listOf("i4", "i3", "i2", "i1") }
        PaneButton("移除条目", style = PaneButtonStyle.Quiet) { items = items.filterNot { it == "i1" || it == "i2" } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("安排重排", style = PaneButtonStyle.Quiet) {
                val token = ++timerToken
                scope.launch {
                    delay(650)
                    if (token == timerToken) items = listOf("i4", "i3", "i2", "i1")
                }
            }
            PaneButton("安排移除", style = PaneButtonStyle.Quiet) {
                val token = ++timerToken
                scope.launch {
                    delay(650)
                    if (token == timerToken) items = items.filterNot { it == "i1" || it == "i2" }
                }
            }
        }

        PaneTheme(colors = if (dark) DarkPaneColors else LightPaneColors) {
            Column(Modifier.background(LocalPaneColors.current.canvas).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tracked("ringPrimary", { focusNow = it }) { PaneButton("环主按钮", style = PaneButtonStyle.Primary) {} }
                tracked("ringSecondary", { focusNow = it }) { PaneButton("环次按钮", style = PaneButtonStyle.Secondary) {} }
                tracked("ringChip", { focusNow = it }) { PaneChip("环片标签", selected = false, onSelectedChange = {}) }
                tracked("themeSwitch", { focusNow = it }) { PaneButton("切换主题明暗", style = PaneButtonStyle.Quiet) { dark = !dark } }
            }
        }
        PaneButton("动效按压计数", style = PaneButtonStyle.Primary) { reducedCount++ }
    }
}
