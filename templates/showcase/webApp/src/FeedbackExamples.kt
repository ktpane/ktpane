package dev.ktpane.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*
import kotlinx.coroutines.delay

@Composable
fun PaneProgressExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var percent by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    LaunchedEffect(running) {
        while (running && percent < 100) {
            delay(100)
            if (running) percent += 2
        }
        running = false
    }
    val action = when {
        running -> t("暂停", "Pause")
        percent == 0 -> t("开始导出", "Start export")
        percent == 100 -> t("重新导出", "Export again")
        else -> t("继续", "Resume")
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PaneText("Luna.pdf", Modifier.weight(1f))
            PaneBadge(if (percent == 100) t("已完成 · 100%", "Complete · 100%") else "$percent%")
        }
        PaneProgress(percent / 100f)
        PaneButton(action) {
            if (percent == 100) percent = 0
            running = !running
        }
    }
}

@Composable
fun PaneBadgeExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var unread by remember { mutableIntStateOf(3) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            PaneText(t("收件箱", "Inbox"))
            PaneBadge(if (unread == 0) t("已读完", "All read")
                else t("$unread 封未读", "$unread unread"))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneButton(t("接收一封", "Receive mail")) { unread++ }
            PaneButton(t("全部已读", "Mark all read"), enabled = unread > 0,
                style = PaneButtonStyle.Secondary) { unread = 0 }
        }
    }
}

@Composable
fun PaneTooltipExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var pinned by remember { mutableStateOf(false) }
    val hint = if (pinned) t("恢复按时间排序", "Restore date order")
        else t("让这条笔记始终排在最上方", "Keep this note at the top")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PaneTooltip(hint) {
            PaneButton(if (pinned) t("取消置顶", "Unpin") else t("置顶", "Pin")) {
                pinned = !pinned
            }
        }
        PaneText(t("阅读清单", "Reading list"))
        if (pinned) PaneBadge(t("已置顶", "Pinned"))
    }
}

@Composable
fun PaneDialogExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var open by remember { mutableStateOf(false) }
    var deleted by remember { mutableStateOf(false) }
    val trigger = remember { FocusRequester() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (deleted) {
            PaneText(t("草稿已移到回收站", "Draft moved to trash"))
            PaneButton(t("恢复草稿", "Restore draft"), Modifier.focusRequester(trigger)) { deleted = false }
        } else {
            PaneText(t("草稿 · 周末旅行计划", "Draft · Weekend plans"))
            PaneButton(t("删除草稿", "Delete draft"), Modifier.focusRequester(trigger), style = PaneButtonStyle.Danger) {
                open = true
            }
        }
    }
    PaneDialog(
        open = open,
        returnFocus = trigger,
        title = t("删除草稿？", "Delete draft?"),
        onDismissRequest = { open = false },
        actions = {
            PaneButton(t("取消", "Cancel"), style = PaneButtonStyle.Secondary) {
                open = false
            }
            PaneButton(t("删除", "Delete"), style = PaneButtonStyle.Danger) {
                deleted = true
                open = false
            }
        }
    ) {
        PaneText(t("将「周末旅行计划」移到回收站。", "Move “Weekend plans” to the trash."))
    }
}

@Composable
fun PaneToastHostExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val toast = rememberPaneToastState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PaneButton(t("保存草稿", "Save draft"), style = PaneButtonStyle.Secondary) {
                toast.show(t("草稿已保存", "Draft saved"))
            }
            PaneButton(t("发布", "Publish")) {
                toast.show(t("文章已发布", "Post published"))
            }
        }
        Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
            PaneToastHost(toast)
        }
    }
}

@Composable
fun PaneThemeExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    var mode by remember { mutableIntStateOf(0) }
    var notifications by remember { mutableStateOf(true) }
    val modes = if (english) listOf("System", "Light", "Dark")
        else listOf("跟随系统", "浅色", "深色")
    val dark = if (mode == 0) isSystemInDarkTheme() else mode == 2
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneRadioGroup(modes, mode) { mode = it }
        PaneTheme(dark = dark) {
            PaneCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PaneSwitch(notifications, t("消息通知", "Notifications"),
                        Modifier.weight(1f)) { notifications = it }
                    PaneBadge(if (dark) t("深色", "Dark") else t("浅色", "Light"))
                }
            }
        }
    }
}
