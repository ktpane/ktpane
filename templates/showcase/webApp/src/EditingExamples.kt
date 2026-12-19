package dev.ktpane.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun PaneSelectionModeExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val titles = listOf(t("调研记录", "Research"), t("设计方案", "Design"),
        t("会议纪要", "Minutes"), t("测试记录", "Testing"), t("版本说明", "Release notes"))
    var selected by remember { mutableStateOf(setOf(0, 2)) }
    var notesOnly by remember { mutableStateOf(false) }
    val visible = if (notesOnly) listOf(0, 3) else titles.indices.toList()
    val hidden = selected.count { it !in visible }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneSwitch(notesOnly, t("只看记录", "Show logs only")) { notesOnly = it }
        PaneSelectionMode(visible, selected, label = { titles[it] }) { selected = it }
        PaneText(t("已选 ${selected.size} 项，隐藏 $hidden 项", "${selected.size} selected, $hidden hidden"))
        PaneButton(t("全部清除", "Clear all"), enabled = selected.isNotEmpty(),
            style = PaneButtonStyle.Secondary) { selected = emptySet() }
    }
}

@Composable
fun PaneTagInputExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val draft = remember { TextFieldState() }
    var tags by remember { mutableStateOf(listOf("Kotlin", "Wasm")) }
    var locked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneText(t("项目标签", "Project tags") + "  ${tags.size} / 6")
        PaneTagInput(tags, draft = draft, maxTags = 6, enabled = !locked,
            placeholder = t("标签，以逗号分隔", "Separate tags with commas"),
            addLabel = t("添加", "Add"), removeLabel = t("移除", "Remove"),
            duplicateLabel = t("已忽略重复标签", "Skipped duplicates"),
            limitLabel = t("标签数量超过上限", "Tag limit exceeded")) { tags = it }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(t("试填一组", "Try a batch"), enabled = !locked && draft.composition == null,
                style = PaneButtonStyle.Secondary) {
                draft.edit { replace(0, length, "Kotlin, Tauri，Compose") }
            }
            PaneSwitch(locked, t("锁定", "Lock")) { locked = it }
        }
    }
}

@Composable
fun PaneSortableExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val titles = listOf(t("导言", "Introduction"), t("准备工作", "Preparation"),
        t("实际操作", "Walkthrough"), t("常见问题", "FAQ"))
    val initial = titles.indices.toList()
    var order by remember { mutableStateOf(initial) }
    var previous by remember { mutableStateOf<List<Int>?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneSortable(order, label = { titles[it] },
            moveUpLabel = t("上移", "Move up"), moveDownLabel = t("下移", "Move down")) {
            previous = order
            order = it
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(t("撤销上次移动", "Undo last move"), enabled = previous != null) {
                previous?.let { order = it }
                previous = null
            }
            PaneButton(t("还原", "Reset"), style = PaneButtonStyle.Secondary, enabled = order != initial) {
                previous = null
                order = initial
            }
        }
    }
}
