@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.text.input.*
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

private fun inputScene(): String? = js("new URLSearchParams(window.location.search).get('scene')")

@Composable
fun App() {
    if (inputScene() == "share") ShareScene() else InputsScene()
}

@Composable
private fun InputsScene() {
    val otpState = remember { TextFieldState() }
    var otpCalls by remember { mutableIntStateOf(0) }
    var otpLast by remember { mutableStateOf("-") }
    val tfState = remember { TextFieldState() }
    var tfErr by remember { mutableStateOf<String?>(null) }
    val ffState = remember { TextFieldState() }
    var ffErr by remember { mutableStateOf<String?>(null) }
    val reqState = remember { TextFieldState() }
    val areaState = remember { TextFieldState() }

    val searchState = remember { TextFieldState() }
    var searchCalls by remember { mutableIntStateOf(0) }
    var searchLast by remember { mutableStateOf("-") }
    val pillState = remember { TextFieldState() }
    val trailState = remember { TextFieldState() }
    var trailCalls by remember { mutableIntStateOf(0) }
    val legacyState = remember { TextFieldState() }
    var legacyCalls by remember { mutableIntStateOf(0) }
    var legacyLast by remember { mutableStateOf("-") }

    var cbSel by remember { mutableStateOf(-1) }
    var cbCalls by remember { mutableIntStateOf(0) }
    var outerEsc by remember { mutableIntStateOf(0) }

    Column(
        Modifier.fillMaxSize().padding(12.dp)
            .onKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.key == Key.Escape) {
                    outerEsc++
                }
                false
            },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PaneText("otp=$otpCalls:${otpLast} otpComp=${otpState.composition != null} otpTxt=${otpState.text.toString()} outerEsc=$outerEsc")
        PaneText("tfLen=${tfState.text.length} tfTxt=${tfState.text.toString().replace("\n", "\\n")} areaTxt=${areaState.text.toString().replace("\n", "\\n")} tfErrSet=${!tfErr.isNullOrBlank()}")
        PaneText("sCalls=$searchCalls sLast=$searchLast tCalls=$trailCalls leg=$legacyCalls:$legacyLast cb=$cbSel/$cbCalls sTxt=${searchState.text.toString().replace(" ", "_")} tTxt=${trailState.text.toString().replace(" ", "_")}")

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            PaneInputOTP(otpState, length = 6, label = "验证码") { code ->
                otpCalls++
                otpLast = code
            }
            Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneTextField(tfState, label = "基础输入", placeholder = "基础占位", error = tfErr)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneButton("设输入错误", style = PaneButtonStyle.Quiet) { tfErr = "基础格式不对" }
                    PaneButton("清输入错误", style = PaneButtonStyle.Quiet) { tfErr = null }
                }
            }
            Column(Modifier.width(270.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneFormField(label = "表单域", state = ffState, helper = "填写说明文本", error = ffErr)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneButton("设表单错误", style = PaneButtonStyle.Quiet) { ffErr = "邮箱格式有误" }
                    PaneButton("清表单错误", style = PaneButtonStyle.Quiet) { ffErr = "" }
                }
                PaneFormField(label = "表单必填", state = reqState, required = true, helper = "必填辅助")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneAutoTextArea(areaState, label = "多行备注", placeholder = "多行占位", modifier = Modifier.width(250.dp))
            }
            Column(Modifier.width(450.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaneSearchField(searchState, label = "站内搜索", placeholder = "站内占位", clearLabel = "清空") { q ->
                    searchCalls++
                    searchLast = q
                }
                PaneSearchField(pillState, label = "胶囊搜索", placeholder = "胶囊占位", clearLabel = "胶囊清空",
                    pill = true, iconClear = true, leadingIcon = true)
                PaneSearchField(trailState, label = "尾槽搜索", placeholder = "尾槽占位", clearLabel = "尾清空",
                    trailing = { PaneButton("附加筛选", style = PaneButtonStyle.Quiet) { trailCalls++ } }) { q ->
                    searchLast = "T:" + q
                }
                PaneSearchField(legacyState, Modifier.width(420.dp), "旧占位", "旧清空", true, "旧签名搜索") { q ->
                    legacyCalls++
                    legacyLast = q
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.width(280.dp)) {
                PaneCombobox(
                    options = listOf("甲一", "乙二", "乙三", "丙四"),
                    selected = if (cbSel in 0..3) cbSel else null,
                    placeholder = "选择组合项",
                    searchPlaceholder = "组合搜索框",
                    emptyText = "没有组合匹配",
                ) { index ->
                    cbSel = index
                    cbCalls++
                }
            }
        }
    }
}

@Composable
private fun ShareScene() {
    var failNext by remember { mutableStateOf(false) }
    var invCount by remember { mutableIntStateOf(0) }
    var invBatch by remember { mutableStateOf("-") }
    var invRole by remember { mutableStateOf("-") }
    var roleChanged by remember { mutableStateOf("-") }
    var removed by remember { mutableStateOf("-") }
    val members = listOf(
        PaneShareMember("a@example.com", "可查看"),
        PaneShareMember("locked@example.com", "可编辑", locked = true),
    )
    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText("inv=$invCount batch=$invBatch role=$invRole rc=$roleChanged rm=$removed failNext=$failNext")
        PaneButton("下次邀请失败", style = PaneButtonStyle.Quiet) { failNext = true }
        PaneShare(
            link = "https://share.invalid/d/abc123",
            members = members,
            roles = listOf("可查看", "可编辑"),
            onRoleChange = { m, r -> roleChanged = m.email + ":" + r },
            onRemove = { m -> removed = m.email },
            onInvite = { emails, role ->
                invCount++
                invBatch = emails.joinToString("|")
                invRole = role
                if (failNext) {
                    failNext = false
                    "模拟邀请被拒"
                } else null
            },
        )
    }
}
