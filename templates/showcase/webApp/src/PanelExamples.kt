package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneDrawerExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val items = if (english) listOf("Inbox", "Favorites", "Drafts") else listOf("收件箱", "收藏", "草稿")
    var current by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val opener = remember { FocusRequester() }
    val title = t("目录", "Folders")
    @Composable
    fun links(rail: Boolean) {
        Column(Modifier.fillMaxWidth()) {
            items.forEachIndexed { index, item ->
                PaneListItem(if (rail) item.take(1) else item, index == current) {
                    current = index
                    open = false
                }
            }
        }
    }
    AdaptivePane {
        val narrow = it == PaneSize.Compact
        val rail = it == PaneSize.Medium
        LaunchedEffect(narrow) { if (!narrow) open = false }
        Row(Modifier.fillMaxWidth().height(228.dp)) {
            if (!narrow) Box(Modifier.width(if (rail) 64.dp else 200.dp)) { links(rail) }
            Column(Modifier.weight(1f).background(LocalPaneColors.current.canvas).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (narrow) PaneButton(title, Modifier.focusRequester(opener)) { open = true }
                PaneText(items[current], size = 21.sp)
                PaneText(t("在窄屏打开目录，按 Esc 收起。", "Narrow the view, open folders, then press Esc."))
            }
        }
        if (narrow) PaneDrawer(title, open, { open = false }, returnFocus = opener,
            closeLabel = t("关闭", "Close")) { links(false) }
    }
}

@Composable
fun PaneMasterDetailExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val notes = remember { List(36) { TextFieldState(t("今天的笔记 ", "Note ") + (it + 1)) } }
    val scroll = rememberLazyListState()
    var selected by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    val returnTo = remember { FocusRequester() }
    val editor = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(288.dp)) {
        val narrow = maxWidth < 640.dp
        PaneMasterDetail(editing, list = {
            PaneList(notes.indices.toList(), key = { it }, state = scroll) { index ->
                val target = if (index == selected) Modifier.focusRequester(returnTo) else Modifier
                PaneListItem(t("笔记 ", "Note ") + (index + 1), index == selected, target,
                    description = notes[index].text.toString()) {
                    selected = index
                    editing = true
                }
            }
        }, detail = {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (narrow) PaneButton(t("返回列表", "Back"), style = PaneButtonStyle.Secondary) { editing = false }
                PaneBadge(t("文稿 ", "Draft ") + (selected + 1))
                PaneTextArea(notes[selected], Modifier.fillMaxSize().focusRequester(editor))
            }
        })
        var previous by remember { mutableStateOf(editing) }
        LaunchedEffect(editing, selected, narrow) {
            if (editing && narrow) editor.requestFocus()
            if (previous && narrow && !editing) {
                withFrameNanos { }
                returnTo.requestFocus()
            }
            previous = editing
        }
    }
}

@Composable
fun PaneMultiSplitExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var vertical by remember { mutableStateOf(false) }
    var first by remember { mutableFloatStateOf(.25f) }
    var last by remember { mutableFloatStateOf(.25f) }
    var hidden by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(.25f to .25f) }
    @Composable
    fun panel(label: String) {
        Box(Modifier.fillMaxSize().background(LocalPaneColors.current.tint),
            contentAlignment = Alignment.Center) { PaneText(label, maxLines = 1) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneSwitch(vertical, t("上下", "Vertical")) { vertical = it }
            PaneSwitch(hidden, t("折叠末栏", "Fold end")) { hidden = it }
            PaneButton(t("记住比例", "Save sizes")) { saved = first to last }
            PaneButton(t("恢复", "Restore"), style = PaneButtonStyle.Secondary) {
                first = saved.first
                last = saved.second
                hidden = false
            }
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Quiet) { first = .25f; last = .25f; hidden = false }
        }
        PaneMultiSplit(first, if (hidden) 0f else last, { a, b ->
            first = a
            if (!hidden) last = b
        }, Modifier.fillMaxWidth().height(288.dp), vertical, minSize = 54.dp,
            start = { panel(t("目录", "Files")) }, center = { panel(t("编辑", "Edit")) },
            end = { panel(t("大纲", "Outline")) })
        PaneText(t("本次预览记住的比例", "Saved in this preview") +
            "  " + (saved.first * 100).toInt() + "%  /  " + (saved.second * 100).toInt() + "%")
    }
}
