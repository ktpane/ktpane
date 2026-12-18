package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.ktpane.ui.*

private class Studio {
    var english by mutableStateOf(false)
    var tab by mutableIntStateOf(0)
    val title = TextFieldState("Luna / 月光")
    var palette by mutableIntStateOf(0)
    var density by mutableIntStateOf(1)
    var pinned by mutableStateOf(true)
    var preview by mutableStateOf(true)
    var grid by mutableStateOf(true)
    val search = TextFieldState()
    var selected by mutableStateOf("PaneButton")
    var split by mutableFloatStateOf(.48f)
    val editor = TextFieldState("Hello, KtPane\n\n试着输入中文，拖动中间的分隔条，观察换行和光标位置。")
    val toast = PaneToastState()

    fun t(zh: String, en: String) = if (english) en else zh

    fun reset() {
        title.edit {
            replace(0, length, "Luna / 月光")
            selection = TextRange(length)
        }
        palette = 0
        density = 1
        pinned = true
        preview = true
    }
}

@Composable
fun App() {
    val studio = remember { Studio() }
    val initialDark = isSystemInDarkTheme()
    var dark by remember { mutableStateOf(initialDark) }
    PaneTheme(dark) {
        val colors = LocalPaneColors.current
        Box(Modifier.fillMaxSize().background(colors.canvas)) {
            Column(Modifier.fillMaxSize()) {
                Header(studio, dark) { dark = it }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val margin = if (maxWidth < 700.dp) 14.dp else 28.dp
                    Column(Modifier.align(Alignment.TopCenter).widthIn(max = 1230.dp)
                        .fillMaxSize().padding(margin), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        when (studio.tab) {
                            0 -> Controls(studio)
                            1 -> Library(studio)
                            2 -> Workspace(studio)
                        }
                    }
                }
            }
            PaneToastHost(studio.toast, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }
}

@Composable
private fun Header(s: Studio, dark: Boolean, onDark: (Boolean) -> Unit) {
    val colors = LocalPaneColors.current
    val labels = listOf(s.t("交互控件", "Controls"), s.t("组件目录", "Library"), s.t("分栏", "Workspace"))
    AdaptivePane(Modifier.fillMaxWidth().background(colors.surface), mediumAt = 810.dp) { size ->
        val compact = size == PaneSize.Compact
        Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 12.dp else 26.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(32.dp).background(colors.accent, RoundedCornerShape(9.dp))) {
                    drawRoundRect(colors.onAccent, Offset(7.dp.toPx(), 8.dp.toPx()),
                        Size(6.dp.toPx(), 16.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                    drawRoundRect(colors.onAccent.copy(alpha = .7f), Offset(16.dp.toPx(), 8.dp.toPx()),
                        Size(9.dp.toPx(), 10.dp.toPx()), CornerRadius(1.5.dp.toPx()))
                }
                PaneText("KtPane UI", Modifier.padding(start = 10.dp), size = 18.sp, weight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                if (!compact) PaneTabs(labels, s.tab) { s.tab = it }
                Spacer(Modifier.weight(1f))
                PaneSwitch(dark, s.t("深色", "Dark"), onCheckedChange = onDark)
                Spacer(Modifier.width(8.dp))
                PaneButton(s.t("EN", "中文"), style = PaneButtonStyle.Secondary) { s.english = !s.english }
            }
            if (compact) {
                Spacer(Modifier.height(8.dp))
                PaneTabs(labels, s.tab) { s.tab = it }
            }
        }
    }
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
}

@Composable
private fun Heading(title: String, subtitle: String) {
    val colors = LocalPaneColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaneText(title, Modifier.semantics { heading() }, size = 26.sp, weight = FontWeight.Bold)
        PaneText(subtitle, color = colors.muted)
    }
}

