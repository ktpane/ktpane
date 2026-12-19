package dev.ktpane.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.ktpane.ui.*

@Composable
fun PaneAttachmentExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var attached by remember { mutableStateOf(true) }
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (attached) {
            PaneAttachment(t("行程清单.txt", "Itinerary.txt"),
                detail = t("纯文本 · 2 行", "Text · 2 lines"), removeLabel = t("移除", "Remove"),
                onRemove = { attached = false; open = false }) { open = !open }
            if (open) PaneCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                PaneText(t("09:00 美术馆\n14:30 旧书店", "09:00 Art museum\n14:30 Bookshop"))
            }
        } else PaneButton(t("恢复附件", "Restore attachment")) { attached = true }
    }
}

@Composable
fun PaneBubbleExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var outgoing by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    val text = t("周六出发，记得带上水壶。\n集合地点在车站南门。\n如果下雨就改去美术馆。",
        "Bring water for Saturday.\nMeet at the station south gate.\nIf it rains, visit the art museum.")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneBubble(text, Modifier.animateContentSize(tween(if (paneReduceMotion()) 0 else 165)),
            outgoing = outgoing, maxLines = if (expanded) Int.MAX_VALUE else 1)
        PaneButton(if (expanded) t("收起", "Less") else t("阅读全文", "Read more"),
            style = PaneButtonStyle.Secondary) { expanded = !expanded }
        PaneSwitch(outgoing, t("显示为我的消息", "Show as my message")) { outgoing = it }
    }
}

@Composable
fun PaneMessageExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var pinned by remember { mutableStateOf(false) }
    var replied by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PaneMessage(t("小林", "Lin"), t("周六九点在南门见？", "South gate, 9 on Saturday?"),
            metadata = if (pinned) t("已置顶", "Pinned") else "08:15") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton(if (pinned) t("取消置顶", "Unpin") else t("置顶", "Pin"),
                    style = PaneButtonStyle.Quiet) { pinned = !pinned }
                PaneButton(if (replied) t("撤回", "Undo") else t("回复收到", "Acknowledge"),
                    style = PaneButtonStyle.Quiet) { replied = !replied }
            }
        }
        if (replied) PaneMessage(t("我", "Me"), t("收到，南门见。", "See you there."), outgoing = true)
    }
}

@Composable
fun PaneMessageScrollerExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var count by remember { mutableIntStateOf(14) }
    var follow by remember { mutableStateOf(true) }
    val rows = remember(count) { (1..count).toList() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneMessageScroller(rows, key = { it }, modifier = Modifier.height(244.dp), followLatest = follow,
            latestLabel = t("跳到最新", "Latest"), emptyText = t("暂无消息", "No messages")) { id ->
            PaneBubble(t("旅行备忘 ", "Travel note ") + id, outgoing = id % 2 == 0)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaneButton(t("添加一条", "Add note")) { count++ }
            PaneSwitch(follow, t("跟随新增", "Follow new")) { follow = it }
        }
    }
}

@Composable
fun PanePromptExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val draft = remember { TextFieldState() }
    var last by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PanePrompt(draft, placeholder = t("写一条本地便笺", "Write a local note"),
            submitLabel = t("记下", "Keep"), maxLength = 80) { text ->
            last = text
            draft.edit { replace(0, length, "") }
        }
        if (last.isNotEmpty()) PaneMessage(t("刚刚记录", "Latest note"), last, outgoing = true)
    }
}

@Composable
fun PaneQuestionnaireExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val options = listOf(t("美术馆", "Museum"), t("旧书店", "Bookshop"), t("河畔步道", "Riverside"))
    var chosen by remember { mutableStateOf(emptySet<Int>()) }
    var confirmed by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PaneQuestionnaire(t("选择两处周末目的地", "Choose two places"), options, chosen,
            onSelectionChange = { chosen = it; confirmed = "" }, minAnswers = 2, maxAnswers = 2,
            submitLabel = t("确认行程", "Confirm")) { answer ->
            confirmed = answer.sorted().joinToString(" · ") { options[it] }
        }
        if (confirmed.isNotEmpty()) PaneText(confirmed)
    }
}

@Composable
fun PaneTraceExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val steps = listOf(
        PaneTraceStep(t("整理清单", "Inventory"), t("收录 12 份文稿。", "12 drafts included."), t("完成", "Done")),
        PaneTraceStep(t("检查标题", "Titles"), t("游记和手册同名，需重命名。", "Two titles are identical."),
            t("有冲突", "Conflict"), failed = true),
        PaneTraceStep(t("导出", "Export"), t("解决重名后再导出。", "Rename the duplicates first."),
            t("暂停", "Paused"))
    )
    var expanded by remember { mutableStateOf(setOf(1)) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneTrace(steps, expanded) { expanded = it }
        PaneButton(if (expanded.isEmpty()) t("全部展开", "Expand all") else t("全部收起", "Collapse all"),
            style = PaneButtonStyle.Secondary) {
            expanded = if (expanded.isEmpty()) steps.indices.toSet() else emptySet()
        }
    }
}

@Composable
fun PaneCitationsExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    val sources = listOf(
        PaneCitation(t("行前备忘", "Before you go"), t("南门九点开放。", "South gate opens at nine."), t("第 1 页", "Page 1")),
        PaneCitation(t("参观路线", "Walking tour"), t("南门到展厅步行约五分钟。", "Walk five minutes to the hall."),
            t("第 3 页", "Page 3"))
    )
    var selected by remember { mutableStateOf<Int?>(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(t("从南门入场，九点零五分左右抵达展厅。", "Enter by the south gate to reach the hall around 9:05."))
        PaneCitations(sources, selected) { selected = it }
    }
}

@Composable
fun PaneRatingExample(english: Boolean) {
    fun t(zh: String, en: String) = if (english) en else zh
    var rating by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaneText(t("这份路线有帮助吗？", "Was this route helpful?"))
        PaneRating(rating, enabled = !locked, label = t("路线评分", "Route rating")) { rating = it }
        PaneText(if (rating == 0) t("尚未评分", "No rating yet") else "$rating / 5")
        PaneButton(if (locked) t("重新评分", "Rate again") else t("确认评分", "Confirm"),
            enabled = rating > 0) { locked = !locked }
    }
}
