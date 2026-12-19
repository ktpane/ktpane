package dev.ktpane.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

@Composable
fun PaneDrawerExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val colors = LocalPaneColors.current
    val folders = listOf(t("收件箱", "Inbox"), t("收藏", "Starred"), t("草稿", "Drafts"))
    val icons = listOf(PaneIcons.Inbox, PaneIcons.Star, PaneIcons.Edit)
    val letters = listOf(
        Triple(t("夏禾", "Mia"), t("周末的徒步路线", "Weekend hikes"), "10:42"),
        Triple(t("许波", "Leo"), t("灯塔旁的民宿", "The lighthouse inn"), "09:15"),
        Triple(t("林雨", "Lin"), t("待确认的行程", "Trip plans"), "08:30")
    )
    val mailboxes = listOf(listOf(0, 1), listOf(1), listOf(2))
    var current by remember { mutableIntStateOf(0) }
    var browsing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val foldersButton = remember { FocusRequester() }
    val filterButton = remember { FocusRequester() }
    val labels = listOf(t("显示头像", "Show avatars"), t("显示时间", "Show time"), t("紧凑列表", "Compact rows"))
    val defaults = listOf(true, true, false)
    var display by remember { mutableStateOf(defaults) }
    var draft by remember { mutableStateOf(defaults) }
    val close = t("关闭", "Close")
    val directory = t("目录", "Folders")
    val options = t("显示选项", "Display options")

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        PaneCard(Modifier.widthIn(max = 420.dp).fillMaxWidth(), padding = 0.dp) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneIconButton(PaneIcons.PanelLeft, directory, Modifier.focusRequester(foldersButton)) {
                    browsing = true
                }
                PaneText(folders[current], weight = FontWeight.SemiBold, maxLines = 1)
                PaneBadge(mailboxes[current].size.toString())
                Spacer(Modifier.weight(1f))
                PaneIconButton(PaneIcons.Filter, options, Modifier.focusRequester(filterButton)) {
                    draft = display
                    editing = true
                }
            }
            mailboxes[current].forEach { i ->
                val (author, subject, time) = letters[i]
                PaneSeparator()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (display[2]) 5.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (display[0]) PaneAvatar(author, Modifier.clearAndSetSemantics {}, size = 32.dp)
                    Column(Modifier.weight(1f)) {
                        PaneText(author, weight = FontWeight.SemiBold, maxLines = 1)
                        PaneText(subject, color = colors.muted, size = 13.sp, maxLines = 1)
                    }
                    if (display[1]) PaneText(time, color = colors.muted, size = 12.sp)
                }
            }
        }
    }

    PaneDrawer(directory, browsing, { browsing = false }, returnFocus = foldersButton,
        description = t("旅行编辑部", "Travel desk"), icon = PaneIcons.PanelLeft,
        closeLabel = close, scrollBody = true, footer = {
            PaneAvatar(t("林雨", "Lin"), size = 32.dp)
            PaneText(t("林雨", "Lin"), Modifier.weight(1f), weight = FontWeight.Medium)
            PaneText(t("个人邮箱", "Personal"), size = 12.sp, color = colors.muted)
        }) {
        folders.forEachIndexed { i, folder ->
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            val focused by source.collectIsFocusedAsState()
            val active = current == i
            val shape = RoundedCornerShape(8.dp)
            val tint = if (active) colors.accent else colors.muted
            val target = if (active) colors.tint else if (hovered) colors.canvas else colors.surface
            val fill = if (paneReduceMotion()) target else animateColorAsState(target, tween(PaneMotion.Hover)).value
            Row(Modifier.fillMaxWidth().background(fill, shape)
                .then(if (focused) Modifier.border(2.dp, colors.accent, shape) else Modifier)
                .pointerHoverIcon(PointerIcon.Hand).semantics { selected = active }
                .clickable(source, null, role = Role.Button) {
                    current = i
                    browsing = false
                }.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PaneIcon(icons[i], tint = tint, size = 18.dp)
                PaneText(folder, Modifier.weight(1f), color = if (active) tint else colors.ink,
                    weight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                PaneText(mailboxes[i].size.toString(), Modifier.clearAndSetSemantics {}, size = 12.sp, color = tint)
            }
        }
    }
    PaneDrawer(options, editing, { editing = false }, end = true, returnFocus = filterButton,
        description = t("邮件列表", "Message list"), icon = PaneIcons.Filter, closeLabel = close,
        scrollBody = true, footer = {
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Quiet) { draft = defaults }
            PaneButton(t("应用", "Apply")) {
                display = draft
                editing = false
            }
        }) {
        labels.forEachIndexed { i, label ->
            PaneSwitch(draft[i], label) { value -> draft = draft.mapIndexed { j, old -> if (i == j) value else old } }
        }
    }
}