@Composable
private fun Controls(s: Studio) {
    val colors = LocalPaneColors.current
    val palettes = listOf(s.t("松石", "Jade"), s.t("暮蓝", "Indigo"), s.t("红陶", "Clay"))
    val densities = listOf(s.t("紧凑", "Tight"), s.t("标准", "Regular"), s.t("舒展", "Airy"))
    var dialog by remember { mutableStateOf(false) }
    val valid = s.title.text.isNotBlank()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val single = maxWidth < 760.dp
        val cellWidth = if (single) maxWidth else (maxWidth - 20.dp) / 2
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Heading(s.t("工作区设置", "Workspace settings"),
                s.t("调整控件，在预览中查看你的选择。", "Change the controls to update the live preview."))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                PaneCard(Modifier.width(cellWidth), padding = 22.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PaneText(s.t("名称", "Name"), weight = FontWeight.Medium)
                        PaneTextField(s.title, Modifier.fillMaxWidth(),
                            placeholder = s.t("输入工作区名称", "Workspace name"))
                        if (!valid) PaneText(s.t("请填写名称。", "Enter a name."), color = colors.danger, size = 13.sp)
                        PaneText(s.t("配色", "Color palette"), weight = FontWeight.Medium)
                        PaneSelect(palettes, s.palette) { s.palette = it }
                        PaneText(s.t("内容间距", "Spacing"), weight = FontWeight.Medium)
                        PaneRadioGroup(densities, s.density) { s.density = it }
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            PaneCheckbox(s.pinned, s.t("置顶", "Pin")) { s.pinned = it }
                            PaneSwitch(s.preview, s.t("实时预览", "Preview")) { s.preview = it }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            PaneTooltip(s.t("恢复初始设置", "Restore the initial settings")) {
                                PaneButton(s.t("重置", "Reset"), style = PaneButtonStyle.Secondary) { s.reset() }
                            }
                            PaneButton(s.t("查看配置", "Review"), enabled = valid) { dialog = true }
                        }
                    }
                }
                Column(Modifier.width(cellWidth), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (s.preview) {
                        Preview(s, palettes[s.palette], densities[s.density])
                    } else {
                        PaneCard(Modifier.fillMaxWidth()) {
                            PaneText(s.t("预览已暂停", "Preview paused"), weight = FontWeight.Bold)
                            Spacer(Modifier.height(14.dp))
                            PaneButton(s.t("继续预览", "Resume")) { s.preview = true }
                        }
                    }
                    PaneCard(Modifier.fillMaxWidth()) {
                        val score = listOf(valid, s.pinned, s.preview).count { it }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PaneText(s.t("已启用的设置", "Active settings"), Modifier.weight(1f),
                                weight = FontWeight.Medium)
                            PaneBadge("$score / 3")
                        }
                        Spacer(Modifier.height(14.dp))
                        PaneProgress(score / 3f)
                        Spacer(Modifier.height(12.dp))
                        PaneText(s.t("名称、置顶、实时预览", "Name, pinned, live preview"),
                            color = colors.muted, size = 13.sp)
                    }
                }
            }
        }
    }
    if (dialog) {
        PaneDialog(s.t("当前配置", "Current configuration"), onDismissRequest = { dialog = false },
            actions = {
                PaneButton(s.t("返回", "Back"), style = PaneButtonStyle.Quiet) { dialog = false }
                PaneButton(s.t("确认", "Confirm")) {
                    dialog = false
                    s.toast.show(s.t("已确认当前工作区配置", "Workspace settings confirmed"))
                }
            }) {
            PaneText(s.title.text.toString(), weight = FontWeight.Bold, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            PaneText(palettes[s.palette] + "  /  " + densities[s.density])
            PaneText(if (s.pinned) s.t("已置顶", "Pinned") else s.t("未置顶", "Unpinned"))
            PaneText(if (s.preview) s.t("预览开启", "Preview on") else s.t("预览关闭", "Preview off"))
        }
    }
}

@Composable
private fun Preview(s: Studio, palette: String, density: String) {
    val colors = LocalPaneColors.current
    val base = listOf(Color(0xff005a53), Color(0xff333a83), Color(0xff85392d))[s.palette]
    val light = listOf(Color(0xffbaf6bb), Color(0xffe6c8fa), Color(0xffffc27f))[s.palette]
    val spacing = (12 + 4 * s.density).dp
    PaneCard(Modifier.fillMaxWidth(), padding = 0.dp) {
        Canvas(Modifier.fillMaxWidth().height(146.dp).background(base)
            .clip(RoundedCornerShape(0.dp))) {
            val radius = minOf(size.height * .83f, size.width * .234f)
            repeat(8) { i ->
                val t = i / 7f
                drawCircle(lerp(base, light, .19f + .81f * t), radius * (1f - t * .33f),
                    Offset(size.width * (.12f + t * .56f), size.height * (1.1f - t * .55f)))
            }
            drawCircle(base, radius * .37f, Offset(size.width * .68f, size.height * .55f))
            drawCircle(light, radius * .17f, Offset(size.width * .88f, size.height * .25f))
        }
        Column(Modifier.fillMaxWidth().padding(spacing + 4.dp), verticalArrangement = Arrangement.spacedBy(spacing)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PaneText(s.title.text.toString().ifBlank { s.t("未命名", "Untitled") },
                    Modifier.weight(1f), size = 22.sp, weight = FontWeight.Bold, maxLines = 1)
                if (s.pinned) PaneBadge(s.t("置顶", "Pinned"))
            }
            PaneText("$palette   /   $density", color = colors.muted)
        }
    }
}

private data class Control(val name: String, val zh: String, val en: String)

