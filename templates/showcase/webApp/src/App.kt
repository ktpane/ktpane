package dev.ktpane.app

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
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
    var tab by mutableIntStateOf(1)
    val title = TextFieldState("Luna / 月光")
    var palette by mutableIntStateOf(0)
    var density by mutableIntStateOf(1)
    var pinned by mutableStateOf(true)
    var preview by mutableStateOf(true)
    var grid by mutableStateOf(true)
    val search = TextFieldState()
    var selected by mutableStateOf<String?>(null)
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

internal class Control(
    val name: String, val group: String,
    val zh: String, val en: String,
    val hintZh: String, val hintEn: String,
    val preview: @Composable (Boolean) -> Unit,
)

private val controls = listOf(
    Control("PaneButton", "Basic", "主操作、次操作和危险操作", "Primary, secondary and destructive actions",
        "点击四种按钮，再关闭「启用按钮」试试禁用状态。",
        "Try each style, then disable the buttons and try again.") { PaneButtonExample(it) },
    Control("PaneText", "Basic", "沿用主题字体的文字", "Text with inherited typography",
        "调整字号、字重和强调色，观察标题变化。",
        "Change the size, weight and color of the heading.") { PaneTextExample(it) },
    Control("PaneTextField", "Basic", "支持输入法的单行输入框", "Single-line input with IME support",
        "输入中文，试试超过 24 个字符，再锁定或清空输入框。",
        "Type more than 24 characters, then lock or clear the field.") { PaneTextFieldExample(it) },
    Control("PaneTextArea", "Basic", "多行文本、选区与光标位置", "Editable text with caret and selection",
        "换行、拖选文字或全选，观察光标位置和选区长度。",
        "Add a line or select text to inspect the caret and selection.") { PaneTextAreaExample(it) },
    Control("PaneCard", "Basic", "带边框和内边距的容器", "Surface with a border and padding",
        "展开路线，切换内边距，对比卡片的留白。",
        "Reveal the route and compare the three padding values.") { PaneCardExample(it) },
    Control("PaneCheckbox", "Choice", "独立的复选项", "Independent on/off selection",
        "勾选导出内容。正文为必选项，不能取消。",
        "Choose what to export. The required text stays checked.") { PaneCheckboxExample(it) },
    Control("PaneSwitch", "Choice", "切换一个设置", "Toggle a setting",
        "开启同步后，可以选择是否仅限 Wi-Fi。",
        "Enable sync to unlock the Wi-Fi setting.") { PaneSwitchExample(it) },
    Control("PaneRadioGroup", "Choice", "在并排的选项中单选", "Choose one visible option",
        "选择字号，或用左右方向键切换。",
        "Pick a size or switch with the left and right arrows.") { PaneRadioGroupExample(it) },
    Control("PaneTabs", "Choice", "切换内容，支持左右键", "Switch views with arrow keys",
        "切换阅读周期，比较不同周期的目标达成率。",
        "Switch periods to compare reading progress.") { PaneTabsExample(it) },
    Control("PaneSelect", "Choice", "下拉选择，支持键盘", "Keyboard-accessible dropdown",
        "选择 PNG 或 WebP，再切换背景。JPEG 只支持白底。",
        "Pick PNG or WebP to change the background. JPEG keeps it white.") { PaneSelectExample(it) },
    Control("PaneList", "Choice", "使用稳定键的惰性列表", "Lazy rows with stable keys",
        "滚动 100 页的列表，选中末页再回到首页。",
        "Scroll 100 pages, select the last one and jump back to the top.") { PaneListExample(it) },
    Control("PaneListItem", "Choice", "选中状态和第二行说明", "Selection and secondary text",
        "切换目标空间，比较单行和带说明的双行列表项。",
        "Switch destinations and compare one-line and two-line rows.") { PaneListItemExample(it) },
    Control("PaneGrid", "Layout", "按可用宽度计算网格列数", "Grid that adapts to available width",
        "多选几个分类，再改变网格密度或调整窗口大小。",
        "Select several categories and change the grid density or window width.") { PaneGridExample(it) },
    Control("PaneProgress", "Feedback", "显示有确定进度的操作", "Show determinate progress",
        "模拟文件导出，试试暂停、继续和完成后重新导出。",
        "Start a simulated export, pause it, resume and run it again.") { PaneProgressExample(it) },
    Control("PaneBadge", "Feedback", "短状态或计数", "Short status or count",
        "接收邮件或全部标为已读，观察计数和按钮状态。",
        "Add mail or mark it all read to see the count and button state change.") { PaneBadgeExample(it) },
    Control("PaneTooltip", "Feedback", "悬停或聚焦时补充说明", "Explain a control on hover or focus",
        "鼠标悬停或用 Tab 聚焦按钮。置顶后再查看提示。",
        "Hover or focus the button with Tab, then pin the note and check the hint again.") { PaneTooltipExample(it) },
    Control("PaneDialog", "Feedback", "带操作区的模态窗口", "Modal surface with actions",
        "试试 Esc、取消、确认删除和恢复。只影响示例中的草稿。",
        "Try Escape, cancel, delete and restore. Only the sample draft changes.") { PaneDialogExample(it) },
    Control("PaneToastHost", "Feedback", "短暂展示操作反馈", "Transient feedback",
        "连续点保存和发布，观察提示替换。点击提示可提前关闭。",
        "Save then publish to replace the message. Click the message to dismiss it.") { PaneToastHostExample(it) },
    Control("PaneTheme", "Feedback", "浅色与深色主题", "Light and dark palettes",
        "切换卡片的局部主题，留意通知开关和页面其余部分。",
        "Change the theme just for this card and try its notification switch.") { PaneThemeExample(it) },
    Control("SplitPane", "Layout", "可拖动分隔条的双栏布局", "Two resizable panes",
        "拖动分隔条或聚焦后按左右方向键，比较两栏宽度。",
        "Drag the divider or focus it and press the left and right arrows.") { SplitPaneExample(it) },
    Control("AdaptivePane", "Layout", "按容器宽度调整内容", "Local width breakpoints",
        "切换模拟宽度，或选「全宽」后缩放窗口，观察指标重新排列。",
        "Try a preset or choose Auto and resize the window to reflow the metrics.") { AdaptivePaneExample(it) },
    Control("PaneScaffold", "Layout", "可拖动的响应式三栏布局", "Three resizable, adaptive columns",
        "编辑标题、拖动两侧分隔条，再切换宽度，检查内容和栏宽。",
        "Edit the title, drag the dividers, then switch widths to check what persists.") { PaneScaffoldExample(it) },
    Control("PaneDrawer", "Panel", "侧边抽屉", "Navigation drawer",
        "点左侧目录图标切换邮箱，点右侧筛选图标设置列表。Esc 关闭并返回原按钮。",
        "Open folders on the left or display options on the right. Escape returns to the trigger.") { PaneDrawerExample(it) },
    Control("PaneMasterDetail", "Panel", "列表与详情", "Master and detail",
        "选中笔记并修改内容，调整宽度后返回原来的位置。",
        "Edit a note and resize the panel.") { PaneMasterDetailExample(it) },
    Control("PaneMultiSplit", "Panel", "多面板分栏", "Three resizable panels",
        "拖动两条分隔线，保存比例后切换方向或收起末栏。",
        "Drag both handles, save sizes and rotate the layout.") { PaneMultiSplitExample(it) },
    Control("PanePopover", "Action", "在按钮旁打开浮层", "A panel anchored to its trigger",
        "修改显示选项后点应用。按 Esc 或点击外部放弃本次修改。",
        "Edit the display options and apply them. Escape or click outside to discard changes.") { PanePopoverExample(it) },
    Control("PaneMenu", "Action", "分组操作与禁用项", "Grouped actions and disabled items",
        "按上下键跳过禁用项，回车执行。快捷键仅作标注，移除后可以恢复。",
        "Use arrows to skip disabled items and Enter to run. Shortcuts are hints. Removal can be undone.") { PaneMenuExample(it) },
    Control("PaneCommand", "Action", "搜索并执行命令", "Search and run a command",
        "点按钮或在示例中按 Ctrl / ⌘ + K。输入关键词，用上下键选择，回车执行。",
        "Click the button or press Ctrl / ⌘ + K in the demo. Type, navigate with arrows and press Enter.") { PaneCommandExample(it) },
    Control("PaneFormField", "Action", "带标签、帮助和错误提示的输入框", "Labelled input with help and errors",
        "先尝试空表单保存，再输入姓名和邮箱。中文组词期间暂停提交。",
        "Try saving empty fields, then enter a name and email. Saving waits for IME composition.") { PaneFormFieldExample(it) },
    Control("PaneDataTable", "Action", "筛选、排序和选中表格行", "Filter, sort and select rows",
        "点击表头切换排序，输入关键词筛选。表体聚焦后用上下键定位，回车选中。",
        "Sort by a heading and filter by text. Focus the table, move with arrows and select with Enter.") { PaneDataTableExample(it) },
    Control("PaneLineChart", "Chart", "按时间查看访问量", "Inspect visits over time",
        "切换区间或数据状态，点击折线后按方向键逐点查看，与数据表核对读数。",
        "Choose a range and data state. Focus the plot and use arrow keys to compare points with the table.") { PaneLineChartExample(it) },
    Control("PaneAreaChart", "Chart", "带目标基线的净增趋势", "Track net growth against a target",
        "切换目标线，再模拟缺失一小时，观察填充区域如何在断点处停止。",
        "Toggle the target and skip an hour to see how a gap interrupts the fill.") { PaneAreaChartExample(it) },
    Control("PaneBarChart", "Chart", "按地区比较门店净增", "Compare net store openings by region",
        "切换横向与分组，缩窄面板后使用数据表查看完整地区名。",
        "Change orientation and grouping. Narrow the panel to read long names in the table.") { PaneBarChartExample(it) },
    Control("PaneDonutChart", "Chart", "查看各类文件的占比", "Inspect storage by file type",
        "取消勾选某类文件，观察占比变化。切换微小占比后按 End 查看最后一项。",
        "Hide a category to recalculate shares. Try the tiny slice and press End to inspect it.") { PaneDonutChartExample(it) },
    Control("PaneSlider", "Input", "拖动滑杆调整数值", "Adjust a value by dragging",
        "拖动或按方向键调整字号，再锁定缩放。Home 和 End 可到达两端。",
        "Drag or use the arrows to adjust zoom. Try Home, End and the lock switch.") { PaneSliderExample(it) },
    Control("PaneStepper", "Input", "按固定步长增减数量", "Step through a range of integers",
        "用加减按钮或方向键改变打印份数，在上下限观察按钮状态。",
        "Change the copy count with buttons or arrows. Check the limits.") { PaneStepperExample(it) },
    Control("PaneCombobox", "Input", "搜索并选择一个选项", "Filter options and choose one",
        "打开列表，输入城市名，用上下键定位，回车确认或按 Esc 取消。",
        "Type a city name. Move with arrows, confirm with Enter or cancel with Escape.") { PaneComboboxExample(it) },
    Control("PaneMultiSelect", "Input", "搜索并添加多个标签", "Find and select several tags",
        "连续选择多个标签，按 Esc 关闭，再点击标签右侧的叉号移除。",
        "Choose several tags, close with Escape and use the cross beside a tag to remove it.") { PaneMultiSelectExample(it) },
    Control("PaneToggleGroup", "Input", "组合多个切换按钮", "Group related toggle buttons",
        "组合不同文字样式。左右键移动焦点，空格键切换当前样式。",
        "Combine text styles. Move with arrows and toggle each style with Space.") { PaneToggleGroupExample(it) },
    Control("PaneInputOTP", "Input", "输入固定长度的数字码", "Enter a fixed-length numeric code",
        "使用模拟数字试填或粘贴，观察长度限制和完成事件。无需真实验证码。",
        "Type or paste sample digits to see the length limit and completion event.") { PaneInputOTPExample(it) },
    Control("PaneSearchField", "Input", "实时筛选和回车搜索", "Filter live or submit a search",
        "输入关键词筛选文档，按回车记录本次搜索，按 Esc 清空输入。",
        "Filter documents as you type. Enter records the query and Escape clears the input.") { PaneSearchFieldExample(it) },
    Control("PanePasswordField", "Input", "在遮罩与可见文本间切换", "Toggle password visibility",
        "仅用示例文字体验显示、隐藏和禁用。不要输入真实密码。",
        "Test visibility and disabled states with sample text. Do not enter a real password.") { PanePasswordFieldExample(it) },
    Control("PaneAccordion", "Navigation", "分段展开设置项", "Reveal sections of settings",
        "用上下键跳到另一节，再按回车。打开多项展开后比较两个分区。",
        "Navigate with Up and Down, then press Enter. Allow multiple sections to compare them.") { PaneAccordionExample(it) },
    Control("PaneBreadcrumb", "Navigation", "返回上级文件夹", "Navigate to parent folders",
        "用左右键在上级路径间移动，按回车返回，再点重置路径。",
        "Move between ancestors with Left and Right. Press Enter to return, then reset the path.") { PaneBreadcrumbExample(it) },
    Control("PanePagination", "Navigation", "按页查看订单", "Browse orders by page",
        "点击下一页，再试试左右键、Home 和 End。关闭翻页后按钮会禁用。",
        "Try Next, the arrow keys, Home and End. Turn off paging to disable the controls.") { PanePaginationExample(it) },
    Control("PaneTree", "Navigation", "按层级浏览项目文件", "Explore project files",
        "按上下键移动焦点，右键展开并进入子级，左键返回父级，回车选择。",
        "Use Up and Down to move, Right to expand or enter, Left to collapse or return, and Enter to select.") { PaneTreeExample(it) },
    Control("PaneToolbar", "Navigation", "切换编辑工具", "Choose editing tools",
        "用左右键跳过禁用工具，按回车应用，再解锁工具。",
        "Use arrow keys to skip unavailable tools. Press Enter to apply one, then unlock all tools.") { PaneToolbarExample(it) },
    Control("PaneSeparator", "Navigation", "分隔内容与并排操作", "Separate content and adjacent actions",
        "切换章节标题，观察文本分隔线和操作之间的竖线。",
        "Toggle the section label and compare the horizontal and vertical rules.") { PaneSeparatorExample(it) },
    Control("PaneAlert", "Navigation", "处理同步提醒与失败", "Respond to sync notices and failures",
        "模拟同步失败，再重试或隐藏消息，观察页面中的提示状态。",
        "Simulate a failed sync, retry it or hide the message.") { PaneAlertExample(it) },
    Control("PaneSkeleton", "Navigation", "加载前预留摘要空间", "Reserve room for a summary",
        "选择占位行数，关闭动画或切换已加载内容。",
        "Choose a line count, stop the animation or show the loaded summary.") { PaneSkeletonExample(it) },
    Control("PaneEmpty", "Navigation", "清除筛选或创建内容", "Clear filters or create content",
        "切换到筛选无结果或空项目，使用提示中的操作恢复内容。",
        "Switch between no matches and an empty project. Use the suggested action to show content.") { PaneEmptyExample(it) },
    Control("PaneSpinner", "Navigation", "等待时长未知的任务", "Wait for an indeterminate task",
        "暂停动画，模拟任务完成，再开始一个任务。",
        "Pause motion, finish the task and start another.") { PaneSpinnerExample(it) },
    Control("PaneContextMenu", "Workspace", "文件的右键菜单", "File context actions",
        "右键点击文件，或聚焦后按 Shift+F10。用上下键选择，回车执行，Esc 关闭。",
        "Right-click the file or focus it and press Shift+F10. Use arrows and Enter to act or Escape to close.") { PaneContextMenuExample(it) },
    Control("PaneMenubar", "Workspace", "在工作区切换菜单", "Workspace menu commands",
        "点击文件或编辑，用左右键切换菜单、上下键切换操作，回车确认。",
        "Open File or Edit. Use Left and Right to change menus and Up and Down to choose a command.") { PaneMenubarExample(it) },
    Control("PaneHoverCard", "Workspace", "悬停预览成员资料", "Preview a member profile",
        "悬停或聚焦成员名称查看详情，按 Esc 收起，切换成员后再试。",
        "Hover over or focus a member to read the profile. Dismiss with Escape, then change members.") { PaneHoverCardExample(it) },
    Control("PaneCollapsible", "Workspace", "展开高级选项", "Reveal advanced options",
        "按回车或点击标题展开，调整设置后收起，再展开查看保留的选择。",
        "Press Enter or click the heading. Change settings, close and reopen to check the retained value.") { PaneCollapsibleExample(it) },
    Control("PaneScrollArea", "Workspace", "滚动查看活动记录", "Scroll through activity",
        "滚轮、拖动滚动条或聚焦后按方向键翻阅记录，试试 Home 和 End。",
        "Use the wheel, drag the thumb or focus the area and use arrows, Home and End.") { PaneScrollAreaExample(it) },
    Control("PaneSidebar", "Workspace", "在工作区目录间切换", "Navigate workspace sections",
        "用上下键切换目录，查看未读标记。标为已读后核对目录计数。",
        "Use Up and Down to switch sections. Mark messages as read and check the count.") { PaneSidebarExample(it) },
    Control("PaneNavRail", "Workspace", "使用紧凑导航栏", "Switch compact destinations",
        "用上下键切换模块，再切换标签文字显示，观察紧凑模式。",
        "Move with Up and Down. Toggle labels to inspect the compact rail.") { PaneNavRailExample(it) },
    Control("PaneInspector", "Workspace", "查看与编辑对象属性", "Inspect and edit object properties",
        "切换对象后修改属性。关闭属性面板，再次打开核对设置。",
        "Select an object and change its properties. Close and reopen the inspector to verify the changes.") { PaneInspectorExample(it) },
    Control("PaneDocumentTabs", "Workspace", "切换与关闭未保存文稿", "Switch documents and handle unsaved changes",
        "修改当前文稿，点击关闭按钮或按 Delete，选择保留还是放弃示例改动。",
        "Edit a document. Use the close button or Delete, then keep or discard its sample changes.") { PaneDocumentTabsExample(it) },
    Control("PaneCalendar", "Picker", "按月浏览和选择日期", "Choose a day on a calendar",
        "在日期区用方向键移动，回车选定。试从闰日跨到三月，再回到一月查看可选范围。",
        "Move with arrows and press Enter. Cross leap day into March, then check the limits in January.") { PaneCalendarExample(it) },
    Control("PaneDatePicker", "Picker", "在弹层中选择单日", "Choose a date from a popover",
        "打开日历用方向键移动，回车确认或 Esc 取消。关闭改期开关可锁定预约日期。",
        "Open the calendar, move with arrows and press Enter or Escape. Turn off changes to lock the date.") { PaneDatePickerExample(it) },
    Control("PaneDateRangePicker", "Picker", "选择跨月日期区间", "Choose a range across months",
        "先选起点再选另一端，可反向选择。两端都算入行程天数，再点一天开始新行程。",
        "Pick two dates in either order. Both endpoints count. Click another day to start over.") { PaneDateRangePickerExample(it) },
    Control("PaneTimePicker", "Picker", "调整小时和分钟", "Pick an hour and minute",
        "用加减按钮或方向键修改时间。切回 15 分钟步长时向下取整到最近一档。",
        "Use the buttons or arrow keys. Returning to 15-minute steps rounds the minute down.") { PaneTimePickerExample(it) },
    Control("PaneColorPicker", "Picker", "用色板和 RGB 滑杆调色", "Choose a swatch or adjust RGB channels",
        "先选色板，再按方向键逐级调整 RGB。查看封面色带，点还原颜色回到起始值。",
        "Select a swatch and fine-tune RGB with arrow keys. Preview the cover stripe, then reset the color.") { PaneColorPickerExample(it) },
    Control("PaneAvatar", "Display", "显示姓名缩写或自定义头像", "Display initials or a custom avatar",
        "把姓名改成中文、英文或空白，观察头像内容如何变化。",
        "Try a full name, a Chinese name or a blank field and watch the avatar update.") { PaneAvatarExample(it) },
    Control("PaneAvatarGroup", "Display", "折叠展示一组成员", "Show a compact list of members",
        "悬停或聚焦展开头像，点击 +3 查看其余审阅人。按 Esc 或点击关闭图标返回。",
        "Hover or focus to spread the stack. Open +3 to view the remaining reviewers. Press Esc to close.") { PaneAvatarGroupExample(it) },
    Control("PaneAspectRatio", "Display", "约束封面容器的宽高比", "Constrain the aspect ratio of a cover",
        "在宽屏、标准和正方形比例之间切换，观察封面高度。",
        "Switch between wide, standard and square covers and compare the heights.") { PaneAspectRatioExample(it) },
    Control("PaneCarousel", "Display", "手动翻页浏览内容", "Page through a set of slides",
        "横向拖动封面，或用两侧箭头和下方页点切换。可以从最后一张继续翻回第一张。",
        "Drag a cover, use the arrows or pick a dot. The last slide wraps to the first.") { PaneCarouselExample(it) },
    Control("PaneCodeBlock", "Display", "阅读和复制代码片段", "Read and copy source code",
        "横向滚动查看长行，开启自动换行。点击复制代码，或用鼠标选择需要的部分。",
        "Scroll across the line or turn on wrapping. Copy the code or select a fragment.") { PaneCodeBlockExample(it) },
    Control("PaneKbd", "Display", "用键帽显示快捷键提示", "Show keyboard shortcut hints",
        "切换平台查看命令面板的组合键，示例只展示按键提示。",
        "Switch platforms to compare key combinations. This preview displays hints only.") { PaneKbdExample(it) },
    Control("PaneChip", "Display", "点选标签组合筛选条件", "Combine filter chips",
        "点击标签切换选中状态。右侧的关闭图标单独移除标签，点击恢复图标可以找回。",
        "Toggle a tag, remove it with its close icon, then restore the removed tags.") { PaneChipExample(it) },
    Control("PaneStat", "Display", "展示指标和变化幅度", "Show a metric and its change",
        "点击右侧图标切换本周和今天，观察数值、箭头方向与徽标颜色。",
        "Switch between this week and today to compare totals, direction and badge color.") { PaneStatExample(it) },
    Control("PaneTimeline", "Display", "按顺序展开事件详情", "Expand events in a timeline",
        "点击发布和审阅记录切换详情，再次点击收起。最后一条没有详情。",
        "Expand the published or reviewed event, then collapse it. The last event has no details.") { PaneTimelineExample(it) },
    Control("PaneSteps", "Display", "在多步任务中切换步骤", "Navigate a multi-step task",
        "直接选择步骤，观察完成标记和进度连线。试试方向键、Home 和 End。",
        "Choose a step and watch the check marks and progress line. Try the arrow keys, Home and End.") { PaneStepsExample(it) },
    Control("PaneAttachment", "Message", "查看和移除附件", "Inspect and remove an attachment",
        "点击文件名查看本地样本文字。移除后可恢复，不会读写磁盘。",
        "Select the file name to inspect local text. Remove and restore it without accessing disk.") { PaneAttachmentExample(it) },
    Control("PaneBubble", "Message", "左右排列的可选文本气泡", "A selectable chat bubble",
        "展开长消息并切换发言方向。拖选文字，观察窄屏下的换行。",
        "Expand the message, switch sides and select text. Narrow the view to test wrapping.") { PaneBubbleExample(it) },
    Control("PaneMessage", "Message", "带作者和操作的消息", "A message with author and actions",
        "置顶或取消置顶，再插入和撤回一条本地回复。",
        "Pin the message, add a local reply and undo it.") { PaneMessageExample(it) },
    Control("PaneMessageScroller", "Message", "滚动历史与跳到最新", "Scroll history and jump to the latest",
        "关闭跟随后向上滚动，添加一条记录。按 End 或点按钮查看最新内容。",
        "Turn off follow, scroll up and add a note. Press End or use the button to jump to the latest.") { PaneMessageScrollerExample(it) },
    Control("PanePrompt", "Message", "带输入法保护的多行草稿", "A multiline composer with IME support",
        "输入内容后按回车换行，用 Ctrl 或 ⌘ 加回车记录到页面。组词、空白和超限时无法提交。",
        "Enter adds a line. Ctrl or ⌘ with Enter keeps the note locally. Compose, blank and over-limit states block submission.") { PanePromptExample(it) },
    Control("PaneQuestionnaire", "Message", "带数量校验的问题与选项", "A question with selection limits",
        "选择两处目的地后确认。达到上限时可以取消原选项再改选。",
        "Choose two places and confirm. Deselect one to change the itinerary.") { PaneQuestionnaireExample(it) },
    Control("PaneTrace", "Message", "可展开的步骤记录", "An expandable step history",
        "展开任意步骤检查详情，对照完成、冲突和暂停状态。",
        "Open individual steps to inspect completed, conflicting and paused entries.") { PaneTraceExample(it) },
    Control("PaneCitations", "Message", "按序号切换来源摘录", "Read numbered source excerpts",
        "切换编号查看对应摘录和页码，再次选择相同编号收起内容。",
        "Choose a source number to read its excerpt and page. Select it again to collapse.") { PaneCitationsExample(it) },
    Control("PaneRating", "Message", "键盘可调的星级评分", "A keyboard-friendly star rating",
        "点击星形或用左右键评分。Home 清空，End 满分，确认后可重新评分。",
        "Click stars or use arrows. Home clears and End selects all. Confirm, then rate again.") { PaneRatingExample(it) },
    Control("PaneButtonGroup", "Essential", "组合相关操作按钮", "Group related commands",
        "先发布再归档，切换纵向布局。使用方向键移动焦点，按回车执行。",
        "Publish before archiving. Change the orientation and navigate with arrows, then press Enter.") { PaneButtonGroupExample(it) },
    Control("PaneInputGroup", "Essential", "在输入框内显示固定前后缀", "Add fixed input decorations",
        "修改站点名，再切换域名后缀。留意保存的名称只含输入的文字。",
        "Edit the site and switch domains. The stored value contains only your input.") { PaneInputGroupExample(it) },
    Control("PaneLabel", "Essential", "点击标签聚焦输入框", "Focus a field from its label",
        "点击带星号的标签，或用键盘激活标签，直接输入项目名称。",
        "Click or activate the required label and start typing the project name.") { PaneLabelExample(it) },
    Control("PaneToggle", "Essential", "切换单个按钮的按下状态", "Toggle an action on or off",
        "切换笔记置顶状态，再开启只读模式观察禁用效果。",
        "Pin or unpin the note, then turn on read-only mode.") { PaneToggleExample(it) },
    Control("PaneMarker", "Essential", "标记文本中的匹配项", "Highlight matching text",
        "修改或清空查询，观察正文内每处匹配。英文示例还可比较大小写。",
        "Change the query, match case or clear it to remove all highlights.") { PaneMarkerExample(it) },
    Control("PaneDirection", "Essential", "在局部切换阅读方向", "Change layout direction locally",
        "切换方向，观察卡片两端的标记和日期位置。外部开关保持原位。",
        "Flip the reading direction. Compare the badges, date and unchanged external switch.") { PaneDirectionExample(it) },
    Control("PaneAlertDialog", "Essential", "确认或取消有风险的操作", "Confirm a consequential action",
        "尝试关闭编辑器，用 Esc 取消。确认丢弃后可新建另一份示例草稿。",
        "Close the editor and cancel with Escape. Discard the sample draft and create another.") { PaneAlertDialogExample(it) },
    Control("PaneNavigationMenu", "Essential", "从分组目录选择目标页面", "Browse grouped destinations",
        "左右键切换分组，向下键进入子菜单，回车选择页面，Esc 收起。",
        "Move across sections, press Down to enter a list, Enter to visit and Escape to close.") { PaneNavigationMenuExample(it) },
    Control("PaneSheet", "Essential", "从底部打开操作面板", "Open a bottom sheet",
        "打开面板并切换导出格式，再点完成、遮罩或按 Esc 关闭。",
        "Choose an export format. Dismiss via Done, the backdrop or Escape.") { PaneSheetExample(it) },
    Control("PaneChoiceCards", "Essential", "用说明卡片单选方案", "Select a card with supporting details",
        "点击卡片或用上下键切换保存位置，观察如何跳过禁用项。",
        "Select a destination with clicks or the arrow keys. The unavailable option is skipped.") { PaneChoiceCardsExample(it) },
    Control("PaneProgressButton", "Essential", "在操作按钮内显示进度", "Show progress within an action",
        "点击模拟导出，切换百分比和等待指示器，检查处理中不能再次提交。",
        "Run a simulated export and switch between progress and a spinner. Repeat clicks are blocked.") { PaneProgressButtonExample(it) },
    Control("PaneShare", "Essential", "管理成员权限与邀请链接", "Manage member access and invitation links",
        "用逗号分隔多个邮箱，回车添加。可调整角色、移除成员、复制链接或模拟邀请失败，全程不发送邮件。",
        "Enter comma-separated emails and press Enter. Edit roles, remove a member, copy the link or simulate a failure. No mail is sent.") { PaneShareExample(it) },
    Control("PaneScatterChart", "Plot", "对比加载时长与访问量", "Load time versus visits",
        "移动指针或按方向键选择页面，查看横纵坐标。打开数据表核对缺失的读数。",
        "Use the pointer or arrow keys to inspect each page. Check missing observations in the table.") { PaneScatterChartExample(it) },
    Control("PaneBubbleChart", "Plot", "用面积表达第三个指标", "Represent a third value with area",
        "切换气泡大小的来源，查看各渠道的获客成本、转化率和规模。",
        "Change the bubble metric and inspect cost, conversion and volume by channel.") { PaneBubbleChartExample(it) },
    Control("PaneHeatmapChart", "Plot", "按时段比较工单量", "Compare tickets by time slot",
        "切换采样状态，比较缺失格与零值。聚焦后按方向键查看每格数据。",
        "Toggle a missing reading, compare it with a zero and use arrow keys to inspect cells.") { PaneHeatmapChartExample(it) },
    Control("PaneWaterfallChart", "Plot", "跟踪各项收支的累计变化", "Track cumulative cash flow",
        "切换额外支出，查看每笔收支和截至该项的累计值。",
        "Toggle an extra expense and inspect the running balance at each step.") { PaneWaterfallChartExample(it) },
    Control("PanePieChart", "Plot", "比较订阅方案的构成", "Compare subscription shares",
        "切换统计范围，悬停扇区或按方向键查看数量和占比。",
        "Switch the cohort and inspect counts and percentages with the pointer or arrows.") { PanePieChartExample(it) },
    Control("PaneRadarChart", "Plot", "比较同一量表上的多项评分", "Compare scores on common axes",
        "切换评估对象，查看各项评分。模拟缺失值后检查断点和数据表。",
        "Choose a profile, inspect its scores and toggle a missing rating to see the gap.") { PaneRadarChartExample(it) },
    Control("PaneFunnelChart", "Plot", "核对各阶段转化", "Inspect conversion by stage",
        "沿各步骤查看人数和总体转化率，模拟数据异常后检查提示。",
        "Move through stages to read counts and conversion. Switch on invalid data to inspect the warning.") { PaneFunnelChartExample(it) },
    Control("PaneLiveLineChart", "Plot", "实时滚动的采样窗口", "Track streaming samples in a moving window",
        "观察模拟采样不断追加，暂停图形、改变窗口并恢复最新读数。",
        "Watch simulated readings arrive. Pause the plot, resize its window and resume.") { PaneLiveLineChartExample(it) },
    Control("PaneFrame", "Tool", "窗口框架", "Frame",
        "点标题栏操作切换文件，正文随之变化。",
        "Switch the open file in the frame header.") { PaneFrameExample(it) },
    Control("PaneTable", "Tool", "基础表格", "Table",
        "切换是否显示记录，缩窄预览后横向查看各列。",
        "Toggle empty data or scroll sideways in a narrow window.") { PaneTableExample(it) },
    Control("PaneNativeSelect", "Tool", "系统选择框", "Native select",
        "聚焦后按 E 选中 English，再试禁用状态。",
        "Focus and type E to select English, then try disabling the field.") { PaneNativeSelectExample(it) },
    Control("PaneScrollHeader", "Tool", "收缩标题栏", "Scroll header",
        "在笔记列表中滚动，观察标题和副标题。",
        "Scroll inside the notes and watch the header collapse.") { PaneScrollHeaderExample(it) },
    Control("PaneTableOfContents", "Tool", "页内目录", "Table of contents",
        "切换章节，观察当前项和下方内容。",
        "Choose a section to read its content.") { PaneTableOfContentsExample(it) },
    Control("PaneFeedback", "Tool", "意见反馈", "Feedback",
        "输入中文，试试超出字数上限，再取消并重新打开。",
        "Try an overlong draft, cancel and reopen the dialog.") { PaneFeedbackExample(it) },
    Control("PaneTapMenu", "Tool", "触控操作菜单", "Tap menu",
        "打开操作面板后选择一项，或按 Esc 取消。",
        "Open the menu and pick an action or press Escape.") { PaneTapMenuExample(it) },
    Control("PaneShareSheet", "Tool", "分享面板", "Share sheet",
        "选择一个目标查看回传结果，示例不会发送内容。",
        "Select a destination locally without sending anything.") { PaneShareSheetExample(it) },
    Control("PaneCommandDock", "Tool", "常驻命令栏", "Command dock",
        "展开后搜索命令，选中后收起，再次打开保留关键字。",
        "Filter commands and reopen to keep the search text.") { PaneCommandDockExample(it) },
    Control("PaneCanvas", "Tool", "画布底纹", "Canvas",
        "切换线格或点阵，移动鼠标观察附近的响应。",
        "Switch the grid and move the pointer over the canvas.") { PaneCanvasExample(it) },
    Control("PaneWorkbench", "Tool", "编辑工作台", "Workbench",
        "缩窄到 620 dp 以下，打开属性抽屉调整画布。",
        "Narrow the window below 620 dp and change canvas settings in the drawer.") { PaneWorkbenchExample(it) },
    Control("PaneFlow", "Tool", "节点流程图", "Flow",
        "拖动背景平移，拖动节点改位置，聚焦后用方向键微调。",
        "Pan the background, drag a node, or move it with the arrow keys.") { PaneFlowExample(it) },
    Control("PaneLaneBoard", "Tool", "泳道看板", "Lane board",
        "把卡片拖到另一列，点击送到下一列，方向键微调顺序。",
        "Drag between lanes, click to advance or use the arrow keys.") { PaneLaneBoardExample(it) },
    Control("PaneNotFound", "Tool", "找不到内容", "Not found",
        "点击返回，再试一次打开失效的文件。",
        "Return to the list and reopen a missing file.") { PaneNotFoundExample(it) },
    Control("PaneBarPicker", "Precision", "按柱选择离散读数", "Select a discrete bar",
        "点击或拖动选择小时。方向键逐项调整，按钮定位到访量最高的时段。",
        "Click, drag or use the arrow keys to choose an hour. Find the highest reading.") { PaneBarPickerExample(it) },
    Control("PaneRangeMeter", "Precision", "带刻度的整数调节器", "An integer gauge with interactive ticks",
        "拖动刻度或按方向键调整读数，锁定后可保留当前值。",
        "Drag the scale or use arrows to change the reading. Lock to keep the value.") { PaneRangeMeterExample(it) },
    Control("PaneCurrencyInput", "Precision", "按最小单位解析金额", "Parse amounts into integer minor units",
        "输入 0.01 和 1.234 比较校验结果。切换币种不换算金额。",
        "Compare 0.01 with 1.234. Switching currency does not convert the amount.") { PaneCurrencyInputExample(it) },
    Control("PaneExchange", "Precision", "按给定整数比例换算", "Convert amounts using a supplied ratio",
        "修改金额后交换方向。比例由示例固定提供，保留输入并将换算结果四舍五入。",
        "Change the amount and swap direction. The fixed example ratio rounds to the nearest minor unit.") { PaneExchangeExample(it) },
    Control("PaneDayGrid", "Precision", "按日查看活动强度", "Inspect daily activity",
        "点选某天查看读数。上下移动一天，左右移动一周，圆点大小表示活动量。",
        "Pick a dot to inspect a day. Up and down move by day, left and right by week.") { PaneDayGridExample(it) },
    Control("PaneXYPad", "Precision", "同时调整两个归一化坐标", "Adjust two normalized coordinates",
        "拖动交点或使用方向键移动。左上角为原点，点击按钮回到中心。",
        "Drag the point or use arrows. The origin is at the top left. Reset to the center.") { PaneXYPadExample(it) },
    Control("PaneEmojiPicker", "Precision", "方格与球面表情选择", "Browse emoji in grid or sphere",
        "点选肤色圆点后选表情，按底部图标切分类。方向键移动高亮、回车选取，Esc 先清搜索再关弹层。",
        "Pick a skin tone then an emoji, or jump with category icons. Arrows highlight, Enter inserts, Esc clears then closes.") { PaneEmojiPickerExample(it) },
    Control("PaneModelPicker", "Precision", "筛选、收藏与选择模型", "Filter, save and choose a model",
        "按名称搜索后勾选收藏，切换提供方查看不同列表。示例仅使用本地数据。",
        "Search names, save favorites and filter providers. All entries are local examples.") { PaneModelPickerExample(it) },
    Control("PaneUsage", "Precision", "配额占用和超限读数", "Inspect quota usage and overages",
        "点击进度区切换明细。连续增加用量，观察超过上限后的数值。",
        "Toggle details and increase usage beyond the limit to inspect the overage.") { PaneUsageExample(it) },
    Control("PaneDateTimePicker", "Precision", "连续选择日期与本地时间", "Choose local date and time",
        "在日历中选定日期，用加减键调节时分。修改其中一项会保留另一项。",
        "Pick a date and adjust the time. Changing either keeps the other value.") { PaneDateTimePickerExample(it) },
    Control("PanePlanet", "Motion", "旋转球面并查看经纬坐标", "Explore locations on a globe",
        "拖动或用方向键旋转经纬网，点击标记或切换城市，按 Home 重新居中。",
        "Drag or use arrows to rotate. Pick a marker or a city, and press Home to center it.") { PanePlanetExample(it) },
    Control("PaneRollingNumber", "Motion", "按数位滚动更新整数", "Roll individual digits on change",
        "增加或减少件数，观察跨越 100 的进位效果，再关闭数字滚动。",
        "Add or remove items, cross the 100 mark and turn off digit motion.") { PaneRollingNumberExample(it) },
    Control("PaneSoundwave", "Motion", "把输入电平绘制成波形", "Visualize a supplied sound level",
        "调整模拟音量，开关动态波形。此示例不访问麦克风。",
        "Adjust the simulated level and toggle motion. The demo uses no microphone.") { PaneSoundwaveExample(it) },
    Control("PaneThinkingOrbs", "Motion", "以粒子形态区分任务阶段", "Distinguish task phases with dots",
        "切换检索、阅读、撰写和完成，关闭动态粒子查看各阶段的静态形态。",
        "Switch phases, then turn off motion to inspect each static state.") { PaneThinkingOrbsExample(it) },
    Control("PaneTiltCard", "Motion", "让卡片跟随指针轻微倾斜", "Tilt a card toward the pointer",
        "在卡片上移动指针，调整最大角度，再禁用跟随。减少动效模式下卡片保持平直。",
        "Move across the card, adjust the angle and disable tracking. Reduced motion keeps the card flat.") { PaneTiltCardExample(it) },
    Control("PaneMicro", "Motion", "展开任务状态并继续操作", "Expand a persistent task summary",
        "逐张模拟导入照片。收起后仍可查看当前进度，展开后可继续或重新开始。",
        "Import one sample at a time, collapse to check progress and expand to resume or restart.") { PaneMicroExample(it) },
    Control("PaneKpi", "Motion", "结合趋势线展示业务指标", "Pair a metric with a sparkline",
        "切换访问人数与响应耗时，观察相同增长方向在不同指标中的颜色。",
        "Switch metrics and observe how a positive change can mean different things.") { PaneKpiExample(it) },
    Control("PaneAnimatedBadge", "Motion", "随状态切换徽标文字和颜色", "Animate a status badge",
        "切换等待、送达和失败状态，对比开启动画与直接替换的效果。",
        "Change the delivery state and compare animated updates with direct replacement.") { PaneAnimatedBadgeExample(it) },
    Control("PaneCircularText", "Motion", "围绕中心内容排列圆环文字", "Arrange text around a center",
        "切换顺时针和逆时针旋转，关闭旋转观察静态字环和中心头像。",
        "Reverse the direction or stop the ring. The middle avatar stays still.") { PaneCircularTextExample(it) },
    Control("PaneMarquee", "Motion", "滚动显示放不下的长行文字", "Scroll text that exceeds its container",
        "调整速度，悬停或用 Tab 聚焦可展开全文。关闭滚动可保持静态阅读。",
        "Change speed. Hover, focus with Tab or switch scrolling off to read the full text.") { PaneMarqueeExample(it) },
    Control("PaneBumpChart", "Visual", "跟踪多个渠道的排名变化", "Track channel rankings",
        "切换时段，悬停数据点或用方向键查看各渠道名次。",
        "Choose a time range. Hover or use arrow keys to inspect ranks.") { PaneBumpChartExample(it) },
    Control("PaneCandlestickChart", "Visual", "检查每个时段的开高低收", "Inspect the four values of a period",
        "选择一根蜡烛查看开高低收，模拟异常范围并核对错误提示。",
        "Select a candle to inspect its values. Toggle an invalid range to see the warning.") { PaneCandlestickChartExample(it) },
    Control("PaneHexChart", "Visual", "按蜂窝格比较来源占比", "Compare shares in hexagonal cells",
        "切换格数，核对取整后的蜂窝分配和原始占比。",
        "Change cell count and compare the rounded allocations to the exact shares.") { PaneHexChartExample(it) },
    Control("PaneMirrorAreaChart", "Visual", "对照同一时段的两组读数", "Compare two mirrored timelines",
        "移动焦点核对每时段收发量，切换缺失记录查看断点。",
        "Compare traffic in both directions and toggle a missing reading.") { PaneMirrorAreaChartExample(it) },
    Control("PanePolarAreaChart", "Visual", "通过等角扇区比较多项指标", "Compare values on equal angular sectors",
        "切换时段，逐个选择扇区并查看对应读数。",
        "Change periods and inspect each sector.") { PanePolarAreaChartExample(it) },
    Control("PanePyramidChart", "Visual", "在中轴两侧比较同类指标", "Compare paired values on a shared scale",
        "切换统计范围，以同一尺度比较每个地区的两组数据。",
        "Change the period and compare both groups for each region.") { PanePyramidChartExample(it) },
    Control("PaneRingChart", "Visual", "比较多项目标完成度", "Compare progress toward goals",
        "追加一批样本进度，再选择目标环查看达成比例。",
        "Update sample progress and inspect the percentage on each ring.") { PaneRingChartExample(it) },
    Control("PaneSankeyChart", "Visual", "追踪多阶段访问去向", "Follow flows between stages",
        "选择流带查看来源、去向与数量，切换循环数据查看校验提示。",
        "Select a ribbon to inspect its endpoints and volume, then test a cycle.") { PaneSankeyChartExample(it) },
    Control("PaneTreemapChart", "Visual", "按矩形面积展示空间占用", "Compare storage with weighted rectangles",
        "切换数据范围，悬停矩形或使用方向键核对各项占比。",
        "Change scope and use hover or arrow keys to inspect each share.") { PaneTreemapChartExample(it) },
    Control("PanePlot", "Visual", "在共同坐标域组合多个图层", "Layer marks on shared scales",
        "开关区间与标记点，切换固定量程，查看同一时间的读数和上下限。",
        "Toggle the band, points and fixed range. Inspect each sample and its bounds.") { PanePlotExample(it) },
    Control("PaneAutoTextArea", "Form", "自增高文本框", "Auto-growing text area",
        "换行写一段文字，看输入框长到四行后开始滚动。",
        "Add lines until the field starts to scroll at four lines.") { PaneAutoTextAreaExample(it) },
    Control("PaneForm", "Form", "表单提交", "Validated form",
        "先提交空表单，再输入 admin 检查占用。检查期间改名，旧结果会被丢弃。",
        "Submit an empty form, then try admin. Edit while validation is pending to discard its result.") { PaneFormExample(it) },
    Control("PaneNotification", "Form", "可操作通知", "Actionable notifications",
        "连续归档两份文稿，依次撤销。重复报告错误，查看相同提示的计数。",
        "Archive two drafts and undo each one. Report the same error twice to see its count.") { PaneNotificationExample(it) },
    Control("PanePageHeader", "Desktop", "页面标题与常用操作", "Page titles and actions",
        "切换窄窗口，让操作按钮换到标题下方，再创建一份示例文稿。",
        "Switch to a narrow panel to move actions below the heading. Create a sample document.") { PanePageHeaderExample(it) },
    Control("PaneStatusBar", "Desktop", "底部状态与进度", "Workspace status and progress",
        "逐步推进任务，观察进度条和两侧状态，试试窄面板布局。",
        "Advance the task and inspect both status groups. Try a narrow panel.") { PaneStatusBarExample(it) },
    Control("PaneIcon", "Desktop", "可替换的离线矢量图标", "Offline vector icons",
        "调整图标大小，切换 RTL，比较返回箭头和非方向性图标。",
        "Resize the icons and switch to RTL. Compare the back arrow with non-directional symbols.") { PaneIconExample(it) },
    Control("PaneIconButton", "Desktop", "带无障碍标签的图标按钮", "Accessible icon actions",
        "用 Tab 聚焦刷新按钮，按回车模拟请求。等待期间再次尝试，随后关闭启用开关。",
        "Tab to Refresh and press Enter. Try it again while busy and then disable the control.") { PaneIconButtonExample(it) },
    Control("PaneSelectionMode", "Editing", "批量选择列表项", "Select multiple list items",
        "方向键移动焦点，Shift 扩展范围，Ctrl 或 ⌘ 切换单项。过滤后隐藏的选择仍会保留。",
        "Move focus with arrows. Shift extends a range, Ctrl or Cmd toggles one row. Filtering keeps hidden selections.") { PaneSelectionModeExample(it) },
    Control("PaneTagInput", "Editing", "批量输入标签", "Enter multiple tags",
        "用回车添加单项，或粘贴逗号分隔的多个标签。试填一组可查看重复提示，点击标签可移除。",
        "Press Enter or paste comma-separated tags. Try a batch to see duplicate handling. Click a tag to remove it.") { PaneTagInputExample(it) },
    Control("PaneSortable", "Editing", "拖动或按键排序", "Reorder a list with drag or keys",
        "拖住左侧手柄排序，按 Esc 取消拖动。手柄聚焦后也可按上下键移动，或用行尾按钮逐项调整。",
        "Drag the grip, or press Escape to cancel. With a grip focused, use arrow keys or move rows using the side buttons.") { PaneSortableExample(it) },
    Control("PaneWorkspace", "Workbench", "保留主区的多栏工作区", "A workspace with a protected center",
        "收起目录或打开详情，缩小窗口时检查主栏和分隔线。",
        "Toggle navigation and details, then resize to inspect the center and dividers.") { PaneWorkspaceExample(it) },
    Control("PaneComposer", "Workbench", "带来源的编辑器", "Compose with references",
        "输入 @ 选择一位同名成员。查看底部的来源与成员编号，删除引用再撤销。",
        "Type @ to pick a member. Check the source and ID, delete a reference and undo.") { PaneComposerExample(it) },
    Control("PaneAsyncImage", "Workbench", "异步加载与稳定占位", "Reserve image space while loading",
        "切换色卡观察尺寸和淡入。加载器用本地颜色模拟解码结果。",
        "Switch swatches to see the reserved space and fade. This local loader returns colors.") { PaneAsyncImageExample(it) },
    Control("PaneRichText", "Workbench", "可选择的引用和链接", "Selectable references and links",
        "点击同名作者或链接核对来源。拖选正文试试复制。",
        "Click either author or the link. Drag across the text to copy a selection.") { PaneRichTextExample(it) },
    Control("PaneMarkdown", "Workbench", "可复制的 Markdown 与代码", "Markdown with selectable code",
        "载入后置定义后点链接，或复制代码块。",
        "Add the reference definition, then follow the link or copy the code block.") { PaneMarkdownExample(it) },
    Control("PaneResourceImage", "Workbench", "读取本地图片", "Decode local images",
        "切换资源时留意外框比例和图片变化。",
        "Change the source and check the frame and image.") { PaneResourceImageExample(it) },
    Control("PaneImageViewer", "Workbench", "键盘与鼠标看图", "Browse and zoom pictures",
        "选择图片后用方向键翻页，缩放后拖动。按 Esc 返回。",
        "Open a picture, use the arrow keys and drag after zooming. Escape returns to the opener.") { PaneImageViewerExample(it) },
    Control("PaneVideoPreview", "Workbench", "实验性短片预览", "Experimental clip preview",
        "播放本地测试片，拖动进度条并核对帧号。默认静音。",
        "Play the bundled muted clip and scrub to another frame.") { PaneVideoPreviewExample(it) },
    Control("PaneDeferredContent", "Workbench", "按需显示内容", "Reveal content on demand",
        "先显示一条记录的图片，观察另一条记录是否仍等待确认。",
        "Reveal one entry and check that the other still waits for confirmation.") { PaneDeferredContentExample(it) },
    Control("PaneMediaGallery", "Workbench", "等高图片集", "Adaptive photo strip",
        "缩窄窗口横向浏览，点开图片后用方向键翻页，按 Esc 返回。",
        "Narrow the window to scroll. Open a picture, browse with arrow keys and press Escape to return.") { PaneMediaGalleryExample(it) },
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
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    var open by remember(query) { mutableStateOf<Control?>(null) }
    fun show(item: Control) {
        s.selected = item.name
        open = item
    }
    val current = open
    if (current != null) {
        ExamplePage(current, matches, s.english, onBack = { open = null }, onSelect = ::show)
        return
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
        PaneText(s.t("点击组件，体验交互并查看 Kotlin 代码", "Open a component for a live demo and Kotlin code"),
            Modifier.weight(1f), weight = FontWeight.Bold, maxLines = 1)
        PaneBadge("${matches.size} / ${controls.size}")
    }
    val remaining = Modifier.fillMaxSize()
    if (matches.isEmpty()) {
        Box(remaining, contentAlignment = Alignment.Center) {
            PaneText(s.t("没有匹配的组件", "No matching components"), color = colors.muted)
        }
    } else if (s.grid) {
        PaneGrid(matches, key = { it.name }, remaining, minCellWidth = 222.dp, state = gridState) { item ->
            PaneCard(Modifier.fillMaxWidth(), padding = 8.dp) {
                PaneListItem(item.name, s.selected == item.name, description = s.t(item.zh, item.en)) {
                    show(item)
                }
            }
        }
    } else {
        PaneList(matches, key = { it.name }, remaining, state = listState) { item ->
            PaneListItem(item.name, s.selected == item.name, description = s.t(item.zh, item.en)) {
                show(item)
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
        dividerColor = colors.muted,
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
