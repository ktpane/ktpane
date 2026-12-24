package dev.ktpane.app

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun focusTag(tag: String, onFocus: (String) -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.onFocusChanged { if (it.hasFocus) onFocus(tag) }) { content() }
}

@Composable
fun App() {
    val scope = rememberCoroutineScope()
    var focusNow by remember { mutableStateOf("none") }
    var refClicks by remember { mutableIntStateOf(0) }
    var outerEsc by remember { mutableIntStateOf(0) }

    // Dialogs: nested, Esc layering, single-callback latch, exit guard and reopen.
    var dlgOpen by remember { mutableStateOf(false) }
    var innerOpen by remember { mutableStateOf(false) }
    var dlgDismiss by remember { mutableIntStateOf(0) }
    var innerDismiss by remember { mutableIntStateOf(0) }
    var innerTrigInOuter by remember { mutableIntStateOf(0) }
    var outerBtnClicks by remember { mutableIntStateOf(0) }
    var underClicks by remember { mutableIntStateOf(0) }
    val dlgTrigFR = remember { FocusRequester() }
    val innerTrigFR = remember { FocusRequester() }
    val innerContentFR = remember { FocusRequester() }

    // Trigger removed while dialog open.
    var remDlgOpen by remember { mutableStateOf(false) }
    var remTrigMounted by remember { mutableStateOf(true) }
    var remDlgDismiss by remember { mutableIntStateOf(0) }
    val remTrigFR = remember { FocusRequester() }

    // Drawer / Sheet.
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerDismiss by remember { mutableIntStateOf(0) }
    var drawerInnerClicks by remember { mutableIntStateOf(0) }
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetDismiss by remember { mutableIntStateOf(0) }
    var sheetInnerClicks by remember { mutableIntStateOf(0) }

    // Menu / Select focus return.
    var menuPicks by remember { mutableIntStateOf(0) }
    var selIdx by remember { mutableIntStateOf(1) }
    var selPicks by remember { mutableIntStateOf(0) }
    var selTrigMounted by remember { mutableStateOf(true) }
    val outField = remember { TextFieldState() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) outerEsc++
                false
            },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PaneText("focus=$focusNow outerEsc=$outerEsc refClicks=$refClicks")
        PaneText("dlg open=$dlgOpen/$innerOpen dis=$dlgDismiss/$innerDismiss inBtn=$innerTrigInOuter outBtn=$outerBtnClicks underClicks=$underClicks")
        PaneText("rem dlg=$remDlgOpen trig=$remTrigMounted dis=$remDlgDismiss")
        PaneText("drawer open=$drawerOpen dis=$drawerDismiss inner=$drawerInnerClicks sheet open=$sheetOpen dis=$sheetDismiss inner=$sheetInnerClicks")
        PaneText("menuPicks=$menuPicks selIdx=$selIdx selPicks=$selPicks selTrig=$selTrigMounted")

        focusTag("dlgTrigger", { focusNow = it }) {
            PaneButton("打开外层对话框", Modifier.focusRequester(dlgTrigFR), style = PaneButtonStyle.Secondary) {
                dlgOpen = true
            }
        }
        PaneButton("焦点参照按钮", style = PaneButtonStyle.Quiet) { refClicks++ }
        PaneButton("延时打开外层对话框", style = PaneButtonStyle.Quiet) {
            scope.launch {
                delay(850)
                dlgOpen = true
            }
        }

        PaneButton("打开抽屉", style = PaneButtonStyle.Secondary) { drawerOpen = true }
        PaneButton("打开面板", style = PaneButtonStyle.Secondary) { sheetOpen = true }

        Box {
            PaneButton("底层遮挡计数", style = PaneButtonStyle.Secondary) { underClicks++ }
        }

        PaneMenu("菜单焦点甲", listOf("菜单焦点项一", "菜单焦点项二", "菜单焦点项三")) { menuPicks = it + 1 }
        PaneButton("菜单后邻按钮", style = PaneButtonStyle.Quiet) {}

        if (selTrigMounted) {
            PaneSelect(listOf("选择零", "选择一", "选择二"), selIdx, Modifier) { selIdx = it; selPicks++ }
        }
        PaneTextField(outField, label = "外部输入框", placeholder = "外部输入框")

        PaneButton("打开可移除触发器对话框", style = PaneButtonStyle.Quiet) { remDlgOpen = true }
        if (remTrigMounted) {
            PaneButton("可移除对话框触发器", Modifier.focusRequester(remTrigFR)) { remDlgOpen = true }
        }
        PaneButton("延时移除选择器触发器", style = PaneButtonStyle.Quiet) {
            scope.launch {
                delay(900)
                selTrigMounted = false
            }
        }
        PaneButton("恢复选择器", style = PaneButtonStyle.Quiet) { selTrigMounted = true }
    }

    PaneDialog(
        open = dlgOpen,
        title = "外层对话框",
        onDismissRequest = { dlgDismiss++; dlgOpen = false },
        returnFocus = dlgTrigFR,
        actions = {
            PaneButton("关闭外层") { dlgOpen = false }
        },
    ) {
        focusTag("outerInner", { focusNow = it }) {
            PaneButton("外层内部按钮") { outerBtnClicks++ }
        }
        focusTag("innerTrigger", { focusNow = it }) {
            PaneButton("打开内层对话框", Modifier.focusRequester(innerTrigFR)) { innerOpen = true }
        }
        PaneButton("只关闭外层旧弹层") { dlgOpen = false }
        PaneButton("安排外层延时自关") {
            scope.launch {
                delay(1800)
                dlgOpen = false
            }
        }
        PaneButton("对话框确认") {}
    }

    PaneDialog(
        open = innerOpen,
        title = "内层对话框",
        onDismissRequest = { innerDismiss++; innerOpen = false },
        returnFocus = innerTrigFR,
        actions = {
            PaneButton("关闭内层") { innerOpen = false }
        },
    ) {
        Box(Modifier.focusRequester(innerContentFR).focusable()) {
            PaneText("内层内容焦点")
        }
        PaneButton("内层确认按钮") {}
    }

    PaneDialog(
        open = remDlgOpen,
        title = "可移除对话框",
        onDismissRequest = { remDlgDismiss++; remDlgOpen = false },
        returnFocus = remTrigFR,
        actions = {
            PaneButton("关窗并移除触发器") { remTrigMounted = false; remDlgOpen = false }
        },
    ) {
        PaneText("可移除内容")
    }

    PaneDrawer(
        title = "抽屉标题",
        open = drawerOpen,
        onDismissRequest = { drawerDismiss++; drawerOpen = false },
        returnFocus = null,
    ) {
        PaneButton("抽屉内按钮") { drawerInnerClicks++ }
    }

    PaneSheet(
        open = sheetOpen,
        title = "面板标题",
        onDismissRequest = { sheetDismiss++; sheetOpen = false },
    ) {
        PaneButton("面板内按钮") { sheetInnerClicks++ }
    }
}