private val controls = listOf(
    Control("PaneButton", "主操作、次操作和危险操作", "Primary, secondary and destructive actions"),
    Control("PaneText", "沿用主题字体的文字", "Text with inherited typography"),
    Control("PaneTextField", "支持输入法的单行输入框", "Single-line input with IME support"),
    Control("PaneTextArea", "多行文本、选区与光标位置", "Editable text with caret and selection"),
    Control("PaneCard", "带边框和内边距的容器", "Surface with a border and padding"),
    Control("PaneCheckbox", "独立的复选项", "Independent on/off selection"),
    Control("PaneSwitch", "切换一个设置", "Toggle a setting"),
    Control("PaneRadioGroup", "在并排的选项中单选", "Choose one visible option"),
    Control("PaneTabs", "切换内容，支持左右键", "Switch views with arrow keys"),
    Control("PaneSelect", "下拉选择，支持键盘", "Keyboard-accessible dropdown"),
    Control("PaneList", "使用稳定键的惰性列表", "Lazy rows with stable keys"),
    Control("PaneListItem", "选中状态和第二行说明", "Selection and secondary text"),
    Control("PaneGrid", "按可用宽度计算网格列数", "Grid that adapts to available width"),
    Control("PaneProgress", "显示有确定进度的操作", "Show determinate progress"),
    Control("PaneBadge", "短状态或计数", "Short status or count"),
    Control("PaneTooltip", "悬停或聚焦时补充说明", "Explain a control on hover or focus"),
    Control("PaneDialog", "带操作区的模态窗口", "Modal surface with actions"),
    Control("PaneToastHost", "短暂展示操作反馈", "Transient feedback"),
    Control("PaneTheme", "浅色与深色主题", "Light and dark palettes"),
    Control("SplitPane", "可拖动分隔条的双栏布局", "Two resizable panes"),
    Control("AdaptivePane", "按容器宽度调整内容", "Local width breakpoints"),
    Control("PaneScaffold", "可拖动的响应式三栏布局", "Three resizable, adaptive columns")
)

@Composable
private fun Library(s: Studio) {
    val colors = LocalPaneColors.current
    val query = s.search.text.toString().trim()
    val matches = remember(query) {
        controls.filter {
            it.name.contains(query, true) || it.zh.contains(query) || it.en.contains(query, true)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PaneTextField(s.search, Modifier.weight(1f),
            placeholder = s.t("搜索组件或用途", "Find components or uses"))
        Spacer(Modifier.width(10.dp))
        PaneTabs(listOf(s.t("网格", "Grid"), s.t("列表", "List")), if (s.grid) 0 else 1) {
            s.grid = it == 0
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PaneText(s.t("已选择    ", "Selected    ") + s.selected,
            Modifier.weight(1f), weight = FontWeight.Bold, maxLines = 1)
        PaneBadge("${matches.size} / ${controls.size}")
    }
    val remaining = Modifier.fillMaxSize()
    if (matches.isEmpty()) {
        Box(remaining, contentAlignment = Alignment.Center) {
            PaneText(s.t("没有匹配的组件", "No matching components"), color = colors.muted)
        }
    } else if (s.grid) {
        PaneGrid(matches, key = { it.name }, remaining, minCellWidth = 222.dp) { item ->
            PaneCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                PaneListItem(item.name, s.selected == item.name, description = s.t(item.zh, item.en)) {
                    s.selected = item.name
                }
            }
        }
    } else {
        PaneList(matches, key = { it.name }, remaining) { item ->
            PaneListItem(item.name, s.selected == item.name, description = s.t(item.zh, item.en)) {
                s.selected = item.name
            }
        }
    }
}

@Composable
private fun Workspace(s: Studio) {
    val colors = LocalPaneColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PaneText(s.t("可调整分栏", "Split view"), Modifier.weight(1f), size = 18.sp, weight = FontWeight.Bold)
        PaneButton(s.t("等宽分栏", "Equal panes"), style = PaneButtonStyle.Secondary) { s.split = .5f }
    }
    SplitPane(s.split, { s.split = it }, Modifier.fillMaxSize(), minPaneWidth = 150.dp,
        dividerColor = colors.muted, onDragFinished = { restorePaneCaret() },
        start = {
            PaneCard(Modifier.fillMaxSize(), 12.dp) {
                PaneText(s.t("编辑", "Editor"), weight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                PaneTextArea(s.editor, Modifier.fillMaxSize(),
                    textStyle = LocalTextStyle.current.copy(fontSize = 16.sp, lineHeight = 26.sp))
            }
        },
        end = {
            PaneCard(Modifier.fillMaxSize(), 12.dp) {
                AdaptivePane(Modifier.fillMaxWidth(), mediumAt = 250.dp, expandedAt = 400.dp) { size ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PaneText(s.t("预览", "Preview"), Modifier.weight(1f), weight = FontWeight.Bold)
                        if (size != PaneSize.Compact) PaneBadge("${s.editor.text.length}")
                    }
                }
                Spacer(Modifier.height(12.dp))
                PaneText(s.editor.text.toString(), Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), size = 16.sp)
            }
        }
    )
}
