package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    var outerKeys by remember { mutableIntStateOf(0) }
    var outerArrows by remember { mutableIntStateOf(0) }
    var outerEsc by remember { mutableIntStateOf(0) }

    var lastGateKey by remember { mutableStateOf("none") }
    var gateTabSel by remember { mutableIntStateOf(0) }
    var gateTabCalls by remember { mutableIntStateOf(0) }

    var autoSel by remember { mutableIntStateOf(0) }
    var autoCalls by remember { mutableIntStateOf(0) }
    var manSel by remember { mutableIntStateOf(0) }
    var manCalls by remember { mutableIntStateOf(0) }

    var radioSel by remember { mutableIntStateOf(0) }
    var radioDupSel by remember { mutableIntStateOf(0) }
    var radioDupCalls by remember { mutableIntStateOf(0) }

    var tgSel by remember { mutableStateOf(setOf(0)) }
    var tgCalls by remember { mutableIntStateOf(0) }

    var bgLast by remember { mutableStateOf(-1) }
    var bgCalls by remember { mutableIntStateOf(0) }

    var stOneSel by remember { mutableIntStateOf(0) }
    var stOneCalls by remember { mutableIntStateOf(0) }
    var stMultiSel by remember { mutableIntStateOf(0) }
    var stMultiLog by remember { mutableStateOf("") }
    var stNarrowSel by remember { mutableIntStateOf(0) }
    var stDisCalls by remember { mutableIntStateOf(0) }

    var dynItems by remember { mutableStateOf(listOf("动甲", "动乙", "动丙", "动丁")) }
    var dynSel by remember { mutableIntStateOf(1) }

    var rtlTabSel by remember { mutableIntStateOf(0) }
    var ccSel by remember { mutableIntStateOf(0) }
    var ccPreviewSel by remember { mutableIntStateOf(0) }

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
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PaneText("outerKeys=$outerKeys outerArrows=$outerArrows outerEsc=$outerEsc")
        PaneText("gate last=$lastGateKey sel=$gateTabSel calls=$gateTabCalls")
        PaneText("tabs auto=$autoSel/$autoCalls man=$manSel/$manCalls")
        PaneText("radio sel=$radioSel dup=$radioDupSel/$radioDupCalls")
        PaneText("tg set=${tgSel.sorted().joinToString(",")} calls=$tgCalls")
        PaneText("bg last=$bgLast calls=$bgCalls")
        PaneText("steps one=$stOneSel/$stOneCalls multi=$stMultiSel log=$stMultiLog narrow=$stNarrowSel dis=$stDisCalls")
        PaneText("dyn items=${dynItems.joinToString(",")} sel=$dynSel")
        PaneText("rtlTab=$rtlTabSel cc=$ccSel ccP=$ccPreviewSel")

        CompositionLocalProvider(LocalPaneFocusGate provides { key ->
            lastGateKey = key.toString()
            key.toString() != "乙页"
        }) {
            PaneTabs(listOf("甲页", "乙页", "丙页"), gateTabSel, Modifier) { gateTabSel = it; gateTabCalls++ }
        }

        PaneTabs(listOf("自动一", "自动二", "自动三"), autoSel, PaneTabActivation.Automatic, Modifier) {
            autoSel = it; autoCalls++
        }
        PaneTabs(listOf("手动一", "手动二", "手动三"), manSel, PaneTabActivation.Manual, Modifier) {
            manSel = it; manCalls++
        }

        PaneRadioGroup(listOf("无线甲", "无线乙", "无线丙"), radioSel) { radioSel = it }
        PaneRadioGroup(listOf("同名", "同名", "第三"), radioDupSel) { radioDupSel = it; radioDupCalls++ }

        PaneToggleGroup(listOf("多选一", "多选二", "多选三"), tgSel, Modifier, multiple = true) {
            tgSel = it; tgCalls++
        }

        PaneButtonGroup(listOf("钮一", "钮二禁", "钮三"), disabled = setOf(1)) { bgLast = it; bgCalls++ }
        PaneButtonGroup(emptyList()) { bgLast = 99 }

        PaneSteps(listOf("唯一步"), stOneSel, Modifier) { stOneSel = it; stOneCalls++ }
        PaneSteps(
            listOf(PaneStep("第一步"), PaneStep("禁用步", enabled = false), PaneStep("第三步")),
            stMultiSel, Modifier,
        ) { stMultiSel = it; stMultiLog += "$it," }
        Box(Modifier.width(200.dp)) {
            PaneSteps(listOf("窄一", "窄二", "窄三"), stNarrowSel) { stNarrowSel = it }
        }
        PaneSteps(
            listOf(PaneStep("禁甲", enabled = false), PaneStep("禁乙", enabled = false)),
            0, Modifier,
        ) { stDisCalls++ }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneMenu("全禁菜单", listOf("禁项一", "禁项二"), disabled = setOf(0, 1)) {}
            PaneMenu("空菜单", emptyList()) {}
            PaneMenu("可用菜单", listOf("菜单一", "菜单二")) {}
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            PaneTabs(listOf("右甲", "右乙", "右丙"), rtlTabSel) { rtlTabSel = it }
        }

        PaneChoiceCards(listOf("卡甲", "卡乙", "卡丙"), ccSel) { ccSel = it }
        PaneChoiceCards(
            options = listOf("预甲", "预乙", "预丙"),
            selected = ccPreviewSel,
            preview = { idx -> PaneText("预览图$idx") },
        ) { ccPreviewSel = it }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton("延时重排组", style = PaneButtonStyle.Secondary) {
                scope.launch {
                    delay(2500)
                    dynItems = listOf("动丙", "动丁", "动乙", "动甲")
                }
            }
            PaneButton("延时删除聚焦项", style = PaneButtonStyle.Secondary) {
                scope.launch {
                    delay(2500)
                    dynItems = dynItems.filterNot { it == "动乙" }
                }
            }
        }
        PaneTabs(dynItems, dynSel.coerceIn(0, (dynItems.size - 1).coerceAtLeast(0)), PaneTabActivation.Manual, Modifier) { dynSel = it }
    }
}
