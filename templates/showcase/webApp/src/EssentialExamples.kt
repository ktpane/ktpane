package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun PaneButtonGroupExample(english: Boolean) {
    val actions = if (english) listOf("Save", "Publish", "Archive") else listOf("保存", "发布", "归档")
    val results = if (english) listOf("Draft saved", "Published", "Archived") else listOf("草稿已保存", "已发布", "已归档")
    var status by remember { mutableIntStateOf(0) }
    var vertical by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneButtonGroup(actions, primary = 1, disabled = if (status == 1) emptySet() else setOf(2),
            vertical = vertical) { status = it }
        PaneBadge(results[status])
        PaneSwitch(vertical, if (english) "Vertical layout" else "纵向排列") { vertical = it }
    }
}

@Composable
fun PaneInputGroupExample(english: Boolean) {
    val name = remember { TextFieldState("studio") }
    var privateSite by remember { mutableStateOf(false) }
    val domain = if (privateSite) ".internal" else ".example"
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneInputGroup(name, prefix = "https://", suffix = domain,
            placeholder = if (english) "Site name" else "站点名")
        PaneSwitch(privateSite, if (english) "Internal site" else "内部站点") { privateSite = it }
        PaneText((if (english) "Stored name · " else "保存的名称 · ") + name.text)
    }
}

@Composable
fun PaneLabelExample(english: Boolean) {
    val target = remember { FocusRequester() }
    val value = remember { TextFieldState() }
    val name = if (english) "Project name" else "项目名称"
    Column(Modifier.widthIn(max = 348.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaneLabel(name, target = target, required = true)
        PaneTextField(value, Modifier.fillMaxWidth().focusRequester(target), placeholder = if (english) "Enter a name" else "请输入名称",
            label = name)
        PaneButton(if (english) "Focus name" else "返回名称输入框", style = PaneButtonStyle.Secondary) {
            target.requestFocus()
        }
    }
}

@Composable
fun PaneToggleExample(english: Boolean) {
    var pinned by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneToggle(if (english) "Pin note" else "置顶笔记", pinned,
            pressedLabel = if (english) "Pinned" else "已置顶", enabled = !locked) { pinned = it }
        PaneSwitch(locked, if (english) "Read only" else "只读模式") { locked = it }
        PaneText(if (pinned) {
            if (english) "At the top of the list" else "显示在笔记列表顶部"
        } else {
            if (english) "Sorted by date" else "按日期排序"
        })
    }
}

@Composable
fun PaneMarkerExample(english: Boolean) {
    val query = remember(english) { TextFieldState("lake") }
    val line = if (english) "Lake guide · Walk from the lake to the lighthouse."
        else "Lake 湖区指南 · 沿着湖岸走到 lakeside 灯塔。"
    var matchCase by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSearchField(query, placeholder = if (english) "Find text" else "查找文字",
            clearLabel = if (english) "Clear" else "清空")
        PaneMarker(line, query.text.toString(), ignoreCase = !matchCase)
        PaneSwitch(matchCase, if (english) "Match case" else "区分大小写") { matchCase = it }
    }
}

@Composable
fun PaneDirectionExample(english: Boolean) {
    var rtl by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSwitch(rtl, if (english) "Right to left" else "从右向左排列") { rtl = it }
        PaneDirection(rtl) {
            PaneCard(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    PaneBadge("A")
                    PaneText(if (rtl) "RTL" else "LTR")
                    PaneBadge("B")
                }
                PaneDirection(rtl = false) { PaneText("2026 / 04 / 18") }
            }
        }
    }
}

@Composable
fun PaneAlertDialogExample(english: Boolean) {
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(true) }
    val trigger = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneBadge(if (draft) {
            if (english) "Unsaved changes" else "有未保存的修改"
        } else {
            if (english) "Draft discarded" else "草稿已丢弃"
        })
        val label = if (draft) {
            if (english) "Close editor" else "关闭编辑器"
        } else {
            if (english) "Create draft" else "新建草稿"
        }
        PaneButton(label, Modifier.focusRequester(trigger)) {
            if (draft) open = true else draft = true
        }
        PaneAlertDialog(open, if (english) "Discard draft?" else "丢弃草稿？",
            if (english) "Unsaved changes will be lost." else "关闭后无法恢复本次修改。",
            onDismissRequest = { open = false }, destructive = true,
            confirmLabel = if (english) "Discard" else "丢弃",
            cancelLabel = if (english) "Keep editing" else "继续编辑", returnFocus = trigger) {
            draft = false
            open = false
        }
    }
}

