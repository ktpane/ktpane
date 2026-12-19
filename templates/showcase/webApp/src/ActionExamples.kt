package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun PanePopoverExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var summary by remember { mutableStateOf(true) }
    var tags by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PanePopover(t("显示选项", "Display options")) { close ->
            var showSummary by remember { mutableStateOf(summary) }
            var showTags by remember { mutableStateOf(tags) }
            PaneSwitch(showSummary, t("显示摘要", "Show summary")) { showSummary = it }
            PaneSwitch(showTags, t("显示标签", "Show tags")) { showTags = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton(t("取消", "Cancel"), style = PaneButtonStyle.Quiet) { close() }
                PaneButton(t("应用", "Apply")) {
                    summary = showSummary
                    tags = showTags
                    close()
                }
            }
        }
        PaneCard(Modifier.fillMaxWidth(), padding = 14.dp) {
            PaneText(t("城市漫步手册", "City walks"))
            if (summary) PaneText(t("三条沿河步道和沿途的小店。", "Three riverside walks and local shops."),
                Modifier.padding(top = 8.dp), color = LocalPaneColors.current.muted)
            if (tags) PaneBadge(t("旅行", "Travel"), Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun PaneMenuExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var pinned by remember { mutableStateOf(false) }
    var trashed by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (trashed) {
            PaneText(t("手册已移到回收站", "Guide moved to trash"))
            PaneButton(t("恢复手册", "Restore guide")) { trashed = false }
        } else {
            PaneText(t("城市漫步手册", "City walks"))
            if (pinned) PaneBadge(t("已置顶", "Pinned"))
            val actions = listOf(if (pinned) t("取消置顶", "Unpin") else t("置顶", "Pin"),
                t("重命名", "Rename"), t("移到回收站", "Move to trash"))
            PaneMenu(t("更多操作", "More actions"), actions, disabled = setOf(1),
                groups = mapOf(0 to t("整理", "Organize"), 2 to t("移除", "Remove")),
                shortcuts = mapOf(0 to "⌘ P", 1 to "F2"), danger = setOf(2)) { index ->
                when (index) {
                    0 -> pinned = !pinned
                    2 -> trashed = true
                }
            }
        }
    }
}

@Composable
fun PaneCommandExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(false) }
    var compact by remember { mutableStateOf(false) }
    var last by remember { mutableIntStateOf(-1) }
    val commands = listOf(t("切换深色主题", "Use dark theme"), t("切换浅色主题", "Use light theme"),
        t("紧凑间距", "Compact spacing"), t("宽松间距", "Relaxed spacing"))
    DisposableEffect(Unit) {
        val unregister = dev.ktpane.sdk.KtPane.shortcuts.register("k") { open = true }
        onDispose { unregister() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneCommand(t("查找命令", "Find command"), commands,
            placeholder = t("搜索命令", "Search commands"), emptyText = t("没有匹配的命令", "No matches"),
            open = open, onOpenChange = { open = it }) { index ->
            last = index
            if (index < 2) dark = index == 0 else compact = index == 2
        }
        PaneTheme(dark) {
            PaneCard(Modifier.fillMaxWidth(), padding = if (compact) 8.dp else 24.dp) {
                PaneText(if (last < 0) t("用命令调整这张卡片", "Run a command to change this card")
                    else t("已执行 · ", "Executed · ") + commands[last])
            }
        }
    }
}

@Composable
fun PaneFormFieldExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val name = remember { TextFieldState() }
    val email = remember { TextFieldState() }
    val focusName = remember { FocusRequester() }
    val focusEmail = remember { FocusRequester() }
    var submitted by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf("") }
    val validName = name.text.isNotBlank()
    val address = email.text.toString().trim()
    val validEmail = address.matches(Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))
    val composing = name.composition != null || email.composition != null
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneFormField(t("联系人", "Contact"), name, Modifier.focusRequester(focusName), required = true,
            placeholder = t("输入姓名", "Full name"),
            error = if (submitted && !composing && !validName) t("请填写姓名", "Enter a name") else null)
        PaneFormField(t("邮箱", "Email"), email, Modifier.focusRequester(focusEmail), required = true, placeholder = "name@example.com",
            helper = t("仅在示例内保存", "Stored in this example only"),
            error = if (submitted && !composing && !validEmail) t("请检查邮箱格式", "Check the address") else null)
        PaneButton(t("保存联系人", "Save contact"), enabled = !composing) {
            submitted = true
            when {
                !validName -> focusName.requestFocus()
                !validEmail -> focusEmail.requestFocus()
                else -> saved = "${name.text.toString().trim()} · $address"
            }
        }
        if (saved.isNotEmpty()) PaneText(t("上次保存 · ", "Last saved · ") + saved)
    }
}

@Composable
fun PaneDataTableExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val rows = remember(english) {
        listOf(
            Triple(t("海岸画册", "Coast"), t("林雨", "Lin"), 18),
            Triple(t("城市漫步", "City walks"), t("周晨", "Zhou"), 6),
            Triple(t("森林手册", "Forest"), t("林雨", "Lin"), 105),
            Triple(t("山间日出", "Sunrise"), t("李明", "Li"), 24),
            Triple(t("湖畔地图", "Lake map"), t("周晨", "Zhou"), 9),
            Triple(t("草原随笔", "Prairie"), t("李明", "Li"), 32)
        )
    }
    val columns = remember(english) {
        listOf(
            PaneColumn<Triple<String, String, Int>>(t("项目", "Project")) { it.first },
            PaneColumn<Triple<String, String, Int>>(t("负责人", "Owner")) { it.second },
            PaneColumn<Triple<String, String, Int>>(t("文件数", "Files"), compareBy { it.third }) {
                it.third.toString()
            }
        )
    }
    var selected by remember(english) { mutableStateOf(rows.first()) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(t("已选 · ", "Selected · ") + selected.first + " · " + selected.second)
        PaneDataTable(rows, columns, key = { it.first }, selectedKey = selected.first,
            searchPlaceholder = t("筛选表格", "Filter table"), emptyText = t("没有匹配的记录", "No results")) {
            selected = it
        }
    }
}
