@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun modeParam(): String? = js("new URLSearchParams(window.location.search).get('mode')")
private fun rtlParam(): Boolean = js("new URLSearchParams(window.location.search).get('rtl') === '1'")

@Composable
fun App() {
    val mode = remember { modeParam() }
    when (mode) {
        "anchors" -> AnchorScene(remember { rtlParam() })
        "remove" -> RemoveScene()
        else -> MainMenuScene()
    }
}

@Composable
private fun MainMenuScene() {
    var outerKeys by remember { mutableIntStateOf(0) }
    var outerArrows by remember { mutableIntStateOf(0) }
    var outerEsc by remember { mutableIntStateOf(0) }

    var longSel by remember { mutableIntStateOf(-1) }
    var longCalls by remember { mutableIntStateOf(0) }
    var tailSel by remember { mutableIntStateOf(-1) }
    var tailCalls by remember { mutableIntStateOf(0) }
    var headSel by remember { mutableIntStateOf(-1) }
    var headCalls by remember { mutableIntStateOf(0) }
    var singleSel by remember { mutableIntStateOf(-1) }
    var singleCalls by remember { mutableIntStateOf(0) }
    var abCalls by remember { mutableIntStateOf(0) }

    var mbMenu by remember { mutableIntStateOf(-1) }
    var mbItem by remember { mutableIntStateOf(-1) }
    var mbCalls by remember { mutableIntStateOf(0) }

    var selIdx by remember { mutableIntStateOf(15) }
    var selCalls by remember { mutableIntStateOf(0) }

    var ctxPick by remember { mutableIntStateOf(-1) }
    var ctxCalls by remember { mutableIntStateOf(0) }

    var rtlRadioSel by remember { mutableIntStateOf(0) }
    var rtlRadioCalls by remember { mutableIntStateOf(0) }
    var rtlStepSel by remember { mutableIntStateOf(0) }
    var rtlStepCalls by remember { mutableIntStateOf(0) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    outerKeys++
                    if (ev.key == Key.DirectionUp || ev.key == Key.DirectionDown ||
                        ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight
                    ) outerArrows++
                    if (ev.key == Key.Escape) outerEsc++
                }
                false
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaneText("outerKeys=$outerKeys outerArrows=$outerArrows outerEsc=$outerEsc")
        PaneText("long=$longSel/$longCalls tail=$tailSel/$tailCalls head=$headSel/$headCalls single=$singleSel/$singleCalls ab=$abCalls")
        PaneText("mb=$mbMenu/$mbItem/$mbCalls sel=$selIdx/$selCalls ctx=$ctxPick/$ctxCalls rtlR=$rtlRadioSel/$rtlRadioCalls rtlS=$rtlStepSel/$rtlStepCalls")

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneMenu("长菜单锚", (0..39).map { "长项" + it.toString().padStart(2, '0') }, disabled = setOf(39)) {
                longSel = it; longCalls++
            }
            PaneMenu("尾禁菜单", listOf("尾甲", "尾乙", "尾丙"), disabled = setOf(2)) { tailSel = it; tailCalls++ }
            PaneMenu("首禁菜单", listOf("首禁甲", "首乙", "首丙"), disabled = setOf(0)) { headSel = it; headCalls++ }
            PaneMenu("单项菜单", listOf("唯一项")) { singleSel = it; singleCalls++ }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PaneButtonGroup(listOf("全禁钮甲", "全禁钮乙"), disabled = setOf(0, 1)) { abCalls++ }
            PaneMenu("空顶菜单", emptyList()) { abCalls += 100 }
            PaneMenu("全禁菜单二", listOf("全禁项"), disabled = setOf(0)) { abCalls += 100 }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PaneMenubar(
                listOf(
                    "文件" to listOf("新建", "打开", "保存"),
                    "空顶栏" to emptyList(),
                    "视图" to listOf("缩放", "全屏"),
                ),
            ) { m, i -> mbMenu = m; mbItem = i; mbCalls++ }
            PaneSelect((0..29).map { "长选" + it.toString().padStart(2, '0') }, selIdx, Modifier.width(200.dp)) {
                selIdx = it; selCalls++
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PaneContextMenu(
                listOf("右键一", "右键二", "右键三"),
                onSelect = { ctxPick = it; ctxCalls++ },
                modifier = Modifier.size(220.dp, 56.dp),
            ) { PaneText("右键目标块") }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                PaneRadioGroup(listOf("右无甲", "右无乙", "右无丙"), rtlRadioSel, Modifier.width(260.dp)) {
                    rtlRadioSel = it; rtlRadioCalls++
                }
            }
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            PaneSteps(listOf("步甲", "步乙", "步丙"), rtlStepSel, Modifier.width(340.dp)) {
                rtlStepSel = it; rtlStepCalls++
            }
        }
    }
}

@Composable
private fun AnchorScene(rtl: Boolean) {
    var ancSel by remember { mutableIntStateOf(-1) }
    var ancCalls by remember { mutableIntStateOf(0) }
    var lastSrc by remember { mutableStateOf("none") }
    val dir = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides dir) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.align(Alignment.Center)) {
                PaneText("anc=$ancSel/$ancCalls src=$lastSrc")
            }
            Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                PaneMenu("左上锚", listOf("左上项一", "左上项二", "左上项三")) { ancSel = it; ancCalls++; lastSrc = "tl" }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                PaneSelect(listOf("右上选零", "右上选一", "右上选二"), 0, Modifier.width(136.dp)) {
                    ancSel = it; ancCalls++; lastSrc = "tr"
                }
            }
            Box(Modifier.align(Alignment.BottomStart).padding(8.dp)) {
                PaneContextMenu(
                    listOf("左下项一", "左下项二", "左下项三"),
                    onSelect = { ancSel = it; ancCalls++; lastSrc = "bl" },
                    modifier = Modifier.size(136.dp, 48.dp),
                ) { PaneText("左下右键区") }
            }
            Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                PaneMenu("右下锚", listOf("右下项甲", "右下项乙", "右下项丙")) { ancSel = it; ancCalls++; lastSrc = "br" }
            }
        }
    }
}

@Composable
private fun RemoveScene() {
    val scope = rememberCoroutineScope()
    var menuMounted by remember { mutableStateOf(true) }
    var ctxMounted by remember { mutableStateOf(true) }
    var remCalls by remember { mutableIntStateOf(0) }
    var remPick by remember { mutableIntStateOf(-1) }
    var underClicks by remember { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("remMenu=$menuMounted remCtx=$ctxMounted rem=$remPick/$remCalls under=$underClicks")
        PaneButton("安排移除菜单锚", style = PaneButtonStyle.Secondary) {
            scope.launch { delay(900); menuMounted = false }
        }
        if (menuMounted) {
            PaneMenu("待移除菜单锚", listOf("移除菜单一", "移除菜单二", "移除菜单三")) { remPick = it; remCalls++ }
        } else {
            PaneButton("菜单底层占位", style = PaneButtonStyle.Quiet) { underClicks++ }
        }
        Spacer(Modifier.height(12.dp))
        PaneButton("安排移除右键锚", style = PaneButtonStyle.Secondary) {
            scope.launch { delay(900); ctxMounted = false }
        }
        if (ctxMounted) {
            PaneContextMenu(
                listOf("移除右键一", "移除右键二"),
                onSelect = { remPick = it; remCalls++ },
                modifier = Modifier.size(180.dp, 48.dp),
            ) { PaneText("待移除右键目标") }
        } else {
            PaneButton("右键底层占位", style = PaneButtonStyle.Quiet) { underClicks++ }
        }
    }
}