@Composable
fun PaneNavigationMenuExample(english: Boolean) {
    val groups = if (english) listOf(
        PaneNavigationSection("Library", listOf("Recent", "Starred", "Archived")),
        PaneNavigationSection("Settings", listOf("Account", "Appearance"))
    ) else listOf(
        PaneNavigationSection("资料库", listOf("最近打开", "星标", "归档")),
        PaneNavigationSection("设置", listOf("账号", "外观"))
    )
    var page by remember { mutableStateOf(0 to 0) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneNavigationMenu(groups, current = page) { section, link -> page = section to link }
        val group = groups[page.first]
        PaneText(group.label + " / " + group.destinations[page.second])
    }
}

@Composable
fun PaneSheetExample(english: Boolean) {
    var open by remember { mutableStateOf(false) }
    var format by remember { mutableIntStateOf(0) }
    var draft by remember { mutableIntStateOf(0) }
    val formats = listOf("PDF", "HTML", "TXT")
    val trigger = remember { FocusRequester() }
    val title = if (english) "Export format" else "导出格式"
    PaneButton(title + " · " + formats[format], Modifier.focusRequester(trigger)) {
        draft = format
        open = true
    }
    PaneSheet(open, title, { open = false }, returnFocus = trigger,
        closeLabel = if (english) "Close" else "关闭") {
        PaneChoiceCards(formats, draft) { draft = it }
        PaneButton(if (english) "Done" else "完成") {
            format = draft
            open = false
        }
    }
}

@Composable
fun PaneChoiceCardsExample(english: Boolean) {
    val options = if (english) listOf("Local", "Team", "Cloud") else listOf("本机", "团队", "云端")
    val descriptions = if (english) mapOf(0 to "Save on this device", 1 to "Ask for access", 2 to "Sync across devices")
        else mapOf(0 to "仅保存在这台设备", 1 to "需先申请团队权限", 2 to "在多台设备之间同步")
    var target by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneChoiceCards(options, target, descriptions = descriptions, disabled = setOf(1)) { target = it }
        PaneBadge((if (english) "Destination · " else "保存到 · ") + options[target])
    }
}

@Composable
fun PaneProgressButtonExample(english: Boolean) {
    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var showPercent by remember { mutableStateOf(true) }
    LaunchedEffect(busy) {
        if (busy) {
            repeat(10) {
                delay(200)
                step++
            }
            busy = false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneProgressButton(if (english) "Export" else "导出", busy, Modifier.width(190.dp),
            busyLabel = if (english) "Exporting" else "导出中", progress = if (showPercent) step / 10f else null) {
            step = 0
            busy = true
        }
        PaneSwitch(showPercent, if (english) "Show percentage" else "显示百分比") { showPercent = it }
        if (!busy && step == 10) PaneBadge(if (english) "Demo complete" else "模拟导出完成")
    }
}

@Composable
fun PaneShareExample(english: Boolean) {
    val roles = if (english) listOf("Viewer", "Editor") else listOf("可查看", "可编辑")
    var members by remember(english) { mutableStateOf(listOf(
        PaneShareMember("owner@example.com", if (english) "Owner" else "所有者", locked = true),
        PaneShareMember("lin@example.com", roles[0])
    )) }
    var fail by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(if (english) "Local preview only. No emails are sent." else "仅更新本地预览，不发送邮件。")
        PaneSwitch(fail, if (english) "Simulate failure" else "模拟邀请失败") { fail = it }
        PaneShare("https://example.com/notes/coast", members, english = english, roles = roles,
            onRoleChange = { member, role ->
                members = members.map { if (it == member) it.copy(role = role) else it }
            },
            onRemove = { member -> members = members - member }
        ) { addresses, role ->
            delay(500)
            if (fail) {
                if (english) "Demo failure. Turn off the switch and retry." else "模拟失败，请关闭上方开关后重试。"
            } else {
                members = members + addresses.map { PaneShareMember(it, role) }
                null
            }
        }
    }
}