@Composable
fun PaneMasterDetailExample(english: Boolean = false) {
    fun t(zh: String, en: String) = if (english) en else zh
    val notes = remember(english) {
        val examples = listOf(
            t("海岸散步\n\n早上沿着木栈道出发，退潮前到达北岸。\n\n带上水壶和防风外套。",
                "Coastal walk\n\nTake the boardwalk to North Beach before low tide.\n\nPack water and a windbreaker."),
            t("山间小径\n\n从溪谷上山，在观景台午餐。", "Ridge trail\n\nStart in the valley. Stop for lunch at the lookout."),
            t("营地清单\n\n帐篷、头灯、睡袋和备用电池。", "Camping list\n\nTent, headlamp, sleeping bag and spare batteries."),
        )
        List(36) { i -> TextFieldState(t("今天的笔记 ", "Note ") + (i + 1) + " · " + examples[i % examples.size]) }
    }
    val scroll = rememberLazyListState()
    var selected by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    val returnTo = remember { FocusRequester() }
    val editor = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxWidth().height(306.dp)) {
        val narrow = maxWidth < 640.dp
        PaneMasterDetail(editing, list = {
            PaneList(notes.indices.toList(), key = { it }, state = scroll) { index ->
                val target = if (index == selected) Modifier.focusRequester(returnTo) else Modifier
                PaneListItem(t("笔记 ", "Note ") + (index + 1), index == selected, target,
                    description = notes[index].text.toString().substringBefore('\n')) {
                    selected = index
                    editing = true
                }
            }
        }, detail = {
            val colors = LocalPaneColors.current
            Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (narrow) PaneButton(t("返回列表", "Back"), style = PaneButtonStyle.Secondary) { editing = false }
                    PaneBadge(t("文稿 ", "Draft ") + (selected + 1))
                    Spacer(Modifier.weight(1f))
                    PaneText(notes[selected].text.length.toString() + t(" 字", " chars"),
                        color = colors.muted, size = LocalPaneMetrics.current.caption, maxLines = 1)
                }
                PaneTextArea(notes[selected], Modifier.fillMaxWidth().weight(1f).background(colors.canvas)
                    .padding(12.dp).focusRequester(editor))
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
fun PaneMultiSplitExample(english: Boolean = false) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    fun t(zh: String, en: String) = if (english) en else zh
    var preferredAxis by remember { mutableStateOf<Boolean?>(null) }
    val vertical = preferredAxis ?: (maxWidth < 480.dp)
    var first by remember { mutableFloatStateOf(.25f) }
    var last by remember { mutableFloatStateOf(.25f) }
    var hidden by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(.25f to .25f) }
    val names = listOf(t("海岸", "Coast"), t("山径", "Trail"), t("露营", "Camp"))
    val drafts = remember(english) {
        listOf(
            TextFieldState(t("日出\n六点在灯塔集合。\n\n潮汐\n退潮后去北岸。", "Dawn\nMeet at the lighthouse.\n\nTide\nWalk north at low tide.")),
            TextFieldState(t("路线\n从溪谷上山。\n\n午餐\n在山顶休息。", "Route\nFollow the creek.\n\nLunch\nRest on the ridge.")),
            TextFieldState(t("装备\n帐篷和头灯。", "Gear\nTent and headlamp."))
        )
    }
    var selected by remember { mutableIntStateOf(0) }
    val current = drafts[selected]
    val colors = LocalPaneColors.current
    val caption = LocalPaneMetrics.current.caption
    @Composable
    fun rail(label: String, content: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize().background(colors.canvas).verticalScroll(rememberScrollState())
            .padding(5.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneText(label, Modifier.padding(4.dp), color = colors.muted, size = caption, maxLines = 1)
            content()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PaneSwitch(vertical, t("上下", "Vertical")) { preferredAxis = it }
            PaneSwitch(hidden, t("折叠末栏", "Fold end")) { hidden = it }
            PaneButton(t("记住比例", "Save sizes")) { saved = first to last }
            PaneButton(t("恢复", "Restore"), style = PaneButtonStyle.Secondary) {
                first = saved.first
                last = saved.second
                hidden = false
            }
            PaneButton(t("重置", "Reset"), style = PaneButtonStyle.Quiet) {
                first = .25f
                last = .25f
                hidden = false
                preferredAxis = null
            }
        }
        PaneMultiSplit(first, if (hidden) 0f else last, { a, b ->
            first = a
            if (!hidden) last = b
        }, Modifier.fillMaxWidth().height(if (vertical) 396.dp else 320.dp), vertical,
            minSize = if (vertical) 88.dp else 66.dp,
            start = {
                rail(t("目录", "Files")) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        names.forEachIndexed { index, name ->
                            PaneButton(name, if (vertical) Modifier else Modifier.fillMaxWidth(),
                                style = if (index == selected) PaneButtonStyle.Primary else PaneButtonStyle.Quiet,
                                enabled = current.composition == null) { selected = index }
                        }
                    }
                }
            }, center = {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PaneText(names[selected] + ".md", color = colors.muted, size = caption, maxLines = 1)
                    key(selected) {
                        PaneAutoTextArea(current, Modifier.fillMaxWidth().weight(1f),
                            minLines = 1, maxLines = 14, placeholder = t("编辑", "Edit"))
                    }
                }
            }, end = {
                rail(t("大纲", "Outline")) {
                    val headings = current.text.toString().split("\n\n").map { it.lineSequence().first().trim() }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        headings.filter { it.isNotBlank() }.forEach {
                            PaneText(it, Modifier.padding(4.dp), maxLines = 1)
                        }
                        PaneText("${current.text.length}" + t(" 字", " chars"), Modifier.padding(4.dp),
                            color = colors.muted, size = caption)
                    }
                }
            })
        PaneText(t("本次预览记住的比例", "Saved in this preview") +
            "  " + (saved.first * 100).toInt() + "%  /  " + (saved.second * 100).toInt() + "%")
    }
}
